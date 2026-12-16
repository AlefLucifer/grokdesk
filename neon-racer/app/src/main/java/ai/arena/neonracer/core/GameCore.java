package ai.arena.neonracer.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Random;

/**
 * Pure-Java game simulation: player physics, traffic AI, police chase,
 * scoring, checkpoints, particles and popups. No Android dependencies so it
 * can be unit-tested headlessly.
 */
public final class GameCore {

    public static final int MODE_SPRINT = 0;
    public static final int MODE_WANTED = 1;

    public static final int PHASE_ATTRACT = 0;
    public static final int PHASE_COUNTDOWN = 1;
    public static final int PHASE_RACING = 2;
    public static final int PHASE_FINISHED = 3;

    public static final int EV_NONE = 0;
    public static final int EV_GO = 1;
    public static final int EV_CHECKPOINT = 2;
    public static final int EV_NEARMISS = 3;
    public static final int EV_CRASH = 4;
    public static final int EV_HEAT = 5;
    public static final int EV_FINISH = 6;
    public static final int EV_NITRO = 7;

    public static final int REASON_TIME_UP = 0;
    public static final int REASON_BUSTED = 1;

    public static final int TRAFFIC_COUNT = 16;
    public static final int COP_MAX = 4;
    public static final int MAX_PARTICLES = 160;

    private static final float BASE_TOP_SPEED = 12000f;
    private static final float START_TIME = 45f;
    private static final float CHECKPOINT_BONUS = 10f;

    public final Track track = new Track();

    public int mode = MODE_SPRINT;
    public int phase = PHASE_ATTRACT;
    public int carIdx = 0;

    public float position;
    public float playerX;
    public float speed;
    public float nitro = 100f;
    public boolean nitroActive;
    public float traveled;
    public float raceTime;
    public float timer = START_TIME;
    public float countdown;

    public int score;
    public float scoreFrac;
    public float topSpeedPct;
    public int nearMisses;
    public int overtakes;
    public int checkpoints;
    public int damage;
    public int heat = 1;
    public float heatTimer;
    public int finishReason = -1;

    public float shake;
    public float flashRed;
    public float flashCyan;
    public float skyOffset;
    public float animTime;
    /** Smoothed steering for visual lean (-1..1). */
    public float steerVisual;

    public static final class Car {
        public float z;
        public float x;
        public float speed;
        public float prevDz;
        public int colorIdx;
        public boolean cop;
        public float siren;
        public boolean active;
    }

    public final Car[] traffic = new Car[TRAFFIC_COUNT];
    public final Car[] cops = new Car[COP_MAX];
    public int copCount;
    public float copSpawnTimer;

    public static final class Particle {
        public float x, y, vx, vy, life, maxLife, size;
        public int type; // 0 smoke, 1 spark, 2 flame, 3 glow
        public int color;
    }

    public final Particle[] particles = new Particle[MAX_PARTICLES];
    public int particleCount;

    public static final class Popup {
        public String text;
        public float life;
        public int color;
    }

    public final ArrayList<Popup> popups = new ArrayList<Popup>();

    private final ArrayDeque<Integer> events = new ArrayDeque<Integer>();
    private final Random rng = new Random(0xC0FFEE);
    private float crashCooldown;
    private int lastSegIdx;

    public GameCore() {
        for (int i = 0; i < TRAFFIC_COUNT; i++) {
            traffic[i] = new Car();
        }
        for (int i = 0; i < COP_MAX; i++) {
            cops[i] = new Car();
        }
        for (int i = 0; i < MAX_PARTICLES; i++) {
            particles[i] = new Particle();
        }
        resetTraffic();
        phase = PHASE_ATTRACT;
        speed = BASE_TOP_SPEED * 0.5f;
    }

    public CarSpec car() {
        return CarSpec.get(carIdx);
    }

    public float topSpeed() {
        return BASE_TOP_SPEED * car().topSpeedMult;
    }

    public int pollEvent() {
        Integer e = events.poll();
        return e == null ? EV_NONE : e;
    }

    private void fire(int ev) {
        events.addLast(ev);
    }

    // ------------------------------------------------------------------ setup

