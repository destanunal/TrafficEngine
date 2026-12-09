package com.destan.trafficengine.client;

import com.destan.trafficengine.block.BusShelterBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Weld the targeted bench row once and reuse its exterior until the row changes. */
public final class BenchSelectionOutline {
    private static final int MAX_REACH = 32;
    private static Selection selected;

    private record Selection(WeakReference<BlockGetter> level, BlockPos start, Direction right, int length, float[] edges) {
        boolean covers(BlockPos pos, int margin) {
            if (pos.getY() != start.getY()) return false;
            int dx = pos.getX() - start.getX();
            int dz = pos.getZ() - start.getZ();
            if (right.getAxis() == Direction.Axis.X ? dz != 0 : dx != 0) return false;
            int offset = right.getStepX() * dx + right.getStepZ() * dz;
            return offset >= -margin && offset < length + margin;
        }
    }

    private BenchSelectionOutline() {}

    public static void invalidate(BlockGetter level, BlockPos pos) {
        if (selected != null && selected.level().get() == level && selected.covers(pos, 1)) selected = null;
    }

    public static void render(PoseStack pose, VertexConsumer lines, BlockState state, BlockPos pos,
            double cameraX, double cameraY, double cameraZ) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        Direction right = state.getValue(BusShelterBlock.FACING).getClockWise();
        Selection cache = selected;
        if (cache == null || cache.level().get() != level || cache.right() != right || !cache.covers(pos, 0)) {
            selected = cache = build(level, state, pos, right);
        }
        BlockPos start = cache.start();
        BusShelterOutline.emit(pose, lines, cache.edges(),
                start.getX() - cameraX, start.getY() - cameraY, start.getZ() - cameraZ);
    }

    private static Selection build(LevelReader level, BlockState state, BlockPos pos, Direction right) {
        int left = reach(level, state, pos, right.getOpposite(), BusShelterBlock.NEGATIVE, BusShelterBlock.POSITIVE);
        int length = left + 1 + reach(level, state, pos, right, BusShelterBlock.POSITIVE, BusShelterBlock.NEGATIVE);
        BlockPos start = pos.relative(right, -left);
        BlockPos.MutableBlockPos cursor = start.mutable();
        BlockState first = level.getBlockState(start);
        BlockState last = first;
        VoxelShape joined = Shapes.empty();
        for (int i = 0; i < length; i++, cursor.move(right)) {
            last = level.getBlockState(cursor);
            VoxelShape piece = BusShelterBlock.benchShape(last).move((double) i * right.getStepX(), 0,
                    (double) i * right.getStepZ());
            joined = Shapes.joinUnoptimized(joined, piece, BooleanOp.OR);
        }
        boolean continuesLeft = (BusShelterBlock.benchConnections(first) & BusShelterBlock.NEGATIVE) != 0;
        boolean continuesRight = (BusShelterBlock.benchConnections(last) & BusShelterBlock.POSITIVE) != 0;
        return new Selection(new WeakReference<>(level), start, right, length,
                exteriorEdges(joined, right, length, continuesLeft, continuesRight));
    }

    private static int reach(LevelReader level, BlockState state, BlockPos pos, Direction side, int next, int back) {
        Direction facing = state.getValue(BusShelterBlock.FACING);
        BlockPos.MutableBlockPos cursor = pos.mutable();
        int count = 0;
        while (count < MAX_REACH && (BusShelterBlock.benchConnections(state) & next) != 0) {
            cursor.move(side);
            if (!level.hasChunkAt(cursor)) break;
            BlockState neighbour = level.getBlockState(cursor);
            if (!BusShelterBlock.hasBench(neighbour) || neighbour.getValue(BusShelterBlock.FACING) != facing
                    || (BusShelterBlock.benchConnections(neighbour) & back) == 0) break;
            state = neighbour;
            count++;
        }
        return count;
    }

    static float[] exteriorEdges(VoxelShape shape, Direction right, int length,
            boolean continuesLeft, boolean continuesRight) {
        boolean alongX = right.getAxis() == Direction.Axis.X;
        int step = right.getAxisDirection().getStep();
        double leftCut = step > 0 ? 0 : 1;
        double rightCut = leftCut + length * step;
        FloatArrayList edges = new FloatArrayList();
        shape.optimize().forAllEdges((x, y, z, endX, endY, endZ) -> {
            double a = alongX ? x : z;
            double b = alongX ? endX : endZ;
            if (a == b && (continuesLeft && a == leftCut || continuesRight && a == rightCut)) return;
            double dx = endX - x, dy = endY - y, dz = endZ - z;
            double norm = Math.sqrt(dx * dx + dy * dy + dz * dz);
            edges.add((float) x);
            edges.add((float) y);
            edges.add((float) z);
            edges.add((float) endX);
            edges.add((float) endY);
            edges.add((float) endZ);
            edges.add((float) (dx / norm));
            edges.add((float) (dy / norm));
            edges.add((float) (dz / norm));
        });
        return edges.toFloatArray();
    }
}
