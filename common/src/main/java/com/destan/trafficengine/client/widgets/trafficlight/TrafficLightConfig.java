package com.destan.trafficengine.client.widgets.trafficlight;

import com.destan.trafficengine.block.data.SignalLayout;
import java.util.HashSet;
import java.util.Set;

import com.destan.trafficengine.block.TrafficLightBlock;
import com.destan.trafficengine.block.SignalLedBlock;
import com.destan.trafficengine.block.data.SignalLedSettings;
import com.destan.trafficengine.block.data.TrafficLightColor;
import com.destan.trafficengine.block.data.TrafficLightControlType;
import com.destan.trafficengine.block.data.TrafficLightIcon;
import com.destan.trafficengine.block.data.TrafficLightModel;
import com.destan.trafficengine.block.data.TrafficLightType;
import com.destan.trafficengine.block.entity.TrafficLightBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

public class TrafficLightConfig {
    
    public final Level level;
    public final BlockPos blockPos;
    public final int signalFace;
    public final SignalLedBlock led;
    public final boolean supportsLayout;
    public SignalLayout layout;
    public SignalLedSettings ledSettings = SignalLedSettings.DEFAULT;

    public final Set<TrafficLightColor> enabledColors = new HashSet<>();
    public TrafficLightType type = TrafficLightType.NOCOUNTDOWN;
    public TrafficLightModel model = TrafficLightModel.THREE_LIGHTS;
    public com.destan.trafficengine.data.PixelPattern customMask = com.destan.trafficengine.data.PixelPattern.EMPTY;
    public com.destan.trafficengine.data.SignalSymbols signalSymbols = com.destan.trafficengine.data.SignalSymbols.DEFAULT;
    public TrafficLightIcon icon = TrafficLightIcon.NONE;
    public TrafficLightControlType controlType = TrafficLightControlType.REMOTE;
    public TrafficLightColor[] colors = new TrafficLightColor[TrafficLightModel.maxRequiredSlots()];
    public int phaseId = 1;
    public int secondaryId;
    public final Set<Integer> additionalPedestrianStopIds = new HashSet<>();
    public boolean scheduleEnabled = true;

    public TrafficLightConfig(Level level,BlockPos pos){this(level,pos,0);}
    public TrafficLightConfig(Level level, BlockPos pos, int face) {
        this.signalFace=face==1?1:0;
        this.level = level;
        this.blockPos = pos;
        var state = level.getBlockState(pos);
        led = state.getBlock() instanceof SignalLedBlock module ? module :
            state.getBlock() instanceof com.destan.trafficengine.block.LedCurvedPoleBlock
                ? (SignalLedBlock) com.destan.trafficengine.registry.ModBlocks.ILLUMINATED_POLE.get() : null;
        supportsLayout = state.hasProperty(TrafficLightBlock.LAYOUT);
        layout = SignalLayout.of(state);

        if (level.getBlockState(pos).getBlock() instanceof TrafficLightBlock) {            
            this.model = level.getBlockState(pos).getValue(TrafficLightBlock.MODEL);
        }
        if (com.destan.trafficengine.util.SignalFaces.get(level,pos,signalFace) instanceof TrafficLightBlockEntity blockEntity) {
            for (TrafficLightColor color : blockEntity.getEnabledColors()) {
                this.enabledColors.add(color);
            }
            this.model = state.hasProperty(TrafficLightBlock.MODEL) ? blockEntity.getBlockState().getValue(TrafficLightBlock.MODEL)
                : blockEntity.wideStrip() ? TrafficLightModel.TWO_LIGHTS : TrafficLightModel.ONE_LIGHT;
            this.type = blockEntity.getTLType();
            this.icon = blockEntity.getIcon();
            this.customMask = blockEntity.getCustomMask();
            this.signalSymbols = blockEntity.getSignalSymbols();
            this.controlType = blockEntity.getControlType();
            TrafficLightColor[] slots = blockEntity.getColorSlots();
            for (int i = 0; i < slots.length && i < this.colors.length; i++) {
                this.colors[i] = slots[i];
            }
            this.ledSettings = blockEntity.getLedSettings();
            this.secondaryId = blockEntity.secondaryId();
            this.phaseId = blockEntity.getPhaseIdForEditing();
            this.additionalPedestrianStopIds.addAll(blockEntity.getAdditionalPedestrianStopIds());
            this.scheduleEnabled = blockEntity.isRunning();
        }

        // Existing two-light signals used to retain the second (yellow) slot
        // from the default three-light layout. Correct that legacy default.
        if (model == TrafficLightModel.TWO_LIGHTS
                && colors[0] == TrafficLightColor.RED && colors[1] == TrafficLightColor.YELLOW) {
            colors[1] = TrafficLightColor.GREEN;
        }
    }

    public void useTwoLightColors() {
        if (model == TrafficLightModel.TWO_LIGHTS) {
            colors[0] = TrafficLightColor.RED;
            colors[1] = TrafficLightColor.GREEN;
        }
    }

}