    public void startRace(int raceMode, int selectedCar) {
        this.mode = raceMode;
        this.carIdx = selectedCar;
        position = 0f;
        playerX = 0f;
        speed = 0f;
        nitro = 100f;
        nitroActive = false;
        traveled = 0f;
        raceTime = 0f;
        timer = START_TIME;
        countdown = 3.4f;
        phase = PHASE_COUNTDOWN;
        score = 0;
        scoreFrac = 0f;
        topSpeedPct = 0f;
        nearMisses = 0;
        overtakes = 0;
        checkpoints = 0;
        damage = 0;
        heat = 1;
        heatTimer = 0f;
        finishReason = -1;
        shake = 0f;
        flashRed = 0f;
        flashCyan = 0f;
        particleCount = 0;
        popups.clear();
        events.clear();
        crashCooldown = 0f;
        copSpawnTimer = 0f;
        copCount = 0;
        for (int i = 0; i < COP_MAX; i++) {
            cops[i].active = false;
        }
        resetTraffic();
        lastSegIdx = 0;
    }

    /** Back to the attract-mode drive-through shown behind the menus. */
    public void toAttract() {
        phase = PHASE_ATTRACT;
        nitroActive = false;
        damage = 0;
        copCount = 0;
        for (int i = 0; i < COP_MAX; i++) {
            cops[i].active = false;
        }
        resetTraffic();
        events.clear();
        popups.clear();
        particleCount = 0;
        speed = BASE_TOP_SPEED * 0.5f;
        timer = START_TIME;
        countdown = 0f;
        finishReason = -1;
    }

    private void resetTraffic() {
        float ts = BASE_TOP_SPEED;
        for (int i = 0; i < TRAFFIC_COUNT; i++) {
            Car c = traffic[i];
            c.z = rng.nextFloat() * track.length;
            c.x = laneX(rng.nextInt(Track.LANES));
            c.speed = ts * (0.34f + rng.nextFloat() * 0.30f);
            c.colorIdx = rng.nextInt(5);
            c.cop = false;
            c.active = true;
            c.prevDz = 1f;
        }
    }

    public static float laneX(int lane) {
        switch (lane) {
            case 0:
                return -0.75f;
            case 1:
                return -0.25f;
            case 2:
                return 0.25f;
            default:
                return 0.75f;
        }
    }

    // ---------------------------------------------------------------- update

    public void update(float dt, Input in) {
        if (dt > 0.05f) {
            dt = 0.05f;
        }
        if (dt <= 0f) {
            return;
        }
        animTime += dt;
        if (shake > 0f) {
            shake = Math.max(0f, shake - dt * 2.4f);
        }
        if (flashRed > 0f) {
            flashRed = Math.max(0f, flashRed - dt * 2.6f);
        }
        if (flashCyan > 0f) {
            flashCyan = Math.max(0f, flashCyan - dt * 2.2f);
        }
        if (crashCooldown > 0f) {
            crashCooldown -= dt;
        }
        updateParticles(dt);
        updatePopups(dt);

        switch (phase) {
            case PHASE_ATTRACT:
                updateAttract(dt);
                break;
            case PHASE_COUNTDOWN:
                countdown -= dt;
                updateTraffic(dt, false);
                if (countdown <= 0f) {
                    countdown = 0f;
                    phase = PHASE_RACING;
                    fire(EV_GO);
                }
                break;
            case PHASE_RACING:
                updateRace(dt, in);
                break;
            case PHASE_FINISHED:
                speed = Math.max(0f, speed - 5200f * dt);
                advance(dt);
                updateTraffic(dt, false);
                if (mode == MODE_WANTED) {
                    updateCops(dt);
                }
                break;
            default:
                break;
        }
    }

    private void advance(float dt) {
        position += speed * dt;
        traveled += speed * dt;
        while (position >= track.length) {
            position -= track.length;
        }
        while (position < 0f) {
            position += track.length;
        }
    }

    private void updateAttract(float dt) {
        float ts = BASE_TOP_SPEED;
        speed = ts * 0.55f;
        advance(dt);
        Track.Segment seg = track.segmentAt(position + Track.PLAYER_Z);
        float targetX = clamp(-seg.curve * 0.14f, -0.6f, 0.6f);
        playerX += (targetX - playerX) * Math.min(1f, 1.6f * dt);
        steerVisual += (clamp(targetX * 2.2f, -1f, 1f) - steerVisual) * Math.min(1f, 8f * dt);
        skyOffset += seg.curve * 0.55f * dt * 0.6f;
        nitro = 100f;
        updateTraffic(dt, false);
    }

