package ai.arena.neonracer.audio;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Procedurally generated sound effects (no asset files): UI clicks, crashes,
 * nitro, engine loop with speed-based pitch, and police siren.
 */
public final class SoundManager {

    public static final int S_CLICK = 0;
    public static final int S_GO = 1;
    public static final int S_CHECK = 2;
    public static final int S_NEAR = 3;
    public static final int S_CRASH = 4;
    public static final int S_NITRO = 5;
    public static final int S_HEAT = 6;
    public static final int S_FINISH = 7;
    public static final int S_ENGINE = 8;
    public static final int S_SIREN = 9;
    private static final int S_COUNT = 10;

    private static final int SR = 22050;

    private final SoundPool pool;
    private final int[] ids = new int[S_COUNT];
    private boolean loaded;
    private volatile boolean muted;

    private int engineStream;
    private boolean engineOn;
    private float engineRate = 1f;

    private int sirenStream;
    private boolean sirenOn;

    private interface Sample {
        double value(double t, double dur);
    }

    public SoundManager(Context ctx) {
        pool = new SoundPool.Builder()
                .setMaxStreams(6)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                .build();
        try {
            File dir = new File(ctx.getCacheDir(), "sfx");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            ids[S_CLICK] = pool.load(write(dir, "click.wav",
                    render(0.07f, new Sample() {
                        @Override
                        public double value(double t, double dur) {
                            return Math.sin(2 * Math.PI * 880 * t) * Math.exp(-t * 55) * 0.55;
                        }
                    })), 1);
            ids[S_GO] = pool.load(write(dir, "go.wav",
                    render(0.5f, new Sample() {
                        @Override
                        public double value(double t, double dur) {
                            double env = Math.exp(-t * 5.0);
                            return (Math.sin(2 * Math.PI * 660 * t)
                                    + Math.sin(2 * Math.PI * 880 * t)) * 0.30 * env;
                        }
                    })), 1);
            ids[S_CHECK] = pool.load(write(dir, "check.wav",
                    render(0.35f, new Sample() {
                        @Override
                        public double value(double t, double dur) {
                            // rising chirp 700 -> 1500 Hz
                            double f0 = 700, f1 = 1500;
                            double phase = 2 * Math.PI * (f0 * t + (f1 - f0) * t * t / (2 * dur));
                            return Math.sin(phase) * Math.exp(-t * 7) * 0.55;
                        }
                    })), 1);
            ids[S_NEAR] = pool.load(write(dir, "near.wav",
                    render(0.22f, new Sample() {
                        @Override
                        public double value(double t, double dur) {
                            return (Math.sin(2 * Math.PI * 1500 * t) * Math.exp(-t * 22)
                                    + 0.4 * Math.sin(2 * Math.PI * 3000 * t) * Math.exp(-t * 30)) * 0.5;
                        }
                    })), 1);
            ids[S_CRASH] = pool.load(write(dir, "crash.wav",
                    render(0.55f, new Sample() {
                        @Override
                        public double value(double t, double dur) {
                            double sq = Math.sin(2 * Math.PI * 70 * t) >= 0 ? 1 : -1;
                            double noise = pseudoNoise(t * SR) * Math.exp(-t * 16);
                            return sq * Math.exp(-t * 7) * 0.7 + noise * 0.7;
                        }
                    })), 1);
            ids[S_NITRO] = pool.load(write(dir, "nitro.wav",
                    render(0.75f, new Sample() {
                        @Override
                        public double value(double t, double dur) {
                            double f0 = 350, f1 = 1900;
                            double phase = 2 * Math.PI * (f0 * t + (f1 - f0) * t * t / (2 * dur));
                            double whoosh = Math.sin(phase) * Math.exp(-t * 4.5) * 0.35;
                            double air = pseudoNoise(t * SR) * Math.exp(-t * 6) * 0.4;
                            return whoosh + air;
                        }
                    })), 1);
            ids[S_HEAT] = pool.load(write(dir, "heat.wav",
                    render(0.55f, new Sample() {
                        @Override
                        public double value(double t, double dur) {
                            double mod = Math.sin(2 * Math.PI * 5.5 * t);
                            double sig = Math.sin(2 * Math.PI * 780 * t + 2.4 * mod);
                            double env = t < 0.4 ? 1.0 : Math.exp(-(t - 0.4) * 18);
                            return sig * env * 0.55;
                        }
                    })), 1);
            ids[S_FINISH] = pool.load(write(dir, "finish.wav",
                    render(1.1f, new Sample() {
                        @Override
                        public double value(double t, double dur) {
                            double f0 = 540, f1 = 90;
                            double phase = 2 * Math.PI * (f0 * t - (f0 - f1) * t * t / (2 * dur));
                            double sq = Math.sin(phase) >= 0 ? 1 : -1;
                            return (0.55 * Math.sin(phase) + 0.25 * sq) * Math.exp(-t * 2.4);
                        }
                    })), 1);
            ids[S_ENGINE] = pool.load(write(dir, "engine.wav",
                    render(1.0f, new Sample() {
                        @Override
                        public double value(double t, double dur) {
                            double v = 0;
                            for (int k = 1; k <= 8; k++) {
                                v += Math.sin(2 * Math.PI * 55 * k * t) / k;
                            }
                            v *= 0.55;
                            v += Math.sin(2 * Math.PI * 55 * t) * 0.35;
                            double wobble = 1.0 + 0.08 * Math.sin(2 * Math.PI * 4 * t);
                            return v * wobble * 0.8;
                        }
                    })), 1);
            ids[S_SIREN] = pool.load(write(dir, "siren.wav",
                    render(1.6f, new Sample() {
                        @Override
                        public double value(double t, double dur) {
                            double sig = Math.sin(2 * Math.PI * 820 * t
                                    + 2.3 * Math.sin(2 * Math.PI * (1.0 / 0.8) * t));
                            return sig * 0.42;
                        }
                    })), 1);
            loaded = true;
        } catch (Throwable t) {
            loaded = false;
        }
    }

