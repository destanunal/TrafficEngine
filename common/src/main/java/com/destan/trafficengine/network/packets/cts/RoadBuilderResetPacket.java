package com.destan.trafficengine.network.packets.cts;

import com.destan.trafficengine.network.PacketStatus;
import com.destan.trafficengine.network.NetworkPacketContext;
import com.destan.trafficengine.network.NetworkPacketData;
import com.destan.trafficengine.item.RoadConstructionTool;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;

public class RoadBuilderResetPacket extends NetworkPacketData {
    
    public static final int START = 1, END = 2, CLEAR = 3, POINT = 4;
    private int endpoint;

    public RoadBuilderResetPacket(PacketStatus status) {
        super(status);
    }

    public RoadBuilderResetPacket() {
        this(0);
    }

    public RoadBuilderResetPacket(int endpoint) {
        super(PacketStatus.OK);
        this.endpoint = endpoint;
    }

    @Override
    protected void write(CompoundTag nbt) {
        nbt.putInt("Endpoint", endpoint);
    }

    @Override
    protected void read(CompoundTag nbt) {
        endpoint = nbt.getInt("Endpoint");
    }
    
    public static void handle(RoadBuilderResetPacket packet, NetworkPacketContext context) {
        if (!(context.getPlayer() instanceof ServerPlayer sender) || sender.isSpectator()) return;
        ItemStack stack = sender.getMainHandItem();
        if (!(stack.getItem() instanceof RoadConstructionTool)) stack = sender.getOffhandItem();
        if (!(stack.getItem() instanceof RoadConstructionTool)) return;
        if (packet.endpoint == 0) RoadConstructionTool.reset(stack);
        else if (packet.endpoint == CLEAR) RoadConstructionTool.clearSelection(stack);
        else if (packet.endpoint == END) {
            int size = RoadConstructionTool.points(RoadConstructionTool.settings(stack)).size();
            RoadConstructionTool.removePoint(stack, size - 1);
        } else if (packet.endpoint >= POINT) RoadConstructionTool.removePoint(stack, packet.endpoint - POINT);
        else if (packet.endpoint == START) RoadConstructionTool.removePoint(stack, 0);
        else return;
        sender.getInventory().setChanged();
    }
}
