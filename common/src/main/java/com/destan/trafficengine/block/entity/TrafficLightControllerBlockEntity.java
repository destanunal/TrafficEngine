package com.destan.trafficengine.block.entity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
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
    private long totalTicks = 0;
    private boolean running = true;
    private boolean powered = false;
    private Long2ObjectOpenHashMap<TrafficLightSchedule.PhaseState> phasesThisTick;
    private List<WorldLocation> trafficLightLocations = new ArrayList<>();

    protected TrafficLightControllerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public TrafficLightControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TRAFFIC_LIGHT_CONTROLLER_BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    public void load(CompoundTag compound) {
        super.load(compound);

        this.ticks = compound.getInt(NBT_TICKS);
        this.running = compound.getBoolean(NBT_RUNNING);
        this.totalTicks = compound.getLong(NBT_TOTAL_TICKS);
        this.powered = compound.getBoolean(NBT_POWERED);

        ListTag listTag = compound.getList(NBT_SCHEDULES, Tag.TAG_COMPOUND);
        schedules.clear();
        for (int i = 0; i < listTag.size(); i++) {
            TrafficLightSchedule data = new TrafficLightSchedule();
            data.fromNbt(listTag.getCompound(i));
            schedules.add(data);
        }

        ListTag pendingList = compound.getList(NBT_PENDING_SCHEDULES, Tag.TAG_COMPOUND);
        pendingSchedules.clear();
        for (int i = 0; i < pendingList.size(); i++) {
            TrafficLightSchedule data = new TrafficLightSchedule();
            data.fromNbt(pendingList.getCompound(i));
            pendingSchedules.add(data);
        }

        ListTag trafficLightsList = compound.getList(NBT_TRAFFIC_LIGHT_LOCATIONS, Tag.TAG_COMPOUND);
        trafficLightLocations.clear();
        for (int i = 0; i < trafficLightsList.size(); i++) {
            WorldLocation loc = WorldLocation.loadFromNbt(trafficLightsList.getCompound(i));
            trafficLightLocations.add(loc);
        }

    }

    @Override
    protected void saveAdditional(CompoundTag tag)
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
        tag.put(NBT_SCHEDULES, listTag);
        tag.put(NBT_PENDING_SCHEDULES, pendingList);
        //tag.put("modes", modesTag);
        tag.put(NBT_TRAFFIC_LIGHT_LOCATIONS, trafficLightsList);
        super.saveAdditional(tag);
    }

    private void instanceTick(Level level, BlockPos pos, BlockState state) {
        if (level.isClientSide) {
            return;
        }

        // A chunk may be loaded before its block entity is available after joining a world.
        // Only unlink when the actual block is gone, not while its entity is still loading.
        boolean removedInvalidLinks = trafficLightLocations.removeIf(a -> {
            BlockPos linkedPos = a.getLocationBlockPos();
            if (!level.isLoaded(linkedPos)) return false;
            var linkedBlock = level.getBlockState(linkedPos).getBlock();
            return !(linkedBlock instanceof TrafficLightBlock) && !(linkedBlock instanceof LedDeviceBlock);
        });
        if (removedInvalidLinks) setChanged();
        trafficLightLocations.forEach(a -> {
            if (level.isLoaded(a.getLocationBlockPos())
                    && com.destan.trafficengine.util.SignalFaces.get(level,a) instanceof LedDeviceBlockEntity led) {
                led.setControllerEnabled(running);
            }
        });

        TrafficLightSchedule schedule = schedules.isEmpty() ? EMPTY_SCHEDULE : schedules.get(0);
        if (running && schedule.hasPhaseTimings()) {
            int cycle = schedule.isSequentialGreens() ? schedule.getSequentialCycleTicks() : 0;
            if (!pendingSchedules.isEmpty() && cycle > 0 && schedule.getTrigger() != TrafficLightTrigger.ON_REQUEST
                    && Math.floorMod(ticks, cycle) == 0) {
                activatePendingSchedules();
                ticks = 0;
                totalTicks = 0;
                schedule = schedules.get(0);
                notifyUpdate();
            }
            boolean sequential = schedule.isSequentialGreens();
            for (WorldLocation location : trafficLightLocations) {
                if (!level.isLoaded(location.getLocationBlockPos())) continue;
                if (com.destan.trafficengine.util.SignalFaces.get(level,location) instanceof TrafficLightBlockEntity light
                    && light.getControlType() == TrafficLightControlType.REMOTE) {
                    int id = light.getPhaseId();
                    boolean crossing = light.getIcon() == TrafficLightIcon.PEDESTRIAN
                        || light.getIcon() == TrafficLightIcon.BIKE;
                    if (crossing && sequential && !light.getAdditionalPedestrianStopIds().isEmpty()) {
                        java.util.Set<Integer> stopIds = new java.util.LinkedHashSet<>();
                        stopIds.add(id);
                        stopIds.addAll(light.getAdditionalPedestrianStopIds());
                        TrafficLightSchedule.PhaseState combined = schedule.getSequentialCrossingPhaseAt(stopIds, ticks);
                        if (combined != null) {
                            light.applyTimedPhase(combined.colors(), combined.durationTicks(), combined.remainingTicks(),
                                combined.remainingTicks() > 0, false);
                        } else light.clearScheduledPhase();
                        continue;
                    }
                    if (phasesThisTick == null) phasesThisTick = new Long2ObjectOpenHashMap<>();
                    long key = ((long) id << 1) | (sequential && crossing ? 1 : 0);
                    TrafficLightSchedule.PhaseState phase = phasesThisTick.get(key);
                    if (phase == null && !phasesThisTick.containsKey(key)) {
                        phase = sequential ? schedule.getSequentialPhaseAt(id, crossing, ticks) : schedule.getPhaseAt(id, ticks);
                        if (phasesThisTick.size() < MAX_PHASES_PER_TICK) phasesThisTick.put(key, phase);
                    }
                    if (phase != null) {
                        light.applyTimedPhase(phase.colors(), phase.durationTicks(), phase.remainingTicks(),
                            phase.remainingTicks() > 0, schedule.isBlinkAtEnd());
                    } else light.clearScheduledPhase();
                }
            }
            if (phasesThisTick != null) phasesThisTick.clear();
            ticks++;
            totalTicks++;
            // The phase cursor must be written with the chunk on world exit/reload.
            // setChanged() does not broadcast a block-entity packet every tick.
            setChanged();
            if (!schedule.isLoop() && ticks >= (schedule.isSequentialGreens() ? schedule.getSequentialEndTick() : schedule.getLongestCycleTicks())) {
                if (schedule.getTrigger() == TrafficLightTrigger.ON_REQUEST) activatePendingSchedules();
                setRunning(false);
                if (schedule.getTrigger() == TrafficLightTrigger.ON_REQUEST) applyRequestIdle(level);
            }
        } else if (!running) {
            if (schedule.getTrigger() == TrafficLightTrigger.ON_REQUEST) applyRequestIdle(level);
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
                if (!schedule.isLoop()) {
                    setRunning(false);
                }
                return;
            } else if (stateData.size() > 0) {
                for (TrafficLightScheduleEntryData entry : stateData) {
                    Collection<TrafficLightColor> colors = entry.getEnabledColors();
                    int phaseId = entry.getPhaseId();

                    for (WorldLocation location : trafficLightLocations) {
                        if (com.destan.trafficengine.util.SignalFaces.get(level, location) instanceof TrafficLightBlockEntity light
                                && light.getControlType() == TrafficLightControlType.REMOTE && light.getPhaseId() == phaseId)
                            light.enableOnlyColors(colors);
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
        this.ticks = 0;
        this.totalTicks = 0;
        notifyUpdate();
    }

    private void activatePendingSchedules() {
        if (pendingSchedules.isEmpty()) return;
        schedules.clear();
        schedules.addAll(pendingSchedules);
        pendingSchedules.clear();
    }

    public void setSchedules(List<TrafficLightSchedule> schedules) {
        List<TrafficLightSchedule> updated = new ArrayList<>(schedules);
        boolean triggerChanged = getFirstOrMainSchedule().getTrigger() != (updated.isEmpty() ? TrafficLightTrigger.NONE : updated.get(0).getTrigger());
        boolean keepProgress = !triggerChanged && this.schedules.size() == 1 && updated.size() == 1
            && hasSameSequentialTiming(this.schedules.get(0), updated.get(0));
        if (!triggerChanged && !keepProgress && running && this.schedules.size() == 1 && updated.size() == 1
            && this.schedules.get(0).isSequentialGreens() && updated.get(0).isSequentialGreens()
            && this.schedules.get(0).getSequentialCycleTicks() > 0) {
            pendingSchedules.clear();
            pendingSchedules.addAll(updated);
            notifyUpdate();
            return;
        }
        pendingSchedules.clear();
        this.schedules.clear();
        this.schedules.addAll(updated);
        if (triggerChanged) this.running = getFirstOrMainSchedule().getTrigger() == TrafficLightTrigger.NONE;
        if (!keepProgress) {
            this.ticks = 0;
            this.totalTicks = 0;
        }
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
                var colors = List.of(!crossing && light.getPhaseId() == throughId ? TrafficLightColor.GREEN : TrafficLightColor.RED);
                light.clearScheduleTiming();
                if (light.getEnabledColors().size()!=colors.size() || !light.getEnabledColors().containsAll(colors)) light.enableOnlyColors(colors);
            }
        }
    }

    private static boolean hasSameSequentialTiming(TrafficLightSchedule current, TrafficLightSchedule updated) {
        if (!current.isSequentialGreens() || !updated.isSequentialGreens()
            || current.getRedYellowTicks() != updated.getRedYellowTicks()
            || current.getSequentialCycleTicks() != updated.getSequentialCycleTicks()
            || current.getEntries().size() != updated.getEntries().size()) return false;
        for (int i = 0; i < current.getEntries().size(); i++) {
            TrafficLightScheduleEntryData oldEntry = current.getEntries().get(i);
            TrafficLightScheduleEntryData newEntry = updated.getEntries().get(i);
            if (oldEntry.getPhaseId() != newEntry.getPhaseId()
                || oldEntry.getDurationTicks() != newEntry.getDurationTicks()) return false;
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

    public boolean isRunning() {
        return this.running;
    }

    public void setRunning(boolean b) {
        this.running = b;
        notifyUpdate();
    }

    public void startSchedule(boolean forceRestart) {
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
        this.running = false;
        this.totalTicks = 0;
        this.ticks = 0;
        notifyUpdate();
    }

    public boolean isRequestRunning() {
        return running && !schedules.isEmpty() && schedules.get(0).getTrigger() == TrafficLightTrigger.ON_REQUEST;
    }

    public boolean requestSchedule() {
        TrafficLightSchedule schedule = getFirstOrMainSchedule();
        if (schedule.getTrigger() != TrafficLightTrigger.ON_REQUEST) return false;
        if (running) return true;
        int duration = schedule.isSequentialGreens() ? schedule.getSequentialEndTick() - schedule.getSequentialStartTick()
                : schedule.hasPhaseTimings() ? schedule.getLongestCycleTicks() : schedule.getTotalDurationTicks();
        if (duration <= 0) return false;
        startSchedule(false);
        return true;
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

    public void addTrafficLightLocation(WorldLocation loc) {
        if (!trafficLightLocations.contains(loc)) {
            trafficLightLocations.add(loc);
            notifyUpdate();
        }
    }

    public void removeTrafficLightLocation(WorldLocation loc) {
        trafficLightLocations.removeIf(x -> x.equals(loc));
        notifyUpdate();
    }
}
