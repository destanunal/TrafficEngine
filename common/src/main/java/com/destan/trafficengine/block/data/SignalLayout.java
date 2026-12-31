package com.destan.trafficengine.block.data;

import com.destan.trafficengine.block.TrafficLightBlock;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Lens coordinates are in sixteenths, seen by a viewer facing the signal. */
public enum SignalLayout implements StringRepresentable {
    STANDARD("standard"), LEFT("left"), RIGHT("right"), PAIR("pair");

    private final String name;
    // Width of a standard shell plus clearance between its two trim strips.
    public static final double SHELL_HALF = 3.15, FRONT = 1.2, REAR = 5.9;
    private static final float SPACING = 6.75f;
    private final VoxelShape[] shapes = new VoxelShape[8];

    SignalLayout(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    public static SignalLayout of(BlockState state) {
        if (!state.hasProperty(TrafficLightBlock.LAYOUT)) return STANDARD;
        SignalLayout layout = state.getValue(TrafficLightBlock.LAYOUT);
        return layout.supports(state.getValue(TrafficLightBlock.MODEL)) ? layout : STANDARD;
    }

    public boolean supports(TrafficLightModel model) {
        return this == STANDARD || model == TrafficLightModel.FOUR_LIGHTS;
    }

    public boolean modular() {
        return this != STANDARD;
    }

    public boolean secondarySlot(int slot) {
        return this == PAIR ? slot >= 2 : (this == LEFT || this == RIGHT) && slot == 3;
    }

    public float x(int slot) {
        if (this == PAIR) return slot < 2 ? 8 - SPACING / 2 : 8 + SPACING / 2;
        if (slot == 3 && this == LEFT) return 8 - SPACING;
        if (slot == 3 && this == RIGHT) return 8 + SPACING;
        return 8;
    }

    public float y(int slot) {
        if (this == PAIR) slot %= 2;
        if (slot == 3 && modular()) slot = 2;
        return 3.5f + slot * 5;
    }

    public double bottom() {
        return this == PAIR ? 4.75 : -.25;
    }

    public double halfWidth() {
        return SHELL_HALF + (this == PAIR ? SPACING / 2 : 0);
    }

    public VoxelShape shape(Direction facing, boolean diagonal) {
        int index = facing.get2DDataValue() + (diagonal ? 4 : 0);
        VoxelShape cached = shapes[index];
        if (cached != null) return cached;
        VoxelShape body = housing(facing, 8, halfWidth(), bottom(), 15.75);
        if (this == LEFT || this == RIGHT) {
            body = Shapes.or(body, housing(facing, 16 - x(3), halfWidth(), -.75, 5.75));
        }
        if (diagonal) body = DiagonalVoxelShapes.rotateClockwise45(body);
        return shapes[index] = Shapes.or(body, TrafficLightBlock.SHAPE_COMMON).optimize();
    }

    public static VoxelShape housing(Direction facing, double x, double half, double low, double high) {
        return switch (facing) {
            case EAST -> Block.box(16 - REAR, low, x - half, 16 - FRONT, high, x + half);
            case SOUTH -> Block.box(16 - x - half, low, 16 - REAR, 16 - x + half, high, 16 - FRONT);
            case WEST -> Block.box(FRONT, low, 16 - x - half, REAR, high, 16 - x + half);
            default -> Block.box(x - half, low, FRONT, x + half, high, REAR);
        };
    }
}
