package ai.arena.neonracer;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import ai.arena.neonracer.audio.SoundManager;
import ai.arena.neonracer.core.CarSpec;
import ai.arena.neonracer.core.GameCore;
import ai.arena.neonracer.core.Input;
import ai.arena.neonracer.core.Leaderboard;
import ai.arena.neonracer.render.Renderer;
import ai.arena.neonracer.ui.Controls;

/**
 * Game host: owns the render loop, input routing, screen (menu) state,
 * persistence and leaderboard integration.
 */
public class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {

    public final GameCore core = new GameCore();
    public final Renderer renderer = new Renderer();
    public final Input input = new Input();

    public Controls.Screen screen = Controls.Screen.MENU;
    public List<Controls.Button> buttons = Collections.emptyList();
    public int pressedButton = -1;

    public int selectedCar;
    public int bank;
    public int bestScore;
    public int bestDistance;
    public boolean[] unlocked = {true, false, false};
    public boolean soundOn = true;
    public String playerName = "RACER";

    public boolean newRecord;
    /** -2 idle, -1 submitting, >=0 global rank, -3 failed/offline. */
    public volatile int submitRank = -2;
    public volatile boolean lbLoading;
    public volatile Renderer.LeaderboardRow[] lbRows;

    private SoundManager sounds;
    private SharedPreferences prefs;
    private Vibrator vibrator;

    private Thread thread;
    private volatile boolean running;
    private volatile boolean hostPaused;
    private volatile boolean surfaceReady;
    private volatile int pendingAction = -1;

    private int vw = 1;
    private int vh = 1;
    private long lastNanos;

    private final Map<Integer, Integer> pointerCtrl = new HashMap<Integer, Integer>();

    public GameView(Context context) {
        super(context);
        getHolder().addCallback(this);
        setFocusable(true);
        setFocusableInTouchMode(true);
        prefs = context.getSharedPreferences("neonracer", Context.MODE_PRIVATE);
        loadPrefs();
        sounds = new SoundManager(context);
        sounds.setMuted(!soundOn);
        vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        core.carIdx = selectedCar;
        rebuildButtons();
    }

    // ============================================================ persistence

    private void loadPrefs() {
        bank = prefs.getInt("bank", 0);
        bestScore = prefs.getInt("best", 0);
        bestDistance = prefs.getInt("bestDist", 0);
        int mask = prefs.getInt("mask", 1);
        for (int i = 0; i < unlocked.length; i++) {
            unlocked[i] = (mask & (1 << i)) != 0;
        }
        unlocked[0] = true;
        selectedCar = prefs.getInt("car", 0);
        if (selectedCar < 0 || selectedCar >= CarSpec.ALL.length || !unlocked[selectedCar]) {
            selectedCar = 0;
        }
        soundOn = prefs.getBoolean("sound", true);
        playerName = prefs.getString("name", "");
        if (playerName.isEmpty()) {
            int suffix = 1000 + new Random().nextInt(9000);
            playerName = "RACER-" + suffix;
            prefs.edit().putString("name", playerName).apply();
        }
    }

    private void savePrefs() {
        int mask = 0;
        for (int i = 0; i < unlocked.length; i++) {
            if (unlocked[i]) {
                mask |= (1 << i);
            }
        }
        prefs.edit()
                .putInt("bank", bank)
                .putInt("best", bestScore)
                .putInt("bestDist", bestDistance)
                .putInt("mask", mask)
                .putInt("car", selectedCar)
                .putBoolean("sound", soundOn)
                .putString("name", playerName)
                .apply();
    }

    // ================================================================ thread

    private void startThread() {
        if (thread != null) {
            return;
        }
        running = true;
        lastNanos = 0;
        thread = new Thread(this, "neon-racer-loop");
        thread.start();
    }

