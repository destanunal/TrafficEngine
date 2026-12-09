package com.destan.trafficengine.item;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** A bounded, ordered four-connected stroke, including both selected endpoints. */
public final class RoadPaintPlan {
    public record Cell(int x, int y, int z) {}
    public record Markings(Map<Cell, float[]> sides, Map<Cell, float[]> center) {
        public static final Markings EMPTY = new Markings(Map.of(), Map.of());

        // A world block stores one marking color. Mixed colors within a cell are
        // rejected before painting, although preview meshes can use both colors.
        Map<Cell, float[]> worldGeometry() {
            if (center.isEmpty()) return sides;
            if (sides.size() + center.size() > MAX_CELLS) return Map.of();
            Map<Cell, float[]> combined = new LinkedHashMap<>(sides);
            for (var entry : center.entrySet()) {
                if (combined.putIfAbsent(entry.getKey(), entry.getValue()) != null) return Map.of();
            }
            return combined;
        }
    }

    public static boolean hasCenterRow(int rows) {
        return rows >= 3 && (rows & 1) == 1;
    }

    public static final int MAX_CELLS = 1024;
    public static final int MAX_DISTANCE = 256;
    /** A straight line still shares the same cell and undo budget, including both endpoints. */
    public static final int MAX_STRAIGHT_DISTANCE = MAX_CELLS - 1;
    public static final int MAX_WIDTH = 7;
    public static final int DEFAULT_AUTO_STYLE = 3;
    /** Three untouched road blocks between each pair of painted rows. */
    public static final int LINE_SPACING = 4;
    public static final int MIN_CURVE_SPACING = 2;
    public static final int MAX_CURVE_SPACING = 6;
    private RoadPaintPlan() {}
    public static int normalizeWidth(int width) { return Math.max(1, Math.min(MAX_WIDTH, width)); }

    public static int normalizeCurveSpacing(int spacing) {
        return spacing <= 0 ? LINE_SPACING : Math.max(MIN_CURVE_SPACING, Math.min(MAX_CURVE_SPACING, spacing));
    }

    public static double rowOffset(int row, int count, double spacing) {
        return (row - (count - 1) * 0.5) * spacing;
    }
    public static int normalizePosition(boolean batch,int width,int shape,int position) {
        return batch && (shape>0 || normalizeWidth(width)>1)?0:Math.max(0,Math.min(2,position));
    }
    static boolean withinStraightRange(Cell start, Cell end) {
        long dx = (long) end.x - start.x, dz = (long) end.z - start.z;
        return (dx != 0 || dz != 0) && Math.abs((long) end.y - start.y) <= 64
                && Math.max(Math.abs(dx), Math.abs(dz)) <= MAX_STRAIGHT_DISTANCE;
    }

    public static List<Cell> between(Cell start, Cell end, int width) {
        long deltaX = (long)end.x - start.x, deltaZ = (long)end.z - start.z;
        long deltaY = (long)end.y - start.y;
        if ((deltaX == 0 && deltaZ == 0 && deltaY != 0) || Math.max(Math.abs(deltaX), Math.abs(deltaZ)) > MAX_DISTANCE
                || Math.abs(deltaY) > 64 || width < 1 || width > MAX_WIDTH) return List.of();
        LinkedHashSet<Cell> cells = new LinkedHashSet<>();
        int dx = (int)Math.abs(deltaX), dz = (int)Math.abs(deltaZ);
        int sx = deltaX < 0 ? -1 : 1, sz = deltaZ < 0 ? -1 : 1;
        int x = start.x, z = start.z, error = dx - dz;
        int steps = Math.max(1, Math.max(dx, dz)), step = 0;
        boolean wideAlongX = dz >= dx;
        while (true) {
            int y = start.y + (int)Math.round((double)deltaY * step / steps);
            add(cells, x, y, z, width, wideAlongX);
            if (cells.size() > MAX_CELLS) return List.of();
            if (x == end.x && z == end.z) break;
            int oldX = x, oldZ = z, twice = 2 * error;
            boolean moveX = twice > -dz, moveZ = twice < dx;
            if (moveX) { error -= dz; x += sx; }
            if (moveZ) { error += dx; z += sz; }
            if (moveX && moveZ) add(cells, x, y, oldZ, width, wideAlongX);
            step++;
        }
        return List.copyOf(cells);
    }
    private static void add(LinkedHashSet<Cell> cells, int x, int y, int z, int width, boolean alongX) {
        for (int row = 0; row < width; row++) {
            int offset = (int) rowOffset(row, width, LINE_SPACING);
            cells.add(new Cell(x + (alongX ? offset : 0), y, z + (alongX ? 0 : offset)));
        }
    }
}
