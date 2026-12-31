package com.destan.trafficengine.block.entity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import com.destan.trafficengine.block.entity.SyncedBlockEntity;
import com.destan.trafficengine.data.WorldLocation;
import com.destan.trafficengine.block.LedDeviceBlock;
import com.destan.trafficengine.block.TrafficLightBlock;
import com.destan.trafficengine.block.data.TrafficLightColor;
import com.destan.trafficengine.block.data.TrafficLightControlType;
import com.destan.trafficengine.block.data.TrafficLightIcon;
import com.destan.trafficengine.block.data.TrafficLightTrigger;
import com.destan.trafficengine.data.TrafficLightScheduleEntryData;
import com.destan.trafficengine.data.TrafficLightSchedule;
import com.destan.trafficengine.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class TrafficLightControllerBlockEntity extends SyncedBlockEntity {

    private static final TrafficLightSchedule EMPTY_SCHEDULE = new TrafficLightSchedule();
    private static final int MAX_PHASES_PER_TICK = 2 * TrafficLightSchedule.MAX_PHASE_ID;

    private static final String NBT_TRAFFIC_LIGHT_LOCATIONS = "LinkedTrafficLights";
    private static final String NBT_TICKS = "ticks";
    private static final String NBT_TOTAL_TICKS = "totalTicks";
    private static final String NBT_POWERED = "powered";
    private static final String NBT_SCHEDULES = "schedules";
    private static final String NBT_PENDING_SCHEDULES = "pendingSchedules";
    private static final String NBT_RUNNING = "running";

    // Properties
    private List<TrafficLightSchedule> schedules = new ArrayList<>();
    private List<TrafficLightSchedule> pendingSchedules = new ArrayList<>();
    private int ticks = 0;
    private boolean pedestrianGreen;

    public boolean pedestrianGreen() {
        return isRequestRunning() && pedestrianGreen;
    }
    private long totalTicks = 0;
    private boolean running = true;
    private long requestAt;
    // In request mode running tracks the crossing, independently of the controller switch.
    private boolean requestDisabled;
    private int vehicleCycle;
    private int requestBoundary;
    private int throughGreenStart;
    private boolean powered = false;
    private Long2ObjectOpenHashMap<TrafficLightSchedule.PhaseState> phasesThisTick;
    private Map<Set<Integer>, TrafficLightSchedule.PhaseState> crossingsThisTick;
    private static final List<TrafficLightColor> IDLE_GREEN = List.of(TrafficLightColor.GREEN);
    private static final List<TrafficLightColor> IDLE_RED = List.of(TrafficLightColor.RED);
    private List<WorldLocation> trafficLightLocations = new ArrayList<>();

    // Server thread only. Index loaded controllers by linked position, without retaining worlds.
    private static final java.util.Map<Level, java.util.Map<BlockPos, BlockPos>> LINKS = new java.util.WeakHashMap<>();

    private void indexLink(WorldLocation location, boolean add) {
        if (level == null || level.isClientSide || location.signalFace != 0) return;
        if (add) LINKS.computeIfAbsent(level, key -> new java.util.HashMap<>())
            .put(location.getLocationBlockPos(), worldPosition);
        else {
            var map = LINKS.get(level);
            if (map != null) map.remove(location.getLocationBlockPos(), worldPosition);
        }
    }

    private void indexLinks(boolean add) {
        if (level == null || level.isClientSide) return;
        for (WorldLocation loc : trafficLightLocations) indexLink(loc, add);
    }

    @Override public void setLevel(Level world) {
        super.setLevel(world);
        indexLinks(true);
    }

    @Override public void setRemoved() {
        indexLinks(false);
        super.setRemoved();
    }

    @Override public void clearRemoved() {
        super.clearRemoved();
        indexLinks(true);
    }

    public static void extendLink(Level level, net.minecraft.world.entity.player.Player player,
                                  BlockPos source, BlockPos placed) {
        var map = LINKS.get(level);
        if (map == null || player == null) return;
        BlockPos pos = map.get(source);
        if (pos != null && level.isLoaded(pos) && level.mayInteract(player, pos)
                && level.getBlockEntity(pos) instanceof TrafficLightControllerBlockEntity controller)
            controller.addTrafficLightLocation(new WorldLocation(placed, level));
    }

    protected TrafficLightControllerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public TrafficLightControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TRAFFIC_LIGHT_CONTROLLER_BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    public void loadAdditional(CompoundTag compound, HolderLookup.Provider provider) {
        super.loadAdditional(compound, provider);

        this.ticks = compound.getInt(NBT_TICKS);
        this.running = compound.getBoolean(NBT_RUNNING);
        requestAt = compound.getLong("requestAt");
        requestDisabled = compound.getBoolean("requestDisabled");
        this.totalTicks = compound.getLong(NBT_TOTAL_TICKS);
        this.powered = compound.getBoolean(NBT_POWERED);

        ListTag listTag = compound.getList(NBT_SCHEDULES, Tag.TAG_COMPOUND);
        schedules.clear();
        for (int i = 0; i < listTag.size(); i++) {
            TrafficLightSchedule data = new TrafficLightSchedule();
            data.fromNbt(listTag.getCompound(i));
            schedules.add(data);
        }

        refreshRequestCycle();
        ListTag pendingList = compound.getList(NBT_PENDING_SCHEDULES, Tag.TAG_COMPOUND);
        pendingSchedules.clear();
        for (int i = 0; i < pendingList.size(); i++) {
            TrafficLightSchedule data = new TrafficLightSchedule();
            data.fromNbt(pendingList.getCompound(i));
            pendingSchedules.add(data);
        }

        ListTag trafficLightsList = compound.getList(NBT_TRAFFIC_LIGHT_LOCATIONS, Tag.TAG_COMPOUND);
        indexLinks(false);
        trafficLightLocations.clear();
        for (int i = 0; i < trafficLightsList.size(); i++) {
            WorldLocation loc = WorldLocation.loadFromNbt(trafficLightsList.getCompound(i));
            trafficLightLocations.add(loc);
            indexLink(loc, true);
        }

    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider)
    {       
        ListTag listTag = new ListTag();
        for (TrafficLightSchedule data : schedules) {
            listTag.add(data.toNbt());
        }

        ListTag pendingList = new ListTag();
        for (TrafficLightSchedule data : pendingSchedules) {
            pendingList.add(data.toNbt());
        }

        ListTag trafficLightsList = new ListTag();
        for (WorldLocation loc : trafficLightLocations) {
            trafficLightsList.add(loc.toNbt());
        }

        tag.putInt(NBT_TICKS, ticks);
        tag.putLong(NBT_TOTAL_TICKS, totalTicks);
        tag.putBoolean(NBT_POWERED, powered);
        tag.putBoolean(NBT_RUNNING, running);
        if (requestAt != 0) tag.putLong("requestAt", requestAt);
        if (requestDisabled) tag.putBoolean("requestDisabled", true);
        tag.put(NBT_SCHEDULES, listTag);
        tag.put(NBT_PENDING_SCHEDULES, pendingList);
        //tag.put("modes", modesTag);
        tag.put(NBT_TRAFFIC_LIGHT_LOCATIONS, trafficLightsList);
        super.saveAdditional(tag, provider);
    }

    private void instanceTick(Level level, BlockPos pos, BlockState state) {
        if (level.isClientSide) {
            return;
        }

        if (requestAt != 0) beginRequestIfDue(level.getGameTime());

        // A chunk may be loaded before its block entity is available after joining a world.
        // Only unlink when the actual block is gone, not while its entity is still loading.
        boolean removedInvalidLinks = trafficLightLocations.removeIf(a -> {
            BlockPos linkedPos = a.getLocationBlockPos();
            if (!level.isLoaded(linkedPos)) return false;
            var linkedBlock = level.getBlockState(linkedPos).getBlock();
            if (linkedBlock instanceof TrafficLightBlock || linkedBlock instanceof LedDeviceBlock
                    || linkedBlock instanceof com.destan.trafficengine.block.LedCurvedPoleBlock) return false;
            indexLink(a, false);
            return true;
        });
        if (removedInvalidLinks) setChanged();
        boolean enabled = isRunning();
        trafficLightLocations.forEach(a -> {
            if (level.isLoaded(a.getLocationBlockPos())
                    && com.destan.trafficengine.util.SignalFaces.get(level,a) instanceof LedDeviceBlockEntity led) {
                led.setControllerEnabled(enabled);
            }
        });

        TrafficLightSchedule schedule = schedules.isEmpty() ? EMPTY_SCHEDULE : schedules.get(0);
        boolean cycleBoundary = false;
        if (running && totalTicks > 0
                && !(schedule.isSequentialGreens() && schedule.getTrigger() == TrafficLightTrigger.ON_REQUEST)) {
            if (schedule.hasPhaseTimings()) {
                int cycle = schedule.isSequentialGreens() ? schedule.getSequentialCycleTicks() : schedule.getLongestCycleTicks();
                cycleBoundary = cycle > 0 && Math.floorMod(ticks, cycle) == 0;
            } else {
                cycleBoundary = ticks == 0;
            }
        }
        if (cycleBoundary) {
            if (!pendingSchedules.isEmpty()) {
                activatePendingSchedules();
                schedule = schedules.get(0);
                ticks = 0;
                totalTicks = 0;
                notifyUpdate();
            }
            for (WorldLocation location : trafficLightLocations) {
                if (level.isLoaded(location.getLocationBlockPos())
                        && com.destan.trafficengine.util.SignalFaces.get(level,location) instanceof TrafficLightBlockEntity light
                        && light.getControlType() == TrafficLightControlType.REMOTE) {
                    light.applyPendingPhaseId();
                }
            }
        }

        boolean vehiclesOnly = enabled && !running && vehicleCycle > 0;
        if ((running || vehiclesOnly) && schedule.hasPhaseTimings()) {
            boolean sequential = schedule.isSequentialGreens();
            pedestrianGreen = false;
            for (WorldLocation location : trafficLightLocations) {
                if (!level.isLoaded(location.getLocationBlockPos())) continue;
                if (com.destan.trafficengine.util.SignalFaces.get(level,location) instanceof TrafficLightBlockEntity light
                    && light.getControlType() == TrafficLightControlType.REMOTE) {
                    int id = light.getPhaseId();
                    boolean crossing = light.getIcon() == TrafficLightIcon.PEDESTRIAN
                        || light.getIcon() == TrafficLightIcon.BIKE;
                    if (light.secondaryId() != 0) {
                        var side = phaseAt(schedule, light.secondaryId(), false);
                        if (side == null) light.applySecondary(List.of(), 0);
                        else {
                            boolean blink = schedule.isBlinkAtEnd() && side.durationTicks() >= 80
                                && side.colors().size() == 1 && side.colors().contains(TrafficLightColor.GREEN);
                            light.applySecondary(side.colors(), blink ? level.getGameTime() + side.remainingTicks() : 0);
                        }
                    }
                    if (vehiclesOnly && crossing) {
                        light.clearScheduleTiming();
                        if (light.getEnabledColors().size() != 1 || !light.getEnabledColors().contains(TrafficLightColor.RED))
                            light.enableOnlyColors(IDLE_RED);
                        continue;
                    }
                    if (crossing && sequential && !light.crossingStops().isEmpty()) {
                        TrafficLightSchedule.PhaseState combined = crossingAt(schedule, light.crossingStops());
                        if (combined != null) {
                            light.applyTimedPhase(combined.colors(), combined.durationTicks(), combined.remainingTicks(),
                                combined.remainingTicks() > 0, false);
                        } else light.clearScheduledPhase();
                        if (light.getIcon() == TrafficLightIcon.PEDESTRIAN && combined != null
                                && combined.colors().contains(TrafficLightColor.GREEN)) pedestrianGreen = true;
                        continue;
                    }
                    TrafficLightSchedule.PhaseState phase = phaseAt(schedule, id, crossing);
                    if (phase != null) {
                        if (light.getIcon() == TrafficLightIcon.PEDESTRIAN
                                && phase.colors().contains(TrafficLightColor.GREEN)) pedestrianGreen = true;
                        light.applyTimedPhase(phase.colors(), phase.durationTicks(), phase.remainingTicks(),
                            phase.remainingTicks() > 0, schedule.isBlinkAtEnd());
                    } else light.clearScheduledPhase();
                }
            }
            if (phasesThisTick != null) phasesThisTick.clear();
            if (crossingsThisTick != null) crossingsThisTick.clear();
            ticks++;
            totalTicks++;
            // The phase cursor must be written with the chunk on world exit/reload.
            // setChanged() does not broadcast a block-entity packet every tick.
            setChanged();
            if (vehiclesOnly) {
                if (ticks >= vehicleCycle) ticks = 0;
            } else if (!schedule.isLoop() && ticks >= (schedule.isSequentialGreens() ? schedule.getSequentialEndTick() : schedule.getLongestCycleTicks())) {
                if (schedule.getTrigger() == TrafficLightTrigger.ON_REQUEST) {
                    activatePendingSchedules();
                    for (WorldLocation location : trafficLightLocations)
                        if (level.isLoaded(location.getLocationBlockPos())
                                && com.destan.trafficengine.util.SignalFaces.get(level,location) instanceof TrafficLightBlockEntity light
                                && light.getControlType() == TrafficLightControlType.REMOTE) light.applyPendingPhaseId();
                }
                finishSequence(level);
            }
        } else if (!running) {
            if (enabled && schedule.getTrigger() == TrafficLightTrigger.ON_REQUEST) {
                applyRequestIdle(level);
                if (schedule.isSequentialGreens()) return;
            }
            for (WorldLocation location : trafficLightLocations) {
                if (level.isLoaded(location.getLocationBlockPos())
                    && com.destan.trafficengine.util.SignalFaces.get(level,location) instanceof TrafficLightBlockEntity light
                    && light.getControlType() == TrafficLightControlType.REMOTE) light.pauseTimedPhase();
            }
        } else {
            for (WorldLocation location : trafficLightLocations) {
                if (level.isLoaded(location.getLocationBlockPos())
                    && com.destan.trafficengine.util.SignalFaces.get(level,location) instanceof TrafficLightBlockEntity light
                    && light.getControlType() == TrafficLightControlType.REMOTE) light.clearScheduleTiming();
            }
            List<TrafficLightScheduleEntryData> stateData = schedule.shouldChange(ticks);

            if (stateData == null) {
                ticks = 0;
                setChanged();
                if (!schedule.isLoop()) finishSequence(level);
                return;
            } else if (stateData.size() > 0) {
                for (TrafficLightScheduleEntryData entry : stateData) {
                    Collection<TrafficLightColor> colors = entry.getEnabledColors();
                    int phaseId = entry.getPhaseId();

                    for (WorldLocation location : trafficLightLocations) {
                        if (com.destan.trafficengine.util.SignalFaces.get(level, location) instanceof TrafficLightBlockEntity light
                                && light.getControlType() == TrafficLightControlType.REMOTE) {
                            if (light.getPhaseId() == phaseId) {
                                light.enableOnlyColors(colors);
                                if (light.getIcon() == TrafficLightIcon.PEDESTRIAN)
                                    pedestrianGreen = colors.contains(TrafficLightColor.GREEN);
                            }
                            if (light.secondaryId() != 0 && light.secondaryId() == phaseId) light.applySecondary(colors, 0);
                        }
                    }
                }                    
            }
            ticks++;
            totalTicks++;
            setChanged();
        }

        if (isPowered() && !level.hasNeighborSignal(pos)) {                
            this.setPowered(false);
        }
    }

    private TrafficLightSchedule.PhaseState phaseAt(TrafficLightSchedule schedule, int id, boolean crossing) {
        if (phasesThisTick == null) phasesThisTick = new Long2ObjectOpenHashMap<>();
        boolean sequential = schedule.isSequentialGreens();
        long key = ((long) id << 1) | (sequential && crossing ? 1 : 0);
        TrafficLightSchedule.PhaseState phase = phasesThisTick.get(key);
        if (phase == null && !phasesThisTick.containsKey(key)) {
            phase = sequential ? schedule.getSequentialPhaseAt(id, crossing, ticks) : schedule.getPhaseAt(id, ticks);
            if (phasesThisTick.size() < MAX_PHASES_PER_TICK) phasesThisTick.put(key, phase);
        }
        return phase;
    }

    // A row of crossing tiles and its pedestrian head share the same stop group.
    private TrafficLightSchedule.PhaseState crossingAt(TrafficLightSchedule schedule, Set<Integer> stops) {
        if (crossingsThisTick == null) crossingsThisTick = new Object2ObjectOpenHashMap<>();
        var phase = crossingsThisTick.get(stops);
        if (phase == null) {
            phase = schedule.getSequentialCrossingPhaseAt(stops, ticks);
            if (crossingsThisTick.size() < MAX_PHASES_PER_TICK) crossingsThisTick.put(stops, phase);
        }
        return phase;
    }

    public static void tick(Level level, BlockPos pos, BlockState state, TrafficLightControllerBlockEntity blockEntity) {
        blockEntity.instanceTick(level, pos, state);
    }


    /* GETTERS AND SETTERS */
   
    public List<TrafficLightSchedule> getSchedules() {
        return this.schedules;
    }

    public TrafficLightSchedule getFirstOrMainSchedule() {
        if (this.schedules.size() > 0) {
            return this.schedules.get(0);
        }

        return new TrafficLightSchedule();
    }

    public TrafficLightSchedule getScheduleForEditing() {
        return pendingSchedules.isEmpty() ? getFirstOrMainSchedule() : pendingSchedules.get(0);
    }

    public void setFirstOrMainSchedule(TrafficLightSchedule schedule) {
        pendingSchedules.clear();
        if (this.schedules.size() > 0)
            this.schedules.remove(0);

        this.schedules.add(0, schedule);
        refreshRequestCycle();
        this.ticks = initialTick();
        this.totalTicks = 0;
        notifyUpdate();
    }

    private void activatePendingSchedules() {
        if (pendingSchedules.isEmpty()) return;
        schedules.clear();
        schedules.addAll(pendingSchedules);
        refreshRequestCycle();
        pendingSchedules.clear();
    }

    public void setSchedules(List<TrafficLightSchedule> schedules) {
        List<TrafficLightSchedule> updated = new ArrayList<>(schedules);
        if (sameSchedules(this.schedules, updated)) {
            if (!pendingSchedules.isEmpty()) {
                pendingSchedules.clear();
                notifyUpdate();
            }
            return;
        }
        if (sameSchedules(pendingSchedules, updated)) return;

        TrafficLightSchedule active = getFirstOrMainSchedule();
        boolean triggerChanged = active.getTrigger() != (updated.isEmpty() ? TrafficLightTrigger.NONE : updated.get(0).getTrigger());
        int cycle = active.isSequentialGreens() ? active.getSequentialCycleTicks()
            : active.hasPhaseTimings() ? active.getLongestCycleTicks() : active.getTotalDurationTicks();
        if (!triggerChanged && running && cycle > 0) {
            pendingSchedules.clear();
            pendingSchedules.addAll(updated);
            notifyUpdate();
            return;
        }
        pendingSchedules.clear();
        this.schedules.clear();
        this.schedules.addAll(updated);
        refreshRequestCycle();
        if (triggerChanged) {
            requestDisabled = false;
            requestAt = 0;
            this.running = getFirstOrMainSchedule().getTrigger() == TrafficLightTrigger.NONE;
        }
        ticks = initialTick();
        totalTicks = 0;
        notifyUpdate();
    }

    // Vehicle timing continues between requests, even with just one phase ID.
    private void refreshRequestCycle() {
        vehicleCycle = 0;
        if (!onRequest()) return;
        TrafficLightSchedule schedule = schedules.get(0);
        if (!schedule.isSequentialGreens() || !schedule.hasPhaseTimings()) return;
        vehicleCycle = schedule.getSequentialCycleTicks();
        if (vehicleCycle <= 0) return;
        requestBoundary = Math.floorMod(schedule.getSequentialStartTick(), vehicleCycle);
        throughGreenStart = Math.floorMod(schedule.getSequentialEndTick(), vehicleCycle);
        if (!running) ticks = Math.floorMod(ticks, vehicleCycle);
    }

    private int initialTick() {
        return !running && vehicleCycle > 0 ? throughGreenStart : 0;
    }

    private void finishSequence(Level level) {
        if (!onRequest()) {
            setRunning(false);
            return;
        }
        running = false;
        pedestrianGreen = false;
        totalTicks = 0;
        ticks = initialTick();
        if (vehicleCycle == 0) applyRequestIdle(level);
        notifyUpdate();
    }

    private void applyRequestIdle(Level level) {
        TrafficLightSchedule schedule = getFirstOrMainSchedule();
        if (!schedule.isSequentialGreens() || schedule.getEntries().isEmpty()) return;
        TrafficLightScheduleEntryData through = null;
        for (TrafficLightScheduleEntryData entry : schedule.getEntries()) {
            if (entry.getDurationTicks() > 0) {
                through = entry;
                break;
            }
        }
        if (through == null) return;
        int throughId = through.getPhaseId();
        for (WorldLocation location : trafficLightLocations) {
            if (!level.isLoaded(location.getLocationBlockPos())) continue;
            if (com.destan.trafficengine.util.SignalFaces.get(level,location) instanceof TrafficLightBlockEntity light
                    && light.getControlType() == TrafficLightControlType.REMOTE) {
                boolean crossing = light.getIcon() == TrafficLightIcon.PEDESTRIAN || light.getIcon() == TrafficLightIcon.BIKE;
                if (light.secondaryId() != 0) {
                    light.applySecondary(light.secondaryId() == throughId ? IDLE_GREEN : IDLE_RED, 0);
                }
                var colors = !crossing && light.getPhaseId() == throughId ? IDLE_GREEN : IDLE_RED;
                light.clearScheduleTiming();
                if (light.getEnabledColors().size()!=colors.size() || !light.getEnabledColors().containsAll(colors)) light.enableOnlyColors(colors);
            }
        }
    }

    private static boolean sameSchedules(List<TrafficLightSchedule> left, List<TrafficLightSchedule> right) {
        if (left.size() != right.size()) return false;
        for (int i = 0; i < left.size(); i++) {
            if (!left.get(i).toNbt().equals(right.get(i).toNbt())) return false;
        }
        return true;
    }

    public int getCurrentTick() {
        return ticks;
    }

    public void setCurrentTick(int t) {
        this.ticks = t;
        notifyUpdate();
    }

    private boolean onRequest() {
        return !schedules.isEmpty() && schedules.get(0).getTrigger() == TrafficLightTrigger.ON_REQUEST;
    }

    public boolean isRunning() {
        return onRequest() ? !requestDisabled : running;
    }

    public void setRunning(boolean b) {
        if (onRequest()) {
            if (b == !requestDisabled) return;
            requestDisabled = !b;
            requestAt = 0;
            running = false;
            pedestrianGreen = false;
            ticks = initialTick();
            totalTicks = 0;
            notifyUpdate();
            return;
        }
        requestAt = 0;
        this.running = b;
        if (!b) {
            if (!pendingSchedules.isEmpty()) {
                activatePendingSchedules();
                ticks = 0;
                totalTicks = 0;
            }
            if (level != null) {
                for (WorldLocation location : trafficLightLocations) {
                    if (level.isLoaded(location.getLocationBlockPos())
                            && com.destan.trafficengine.util.SignalFaces.get(level,location) instanceof TrafficLightBlockEntity light) {
                        light.applyPendingPhaseId();
                    }
                }
            }
        }
        notifyUpdate();
    }

    public void startSchedule(boolean forceRestart) {
        requestAt = 0;
        if (forceRestart || !this.isFirstIteration()) {
            activatePendingSchedules();
            this.totalTicks = 0;
            TrafficLightSchedule schedule = getFirstOrMainSchedule();
            this.ticks = schedule.isSequentialGreens() ? schedule.getSequentialStartTick() : 0;
            this.running = true;
            notifyUpdate();
        }
    }

    public void stopSchedule() {
        requestAt = 0;
        this.running = false;
        this.totalTicks = 0;
        this.ticks = 0;
        notifyUpdate();
    }

    public boolean isRequestRunning() {
        return running && onRequest();
    }

    long requestStartTime() {
        return requestAt;
    }

    // Join the vehicle cycle on its first outgoing yellow tick. Keep the configured
    // transitions and countdown intact through the return to green.
    private void beginRequestIfDue(long now) {
        if (now < requestAt || (vehicleCycle > 0 && ticks != requestBoundary)) return;
        requestAt = 0;
        if (running || requestDisabled || !canRequest()) {
            setChanged();
            return;
        }
        pedestrianGreen = false;
        if (vehicleCycle == 0) {
            startSchedule(false);
            return;
        }
        totalTicks = 0;
        running = true;
        notifyUpdate();
    }

    public boolean requestSchedule() {
        return level != null && !level.isClientSide && queueRequest(level.getGameTime());
    }

    private boolean queueRequest(long now) {
        if (requestDisabled || !canRequest()) return false;
        // Buttons sharing this signal keep the first deadline.
        if (!running && requestAt == 0) {
            int delay = TrafficLightRequestButtonBlockEntity.REQUEST_DELAY;
            requestAt = now + delay;
            // A lone direction can count down to yellow without skipping any other direction.
            if (vehicleCycle > 0 && schedules.get(0).getEntries().size() == 1
                    && requestBoundary - throughGreenStart >= delay
                    && ticks >= throughGreenStart && ticks < requestBoundary) {
                ticks = requestBoundary - delay;
            }
            setChanged();
        }
        return true;
    }

    private boolean canRequest() {
        TrafficLightSchedule schedule = getFirstOrMainSchedule();
        if (schedule.getTrigger() != TrafficLightTrigger.ON_REQUEST) return false;
        int duration = schedule.isSequentialGreens() ? schedule.getSequentialEndTick() - schedule.getSequentialStartTick()
                : schedule.hasPhaseTimings() ? schedule.getLongestCycleTicks() : schedule.getTotalDurationTicks();
        return duration > 0;
    }


    public boolean isFirstIteration() {
        if (!running) return false;
        TrafficLightSchedule schedule = getFirstOrMainSchedule();
        if (schedule.hasPhaseTimings()) {
            int cycle = schedule.isSequentialGreens()
                ? schedule.getSequentialEndTick() - schedule.getSequentialStartTick() : schedule.getLongestCycleTicks();
            return totalTicks < cycle;
        }
        return this.totalTicks == this.ticks;
    }

    public void setPowered(boolean b) {
        this.powered = b;
        notifyUpdate();
    }

    public boolean isPowered() {
        return this.powered;
    }

    public List<WorldLocation> getTrafficLightLocations() {
        return trafficLightLocations;
    }

    public void updatePoleLinks(Set<WorldLocation> poles, boolean remove) {
        if (remove) {
            if (trafficLightLocations.removeIf(poles::contains)) {
                for (WorldLocation loc : poles) indexLink(loc, false);
                notifyUpdate();
            }
        } else {
            poles.removeAll(trafficLightLocations);
            if (trafficLightLocations.addAll(poles)) {
                for (WorldLocation loc : poles) indexLink(loc, true);
                notifyUpdate();
            }
        }
    }

    public void addTrafficLightLocation(WorldLocation loc) {
        if (!trafficLightLocations.contains(loc)) {
            trafficLightLocations.add(loc);
            indexLink(loc, true);
            notifyUpdate();
        }
    }

    public void removeTrafficLightLocation(WorldLocation loc) {
        trafficLightLocations.removeIf(x -> x.equals(loc));
        indexLink(loc, false);
        notifyUpdate();
    }
}