    private void updateRace(float dt, Input in) {
        raceTime += dt;
        CarSpec c = car();
        float ts = topSpeed();

        // ---- nitro
        boolean wantNitro = in.nitro && nitro > 1f && speed > 1200f;
        if (wantNitro) {
            if (!nitroActive) {
                nitroActive = true;
                fire(EV_NITRO);
                flashCyan = Math.max(flashCyan, 0.55f);
            }
            nitro = Math.max(0f, nitro - 33f * dt);
        } else {
            nitroActive = false;
        }
        if (!nitroActive) {
            nitro = Math.min(100f, nitro + 5.5f * dt);
        }

        // ---- longitudinal
        float accelRate = ts / 4.0f * c.accelMult * (nitroActive ? 1.7f : 1f);
        float cap = ts * (nitroActive ? 1.35f : 1f);
        if (in.gas || nitroActive) {
            speed += accelRate * dt;
        } else {
            speed -= (ts / 6f) * dt;
        }
        if (in.brake) {
            speed -= ts * 0.9f * dt;
        }

        // ---- off-road
        boolean offroad = Math.abs(playerX) > 1f;
        if (offroad) {
            if (speed > ts * 0.30f) {
                speed -= (ts / 2.2f) * dt;
            }
            if ((int) (animTime * 20f) % 3 == 0) {
                spawnSmoke();
            }
        }
        if (speed < 0f) {
            speed = 0f;
        }
        if (speed > cap) {
            speed = cap;
        }

        // ---- steering + centrifugal force
        float steer = (in.left ? -1f : 0f) + (in.right ? 1f : 0f);
        float speedPct = Math.min(1f, speed / ts);
        float dx = dt * 1.9f * speedPct * c.handlingMult;
        playerX += steer * dx;
        steerVisual += (steer - steerVisual) * Math.min(1f, 10f * dt);
        Track.Segment seg = track.segmentAt(position + Track.PLAYER_Z);
        playerX -= dx * speedPct * seg.curve * 0.32f;
        playerX = clamp(playerX, -2.4f, 2.4f);

        // ---- barrier walls just off the asphalt
        if (Math.abs(playerX) > 1.18f) {
            playerX = Math.signum(playerX) * 1.18f;
            if (speed > ts * 0.45f) {
                speed *= 0.975f;
                shake = Math.max(shake, 0.35f);
                spawnSparks(3);
            }
        }

        // ---- move
        advance(dt);
        skyOffset += seg.curve * speedPct * dt * 0.6f;

        // ---- AI
        updateTraffic(dt, true);
        if (mode == MODE_WANTED) {
            updateCops(dt);
        }

        // ---- scoring
        scoreFrac += speedPct * 90f * dt * (mode == MODE_WANTED ? heat : 1f);
        score = (int) scoreFrac;
        if (speedPct > topSpeedPct) {
            topSpeedPct = speedPct;
        }

        // ---- mode rules
        if (mode == MODE_SPRINT) {
            timer -= dt;
            checkCheckpoints();
            if (timer <= 0f) {
                timer = 0f;
                finish(REASON_TIME_UP);
            }
        } else {
            heatTimer += dt;
            float need = 24f - heat * 2.5f;
            if (heat < 5 && heatTimer >= need) {
                heatTimer = 0f;
                heat++;
                fire(EV_HEAT);
                addPopup("HEAT " + heat, 0xFFFFB300);
            }
        }

        // ---- nitro exhaust particles
        if (nitroActive) {
            spawnFlame();
            spawnFlame();
        }
    }

    private void checkCheckpoints() {
        int cur = track.indexOf(position + Track.PLAYER_Z);
        if (cur == lastSegIdx) {
            return;
        }
        int i = lastSegIdx;
        int steps = 0;
        while (i != cur && steps < 24) {
            i = (i + 1) % track.count;
            steps++;
            if (track.segments[i].checkpoint) {
                timer += CHECKPOINT_BONUS;
                checkpoints++;
                scoreFrac += 500f;
                score = (int) scoreFrac;
                nitro = Math.min(100f, nitro + 25f);
                fire(EV_CHECKPOINT);
                addPopup("+10s CHECKPOINT", 0xFF00E5FF);
            }
        }
        lastSegIdx = cur;
    }

