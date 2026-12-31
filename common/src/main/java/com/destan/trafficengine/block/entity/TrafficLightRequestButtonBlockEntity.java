package com.destan.trafficengine.block.entity;

import com.destan.trafficengine.data.WorldLocation;
import com.destan.trafficengine.block.TrafficLightRequestButtonBlock;
import com.destan.trafficengine.registry.ModBlockEntities;
import com.destan.trafficengine.util.SignalFaces;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class TrafficLightRequestButtonBlockEntity extends SyncedBlockEntity {

    private static final String NBT_LINKED_TO = "linkedTo";

    private WorldLocation linkLocation;
    // Reconcile legacy/copied states once using the existing server ticker, not a world scan.
    static final int REQUEST_DELAY = 5 * 20;
    private long checkSignalAt;
    private boolean watching;
    private boolean checkSupportOnFirstTick = true;
    @Override public void setLevel(Level world) {
        super.setLevel(world);
        checkSupportOnFirstTick = true;
    }


    protected TrafficLightRequestButtonBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public TrafficLightRequestButtonBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TRAFFIC_LIGHT_REQUEST_BUTTON_BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    public void loadAdditional(CompoundTag compound, HolderLookup.Provider provider) {
        super.loadAdditional(compound, provider);

        this.linkLocation = compound.contains(NBT_LINKED_TO)
                ? WorldLocation.loadFromNbt(compound.getCompound(NBT_LINKED_TO)) : null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        if (this.linkLocation != null) {
            tag.put(NBT_LINKED_TO, linkLocation.toNbt());
        }
        super.saveAdditional(tag, provider);
    }

    private void tick(Level level, BlockPos pos, BlockState state) {
        if (checkSupportOnFirstTick) {
            checkSupportOnFirstTick = false;
            watching = true;
            BlockState supported = TrafficLightRequestButtonBlock.supportedState(state, level, pos);
            if (supported != state) {
                level.setBlockAndUpdate(pos, supported);
                state = supported;
            }
            if (state.getValue(TrafficLightRequestButtonBlock.POWERED)) {
                level.scheduleTick(pos, state.getBlock(), TrafficLightRequestButtonBlock.PRESS_DURATION);
            }
        }

        if (!watching || level.getGameTime() < checkSignalAt) return;
        BlockEntity signal = linkedSignal();
        boolean walk = false;
        if (signal instanceof TrafficLightBlockEntity light) {
            checkSignalAt = light.requestStartTime();
            watching = checkSignalAt != 0 || light.isRequestRunning();
            walk = checkSignalAt == 0 && watching && light.getIcon() == com.destan.trafficengine.block.data.TrafficLightIcon.PEDESTRIAN
                && light.isColorEnabled(com.destan.trafficengine.block.data.TrafficLightColor.GREEN, true);
        } else if (signal instanceof TrafficLightControllerBlockEntity controller) {
            checkSignalAt = controller.requestStartTime();
            watching = checkSignalAt != 0 || controller.isRequestRunning();
            walk = controller.pedestrianGreen();
        } else watching = false;
        if (state.getValue(TrafficLightRequestButtonBlock.ACTIVATED) != walk)
            level.setBlockAndUpdate(pos, state.setValue(TrafficLightRequestButtonBlock.ACTIVATED, walk));
    }

    public static void tick(Level level, BlockPos pos, BlockState state, TrafficLightRequestButtonBlockEntity blockEntity) {
        blockEntity.tick(level, pos, state);
    }


    public void linkTo(WorldLocation loc) {
        checkSignalAt = 0;
        this.linkLocation = loc;
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            if (state.getValue(TrafficLightRequestButtonBlock.ACTIVATED))
                level.setBlockAndUpdate(worldPosition, state.setValue(TrafficLightRequestButtonBlock.ACTIVATED, false));
        }
        notifyUpdate();
    }

    public void clearLink() {
        linkTo(null);
    }

    public WorldLocation getLinkLocation() {
        return this.linkLocation;
    }

    private BlockEntity linkedSignal() {
        if (level == null || linkLocation == null || !level.dimension().location().equals(linkLocation.dimension)
                || !level.isLoaded(linkLocation.getLocationBlockPos())) return null;
        return SignalFaces.get(level, linkLocation);
    }

    public boolean activate() {
        checkSignalAt = 0;
        watching = true;
        BlockEntity signal = linkedSignal();
        if (signal instanceof TrafficLightBlockEntity light) return light.requestSchedule();
        return signal instanceof TrafficLightControllerBlockEntity controller && controller.requestSchedule();
    }
}
