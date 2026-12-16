package ai.arena.neonracer.ui;

import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;

/**
 * Screen layouts: on-screen driving controls and menu button geometry.
 * Pure layout math shared by the renderer (draw) and the view (hit-test).
 */
public final class Controls {

    // driving controls
    public static final int C_NONE = 0;
    public static final int C_LEFT = 1;
    public static final int C_RIGHT = 2;
    public static final int C_GAS = 3;
    public static final int C_BRAKE = 4;
    public static final int C_NITRO = 5;
    public static final int C_PAUSE = 6;

    // menu buttons
    public static final int B_SPRINT = 101;
    public static final int B_WANTED = 102;
    public static final int B_GARAGE = 103;
    public static final int B_ONLINE = 104;
    public static final int B_HELP = 105;
    public static final int B_BACK = 106;
    public static final int B_CAR0 = 110;
    public static final int B_CAR1 = 111;
    public static final int B_CAR2 = 112;
    public static final int B_START = 113;
    public static final int B_RESUME = 120;
    public static final int B_RESTART = 121;
    public static final int B_QUIT = 122;
    public static final int B_RETRY = 130;
    public static final int B_MENU = 131;
    public static final int B_SOUND = 140;

    public enum Screen {
        MENU, GARAGE, HELP, LEADERBOARD, RACE, PAUSE, RESULT
    }

    public static final class Button {
        public final int id;
        public final RectF rect;
        public final String label;
        public final boolean enabled;

        public Button(int id, RectF rect, String label, boolean enabled) {
            this.id = id;
            this.rect = rect;
            this.label = label;
            this.enabled = enabled;
        }

        public boolean contains(float x, float y) {
            return rect.contains(x, y);
        }
    }

    private Controls() {
    }

    // ------------------------------------------------------------- driving

    public static float steerRadius(int w, int h) {
        return Math.max(56f, h * 0.085f);
    }

    public static RectF drivingRect(int ctrl, int w, int h) {
        float sr = steerRadius(w, h);
        float marginX = w * 0.035f;
        float bottom = h - h * 0.055f;

        float leftCx = marginX + sr;
        float rightCx = leftCx + 2f * sr + w * 0.018f;
        float steerCy = bottom - sr;

        float gasR = Math.max(64f, h * 0.105f);
        float gasCx = w - marginX - gasR;
        float gasCy = bottom - gasR;

        float brakeR = Math.max(50f, h * 0.078f);
        float brakeCx = gasCx - gasR - brakeR - w * 0.018f;
        float brakeCy = bottom - brakeR;

        float nitroR = Math.max(52f, h * 0.082f);
        float nitroCx = gasCx - gasR * 0.15f;
        float nitroCy = gasCy - gasR - nitroR - h * 0.028f;

        float pauseS = Math.max(56f, h * 0.10f);
        float pauseL = w * 0.020f;
        float pauseT = h * 0.045f;

        switch (ctrl) {
            case C_LEFT:
                return circle(leftCx, steerCy, sr);
            case C_RIGHT:
                return circle(rightCx, steerCy, sr);
            case C_GAS:
                return circle(gasCx, gasCy, gasR);
            case C_BRAKE:
                return circle(brakeCx, brakeCy, brakeR);
            case C_NITRO:
                return circle(nitroCx, nitroCy, nitroR);
            case C_PAUSE:
                return new RectF(pauseL, pauseT, pauseL + pauseS, pauseT + pauseS);
            default:
                return new RectF();
        }
    }

    private static RectF circle(float cx, float cy, float r) {
        return new RectF(cx - r, cy - r, cx + r, cy + r);
    }

    public static int hitDriving(float x, float y, int w, int h) {
        // topmost priority first (pause, nitro...)
        if (drivingRect(C_PAUSE, w, h).contains(x, y)) {
            return C_PAUSE;
        }
        if (drivingRect(C_NITRO, w, h).contains(x, y)) {
            return C_NITRO;
        }
        if (drivingRect(C_GAS, w, h).contains(x, y)) {
            return C_GAS;
        }
        if (drivingRect(C_BRAKE, w, h).contains(x, y)) {
            return C_BRAKE;
        }
        if (drivingRect(C_LEFT, w, h).contains(x, y)) {
            return C_LEFT;
        }
        if (drivingRect(C_RIGHT, w, h).contains(x, y)) {
            return C_RIGHT;
        }
        return C_NONE;
    }

