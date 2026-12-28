import com.destan.trafficengine.item.RoadConstructionMarkings;
import com.destan.trafficengine.item.RoadConstructionMarkings.Column;
import com.destan.trafficengine.item.RoadConstructionMarkings.Join;
import com.destan.trafficengine.item.RoadConstructionPlan;
import com.destan.trafficengine.item.RoadConstructionPlan.Cell;
import com.destan.trafficengine.item.RoadConstructionPlan.Point;
import com.destan.trafficengine.item.RoadConstructionTool;
import net.minecraft.core.BlockPos;
import java.util.*;

/** Checks road geometry, brush alignment and build scheduling without a loaded world. */
public class RoadPlanRegressionCheck {
    private static Map<Cell,Integer> raster(List<Point> points, int width, boolean smooth, boolean flat) {
        var trace = RoadConstructionPlan.trace(points, smooth, flat);
        var map = new HashMap<Cell,Integer>();
        for (var slice : RoadConstructionPlan.calculate(trace, width, c -> true)) {
            if (slice.isEmpty()) throw new AssertionError("Empty batch");
            slice.forEach((c, layers) -> {
                if (map.put(c, layers) != null) throw new AssertionError("Duplicate " + c);
                if (flat && (layers != 8 || c.y() != 12)) throw new AssertionError("Extra layer " + c);
            });
        }
        return map;
    }

    public static void main(String[] args) {
        Point start = new Point(-20, 13, -20);
        for (int width = 1; width <= 31; width++) {
            for (Point end : List.of(new Point(12, 13, -20), new Point(-20, 13, 12))) {
                var map = raster(List.of(start, end), width, true, true);
                if (map.size() != 33 * width || !map.equals(raster(List.of(end, start), width, false, true)))
                    throw new AssertionError("Width or caps " + width + " got " + map.size());
            }
        }
        var turn = raster(List.of(new Point(0,13,0), new Point(100,13,0), new Point(100,13,100)), 9, true, true);
        if (!turn.containsKey(new Cell(75,12,25)) || turn.containsKey(new Cell(100,12,0)))
            throw new AssertionError("Three-point ramp should round the corner");
        var bends = List.of(start, new Point(-5, 14, -20), new Point(5, 13, -6),
            new Point(22, 14, -6), new Point(22, 13, 14));
        var smooth = raster(bends, 11, true, true);
        if (smooth.equals(raster(bends, 11, false, true))) throw new AssertionError("No smoothing");
        for (Point p : bends) {
            if (!smooth.containsKey(new Cell((int)p.x(), 12, (int)p.z()))) throw new AssertionError("Missed point");
        }
        var remaining = new HashSet<>(smooth.keySet());
        var queue = new ArrayDeque<Cell>();
        queue.add(new Cell(-20, 12, -20));
        while (!queue.isEmpty()) {
            var p = queue.remove();
            if (!remaining.remove(p)) continue;
            for (int d : new int[]{-1, 1}) {
                queue.add(new Cell(p.x() + d, 12, p.z()));
                queue.add(new Cell(p.x(), 12, p.z() + d));
            }
        }
        if (!remaining.isEmpty()) throw new AssertionError("Disconnected curve");
        raster(List.of(new Point(0, 12.125, 0), new Point(8, 14, 0)), 7, true, true);
        var ramp = raster(List.of(start, new Point(-12, 14, -20)), 4, true, false);
        if (ramp.get(new Cell(-16, 13, -20)) != 4 || ramp.size() != 64) throw new AssertionError("Ramp");
        var path = new ArrayList<Point>();
        for (int i = 0; i <= 8; i++) path.add(new Point(i * 32, 13, 0));
        if (raster(path, 31, true, true).size() != 257 * 31) throw new AssertionError("Max road");
        path.add(new Point(257, 13, 0));
        if (!raster(path, 31, true, true).isEmpty()) throw new AssertionError("Length limit");
        if (!RoadConstructionPlan.trace(Collections.nCopies(33, start), true, true).isEmpty())
            throw new AssertionError("Point limit");
        checkMarkings();
        checkMarkingJoins();
        checkEndJoin();
        checkBuildTicks();
        System.out.println("Road geometry passed: widths 1-31, endpoints, S/90 bends, grade, flat, limits");
    }

