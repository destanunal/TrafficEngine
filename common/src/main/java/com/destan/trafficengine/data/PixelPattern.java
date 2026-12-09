package com.destan.trafficengine.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** Immutable 16 x 16 stencil: 32 bytes on disk and on the wire. */
public final class PixelPattern {
    public static final int SIZE = 16;
    public static final PixelPattern EMPTY = new PixelPattern(new Bits(0, 0, 0, 0));
    private static final int MAX_SHARED_PATTERNS = 256;
    private static final int MAX_SHARED_MESHES = 128;
    private static final long SIDE_MASK = 0x8001800180018001L;
    private static final LinkedHashMap<Bits, PixelPattern> SHARED_PATTERNS = new LinkedHashMap<>(32, .75F, true);
    private static final LinkedHashMap<RoadMesh, float[]> SHARED_MESHES = new LinkedHashMap<>(32, .75F, true);

    public record Rect(int x, int y, int width, int height) {}
    private record Bits(long a, long b, long c, long d) {}
    private record RoadMesh(Bits bits, float height, int turns) {}
    private final Bits bits;
    private volatile List<Rect> rectangles;
    private final int hash;

    private PixelPattern(Bits bits) {
        this.bits = bits;
        hash = bits.hashCode();
    }

    private List<Rect> buildRectangles() {
        boolean[] used = new boolean[256];
        List<Rect> result = new ArrayList<>();
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
            if (used[y * SIZE + x] || !pixel(x, y)) continue;
            int width = 1, height = 1;
            while (x + width < SIZE && !used[y * SIZE + x + width] && pixel(x + width, y)) width++;
            outer: while (y + height < SIZE) {
                for (int dx = 0; dx < width; dx++)
                    if (used[(y + height) * SIZE + x + dx] || !pixel(x + dx, y + height)) break outer;
                height++;
            }
            for (int dy = 0; dy < height; dy++) for (int dx = 0; dx < width; dx++)
                used[(y + dy) * SIZE + x + dx] = true;
            result.add(new Rect(x, y, width, height));
        }
        return List.copyOf(result);
    }
    public static PixelPattern of(long[] bits) {
        if (bits == null || bits.length != 4) return EMPTY;
        if ((bits[0] | bits[1] | bits[2] | bits[3]) == 0) return EMPTY;
        Bits key = new Bits(bits[0], bits[1], bits[2], bits[3]);
        synchronized (SHARED_PATTERNS) {
            PixelPattern pattern = SHARED_PATTERNS.get(key);
            if (pattern != null) return pattern;
            if (SHARED_PATTERNS.size() == MAX_SHARED_PATTERNS)
                SHARED_PATTERNS.remove(SHARED_PATTERNS.keySet().iterator().next());
            pattern = new PixelPattern(key);
            SHARED_PATTERNS.put(key, pattern);
            return pattern;
        }
    }
    public boolean pixel(int x, int y) {
        int index = y * SIZE + x;
        long word = switch (index >>> 6) {
            case 0 -> bits.a();
            case 1 -> bits.b();
            case 2 -> bits.c();
            default -> bits.d();
        };
        return (word & (1L << (index & 63))) != 0;
    }
    public boolean isEmpty() { return this == EMPTY; }
    public long[] bits() { return new long[] {bits.a(), bits.b(), bits.c(), bits.d()}; }
    public boolean touchesBorder() {
        return (bits.a() & 0xffffL) != 0 || (bits.d() >>> 48) != 0
                || ((bits.a() | bits.b() | bits.c() | bits.d()) & SIDE_MASK) != 0;
    }
    public List<Rect> rectangles() {
        if (isEmpty()) return List.of();
        List<Rect> ready = rectangles;
        if (ready != null) return ready;
        synchronized (this) {
            if (rectangles == null) rectangles = buildRectangles();
            return rectangles;
        }
    }

    /** Read-only geometry shared by the client road blocks using this stencil. */
    public float[] sharedRoadVertices(float height, int turns) {
        RoadMesh key = new RoadMesh(bits, height, turns & 3);
        synchronized (SHARED_MESHES) {
            float[] vertices = SHARED_MESHES.get(key);
            if (vertices != null) return vertices;
            if (SHARED_MESHES.size() == MAX_SHARED_MESHES)
                SHARED_MESHES.remove(SHARED_MESHES.keySet().iterator().next());
            vertices = roadVertices(height, turns);
            SHARED_MESHES.put(key, vertices);
            return vertices;
        }
    }
    public float[] roadVertices(float height, int turns) {
        List<Rect> rectangles = rectangles();
        float[] mesh = new float[rectangles.size() * 12];
        int out = 0;
        for (Rect rect : rectangles) {
            float minX = rect.x / 16F, maxX = (rect.x + rect.width) / 16F;
            float minZ = rect.y / 16F, maxZ = (rect.y + rect.height) / 16F;
            for (int vertex = 0; vertex < 4; vertex++) {
                float x = vertex < 2 ? minX : maxX;
                float z = vertex == 0 || vertex == 3 ? minZ : maxZ;
                for (int turn = 0; turn < (turns & 3); turn++) { float oldX = x; x = 1 - z; z = oldX; }
                mesh[out++] = x; mesh[out++] = height; mesh[out++] = z;
            }
        }
        return mesh;
    }
    @Override public boolean equals(Object other) { return this == other || other instanceof PixelPattern pattern && bits.equals(pattern.bits); }
    @Override public int hashCode() { return hash; }
}
