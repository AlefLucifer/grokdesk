package ai.arena.neonracer.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Supabase-backed global leaderboard client. All calls are asynchronous and
 * fail soft (callbacks receive ok=false) so the game works fully offline too.
 */
public final class Leaderboard {

    public static final class Entry {
        public String name = "?";
        public int score;
        public String mode = "sprint";
        public int distance;
    }

    public interface Callback {
        /** Invoked on a background thread. */
        void onResult(boolean ok, Entry[] top, int rankOrMinusOne);
    }

    private static final ExecutorService EXEC = Executors.newFixedThreadPool(2);

    private Leaderboard() {
    }

    public static void fetchTop(final Callback cb) {
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String url = Config.LEADERBOARD_URL
                            + "?select=name,score,mode,distance"
                            + "&order=score.desc&limit=" + Config.LEADERBOARD_LIMIT;
                    HttpURLConnection conn = open(url, "GET");
                    int code = conn.getResponseCode();
                    String body = read(code >= 200 && code < 300
                            ? conn.getInputStream() : conn.getErrorStream());
                    conn.disconnect();
                    if (code >= 200 && code < 300) {
                        cb.onResult(true, parse(body), -1);
                    } else {
                        cb.onResult(false, null, -1);
                    }
                } catch (Exception e) {
                    cb.onResult(false, null, -1);
                }
            }
        });
    }

    public static void submit(final String name, final int score, final String mode,
                              final int distance, final Callback cb) {
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject row = new JSONObject();
                    row.put("name", sanitize(name));
                    row.put("score", score);
                    row.put("mode", mode);
                    row.put("distance", distance);

                    HttpURLConnection conn = open(Config.LEADERBOARD_URL, "POST");
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/json");
                    conn.setRequestProperty("Prefer", "return=representation");
                    OutputStream os = conn.getOutputStream();
                    os.write(row.toString().getBytes(StandardCharsets.UTF_8));
                    os.flush();
                    os.close();
                    int code = conn.getResponseCode();
                    String body = read(code >= 200 && code < 300
                            ? conn.getInputStream() : conn.getErrorStream());
                    conn.disconnect();

                    int rank = -1;
                    boolean ok = code >= 200 && code < 300;
                    if (ok) {
                        // representation echo contains our row; rank resolved by a follow-up fetch
                        rank = fetchRank(name, score, mode);
                    }
                    cb.onResult(ok, null, rank);
                } catch (Exception e) {
                    cb.onResult(false, null, -1);
                }
            }
        });
    }

    private static int fetchRank(String name, int score, String mode) {
        try {
            String url = Config.LEADERBOARD_URL
                    + "?select=name,score&order=score.desc&limit=100";
            HttpURLConnection conn = open(url, "GET");
            int code = conn.getResponseCode();
            String body = read(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream());
            conn.disconnect();
            if (code < 200 || code >= 300) {
                return -1;
            }
            JSONArray arr = new JSONArray(body);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (o.optInt("score", -1) == score
                        && name.equals(o.optString("name", ""))) {
                    return i + 1;
                }
            }
        } catch (Exception ignored) {
            // fall through
        }
        return -1;
    }

    private static HttpURLConnection open(String url, String method) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(6000);
        conn.setRequestMethod(method);
        conn.setRequestProperty("apikey", Config.LEADERBOARD_KEY);
        conn.setRequestProperty("Authorization", "Bearer " + Config.LEADERBOARD_KEY);
        conn.setRequestProperty("Accept", "application/json");
        return conn;
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) {
            return "";
        }
        BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) {
            sb.append(line);
        }
        br.close();
        return sb.toString();
    }

    private static Entry[] parse(String body) throws Exception {
        JSONArray arr = new JSONArray(body);
        Entry[] out = new Entry[Math.min(arr.length(), Config.LEADERBOARD_LIMIT)];
        for (int i = 0; i < out.length; i++) {
            JSONObject o = arr.getJSONObject(i);
            Entry e = new Entry();
            e.name = o.optString("name", "?");
            e.score = o.optInt("score", 0);
            e.mode = o.optString("mode", "sprint");
            e.distance = o.optInt("distance", 0);
            out[i] = e;
        }
        return out;
    }

    private static String sanitize(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "RACER";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length() && sb.length() < Config.NAME_MAX; i++) {
            char ch = name.charAt(i);
            if ((ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z')
                    || (ch >= '0' && ch <= '9') || ch == '-' || ch == '_') {
                sb.append(ch);
            }
        }
        return sb.length() == 0 ? "RACER" : sb.toString();
    }
}