    private void stopThread() {
        running = false;
        Thread t = thread;
        thread = null;
        if (t != null) {
            try {
                t.join(600);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        surfaceReady = true;
        startThread();
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (width > 0 && height > 0) {
            vw = width;
            vh = height;
            rebuildButtons();
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        surfaceReady = false;
        stopThread();
    }

    @Override
    public void run() {
        while (running) {
            if (hostPaused || !surfaceReady) {
                try {
                    Thread.sleep(80);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
                continue;
            }

            long now = System.nanoTime();
            float dt = lastNanos == 0L ? 0.016f : (now - lastNanos) / 1_000_000_000f;
            lastNanos = now;
            if (dt < 0f) {
                dt = 0f;
            }
            if (dt > 0.05f) {
                dt = 0.05f;
            }

            int act = pendingAction;
            pendingAction = -1;
            if (act != -1) {
                performAction(act);
            }

            tick(dt);

            SurfaceHolder holder = getHolder();
            Canvas cv = null;
            try {
                cv = holder.lockCanvas();
                if (cv != null) {
                    renderer.render(cv, this);
                }
            } catch (Throwable ignored) {
                // surface raced with a resize; skip the frame
            } finally {
                if (cv != null) {
                    try {
                        holder.unlockCanvasAndPost(cv);
                    } catch (Throwable ignored) {
                        // ignore
                    }
                }
            }

            long elapsed = System.nanoTime() - now;
            long sleepMs = (16_666_667L - elapsed) / 1_000_000L;
            if (sleepMs > 0L) {
                try {
                    Thread.sleep(sleepMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private void tick(float dt) {
        switch (screen) {
            case RACE:
                core.update(dt, input);
                drainEvents();
                updateEngineSound();
                break;
            case PAUSE:
                break;
            case RESULT:
                core.update(dt, input);
                drainEvents();
                break;
            default:
                core.update(dt, input);
                updateEngineSound();
                break;
        }
    }

    private void updateEngineSound() {
        boolean racing = screen == Controls.Screen.RACE
                && core.phase == GameCore.PHASE_RACING;
        if (racing) {
            sounds.setEngine(true, core.speed / core.topSpeed());
        } else {
            sounds.setEngine(false, 0f);
        }
        boolean siren = racing && core.mode == GameCore.MODE_WANTED && core.copCount > 0;
        sounds.setSiren(siren, core.heat / 5f);
    }

    private void drainEvents() {
        int ev;
        while ((ev = core.pollEvent()) != GameCore.EV_NONE) {
            switch (ev) {
                case GameCore.EV_GO:
                    sounds.play(SoundManager.S_GO, 0.9f, 1f);
                    break;
                case GameCore.EV_CHECKPOINT:
                    sounds.play(SoundManager.S_CHECK, 0.8f, 1f);
                    break;
                case GameCore.EV_NEARMISS:
                    sounds.play(SoundManager.S_NEAR, 0.7f, 1f);
                    break;
                case GameCore.EV_CRASH:
                    sounds.play(SoundManager.S_CRASH, 0.9f, 1f);
                    vibrate(70);
                    break;
                case GameCore.EV_HEAT:
                    sounds.play(SoundManager.S_HEAT, 0.9f, 1f);
                    vibrate(45);
                    break;
                case GameCore.EV_NITRO:
                    sounds.play(SoundManager.S_NITRO, 0.8f, 1f);
                    break;
                case GameCore.EV_FINISH:
                    onFinish();
                    break;
                default:
                    break;
            }
        }
    }

    private void vibrate(final int ms) {
        if (vibrator == null) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(ms,
                        VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(ms);
            }
        } catch (Throwable ignored) {
            // some devices disallow vibration
        }
    }

    // ============================================================ transitions

    private void setScreen(Controls.Screen s) {
        screen = s;
        pressedButton = -1;
        rebuildButtons();
    }

    private void rebuildButtons() {
        buttons = Controls.buttons(screen, vw, vh,
                unlocked[0], unlocked[1], unlocked[2], selectedCar);
    }

    private void startRace(int mode) {
        core.startRace(mode, selectedCar);
        submitRank = -2;
        newRecord = false;
        sounds.setEngine(false, 0f);
        sounds.setSiren(false, 0f);
        input.clear();
        pointerCtrl.clear();
        setScreen(Controls.Screen.RACE);
    }

    private void toMenu() {
        core.toAttract();
        sounds.setEngine(false, 0f);
        sounds.setSiren(false, 0f);
        input.clear();
        pointerCtrl.clear();
        setScreen(Controls.Screen.MENU);
    }

    private void openOnline() {
        setScreen(Controls.Screen.LEADERBOARD);
        lbLoading = true;
        lbRows = null;
        Leaderboard.fetchTop(new Leaderboard.Callback() {
            @Override
            public void onResult(boolean ok, Leaderboard.Entry[] top, int rank) {
                if (!ok || top == null) {
                    lbRows = new Renderer.LeaderboardRow[0];
                } else {
                    Renderer.LeaderboardRow[] rows = new Renderer.LeaderboardRow[top.length];
                    for (int i = 0; i < top.length; i++) {
                        Renderer.LeaderboardRow r = new Renderer.LeaderboardRow();
                        r.name = top[i].name;
                        r.score = top[i].score;
                        r.mine = playerName.equals(top[i].name);
                        rows[i] = r;
                    }
                    lbRows = rows;
                }
                lbLoading = false;
            }
        });
    }

    private void onFinish() {
        GameCore g = core;
        newRecord = g.score > bestScore;
        bank += Math.max(0, g.score);
        if (g.score > bestScore) {
            bestScore = g.score;
        }
        int dist = (int) g.distanceMeters();
        if (dist > bestDistance) {
            bestDistance = dist;
        }
        for (int i = 1; i < CarSpec.ALL.length; i++) {
            if (!unlocked[i] && bank >= CarSpec.ALL[i].unlockCost) {
                unlocked[i] = true;
            }
        }
        savePrefs();

        sounds.setEngine(false, 0f);
        sounds.setSiren(false, 0f);

        submitRank = -1;
        final String modeStr = (g.mode == GameCore.MODE_WANTED) ? "wanted" : "sprint";
        Leaderboard.submit(playerName, g.score, modeStr, dist,
                new Leaderboard.Callback() {
                    @Override
                    public void onResult(boolean ok, Leaderboard.Entry[] top, int rank) {
                        if (ok && rank >= 0) {
                            submitRank = rank;
                        } else {
                            submitRank = -3;
                        }
                    }
                });

        sounds.play(SoundManager.S_FINISH, 0.85f, 1f);
        setScreen(Controls.Screen.RESULT);
    }

    private void pauseFromGame() {
        if (screen == Controls.Screen.RACE) {
            input.clear();
            pointerCtrl.clear();
            sounds.setEngine(false, 0f);
            sounds.setSiren(false, 0f);
            setScreen(Controls.Screen.PAUSE);
        }
    }

    private void performAction(int id) {
        switch (id) {
            case Controls.B_SPRINT:
                startRace(GameCore.MODE_SPRINT);
                break;
            case Controls.B_WANTED:
                startRace(GameCore.MODE_WANTED);
                break;
            case Controls.B_GARAGE:
                setScreen(Controls.Screen.GARAGE);
                break;
            case Controls.B_ONLINE:
                openOnline();
                break;
            case Controls.B_HELP:
                setScreen(Controls.Screen.HELP);
                break;
            case Controls.B_BACK:
                toMenu();
                break;
            case Controls.B_CAR0:
            case Controls.B_CAR1:
            case Controls.B_CAR2: {
                int idx = id - Controls.B_CAR0;
                if (idx >= 0 && idx < CarSpec.ALL.length && unlocked[idx]) {
                    selectedCar = idx;
                    core.carIdx = idx;
                    savePrefs();
                    rebuildButtons();
                    sounds.play(SoundManager.S_CLICK, 0.7f, 1f);
                }
                break;
            }
            case Controls.B_START:
                if (unlocked[selectedCar]) {
                    startRace(GameCore.MODE_SPRINT);
                }
                break;
            case Controls.B_RESUME:
                setScreen(Controls.Screen.RACE);
                break;
            case Controls.B_RESTART:
            case Controls.B_RETRY:
                startRace(core.mode);
                break;
            case Controls.B_QUIT:
            case Controls.B_MENU:
                toMenu();
                break;
            case Controls.B_SOUND:
                soundOn = !soundOn;
                sounds.setMuted(!soundOn);
                savePrefs();
                rebuildButtons();
                break;
            default:
                break;
        }
    }

    // ================================================================= input

    private int hitButton(float x, float y) {
        for (int i = 0; i < buttons.size(); i++) {
            Controls.Button b = buttons.get(i);
            if (b.enabled && b.contains(x, y)) {
                return b.id;
            }
        }
        return -1;
    }

    private void applyCtrl(int ctrl, boolean down) {
        switch (ctrl) {
            case Controls.C_LEFT:
                input.left = down;
                break;
            case Controls.C_RIGHT:
                input.right = down;
                break;
            case Controls.C_GAS:
                input.gas = down;
                break;
            case Controls.C_BRAKE:
                input.brake = down;
                break;
            case Controls.C_NITRO:
                input.nitro = down;
                break;
            default:
                break;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        int idx = e.getActionIndex();
        int pid = e.getPointerId(idx);
        float x = e.getX(idx);
        float y = e.getY(idx);

        if (screen == Controls.Screen.RACE) {
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN: {
                    int c = Controls.hitDriving(x, y, vw, vh);
                    if (c != Controls.C_NONE) {
                        pointerCtrl.put(pid, c);
                        if (c == Controls.C_PAUSE) {
                            pauseFromGame();
                        } else {
                            applyCtrl(c, true);
                        }
                    }
                    break;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP: {
                    Integer c = pointerCtrl.remove(pid);
                    if (c != null && c != Controls.C_PAUSE) {
                        applyCtrl(c, false);
                    }
                    break;
                }
                case MotionEvent.ACTION_CANCEL:
                    pointerCtrl.clear();
                    input.clear();
                    break;
                default:
                    break;
            }
            return true;
        }

        // menu-style screens
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int hit = hitButton(x, y);
                pressedButton = hit;
                if (hit != -1) {
                    sounds.play(SoundManager.S_CLICK, 0.55f, 1f);
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                int hit = hitButton(x, y);
                if (hit != -1 && hit == pressedButton) {
                    pendingAction = hit;
                }
                pressedButton = -1;
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                pressedButton = -1;
                break;
            default:
                break;
        }
        return true;
    }

    /** @return true if the key was consumed. */
    public boolean onKey(KeyEvent e) {
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (down) {
                return handleBack();
            }
            return true;
        }
        if (screen != Controls.Screen.RACE) {
            return false;
        }
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_A:
                input.left = down;
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_D:
                input.right = down;
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_W:
                input.gas = down;
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_S:
                input.brake = down;
                return true;
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_N:
                input.nitro = down;
                return true;
            default:
                break;
        }
        return false;
    }

    /** @return true if back was consumed (i.e. not exiting the app). */
    public boolean handleBack() {
        switch (screen) {
            case RACE:
                pauseFromGame();
                return true;
            case PAUSE:
            case RESULT:
                toMenu();
                return true;
            case GARAGE:
            case HELP:
            case LEADERBOARD:
                toMenu();
                return true;
            default:
                return false;
        }
    }

    // ============================================================== lifecycle

    public void onHostPause() {
        hostPaused = true;
        if (screen == Controls.Screen.RACE) {
            pauseFromGame();
        }
        input.clear();
        pointerCtrl.clear();
        sounds.setEngine(false, 0f);
        sounds.setSiren(false, 0f);
    }

    public void onHostResume() {
        hostPaused = false;
        lastNanos = 0L;
    }

    public void release() {
        stopThread();
        sounds.release();
    }
}