    private void updateTraffic(float dt, boolean collidable) {
        float pwz = position + Track.PLAYER_Z;
        float ts = topSpeed();
        for (int ci = 0; ci < TRAFFIC_COUNT; ci++) {
            Car car = traffic[ci];
            car.z += car.speed * dt;
            if (car.z >= track.length) {
                car.z -= track.length;
            }
            if (car.z < 0f) {
                car.z += track.length;
            }
            float dz = track.wrapDelta(car.z, pwz);
            if (dz < -3500f) {
                car.z = pwz + 9000f + rng.nextFloat() * 55000f;
                if (car.z >= track.length) {
                    car.z -= track.length;
                }
                car.x = laneX(rng.nextInt(Track.LANES));
                car.speed = ts * (0.34f + rng.nextFloat() * 0.30f);
                car.prevDz = 1f;
                continue;
            }
            float dx = car.x - playerX;
            if (collidable && crashCooldown <= 0f
                    && Math.abs(dz) < 620f && Math.abs(dx) < 0.30f) {
                crash(0.5f);
                car.x += (dx >= 0f ? 0.35f : -0.35f);
                car.speed *= 0.7f;
                car.prevDz = dz;
                continue;
            }
            if (collidable && car.prevDz > 0f && dz <= 0f
                    && Math.abs(dx) < 0.55f && speed / ts > 0.45f) {
                overtakes++;
                if (Math.abs(dx) >= 0.30f) {
                    nearMisses++;
                    scoreFrac += 150f;
                    score = (int) scoreFrac;
                    nitro = Math.min(100f, nitro + 8f);
                    fire(EV_NEARMISS);
                    addPopup("NEAR MISS +150", 0xFFFFEB3B);
                }
            }
            car.prevDz = dz;
        }
    }

    private void updateCops(float dt) {
        float pwz = position + Track.PLAYER_Z;
        float ts = topSpeed();

        if (raceTime > 6f) {
            copSpawnTimer -= dt;
            int desired = Math.min(COP_MAX, heat);
            if (copCount < desired && copSpawnTimer <= 0f) {
                spawnCop(pwz);
                copSpawnTimer = 5f;
            }
        }

        for (int i = 0; i < COP_MAX; i++) {
            Car cop = cops[i];
            if (!cop.active) {
                continue;
            }
            float dz = track.wrapDelta(cop.z, pwz);
            if (dz < -18000f) {
                cop.z = pwz - 7000f;
                if (cop.z < 0f) {
                    cop.z += track.length;
                }
                dz = track.wrapDelta(cop.z, pwz);
            }
            float target = ts * (0.93f + 0.05f * heat);
            if (dz > 25000f) {
                target = speed * 0.97f;
            }
            cop.speed += (target - cop.speed) * Math.min(1f, 1.2f * dt);
            cop.z += cop.speed * dt;
            if (cop.z >= track.length) {
                cop.z -= track.length;
            }
            if (cop.z < 0f) {
                cop.z += track.length;
            }
            float want = clamp(playerX, -1f, 1f);
            cop.x += (want - cop.x) * Math.min(1f, (0.7f + 0.25f * heat) * dt);
            cop.siren += dt;

            dz = track.wrapDelta(cop.z, pwz);
            if (crashCooldown <= 0f && Math.abs(dz) < 620f
                    && Math.abs(cop.x - playerX) < 0.34f) {
                damage++;
                crash(0.75f);
                cop.z -= 1400f;
                if (cop.z < 0f) {
                    cop.z += track.length;
                }
                cop.speed *= 0.45f;
                if (damage >= 3) {
                    addPopup("BUSTED!", 0xFFFF1744);
                    finish(REASON_BUSTED);
                    return;
                }
                addPopup("RAMMED!", 0xFFFF5252);
            }
        }
    }

    private void spawnCop(float pwz) {
        for (int i = 0; i < COP_MAX; i++) {
            if (!cops[i].active) {
                Car c = cops[i];
                c.active = true;
                c.cop = true;
                c.z = pwz - (6500f + rng.nextFloat() * 3000f);
                if (c.z < 0f) {
                    c.z += track.length;
                }
                c.x = clamp(playerX, -1f, 1f) + (rng.nextFloat() - 0.5f) * 0.4f;
                c.speed = ts0() * 0.9f;
                c.prevDz = -1f;
                c.siren = rng.nextFloat() * 2f;
                copCount++;
                return;
            }
        }
    }

