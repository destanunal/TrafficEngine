package com.destan.trafficengine.block;

import com.destan.trafficengine.block.data.TrafficLightControlType;
import com.destan.trafficengine.block.data.TrafficLightModel;
import com.destan.trafficengine.block.entity.TrafficLightBlockEntity;
import com.destan.trafficengine.block.entity.TrafficLightControllerBlockEntity;
import com.destan.trafficengine.data.WorldLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/** Traverse physical LED connections on edits only. Never load a neighbouring chunk. */
public final class LedPoleNetwork {
    private static final int MAX_CELLS = 512;
    private static final Direction[] SIDES = Direction.values();

    private LedPoleNetwork() {}

    public static boolean isPole(BlockState state) {
        return state.getBlock() instanceof SignalLedBlock.Pole || state.getBlock() instanceof LedCurvedPoleBlock;
    }

    /** Prefer the clicked connector, then other immediate neighbours of the same kind. */
    public static void inherit(net.minecraft.world.item.context.BlockPlaceContext context) {
        Level level = context.getLevel();
        if (level.isClientSide) return;
        BlockPos pos = context.getClickedPos();
        if (!(level.getBlockEntity(pos) instanceof TrafficLightBlockEntity target)) return;
        BlockState placed = target.getBlockState();
        boolean ground = placed.getBlock() instanceof SignalLedBlock module && module.isGround();
        Direction preferred = context.getClickedFace().getOpposite();
        TrafficLightBlockEntity source = neighbour(level, pos, preferred, ground, target);
        for (Direction side : SIDES) {
            if (source != null) break;
            if (side != preferred) source = neighbour(level, pos, side, ground, target);
        }
        if (source == null && placed.getBlock() instanceof LedCurvedPoleBlock arm) {
            Direction facing = placed.getValue(CurvedTrafficPoleBlock.FACING);
            for (int i = 5; i < arm.cellCount() && source == null; i += 4) {
                BlockPos end = CurvedTrafficPoleBlock.partPos(pos, facing, i);
                source = neighbour(level, end, i == 5 ? facing : facing.getOpposite(), false, target);
            }
        }
        if (source == null) {
            if (placed.getBlock() instanceof LedCurvedPoleBlock)
                target.enableOnlyColors(java.util.List.of(com.destan.trafficengine.block.data.TrafficLightColor.RED));
            return;
        }
        BlockState from = source.getBlockState();
        boolean wide = from.getBlock() instanceof LedCurvedPoleBlock ? source.wideStrip()
            : (from.getValue(TrafficLightBlock.MODEL).ordinal() & 1) != 0;
        BlockState updated = placed.setValue(SignalLedBlock.LOCAL_SCHEDULE,
            source.getControlType() == TrafficLightControlType.OWN_SCHEDULE);
        if (ground) {
            updated = updated.setValue(TrafficLightBlock.MODEL, from.getValue(TrafficLightBlock.MODEL))
                .setValue(TrafficLightBlock.FACING, from.getValue(TrafficLightBlock.FACING));
        } else if (placed.getBlock() instanceof SignalLedBlock.Pole) {
            updated = updated.setValue(TrafficLightBlock.MODEL, poleModel(placed, wide));
        }
        if (updated.getBlock() instanceof SignalLedBlock module)
            updated = module.refreshConnections(updated, level, pos);
        if (updated != placed) level.setBlockAndUpdate(pos, updated);
        target.inheritLed(source, !ground && wide);
        TrafficLightControllerBlockEntity.extendLink(level, context.getPlayer(), source.getBlockPos(), pos);
    }

    private static TrafficLightModel poleModel(BlockState state, boolean wide) {
        return SignalLedBlock.isUpright(state)
            ? (wide ? TrafficLightModel.TWO_LIGHTS : TrafficLightModel.ONE_LIGHT)
            : (wide ? TrafficLightModel.FOUR_LIGHTS : TrafficLightModel.THREE_LIGHTS);
    }

