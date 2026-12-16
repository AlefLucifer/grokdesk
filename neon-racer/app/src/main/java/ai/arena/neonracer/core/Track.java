package ai.arena.neonracer.core;

/**
 * Pseudo-3D road model: a looping list of segments with curves and hills.
 * Based on classic outrun-style projection math (segment-wise perspective).
 */
public final class Track {

    public static final int SEG_LEN = 200;
    public static final int LANES = 4;
    public static final float ROAD_WIDTH = 2000f;
    public static final float CAMERA_HEIGHT = 1000f;
    /** 1 / tan(fov/2) with fov = 100 degrees. */
    public static final float CAMERA_DEPTH = 0.8391f;
    public static final float FOG_DENSITY = 5f;
    public static final int DRAW_DISTANCE = 240;
    /** Camera sits this far behind the player. */
    public static final float PLAYER_Z = CAMERA_HEIGHT * CAMERA_DEPTH;
    public static final int CHECKPOINT_EVERY = 400; // segments

    /** One projected point of a segment. */
    public static final class Point {
        public float worldX, worldY, worldZ;
        public float cameraX, cameraY, cameraZ;
        public float screenX, screenY, screenScale, screenW;
        public boolean visible;
    }

    public static final class Segment {
        public final Point p1 = new Point();
        public final Point p2 = new Point();
        public float curve;
        public int index;
        /** 1 = fully visible, 0 = fully fogged. */
        public float fog = 1f;
        /** Bottom clip bound (screen y) for sprites/cars on this segment. */
        public int clipY;
        public boolean looped;
        /** 0 none, 1 neon pylon, 2 billboard, 3 street light. */
        public int spriteType;
        /** -1 left side, +1 right side of the road. */
        public int spriteSide;
        public long spriteSeed;
        public boolean checkpoint;
    }

    public final Segment[] segments;
    public final int count;
    public final float length;

    public Track() {
        // Build into a temporary list first, then freeze into an array.
        java.util.ArrayList<Segment> tmp = new java.util.ArrayList<Segment>();
        build(tmp);
        segments = tmp.toArray(new Segment[0]);
        count = segments.length;
        length = count * SEG_LEN;
        // second pass: per-segment scenery decisions that need neighbours
        for (int i = 0; i < count; i++) {
            decorate(segments[i], i);
        }
    }

    private static float lastY(java.util.ArrayList<Segment> list) {
        return list.isEmpty() ? 0f : list.get(list.size() - 1).p2.worldY;
    }

    private static void addSegment(java.util.ArrayList<Segment> list, float curve, float y) {
        int n = list.size();
        Segment s = new Segment();
        s.index = n;
        s.p1.worldX = 0f;
        s.p2.worldX = 0f;
        s.p1.worldY = n > 0 ? list.get(n - 1).p2.worldY : 0f;
        s.p1.worldZ = n * SEG_LEN;
        s.p2.worldY = y;
        s.p2.worldZ = (n + 1) * SEG_LEN;
        s.curve = curve;
        list.add(s);
    }

    private static float easeIn(float a, float b, float p) {
        return a + (b - a) * p * p;
    }

    private static float easeOut(float a, float b, float p) {
        return a + (b - a) * (float) (1.0 - (1.0 - p) * (1.0 - p));
    }

    private static float easeInOut(float a, float b, float p) {
        return a + (b - a) * ((float) (-Math.cos(p * Math.PI) / 2.0 + 0.5));
    }

    /** enter/hold/leave section with eased curve and elevation change y (in segment units). */
    private static void addRoad(java.util.ArrayList<Segment> list, int enter, int hold, int leave,
                                float curve, float y) {
        float startY = lastY(list);
        float endY = startY + y * SEG_LEN;
        float total = enter + hold + leave;
        for (int i = 0; i < enter; i++) {
            addSegment(list, easeIn(0f, curve, i / (float) enter),
                    easeInOut(startY, endY, i / total));
        }
        for (int i = 0; i < hold; i++) {
            addSegment(list, curve, easeInOut(startY, endY, (enter + i) / total));
        }
        for (int i = 0; i < leave; i++) {
            addSegment(list, easeInOut(curve, 0f, i / (float) leave),
                    easeInOut(startY, endY, (enter + hold + i) / total));
        }
    }

    private void build(java.util.ArrayList<Segment> list) {
        // Night-city circuit: straights, sweeps, S-curves, hills. Hills sum to 0 for a clean loop.
        addRoad(list, 60, 120, 60, 0f, 0f);        // main straight
        addRoad(list, 40, 70, 40, 4f, 20f);        // right sweeper + climb
        addRoad(list, 30, 50, 30, -4f, -20f);      // left descent
        addRoad(list, 25, 30, 25, 6f, 0f);         // sharp right
        addRoad(list, 40, 90, 40, 0f, 40f);        // big hill on a straight
        addRoad(list, 30, 35, 30, -7f, 0f);        // hairpin left
        addRoad(list, 20, 70, 20, 3f, -30f);       // right downhill
        addRoad(list, 35, 100, 35, -2f, 10f);      // long gentle left + rise
        addRoad(list, 25, 45, 25, 8f, -10f);       // tight right + drop
        addRoad(list, 30, 130, 30, 0f, -10f);      // final straight back to start
    }

    private void decorate(Segment s, int i) {
        s.spriteSeed = i * 2654435761L;
        if (i > 0 && i % CHECKPOINT_EVERY == 0) {
            s.checkpoint = true;
        }
        int m = i % 16;
        if (m == 0) {
            s.spriteType = 2; // billboard every 16
            s.spriteSide = ((i / 16) % 2 == 0) ? 1 : -1;
        } else if (m == 6 || m == 11) {
            s.spriteType = 3; // street lights
            s.spriteSide = (m == 6) ? 1 : -1;
        } else if (m == 3 || m == 9) {
            s.spriteType = 1; // neon pylons
            s.spriteSide = (m == 3) ? 1 : -1;
        }
    }

    public Segment segmentAt(float z) {
        int idx = indexOf(z);
        return segments[idx];
    }

    public int indexOf(float z) {
        int idx = (int) Math.floor(z / SEG_LEN);
        idx %= count;
        if (idx < 0) {
            idx += count;
        }
        return idx;
    }

    /** Wrap a relative delta into [-length/2, length/2]. */
    public float wrapDelta(float a, float b) {
        float d = a - b;
        if (d > length * 0.5f) {
            d -= length;
        } else if (d < -length * 0.5f) {
            d += length;
        }
        return d;
    }

    public static void project(Point p, float camX, float camY, float camZ, float camDepth,
                               int width, int height, float roadWidth) {
        p.cameraX = p.worldX - camX;
        p.cameraY = p.worldY - camY;
        p.cameraZ = p.worldZ - camZ;
        if (p.cameraZ > 1f) {
            p.screenScale = camDepth / p.cameraZ;
            p.screenX = (int) Math.round(width / 2f + p.screenScale * p.cameraX * width / 2f);
            p.screenY = (int) Math.round(height / 2f - p.screenScale * p.cameraY * height / 2f);
            p.screenW = (int) Math.round(p.screenScale * roadWidth * width / 2f);
            p.visible = true;
        } else {
            p.visible = false;
            p.screenScale = 0f;
        }
    }

    public static float interpolate(float a, float b, float p) {
        return a + (b - a) * p;
    }
}
