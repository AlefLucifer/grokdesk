package ai.arena.neonracer.render;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import ai.arena.neonracer.GameView;
import ai.arena.neonracer.core.CarSpec;
import ai.arena.neonracer.core.GameCore;
import ai.arena.neonracer.core.Input;
import ai.arena.neonracer.core.Track;
import ai.arena.neonracer.ui.Controls;

/**
 * Canvas renderer: neon night city, pseudo-3D road, cars, HUD and menus.
 * Everything is drawn with plain Canvas primitives (no bitmaps needed).
 */
public final class Renderer {

    private static final int FOG_COLOR = 0xE00B0A1E;
    private static final String[] BILLBOARDS = {"TURBO", "NEON", "RUSH", "NITRO", "DRIFT", "APEX"};

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    private int w;
    private int h;

    private LinearGradient skyShader;
    private int shaderH = -1;

    // deterministic scenery
    private final float[] starX = new float[70];
    private final float[] starY = new float[70];
    private final float[] starTw = new float[70];
    private final float[] bldX = new float[46];
    private final float[] bldW = new float[46];
    private final float[] bldH = new float[46];
    private final int[] bldLayer = new int[46];
    private final long[] bldSeed = new long[46];

    private final List<CarDraw> carDraws = new ArrayList<CarDraw>();

    private static final class CarDraw {
        GameCore.Car car;
        int segIdx;
        float pct;
    }

    public Renderer() {
        Random r = new Random(1337);
        for (int i = 0; i < starX.length; i++) {
            starX[i] = r.nextFloat();
            starY[i] = r.nextFloat() * 0.46f;
            starTw[i] = 0.5f + r.nextFloat() * 3f;
        }
        float x = 0f;
        for (int i = 0; i < bldX.length; i++) {
            float bw = 0.018f + r.nextFloat() * 0.045f;
            bldX[i] = x;
            bldW[i] = bw;
            bldLayer[i] = r.nextBoolean() ? 0 : 1;
            bldH[i] = (bldLayer[i] == 0 ? 0.05f : 0.08f) + r.nextFloat() * (bldLayer[i] == 0 ? 0.10f : 0.17f);
            bldSeed[i] = r.nextLong();
            x += bw + 0.004f + r.nextFloat() * 0.012f;
        }
        // normalize pattern to width 1 for seamless wrap
        for (int i = 0; i < bldX.length; i++) {
            bldX[i] /= x;
            bldW[i] /= x;
        }
    }

    // ================================================================ entry

    public void render(Canvas cv, GameView gv) {
        w = cv.getWidth();
        h = cv.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        GameCore g = gv.core;

        cv.save();
        if (g.shake > 0.01f) {
            float s = g.shake;
            float tx = (float) Math.sin(g.animTime * 97.0) * s * h * 0.020f;
            float ty = (float) Math.cos(g.animTime * 71.0) * s * h * 0.014f;
            cv.translate(tx, ty);
        }

        drawWorld(cv, gv);

        switch (gv.screen) {
            case RACE:
                drawHud(cv, gv);
                if (g.phase == GameCore.PHASE_COUNTDOWN) {
                    drawCountdown(cv, g);
                }
                break;
            case PAUSE:
                drawVeil(cv, 0xB0000000);
                drawPause(cv, gv);
                break;
            case RESULT:
                drawResult(cv, gv);
                break;
            case MENU:
                drawMenu(cv, gv);
                break;
            case GARAGE:
                drawGarage(cv, gv);
                break;
            case HELP:
                drawHelp(cv, gv);
                break;
            case LEADERBOARD:
                drawOnline(cv, gv);
                break;
            default:
                break;
        }

        drawFlashes(cv, g);
        drawButtons(cv, gv);
        cv.restore();

        p.setShadowLayer(0f, 0f, 0f, 0);
        p.setShader(null);
    }

    // ================================================================ world

    private void drawWorld(Canvas cv, GameView gv) {
        GameCore g = gv.core;
        drawSky(cv, g);
        drawRoad(cv, g);
        drawPlayer(cv, gv);
        drawParticles(cv, g);
        drawSpeedFx(cv, gv);
    }

    private void drawSky(Canvas cv, GameCore g) {
        if (skyShader == null || shaderH != h) {
            skyShader = new LinearGradient(0f, 0f, 0f, h * 0.55f,
                    new int[]{0xFF04030F, 0xFF100C33, 0xFF2B1560, 0xFF5B2470, 0xFF93385F},
                    new float[]{0f, 0.35f, 0.62f, 0.84f, 1f},
                    Shader.TileMode.CLAMP);
            shaderH = h;
        }
        p.setStyle(Paint.Style.FILL);
        p.setShader(skyShader);
        p.setColor(0xFFFFFFFF);
        cv.drawRect(0f, 0f, w, h * 0.56f, p);
        p.setShader(null);

        // stars
        float horizon = h * 0.5f;
        p.setColor(0xFFFFFFFF);
        for (int i = 0; i < starX.length; i++) {
            float sx = mod(starX[i] - g.skyOffset * 0.05f, 1f) * w;
            float sy = starY[i] * horizon * 0.92f;
            float a = 0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(g.animTime * starTw[i] + i));
            p.setAlpha((int) (a * 235));
            float sr = (i % 5 == 0) ? h * 0.0035f : h * 0.0022f;
            cv.drawCircle(sx, sy, sr, p);
        }
        p.setAlpha(255);

        // moon
        float mx = w * 0.79f;
        float my = h * 0.135f;
        float mr = h * 0.048f;
        p.setColor(0x30FFF8E1);
        cv.drawCircle(mx, my, mr * 1.7f, p);
        p.setColor(0xFFF5F7FF);
        cv.drawCircle(mx, my, mr, p);
        p.setColor(0x04030F);
        cv.drawCircle(mx - mr * 0.38f, my - mr * 0.22f, mr * 0.88f, p);

        // skyline: two parallax layers of buildings sitting on the horizon
        for (int layer = 0; layer < 2; layer++) {
            float factor = layer == 0 ? 0.18f : 0.42f;
            float off = mod(g.skyOffset * factor, 1f);
            int baseColor = layer == 0 ? 0xFF171040 : 0xFF221653;
            for (int i = 0; i < bldX.length; i++) {
                if (bldLayer[i] != layer) {
                    continue;
                }
                for (int wrap = -1; wrap <= 1; wrap++) {
                    float t = bldX[i] - off + wrap;
                    t = t - (float) Math.floor(t);
                    float bx = t * w;
                    float bwpx = bldW[i] * w;
                    if (bx > w || bx + bwpx < 0) {
                        continue;
                    }
                    float bh = bldH[i] * h;
                    float top = horizon - bh;
                    p.setColor(baseColor);
                    cv.drawRect(bx, top, bx + bwpx, horizon + 2f, p);
                    if (layer == 1) {
                        drawWindows(cv, bx, top, bwpx, bh, bldSeed[i]);
                    }
                    // rooftop antenna light
                    if ((bldSeed[i] & 3) == 0) {
                        p.setColor(0xFFFF2D78);
                        cv.drawCircle(bx + bwpx * 0.5f, top - h * 0.006f, h * 0.0035f, p);
                    }
                }
            }
        }

