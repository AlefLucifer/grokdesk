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
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.provider.OpenableColumns;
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
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import ai.arena.modeldock.runtime.LocalLlamaRuntime;

/** A deliberately small bridge: device facts, public model downloads, and safe external links. */
public final class ModelDockBridge {
    private static final int REQUEST_WRITE_STORAGE = 6041;
    private static final String PREFS = "modeldock_local";
    private static final String PREF_DOWNLOADS = "download_ids";
    private static final String PERMISSION_WRITE = Manifest.permission.WRITE_EXTERNAL_STORAGE;

    private final MainActivity activity;
    private final DownloadManager downloadManager;
    private final SharedPreferences prefs;
    private final ExecutorService runtimeExecutor = Executors.newSingleThreadExecutor(runnable ->
            new Thread(runnable, "modeldock-local-inference"));
    private final AtomicBoolean cancelGeneration = new AtomicBoolean(false);
    private PendingDownload pendingDownload;
    private LocalLlamaRuntime runtime;
    private ParcelFileDescriptor activeModelDescriptor;
    private volatile long activeDownloadId = -1L;
    private volatile String activeModelFileName = "";
    private boolean runtimeInitialized;
    private volatile boolean destroyed;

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
            long totalRamBytes = manager == null ? 0L : memory.totalMem;
            long availableRamBytes = manager == null ? 0L : memory.availMem;
            long freeStorageBytes = getFreeExternalStorageBytes();
            double totalRam = totalRamBytes / 1073741824d;
            double availableRam = availableRamBytes / 1073741824d;
            double freeStorage = freeStorageBytes / 1073741824d;

            String manufacturer = Build.MANUFACTURER == null ? "Android" : Build.MANUFACTURER;
            String model = Build.MODEL == null ? "دستگاه اندرویدی" : Build.MODEL;
            String deviceName = (manufacturer + " " + model).trim();
            result.put("deviceName", deviceName);
            result.put("totalRamGB", Math.round(totalRam * 10d) / 10d);
            result.put("availableRamGB", Math.round(availableRam * 10d) / 10d);
            result.put("freeStorageGB", Math.round(freeStorage * 10d) / 10d);
            result.put("availableRamBytes", availableRamBytes);
            result.put("freeStorageBytes", freeStorageBytes);
            result.put("androidApi", Build.VERSION.SDK_INT);
            result.put("abis", Build.SUPPORTED_ABIS == null ? "" : join(Build.SUPPORTED_ABIS));
            result.put("nativeRuntimeSupported", supportsNativeRuntime());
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
            connection.setRequestProperty("User-Agent", "ModelDock-Android/0.2");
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
    public long downloadModel(String url, String fileName, String modelId, boolean allowMobileData, long expectedBytes) {
        if (downloadManager == null || !isAllowedModelUrl(url)) return -1L;
        final PendingDownload request = new PendingDownload(url, cleanFileName(fileName), cleanLabel(modelId), allowMobileData, expectedBytes);
        if (request.fileName.length() == 0) return -1L;
        if (!hasDownloadStorage(request.expectedBytes)) {
            showToast("فضای آزاد فعلی برای این فایل و حاشیهٔ ایمنی کافی نیست؛ ابتدا فضای دستگاه را خالی کن.");
            return -1L;
        }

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
        if (!hasDownloadStorage(request.expectedBytes)) {
            showToast("فضای آزاد فعلی برای این فایل و حاشیهٔ ایمنی کافی نیست؛ ابتدا فضای دستگاه را خالی کن.");
            return -1L;
        }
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
                String title = stringColumn(cursor, DownloadManager.COLUMN_TITLE);
                String fileName = fileNameFromTitle(title);
                item.put("title", title);
                item.put("fileName", fileName);
                item.put("isGguf", fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".gguf"));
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
    public String getLocalRuntimeState() {
        JSONObject state = new JSONObject();
        try {
            state.put("supported", supportsNativeRuntime());
            state.put("loaded", activeDownloadId > 0L);
            state.put("downloadId", activeDownloadId);
            state.put("fileName", activeModelFileName);
            state.put("availableRamBytes", getAvailableRamBytes());
            state.put("totalRamBytes", getTotalRamBytes());
            state.put("freeStorageBytes", getFreeExternalStorageBytes());
        } catch (Exception ignored) { }
        return state.toString();
    }

