package com.destan.trafficengine.item;

import static com.destan.trafficengine.item.RoadStrokeGeometry.DASH_LENGTH;
import static com.destan.trafficengine.item.RoadStrokeGeometry.DEFAULT_DASH_GAP;

import com.destan.trafficengine.block.data.ConnectedLineStyle;
import com.destan.trafficengine.item.RoadStrokeGeometry.Point;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Offsets the planned path and clips the paint using the brush's road geometry. */
public final class RoadConstructionMarkings {
    private static final double SOLID_RADIUS = RoadStrokeGeometry.lineWidth(ConnectedLineStyle.WIDE.ordinal()) / 2;
    private static final double DASH_RADIUS = RoadStrokeGeometry.lineWidth(ConnectedLineStyle.DASHED.ordinal()) / 2;

    public record Column(int x, int z) {}

    /** One painted interval along a face shared by old and new asphalt. */
    public record Join(boolean xFace, int outward, int plane, double from, double to) {
        private XZ centre() {
            double across = (from + to) * .5;
            return xFace ? new XZ(plane, across) : new XZ(across, plane);
        }

        private double radius() {
            return (to - from) * .5;
        }

        private Edges edges(boolean first) {
            Point low = xFace ? new Point(plane, from) : new Point(from, plane);
            Point high = xFace ? new Point(plane, to) : new Point(to, plane);
            int normal = (xFace ? -outward : outward) * (first ? -1 : 1);
            return normal > 0 ? new Edges(high, low) : new Edges(low, high);
        }
    }

    private record XZ(double x, double z) {}

    private RoadConstructionMarkings() {}

    public static Map<Column, float[]> calculate(List<RoadConstructionPlan.Point> line, int width, int lanes,
            double startReach, double endReach, Predicate<Column> hasSurface) {
        return calculate(line, width, lanes, startReach, endReach, List.of(), List.of(), hasSurface);
    }

    public static Map<Column, float[]> calculate(List<RoadConstructionPlan.Point> line, int width, int lanes,
            double startReach, double endReach, List<Join> startJoins, List<Join> endJoins, Predicate<Column> hasSurface) {
        if (line.size() < 2 || lanes < 1 || lanes > 8 || width < 1 || width > 31 || width % lanes != 0)
            return Map.of();

        List<XZ> centre = new ArrayList<>(line.size());
        for (var point : line) {
            // Merge straight samples before offsetting a corner. The insides of sharp turns
            // must meet at the intersection, before either stroke passes it and doubles back.
            addPoint(centre, new XZ(point.x() + .5, point.z() + .5));
        }
        if (centre.size() < 2) return Map.of();
        List<XZ> normals = new ArrayList<>(centre.size() - 1);
        boolean constantX = true, constantZ = true;
        for (int i = 1; i < centre.size(); i++) {
            XZ last = centre.get(i - 1), position = centre.get(i);
            double dx = position.x - last.x, dz = position.z - last.z;
            double length = Math.hypot(dx, dz);
            normals.add(new XZ(dz / length, -dx / length));
            constantX &= Math.abs(dx) < 1e-7;
            constantZ &= Math.abs(dz) < 1e-7;
        }

        // The pavement raster picks the positive side on even-width, grid-aligned streets.
        double shiftX = width % 2 == 0 && constantX ? .5 : 0;
        double shiftZ = width % 2 == 0 && constantZ ? .5 : 0;
        double radius = width / 2.0;
        double inset = Math.min(radius * .4, constantX || constantZ ? .375 : .8125);
        double edge = radius - inset;
        Map<RoadPaintPlan.Cell, List<Float>> pieces = new HashMap<>();
        Predicate<RoadPaintPlan.Cell> covered = cell -> hasSurface.test(new Column(cell.x(), cell.z()));
        List<Join> availableStart = mergeJoins(startJoins), availableEnd = mergeJoins(endJoins);
        double tolerance = Math.min(1.5, Math.max(.45, width / (double)lanes * .45));
        for (int boundary = 0; boundary <= lanes; boundary++) {
            boolean dashed = boundary > 0 && boundary < lanes;
            double offset = boundary == 0 ? -edge : boundary == lanes ? edge : boundary * (width / lanes) - radius;
            List<XZ> stripe = offsetPath(centre, normals, offset, shiftX, shiftZ, startReach, endReach);
            if (stripe.size() < 2) continue;
            Join start = match(availableStart, stripe.get(0), normals.get(0), tolerance);
            Join end = match(availableEnd, stripe.get(stripe.size() - 1), normals.get(normals.size() - 1), tolerance);
            if (start != null) stripe = attach(stripe, start, true);
            if (end != null) stripe = attach(stripe, end, false);
            stroke(stripe, dashed, start, end, pieces, covered);
        }

        Map<Column, float[]> markings = new HashMap<>();
        for (var entry : pieces.entrySet()) {
            var vertices = entry.getValue();
            if (vertices.isEmpty()) continue;
            float[] packed = new float[vertices.size()];
            for (int i = 0; i < packed.length; i++) packed[i] = vertices.get(i);
            markings.put(new Column(entry.getKey().x(), entry.getKey().z()), packed);
        }
        return markings;
    }

