package com.destan.trafficengine.block.entity;

import com.destan.trafficengine.block.BusShelterDoorBlock;
import com.destan.trafficengine.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import static com.destan.trafficengine.block.BusShelterBlock.POSITIVE;

public final class BusShelterDoorBlockEntity extends BlockEntity {
    private static final int OPEN_TICKS = 20;
    private static final int CLOSE_TICKS = 24;
    private static final int CLOSE_DELAY = OPEN_TICKS + 40;
    private static final int CLOSE_CHECK_INTERVAL = 4;

    private final int closeCheckPhase;
    private final AABB renderBounds;
    private float from, target;
    private long changedAt;
    private long closeAfter;
    private AABB passage;
    private AABB pairedPassage;

    public BusShelterDoorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BUS_SHELTER_DOOR.get(), pos, state);
        renderBounds = new AABB(pos).inflate(1, 0, 1).expandTowards(0, 1, 0);
        closeCheckPhase = Math.floorMod(pos.getX() + pos.getZ(), CLOSE_CHECK_INTERVAL);
        from = target = state.getValue(BusShelterDoorBlock.OPEN) ? 1F : 0F;
        updateBounds(state);
    }

    private void updateBounds(BlockState state) {
        var facing = state.getValue(BusShelterDoorBlock.FACING);
        // Center on the pane near the back of the block, rather than the center of the block.
        double planeX = worldPosition.getX() + .5 - facing.getStepX() * .45;
        double planeZ = worldPosition.getZ() + .5 - facing.getStepZ() * .45;
        boolean alongX = facing.getAxis() == net.minecraft.core.Direction.Axis.X;
        double passageX = alongX ? .18 : .5;
        double passageZ = alongX ? .5 : .18;
        passage = new AABB(planeX - passageX, worldPosition.getY(), planeZ - passageZ,
                planeX + passageX, worldPosition.getY() + 2, planeZ + passageZ);
        int joint = state.getValue(BusShelterDoorBlock.JOINT);
        if (joint != 0) {
            var side = joint == POSITIVE ? facing.getClockWise() : facing.getCounterClockWise();
            pairedPassage = passage.expandTowards(side.getStepX(), 0, side.getStepZ());
        } else {
            pairedPassage = passage;
        }
    }

    // Forge uses this bound for leaves that extend outside the block.
    public AABB getRenderBoundingBox() { return renderBounds; }

    public AABB renderBounds() { return renderBounds; }

    public AABB passage(boolean paired) {
        return paired ? pairedPassage : passage;
    }

    public void holdOpen(long time) {
        closeAfter = time + CLOSE_DELAY;
    }

    public boolean shouldCheckClosing(long time) {
        if (closeAfter == 0) holdOpen(time); // Doors loaded open also get a chance to let players through.
        return time >= closeAfter && Math.floorMod(time + closeCheckPhase, CLOSE_CHECK_INTERVAL) == 0;
    }

    // Sampled after progress() settles the animation, including a reversal mid-travel.
    public boolean isMoving() {
        return from != target;
    }

    public float progress(float partialTick) {
        return level == null || from == target ? target : progress(level.getGameTime(), partialTick);
    }

    private float progress(long time, float partialTick) {
        int travelTicks = target == 1F ? OPEN_TICKS : CLOSE_TICKS;
        float elapsed = Mth.clamp((time - changedAt + partialTick) / travelTicks, 0F, 1F);
        if (elapsed >= 1F) from = target;
        return Mth.lerp(elapsed * elapsed * (3F - 2F * elapsed), from, target);
    }

    @Override
    public void setBlockState(BlockState state) {
        var previous = getBlockState();
        if (state.getBlock() instanceof BusShelterDoorBlock) {
            if (previous.getValue(BusShelterDoorBlock.FACING) != state.getValue(BusShelterDoorBlock.FACING)
                    || previous.getValue(BusShelterDoorBlock.JOINT) != state.getValue(BusShelterDoorBlock.JOINT)) {
                updateBounds(state);
            }
            float next = state.getValue(BusShelterDoorBlock.OPEN) ? 1F : 0F;
            if (level == null) {
                from = target = next;
            } else if (next != target) {
                long time = level.getGameTime();
                if (level.isClientSide) from = progress(time, 0F);
                target = next;
                changedAt = time;
                if (!level.isClientSide && next == 1F) holdOpen(time);
            }
        }
        super.setBlockState(state);
    }
}