    // ------------------------------------------------------------- playback

    public void play(int slot, float volume, float rate) {
        if (!loaded || muted || slot < 0 || slot >= S_COUNT) {
            return;
        }
        pool.play(ids[slot], volume, volume, 1, 0, rate);
    }

    public void setEngine(boolean on, float speedPct) {
        if (!loaded) {
            return;
        }
        if (muted) {
            if (engineOn) {
                pool.stop(engineStream);
                engineOn = false;
            }
            return;
        }
        if (on && !engineOn) {
            engineRate = rateFor(speedPct);
            engineStream = pool.play(ids[S_ENGINE], 0.30f, 0.30f, 1, -1, engineRate);
            engineOn = engineStream != 0;
        } else if (!on && engineOn) {
            pool.stop(engineStream);
            engineOn = false;
        } else if (on && engineOn) {
            float r = rateFor(speedPct);
            if (Math.abs(r - engineRate) > 0.04f) {
                pool.setRate(engineStream, r);
                engineRate = r;
            }
        }
    }

    private static float rateFor(float speedPct) {
        float r = 0.55f + speedPct * 1.45f;
        return r < 0.5f ? 0.5f : (r > 2.0f ? 2.0f : r);
    }

    public void setSiren(boolean on, float intensity) {
        if (!loaded) {
            return;
        }
        if (muted) {
            if (sirenOn) {
                pool.stop(sirenStream);
                sirenOn = false;
            }
            return;
        }
        if (on && !sirenOn) {
            float v = 0.18f + 0.40f * intensity;
            sirenStream = pool.play(ids[S_SIREN], v, v, 2, -1, 1f);
            sirenOn = sirenStream != 0;
        } else if (!on && sirenOn) {
            pool.stop(sirenStream);
            sirenOn = false;
        } else if (on && sirenOn) {
            float v = 0.18f + 0.40f * intensity;
            pool.setVolume(sirenStream, v, v);
        }
    }

    public void setMuted(boolean m) {
        muted = m;
        if (m) {
            if (engineOn) {
                pool.stop(engineStream);
                engineOn = false;
            }
            if (sirenOn) {
                pool.stop(sirenStream);
                sirenOn = false;
            }
        }
    }

    public void release() {
        try {
            pool.release();
        } catch (Throwable ignored) {
            // ignore
        }
        loaded = false;
    }

    // ------------------------------------------------------------- synthesis

    private static String write(File dir, String name, byte[] wav) throws Exception {
        File f = new File(dir, name);
        if (!f.exists() || f.length() <= 44) {
            FileOutputStream os = new FileOutputStream(f);
            os.write(wav);
            os.close();
        }
        return f.getAbsolutePath();
    }

    private static byte[] render(float durSec, Sample gen) {
        int n = (int) (SR * durSec);
        byte[] out = new byte[44 + n * 2];
        // RIFF header
        putStr(out, 0, "RIFF");
        putU32(out, 4, 36 + n * 2);
        putStr(out, 8, "WAVE");
        putStr(out, 12, "fmt ");
        putU32(out, 16, 16);
        putU16(out, 20, 1);          // PCM
        putU16(out, 22, 1);          // mono
        putU32(out, 24, SR);
        putU32(out, 28, SR * 2);     // byte rate
        putU16(out, 32, 2);          // block align
        putU16(out, 34, 16);         // bits
        putStr(out, 36, "data");
        putU32(out, 40, n * 2);

        for (int i = 0; i < n; i++) {
            double t = i / (double) SR;
            double v = gen.value(t, durSec);
            if (v > 1.0) {
                v = 1.0;
            } else if (v < -1.0) {
                v = -1.0;
            }
            short s = (short) (v * 32767.0);
            out[44 + i * 2] = (byte) (s & 0xFF);
            out[44 + i * 2 + 1] = (byte) ((s >> 8) & 0xFF);
        }
        return out;
    }

    private static double pseudoNoise(double x) {
        double v = Math.sin(x * 12.9898) * 43758.5453;
        return (v - Math.floor(v)) * 2.0 - 1.0;
    }

    private static void putStr(byte[] b, int off, String s) {
        for (int i = 0; i < s.length(); i++) {
            b[off + i] = (byte) s.charAt(i);
        }
    }

    private static void putU32(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >> 8) & 0xFF);
        b[off + 2] = (byte) ((v >> 16) & 0xFF);
        b[off + 3] = (byte) ((v >> 24) & 0xFF);
    }

    private static void putU16(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >> 8) & 0xFF);
    }
}
