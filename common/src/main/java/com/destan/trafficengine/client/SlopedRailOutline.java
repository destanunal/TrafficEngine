package com.destan.trafficengine.client;

import com.destan.trafficengine.block.SlopedPedestrianRailingBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/** The outline follows the handrail instead of tracing the collision steps. */
final class SlopedRailOutline {
    private static final float[][] CACHE = new float[4 * 17 * 2][];

    static float[] edges(BlockState state) {
        Direction facing = state.getValue(SlopedPedestrianRailingBlock.FACING);
        int rise = state.getValue(SlopedPedestrianRailingBlock.RISE);
        if (state.getValue(SlopedPedestrianRailingBlock.DESCENDING))
            rise = -Math.min(rise, 8 - state.getValue(SlopedPedestrianRailingBlock.SINK));
        boolean back = state.getValue(SlopedPedestrianRailingBlock.BACK);
        int index = (facing.get2DDataValue() * 17 + rise + 8) * 2 + (back ? 1 : 0);
        if (CACHE[index] != null) return CACHE[index];
        int n = back ? 6 : 4;
        float[] lines = new float[n * 27];
        float h = rise / 8f;
        float[] distance = back ? new float[]{-.5f, 0, 1.06f, 1.06f, 0, -.5f}
                                : new float[]{-.065f, 1.06f, 1.06f, -.065f};
        float[] height = back ? new float[]{0, 0, h, h+1, 1, 1} : new float[]{0, h, h+1, 1};
        float[][] vertices = new float[n * 2][3];
        for (int i = 0; i < n * 2; i++) {
            float side = i < n ? -.067f : .067f;
            vertices[i][0] = .5f + distance[i%n]*facing.getStepX() - side*facing.getStepZ();
            vertices[i][1] = height[i%n];
            vertices[i][2] = .5f + distance[i%n]*facing.getStepZ() + side*facing.getStepX();
        }
        for (int i = 0; i < n; i++) {
            int next = (i+1)%n;
            edge(lines, i*27, vertices[i], vertices[next]);
            edge(lines, i*27+9, vertices[i+n], vertices[next+n]);
            edge(lines, i*27+18, vertices[i], vertices[i+n]);
        }
        return CACHE[index] = lines;
    }

    private static void edge(float[] lines, int index, float[] from, float[] to) {
        float length = 0;
        for (int axis = 0; axis < 3; axis++) {
            lines[index+axis] = from[axis];
            lines[index+axis+3] = to[axis];
            float delta = to[axis] - from[axis];
            lines[index+axis+6] = delta;
            length += delta*delta;
        }
        float scale = 1f / (float)Math.sqrt(length);
        for (int axis = 0; axis < 3; axis++) lines[index+axis+6] *= scale;
    }
}
