package com.destan.trafficengine.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static com.destan.trafficengine.block.BusShelterDoorBlock.CONTROL;
import static com.destan.trafficengine.block.BusShelterDoorBlock.FACING;
import static com.destan.trafficengine.block.BusShelterDoorBlock.HALF;

public final class BusShelterDoorControl {
    public enum Mount implements StringRepresentable {
        NONE("none", 0), LEFT_GLASS("left_glass", 12F), RIGHT_GLASS("right_glass", -12F),
        HEADER("header", 0), LEFT_LINK("left_link", 0), RIGHT_LINK("right_link", 0);

        private final String id;
        private final float lateral;

        Mount(String id, float lateral) {
            this.id = id;
            this.lateral = lateral;
        }

        @Override public String getSerializedName() { return id; }
        public float lateralOffset() { return lateral / 16F; }
        public boolean hasButton() { return this == LEFT_GLASS || this == RIGHT_GLASS || this == HEADER; }

        Mount mirrored() {
            return switch (this) {
                case LEFT_GLASS -> RIGHT_GLASS;
                case RIGHT_GLASS -> LEFT_GLASS;
                case LEFT_LINK -> RIGHT_LINK;
                case RIGHT_LINK -> LEFT_LINK;
                default -> this;
            };
        }
    }

    private static final AABB[][] BOUNDS = new AABB[4][Mount.values().length];
    private static final double EDGE_TOLERANCE = .001;

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            AABB[] boxes = BOUNDS[facing.get2DDataValue()];
            boxes[Mount.LEFT_GLASS.ordinal()] = BusShelterBlock.rotateBox(facing, 2.125, 4, 14.90625, 5.875, 8, 15.859375).bounds();
            boxes[Mount.RIGHT_GLASS.ordinal()] = BusShelterBlock.rotateBox(facing, 10.125, 4, 14.90625, 13.875, 8, 15.859375).bounds();
            boxes[Mount.HEADER.ordinal()] = BusShelterBlock.rotateBox(facing, 7.296875, 15, 14, 8.703125, 16, 16).bounds();
        }
    }

    private BusShelterDoorControl() {}

    /** Baked models for the door renderer; the panel is attached to the existing glass block. */
    public static final class Model extends Block {
        public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

        public Model() {
            super(Properties.of().noCollission().noOcclusion().noLootTable());
            registerDefaultState(defaultBlockState().setValue(ACTIVE, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(ACTIVE);
        }

        @Override
        public RenderShape getRenderShape(BlockState state) {
            return RenderShape.INVISIBLE;
        }
    }

    public record GlassHit(BlockPos doorPos, BlockState door, AABB bounds) {}

    static boolean alignsWithGlass(BlockState state, Direction facing) {
        return state.getBlock() instanceof BusShelterBlock.Panel && state.getValue(BusShelterBlock.FACING) == facing;
    }

    public static GlassHit glassHit(BlockGetter level, BlockPos pos, BlockState glass, Vec3 hit) {
        double y = hit.y - pos.getY();
        if (y < .25 - EDGE_TOLERANCE || y > .5 + EDGE_TOLERANCE) return null;
        Direction facing = glass.getValue(BusShelterBlock.FACING);
        AABB[] boxes = BOUNDS[facing.get2DDataValue()];
        if (hits(boxes[Mount.LEFT_GLASS.ordinal()], facing, pos, hit))
            return findDoor(level, pos.relative(facing.getCounterClockWise()).below(), facing, Mount.LEFT_GLASS);
        if (hits(boxes[Mount.RIGHT_GLASS.ordinal()], facing, pos, hit))
            return findDoor(level, pos.relative(facing.getClockWise()).below(), facing, Mount.RIGHT_GLASS);
        return null;
    }

    private static GlassHit findDoor(BlockGetter level, BlockPos pos, Direction facing, Mount mount) {
        BlockState door = level.getBlockState(pos);
        return door.getBlock() instanceof BusShelterDoorBlock && door.getValue(HALF) == DoubleBlockHalf.LOWER
                && door.getValue(FACING) == facing && door.getValue(CONTROL) == mount
                ? new GlassHit(pos, door, BOUNDS[facing.get2DDataValue()][mount.ordinal()]) : null;
    }

    public static AABB headerHit(BlockState state, BlockPos pos, Vec3 hit) {
        if (state.getValue(HALF) != DoubleBlockHalf.UPPER || state.getValue(CONTROL) != Mount.HEADER) return null;
        Direction facing = state.getValue(FACING);
        AABB box = BOUNDS[facing.get2DDataValue()][Mount.HEADER.ordinal()];
        return hits(box, facing, pos, hit) ? box : null;
    }

    private static boolean hits(AABB box, Direction facing, BlockPos pos, Vec3 hit) {
        double x = hit.x - pos.getX(), y = hit.y - pos.getY(), z = hit.z - pos.getZ();
        // The glass selection slab is slightly thicker than the touch panel.
        boolean depthIsX = facing.getAxis() == Direction.Axis.X;
        double xTolerance = depthIsX ? .0375 : EDGE_TOLERANCE;
        double zTolerance = depthIsX ? EDGE_TOLERANCE : .0375;
        return x >= box.minX - xTolerance && x <= box.maxX + xTolerance
                && y >= box.minY - EDGE_TOLERANCE && y <= box.maxY + EDGE_TOLERANCE
                && z >= box.minZ - zTolerance && z <= box.maxZ + zTolerance;
    }

    static InteractionResult useGlass(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        GlassHit control = glassHit(level, pos, state, hit.getLocation());
        if (control == null) return InteractionResult.PASS;
        if (!level.mayInteract(player, pos)) return InteractionResult.FAIL;
        return press(level, pos, control.doorPos(), control.door(), player);
    }

    static InteractionResult press(Level level, BlockPos soundPos, BlockPos doorPos, BlockState state, Player player) {
        if (!level.mayInteract(player, doorPos)) return InteractionResult.FAIL;
        if (!level.isClientSide) {
            level.playSound(null, soundPos, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, .35F, 1.15F);
            ((BusShelterDoorBlock) state.getBlock()).setOpen(player, level, state, doorPos, true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