    private static TrafficLightBlockEntity neighbour(Level level, BlockPos pos, Direction side,
                                                       boolean ground, TrafficLightBlockEntity target) {
        if (ground && side.getAxis().isVertical()) return null;
        BlockPos next = pos.relative(side);
        if (!level.isLoaded(next)) return null;
        BlockState state = level.getBlockState(next);
        if (!ground && side.getAxis().isVertical() && SignalLedBlock.carriesLamp(state)) {
            next = next.relative(side);
            if (!level.isLoaded(next)) return null;
            state = level.getBlockState(next);
        }
        if (ground ? !(state.getBlock() instanceof SignalLedBlock m && m.isGround()) : !isPole(state)) return null;
        if (state.getBlock() instanceof LedCurvedPoleBlock) {
            next = CurvedTrafficPoleBlock.masterPos(next, state);
            if (!level.isLoaded(next)) return null;
        }
        return level.getBlockEntity(next) instanceof TrafficLightBlockEntity light && light != target ? light : null;
    }

    private static void visit(Level level, Player player, BlockPos start, Consumer<TrafficLightBlockEntity> action) {
        if (!isPole(level.getBlockState(start))) return;
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty()) {
            BlockPos pos = queue.remove();
            BlockState state = level.getBlockState(pos);
            if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, Direction.UP, player.getMainHandItem())) continue;
            if (level.getBlockEntity(pos) instanceof TrafficLightBlockEntity light) action.accept(light);
            for (Direction dir : SIDES) {
                if (seen.size() >= MAX_CELLS) break;
                BlockPos next = pos.relative(dir);
                if (!level.isLoaded(next)) continue;
                BlockState neighbour = level.getBlockState(next);
                if (dir.getAxis().isVertical() && SignalLedBlock.carriesLamp(neighbour)) {
                    next = next.relative(dir);
                    if (!level.isLoaded(next)) continue;
                    neighbour = level.getBlockState(next);
                }
                if (!isPole(neighbour)) continue;
                if (state.getBlock() instanceof LedCurvedPoleBlock && neighbour.getBlock() instanceof LedCurvedPoleBlock
                        && !CurvedTrafficPoleBlock.masterPos(pos, state).equals(CurvedTrafficPoleBlock.masterPos(next, neighbour)))
                    continue;
                if (seen.add(next)) queue.add(next);
            }
        }
    }

    public static void synchronize(Level level, Player player, TrafficLightBlockEntity source) {
        BlockState state = source.getBlockState();
        if (!isPole(state)) return;
        boolean wide = state.getBlock() instanceof LedCurvedPoleBlock ? source.wideStrip()
            : (state.getValue(TrafficLightBlock.MODEL).ordinal() & 1) != 0;
        var stops = source.getAdditionalPedestrianStopIds();
        visit(level, player, source.getBlockPos(), light -> {
            if (light == source) return;
            BlockState current = light.getBlockState();
            if (current.getBlock() instanceof LedCurvedPoleBlock) light.setWideStrip(wide);
            else {
                TrafficLightModel model = poleModel(current, wide);
                if (current.getValue(TrafficLightBlock.MODEL) != model)
                    level.setBlockAndUpdate(light.getBlockPos(), current.setValue(TrafficLightBlock.MODEL, model));
            }
            light.setLedSettings(source.getLedSettings());
            if (light.getIcon() != source.getIcon()) light.setIcon(source.getIcon());
            if (light.getControlType() != source.getControlType()) light.setControlType(source.getControlType());
            if (light.getPhaseIdForEditing() != source.getPhaseIdForEditing()) light.queuePhaseId(source.getPhaseIdForEditing());
            if (!light.getAdditionalPedestrianStopIds().equals(stops)) light.setAdditionalPedestrianStopIds(stops);
            if (source.getControlType() == TrafficLightControlType.STATIC)
                light.enableOnlyColors(source.getEnabledColors());
            if (source.getControlType() == TrafficLightControlType.OWN_SCHEDULE)
                light.setSchedule(source.getScheduleForEditing());
            if (light.isRunning() != source.isRunning()) light.setRunning(source.isRunning());
        });
    }

    public static void link(Level level, Player player, BlockPos pos, TrafficLightControllerBlockEntity controller, boolean remove) {
        Set<WorldLocation> group = new HashSet<>();
        var dimension = level.dimension().location();
        visit(level, player, pos, light -> {
            BlockPos p = light.getBlockPos();
            group.add(new WorldLocation(p.getX(), p.getY(), p.getZ(), dimension));
        });
        controller.updatePoleLinks(group, remove);
    }
}
