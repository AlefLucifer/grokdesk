package ai.arena.modeldock;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A deliberately small bridge: device facts, public model downloads, and safe external links. */
public final class ModelDockBridge {
    private static final int REQUEST_WRITE_STORAGE = 6041;
    private static final String PREFS = "modeldock_local";
    private static final String PREF_DOWNLOADS = "download_ids";
    private static final String PERMISSION_WRITE = Manifest.permission.WRITE_EXTERNAL_STORAGE;

    private final MainActivity activity;
    private final DownloadManager downloadManager;
    private final SharedPreferences prefs;
    private PendingDownload pendingDownload;

    ModelDockBridge(MainActivity activity) {
        this.activity = activity;
        this.downloadManager = (DownloadManager) activity.getSystemService(Context.DOWNLOAD_SERVICE);
        this.prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @JavascriptInterface
    public String getDeviceInfo() {
        JSONObject result = new JSONObject();
        try {
            android.app.ActivityManager manager = (android.app.ActivityManager)
                    activity.getSystemService(Context.ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo memory = new android.app.ActivityManager.MemoryInfo();
            if (manager != null) manager.getMemoryInfo(memory);
            double totalRam = manager == null ? 0d : memory.totalMem / 1073741824d;
            double freeStorage = 0d;
            try {
                StatFs stat = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
                freeStorage = stat.getAvailableBytes() / 1073741824d;
            } catch (Throwable ignored) { }

            String manufacturer = Build.MANUFACTURER == null ? "Android" : Build.MANUFACTURER;
            String model = Build.MODEL == null ? "دستگاه اندرویدی" : Build.MODEL;
            String deviceName = (manufacturer + " " + model).trim();
            result.put("deviceName", deviceName);
            result.put("totalRamGB", Math.round(totalRam * 10d) / 10d);
            result.put("availableRamGB", Math.round((manager == null ? 0d : memory.availMem / 1073741824d) * 10d) / 10d);
            result.put("freeStorageGB", Math.round(freeStorage * 10d) / 10d);
            result.put("androidApi", Build.VERSION.SDK_INT);
            result.put("abis", Build.SUPPORTED_ABIS == null ? "" : join(Build.SUPPORTED_ABIS));
            result.put("isEstimate", false);
        } catch (Throwable ignored) {
            try { result.put("deviceName", "دستگاه اندرویدی"); } catch (Exception ignoredAgain) { }
        }
        return result.toString();
    }

    @JavascriptInterface
    public void fetchHuggingFaceJson(String url, int requestId) {
        if (requestId < 1 || requestId > 1000000 || !isAllowedApiUrl(url)) {
            activity.deliverApiResult(requestId, errorEnvelope("درخواست API مجاز نیست"));
            return;
        }
        new Thread(() -> {
            String payload;
            try {
                String body = readHuggingFaceJson(url);
                Object data = new JSONTokener(body).nextValue();
                JSONObject envelope = new JSONObject();
                envelope.put("ok", true);
                envelope.put("data", data);
                payload = envelope.toString();
            } catch (Throwable error) {
                payload = errorEnvelope(error instanceof IOException
                        ? error.getMessage() : "پاسخ Hugging Face قابل خواندن نبود");
            }
            activity.deliverApiResult(requestId, payload);
        }, "modeldock-hf-api").start();
    }

    private String readHuggingFaceJson(String address) throws IOException {
        HttpURLConnection connection = null;
        InputStream input = null;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setRequestMethod("GET");
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(15000);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "ModelDock-Android/0.1");
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw new IOException("Hugging Face HTTP " + status);
            input = connection.getInputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (output.size() + read > 6 * 1024 * 1024) throw new IOException("پاسخ API بیش از حد بزرگ است");
                output.write(buffer, 0, read);
            }
            return output.toString("UTF-8");
        } finally {
            if (input != null) try { input.close(); } catch (IOException ignored) { }
            if (connection != null) connection.disconnect();
            try { output.close(); } catch (IOException ignored) { }
        }
    }

    private String errorEnvelope(String message) {
        JSONObject envelope = new JSONObject();
        try {
            envelope.put("ok", false);
            envelope.put("error", message == null ? "ارتباط با Hugging Face ناموفق بود" : message);
        } catch (Exception ignored) { }
        return envelope.toString();
    }

    private boolean isAllowedApiUrl(String value) {
        try {
            Uri uri = Uri.parse(value);
            String path = uri.getPath();
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "huggingface.co".equalsIgnoreCase(uri.getHost())
                    && (uri.getPort() == -1 || uri.getPort() == 443)
                    && path != null
                    && ("/api/models".equals(path) || path.startsWith("/api/models/"));
        } catch (Throwable ignored) {
            return false;
        }
    }

    @JavascriptInterface
    public long downloadModel(String url, String fileName, String modelId, boolean allowMobileData) {
        if (downloadManager == null || !isAllowedModelUrl(url)) return -1L;
        final PendingDownload request = new PendingDownload(url, cleanFileName(fileName), cleanLabel(modelId), allowMobileData);
        if (request.fileName.length() == 0) return -1L;

        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                && activity.checkSelfPermission(PERMISSION_WRITE) != PackageManager.PERMISSION_GRANTED) {
            pendingDownload = request;
            activity.runOnUiThread(() -> activity.requestPermissions(
                    new String[]{PERMISSION_WRITE}, REQUEST_WRITE_STORAGE));
            return -2L;
        }
        return enqueue(request);
    }

    private long enqueue(PendingDownload request) {
        try {
            Uri uri = Uri.parse(request.url);
            DownloadManager.Request download = new DownloadManager.Request(uri);
            download.setTitle("ModelDock · " + request.fileName);
            download.setDescription(request.modelId);
            download.setMimeType("application/octet-stream");
            download.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            download.setAllowedOverMetered(request.allowMobileData);
            download.setAllowedOverRoaming(false);
            download.setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS, "ModelDock/" + request.fileName);
            long id = downloadManager.enqueue(download);
            rememberDownload(id);
            return id;
        } catch (IllegalArgumentException | SecurityException e) {
            showToast("اندروید نتوانست پوشهٔ دانلود را آماده کند؛ فضای آزاد و مجوز ذخیره‌سازی را بررسی کن.");
            return -1L;
        } catch (Throwable e) {
            showToast("شروع دانلود ممکن نشد؛ دوباره امتحان کن.");
            return -1L;
        }
    }

    void onPermissionResult(int requestCode, int[] grantResults) {
        if (requestCode != REQUEST_WRITE_STORAGE) return;
        PendingDownload request = pendingDownload;
        pendingDownload = null;
        if (request == null) return;
        if (grantResults != null && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            long id = enqueue(request);
            if (id > 0) showToast("دانلود در Download/ModelDock شروع شد.");
        } else {
            showToast("برای ذخیرهٔ فایل، مجوز ذخیره‌سازی لازم است.");
        }
    }

    @JavascriptInterface
    public String getDownloads() {
        JSONArray result = new JSONArray();
        if (downloadManager == null) return result.toString();
        List<Long> ids = getRememberedIds();
        Collections.reverse(ids);
        for (Long id : ids) {
            if (id == null) continue;
            DownloadManager.Query query = new DownloadManager.Query().setFilterById(id);
            android.database.Cursor cursor = null;
            try {
                cursor = downloadManager.query(query);
                if (cursor == null || !cursor.moveToFirst()) continue;
                JSONObject item = new JSONObject();
                item.put("id", id);
                item.put("title", stringColumn(cursor, DownloadManager.COLUMN_TITLE));
                item.put("description", stringColumn(cursor, DownloadManager.COLUMN_DESCRIPTION));
                item.put("status", intColumn(cursor, DownloadManager.COLUMN_STATUS));
                item.put("reason", intColumn(cursor, DownloadManager.COLUMN_REASON));
                item.put("downloadedBytes", longColumn(cursor, DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                item.put("totalBytes", longColumn(cursor, DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                result.put(item);
            } catch (Throwable ignored) {
                // A removed/expired DownloadManager record should not break the list.
            } finally {
                if (cursor != null) cursor.close();
            }
        }
        return result.toString();
    }

    @JavascriptInterface
    public boolean openDownloaded(long id) {
        if (downloadManager == null || id <= 0) return false;
        try {
            Uri uri = downloadManager.getUriForDownloadedFile(id);
            if (uri == null) return false;
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("application/octet-stream");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.runOnUiThread(() -> {
                try {
                    activity.startActivity(Intent.createChooser(share, "انتقال فایل به برنامهٔ سازگار"));
                } catch (ActivityNotFoundException | SecurityException e) {
                    showToast("فایل در دانلودهاست؛ آن را از برنامهٔ فایل‌ها به موتور سازگار وارد کن.");
                }
            });
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            showToast("فایل در دانلودهاست؛ آن را از برنامهٔ فایل‌ها به موتور سازگار وارد کن.");
            return false;
        } catch (Throwable e) {
            return false;
        }
    }

    @JavascriptInterface
    public void openExternal(String url) {
        if (url == null) return;
        try {
            Uri uri = Uri.parse(url);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(scheme) || host == null || !isAllowedHost(host)) {
                showToast("برای امنیت، فقط پیوندهای HTTPS مجاز باز می‌شوند.");
                return;
            }
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            activity.runOnUiThread(() -> {
                try { activity.startActivity(intent); }
                catch (ActivityNotFoundException e) { showToast("مرورگری برای بازکردن پیوند پیدا نشد."); }
            });
        } catch (ActivityNotFoundException e) {
            showToast("مرورگری برای بازکردن پیوند پیدا نشد.");
        } catch (Throwable ignored) {
            showToast("بازکردن پیوند ممکن نشد.");
        }
    }

    private boolean isAllowedModelUrl(String value) {
        try {
            Uri uri = Uri.parse(value);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "huggingface.co".equalsIgnoreCase(uri.getHost())
                    && uri.getPath() != null
                    && uri.getPath().contains("/resolve/");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isAllowedHost(String host) {
        String normalized = host.toLowerCase(java.util.Locale.ROOT);
        return "huggingface.co".equals(normalized)
                || "hf.co".equals(normalized)
                || "github.com".equals(normalized)
                || "play.google.com".equals(normalized);
    }

    private String cleanFileName(String name) {
        if (name == null) return "";
        String safe = name.replaceAll("[^a-zA-Z0-9._-]", "_")
                .replaceAll("\\.{2,}", ".");
        if (safe.length() > 150) safe = safe.substring(0, 150);
        return safe;
    }

    private String cleanLabel(String value) {
        if (value == null) return "Hugging Face model";
        String safe = value.replaceAll("[\\p{Cntrl}]", " ").trim();
        return safe.length() > 180 ? safe.substring(0, 180) : safe;
    }

    private void rememberDownload(long id) {
        Set<String> ids = new HashSet<>(prefs.getStringSet(PREF_DOWNLOADS, new HashSet<>()));
        ids.add(Long.toString(id));
        prefs.edit().putStringSet(PREF_DOWNLOADS, ids).apply();
    }

    private List<Long> getRememberedIds() {
        Set<String> saved = prefs.getStringSet(PREF_DOWNLOADS, new HashSet<>());
        List<Long> ids = new ArrayList<>();
        for (String id : saved) {
            try { ids.add(Long.parseLong(id)); } catch (NumberFormatException ignored) { }
        }
        Collections.sort(ids);
        return ids;
    }

    private String stringColumn(android.database.Cursor cursor, String column) {
        int index = cursor.getColumnIndex(column);
        return index < 0 || cursor.isNull(index) ? "" : cursor.getString(index);
    }

    private int intColumn(android.database.Cursor cursor, String column) {
        int index = cursor.getColumnIndex(column);
        return index < 0 || cursor.isNull(index) ? 0 : cursor.getInt(index);
    }

    private long longColumn(android.database.Cursor cursor, String column) {
        int index = cursor.getColumnIndex(column);
        return index < 0 || cursor.isNull(index) ? 0L : cursor.getLong(index);
    }

    private String join(String[] values) {
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            if (result.length() > 0) result.append(',');
            result.append(value);
        }
        return result.toString();
    }

    private void showToast(String message) {
        activity.runOnUiThread(() -> Toast.makeText(activity, message, Toast.LENGTH_LONG).show());
    }

    private static final class PendingDownload {
        final String url;
        final String fileName;
        final String modelId;
        final boolean allowMobileData;

        PendingDownload(String url, String fileName, String modelId, boolean allowMobileData) {
            this.url = url;
            this.fileName = fileName;
            this.modelId = modelId;
            this.allowMobileData = allowMobileData;
        }
    }
}
