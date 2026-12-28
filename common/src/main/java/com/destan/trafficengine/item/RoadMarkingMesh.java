package com.destan.trafficengine.item;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.destan.trafficengine.block.AsphaltBlock;
import com.destan.trafficengine.block.AsphaltSlope;
import com.destan.trafficengine.block.ConnectedRoadBlock;
import com.destan.trafficengine.block.ConnectedRoadSlopeBlock;
import com.destan.trafficengine.block.data.ConnectedLineStyle;
import com.destan.trafficengine.block.data.RoadBlock;
import com.destan.trafficengine.util.LoadedRoadData;
import com.destan.trafficengine.block.entity.ColoredBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** Immutable chunk-mesh data, computed from road surfaces and their current neighbours. */
public final class RoadMarkingMesh {
    public static final float LIFT = .003125F;
    private static final float[] EMPTY_VERTICES = new float[0];
    private RoadMarkingMesh() {}
    private record Surface(BlockPos pos, BlockState state, double height) {}

    public static boolean connectedRoad(BlockState state) {
        return state.getBlock() instanceof ConnectedRoadBlock || state.getBlock() instanceof ConnectedRoadSlopeBlock;
    }
    public static double height(BlockState state) {
        return state.hasProperty(AsphaltSlope.LAYERS) ? state.getValue(AsphaltSlope.LAYERS) / 8D : 1;
    }
    public static int automaticPosition(BlockState state, ColoredBlockEntity entity) {
        int position = entity.getAutomaticLinePosition();
        if (position >= 0) return position;
        if (state.getBlock() instanceof ConnectedRoadBlock && !state.getValue(ConnectedRoadBlock.STROKE)) return 0;
        return position == -2 ? legacyPosition(state, entity.getStrokeVertices()) : -1;
    }
    /** Recover straight single-block markings saved before the automatic-position field existed. */
    public static int legacyPosition(BlockState state, float[] vertices) {
        if (!connectedRoad(state) || vertices.length == 0) return -1;
        Direction facing = state.getValue(RoadBlock.FACING);
        double minX = 1, maxX = 0, minZ = 1, maxZ = 0, area = 0;
        for (int i = 0; i + 11 < vertices.length; i += 12) {
            for (int v = 0; v < 4; v++) {
                minX = Math.min(minX, vertices[i + v * 3]); maxX = Math.max(maxX, vertices[i + v * 3]);
                minZ = Math.min(minZ, vertices[i + v * 3 + 2]); maxZ = Math.max(maxZ, vertices[i + v * 3 + 2]);
            }
            for (int v = 1; v <= 2; v++) area += Math.abs((vertices[i + v*3] - vertices[i]) * (vertices[i + (v+1)*3 + 2] - vertices[i + 2])
                    - (vertices[i + v*3 + 2] - vertices[i + 2]) * (vertices[i + (v+1)*3] - vertices[i])) / 2;
        }
        boolean alongX = facing.getAxis() == Direction.Axis.X;
        if (Math.abs((alongX ? minX : minZ)) > 1E-5 || Math.abs((alongX ? maxX : maxZ) - 1) > 1E-5) return -1;
        int style = state.getValue(ConnectedRoadBlock.STYLE).ordinal();
        if (Math.abs(area - (style == 0 ? .125 : style == 2 ? .5 : .25)) > 1E-5) return -1;
        double centre = alongX ? (minZ + maxZ) / 2 : (minX + maxX) / 2;
        for (int position = 0; position <= 2; position++)
            if (Math.abs(centre - .5 - RoadAutoGeometry.offset(facing, position)) < 1E-5) return position;
        return -1;
    }