    private float ts0() {
        return topSpeed();
    }

    public void crash(float severity) {
        crashCooldown = 1.0f;
        speed *= (1f - severity * 0.6f);
        shake = Math.max(shake, severity);
        flashRed = Math.max(flashRed, severity);
        spawnSparks(14);
        fire(EV_CRASH);
    }

    private void finish(int reason) {
        if (phase == PHASE_FINISHED) {
            return;
        }
        phase = PHASE_FINISHED;
        finishReason = reason;
        copCount = 0; // stop further logic; visuals keep their last state
        fire(EV_FINISH);
    }

    // ------------------------------------------------------------------- fx

    private Particle allocParticle() {
        if (particleCount >= MAX_PARTICLES) {
            // recycle the oldest
            Particle oldest = particles[0];
            System.arraycopy(particles, 1, particles, 0, MAX_PARTICLES - 1);
            particleCount = MAX_PARTICLES - 1;
            oldest.life = 0f;
        }
        return particles[particleCount++];
    }

    private void spawnSparks(int n) {
        for (int i = 0; i < n; i++) {
            Particle p = allocParticle();
            p.type = 1;
            p.x = 0.5f + (rng.nextFloat() - 0.5f) * 0.05f;
            p.y = 0.80f;
            p.vx = (rng.nextFloat() - 0.5f) * 0.9f;
            p.vy = -0.25f - rng.nextFloat() * 0.7f;
            p.maxLife = 0.35f + rng.nextFloat() * 0.3f;
            p.life = p.maxLife;
            p.size = 0.006f + rng.nextFloat() * 0.007f;
            p.color = rng.nextBoolean() ? 0xFFFFEE58 : 0xFFFF8A00;
        }
    }

    private void spawnSmoke() {
        if (particleCount >= MAX_PARTICLES) {
            return;
        }
        Particle p = allocParticle();
        p.type = 0;
        p.x = 0.5f + (rng.nextFloat() - 0.5f) * 0.08f;
        p.y = 0.84f;
        p.vx = (rng.nextFloat() - 0.5f) * 0.15f;
        p.vy = -0.10f - rng.nextFloat() * 0.12f;
        p.maxLife = 0.6f + rng.nextFloat() * 0.4f;
        p.life = p.maxLife;
        p.size = 0.02f + rng.nextFloat() * 0.03f;
        p.color = 0xFF9AA5B1;
    }

    private void spawnFlame() {
        if (particleCount >= MAX_PARTICLES - 4) {
            return;
        }
        for (int side = -1; side <= 1; side += 2) {
            Particle p = allocParticle();
            p.type = 2;
            p.x = 0.5f + side * 0.035f;
            p.y = 0.845f;
            p.vx = side * 0.03f + (rng.nextFloat() - 0.5f) * 0.05f;
            p.vy = 0.25f + rng.nextFloat() * 0.25f;
            p.maxLife = 0.22f + rng.nextFloat() * 0.15f;
            p.life = p.maxLife;
            p.size = 0.014f + rng.nextFloat() * 0.014f;
            p.color = rng.nextBoolean() ? 0xFF00E5FF : 0xFF7C4DFF;
        }
    }

    private void updateParticles(float dt) {
        int alive = 0;
        for (int i = 0; i < particleCount; i++) {
            Particle p = particles[i];
            p.life -= dt;
            if (p.life <= 0f) {
                continue;
            }
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            if (p.type == 0) {
                p.size += dt * 0.05f; // smoke grows
            }
            particles[alive++] = p;
        }
        particleCount = alive;
    }

    public void addPopup(String text, int color) {
        Popup p = new Popup();
        p.text = text;
        p.life = 1.6f;
        p.color = color;
        popups.add(p);
        while (popups.size() > 6) {
            popups.remove(0);
        }
    }

    private void updatePopups(float dt) {
        for (int i = popups.size() - 1; i >= 0; i--) {
            Popup p = popups.get(i);
            p.life -= dt;
            if (p.life <= 0f) {
                popups.remove(i);
            }
        }
    }

    // ------------------------------------------------------------- helpers

    public float speedKmh() {
        float ts = topSpeed();
        if (ts <= 0f) {
            return 0f;
        }
        return Math.min(999f, (speed / ts) * 340f);
    }

    public float distanceMeters() {
        return traveled / 100f;
    }

    public static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
