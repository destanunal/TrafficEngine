package com.destan.trafficengine.item;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Points are block centres in XZ (integer block coordinates), Y is the top surface. */
public final class RoadConstructionPlan {
    public record Cell(int x, int y, int z) {}
    public record Point(double x, double y, double z) {
        public double distance(Point other) { return Math.hypot(other.x - x, other.z - z); }
    }

    public static final int MAX_POINTS = 32;
    public static final int MAX_LENGTH = 256;

    private RoadConstructionPlan() {}

    public static List<Map<Cell, Integer>> calculate(double sx, double sy, double sz,
            double ex, double ey, double ez, int width, Predicate<Cell> canPlace) {
        return calculate(List.of(new Point(sx, sy, sz), new Point(ex, ey, ez)), width, canPlace);
    }

    // Bisect the directions, not the raw chords. Short segments next to long ones cannot overshoot.
    private static Point tangent(List<Point> path, int i) {
        Point p = path.get(i), a = path.get(Math.max(0, i - 1)), b = path.get(Math.min(path.size() - 1, i + 1));
        double da = Math.max(1e-8, a.distance(p)), db = Math.max(1e-8, b.distance(p));
        double x = (p.x - a.x) / da + (b.x - p.x) / db;
        double z = (p.z - a.z) / da + (b.z - p.z) / db;
        double scale = Math.max(1, Math.hypot(x, z));
        return new Point(x / scale, 0, z / scale);
    }

    public static List<Point> trace(List<Point> path, boolean smooth, boolean flat) {
        if (path.size() < 2 || path.size() > MAX_POINTS) return List.of();
        List<Point> line = new ArrayList<>();
        Point first = path.get(0);
        double level = Math.ceil(first.y);
        line.add(flat ? new Point(first.x, level, first.z) : first);
        double length = 0;
        for (int i = 1; i < path.size(); i++) {
            Point a = path.get(i - 1), b = path.get(i);
            double d = a.distance(b);
            length += d;
            if (!Double.isFinite(length + a.y + b.y) || length > MAX_LENGTH || d < 1e-6) return List.of();
            Point u = tangent(path, i - 1), v = tangent(path, i);
            int n = Math.max(1, (int)Math.ceil(d));
            double y = flat ? level : a.y;
            for (int k = 1; k <= n; k++) {
                double t = k / (double)n;
                double f = smooth ? t * t * (3 - 2 * t) : t;
                double left = smooth ? d * t * (1 - t) * (1 - t) : 0;
                double right = smooth ? d * t * t * (t - 1) : 0;
                // A three-click slip road uses the middle point as the intersection of its tangents.
                if (smooth && path.size() == 3) {
                    Point corner = path.get(1), end = path.get(2);
                    double u0 = (length - d + t * d) / (first.distance(corner) + corner.distance(end));
                    double u1 = 1 - u0;
                    line.add(new Point(u1*u1*first.x + 2*u0*u1*corner.x + u0*u0*end.x,
                        flat ? level : u1*u1*first.y + 2*u0*u1*corner.y + u0*u0*end.y,
                        u1*u1*first.z + 2*u0*u1*corner.z + u0*u0*end.z));
                    continue;
                }
                line.add(new Point(a.x + (b.x - a.x) * f + left * u.x + right * v.x,
                    flat ? y : y + (b.y - a.y) * t,
                    a.z + (b.z - a.z) * f + left * u.z + right * v.z));
            }
        }
        return line;
    }

    public static double joinDepth(int width) {
        return Math.min(6, width * .5);
    }

    /** Fill only the gap between the cut across the route and existing pavement beyond it. */
    public static List<Cell> endJoin(Point end, Point inside, int width, Predicate<Cell> road) {
        double depth = joinDepth(width), radius = width * .5;
        double length = end.distance(inside);
        if (length < 1e-7 || Math.abs(end.y - Math.rint(end.y)) > 1e-7) return List.of();
        double dx = (end.x - inside.x) / length, dz = (end.z - inside.z) / length;
        int y = (int)Math.rint(end.y) - 1, extent = (int)Math.ceil(radius + depth);
        if (!road.test(new Cell((int)Math.round(end.x), y, (int)Math.round(end.z)))) return List.of();
        List<Cell> result = new ArrayList<>();
        for (int x = (int)end.x - extent; x <= (int)end.x + extent; x++) {
            for (int z = (int)end.z - extent; z <= (int)end.z + extent; z++) {
                double rx = x - end.x, rz = z - end.z;
                double along = rx * dx + rz * dz, across = rx * dz - rz * dx;
                if (along <= 1e-7 || along >= depth || Math.abs(across) > radius + 1e-7) continue;
                if (Math.abs(Math.abs(across) - radius) < 1e-7
                        && (across * dz < -1e-7 || Math.abs(dz) < 1e-7 && across * -dx < 0)) continue;
                Cell cell = new Cell(x, y, z);
                if (road.test(cell)) continue;
                for (double ahead = 1; along + ahead <= depth + .5; ahead += .5) {
                    Cell target = new Cell((int)Math.round(x + dx * ahead), y, (int)Math.round(z + dz * ahead));
                    if (!road.test(target)) continue;
                    result.add(cell);
                    break;
                }
            }
        }
        return result;
    }