    private static void checkBuildTicks() {
        var line = List.of(new Point(0, 13, 0), new Point(96, 13, 0));
        var slices = RoadConstructionPlan.calculate(line, 12, cell -> true);
        var cells = slices.stream().flatMap(slice -> slice.entrySet().stream()).map(entry -> {
            var cell = entry.getKey();
            return new RoadConstructionTool.RoadCell(new BlockPos(cell.x(), cell.y(), cell.z()), entry.getValue());
        }).toList();
        for (int count : new int[]{0, 1, 31, 32, 33, cells.size()}) {
            var blocks = cells.subList(0, count);
            var markings = new HashMap<BlockPos, float[]>();
            for (int i = 0; i < count; i += 3) markings.put(blocks.get(i).pos(), new float[12]);
            var plan = new RoadConstructionTool.Plan(blocks, markings, false);
            var build = new RoadConstructionTool.RoadBuildingData(plan, null, null, null, true, null);
            int work = count + markings.size();
            int capacity = build.estimatedBuildTicks() * RoadConstructionTool.BUILD_WORK_PER_TICK;
            if (capacity < work || capacity - work >= RoadConstructionTool.BUILD_WORK_PER_TICK)
                throw new AssertionError("Road pacing must account for every marking update");
        }
    }

    private static void checkEndJoin() {
        var end = new Point(0, 13, 0);
        var inner = new Point(2, 13, 2);
        var added = RoadConstructionPlan.endJoin(end, inner, 8, cell -> cell.x() <= 0 && Math.abs(cell.z()) <= 4);
        if (!added.contains(new Cell(1, 12, -3)) || added.stream().anyMatch(cell -> cell.x() <= 0))
            throw new AssertionError("An oblique approach should bridge the wedge and preserve the existing pavement");
        if (!RoadConstructionPlan.endJoin(end, inner, 8, cell -> false).isEmpty()
                || !RoadConstructionPlan.endJoin(end, new Point(2, 13, 0), 8,
                    cell -> cell.x() <= 0 && Math.abs(cell.z()) <= 4).isEmpty())
            throw new AssertionError("No join extension in open terrain or across already joined pavement");
    }

    private static void checkMarkings() {
        var line = List.of(new Point(-8, 12, 0), new Point(24, 12, 0));
        var threeLanes = markedRoad(line, 12, 3);
        // Even-width east-west asphalt has its paved centre at world Z=1.
        for (double x : new double[]{-7, -3, 1, 5, 9, 13, 17, 21}) {
            if (!isPainted(threeLanes, x, -1) || !isPainted(threeLanes, x, 3))
                throw new AssertionError("Four-block lane offsets");
            if (isPainted(threeLanes, x + 2, -1) || isPainted(threeLanes, x + 2, 3))
                throw new AssertionError("Lane lines must have recurring gaps");
            if (!isPainted(threeLanes, x, -4.625) || !isPainted(threeLanes, x, 6.625))
                throw new AssertionError("Solid outer lines");
        }
        // Wide paintbrush edges and dashes meet the same widths on straight road tiles.
        if (!isPainted(threeLanes, -7, -1 + .09375) || isPainted(threeLanes, -7, -1 + .15625)
                || !isPainted(threeLanes, -7, -4.625 + .09375) || isPainted(threeLanes, -7, -4.625 + .15625))
            throw new AssertionError("Marking width must match the brush");
        if (!isPainted(threeLanes, -6.03125, -1) || isPainted(threeLanes, -5.96875, -1)
                || !isPainted(threeLanes, -7.96875, -4.625) || !isPainted(threeLanes, 24.96875, -4.625))
            throw new AssertionError("Brush dash ends and paved edge joins");

        var sampled = markedRoad(RoadConstructionPlan.trace(line, true, true), 12, 3);
        if (sampled.get(new Column(0, -5)).length != 12)
            throw new AssertionError("A straight edge needs just one quad per block");

        var singleLane = markedRoad(line, 4, 1);
        if (isPainted(singleLane, -6, 1)) throw new AssertionError("A single lane has no divider");
        if (!isPainted(singleLane, -6, -.625) || !isPainted(singleLane, -6, 2.625))
            throw new AssertionError("One lane retains both edge lines");

        var curve = List.of(new Point(-18, 12, -12), new Point(-18, 12, 16), new Point(10, 13, 16));
        checkContinuousEdges(markedRoad(RoadConstructionPlan.trace(curve, true, false), 8, 2));
        checkContinuousEdges(markedRoad(RoadConstructionPlan.trace(curve, false, true), 8, 2));

        if (!RoadConstructionMarkings.calculate(line, 12, 5, .5, .5, k -> true).isEmpty())
            throw new AssertionError("The lane count must divide the road width");
        if (!RoadConstructionMarkings.calculate(line, 12, 3, .5, .5, k -> false).isEmpty())
            throw new AssertionError("No markings without pavement");
    }

