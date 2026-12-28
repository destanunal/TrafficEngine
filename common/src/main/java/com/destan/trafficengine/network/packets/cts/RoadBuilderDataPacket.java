package com.destan.trafficengine.network.packets.cts;
import com.destan.trafficengine.util.ItemData;

import com.destan.trafficengine.network.PacketStatus;
import com.destan.trafficengine.network.NetworkPacketContext;
import com.destan.trafficengine.network.NetworkPacketData;
import com.destan.trafficengine.block.data.RoadType;
import com.destan.trafficengine.item.RoadConstructionTool;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

public class RoadBuilderDataPacket extends NetworkPacketData {

    private static final String NBT_REPLACE_BLOCKS = "ReplaceBlocks";
    private static final String NBT_ROAD_WIDTH = "RoadWidth";
    private static final String NBT_ROAD_TYPE = "RoadType";

    private boolean replaceBlocks;
    private byte roadWidth;
    private int lanes;
    private boolean angular, grade, automaticMarkings;
    private RoadType roadType;

    public RoadBuilderDataPacket(PacketStatus status) {
        super(status);
    }
    
    public RoadBuilderDataPacket(boolean replaceBlocks, byte roadWidth, RoadType roadType, int lanes, boolean angular, boolean grade, boolean automaticMarkings) {
        super(PacketStatus.OK);
        this.replaceBlocks = replaceBlocks;
        this.roadWidth = roadWidth;
        this.roadType = roadType;
        this.lanes = lanes;
        this.angular = angular;
        this.grade = grade;
        this.automaticMarkings = automaticMarkings;
    }    

    @Override
    protected void write(CompoundTag nbt) {
        nbt.putInt(RoadConstructionTool.LANES, lanes);
        nbt.putBoolean(RoadConstructionTool.ANGULAR, angular);
        nbt.putBoolean(RoadConstructionTool.GRADE, grade);
        nbt.putBoolean(RoadConstructionTool.AUTOMATIC_MARKINGS, automaticMarkings);
        nbt.putBoolean(NBT_REPLACE_BLOCKS, replaceBlocks);
        nbt.putByte(NBT_ROAD_WIDTH, roadWidth);
        nbt.putInt(NBT_ROAD_TYPE, roadType.getIndex());
    }

    @Override
    protected void read(CompoundTag nbt) {
        lanes = nbt.getInt(RoadConstructionTool.LANES);
        angular = nbt.getBoolean(RoadConstructionTool.ANGULAR);
        grade = nbt.getBoolean(RoadConstructionTool.GRADE);
        automaticMarkings = nbt.getBoolean(RoadConstructionTool.AUTOMATIC_MARKINGS);
        this.replaceBlocks = nbt.getBoolean(NBT_REPLACE_BLOCKS);
        this.roadWidth = nbt.getByte(NBT_ROAD_WIDTH);
        this.roadType = RoadType.getRoadTypeByIndex(nbt.getInt(NBT_ROAD_TYPE));
    }
    
    public static void handle(RoadBuilderDataPacket packet, NetworkPacketContext context) {
        if (!(context.getPlayer() instanceof ServerPlayer sender) || sender.isSpectator()
                || packet.roadType == null || packet.roadType == RoadType.NONE
                || packet.roadWidth < 1 || packet.roadWidth > com.destan.trafficengine.config.ModCommonConfig.roadBuilderWidthLimit()
                || packet.lanes < 1 || packet.lanes > 8 || packet.roadWidth % packet.lanes != 0) return;
        var stack = sender.getMainHandItem();
        if (!(stack.getItem() instanceof RoadConstructionTool)) stack = sender.getOffhandItem();
        if (!(stack.getItem() instanceof RoadConstructionTool)) return;
        CompoundTag nbt = RoadConstructionTool.settings(stack);
        nbt.putByte(RoadConstructionTool.NBT_ROAD_WIDTH, packet.roadWidth);
        nbt.putBoolean(RoadConstructionTool.NBT_REPLACE_BLOCKS, packet.replaceBlocks);
        nbt.putInt(RoadConstructionTool.NBT_ROAD_TYPE, packet.roadType.getIndex());
        nbt.putInt(RoadConstructionTool.LANES, packet.lanes);
        nbt.putBoolean(RoadConstructionTool.ANGULAR, packet.angular);
        nbt.putBoolean(RoadConstructionTool.GRADE, packet.grade);
        nbt.putBoolean(RoadConstructionTool.AUTOMATIC_MARKINGS, packet.automaticMarkings);
        ItemData.set(stack, nbt);
        sender.getInventory().setChanged();
    }
}