    /** Union of constant-radius strokes. Resolve overlaps before emitting a single surface per column. */
    public static List<Map<Cell, Integer>> calculate(List<Point> line, int width, Predicate<Cell> canPlace) {
        if (line.size() < 2 || line.size() > MAX_LENGTH + MAX_POINTS || width < 1 || width > 31) return List.of();
        double radius = width * 0.5;
        int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = Integer.MIN_VALUE, bottom = Integer.MIN_VALUE;
        for (Point p : line) {
            if (!Double.isFinite(p.x + p.y + p.z) || Math.abs(p.x) > 30000000 || Math.abs(p.z) > 30000000) return List.of();
            left = Math.min(left, (int)Math.ceil(p.x - radius));
            right = Math.max(right, (int)Math.floor(p.x + radius));
            top = Math.min(top, (int)Math.ceil(p.z - radius));
            bottom = Math.max(bottom, (int)Math.floor(p.z + radius));
        }
        // The centreline is limited to 256 blocks plus the curve tangents and road shoulders.
        // Keep primitive scratch space local to this edit, without allocating a key per overlap.
        int stride = right - left + 1, rows = bottom - top + 1;
        if (stride > 2 * MAX_LENGTH || rows > 2 * MAX_LENGTH) return List.of();
        double[] nearest = new double[stride * rows];
        Arrays.fill(nearest, Double.POSITIVE_INFINITY);
        int[] owner = new int[nearest.length], heights = new int[nearest.length];
        double length = 0;
        for (int i = 1; i < line.size(); i++) {
            Point a = line.get(i - 1), b = line.get(i);
            double dx = b.x - a.x, dz = b.z - a.z, sq = dx * dx + dz * dz;
            if (sq > MAX_LENGTH * MAX_LENGTH) return List.of();
            if (sq < 1e-12) continue;
            double d = Math.sqrt(sq);
            int minX = (int)Math.ceil(Math.min(a.x, b.x) - radius), maxX = (int)Math.floor(Math.max(a.x, b.x) + radius);
            int minZ = (int)Math.ceil(Math.min(a.z, b.z) - radius), maxZ = (int)Math.floor(Math.max(a.z, b.z) + radius);
            for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
                double t = ((x - a.x) * dx + (z - a.z) * dz) / sq;
                boolean outside = (i == 1 && t < -1e-7) || (i == line.size() - 1 && t > 1.0000001);
                t = Math.max(0, Math.min(1, t));
                double rx = x - a.x - t * dx, rz = z - a.z - t * dz;
                double dist = rx * rx + rz * rz;
                // Include only the positive boundary on exact ties, independent of travel direction.
                if (dist > radius * radius + 1e-8 || (Math.abs(dist - radius * radius) <= 1e-8
                        && (rx < -1e-8 || Math.abs(rx) <= 1e-8 && rz < 0))) continue;
                int index = (z - top) * stride + x - left;
                if (dist < nearest[index]) {
                    nearest[index] = dist;
                    owner[index] = outside ? -1 : (int)Math.round(length + d * t);
                    heights[index] = (int)Math.floor((a.y + t * (b.y - a.y)) * 8 + 1e-6);
                }
            }
            length += d;
        }
        List<Map<Cell, Integer>> result = new ArrayList<>();
        for (int i = 0; i <= Math.round(length); i++) result.add(new LinkedHashMap<>());
        for (int index = 0; index < nearest.length; index++) {
            if (nearest[index] == Double.POSITIVE_INFINITY || owner[index] < 0) continue;
            int x = left + index % stride, z = top + index / stride;
            int y = Math.floorDiv(heights[index], 8), layers = Math.floorMod(heights[index], 8);
            Map<Cell, Integer> slice = result.get(owner[index]);
            Cell base = new Cell(x, y - 1, z);
            if (canPlace.test(base)) slice.put(base, 8);
            if (layers > 0) {
                Cell slope = new Cell(x, y, z);
                if (canPlace.test(slope)) slice.put(slope, layers);
            }
        }
        result.removeIf(Map::isEmpty);
        return result;
    }
}
