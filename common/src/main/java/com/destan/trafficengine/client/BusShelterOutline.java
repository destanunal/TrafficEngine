package com.destan.trafficengine.client;

import com.destan.trafficengine.block.BusShelterBlock;
import com.destan.trafficengine.block.BusShelterBlock.Panel;
import com.destan.trafficengine.block.BusShelterDoorBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/** Selection lines on the glazing plane, independent of the solid picking shape. */
public final class BusShelterOutline {
    private static final float GLASS_DEPTH = 15.25F;
    private static final float[][][] DOOR_OUTLINES = new float[3][4][];
    private static final float[][][][][] OUTLINES = new float[Panel.Turn.values().length][4][4][4][];

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (int joint = 0; joint < DOOR_OUTLINES.length; joint++) {
                float low = joint == BusShelterBlock.NEGATIVE ? -16 : 0;
                float high = joint == BusShelterBlock.POSITIVE ? 32 : 16;
                float[] lines = new float[4 * 9];
                int offset = edge(lines, 0, facing, low, 0, GLASS_DEPTH, high, 0, GLASS_DEPTH);
                offset = edge(lines, offset, facing, high, 0, GLASS_DEPTH, high, 32, GLASS_DEPTH);
                offset = edge(lines, offset, facing, high, 32, GLASS_DEPTH, low, 32, GLASS_DEPTH);
                edge(lines, offset, facing, low, 32, GLASS_DEPTH, low, 0, GLASS_DEPTH);
                DOOR_OUTLINES[joint][facing.get2DDataValue()] = lines;
            }
        }
        for (Panel.Turn turn : Panel.Turn.values()) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                for (int vertical = 0; vertical < 4; vertical++) {
                    for (int seams = 0; seams < 4; seams++) {
                        OUTLINES[turn.ordinal()][facing.get2DDataValue()][vertical][seams] =
                                build(turn, facing, vertical, seams);
                    }
                }
            }
        }
    }

    private BusShelterOutline() {}

    private static float[] build(Panel.Turn turn, Direction facing, int vertical, int seams) {
        boolean openLow = (seams & BusShelterBlock.NEGATIVE) != 0;
        boolean openHigh = (seams & BusShelterBlock.POSITIVE) != 0;
        boolean lowReturn = turn == Panel.Turn.RIGHT;
        boolean highReturn = turn == Panel.Turn.LEFT;
        float lowX = lowReturn ? .75F : openLow ? 0 : .4375F;
        float highX = highReturn ? 15.25F : openHigh ? 16 : 15.5625F;
        float lowZ = lowReturn ? openLow ? 0 : .5625F : GLASS_DEPTH;
        float highZ = highReturn ? openHigh ? 0 : .5625F : GLASS_DEPTH;
        int bottom = (vertical & BusShelterBlock.NEGATIVE) == 0 ? 0 : -16;
        int top = (vertical & BusShelterBlock.POSITIVE) == 0 ? 16 : 32;
        float[] edges = new float[6 * 9];
        int offset = 0;

        for (int y = bottom; y <= top; y += top - bottom) {
            offset = edge(edges, offset, facing, lowX, y, GLASS_DEPTH, highX, y, GLASS_DEPTH);
            if (lowReturn) offset = edge(edges, offset, facing, lowX, y, lowZ, lowX, y, GLASS_DEPTH);
            if (highReturn) offset = edge(edges, offset, facing, highX, y, GLASS_DEPTH, highX, y, highZ);
        }
        if (!openLow) offset = edge(edges, offset, facing, lowX, bottom, lowZ, lowX, top, lowZ);
        if (!openHigh) offset = edge(edges, offset, facing, highX, bottom, highZ, highX, top, highZ);
        return Arrays.copyOf(edges, offset);
    }

    private static int edge(float[] edges, int offset, Direction facing,
            float x, float y, float z, float endX, float endY, float endZ) {
        point(edges, offset, facing, x, y, z);
        point(edges, offset + 3, facing, endX, endY, endZ);
        float dx = edges[offset + 3] - edges[offset];
        float dy = edges[offset + 4] - edges[offset + 1];
        float dz = edges[offset + 5] - edges[offset + 2];
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        edges[offset + 6] = dx / length;
        edges[offset + 7] = dy / length;
        edges[offset + 8] = dz / length;
        return offset + 9;
    }

    private static void point(float[] edges, int offset, Direction facing, float x, float y, float z) {
        edges[offset] = switch (facing) {
            case EAST -> (16 - z) / 16;
            case SOUTH -> (16 - x) / 16;
            case WEST -> z / 16;
            default -> x / 16;
        };
        edges[offset + 1] = y / 16;
        edges[offset + 2] = switch (facing) {
            case EAST -> x / 16;
            case SOUTH -> (16 - z) / 16;
            case WEST -> (16 - x) / 16;
            default -> z / 16;
        };
    }

    public static void render(PoseStack pose, VertexConsumer consumer, BlockState state, double x, double y, double z) {
        int vertical = (state.getValue(Panel.ABOVE) ? BusShelterBlock.POSITIVE : 0)
                | (state.getValue(Panel.BELOW) ? BusShelterBlock.NEGATIVE : 0);
        float[] edges = OUTLINES[state.getValue(Panel.TURN).ordinal()][state.getValue(BusShelterBlock.FACING)
                .get2DDataValue()][vertical][Panel.visibleSeams(state)];
        emit(pose, consumer, edges, x, y, z);
    }

    public static void renderDoor(PoseStack pose, VertexConsumer consumer, BlockState state, double x, double y, double z) {
        float[] edges = DOOR_OUTLINES[state.getValue(BusShelterDoorBlock.JOINT)]
                [state.getValue(BusShelterDoorBlock.FACING).get2DDataValue()];
        emit(pose, consumer, edges, x, y, z);
    }

    static void emit(PoseStack pose, VertexConsumer consumer, float[] edges, double x, double y, double z) {
        var transform = pose.last();
        for (int i = 0; i < edges.length; i += 9) {
            for (int end = i; end < i + 6; end += 3) {
                consumer.vertex(transform.pose(), (float) (x + edges[end]), (float) (y + edges[end + 1]),
                        (float) (z + edges[end + 2])).color(0F, 0F, 0F, .4F)
                        .normal(transform.normal(), edges[i + 6], edges[i + 7], edges[i + 8]).endVertex();
            }
        }
    }
}
