package ai.arena.neonracer.tools;

import ai.arena.neonracer.core.GameCore;
import ai.arena.neonracer.core.Input;
import ai.arena.neonracer.core.Track;

/**
 * Headless simulation test: runs the game core for a few simulated minutes
 * with scripted input and asserts invariants (progress, score, no NaN, AI).
 * Compile & run with plain javac/java against android.jar on the classpath.
 */
public final class SimTest {

    private static int failures;

    public static void main(String[] args) {
        testSprint();
        testWanted();
        testAttract();
        testTrack();
        if (failures == 0) {
            System.out.println("ALL TESTS PASSED");
        } else {
            System.out.println(failures + " TEST(S) FAILED");
            System.exit(1);
        }
    }

    private static void check(boolean cond, String msg) {
        if (!cond) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static void testTrack() {
        Track t = new Track();
        check(t.count > 800, "track has segments: " + t.count);
        check(t.length == t.count * Track.SEG_LEN, "track length consistent");
        check(t.indexOf(-500f) >= 0 && t.indexOf(-500f) < t.count, "negative z wraps");
        float d = t.wrapDelta(100f, t.length - 100f);
        check(Math.abs(d - 200f) < 1f, "wrapDelta near seam, got " + d);
        int cps = 0;
        for (Track.Segment s : t.segments) {
            if (s.checkpoint) {
                cps++;
            }
            check(Float.isFinite(s.p1.worldY), "segment y finite");
        }
        check(cps >= 2, "checkpoints exist: " + cps);
        System.out.println("track ok: " + t.count + " segments, " + cps + " checkpoints");
    }

    private static void testSprint() {
        GameCore g = new GameCore();
        g.startRace(GameCore.MODE_SPRINT, 0);
        Input in = new Input();
        in.gas = true;
        float simTime = 0f;
        int events = 0;
        boolean reachedRacing = false;
        while (simTime < 120f && g.phase != GameCore.PHASE_FINISHED) {
            // scripted driver: steer with the curves, tap nitro occasionally
            Track.Segment seg = g.track.segmentAt(g.position + Track.PLAYER_Z);
            in.left = seg.curve > 1.5f && g.playerX > -0.5f;
            in.right = seg.curve < -1.5f && g.playerX < 0.5f;
            in.nitro = ((int) simTime % 17) == 3;
            g.update(1f / 60f, in);
            simTime += 1f / 60f;
            int ev;
            while ((ev = g.pollEvent()) != GameCore.EV_NONE) {
                events++;
            }
            if (g.phase == GameCore.PHASE_RACING) {
                reachedRacing = true;
            }
            check(Float.isFinite(g.playerX) && Float.isFinite(g.speed), "state finite");
            check(g.speed >= 0f && g.speed <= g.topSpeed() * 1.4f, "speed in range");
            check(Math.abs(g.playerX) <= 2.45f, "playerX clamped");
        }
        check(reachedRacing, "entered racing phase");
        check(g.phase == GameCore.PHASE_FINISHED, "race finished, phase=" + g.phase);
        check(g.finishReason == GameCore.REASON_TIME_UP, "finished by time up");
        check(g.score > 500, "score accumulated: " + g.score);
        check(g.distanceMeters() > 500f, "distance covered: " + g.distanceMeters());
        check(g.topSpeedPct > 0.5f, "reached decent speed: " + g.topSpeedPct);
        check(events >= 3, "events fired: " + events);
        System.out.println(String.format(
                "sprint ok: score=%d dist=%.0fm top=%.0f%% near=%d over=%d time=%.1fs",
                g.score, g.distanceMeters(), g.topSpeedPct * 100,
                g.nearMisses, g.overtakes, simTime));
    }

    private static void testWanted() {
        GameCore g = new GameCore();
        g.startRace(GameCore.MODE_WANTED, 2);
        Input in = new Input();
        in.gas = true;
        float simTime = 0f;
        boolean sawCop = false;
        boolean sawHeat = false;
        while (simTime < 240f && g.phase != GameCore.PHASE_FINISHED) {
            Track.Segment seg = g.track.segmentAt(g.position + Track.PLAYER_Z);
            in.left = seg.curve > 1.5f;
            in.right = seg.curve < -1.5f;
            g.update(1f / 60f, in);
            simTime += 1f / 60f;
            if (g.copCount > 0) {
                sawCop = true;
            }
            if (g.heat > 1) {
                sawHeat = true;
            }
            check(Float.isFinite(g.speed), "wanted speed finite");
        }
        check(sawCop, "police spawned");
        check(sawHeat, "heat increased to " + g.heat);
        check(g.phase == GameCore.PHASE_FINISHED, "wanted ended, phase=" + g.phase);
        check(g.finishReason == GameCore.REASON_BUSTED, "busted, reason=" + g.finishReason);
        check(g.score > 500, "wanted score: " + g.score);
        System.out.println(String.format(
                "wanted ok: score=%d heat=%d damage=%d survived=%.1fs",
                g.score, g.heat, g.damage, simTime));
    }

    private static void testAttract() {
        GameCore g = new GameCore();
        Input in = new Input();
        float px0 = g.position;
        for (int i = 0; i < 600; i++) {
            g.update(1f / 60f, in);
        }
        check(g.phase == GameCore.PHASE_ATTRACT, "stays in attract");
        check(g.position != px0, "attract camera moves");
        check(Float.isFinite(g.playerX), "attract x finite");
        System.out.println("attract ok");
    }
}