    private static List<Join> mergeJoins(List<Join> joins) {
        if (joins.isEmpty()) return List.of();
        List<Join> sorted = new ArrayList<>(joins);
        sorted.sort(Comparator.comparing(Join::xFace).thenComparingInt(Join::outward)
            .thenComparingInt(Join::plane).thenComparingDouble(Join::from));
        List<Join> merged = new ArrayList<>();
        Join current = sorted.get(0);
        for (int i = 1; i < sorted.size(); i++) {
            Join next = sorted.get(i);
            if (current.xFace == next.xFace && current.outward == next.outward && current.plane == next.plane
                    && next.from <= current.to + 1e-5) {
                current = new Join(current.xFace, current.outward, current.plane, current.from, Math.max(current.to, next.to));
            } else {
                merged.add(current);
                current = next;
            }
        }
        merged.add(current);
        merged.removeIf(join -> join.to - join.from < 1.0 / 64 - 1e-5 || join.to - join.from > .875);
        return merged;
    }

    private static Join match(List<Join> candidates, XZ point, XZ normal, double tolerance) {
        int best = -1;
        double score = Double.POSITIVE_INFINITY;
        for (int i = 0; i < candidates.size(); i++) {
            XZ target = candidates.get(i).centre();
            double dx = target.x - point.x, dz = target.z - point.z;
            double across = Math.abs(dx * normal.x + dz * normal.z);
            double along = Math.abs(dz * normal.x - dx * normal.z);
            double error = across + .125 * along;
            if (across > tolerance || error >= score) continue;
            best = i;
            score = error;
        }
        return best < 0 ? null : candidates.remove(best);
    }

    private static List<XZ> attach(List<XZ> stripe, Join join, boolean first) {
        XZ target = join.centre();
        List<XZ> guide = new ArrayList<>(stripe);
        if (!first) Collections.reverse(guide);
        double[] distance = new double[guide.size()];
        double nearest = Double.POSITIVE_INFINITY, meet = 0;
        for (int i = 1; i < guide.size(); i++) {
            XZ a = guide.get(i - 1), b = guide.get(i);
            double dx = b.x - a.x, dz = b.z - a.z, length = Math.hypot(dx, dz);
            distance[i] = distance[i - 1] + length;
            // Search only near this end, even when the route loops past it again.
            if (length < 1e-7 || distance[i - 1] >= 18) continue;
            double t = Math.max(0, Math.min(Math.min(1, (18 - distance[i - 1]) / length),
                    ((target.x - a.x) * dx + (target.z - a.z) * dz) / (length * length)));
            double error = Math.hypot(target.x - a.x - t * dx, target.z - a.z - t * dz);
            if (error < nearest) {
                nearest = error;
                meet = distance[i - 1] + t * length;
            }
        }
        double total = distance[distance.length - 1];
        double cut = Math.min(total * .7, meet + 4);
        int anchorIndex = 1;
        while (distance[anchorIndex] < cut) anchorIndex++;
        XZ a = guide.get(anchorIndex - 1), b = guide.get(anchorIndex);
        double segmentLength = distance[anchorIndex] - distance[anchorIndex - 1];
        double fraction = (cut - distance[anchorIndex - 1]) / segmentLength;
        XZ anchor = new XZ(a.x + (b.x - a.x) * fraction, a.z + (b.z - a.z) * fraction);
        double span = Math.hypot(anchor.x - target.x, anchor.z - target.z);
        double handle = Math.min(1.5, span / 3);
        XZ lead = join.xFace ? new XZ(target.x - join.outward * handle, target.z)
            : new XZ(target.x, target.z - join.outward * handle);
        XZ tail = new XZ(anchor.x - (b.x - a.x) * handle / segmentLength,
            anchor.z - (b.z - a.z) * handle / segmentLength);
        List<XZ> joined = new ArrayList<>(guide.size() + 8);
        joined.add(target);
        int steps = Math.max(2, Math.min(16, (int)Math.ceil(span * 2)));
        for (int i = 1; i < steps; i++) {
            double t = i / (double)steps, s = 1 - t;
            addPoint(joined, new XZ(s*s*s*target.x + 3*s*s*t*lead.x + 3*s*t*t*tail.x + t*t*t*anchor.x,
                s*s*s*target.z + 3*s*s*t*lead.z + 3*s*t*t*tail.z + t*t*t*anchor.z));
        }
        addPoint(joined, anchor);
        for (int i = anchorIndex; i < guide.size(); i++) addPoint(joined, guide.get(i));
        if (!first) Collections.reverse(joined);
        return joined;
    }