    public static float[] topVertices(BlockGetter level, BlockPos pos, BlockState state, ColoredBlockEntity entity) {
        int position = automaticPosition(state, entity);
        if (position < 0) return entity.getStrokeVertices();
        Direction facing = state.getValue(RoadBlock.FACING);
        double[] ports = {Double.NaN, Double.NaN, Double.NaN, Double.NaN};
        if (level != null) for (Direction side : Direction.Plane.HORIZONTAL) {
            Surface neighbour = neighbour(level, pos, side, height(state));
            if (neighbour == null || !connectedRoad(neighbour.state)
                    || neighbour.state.getValue(ConnectedRoadBlock.STYLE) != state.getValue(ConnectedRoadBlock.STYLE)
                    || !(LoadedRoadData.blockEntity(level,neighbour.pos) instanceof ColoredBlockEntity other)) continue;
            if (!other.getCustomRoadPattern().isEmpty() || entity.getMarkingColor() != other.getMarkingColor()) continue;
            // Old saved straight meshes may also belong to a multi-block operation.
            // Keep their existing ports until an explicitly automatic neighbour is painted.
            if (entity.getAutomaticLinePosition() == -2 && other.getAutomaticLinePosition() < 0
                    && !Double.isFinite(edgeCentre(entity.getStrokeVertices(), side))) continue;
            if (other.getAutomaticLinePosition() == -2 && entity.getAutomaticLinePosition() < 0
                    && !Double.isFinite(edgeCentre(other.getStrokeVertices(), side.getOpposite()))) continue;
            int otherPosition = automaticPosition(neighbour.state, other);
            if (otherPosition >= 0) {
                ports[side.get2DDataValue()] = RoadAutoGeometry.sharedPort(side, facing, position,
                        neighbour.state.getValue(RoadBlock.FACING), otherPosition);
            } else {
                ports[side.get2DDataValue()] = edgeCentre(other.getStrokeVertices(), side.getOpposite());
            }
        }
        float[] vertices = RoadAutoGeometry.connected(facing, state.getValue(ConnectedRoadBlock.STYLE).ordinal(), position, ports);
        float y = (float) height(state) + LIFT;
        for (int i = 1; i < vertices.length; i += 3) vertices[i] = y;
        return vertices;
    }

    static RoadCurveGeometry.End curveEnd(BlockGetter level, RoadPaintPlan.Cell end, RoadPaintPlan.Cell middle,
            int rows, int spacing, int style) {
        double dx = (double) end.x() - middle.x(), dz = (double) end.z() - middle.z();
        double best = Math.hypot(dx, dz) * .5;
        RoadCurveGeometry.End result = null;
        BlockPos endpoint = new BlockPos(end.x(), end.y(), end.z());
        for (Direction side : Direction.Plane.HORIZONTAL) {
            double alignment = dx * side.getStepX() + dz * side.getStepZ();
            if (alignment <= best) continue;
            var join = nearbyStraight(level, endpoint, side, rows, spacing, style);
            if (join != null) {
                result = join;
                best = alignment;
            }
        }
        return result;
    }

    private static RoadCurveGeometry.End nearbyStraight(BlockGetter level, BlockPos endpoint, Direction side,
            int rows, int spacing, int style) {
        Direction across = perpendicular(side);
        int bands = style == ConnectedLineStyle.DOUBLE.ordinal() ? 2 : 1;
        Map<BlockPos, Surface> surfaces = new HashMap<>();
        Map<BlockPos, List<RoadPatternEdges.Span>> edges = new HashMap<>();
        RoadCurveGeometry.Port[] ports = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (int row = 0; row < rows; row++) {
            double target = .5 + RoadPaintPlan.rowOffset(row, rows, spacing);
            // Other rows may already have paint on this block. Only the asphalt
            // under this row determines whether it can reach the next block.
            for (int distance = 0; distance <= 2; distance++) {
                BlockPos probe = endpoint.relative(side, distance);
                double reach = distance - .5;
                double firstTarget = bands == 1 ? target : target - .1875;
                var first = closestPort(level, probe, side.getOpposite(), across, firstTarget, reach, surfaces, edges);
                if (first != null) {
                    if (bands == 1) {
                        if (ports == null) ports = new RoadCurveGeometry.Port[rows];
                        ports[row] = first;
                        nearest = Math.min(nearest, reach);
                        break;
                    }
                    var second = closestPort(level, probe, side.getOpposite(), across, target + .1875, reach, surfaces, edges);
                    if (second != null && first.coordinate() + first.width() * .5
                            <= second.coordinate() - second.width() * .5 + 1E-5) {
                        if (ports == null) ports = new RoadCurveGeometry.Port[rows * bands];
                        ports[row * bands] = first;
                        ports[row * bands + 1] = second;
                        nearest = Math.min(nearest, reach);
                        break;
                    }
                }
                if (distance == 1 && !clearJoinGap(level, probe, across, target, style, surfaces)) break;
            }
        }
        return ports == null ? null : new RoadCurveGeometry.End(side.getStepX(), side.getStepZ(), nearest, ports);
    }

