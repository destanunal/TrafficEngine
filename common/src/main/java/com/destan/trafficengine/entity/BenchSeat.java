package com.destan.trafficengine.entity;

import com.destan.trafficengine.block.BusShelterBlock;
import com.destan.trafficengine.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A temporary server-owned mount. Only occupied bench cells have a seat entity. */
public final class BenchSeat extends Entity {
    private static final double THICKNESS = .275;
    private static final double SEAT_Y = .5;
    private static final double RIDER_OFFSET = -.75;
    private BlockPos bench;
    private Direction facing;

    public BenchSeat(EntityType<? extends BenchSeat> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public static InteractionResult sit(BlockState state, Level level, BlockPos pos, Player player) {
        if (player.isSpectator() || player.isShiftKeyDown() || player.isPassenger()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.sidedSuccess(true);

        Direction facing = BusShelterBlock.benchFacing(state);
        double x = pos.getX() + .5 + facing.getStepX() / 16.0;
        double y = pos.getY() + SEAT_Y;
        double z = pos.getZ() + .5 + facing.getStepZ() / 16.0;
        AABB clearance = new AABB(x - THICKNESS, y + .001, z - THICKNESS, x + THICKNESS, y + 1.2, z + THICKNESS);
        if (!server.noCollision(player, clearance) || !server.getEntitiesOfClass(BenchSeat.class, new AABB(pos),
                seat -> pos.equals(seat.bench) && seat.isVehicle()).isEmpty()) return InteractionResult.FAIL;

        BenchSeat seat = new BenchSeat(ModEntities.BENCH_SEAT.get(), server);
        seat.bench = pos.immutable();
        seat.facing = facing;
        seat.setPos(x, y, z);
        if (!server.addFreshEntity(seat)) return InteractionResult.FAIL;
        float previousYaw = player.getYRot();
        player.setYRot(facing.toYRot());
        if (!player.startRiding(seat, true)) {
            player.setYRot(previousYaw);
            seat.discard();
            return InteractionResult.FAIL;
        }
        player.setYHeadRot(facing.toYRot());
        return InteractionResult.CONSUME;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (bench != null && isVehicle()) {
            BlockState state = level().getBlockState(bench);
            if (BusShelterBlock.hasBench(state) && BusShelterBlock.benchFacing(state) == facing) return;
        }
        ejectPassengers();
        discard();
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        move.accept(passenger, getX(), getY() + RIDER_OFFSET, getZ());
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        if (bench != null && facing != null) {
            Vec3 safe = safeDismount(passenger, facing);
            if (safe == null) safe = safeDismount(passenger, facing.getClockWise());
            if (safe == null) safe = safeDismount(passenger, facing.getCounterClockWise());
            if (safe != null) return safe;
        }
        return super.getDismountLocationForPassenger(passenger);
    }

    private Vec3 safeDismount(LivingEntity passenger, Direction side) {
        BlockPos target = bench.relative(side);
        if (!level().hasChunkAt(target)) return null;
        return DismountHelper.findSafeDismountLocation(passenger.getType(), level(), target, false);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
