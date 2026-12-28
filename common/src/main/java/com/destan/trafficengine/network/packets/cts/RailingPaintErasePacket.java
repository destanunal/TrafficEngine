package com.destan.trafficengine.network.packets.cts;

import com.destan.trafficengine.block.data.PaintableRailing;
import com.destan.trafficengine.block.data.RailingPaintSection;
import com.destan.trafficengine.item.BrushItem;
import com.destan.trafficengine.network.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/** An explicit brush erase does not enter vanilla's block-breaking path. */
public final class RailingPaintErasePacket extends NetworkPacketData {
    private BlockPos pos = BlockPos.ZERO;
    private RailingPaintSection section = RailingPaintSection.ALL;

    public RailingPaintErasePacket(PacketStatus status) { super(status); }

    public RailingPaintErasePacket(BlockPos pos, RailingPaintSection section) {
        super(PacketStatus.OK);
        this.pos = pos.immutable();
        this.section = section;
    }

    @Override protected void write(CompoundTag tag) {
        tag.putLong("pos", pos.asLong());
        tag.putByte("section", (byte)section.ordinal());
    }

    @Override protected void read(CompoundTag tag) {
        pos = BlockPos.of(tag.getLong("pos"));
        section = switch (tag.getByte("section")) {
            case 0 -> RailingPaintSection.ALL;
            case 1 -> RailingPaintSection.FRAME;
            case 2 -> RailingPaintSection.INFILL;
            default -> null;
        };
    }

    public static void handle(RailingPaintErasePacket packet,NetworkPacketContext context) {
        if (packet.section == null || !(context.getPlayer() instanceof ServerPlayer player) || player.isSpectator() || !player.mayBuild()
                || !(player.getMainHandItem().getItem() instanceof BrushItem)) return;
        var world=player.serverLevel(); BlockPos pos=packet.pos;
        double reach=player.isCreative()?6:5;
        if (player.getEyePosition().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos))>reach*reach
                || !world.hasChunkAt(pos) || !world.mayInteract(player,pos)) return;
        var state=world.getBlockState(pos);
        if (state.getBlock() instanceof PaintableRailing railing) railing.erasePart(world, pos, player, packet.section);
    }
}