        // horizon glow
        p.setColor(0x33FF6E40);
        cv.drawRect(0f, horizon - h * 0.05f, w, horizon + 2f, p);
    }

    private void drawWindows(Canvas cv, float bx, float top, float bw, float bh, long seed) {
        int cols = Math.max(2, (int) (bw / (w * 0.012f)));
        int rows = Math.max(2, (int) (bh / (h * 0.030f)));
        float ww = bw / (cols * 1.9f);
        float wh = h * 0.011f;
        long s = seed;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                s = s * 6364136223846793005L + 1442695040888963407L;
                if (((s >>> 40) & 7) < 4) {
                    continue;
                }
                boolean warm = ((s >>> 48) & 1) == 0;
                p.setColor(warm ? 0xB3FFD54F : 0xB340C4FF);
                float wx = bx + (c + 0.5f) * (bw / cols) - ww / 2f;
                float wy = top + (r + 0.5f) * (bh / rows) - wh / 2f;
                cv.drawRect(wx, wy, wx + ww, wy + wh, p);
            }
        }
    }

    // ------------------------------------------------------------- the road

    private void drawRoad(Canvas cv, GameCore g) {
        Track track = g.track;
        int count = track.count;

        int baseIdx = track.indexOf(g.position);
        float basePct = frac(g.position / Track.SEG_LEN);

        int plIdx = track.indexOf(g.position + Track.PLAYER_Z);
        float plPct = frac((g.position + Track.PLAYER_Z) / Track.SEG_LEN);
        Track.Segment plSeg = track.segments[plIdx];
        float playerY = Track.interpolate(plSeg.p1.worldY, plSeg.p2.worldY, plPct);

        float camDepth = Track.CAMERA_DEPTH * (g.nitroActive ? 0.93f : 1f);
        float camY = playerY + Track.CAMERA_HEIGHT;
        float camZ = g.position;

        Track.Segment baseSeg = track.segments[baseIdx];
        float maxy = h;
        float x = 0f;
        float dx = -(baseSeg.curve * basePct);

        for (int n = 0; n < Track.DRAW_DISTANCE; n++) {
            int idx = baseIdx + n;
            Track.Segment seg = track.segments[idx % count];
            seg.looped = idx >= count;
            float dn = n / (float) Track.DRAW_DISTANCE;
            seg.fog = 1f / (float) Math.exp(dn * dn * Track.FOG_DENSITY);
            seg.clipY = (int) maxy;

            float camZArg = camZ - (seg.looped ? track.length : 0f);
            Track.project(seg.p1, g.playerX * Track.ROAD_WIDTH - x, camY, camZArg,
                    camDepth, w, h, Track.ROAD_WIDTH);
            Track.project(seg.p2, g.playerX * Track.ROAD_WIDTH - x - dx, camY, camZArg,
                    camDepth, w, h, Track.ROAD_WIDTH);

            x += dx;
            dx += seg.curve;

            if (!seg.p1.visible
                    || seg.p2.screenY >= seg.p1.screenY
                    || seg.p2.screenY >= maxy) {
                continue;
            }

            drawSegment(cv, seg, n);
            maxy = seg.p1.screenY;
        }

        // ---- reverse pass: scenery sprites and cars, far to near, clipped
        collectCars(g);
        for (int n = Track.DRAW_DISTANCE - 1; n >= 1; n--) {
            int idx = baseIdx + n;
            Track.Segment seg = track.segments[idx % count];
            if (!seg.p1.visible || seg.p1.screenW < 1f) {
                continue;
            }
            if (seg.clipY <= 0) {
                continue;
            }
            cv.save();
            cv.clipRect(0f, 0f, w, seg.clipY);
            drawSegmentSprites(cv, seg);
            for (int i = 0; i < carDraws.size(); i++) {
                CarDraw cd = carDraws.get(i);
                if (cd.segIdx == seg.index) {
                    drawWorldCar(cv, seg, cd, g);
                }
            }
            cv.restore();
        }
    }

    private void collectCars(GameCore g) {
        carDraws.clear();
        float pwz = g.position + Track.PLAYER_Z;
        float maxDz = Track.DRAW_DISTANCE * Track.SEG_LEN;
        for (int i = 0; i < GameCore.TRAFFIC_COUNT; i++) {
            GameCore.Car c = g.traffic[i];
            float dz = g.track.wrapDelta(c.z, pwz);
            if (dz >= -50f && dz < maxDz) {
                addCarDraw(g.track, c);
            }
        }
        for (int i = 0; i < GameCore.COP_MAX; i++) {
            GameCore.Car c = g.cops[i];
            if (!c.active) {
                continue;
            }
            float dz = g.track.wrapDelta(c.z, pwz);
            if (dz >= -50f && dz < maxDz) {
                addCarDraw(g.track, c);
            }
        }
    }

    private void addCarDraw(Track track, GameCore.Car c) {
        CarDraw cd = new CarDraw();
        cd.car = c;
        cd.segIdx = track.indexOf(c.z);
        cd.pct = frac(c.z / Track.SEG_LEN);
        carDraws.add(cd);
    }

    private void drawSegment(Canvas cv, Track.Segment seg, int n) {
        float x1 = seg.p1.screenX;
        float y1 = seg.p1.screenY;
        float w1 = seg.p1.screenW;
        float x2 = seg.p2.screenX;
        float y2 = seg.p2.screenY;
        float w2 = seg.p2.screenW;

        boolean alt = ((seg.index / 3) & 1) == 0;

        // grass / roadside ground
        p.setStyle(Paint.Style.FILL);
        p.setColor(alt ? 0xFF070B16 : 0xFF080D1B);
        cv.drawRect(0f, y2, w, y1 + 1f, p);

        // neon rumble strips (pink / cyan alternating)
        float r1 = w1 / 7f;
        float r2 = w2 / 7f;
        p.setColor(alt ? 0xFFFF2D78 : 0xFF00E5FF);
        polygon(cv, x1 - w1 - r1, y1, x1 - w1, y1, x2 - w2, y2, x2 - w2 - r2, y2);
        polygon(cv, x1 + w1 + r1, y1, x1 + w1, y1, x2 + w2, y2, x2 + w2 + r2, y2);

        // asphalt
        p.setColor(alt ? 0xFF161B29 : 0xFF131826);
        polygon(cv, x1 - w1, y1, x1 + w1, y1, x2 + w2, y2, x2 - w2, y2);

        // lane markers (dashed)
        if (((seg.index % 8) < 4)) {
            p.setColor(0xB0C5CAE9);
            int lanes = Track.LANES;
            float lm1 = Math.max(1f, w1 / 26f);
            float lm2 = Math.max(1f, w2 / 26f);
            for (int lane = 1; lane < lanes; lane++) {
                float f = -1f + 2f * lane / (float) lanes;
                float lx1 = x1 + w1 * f;
                float lx2 = x2 + w2 * f;
                polygon(cv, lx1 - lm1, y1, lx1 + lm1, y1, lx2 + lm2, y2, lx2 - lm2, y2);
            }
        }

        // fog
        float fog = seg.fog;
        if (fog < 0.995f) {
            p.setColor(FOG_COLOR);
            p.setAlpha((int) ((1f - fog) * 235));
            cv.drawRect(0f, y2, w, y1 + 1f, p);
            p.setAlpha(255);
        }
    }

    private void polygon(Canvas cv, float x1, float y1, float x2, float y2,
                         float x3, float y3, float x4, float y4) {
        path.rewind();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        path.lineTo(x3, y3);
        path.lineTo(x4, y4);
        path.close();
        cv.drawPath(path, p);
    }

    private void drawSegmentSprites(Canvas cv, Track.Segment seg) {
        if (seg.spriteType == 0) {
            return;
        }
        float x1 = seg.p1.screenX;
        float y1 = seg.p1.screenY;
        float hw = seg.p1.screenW;
        if (hw < 3f || y1 < -h || y1 > h * 1.5f) {
            return;
        }
        float offset = seg.spriteSide * (seg.spriteType == 2 ? 1.95f : 1.42f);
        float sx = x1 + hw * offset;
        boolean neonPink = ((seg.spriteSeed >>> 3) & 1) == 0;

        p.setStyle(Paint.Style.FILL);
        switch (seg.spriteType) {
            case 1: { // neon pylon
                float poleW = Math.max(2f, hw * 0.045f);
                float ph = hw * 0.55f;
                p.setColor(0xFF1A2340);
                cv.drawRect(sx - poleW, y1 - ph, sx + poleW, y1, p);
                p.setColor(neonPink ? 0xFFFF2D78 : 0xFF00E5FF);
                p.setShadowLayer(hw * 0.10f, 0f, 0f, neonPink ? 0xFFFF2D78 : 0xFF00E5FF);
                cv.drawCircle(sx, y1 - ph, Math.max(2f, hw * 0.07f), p);
                p.setShadowLayer(0f, 0f, 0f, 0);
                break;
            }
            case 2: { // billboard
                float bw = hw * 1.05f;
                float bh = hw * 0.62f;
                float left = sx - bw / 2f;
                float top = y1 - bh - hw * 0.35f;
                p.setColor(0xFF0D1224);
                cv.drawRect(left, top, left + bw, top + bh, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.5f, hw * 0.035f));
                p.setColor(neonPink ? 0xFFFF2D78 : 0xFF00E5FF);
                cv.drawRect(left, top, left + bw, top + bh, p);
                p.setStyle(Paint.Style.FILL);
                // legs
                p.setColor(0xFF1A2340);
                cv.drawRect(left + bw * 0.18f, top + bh, left + bw * 0.26f, y1, p);
                cv.drawRect(left + bw * 0.74f, top + bh, left + bw * 0.82f, y1, p);
                // text
                if (bh > 14f) {
                    p.setColor(neonPink ? 0xFFFF80AB : 0xFF84FFFF);
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(bh * 0.52f);
                    p.setTypeface(Typeface.DEFAULT_BOLD);
                    int bi = (int) ((seg.spriteSeed >>> 3) & 0x7fffffff) % BILLBOARDS.length;
                    String txt = BILLBOARDS[bi];
                    float cy = top + bh * 0.68f;
                    cv.drawText(txt, sx, cy, p);
                    p.setTypeface(Typeface.DEFAULT);
                }
                break;
            }
            default: { // street light
                float poleW = Math.max(1.5f, hw * 0.030f);
                float ph = hw * 0.80f;
                float arm = hw * 0.30f * -seg.spriteSide;
                p.setColor(0xFF202A4A);
                cv.drawRect(sx - poleW, y1 - ph, sx + poleW, y1, p);
                cv.drawRect(Math.min(sx, sx + arm), y1 - ph,
                        Math.max(sx, sx + arm), y1 - ph + poleW * 1.6f, p);
                float lx = sx + arm;
                float ly = y1 - ph + poleW;
                // light cone
                p.setColor(0x22FFE082);
                path.rewind();
                path.moveTo(lx, ly);
                path.lineTo(lx - hw * 0.30f, y1);
                path.lineTo(lx + hw * 0.30f, y1);
                path.close();
                cv.drawPath(path, p);
                p.setColor(0xFFFFE082);
                p.setShadowLayer(Math.max(3f, hw * 0.12f), 0f, 0f, 0xFFFFE082);
                cv.drawCircle(lx, ly, Math.max(1.5f, hw * 0.045f), p);
                p.setShadowLayer(0f, 0f, 0f, 0);
                break;
            }
        }
    }

    private static final int[] TRAFFIC_COLORS = {
            0xFFECEFF1, 0xFF546E7A, 0xFFFF8A65, 0xFF26C6DA, 0xFFEC407A
    };

    private void drawWorldCar(Canvas cv, Track.Segment seg, CarDraw cd, GameCore g) {
        float x1 = seg.p1.screenX;
        float y1 = seg.p1.screenY;
        float x2 = seg.p2.screenX;
        float y2 = seg.p2.screenY;
        float hw1 = seg.p1.screenW;
        float hw2 = seg.p2.screenW;

        float cx = Track.interpolate(x1, x2, cd.pct);
        float cy = Track.interpolate(y1, y2, cd.pct);
        float hw = Track.interpolate(hw1, hw2, cd.pct);
        float px = cx + cd.car.x * hw;
        float carW = hw * 0.46f;
        if (carW < 2f || cy < -carW || cy > h + carW) {
            return;
        }
        // fog fade for distant cars
        float fog = seg.fog;

        GameCore.Car c = cd.car;
        if (c.cop) {
            drawCarShape(cv, px, cy, carW, 0xFF12263F, 0xFFECEFF1, true, c.siren,
                    0f, false, false, fog);
        } else {
            int body = TRAFFIC_COLORS[c.colorIdx % TRAFFIC_COLORS.length];
            drawCarShape(cv, px, cy, carW, body, 0xFF263238, false, 0f,
                    0f, false, false, fog);
        }
    }

    // ----------------------------------------------------------- player car

    private void drawPlayer(Canvas cv, GameView gv) {
        GameCore g = gv.core;
        float speedPct = g.speed / g.topSpeed();
        float bottom = h * 0.965f;
        float bob = (float) Math.sin(g.animTime * (6f + 20f * speedPct))
                * Math.min(1f, speedPct) * h * 0.005f;
        bottom += bob;

        float carW = h * 0.30f;
        float cx = w / 2f + g.steerVisual * w * 0.012f;

        Track.Segment seg = g.track.segmentAt(g.position + Track.PLAYER_Z);
        float tilt = g.steerVisual * 7f + seg.curve * speedPct * 1.7f;

        boolean braking = gv.input.brake;
        CarSpec spec = g.car();

        // nitro flames behind the car
        if (g.nitroActive) {
            float flame = carW * (0.34f + 0.10f * (float) Math.sin(g.animTime * 40f));
            p.setStyle(Paint.Style.FILL);
            for (int side = -1; side <= 1; side += 2) {
                float fx = cx + side * carW * 0.24f;
                float fy = bottom - carW * 0.06f;
                p.setColor(0xCC00E5FF);
                path.rewind();
                path.moveTo(fx - carW * 0.07f, fy);
                path.lineTo(fx + carW * 0.07f, fy);
                path.lineTo(fx, fy + flame);
                path.close();
                cv.drawPath(path, p);
                p.setColor(0x997C4DFF);
                path.rewind();
                path.moveTo(fx - carW * 0.04f, fy);
                path.lineTo(fx + carW * 0.04f, fy);
                path.lineTo(fx, fy + flame * 0.65f);
                path.close();
                cv.drawPath(path, p);
            }
        }

        drawCarShape(cv, cx, bottom, carW, spec.colorBody, spec.colorAccent,
                false, 0f, tilt, true, braking, 1f);
    }

    /**
     * Stylized rear-view car. bottom = ground line, carW = full width.
     */
    private void drawCarShape(Canvas cv, float cx, float bottom, float carW,
                              int bodyColor, int accentColor, boolean cop,
                              float sirenT, float tiltDeg, boolean player,
                              boolean braking, float fog) {
        float hw = carW / 2f;
        float carH = carW * 0.60f;

        cv.save();
        if (tiltDeg != 0f) {
            cv.rotate(tiltDeg, cx, bottom - carH * 0.45f);
        }

        int alpha = (int) (255f * clamp(fog, 0.25f, 1f));

        // shadow
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x99000000);
        p.setAlpha((int) (alpha * 0.65f));
        cv.drawOval(cx - hw * 1.15f, bottom - carH * 0.10f,
                cx + hw * 1.15f, bottom + carH * 0.12f, p);
        p.setAlpha(255);

        // underglow
        p.setColor(player ? accentColor : (cop ? 0xFF448AFF : accentColor));
        p.setAlpha((int) (alpha * (player ? 0.55f : 0.30f)));
        cv.drawOval(cx - hw * 0.95f, bottom - carH * 0.08f,
                cx + hw * 0.95f, bottom + carH * 0.10f, p);
        p.setAlpha(255);

        // wheels
        p.setColor(0xFF0A0E17);
        cv.drawRoundRect(cx - hw * 1.06f, bottom - carH * 0.30f,
                cx - hw * 0.74f, bottom, carW * 0.04f, carW * 0.04f, p);
        cv.drawRoundRect(cx + hw * 0.74f, bottom - carH * 0.30f,
                cx + hw * 1.06f, bottom, carW * 0.04f, carW * 0.04f, p);

        // lower body
        p.setColor(darken(bodyColor, 0.82f, alpha));
        cv.drawRoundRect(cx - hw, bottom - carH * 0.58f,
                cx + hw, bottom - carH * 0.06f, carW * 0.08f, carW * 0.08f, p);

        // cabin
        p.setColor(darken(bodyColor, 0.66f, alpha));
        cv.drawRoundRect(cx - hw * 0.72f, bottom - carH * 0.97f,
                cx + hw * 0.72f, bottom - carH * 0.50f, carW * 0.07f, carW * 0.07f, p);

        // rear window
        p.setColor(withAlpha(0xFF0E1626, alpha));
        cv.drawRoundRect(cx - hw * 0.60f, bottom - carH * 0.90f,
                cx + hw * 0.60f, bottom - carH * 0.60f, carW * 0.05f, carW * 0.05f, p);
        // window reflection
        p.setColor(withAlpha(0x5500E5FF, alpha));
        cv.drawRect(cx - hw * 0.52f, bottom - carH * 0.86f,
                cx - hw * 0.10f, bottom - carH * 0.80f, p);

        // shoulder line accent
        p.setColor(withAlpha(accentColor, alpha));
        cv.drawRect(cx - hw * 0.96f, bottom - carH * 0.60f,
                cx + hw * 0.96f, bottom - carH * 0.55f, p);

        // tail lights
        int lightColor = braking ? 0xFFFF5252 : 0xFFF44336;
        p.setColor(withAlpha(lightColor, alpha));
        p.setShadowLayer(carW * 0.06f, 0f, 0f, lightColor);
        cv.drawRoundRect(cx - hw * 0.88f, bottom - carH * 0.44f,
                cx - hw * 0.40f, bottom - carH * 0.30f, carW * 0.03f, carW * 0.03f, p);
        cv.drawRoundRect(cx + hw * 0.40f, bottom - carH * 0.44f,
                cx + hw * 0.88f, bottom - carH * 0.30f, carW * 0.03f, carW * 0.03f, p);
        p.setShadowLayer(0f, 0f, 0f, 0);

        // spoiler (player only)
        if (player) {
            p.setColor(withAlpha(darken(accentColor, 0.9f, alpha), alpha));
            cv.drawRect(cx - hw * 1.02f, bottom - carH * 0.66f,
                    cx + hw * 1.02f, bottom - carH * 0.58f, p);
            cv.drawRect(cx - hw * 0.86f, bottom - carH * 0.58f,
                    cx - hw * 0.76f, bottom - carH * 0.50f, p);
            cv.drawRect(cx + hw * 0.76f, bottom - carH * 0.58f,
                    cx + hw * 0.86f, bottom - carH * 0.50f, p);
        }

        // rear plate
        p.setColor(withAlpha(0xFFB0BEC5, alpha));
        cv.drawRect(cx - hw * 0.22f, bottom - carH * 0.24f,
                cx + hw * 0.22f, bottom - carH * 0.14f, p);

        if (cop) {
            // police light bar
            float barY = bottom - carH * 1.06f;
            p.setColor(withAlpha(0xFF263238, alpha));
            cv.drawRoundRect(cx - hw * 0.62f, barY - carH * 0.10f,
                    cx + hw * 0.62f, barY + carH * 0.02f, carW * 0.03f, carW * 0.03f, p);
            boolean phase = ((int) (sirenT * 7f)) % 2 == 0;
            int redA = phase ? 255 : 60;
            int blueA = phase ? 60 : 255;
            p.setColor(withAlpha(0xFFFF1744, Math.min(alpha, redA)));
            p.setShadowLayer(carW * 0.10f, 0f, 0f, 0xFFFF1744);
            cv.drawCircle(cx - hw * 0.36f, barY - carH * 0.04f, carH * 0.075f, p);
            p.setShadowLayer(0f, 0f, 0f, 0);
            p.setColor(withAlpha(0xFF2979FF, Math.min(alpha, blueA)));
            p.setShadowLayer(carW * 0.10f, 0f, 0f, 0xFF2979FF);
            cv.drawCircle(cx + hw * 0.36f, barY - carH * 0.04f, carH * 0.075f, p);
            p.setShadowLayer(0f, 0f, 0f, 0);
        }

        cv.restore();
    }

    // ------------------------------------------------------------------ fx

    private void drawParticles(Canvas cv, GameCore g) {
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < g.particleCount; i++) {
            GameCore.Particle pt = g.particles[i];
            float lifeK = pt.life / pt.maxLife;
            if (lifeK <= 0f) {
                continue;
            }
            float px = pt.x * w;
            float py = pt.y * h;
            float size = pt.size * h;
            switch (pt.type) {
                case 0: // smoke
                    p.setColor(pt.color);
                    p.setAlpha((int) (120f * lifeK));
                    cv.drawCircle(px, py, size * (1.4f - 0.4f * lifeK), p);
                    break;
                case 1: // spark
                    p.setColor(pt.color);
                    p.setAlpha((int) (255f * lifeK));
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(2f, size * 0.5f));
                    cv.drawLine(px, py, px - pt.vx * h * 0.05f, py - pt.vy * h * 0.05f, p);
                    p.setStyle(Paint.Style.FILL);
                    break;
                default: // nitro flame
                    p.setColor(pt.color);
                    p.setAlpha((int) (230f * lifeK));
                    cv.drawCircle(px, py, size * (0.5f + lifeK), p);
                    break;
            }
        }
        p.setAlpha(255);
    }

    private void drawSpeedFx(Canvas cv, GameView gv) {
        GameCore g = gv.core;
        float speedPct = g.speed / g.topSpeed();
        if (speedPct < 0.70f && !g.nitroActive) {
            return;
        }
        float intensity = Math.min(1f, (speedPct - 0.70f) / 0.30f);
        if (g.nitroActive) {
            intensity = 1f;
        }
        int color = g.nitroActive ? 0xFF00E5FF : 0xFFFFFFFF;

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        int lines = g.nitroActive ? 22 : 12;
        for (int i = 0; i < lines; i++) {
            double seed = i * 2.399963;
            float ang = (float) (seed + g.animTime * (g.nitroActive ? 2.0 : 0.8)
                    + Math.sin(g.animTime * 3f + i));
            float inner = h * (0.30f + 0.25f * frac((float) (seed * 0.13f + g.animTime * 0.7f)));
            float outer = inner + h * (0.16f + 0.22f * intensity);
            float dx = (float) Math.cos(ang);
            float dy = (float) Math.sin(ang);
            float ox = w / 2f + dx * w * 0.55f;
            float oy = h * 0.52f + dy * h * 0.65f;
            p.setColor(color);
            p.setAlpha((int) (intensity * (g.nitroActive ? 170f : 90f)));
            p.setStrokeWidth(h * 0.004f + intensity * h * 0.004f);
            cv.drawLine(ox - dx * inner, oy - dy * inner, ox - dx * outer, oy - dy * outer, p);
        }
        p.setAlpha(255);

        if (g.nitroActive) {
            // cyan edge glow
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x1400E5FF);
            cv.drawRect(0f, 0f, w, h, p);
        }
    }

    private void drawFlashes(Canvas cv, GameCore g) {
        p.setStyle(Paint.Style.FILL);
        if (g.flashRed > 0.01f) {
            p.setColor(0xFFFF1744);
            p.setAlpha((int) (g.flashRed * 130f));
            cv.drawRect(0f, 0f, w, h, p);
        }
        if (g.flashCyan > 0.01f) {
            p.setColor(0xFF00E5FF);
            p.setAlpha((int) (g.flashCyan * 70f));
            cv.drawRect(0f, 0f, w, h, p);
        }
        p.setAlpha(255);
    }

    // ================================================================== HUD

    private void drawHud(Canvas cv, GameView gv) {
        GameCore g = gv.core;

        // score (top center)
        neonText(cv, String.format(Locale.US, "%,d", g.score),
                w / 2f, h * 0.095f, h * 0.075f, 0xFFFFFFFF, 0x9900E5FF, 0x88FF2D78);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(h * 0.030f);
        p.setColor(0xCCB0BEC5);
        String modeLabel = (g.mode == GameCore.MODE_WANTED ? "WANTED" : "QUICK RACE")
                + "  ·  " + String.format(Locale.US, "%,d m", (int) g.distanceMeters());
        cv.drawText(modeLabel, w / 2f, h * 0.140f, p);

        // pause button frame
        RectF pause = Controls.drivingRect(Controls.C_PAUSE, w, h);
        p.setColor(0x66000000);
        cv.drawRoundRect(pause, pause.width() * 0.24f, pause.width() * 0.24f, p);
        p.setColor(0xFFFFFFFF);
        float pw = pause.width();
        cv.drawRect(pause.left + pw * 0.32f, pause.top + pw * 0.26f,
                pause.left + pw * 0.44f, pause.top + pw * 0.74f, p);
        cv.drawRect(pause.left + pw * 0.56f, pause.top + pw * 0.26f,
                pause.left + pw * 0.68f, pause.top + pw * 0.74f, p);

        if (g.mode == GameCore.MODE_SPRINT) {
            drawTimer(cv, g, pause);
        } else {
            drawHeatAndDamage(cv, g, pause);
        }

        drawSpeedo(cv, gv);
        drawNitroBar(cv, g);
        drawPopups(cv, g);
    }

    private void drawTimer(Canvas cv, GameCore g, RectF pause) {
        float left = pause.right + w * 0.014f;
        float top = pause.top;
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        boolean danger = g.timer < 6f;
        p.setTextSize(h * 0.072f);
        p.setColor(danger ? (blink(g.animTime) ? 0xFFFF5252 : 0xFFFF8A80) : 0xFFFFFFFF);
        int secs = (int) Math.ceil(g.timer);
        String t = String.format(Locale.US, "%d:%02d", secs / 60, secs % 60);
        cv.drawText(t, left, top + h * 0.062f, p);
        p.setTextSize(h * 0.026f);
        p.setColor(0xAAFF8A80);
        cv.drawText("TIME", left, top + h * 0.094f, p);
        p.setTypeface(Typeface.DEFAULT);
    }

    private void drawHeatAndDamage(Canvas cv, GameCore g, RectF pause) {
        float left = pause.right + w * 0.014f;
        float top = pause.top;
        p.setTextAlign(Paint.Align.LEFT);

        // heat stars
        p.setTextSize(h * 0.026f);
        p.setColor(0xAAFFB300);
        cv.drawText("HEAT", left, top + h * 0.030f, p);
        float starR = h * 0.024f;
        float sx = left + h * 0.085f;
        for (int i = 0; i < 5; i++) {
            boolean on = i < g.heat;
            drawStar(cv, sx + i * starR * 2.5f, top + h * 0.022f, starR,
                    on ? 0xFFFFB300 : 0x44FFFFFF, on);
        }

        // damage / armor
        p.setTextSize(h * 0.026f);
        p.setColor(0xAAFF8A80);
        cv.drawText("ARMOR", left, top + h * 0.086f, p);
        float bx = left + h * 0.105f;
        for (int i = 0; i < 3; i++) {
            boolean on = i < (3 - g.damage);
            p.setColor(on ? (g.damage >= 2 ? 0xFFFF5252 : 0xFF66BB6A) : 0x33FFFFFF);
            cv.drawRoundRect(bx + i * h * 0.058f, top + h * 0.064f,
                    bx + i * h * 0.058f + h * 0.048f, top + h * 0.092f,
                    h * 0.008f, h * 0.008f, p);
        }
    }

    private void drawSpeedo(Canvas cv, GameView gv) {
        GameCore g = gv.core;
        float cx = w - h * 0.165f;
        float cy = h * 0.215f;
        float r = h * 0.115f;
        float start = -210f;
        float sweep = 240f;
        float ratio = clamp(g.speed / (g.topSpeed() * 1.35f), 0f, 1f);

        rect.set(cx - r, cy - r, cx + r, cy + r);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(r * 0.17f);
        p.setColor(0x44FFFFFF);
        cv.drawArc(rect, start, sweep, false, p);

        // value arc
        p.setColor(ratio > 0.78f ? 0xFFFF2D78 : 0xFF00E5FF);
        p.setShadowLayer(r * 0.25f, 0f, 0f, ratio > 0.78f ? 0x88FF2D78 : 0x8800E5FF);
        cv.drawArc(rect, start, sweep * ratio, false, p);
        p.setShadowLayer(0f, 0f, 0f, 0);

        // ticks
        p.setStrokeWidth(r * 0.05f);
        p.setColor(0x88FFFFFF);
        for (int i = 0; i <= 8; i++) {
            float a = (float) Math.toRadians(start + sweep * i / 8f);
            float c = (float) Math.cos(a);
            float s = (float) Math.sin(a);
            cv.drawLine(cx + c * r * 0.74f, cy + s * r * 0.74f,
                    cx + c * r * 0.86f, cy + s * r * 0.86f, p);
        }

        // needle
        float na = (float) Math.toRadians(start + sweep * ratio);
        p.setStrokeWidth(r * 0.07f);
        p.setColor(0xFFFFEB3B);
        p.setShadowLayer(r * 0.2f, 0f, 0f, 0x99FFEB3B);
        cv.drawLine(cx, cy, cx + (float) Math.cos(na) * r * 0.80f,
                cy + (float) Math.sin(na) * r * 0.80f, p);
        p.setShadowLayer(0f, 0f, 0f, 0);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFECEFF1);
        cv.drawCircle(cx, cy, r * 0.08f, p);

        // digital speed
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(h * 0.058f);
        p.setColor(0xFFFFFFFF);
        cv.drawText(String.format(Locale.US, "%d", (int) g.speedKmh()), cx, cy + r * 0.52f, p);
        p.setTextSize(h * 0.024f);
        p.setColor(0xAA00E5FF);
        cv.drawText("km/h", cx, cy + r * 0.78f, p);
        p.setTypeface(Typeface.DEFAULT);
    }

    private void drawNitroBar(Canvas cv, GameCore g) {
        float bw = h * 0.30f;
        float bh = h * 0.034f;
        float left = w - bw - h * 0.045f;
        float top = h * 0.375f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x66000000);
        cv.drawRoundRect(left, top, left + bw, top + bh, bh / 2f, bh / 2f, p);
        float k = clamp(g.nitro / 100f, 0f, 1f);
        if (k > 0.02f) {
            p.setColor(g.nitroActive ? 0xFFFF2D78 : 0xFF00E5FF);
            p.setShadowLayer(bh, 0f, 0f, g.nitroActive ? 0x99FF2D78 : 0x9900E5FF);
            cv.drawRoundRect(left, top, left + bw * k, top + bh, bh / 2f, bh / 2f, p);
            p.setShadowLayer(0f, 0f, 0f, 0);
        }
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(h * 0.024f);
        p.setColor(0xCCFFFFFF);
        cv.drawText("N2O", left, top - h * 0.012f, p);
    }

    private void drawPopups(Canvas cv, GameCore g) {
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        for (int i = 0; i < g.popups.size(); i++) {
            GameCore.Popup pop = g.popups.get(i);
            float k = clamp(pop.life / 1.6f, 0f, 1f);
            float rise = (1f - k) * h * 0.10f;
            float size = h * 0.052f * (0.85f + 0.35f * (1f - k));
            p.setTextSize(size);
            int a = (int) (255f * Math.min(1f, k * 2.2f));
            neonTextAlpha(cv, pop.text, w / 2f, h * 0.40f - rise, size, pop.color, a);
        }
        p.setTypeface(Typeface.DEFAULT);
    }

    private void drawCountdown(Canvas cv, GameCore g) {
        String txt;
        int color;
        if (g.phase == GameCore.PHASE_RACING && g.raceTime < 1.0f) {
            txt = "GO!";
            color = 0xFF69F0AE;
        } else {
            int n = (int) Math.ceil(g.countdown);
            txt = String.valueOf(Math.max(1, n));
            color = (n == 1) ? 0xFFFF5252 : 0xFFFFFFFF;
        }
        float size = h * 0.40f;
        neonText(cv, txt, w / 2f, h * 0.55f, size, color, 0xAA00E5FF, 0x88FF2D78);
    }

    // ================================================================ menus

    private void drawMenu(Canvas cv, GameView gv) {
        drawVeil(cv, 0x9905060F);

        float titleY = h * 0.235f;
        neonText(cv, "NEON RACER", w / 2f, titleY, h * 0.145f,
                0xFFFFFFFF, 0xBB00E5FF, 0xAAFF2D78);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(h * 0.034f);
        p.setColor(0xCCFF80AB);
        cv.drawText("N I G H T   C I T Y   R I V A L S", w / 2f, titleY + h * 0.075f, p);

        p.setTextSize(h * 0.030f);
        p.setColor(0xAAFFFFFF);
        String stats = String.format(Locale.US, "BEST %,d   ·   BANK %,d PTS   ·   %s",
                gv.bestScore, gv.bank, gv.playerName);
        cv.drawText(stats, w / 2f, h * 0.955f, p);

        p.setTextSize(h * 0.026f);
        p.setColor(0x77FFFFFF);
        cv.drawText("Gas to accelerate · N2O to boost · Survive the night",
                w / 2f, h * 0.905f, p);
    }

    private void drawGarage(Canvas cv, GameView gv) {
        drawVeil(cv, 0xB005060F);
        neonText(cv, "GARAGE", w / 2f, h * 0.135f, h * 0.085f,
                0xFFFFFFFF, 0x9900E5FF, 0x88FF2D78);

        for (int i = 0; i < 3; i++) {
            Controls.Button btn = findButton(gv, Controls.B_CAR0 + i);
            if (btn == null) {
                continue;
            }
            CarSpec spec = CarSpec.get(i);
            boolean selected = gv.selectedCar == i;
            boolean unlocked = btn.enabled;

            RectF r = btn.rect;
            p.setStyle(Paint.Style.FILL);
            p.setColor(selected ? 0xF016213E : 0xD00D1224);
            cv.drawRoundRect(r, h * 0.020f, h * 0.020f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(selected ? h * 0.006f : h * 0.0025f);
            p.setColor(selected ? 0xFF00E5FF : 0x55FFFFFF);
            if (selected) {
                p.setShadowLayer(h * 0.02f, 0f, 0f, 0x8800E5FF);
            }
            cv.drawRoundRect(r, h * 0.020f, h * 0.020f, p);
            p.setShadowLayer(0f, 0f, 0f, 0);

            // car art
            float carW = r.width() * 0.74f;
            drawCarShape(cv, r.centerX(), r.top + r.height() * 0.52f, carW,
                    spec.colorBody, spec.colorAccent, false, 0f, 0f, true, false, 1f);

            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(r.height() * 0.075f);
            p.setColor(unlocked ? 0xFFFFFFFF : 0x88FFFFFF);
            cv.drawText(spec.name, r.centerX(), r.top + r.height() * 0.70f, p);
            p.setTypeface(Typeface.DEFAULT);

            // stat bars
            String[] labels = {"SPEED", "ACCEL", "GRIP"};
            float[] vals = {
                    clamp((spec.topSpeedMult - 0.9f) / 0.35f, 0.05f, 1f),
                    clamp((spec.accelMult - 0.9f) / 0.35f, 0.05f, 1f),
                    clamp((spec.handlingMult - 0.85f) / 0.25f, 0.05f, 1f),
            };
            float barW = r.width() * 0.70f;
            float barH = r.height() * 0.032f;
            float bx = r.centerX() - barW / 2f;
            for (int s = 0; s < 3; s++) {
                float by = r.top + r.height() * (0.76f + s * 0.062f);
                p.setTextAlign(Paint.Align.LEFT);
                p.setTextSize(r.height() * 0.042f);
                p.setColor(0x99FFFFFF);
                cv.drawText(labels[s], bx, by + barH * 0.9f, p);
                float lx = bx + r.width() * 0.24f;
                p.setColor(0x33FFFFFF);
                cv.drawRoundRect(lx, by, lx + barW * 0.72f, by + barH, barH, barH, p);
                p.setColor(spec.colorAccent);
                cv.drawRoundRect(lx, by, lx + barW * 0.72f * vals[s], by + barH, barH, barH, p);
            }

            if (!unlocked) {
                p.setColor(0xB0000000);
                cv.drawRoundRect(r, h * 0.020f, h * 0.020f, p);
                drawLock(cv, r.centerX(), r.top + r.height() * 0.40f, r.height() * 0.10f);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextSize(r.height() * 0.070f);
                p.setColor(0xFFFFD54F);
                cv.drawText(String.format(Locale.US, "%,d PTS", spec.unlockCost),
                        r.centerX(), r.top + r.height() * 0.58f, p);
                p.setTypeface(Typeface.DEFAULT);
            } else if (selected) {
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(r.height() * 0.050f);
                p.setColor(0xFF69F0AE);
                cv.drawText("SELECTED", r.centerX(), r.top + r.height() * 0.955f, p);
            }
        }
    }

    private void drawHelp(Canvas cv, GameView gv) {
        drawVeil(cv, 0xCC05060F);
        neonText(cv, "HOW TO PLAY", w / 2f, h * 0.16f, h * 0.075f,
                0xFFFFFFFF, 0x9900E5FF, 0x88FF2D78);

        String[] lines = {
                "LEFT / RIGHT  —  steer your car",
                "GAS  —  accelerate     BRAKE  —  slow down",
                "N2O  —  nitro boost (fills from near misses)",
                "",
                "QUICK RACE  —  hit checkpoints for +10s before time runs out",
                "WANTED  —  escape the police: 3 armor hits and you're busted",
                "",
                "Draft past traffic for NEAR MISS bonuses and extra N2O",
                "Unlock faster cars with points earned in the GARAGE",
        };
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(h * 0.038f);
        float y = h * 0.30f;
        for (String line : lines) {
            p.setColor(line.isEmpty() ? 0x00FFFFFF : 0xDDFFFFFF);
            if (!line.isEmpty()) {
                cv.drawText(line, w / 2f, y, p);
            }
            y += h * 0.062f;
        }
    }

    private void drawOnline(Canvas cv, GameView gv) {
        drawVeil(cv, 0xCC05060F);
        neonText(cv, "ONLINE TOP", w / 2f, h * 0.16f, h * 0.075f,
                0xFFFFFFFF, 0x9900E5FF, 0x88FF2D78);

        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(h * 0.032f);
        LeaderboardRow[] rows = gv.lbRows;
        if (gv.lbLoading) {
            p.setColor(0xAAFFFFFF);
            cv.drawText("Loading global scores...", w / 2f, h * 0.40f, p);
        } else if (rows == null || rows.length == 0) {
            p.setColor(0xAAFFFFFF);
            cv.drawText("No scores yet — be the first!", w / 2f, h * 0.40f, p);
        } else {
            float y = h * 0.32f;
            for (int i = 0; i < rows.length; i++) {
                LeaderboardRow r = rows[i];
                boolean me = r.mine;
                p.setColor(me ? 0xFFFFD54F : 0x33FFFFFF);
                cv.drawRoundRect(w * 0.22f, y - h * 0.038f, w * 0.78f, y + h * 0.020f,
                        h * 0.012f, h * 0.012f, p);
                p.setTextAlign(Paint.Align.LEFT);
                p.setTextSize(h * 0.040f);
                p.setColor(me ? 0xFFFFD54F : 0xFF90A4AE);
                cv.drawText((i + 1) + ".", w * 0.24f, y, p);
                p.setColor(me ? 0xFFFFD54F : 0xFFFFFFFF);
                cv.drawText(r.name, w * 0.31f, y, p);
                p.setTextAlign(Paint.Align.RIGHT);
                p.setColor(me ? 0xFFFFD54F : 0xFF84FFFF);
                cv.drawText(String.format(Locale.US, "%,d", r.score), w * 0.76f, y, p);
                y += h * 0.085f;
            }
        }
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(h * 0.028f);
        p.setColor(0x77FFFFFF);
        cv.drawText("Scores are submitted automatically after every race",
                w / 2f, h * 0.80f, p);
    }

    /** Thin adapter so Renderer does not depend on org.json types. */
    public static final class LeaderboardRow {
        public String name;
        public int score;
        public boolean mine;
    }

    private void drawPause(Canvas cv, GameView gv) {
        neonText(cv, "PAUSED", w / 2f, h * 0.28f, h * 0.11f,
                0xFFFFFFFF, 0x9900E5FF, 0x88FF2D78);
    }

    private void drawResult(Canvas cv, GameView gv) {
        GameCore g = gv.core;
        drawVeil(cv, 0xCC05060F);

        boolean busted = g.finishReason == GameCore.REASON_BUSTED;
        String title = busted ? "BUSTED" : "TIME UP";
        neonText(cv, title, w / 2f, h * 0.155f, h * 0.11f,
                busted ? 0xFFFF5252 : 0xFFFFFFFF,
                busted ? 0x99FF1744 : 0x9900E5FF,
                0x88FF2D78);

        if (gv.newRecord) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(h * 0.040f);
            float blinkA = blink(g.animTime) ? 1f : 0.45f;
            p.setColor(Color_alpha(0xFFFFD54F, blinkA));
            cv.drawText("NEW RECORD!", w / 2f, h * 0.235f, p);
            p.setTypeface(Typeface.DEFAULT);
        }

        // stats
        float left = w * 0.30f;
        float right = w * 0.70f;
        float y = h * 0.335f;
        float step = h * 0.062f;
        String[][] stats = {
                {"SCORE", String.format(Locale.US, "%,d", g.score)},
                {"DISTANCE", String.format(Locale.US, "%,d m", (int) g.distanceMeters())},
                {"TOP SPEED", String.format(Locale.US, "%d km/h", (int) (g.topSpeedPct * 340f))},
                {"OVERTAKES", String.valueOf(g.overtakes)},
                {"NEAR MISSES", String.valueOf(g.nearMisses)},
                {"CHECKPOINTS", String.valueOf(g.checkpoints)},
                {"BANK TOTAL", String.format(Locale.US, "%,d PTS", gv.bank)},
        };
        if (g.mode == GameCore.MODE_WANTED) {
            stats[6] = new String[]{"HEAT REACHED", g.heat + " / 5"};
        }
        p.setTypeface(Typeface.DEFAULT_BOLD);
        for (String[] row : stats) {
            p.setTextAlign(Paint.Align.RIGHT);
            p.setTextSize(h * 0.036f);
            p.setColor(0x90FFFFFF);
            cv.drawText(row[0], left, y, p);
            p.setTextAlign(Paint.Align.LEFT);
            p.setColor(0xFFFFFFFF);
            cv.drawText(row[1], right, y, p);
            y += step;
        }
        p.setTypeface(Typeface.DEFAULT);

        // online status
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(h * 0.030f);
        if (gv.submitRank == -1) {
            p.setColor(0xAAFFFFFF);
            cv.drawText("Submitting score...", w / 2f, y + h * 0.020f, p);
        } else if (gv.submitRank >= 0) {
            p.setColor(0xFF69F0AE);
            cv.drawText(String.format(Locale.US, "GLOBAL RANK #%d", gv.submitRank),
                    w / 2f, y + h * 0.020f, p);
        } else if (gv.submitRank == -3) {
            p.setColor(0x88FFFFFF);
            cv.drawText("Saved locally · leaderboard offline", w / 2f, y + h * 0.020f, p);
        }
    }

    // ============================================================== buttons

    private void drawButtons(Canvas cv, GameView gv) {
        for (int i = 0; i < gv.buttons.size(); i++) {
            Controls.Button b = gv.buttons.get(i);
            boolean pressed = gv.pressedButton == b.id;
            float rr = Math.min(b.rect.width(), b.rect.height()) * 0.24f;

            p.setStyle(Paint.Style.FILL);
            int fill = pressed ? 0xF02A3F6E : 0xD9141B33;
            if (!b.enabled) {
                fill = 0x880D1224;
            }
            p.setColor(fill);
            cv.drawRoundRect(b.rect, rr, rr, p);

            int accent = accentFor(b.id);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(pressed ? h * 0.005f : h * 0.0028f);
            p.setColor(b.enabled ? accent : 0x44FFFFFF);
            if (pressed && b.enabled) {
                p.setShadowLayer(h * 0.018f, 0f, 0f, accent);
            }
            cv.drawRoundRect(b.rect, rr, rr, p);
            p.setShadowLayer(0f, 0f, 0f, 0);

            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            float ts = Math.min(b.rect.height() * 0.40f, h * 0.045f);
            if (b.label.length() > 12) {
                ts *= 0.82f;
            }
            p.setTextSize(ts);
            p.setColor(b.enabled ? 0xFFFFFFFF : 0x66FFFFFF);
            float cy = b.rect.centerY() - (p.ascent() + p.descent()) / 2f;
            cv.drawText(b.label, b.rect.centerX(), cy, p);
            p.setTypeface(Typeface.DEFAULT);
        }
    }

    private int accentFor(int id) {
        if (id == Controls.B_WANTED || id == Controls.B_QUIT) {
            return 0xFFFF2D78;
        }
        if (id == Controls.B_START || id == Controls.B_RETRY || id == Controls.B_SPRINT) {
            return 0xFF00E5FF;
        }
        if (id == Controls.B_SOUND) {
            return 0xFFFFD54F;
        }
        return 0xFF7C4DFF;
    }

    // ============================================================== helpers

    private Controls.Button findButton(GameView gv, int id) {
        for (int i = 0; i < gv.buttons.size(); i++) {
            if (gv.buttons.get(i).id == id) {
                return gv.buttons.get(i);
            }
        }
        return null;
    }

    private void drawVeil(Canvas cv, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        cv.drawRect(0f, 0f, w, h, p);
    }

    private void neonText(Canvas cv, String text, float cx, float cy, float size,
                          int core, int glowA, int glowB) {
        neonTextAlpha(cv, text, cx, cy, size, core, 255, glowA, glowB);
    }

    private void neonTextAlpha(Canvas cv, String text, float cx, float cy, float size,
                               int core, int alpha) {
        neonTextAlpha(cv, text, cx, cy, size, core, alpha, 0x9900E5FF, 0x88FF2D78);
    }

    private void neonTextAlpha(Canvas cv, String text, float cx, float cy, float size,
                               int core, int alpha, int glowA, int glowB) {
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(size);
        p.setColor(Color_alpha(glowA, alpha / 255f));
        p.setShadowLayer(size * 0.45f, 0f, 0f, glowA);
        cv.drawText(text, cx, cy, p);
        p.setColor(Color_alpha(glowB, alpha / 255f));
        p.setShadowLayer(size * 0.22f, 0f, 0f, glowB);
        cv.drawText(text, cx, cy, p);
        p.setShadowLayer(0f, 0f, 0f, 0);
        p.setColor(Color_alpha(core, alpha / 255f));
        cv.drawText(text, cx, cy, p);
        p.setTypeface(Typeface.DEFAULT);
    }

    private void drawStar(Canvas cv, float cx, float cy, float r, int color, boolean glow) {
        path.rewind();
        for (int i = 0; i < 10; i++) {
            double ang = Math.PI / 2 + i * Math.PI / 5;
            float rad = (i % 2 == 0) ? r : r * 0.45f;
            float px = cx + (float) Math.cos(ang) * rad;
            float py = cy - (float) Math.sin(ang) * rad;
            if (i == 0) {
                path.moveTo(px, py);
            } else {
                path.lineTo(px, py);
            }
        }
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        if (glow) {
            p.setShadowLayer(r * 0.8f, 0f, 0f, color);
        }
        cv.drawPath(path, p);
        p.setShadowLayer(0f, 0f, 0f, 0);
    }

    private void drawLock(Canvas cv, float cx, float cy, float size) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFD54F);
        rect.set(cx - size * 0.7f, cy - size * 0.1f, cx + size * 0.7f, cy + size * 0.9f);
        cv.drawRoundRect(rect, size * 0.18f, size * 0.18f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(size * 0.22f);
        p.setColor(0xFFFFD54F);
        rect.set(cx - size * 0.45f, cy - size * 0.75f, cx + size * 0.45f, cy + size * 0.25f);
        cv.drawArc(rect, 180f, 180f, false, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF1A1A1A);
        cv.drawCircle(cx, cy + size * 0.40f, size * 0.16f, p);
    }

    private static boolean blink(float t) {
        return ((int) (t * 3f)) % 2 == 0;
    }

    private static float frac(float v) {
        return v - (float) Math.floor(v);
    }

    private static float mod(float v, float m) {
        return ((v % m) + m) % m;
    }

    private static int darken(int color, float factor, int alpha) {
        int r = (int) (((color >> 16) & 0xFF) * factor);
        int g = (int) (((color >> 8) & 0xFF) * factor);
        int b = (int) ((color & 0xFF) * factor);
        return (alpha << 24) | (r << 16) | (g << 8) | b;
    }

    private static int withAlpha(int color, int alpha) {
        return (alpha << 24) | (color & 0xFFFFFF);
    }

    private static int Color_alpha(int color, float a) {
        int ai = (int) (clamp(a, 0f, 1f) * 255f);
        return (ai << 24) | (color & 0xFFFFFF);
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