    private static List<XZ> offsetPath(List<XZ> centre, List<XZ> normals, double offset, double shiftX,
            double shiftZ, double startReach, double endReach) {
        List<XZ> stripe = new ArrayList<>(centre.size());
        for (int i = 0; i < centre.size(); i++) {
            XZ p = centre.get(i);
            double x = p.x + shiftX, z = p.z + shiftZ;
            XZ before = normals.get(Math.max(0, i - 1)), after = normals.get(Math.min(i, normals.size() - 1));
            // As with the brush, carry paint to the edge of the first and last blocks.
            if (i == 0) {
                x += before.z * startReach;
                z -= before.x * startReach;
            } else if (i == centre.size() - 1) {
                x -= after.z * endReach;
                z += after.x * endReach;
            }
            double cross = before.x * after.z - before.z * after.x;
            double dot = before.x * after.x + before.z * after.z;
            if (cross * offset > 1e-7) {
                // Round the outside where the pavement also rounds a corner.
                double turn = Math.atan2(cross, dot);
                double start = Math.atan2(before.z, before.x);
                int steps = Math.max(1, (int)Math.ceil(Math.abs(turn) * 8));
                for (int step = 0; step <= steps; step++) {
                    double angle = start + turn * step / steps;
                    addPoint(stripe, new XZ(x + Math.cos(angle) * offset, z + Math.sin(angle) * offset));
                }
            } else {
                // The inside uses intersecting offsets with a limit at sharp switches.
                double factor = offset / Math.max(.75, 1 + dot);
                addPoint(stripe, new XZ(x + (before.x + after.x) * factor, z + (before.z + after.z) * factor));
            }
        }
        return stripe;
    }

    private static void addPoint(List<XZ> stripe, XZ next) {
        int size = stripe.size();
        if (size > 0) {
            XZ last = stripe.get(size - 1);
            double dx = next.x - last.x, dz = next.z - last.z;
            if (Math.abs(dx) + Math.abs(dz) < 1e-7) return;
            if (size > 1) {
                XZ previous = stripe.get(size - 2);
                double ax = last.x - previous.x, az = last.z - previous.z;
                // Straight runs need one clipped brush quad per block, even with many route samples.
                if (Math.abs(ax * dz - az * dx) < 1e-8 && ax * dx + az * dz > 0) {
                    stripe.set(size - 1, next);
                    return;
                }
            }
        }
        stripe.add(next);
    }

    private record Edges(Point left, Point right) {}