    // --------------------------------------------------------------- menus

    private static RectF centerStack(int index, int count, int w, int h) {
        float bw = Math.min(w * 0.52f, h * 2.4f);
        float bh = h * 0.135f;
        float gap = h * 0.032f;
        float total = count * bh + (count - 1) * gap;
        float top = (h - total) / 2f + h * 0.10f;
        float left = (w - bw) / 2f;
        return new RectF(left, top + index * (bh + gap), left + bw, top + index * (bh + gap) + bh);
    }

    public static List<Button> buttons(Screen screen, int w, int h, boolean carUnlocked0,
                                       boolean carUnlocked1, boolean carUnlocked2,
                                       int selectedCar) {
        List<Button> out = new ArrayList<Button>();
        float small = h * 0.10f;

        switch (screen) {
            case MENU: {
                out.add(new Button(B_SPRINT, centerStack(0, 4, w, h), "QUICK RACE", true));
                out.add(new Button(B_WANTED, centerStack(1, 4, w, h), "WANTED", true));
                out.add(new Button(B_GARAGE, centerStack(2, 4, w, h), "GARAGE", true));
                out.add(new Button(B_ONLINE, centerStack(3, 4, w, h), "ONLINE TOP", true));
                float r = small / 2f;
                out.add(new Button(B_HELP,
                        circle(w - w * 0.020f - r, h * 0.045f + r, r), "?", true));
                out.add(new Button(B_SOUND,
                        circle(w - w * 0.020f - r - small * 1.25f, h * 0.045f + r, r), "SND", true));
                break;
            }
            case GARAGE: {
                float cardW = Math.min(w * 0.27f, h * 1.15f);
                float cardH = h * 0.56f;
                float gap = (w - 3f * cardW) / 4f;
                float top = h * 0.20f;
                for (int i = 0; i < 3; i++) {
                    float left = gap + i * (cardW + gap);
                    boolean unlocked = i == 0 || (i == 1 && carUnlocked1) || (i == 2 && carUnlocked2);
                    out.add(new Button(B_CAR0 + i,
                            new RectF(left, top, left + cardW, top + cardH),
                            CarLabel(i), unlocked));
                }
                float bw = Math.min(w * 0.34f, h * 1.6f);
                float bh = h * 0.135f;
                float bl = (w - bw) / 2f;
                float bt = top + cardH + h * 0.045f;
                boolean selUnlocked = selectedCar == 0
                        || (selectedCar == 1 && carUnlocked1)
                        || (selectedCar == 2 && carUnlocked2);
                out.add(new Button(B_START, new RectF(bl, bt, bl + bw, bt + bh), "START RACE", selUnlocked));
                out.add(new Button(B_BACK, new RectF(w * 0.020f, h * 0.045f,
                        w * 0.020f + small * 2.2f, h * 0.045f + small), "BACK", true));
                break;
            }
            case HELP:
            case LEADERBOARD: {
                out.add(new Button(B_BACK, centerStack(4, 5, w, h), "BACK", true));
                break;
            }
            case PAUSE: {
                out.add(new Button(B_RESUME, centerStack(0, 3, w, h), "RESUME", true));
                out.add(new Button(B_RESTART, centerStack(1, 3, w, h), "RESTART", true));
                out.add(new Button(B_QUIT, centerStack(2, 3, w, h), "QUIT TO MENU", true));
                break;
            }
            case RESULT: {
                out.add(new Button(B_RETRY, centerStack(3, 5, w, h), "RACE AGAIN", true));
                out.add(new Button(B_MENU, centerStack(4, 5, w, h), "MAIN MENU", true));
                break;
            }
            default:
                break;
        }
        return out;
    }

    private static String CarLabel(int i) {
        switch (i) {
            case 0:
                return "STREET GHOST";
            case 1:
                return "NEON VIPER";
            default:
                return "PHANTOM GT";
        }
    }
}
