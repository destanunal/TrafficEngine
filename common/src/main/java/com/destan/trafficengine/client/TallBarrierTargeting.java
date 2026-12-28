package com.destan.trafficengine.client;

import com.destan.trafficengine.block.RetractableBarrierBlock;
import com.destan.trafficengine.block.TemporaryPedestrianFenceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Probe one block below each cell on the existing pick ray for overhanging barrier panels. */
public final class TallBarrierTargeting {
    private TallBarrierTargeting() {}

    public static HitResult pick(BlockGetter world, Vec3 start, HitResult vanilla) {
        Vec3 end = vanilla.getLocation();
        var ray = new Ray(world, start, end);
        BlockHitResult upper = BlockGetter.traverseBlocks(start, end, ray, Ray::clipPanel, unused -> null);
        return upper != null ? upper : vanilla;
    }

    private static final class Ray {
        private final BlockGetter world;
        private final Vec3 start;
        private final Vec3 end;
        private final double distanceLimit;
        private final BlockPos.MutableBlockPos owner = new BlockPos.MutableBlockPos();

        private Ray(BlockGetter world, Vec3 start, Vec3 end) {
            this.world = world;
            this.start = start;
            this.end = end;
            this.distanceLimit = start.distanceToSqr(end) - 1.0E-7;
        }

        private BlockHitResult clipPanel(BlockPos cell) {
            owner.set(cell.getX(), cell.getY() - 1, cell.getZ());
            var state = world.getBlockState(owner);
            if (!(state.getBlock() instanceof TemporaryPedestrianFenceBlock || state.getBlock() instanceof RetractableBarrierBlock))
                return null;

            var hit = state.getShape(world, owner, CollisionContext.empty()).clip(start, end, owner);
            if (hit == null || hit.getLocation().y < cell.getY() - 1.0E-7 || start.distanceToSqr(hit.getLocation()) >= distanceLimit)
                return null;
            // The upper part shares ownership with the base. Vanilla uses this position for mining.
            return hit.withPosition(owner.immutable());
        }
    }
}