    private static void checkMarkingJoins() {
        var a = new Point(-8, 12, 0);
        var b = new Point(24, 12, 0);
        // Part of the old edge line is in the adjacent block. Its two spans must meet as one.
        var west = List.of(new Join(true, -1, -7, -4.1875, -4), new Join(true, -1, -7, -4, -3.8125),
            new Join(true, -1, -7, -.875, -.625));
        var east = List.of(new Join(true, 1, 24, -1.125, -.875), new Join(true, 1, 24, 6.125, 6.375));
        for (boolean reverse : new boolean[]{false, true}) {
            var line = reverse ? List.of(b, a) : List.of(a, b);
            var marks = RoadConstructionMarkings.calculate(line, 12, 3, .5, .5,
                reverse ? east : west, reverse ? west : east, cell -> cell.x() >= -7 && cell.x() < 24);
            if (!isPainted(marks, -6.99999, -4.16) || !isPainted(marks, -6.99999, -3.84)
                    || isPainted(marks, -6.99999, -4.21) || isPainted(marks, -6.99999, -3.79))
                throw new AssertionError("The solid line must match the old position and exact joined width");
            if (!isPainted(marks, -6.99999, -.75) || !isPainted(marks, 23.99999, -1)
                    || !isPainted(marks, 23.99999, 6.25))
                throw new AssertionError("Solid and dashed lines must reach the existing paint at both ends");
            if (isPainted(marks, -7.01, -4) || isPainted(marks, 24.01, 6.25))
                throw new AssertionError("Existing road tiles must not be repainted");
            if (!isPainted(marks, 8, -4.625) || !isPainted(marks, 8, 6.625))
                throw new AssertionError("The middle of the route retains its normal lane offsets");
        }

        var rotated = RoadConstructionMarkings.calculate(List.of(new Point(0, 12, -8), new Point(0, 12, 24)),
            12, 3, .5, .5, List.of(new Join(false, -1, -7, -4.1875, -3.8125)), List.of(),
            cell -> cell.z() >= -7 && cell.z() < 24);
        if (!isPainted(rotated, -4.15, -6.99999) || isPainted(rotated, -4.22, -6.99999))
            throw new AssertionError("Matching a north/south join must use the X coordinate");
    }

    private static Map<Column, float[]> markedRoad(List<Point> line, int width, int lanes) {
        var columns = new HashSet<Column>();
        for (var batch : RoadConstructionPlan.calculate(line, width, c -> true)) {
            for (var cell : batch.keySet()) columns.add(new Column(cell.x(), cell.z()));
        }
        var marks = RoadConstructionMarkings.calculate(line, width, lanes, .5, .5, columns::contains);
        if (!columns.containsAll(marks.keySet())) throw new AssertionError("Markings escaped the road footprint");
        for (var mesh : marks.values()) {
            if (mesh.length == 0 || mesh.length > 384 || mesh.length % 12 != 0)
                throw new AssertionError("Road brush geometry must fit the existing world format");
            for (float coordinate : mesh)
                if (!Float.isFinite(coordinate) || coordinate < 0 || coordinate > 1.01F)
                    throw new AssertionError("Invalid local brush vertex");
        }
        return marks;
    }

    private static boolean isPainted(Map<Column, float[]> road, double x, double z) {
        int blockX = (int)Math.floor(x), blockZ = (int)Math.floor(z);
        float[] mesh = road.get(new Column(blockX, blockZ));
        return mesh != null && covers(mesh, x - blockX, z - blockZ);
    }

    private static boolean covers(float[] mesh, double x, double z) {
        for (int start = 0; start < mesh.length; start += 12) {
            boolean positive = false, negative = false;
            for (int corner = start; corner < start + 12; corner += 3) {
                int next = corner == start + 9 ? start : corner + 3;
                double cross = (mesh[next] - mesh[corner]) * (z - mesh[corner + 2])
                    - (mesh[next + 2] - mesh[corner + 2]) * (x - mesh[corner]);
                positive |= cross > 1e-7;
                negative |= cross < -1e-7;
            }
            if (!(positive && negative)) return true;
        }
        return false;
    }

    private static void checkContinuousEdges(Map<Column, float[]> road) {
        var pixels = new HashSet<Column>();
        for (var marking : road.entrySet()) {
            for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                if (covers(marking.getValue(), (x + .5) / 16, (z + .5) / 16))
                    pixels.add(new Column(marking.getKey().x() * 16 + x, marking.getKey().z() * 16 + z));
            }
        }
        var queue = new ArrayDeque<Column>();
        int continuousEdges = 0;
        while (!pixels.isEmpty()) {
            Column start = pixels.iterator().next();
            pixels.remove(start);
            queue.add(start);
            int count = 0;
            while (!queue.isEmpty()) {
                Column pixel = queue.remove();
                count++;
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                    var next = new Column(pixel.x() + dx, pixel.z() + dz);
                    if (pixels.remove(next)) queue.add(next);
                }
            }
            if (count > 900) continuousEdges++;
        }
        if (continuousEdges != 2) throw new AssertionError("Both edges cross the entire bend: " + continuousEdges);
    }
}