    @JavascriptInterface
    public void loadDownloadedModel(long id, int requestId) {
        if (!isValidRequestId(requestId)) return;
        if (!supportsNativeRuntime()) {
            deliverRuntimeError(requestId, "اجرای محلی این نسخه فقط روی Android arm64 پشتیبانی می‌شود.");
            return;
        }
        if (id <= 0L || !getRememberedIds().contains(id)) {
            deliverRuntimeError(requestId, "دانلود متعلق به ModelDock نیست یا دیگر در دسترس نیست.");
            return;
        }
        try {
            runtimeExecutor.execute(() -> loadDownloadedModelOnWorker(id, requestId));
        } catch (RuntimeException error) {
            deliverRuntimeError(requestId, "صف اجرای مدل‌یار آماده نیست؛ برنامه را دوباره باز کن.");
        }
    }

    private void loadDownloadedModelOnWorker(long id, int requestId) {
        ParcelFileDescriptor descriptor = null;
        boolean nativeModelAttempted = false;
        try {
            if (destroyed) throw new IllegalStateException("برنامه در حال بسته‌شدن است.");
            DownloadManager.Query query = new DownloadManager.Query().setFilterById(id);
            android.database.Cursor cursor = null;
            int status;
            long fileBytes;
            String title;
            try {
                cursor = downloadManager.query(query);
                if (cursor == null || !cursor.moveToFirst()) throw new IllegalStateException("رکورد دانلود پیدا نشد.");
                status = intColumn(cursor, DownloadManager.COLUMN_STATUS);
                fileBytes = longColumn(cursor, DownloadManager.COLUMN_TOTAL_SIZE_BYTES);
                title = stringColumn(cursor, DownloadManager.COLUMN_TITLE);
            } finally {
                if (cursor != null) cursor.close();
            }
            if (status != DownloadManager.STATUS_SUCCESSFUL) {
                throw new IllegalStateException("فایل هنوز کامل دانلود نشده است.");
            }
            Uri uri = downloadManager.getUriForDownloadedFile(id);
            if (uri == null) throw new IllegalStateException("فایل دانلودشده پیدا نشد؛ دانلودها را تازه‌سازی کن.");
            String fileName = queryDisplayName(uri);
            if (fileName.length() == 0) fileName = fileNameFromTitle(title);
            if (!fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".gguf")) {
                throw new IllegalStateException("فعلاً فقط مدل‌های گفت‌وگوی تک‌فایلی با فرمت GGUF اجرا می‌شوند.");
            }
            if (fileName.matches("(?i).*(?:-\\d{5}-of-\\d{5}|model-\\d+-of-\\d+).*\\.gguf$")) {
                throw new IllegalStateException("این مدل چندبخشی است؛ یک shard به‌تنهایی مدل کامل نیست و در این نسخه اجرا نمی‌شود.");
            }
            descriptor = activity.getContentResolver().openFileDescriptor(uri, "r");
            if (descriptor == null) throw new IllegalStateException("اندروید نتوانست فایل را برای خواندن باز کند.");
            long descriptorBytes = descriptor.getStatSize();
            if (descriptorBytes > 0L) fileBytes = descriptorBytes;
            long freeStorage = getFreeExternalStorageBytes();
            if (freeStorage < 256L * 1024L * 1024L) {
                throw new IllegalStateException("کمتر از 256 MB فضای آزاد باقی مانده است؛ برای پایداری کمی فضا خالی کن.");
            }

            // Release the previous model before measuring available RAM for a model switch.
            unloadLoadedModelOnWorker();
            android.app.ActivityManager.MemoryInfo memory = readMemoryInfo();
            long requiredRam = estimateRequiredRam(fileBytes);
            if (memory == null || memory.lowMemory || memory.availMem < requiredRam) {
                long available = memory == null ? 0L : memory.availMem;
                throw new IllegalStateException("RAM آزاد فعلی حدود " + formatBytes(available)
                        + " است؛ این مدل برای شروع حدود " + formatBytes(requiredRam)
                        + " RAM آزاد نیاز دارد. برنامه‌های دیگر را ببند و دوباره تلاش کن.");
            }

            if (runtime == null) runtime = new LocalLlamaRuntime();
            if (!runtimeInitialized) {
                runtime.initialize(activity.getApplicationContext());
                runtimeInitialized = true;
            }
            cancelGeneration.set(false);
            nativeModelAttempted = true;
            if (runtime.loadModelFromFd(descriptor.getFd()) != 0) {
                throw new IllegalStateException("خواندن این فایل GGUF ناموفق بود؛ فایل را از منبع معتبر دوباره دریافت کن.");
            }
            if (runtime.prepareModel() != 0) {
                throw new IllegalStateException("حافظهٔ لازم برای آماده‌سازی مدل فراهم نشد.");
            }
            if (runtime.setSystemPrompt("به زبان پیام کاربر پاسخ بده. اگر مطمئن نیستی، شفاف بگو.") != 0) {
                throw new IllegalStateException("قالب گفت‌وگوی این مدل آماده نشد.");
            }

            String systemInfo = runtime.getSystemInfo();
            activeModelDescriptor = descriptor;
            descriptor = null;
            activeDownloadId = id;
            activeModelFileName = fileName;
            JSONObject result = new JSONObject();
            result.put("ok", true);
            result.put("fileName", fileName);
            result.put("sizeBytes", fileBytes);
            result.put("availableRamBytes", memory.availMem);
            result.put("estimatedRequiredRamBytes", requiredRam);
            result.put("systemInfo", systemInfo);
            deliverRuntimeEvent(requestId, result);
        } catch (Throwable error) {
            if (nativeModelAttempted && runtime != null) {
                try { runtime.unloadModel(); } catch (Throwable ignored) { }
            }
            if (activeModelDescriptor != null) {
                try { activeModelDescriptor.close(); } catch (Exception ignored) { }
                activeModelDescriptor = null;
            }
            activeDownloadId = -1L;
            activeModelFileName = "";
            deliverRuntimeError(requestId, error.getMessage() == null
                    ? "بارگذاری مدل ناموفق بود؛ فایل و حافظهٔ آزاد دستگاه را بررسی کن." : error.getMessage());
        } finally {
            if (descriptor != null) try { descriptor.close(); } catch (Exception ignored) { }
        }
    }

    @JavascriptInterface
    public void generateLocalReply(String prompt, int maxTokens, int requestId) {
        if (!isValidRequestId(requestId)) return;
        if (prompt == null || prompt.trim().length() == 0 || prompt.length() > 12000) {
            deliverRuntimeError(requestId, "پیام باید بین 1 تا 12,000 نویسه باشد.");
            return;
        }
        try {
            runtimeExecutor.execute(() -> generateLocalReplyOnWorker(prompt.trim(), maxTokens, requestId));
        } catch (RuntimeException error) {
            deliverRuntimeError(requestId, "صف اجرای مدل‌یار آماده نیست؛ دوباره تلاش کن.");
        }
    }

    private void generateLocalReplyOnWorker(String prompt, int maxTokens, int requestId) {
        LocalLlamaRuntime current = runtime;
        if (destroyed || current == null || activeDownloadId <= 0L) {
            deliverRuntimeError(requestId, "اول یک مدل GGUF را در آزمایشگاه محلی بارگذاری کن.");
            return;
        }
        cancelGeneration.set(false);
        StringBuilder pending = new StringBuilder();
        long lastFlush = android.os.SystemClock.elapsedRealtime();
        int predictionLength = Math.max(16, Math.min(512, maxTokens));
        try {
            if (current.submitPrompt(prompt, predictionLength) != 0) {
                throw new IllegalStateException("پیام با قالب این مدل سازگار نبود؛ مدل دیگری را امتحان کن.");
            }
            while (!cancelGeneration.get()) {
                String token = current.nextToken();
                if (token == null) break;
                if (!token.isEmpty()) pending.append(token);
                long now = android.os.SystemClock.elapsedRealtime();
                if (pending.length() >= 24 || (pending.length() > 0 && now - lastFlush >= 180L)) {
                    deliverRuntimeChunk(requestId, pending.toString());
                    pending.setLength(0);
                    lastFlush = now;
                }
            }
            if (pending.length() > 0) deliverRuntimeChunk(requestId, pending.toString());
            current.finishCurrentGeneration();
            JSONObject done = new JSONObject();
            done.put("type", "done");
            done.put("ok", true);
            done.put("cancelled", cancelGeneration.get());
            deliverRuntimeEvent(requestId, done);
        } catch (Throwable error) {
            try { current.finishCurrentGeneration(); } catch (Throwable ignored) { }
            deliverRuntimeError(requestId, error.getMessage() == null
                    ? "تولید پاسخ متوقف شد؛ حافظهٔ آزاد دستگاه را بررسی کن." : error.getMessage());
        } finally {
            cancelGeneration.set(false);
        }
    }

    @JavascriptInterface
    public void cancelLocalGeneration() {
        cancelGeneration.set(true);
    }

    @JavascriptInterface
    public void resetLocalConversation(int requestId) {
        if (!isValidRequestId(requestId)) return;
        cancelGeneration.set(true);
        try {
            runtimeExecutor.execute(() -> {
                JSONObject result = new JSONObject();
                try {
                    if (runtime == null || activeDownloadId <= 0L
                            || runtime.setSystemPrompt("به زبان پیام کاربر پاسخ بده. اگر مطمئن نیستی، شفاف بگو.") != 0) {
                        throw new IllegalStateException("بازنشانی گفت‌وگوی مدل ممکن نشد.");
                    }
                    result.put("type", "done");
                    result.put("ok", true);
                    deliverRuntimeEvent(requestId, result);
                } catch (Throwable error) {
                    deliverRuntimeError(requestId, error.getMessage());
                }
            });
        } catch (RuntimeException error) {
            deliverRuntimeError(requestId, "صف اجرای مدل‌یار آماده نیست؛ دوباره تلاش کن.");
        }
    }

    @JavascriptInterface
    public void unloadLocalModel(int requestId) {
        if (!isValidRequestId(requestId)) return;
        cancelGeneration.set(true);
        try {
            runtimeExecutor.execute(() -> {
                unloadLoadedModelOnWorker();
                JSONObject result = new JSONObject();
                try {
                    result.put("type", "done");
                    result.put("ok", true);
                } catch (Exception ignored) { }
                deliverRuntimeEvent(requestId, result);
            });
        } catch (RuntimeException error) {
            deliverRuntimeError(requestId, "آزادکردن مدل ممکن نشد؛ برنامه را دوباره باز کن.");
        }
    }

    private void unloadLoadedModelOnWorker() {
        if (runtime != null && runtimeInitialized && (activeDownloadId > 0L || activeModelDescriptor != null)) {
            try { runtime.unloadModel(); } catch (Throwable ignored) { }
        }
        if (activeModelDescriptor != null) {
            try { activeModelDescriptor.close(); } catch (Exception ignored) { }
            activeModelDescriptor = null;
        }
        activeDownloadId = -1L;
        activeModelFileName = "";
    }

    private void deliverRuntimeChunk(int requestId, String text) {
        JSONObject event = new JSONObject();
        try {
            event.put("type", "chunk");
            event.put("text", text);
        } catch (Exception ignored) { return; }
        deliverRuntimeEvent(requestId, event);
    }

    private void deliverRuntimeError(int requestId, String message) {
        JSONObject event = new JSONObject();
        try {
            event.put("type", "error");
            event.put("ok", false);
            event.put("error", message == null ? "اجرای مدل ناموفق بود." : message);
        } catch (Exception ignored) { return; }
        deliverRuntimeEvent(requestId, event);
    }

    private void deliverRuntimeEvent(int requestId, JSONObject event) {
        activity.deliverApiResult(requestId, event.toString());
    }

    private boolean isValidRequestId(int requestId) {
        return requestId >= 1 && requestId <= 1000000;
    }

    private boolean supportsNativeRuntime() {
        return Build.SUPPORTED_ABIS != null && Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a");
    }

    private android.app.ActivityManager.MemoryInfo readMemoryInfo() {
        android.app.ActivityManager manager = (android.app.ActivityManager)
                activity.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) return null;
        android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        return info;
    }

    private long getAvailableRamBytes() {
        android.app.ActivityManager.MemoryInfo memory = readMemoryInfo();
        return memory == null ? 0L : memory.availMem;
    }

    private long getTotalRamBytes() {
        android.app.ActivityManager.MemoryInfo memory = readMemoryInfo();
        return memory == null ? 0L : memory.totalMem;
    }

    private long getFreeExternalStorageBytes() {
        try {
            StatFs stat = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
            return stat.getAvailableBytes();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private boolean hasDownloadStorage(long expectedBytes) {
        if (expectedBytes <= 0L) return true;
        long freeBytes = getFreeExternalStorageBytes();
        long reserve = 128L * 1024L * 1024L;
        return freeBytes > 0L && expectedBytes <= Long.MAX_VALUE - reserve
                && expectedBytes + reserve <= freeBytes;
    }

    private long estimateRequiredRam(long fileBytes) {
        long baseline = 768L * 1024L * 1024L;
        long scaled = fileBytes > (Long.MAX_VALUE - baseline) / 12L
                ? Long.MAX_VALUE : (fileBytes * 12L) / 10L + 384L * 1024L * 1024L;
        return Math.max(baseline, scaled);
    }

    private String formatBytes(long bytes) {
        if (bytes <= 0L) return "نامشخص";
        double gib = bytes / 1073741824d;
        return String.format(java.util.Locale.ROOT, "%.1f GB", gib);
    }

    private String queryDisplayName(Uri uri) {
        android.database.Cursor cursor = null;
        try {
            cursor = activity.getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0 && !cursor.isNull(index)) return cursor.getString(index);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return "";
    }

    private String fileNameFromTitle(String title) {
        if (title == null) return "";
        String prefix = "ModelDock · ";
        return title.startsWith(prefix) ? title.substring(prefix.length()) : title;
    }

    public void destroy() {
        destroyed = true;
        cancelGeneration.set(true);
        try {
            runtimeExecutor.execute(() -> {
                unloadLoadedModelOnWorker();
                if (runtime != null && runtimeInitialized) {
                    try { runtime.shutdownRuntime(); } catch (Throwable ignored) { }
                }
                runtimeInitialized = false;
            });
            runtimeExecutor.shutdown();
        } catch (RuntimeException ignored) {
            runtimeExecutor.shutdownNow();
        }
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
        final long expectedBytes;

        PendingDownload(String url, String fileName, String modelId, boolean allowMobileData, long expectedBytes) {
            this.url = url;
            this.fileName = fileName;
            this.modelId = modelId;
            this.allowMobileData = allowMobileData;
            this.expectedBytes = Math.max(0L, expectedBytes);
        }
    }
}
