import com.destan.trafficengine.block.PedestrianRailingBlock;
import com.destan.trafficengine.block.data.RailingPaintSection;
import com.destan.trafficengine.block.entity.RailingPaintBlockEntity;
import com.destan.trafficengine.data.PaintColor;
import com.destan.trafficengine.client.TallBarrierTargeting;
import com.destan.trafficengine.client.StreetLampTargeting;
import com.destan.trafficengine.block.RetractableBarrierBlock;
import com.destan.trafficengine.block.TemporaryPedestrianFenceBlock;
import java.util.IdentityHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class Barrier262Check {
    public static void main(String[] args) throws Exception {
        Vec3 camera = new Vec3(20, 70, -30);
        if (!StreetLampTargeting.isLocalRay(camera, camera.add(3, 0, 4), 5)
                || StreetLampTargeting.isLocalRay(camera, camera.add(6, 0, 0), 5)
                || StreetLampTargeting.isLocalRay(camera, camera.add(20_000_000, 0, 0), 5)
                || StreetLampTargeting.isLocalRay(camera, camera, Double.POSITIVE_INFINITY)
                || StreetLampTargeting.isLocalRay(camera, camera.add(Double.NaN, 0, 0), 5))
            throw new AssertionError("Only local, bounded pick rays may probe equipment");
        RoadPlanRegressionCheck.main(args);
        LightVolume191Check.main(args);
        var sharedStroke = com.destan.trafficengine.block.entity.ColoredBlockEntity.class
            .getDeclaredMethod("sharedStroke", float[].class, boolean.class);
        sharedStroke.setAccessible(true);
        float[] stroke = {0, 1, 0, 0, 1, .25F, 1, 1, .25F, 1, 1, 0};
        float[] adopted = (float[])sharedStroke.invoke(null, stroke, true);
        if (adopted == stroke || adopted != sharedStroke.invoke(null, stroke.clone(), true))
            throw new AssertionError("Identical strokes should share immutable geometry without retaining caller arrays");
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var registry = BuiltInRegistries.BLOCK;
        var holders = MappedRegistry.class.getDeclaredField("unregisteredIntrusiveHolders");
        var frozen = MappedRegistry.class.getDeclaredField("frozen");
        holders.setAccessible(true);
        frozen.setAccessible(true);
        Object previous = holders.get(registry);
        boolean wasFrozen = frozen.getBoolean(registry);
        TemporaryPedestrianFenceBlock fence;
        PedestrianRailingBlock rail;
        RetractableBarrierBlock barrier;
        try {
            frozen.setBoolean(registry, false);
            holders.set(registry, new IdentityHashMap<>());
            fence = new TemporaryPedestrianFenceBlock();
            rail = new PedestrianRailingBlock();
            barrier = new RetractableBarrierBlock();
        } finally {
            holders.set(registry, previous);
            frozen.setBoolean(registry, wasFrozen);
        }

        var pos = BlockPos.ZERO;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            for (var block : List.of(Blocks.STONE, Blocks.OAK_FENCE, Blocks.COBBLESTONE_WALL, Blocks.IRON_BARS, rail)) {
                var linked = fence.updateShape(fence.defaultBlockState(), dir, block.defaultBlockState(), null, pos, pos.relative(dir));
                var key = TemporaryPedestrianFenceBlock.property(dir);
                if (linked.getValue(key) != TemporaryPedestrianFenceBlock.Connection.ATTACHMENT) throw new AssertionError("Missing arm " + dir);
                var removed = fence.updateShape(linked, dir, Blocks.AIR.defaultBlockState(), null, pos, pos.relative(dir));
                if (removed.getValue(key) != TemporaryPedestrianFenceBlock.Connection.EMPTY) throw new AssertionError("Stale arm " + dir);
            }
            var detached = rail.defaultBlockState().setValue(PedestrianRailingBlock.ATTACH_TO_BLOCKS, false);
            var state = fence.updateShape(fence.defaultBlockState(), dir, detached, null, pos, pos.relative(dir));
            if (state.getValue(TemporaryPedestrianFenceBlock.property(dir)) != TemporaryPedestrianFenceBlock.Connection.EMPTY) throw new AssertionError("Wrench override");

            var base = fence.defaultBlockState();
            var straight = base.setValue(TemporaryPedestrianFenceBlock.EAST_WEST, dir.getAxis() == Direction.Axis.X);
            var key = TemporaryPedestrianFenceBlock.property(dir);
            var panel = fence.updateShape(straight, dir, straight, null, pos, pos.relative(dir));
            if (panel.getValue(key) != TemporaryPedestrianFenceBlock.Connection.PANEL
                    || TemporaryPedestrianFenceBlock.connectionMask(panel) != TemporaryPedestrianFenceBlock.connectionMask(straight))
                throw new AssertionError("Adjacent straight panels must stay aligned");
            var parallel = straight.cycle(TemporaryPedestrianFenceBlock.EAST_WEST);
            var beside = fence.updateShape(parallel, dir, parallel, null, pos, pos.relative(dir));
            if (beside.getValue(key) != TemporaryPedestrianFenceBlock.Connection.EMPTY)
                throw new AssertionError("Parallel panels must stay parallel");

            var turn = fence.updateShape(straight, dir.getClockWise(), parallel, null,
                pos, pos.relative(dir.getClockWise()));
            var corner = fence.updateShape(turn, dir.getOpposite(), straight, null,
                pos, pos.relative(dir.getOpposite()));
            for (var it : List.of(turn, corner)) {
                var emptyNeighbor = pos.relative(dir);
                var hitbox = fence.getShape(it, null, pos, CollisionContext.empty());
                var collision = fence.getCollisionShape(it, null, pos, CollisionContext.empty());
                var center = Vec3.atCenterOf(pos);
                var target = center.lerp(Vec3.atCenterOf(emptyNeighbor), .45);
                if (hitbox.toAabbs().stream().anyMatch(box -> box.contains(target))
                        || collision.toAabbs().stream().anyMatch(box -> box.contains(target)))
                    throw new AssertionError("Turn extends toward an unconnected side " + dir);
            }
            var flatRail = rail.defaultBlockState();
            if (RailingPaintSection.at(flatRail, pos, new Vec3(.5,.8,.423)) != RailingPaintSection.FRAME
                    || RailingPaintSection.at(flatRail, pos, new Vec3(.5,.55,.2)) != RailingPaintSection.INFILL
                    || RailingPaintSection.at(flatRail, pos, new Vec3(.5,.19,.2)) != RailingPaintSection.FRAME)
                throw new AssertionError("Brush section targeting");

            var folded = barrier.defaultBlockState().setValue(RetractableBarrierBlock.FACING, dir)
                .setValue(RetractableBarrierBlock.FOLDED, true);
            var context = CollisionContext.empty();
            var shape = barrier.getCollisionShape(folded, null, pos, context);
            if (shape != barrier.getCollisionShape(folded, null, pos, context)) throw new AssertionError("Shape cache");
            var axis = dir.getClockWise().getAxis();
            double clearance = 1 - shape.max(axis) + shape.min(axis);
            if (clearance <= .6) throw new AssertionError("Player cannot pass " + dir);
            var extended = barrier.getCollisionShape(folded.cycle(RetractableBarrierBlock.FOLDED), null, pos, context);
            if (extended.min(axis) != 0 || extended.max(axis) != 1) throw new AssertionError("Panel extent");
        }
        checkUpperPicking(fence, barrier);
        checkPaintData();
        System.out.println("PASS: four orientations, corner extents, clearance, brush targeting and paint data");
    }

    private static void checkUpperPicking(TemporaryPedestrianFenceBlock fence, RetractableBarrierBlock barrier) {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (BlockState state : List.of(
                    fence.defaultBlockState().setValue(TemporaryPedestrianFenceBlock.EAST_WEST, facing.getAxis() == Direction.Axis.Z),
                    barrier.defaultBlockState().setValue(RetractableBarrierBlock.FACING, facing),
                    barrier.defaultBlockState().setValue(RetractableBarrierBlock.FACING, facing).setValue(RetractableBarrierBlock.FOLDED, true))) {
                BlockGetter world = new BlockGetter() {
                    @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
                    @Override public BlockState getBlockState(BlockPos pos) {
                        return pos.equals(BlockPos.ZERO) ? state : Blocks.AIR.defaultBlockState();
                    }
                    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
                    @Override public int getHeight() { return 384; }
                    @Override public int getMinBuildHeight() { return -64; }
                };
                if (state.is(fence) && state.getShape(world, BlockPos.ZERO, CollisionContext.empty())
                        != state.getCollisionShape(world, BlockPos.ZERO, CollisionContext.empty()))
                    throw new AssertionError("Selection and collision reuse the fence's outer shape");
                double x = facing.getStepX(), z = facing.getStepZ();
                double y = state.is(fence) ? 1.5 : 1.3;
                Vec3 eye = new Vec3(.5 + 2*x, y, .5 + 2*z), end = new Vec3(.5 - 2*x, y, .5 - 2*z);
                var miss = BlockHitResult.miss(end, facing, BlockPos.containing(end));
                var hit = TallBarrierTargeting.pick(world, eye, miss);
                if (!(hit instanceof BlockHitResult blockHit) || blockHit.getType() != HitResult.Type.BLOCK
                        || !BlockPos.ZERO.equals(blockHit.getBlockPos()) || blockHit.getLocation().y != y)
                    throw new AssertionError("Upper panel must target its owning block");
                Vec3 wall = new Vec3(.5 + x, y, .5 + z);
                var obstruction = new BlockHitResult(wall, facing, BlockPos.containing(wall), false);
                if (TallBarrierTargeting.pick(world, eye, obstruction) != obstruction)
                    throw new AssertionError("Nearer targets must win");
                Vec3 above = eye.add(0, 1, 0), aboveEnd = end.add(0, 1, 0);
                var highMiss = BlockHitResult.miss(aboveEnd, facing, BlockPos.containing(aboveEnd));
                if (TallBarrierTargeting.pick(world, above, highMiss) != highMiss)
                    throw new AssertionError("Rays above the model must miss");
            }
        }
    }

    private static void checkPaintData() throws Exception {
        // This headless JVM lacks the deferred block entity registry. Exercise the NBT codec directly.
        var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var unsafe = (sun.misc.Unsafe)field.get(null);
        var entity = (RailingPaintBlockEntity)unsafe.allocateInstance(RailingPaintBlockEntity.class);
        var load = java.util.Arrays.stream(RailingPaintBlockEntity.class.getDeclaredMethods())
            .filter(method -> method.getName().equals("load") || method.getName().equals("loadAdditional"))
            .findFirst().orElseThrow();
        var save = java.util.Arrays.stream(RailingPaintBlockEntity.class.getDeclaredMethods())
            .filter(method -> method.getName().equals("saveAdditional")).findFirst().orElseThrow();
        load.setAccessible(true);
        save.setAccessible(true);
        var tag = new CompoundTag();
        tag.putInt("color", PaintColor.YELLOW.getIndex());
        if (load.getParameterCount() == 1) load.invoke(entity, tag); else load.invoke(entity, tag, null);
        if (entity.colorForQuad(0) != PaintColor.YELLOW || entity.colorForQuad(1) != PaintColor.YELLOW)
            throw new AssertionError("Legacy single dye");
        tag.putInt("infill_color", PaintColor.NONE.getIndex());
        if (load.getParameterCount() == 1) load.invoke(entity, tag); else load.invoke(entity, tag, null);
        if (entity.colorForQuad(0) != PaintColor.YELLOW || entity.colorForQuad(1) != PaintColor.NONE || !entity.hasPaint())
            throw new AssertionError("Independent frame and infill colors");
        var saved = new CompoundTag();
        if (save.getParameterCount() == 1) save.invoke(entity, saved); else save.invoke(entity, saved, null);
        if (saved.getInt("color") != PaintColor.YELLOW.getIndex()
                || saved.getInt("infill_color") != PaintColor.NONE.getIndex())
            throw new AssertionError("Paint section round trip");
    }
}