    private static RoadCurveGeometry.Port closestPort(BlockGetter level, BlockPos probe,
            Direction edge, Direction across, double target, double reach, Map<BlockPos, Surface> surfaces,
            Map<BlockPos, List<RoadPatternEdges.Span>> edges) {
        int block = (int)Math.floor(target);
        int neighbor = target - block <= .5 ? block - 1 : block + 1;
        int lower = Math.min(block, neighbor), upper = Math.max(block, neighbor);
        double from = Double.NaN, to = Double.NaN;
        RoadCurveGeometry.Port best = null;
        for (int offset = lower; offset <= upper; offset++) {
            BlockPos pos = probe.relative(across, offset);
            var spans = edges.computeIfAbsent(pos, key -> markingSpans(level,
                    surfaces.computeIfAbsent(key, cell -> exposedRoad(level, cell)), edge));
            for (var span : spans) {
                double nextFrom = offset + span.from(), nextTo = offset + span.to();
                if (nextFrom <= to + 1E-5) {
                    to = Math.max(to, nextTo);
                } else {
                    best = nearerPort(best, from, to, target, reach);
                    from = nextFrom;
                    to = nextTo;
                }
            }
        }
        return nearerPort(best, from, to, target, reach);
    }

    private static RoadCurveGeometry.Port nearerPort(RoadCurveGeometry.Port best,
            double from, double to, double target, double reach) {
        // Ignore sub-pixel slivers from a stripe that only grazes the block corner.
        double width = to - from;
        if (!(width >= 1D / 64 - 1E-5)) return best;
        double coordinate = (from + to) * .5;
        double current = best == null ? .5 : Math.abs(best.coordinate() - target);
        return Math.abs(coordinate - target) < current
                ? new RoadCurveGeometry.Port(coordinate, width, reach) : best;
    }

    private static Surface exposedRoad(BlockGetter level, BlockPos pos) {
        for (int i = 0; i < 3; i++) {
            BlockPos test = i == 0 ? pos : pos.offset(0, i == 1 ? 1 : -1, 0);
            BlockState state = LoadedRoadData.blockState(level, test);
            if (RoadPainting.isRoad(state) && !RoadPainting.isRoad(LoadedRoadData.blockState(level, test.above())))
                return new Surface(test, state, height(state));
        }
        return new Surface(pos, LoadedRoadData.blockState(level, pos), Double.NaN);
    }

    static List<RoadPatternEdges.Span> markingSpansAt(BlockGetter level, BlockPos pos, Direction edge, double surfaceHeight) {
        BlockState state = LoadedRoadData.blockState(level, pos);
        if (!(state.getBlock() instanceof RoadBlock) || Math.abs(height(state) - surfaceHeight) > 1e-7
                || RoadPainting.isRoad(LoadedRoadData.blockState(level, pos.above()))) return List.of();
        return markingSpans(level, new Surface(pos, state, surfaceHeight), edge);
    }