    private static void stroke(List<XZ> stripe, boolean dashed, Join start, Join end,
            Map<RoadPaintPlan.Cell, List<Float>> pieces, Predicate<RoadPaintPlan.Cell> hasSurface) {
        if (stripe.size() < 2) return;
        double radius = dashed ? DASH_RADIUS : SOLID_RADIUS;
        double total = 0;
        if (start != null || end != null) {
            for (int i = 1; i < stripe.size(); i++) {
                XZ a = stripe.get(i - 1), b = stripe.get(i);
                total += Math.hypot(b.x - a.x, b.z - a.z);
            }
        }
        double gap = DEFAULT_DASH_GAP, phase = 0;
        if (dashed && end != null) {
            if (start == null) {
                double period = DASH_LENGTH + gap;
                phase = ((DASH_LENGTH - total) % period + period) % period;
            } else if (total <= 2 * DASH_LENGTH) {
                dashed = false;
            } else {
                int count = Math.max(2, (int)Math.round((total + gap) / (DASH_LENGTH + gap)));
                gap = (total - count * DASH_LENGTH) / (count - 1);
            }
        }
        Edges previous = start != null ? start.edges(true) : edges(stripe, 0, radius);
        double walked = 0;
        for (int i = 1; i < stripe.size(); i++) {
            XZ a = stripe.get(i - 1), b = stripe.get(i);
            double length = Math.hypot(b.x - a.x, b.z - a.z);
            if (length < 1e-7) continue;
            walked += length;
            double fromStart = start == null ? 0 : RoadCurveGeometry.influence(walked);
            double fromEnd = end == null ? 0 : RoadCurveGeometry.influence(Math.max(0, total - walked));
            double nextRadius = radius;
            if (start != null) nextRadius += (start.radius() - radius) * fromStart / Math.max(1, fromStart + fromEnd);
            if (end != null) nextRadius += (end.radius() - radius) * fromEnd / Math.max(1, fromStart + fromEnd);
            Edges next = end != null && i == stripe.size() - 1 ? end.edges(false) : edges(stripe, i, nextRadius);
            if (!dashed) {
                paint(pieces, previous, next, hasSurface);
            } else {
                double travelled = 0;
                while (length - travelled > 1e-7) {
                    boolean drawing = phase < DASH_LENGTH;
                    double endPhase = drawing ? DASH_LENGTH : DASH_LENGTH + gap;
                    double span = Math.min(length - travelled, endPhase - phase);
                    if (drawing && span > 1e-7) {
                        paint(pieces, interpolate(previous, next, travelled / length),
                            interpolate(previous, next, (travelled + span) / length), hasSurface);
                    }
                    travelled += span;
                    phase += span;
                    if (endPhase - phase < 1e-7) phase = drawing ? DASH_LENGTH : 0;
                }
            }
            previous = next;
        }
    }

    private static Edges edges(List<XZ> stripe, int index, double radius) {
        XZ point = stripe.get(index);
        XZ before = normal(stripe.get(Math.max(0, index - 1)), point);
        XZ after = normal(point, stripe.get(Math.min(stripe.size() - 1, index + 1)));
        if (before == null) before = after;
        if (after == null) after = before;
        if (before == null) return new Edges(new Point(point.x, point.z), new Point(point.x, point.z));
        double factor = radius / Math.max(.75, 1 + before.x * after.x + before.z * after.z);
        double dx = (before.x + after.x) * factor, dz = (before.z + after.z) * factor;
        return new Edges(new Point(point.x + dx, point.z + dz), new Point(point.x - dx, point.z - dz));
    }

    private static XZ normal(XZ from, XZ to) {
        double dx = to.x - from.x, dz = to.z - from.z, length = Math.hypot(dx, dz);
        return length < 1e-7 ? null : new XZ(dz / length, -dx / length);
    }

    private static Edges interpolate(Edges from, Edges to, double t) {
        if (t <= 0) return from;
        if (t >= 1) return to;
        return new Edges(interpolate(from.left, to.left, t), interpolate(from.right, to.right, t));
    }

    private static Point interpolate(Point a, Point b, double t) {
        return new Point(a.x() + (b.x() - a.x()) * t, a.z() + (b.z() - a.z()) * t);
    }

    private static void paint(Map<RoadPaintPlan.Cell, List<Float>> pieces, Edges a, Edges b,
            Predicate<RoadPaintPlan.Cell> hasSurface) {
        RoadStrokeGeometry.appendRoadBuilderStrip(pieces, List.of(a.left, b.left, b.right, a.right), hasSurface);
    }
}
