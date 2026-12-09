package com.destan.trafficengine.client;

import com.destan.trafficengine.block.ConcreteBarrierBlock;
import com.destan.trafficengine.client.model.SelectionMeshEdges;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/** One welded exterior per connection layout, using the barrier's visible cross-section. */
final class ConcreteBarrierOutline {
    private static final int NORTH = 1;
    private static final int EAST = 2;
    private static final int SOUTH = 4;
    private static final int WEST = 8;
    private static final float[][] EDGES = new float[16][];

    static {
        for (int connections = 0; connections < EDGES.length; connections++) {
            EDGES[connections] = build(connections);
        }
    }

    private ConcreteBarrierOutline() {}

    static float[] edges(BlockState state) {
        int mask = (state.getValue(ConcreteBarrierBlock.NORTH) ? NORTH : 0)
                | (state.getValue(ConcreteBarrierBlock.EAST) ? EAST : 0)
                | (state.getValue(ConcreteBarrierBlock.SOUTH) ? SOUTH : 0)
                | (state.getValue(ConcreteBarrierBlock.WEST) ? WEST : 0);
        Direction facing = state.getValue(ConcreteBarrierBlock.FACING);
        int depth = facing.getAxis() == Direction.Axis.Z ? NORTH | SOUTH : EAST | WEST;
        if ((mask & depth) == 0) mask = 15 ^ depth;
        return EDGES[mask];
    }

    private static float[] build(int connections) {
        float[][][] rings = {
            contour(connections, 5, 0),
            contour(connections, 5, 4),
            contour(connections, 2, 10),
            contour(connections, 2, 16)
        };
        List<float[]> faces = new ArrayList<>();
        for (int tier = 0; tier < rings.length - 1; tier++) {
            float[][] lower = rings[tier];
            float[][] upper = rings[tier + 1];
            for (int i = 0; i < lower.length; i++) {
                int next = (i + 1) % lower.length;
                faces.add(face(lower[i], upper[i], upper[next], lower[next]));
            }
        }

        float[][] bottom = rings[0];
        float[][] top = rings[rings.length - 1];
        for (int i = 0; i < bottom.length; i++) {
            int next = (i + 1) % bottom.length;
            faces.add(face(point(8, 0, 8), bottom[i], bottom[next], bottom[next]));
            faces.add(face(point(8, 16, 8), top[next], top[i], top[i]));
        }
        return SelectionMeshEdges.build(faces);
    }

    private static float[][] contour(int mask, int halfWidth, int y) {
        int low = 8 - halfWidth;
        int high = 8 + halfWidth;
        List<float[]> ring = new ArrayList<>(12);
        ring.add(point(low, y, low));
        if ((mask & NORTH) != 0) {
            ring.add(point(low, y, 0));
            ring.add(point(high, y, 0));
        }
        ring.add(point(high, y, low));
        if ((mask & EAST) != 0) {
            ring.add(point(16, y, low));
            ring.add(point(16, y, high));
        }
        ring.add(point(high, y, high));
        if ((mask & SOUTH) != 0) {
            ring.add(point(high, y, 16));
            ring.add(point(low, y, 16));
        }
        ring.add(point(low, y, high));
        if ((mask & WEST) != 0) {
            ring.add(point(0, y, high));
            ring.add(point(0, y, low));
        }
        return ring.toArray(float[][]::new);
    }

    private static float[] point(int x, int y, int z) {
        return new float[]{x / 16F, y / 16F, z / 16F};
    }

    private static float[] face(float[] a, float[] b, float[] c, float[] d) {
        return new float[]{a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], d[0], d[1], d[2]};
    }
}