    private static List<RoadPatternEdges.Span> markingSpans(BlockGetter level, Surface surface, Direction edge) {
        BlockState state = surface.state();
        if (!Double.isFinite(surface.height()) || !(state.getBlock() instanceof RoadBlock)) return List.of();
        Direction facing = state.getValue(RoadBlock.FACING);
        if (connectedRoad(state)) {
            if (!(LoadedRoadData.blockEntity(level, surface.pos()) instanceof ColoredBlockEntity entity)) return List.of();
            var custom = entity.getCustomRoadPattern();
            if (!custom.isEmpty()) return RoadPatternEdges.custom(custom, facing, edge);
            return strokeSpans(topVertices(level, surface.pos(), state, entity), edge);
        }
        String name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        int marker = name.lastIndexOf("_pattern_");
        if (marker < 0) return List.of();
        try {
            return RoadPatternEdges.catalog(Integer.parseInt(name, marker + "_pattern_".length(), name.length(), 10), facing, edge);
        } catch (NumberFormatException ignored) {
            return List.of();
        }
    }

    private static List<RoadPatternEdges.Span> strokeSpans(float[] vertices, Direction side) {
        boolean alongX = side.getAxis() == Direction.Axis.X;
        double boundary = side == Direction.EAST || side == Direction.SOUTH ? 1 : 0;
        List<RoadPatternEdges.Span> spans = new ArrayList<>();
        for (int quad = 0; quad + 11 < vertices.length; quad += 12) {
            double from = 1, to = 0;
            for (int i = quad; i < quad + 12; i += 3) {
                if (Math.abs(vertices[i + (alongX ? 0 : 2)] - boundary) > 1E-5) continue;
                double coordinate = vertices[i + (alongX ? 2 : 0)];
                from = Math.min(from, coordinate);
                to = Math.max(to, coordinate);
            }
            if (to - from > 1E-5) spans.add(new RoadPatternEdges.Span(from, to));
        }
        if (spans.size() < 2) return spans;
        spans.sort(Comparator.comparingDouble(RoadPatternEdges.Span::from));
        List<RoadPatternEdges.Span> merged = new ArrayList<>(spans.size());
        var last = spans.get(0);
        for (int i = 1; i < spans.size(); i++) {
            var next = spans.get(i);
            if (next.from() <= last.to() + 1E-5) {
                last = new RoadPatternEdges.Span(last.from(), Math.max(last.to(), next.to()));
            } else {
                merged.add(last);
                last = next;
            }
        }
        merged.add(last);
        return merged;
    }

    private static Direction perpendicular(Direction side) {
        return side.getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
    }

    private static boolean clearJoinGap(BlockGetter level, BlockPos gap, Direction across,
            double target, int style, Map<BlockPos, Surface> surfaces) {
        double halfWidth = RoadStrokeGeometry.lineWidth(style) * .5 + (style == ConnectedLineStyle.DOUBLE.ordinal() ? .1875 : 0);
        int first = (int)Math.floor(target - halfWidth), last = (int)Math.floor(target + halfWidth);
        for (int offset = first; offset <= last; offset++) {
            BlockPos pos = gap.relative(across, offset);
            var surface = surfaces.computeIfAbsent(pos, cell -> exposedRoad(level, cell));
            if (!Double.isFinite(surface.height()) || !(surface.state().getBlock() instanceof AsphaltBlock)) return false;
        }
        return true;
    }

