import com.destan.trafficengine.block.*;
import com.destan.trafficengine.block.data.*;
import com.destan.trafficengine.block.entity.TrafficLightBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import com.destan.trafficengine.data.TrafficLightSchedule;
import com.destan.trafficengine.data.TrafficLightScheduleEntryData;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;

public final class Update28Check {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var registry = BuiltInRegistries.BLOCK;
        var holders = MappedRegistry.class.getDeclaredField("unregisteredIntrusiveHolders");
        var frozen = MappedRegistry.class.getDeclaredField("frozen");
        holders.setAccessible(true);
        frozen.setAccessible(true);
        var previous = holders.get(registry);
        boolean wasFrozen = frozen.getBoolean(registry);
        TrafficLightBlock signal;
        CurvedTrafficPoleBlock twin;
        List<Block> blocks;
        try {
            frozen.setBoolean(registry, false);
            holders.set(registry, new IdentityHashMap<>());
            signal = new TrafficLightBlock();
            twin = new CurvedTrafficPoleBlock(true);
            blocks = List.of(signal, new SignalLedBlock.Pole(), new SignalLedBlock(true),
                new StreetIslandBlock(), twin, new TrafficLightRequestButtonBlock());
            for (boolean dual : new boolean[] {false, true}) {
                var arm = new LedCurvedPoleBlock(dual);
                check(arm.cellCount() == (dual ? 10 : 6), "LED arm assembly");
                var end = arm.defaultBlockState().setValue(CurvedTrafficPoleBlock.PART, 5);
                check(arm.newBlockEntity(BlockPos.ZERO, end) == null, "Only the root owns an LED signal");
                check(PlacementParticles.straight(end) == end, "LED arm shares normal break geometry");
            }
        } finally {
            holders.set(registry, previous);
            frozen.setBoolean(registry, wasFrozen);
        }
        check(SignalLayout.of(signal.defaultBlockState()) == SignalLayout.STANDARD, "Legacy layout");
        int count = 0;
        var world = EmptyBlockGetter.INSTANCE;
        var pad = blocks.get(2).defaultBlockState();
        var next = pad.updateShape(Direction.EAST, pad, null, BlockPos.ZERO, BlockPos.ZERO.east());
        var ledBend = next.updateShape(Direction.NORTH, pad, null, BlockPos.ZERO, BlockPos.ZERO.north());
        check(SignalLedBlock.arms(ledBend) == 3, "North-east LED bend");
        check(RailingGeometry.sinkFor(blocks.get(3).defaultBlockState()) == 5, "Median support height");
        for (Block block : blocks) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                count++;
                var shape = state.getShape(world, BlockPos.ZERO);
                check(!shape.isEmpty() && shape == state.getShape(world, BlockPos.ZERO), "Cached picking");
                if (block instanceof SignalLedBlock led && !state.getValue(SignalLedBlock.LOCAL_SCHEDULE)) {
                    check(led.getTicker(null, state, null) == null, "Remote and static LEDs have no ticker");
                }
                if (block instanceof TrafficLightRequestButtonBlock) {
                    var edges = EquipmentOutlineGeometry.edges(state);
                    check(EquipmentOutlineGeometry.supports(state) && edges.length > 0 && edges == EquipmentOutlineGeometry.edges(
                        state.cycle(TrafficLightRequestButtonBlock.POWERED).cycle(TrafficLightRequestButtonBlock.ACTIVATED)),
                        "Button silhouette shared across display states");
                }
                if (!(block instanceof TrafficLightBlock)) continue;
                var edges = EquipmentOutlineGeometry.edges(state);
                check(edges.length > 0 && edges == EquipmentOutlineGeometry.edges(state), "Cached outline");
                BlockState normal = PlacementParticles.straight(state);
                check(normal == (state.hasProperty(TrafficLightBlock.DIAGONAL) ? state.setValue(TrafficLightBlock.DIAGONAL, false) : state), "Straight hit and break particles");
                check(SignalLayout.of(normal) == SignalLayout.of(state), "Particle housing");
            }
        }
        BlockPos origin = new BlockPos(15, 64, 15);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            Set<BlockPos> cells = new HashSet<>();
            for (int i = 0; i < twin.cellCount(); i++) {
                BlockPos pos = CurvedTrafficPoleBlock.partPos(origin, direction, i);
                check(cells.add(pos), "No overlapping arm cells");
                var state = twin.defaultBlockState().setValue(CurvedTrafficPoleBlock.PART, i < 6 ? i : i - 4)
                    .setValue(CurvedTrafficPoleBlock.FACING, i < 6 ? direction : direction.getOpposite());
                check(twin.matches(state, direction, i), "Blueprint part");
                check(CurvedTrafficPoleBlock.masterPos(pos, state).equals(origin), "Shared root");
            }
            check(cells.size() == 10, "Fork and both arms");
        }
        for (int value = 20; value <= 100; value += 20) {
            var settings = new SignalLedSettings(value);
            var tag = new CompoundTag();
            settings.write(tag);
            check(settings.equals(SignalLedSettings.read(tag)), "LED settings round trip");
            check((settings.tint(0xff0000) >>> 16 & 255) == value * 255 / 100, "Brightness");
        }
        check(Arrays.equals(SignalLayout.values(), new SignalLayout[] {
            SignalLayout.STANDARD, SignalLayout.LEFT, SignalLayout.RIGHT, SignalLayout.PAIR
        }), "One row of standard housing layouts");
        for (SignalLayout layout : SignalLayout.values()) {
            if (!layout.modular()) continue;
            for (int slot = 0; slot < 4; slot++) {
                double x = 16 - layout.x(slot);
                double y = 16 - layout.y(slot);
                var shape = layout.shape(Direction.NORTH, false);
                check(shape.toAabbs().stream().anyMatch(box -> box.contains(x / 16, y / 16, 3.5 / 16)),
                    "Each lens can be picked on the standard shell");
            }
        }
        check(SignalLayout.LEFT.x(3) < 8 && SignalLayout.RIGHT.x(3) > 8, "3+1 orientation");
        check(SignalLayout.LEFT.y(3) == SignalLayout.LEFT.y(2), "Turn arrow aligns with green");
        check(SignalLayout.PAIR.secondarySlot(2) && !SignalLayout.RIGHT.secondarySlot(2), "Separate ID slots");
        Update20RegressionCheck.headlessIcons();
        Update20RegressionCheck.textMetrics();
        var types = BuiltInRegistries.BLOCK_ENTITY_TYPE;
        previous = holders.get(types);
        wasFrozen = frozen.getBoolean(types);
        BlockEntityType<?> type;
        try {
            frozen.setBoolean(types, false);
            holders.set(types, new IdentityHashMap<>());
            type = BlockEntityType.Builder.of(TrafficLightBlockEntity::create, signal, blocks.get(1), blocks.get(2)).build(null);
        } finally {
            holders.set(types, previous);
            frozen.setBoolean(types, wasFrozen);
        }
        Update20RegressionCheck.bindIcon(com.destan.trafficengine.registry.ModBlockEntities.TRAFFIC_LIGHT_BLOCK_ENTITY, type);
        var modular = signal.defaultBlockState().setValue(TrafficLightBlock.LAYOUT, SignalLayout.LEFT)
            .setValue(TrafficLightBlock.MODEL, TrafficLightModel.FOUR_LIGHTS);
        var turn = TrafficLightBlockEntity.create(origin, modular);
        turn.setSecondaryId(2);
        turn.applySecondary(List.of(TrafficLightColor.GREEN), 0);
        turn.enableOnlyColors(List.of(TrafficLightColor.RED));
        var restored = TrafficLightBlockEntity.create(origin, modular);
        restored.loadAdditional(turn.getUpdateTag(RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        check(restored.secondaryId() == 2 && restored.secondaryEnabled(TrafficLightColor.GREEN)
            && restored.isColorEnabled(TrafficLightColor.RED, false), "Separate turn survives reload");
        var tile = TrafficLightBlockEntity.create(origin, blocks.get(2).defaultBlockState());
        check(tile.getIcon() == TrafficLightIcon.PEDESTRIAN, "New tiles follow pedestrian phases");
        tile.setAdditionalPedestrianStopIds(Set.of(2));
        check(tile.crossingStops() == tile.crossingStops() && tile.crossingStops().equals(Set.of(1, 2)), "Cached stop group");
        tile.setPhaseId(3);
        check(tile.crossingStops().equals(Set.of(2, 3)), "Changing an ID invalidates the group");
        tile.setLedSettings(new SignalLedSettings(40));
        tile.enableOnlyColors(List.of(TrafficLightColor.GREEN));
        var extension = TrafficLightBlockEntity.create(origin.east(), blocks.get(2).defaultBlockState());
        extension.inheritLed(tile, false);
        check(extension.getLedSettings().brightness() == 40 && extension.ledColor() == tile.ledColor()
            && extension.crossingStops().equals(Set.of(2, 3)), "New strip inherits the live pedestrian signal");
        var arm = TrafficLightBlockEntity.create(origin.above(), blocks.get(1).defaultBlockState());
        arm.inheritLed(tile, true);
        check(arm.wideStrip() && arm.getIcon() == TrafficLightIcon.PEDESTRIAN, "Pole width and phase mode");
        tile.enableOnlyColors(List.of(TrafficLightColor.GREEN));
        var loadedTile = TrafficLightBlockEntity.create(origin, blocks.get(2).defaultBlockState());
        loadedTile.loadAdditional(tile.getUpdateTag(RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        check(loadedTile.ledColor() == 0x32eb62 && loadedTile.getLedSettings().brightness() == 40
            && loadedTile.crossingStops().equals(Set.of(2, 3)), "Tile colour, dimmer and stops survive reload");
        var single = new TrafficLightSchedule();
        var through = new TrafficLightScheduleEntryData();
        through.setPhaseId(1);
        through.enableOnlyColors(List.of(TrafficLightColor.GREEN));
        through.setDurationTicks(200);
        single.getEntries().add(through);
        single.convertToSequentialGreens();
        single.setTrigger(TrafficLightTrigger.ON_REQUEST);
        single.setTransitionLight(TrafficLightSchedule.TransitionLight.RED_YELLOW);
        single.setRedYellowSeconds(2);
        single.setManualController(true);
        single.getEntries().get(0).setManualRedTicks(200);
        var controller = new com.destan.trafficengine.block.entity.TrafficLightControllerBlockEntity(
                type, origin, signal.defaultBlockState()) {};
        controller.setSchedules(List.of(single));
        int start = controller.getCurrentTick();
        check(controller.isRunning() && !controller.isRequestRunning(), "Single ID runs before the first request");
        check(single.getSequentialCycleTicks() == 480, "10 s green, 10 s red and two 2 s transitions");
        for (int t = 0; t < 960; t++) {
            int at = t % 480;
            var phase = single.getSequentialPhaseAt(1, false, start + t);
            check(phase.colors().contains(TrafficLightColor.GREEN) == (at < 200)
                && phase.colors().contains(TrafficLightColor.RED) == (at >= 240)
                && phase.colors().contains(TrafficLightColor.YELLOW) == (at >= 200 && at < 240 || at >= 440)
                && phase.remainingTicks() == (at < 200 ? 200 : at < 240 ? 240 : at < 440 ? 440 : 480) - at,
                "Single ID vehicle color and countdown");
        }
        controller.setRunning(false);
        controller.setRunning(true);
        check(controller.getCurrentTick() == start, "Request controller resumes with the through green");

        var owner = controller.getClass().getSuperclass();
        var press = owner.getDeclaredMethod("queueRequest", long.class);
        var begin = owner.getDeclaredMethod("beginRequestIfDue", long.class);
        press.setAccessible(true);
        begin.setAccessible(true);
        for (var transition : TrafficLightSchedule.TransitionLight.values()) {
            var plan = new TrafficLightSchedule();
            plan.fromNbt(single.toNbt());
            plan.setTransitionLight(transition);
            plan.setRedYellowSeconds(3);
            controller.setSchedules(List.of(plan));
            check((boolean) press.invoke(controller, 1000L), "Request accepted");
            int cursor = controller.getCurrentTick();
            for (int elapsed = 0; elapsed < 100; elapsed++) {
                controller.setCurrentTick(cursor + elapsed);
                begin.invoke(controller, 1000L + elapsed);
                check(!controller.isRequestRunning() && plan.getSequentialPhaseAt(1, false, cursor + elapsed)
                    .colors().contains(TrafficLightColor.GREEN), "Keep green during the request delay");
            }
            controller.setCurrentTick(cursor + 100);
            begin.invoke(controller, 1100L);
            check(controller.isRequestRunning(), "Request joins the moving vehicle cycle");
            int yellow = controller.getCurrentTick();
            for (int t = 0; t < 60; t++) {
                var outgoing = plan.getSequentialPhaseAt(1, false, yellow + t);
                check(outgoing.colors().equals(List.of(TrafficLightColor.YELLOW))
                    && outgoing.remainingTicks() == 60 - t, "Full outgoing yellow before red");
            }
            check(plan.getSequentialPhaseAt(1, false, yellow + 60).colors().equals(List.of(TrafficLightColor.RED)),
                "Only red after outgoing yellow");
            int end = plan.getSequentialEndTick();
            var beforeGreen = plan.getSequentialPhaseAt(1, false, end - 1).colors();
            check(beforeGreen.contains(TrafficLightColor.YELLOW) == (transition != TrafficLightSchedule.TransitionLight.NONE)
                && beforeGreen.contains(TrafficLightColor.RED) == (transition != TrafficLightSchedule.TransitionLight.YELLOW)
                && plan.getSequentialPhaseAt(1, false, end).colors().equals(List.of(TrafficLightColor.GREEN)),
                "Configured transition into green");
            controller.setRunning(false);
            controller.setRunning(true);
        }

        var schedule = new TrafficLightSchedule();
        for (int id = 1; id <= 3; id++) {
            var entry = new TrafficLightScheduleEntryData();
            entry.setPhaseId(id);
            entry.enableOnlyColors(List.of(TrafficLightColor.GREEN));
            entry.setDurationTicks(100);
            schedule.getEntries().add(entry);
        }
        schedule.convertToSequentialGreens();
        int sideGreen = 0, crossingGreen = 0;
        for (int tick = 0; tick < schedule.getSequentialCycleTicks(); tick++) {
            var main = schedule.getSequentialPhaseAt(1, false, tick);
            var side = schedule.getSequentialPhaseAt(2, false, tick);
            var crossing = schedule.getSequentialCrossingPhaseAt(Set.of(1, 2), tick);
            if (side.colors().contains(TrafficLightColor.GREEN)) {
                sideGreen++;
                check(!main.colors().contains(TrafficLightColor.GREEN), "Independent turn interval");
            }
            if (crossing.colors().contains(TrafficLightColor.GREEN)) {
                crossingGreen++;
                check(schedule.getSequentialPhaseAt(1, true, tick).colors().contains(TrafficLightColor.GREEN)
                    && schedule.getSequentialPhaseAt(2, true, tick).colors().contains(TrafficLightColor.GREEN),
                    "Crossing group respects both stop IDs");
            }
        }
        check(sideGreen == 100 && crossingGreen > 0, "Complete controller cycle");
        System.out.println("PASS 2.8: " + count + " states, cached shapes, outlines, particles, twin arms and LED settings");
    }
}