    private static double edgeCentre(float[] vertices, Direction side) {
        double min = 1, max = 0;
        boolean found = false;
        for (int i = 0; i + 2 < vertices.length; i += 3) {
            float boundary = side.getAxis() == Direction.Axis.X ? vertices[i] : vertices[i + 2];
            if (Math.abs(boundary - (side == Direction.EAST || side == Direction.SOUTH ? 1 : 0)) > 1E-5) continue;
            float coordinate = side.getAxis() == Direction.Axis.X ? vertices[i + 2] : vertices[i];
            min = Math.min(min, coordinate); max = Math.max(max, coordinate); found = true;
        }
        return found && max > min ? (min + max) / 2 : Double.NaN;
    }
    private static Surface neighbour(BlockGetter level, BlockPos pos, Direction side, double top) {
        Surface closest = null;
        for (int dy = -1; dy <= 1; dy++) {
            BlockPos next = pos.relative(side).offset(0, dy, 0);
            BlockState state = LoadedRoadData.blockState(level,next);
            if (!RoadPainting.isRoad(state) || RoadPainting.isRoad(LoadedRoadData.blockState(level,next.above()))) continue;
            double y = dy + height(state);
            if (closest == null || Math.abs(y - top) < Math.abs(closest.height - top)) closest = new Surface(next, state, y);
        }
        return closest;
    }
    public static float[] renderVertices(BlockGetter level, BlockPos pos, BlockState state) {
        if (!(LoadedRoadData.blockEntity(level,pos) instanceof ColoredBlockEntity entity)) return EMPTY_VERTICES;
        float[] top = topVertices(level, pos, state, entity);
        var pattern = entity.getCustomRoadPattern();
        if (top.length == 0 || !pattern.isEmpty() && !pattern.touchesBorder()) return top;
        double height = height(state);
        float[] bottoms = new float[4];
        Arrays.fill(bottoms, (float) height);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Surface neighbour = neighbour(level, pos, side, height);
            bottoms[side.get2DDataValue()] = neighbour != null ? (float) Math.max(0, neighbour.height)
                    : state.getBlock() instanceof ConnectedRoadSlopeBlock ? 0 : (float) height;
        }
        return shell(top, bottoms);
    }
    /** Extend paint over the exact top/side join; never leave the lift distance unpainted. */
    public static float[] shell(float[] top, float[] bottoms) {
        if (top.length < 12) return EMPTY_VERTICES;
        float[] mesh = new float[top.length];
        int used = 0;
        for (int q = 0; q + 11 < top.length; q += 12) {
            if (used + 12 > mesh.length) mesh = Arrays.copyOf(mesh, mesh.length * 2);
            int cap = used;
            System.arraycopy(top, q, mesh, cap, 12);
            for (int v = 0; v < 4; v++) {
                int vertex = cap + v * 3;
                mesh[vertex] = pad(mesh[vertex]);
                mesh[vertex + 2] = pad(mesh[vertex + 2]);
            }
            used += 12;
            for (int v = 0; v < 4; v++) {
                int a = v*3, b = ((v+1)%4)*3;
                float ax = top[q+a], az = top[q+a+2], bx = top[q+b], bz = top[q+b+2];
                if (Math.abs(ax-bx) + Math.abs(az-bz) < 1E-6F) continue;
                Direction side = ax == 0 && bx == 0 ? Direction.WEST : ax == 1 && bx == 1 ? Direction.EAST
                        : az == 0 && bz == 0 ? Direction.NORTH : az == 1 && bz == 1 ? Direction.SOUTH : null;
                if (side == null || bottoms[side.get2DDataValue()] >= top[q+a+1] - LIFT - 1E-6F) continue;
                float bottom = Math.max(0, bottoms[side.get2DDataValue()]);
                if (used + 12 > mesh.length) mesh = Arrays.copyOf(mesh, mesh.length * 2);
                int from = cap + a, to = cap + b;
                System.arraycopy(mesh, from, mesh, used, 3);
                mesh[used + 3] = mesh[from];
                mesh[used + 4] = bottom;
                mesh[used + 5] = mesh[from + 2];
                mesh[used + 6] = mesh[to];
                mesh[used + 7] = bottom;
                mesh[used + 8] = mesh[to + 2];
                System.arraycopy(mesh, to, mesh, used + 9, 3);
                used += 12;
            }
        }
        return used == mesh.length ? mesh : Arrays.copyOf(mesh, used);
    }
    private static float pad(float coordinate) {
        return coordinate == 0 ? -LIFT : coordinate == 1 ? 1 + LIFT : coordinate;
    }
}
