package com.destan.trafficengine.network.packets.cts;

import com.destan.trafficengine.config.ModCommonConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

import com.destan.trafficengine.network.PacketStatus;
import com.destan.trafficengine.data.WorldLocation;
import com.destan.trafficengine.network.NetworkPacketContext;
import com.destan.trafficengine.network.NetworkPacketData;
import com.destan.trafficengine.util.ModUtils;
import com.destan.trafficengine.util.ScheduledTask;
import com.destan.trafficengine.util.ScheduledTask.ScheduledTaskContext;
import com.destan.trafficengine.TrafficEngine;
import com.destan.trafficengine.block.data.RoadType;
import com.destan.trafficengine.block.ConnectedRoadBlock;
import net.minecraft.tags.BlockTags;
import com.destan.trafficengine.item.RoadConstructionTool;
import com.destan.trafficengine.item.RoadConstructionTool.RoadBuildingData;
import com.destan.trafficengine.item.RoadConstructionUndo;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;

public class RoadBuilderBuildRoadPacket extends NetworkPacketData {

    private static final String NBT_POS1 = "Pos1";
    private static final String NBT_POS2 = "Pos2";
    private static final String NBT_ROAD_WIDTH = "RoadWidth";
    private static final String NBT_REAPLCE_BLOCKS = "ReplaceBlocks";
    private static final String NBT_ROAD_TYPE = "RoadType";

    private WorldLocation pos1;
    private WorldLocation pos2;
    private byte roadWidth;
    private boolean replaceBlocks;
    private RoadType roadType;

    public RoadBuilderBuildRoadPacket(PacketStatus status) {
        super(status);
    }
    
    public RoadBuilderBuildRoadPacket(WorldLocation pos1, WorldLocation pos2, byte roadWidth, boolean replaceBlocks, RoadType roadType) {
        super(PacketStatus.OK);
        this.pos1 = pos1;
        this.pos2 = pos2;
        this.roadWidth = roadWidth;
        this.replaceBlocks = replaceBlocks;
        this.roadType = roadType;
    }    

    @Override
    protected void write(CompoundTag nbt) {
        nbt.put(NBT_POS1, pos1.toNbt());
        nbt.put(NBT_POS2, pos2.toNbt());
        nbt.putByte(NBT_ROAD_WIDTH, roadWidth);
        nbt.putBoolean(NBT_REAPLCE_BLOCKS, replaceBlocks);
        nbt.putInt(NBT_ROAD_TYPE, roadType.getIndex());
    }

    @Override
    protected void read(CompoundTag nbt) {
        this.pos1 = WorldLocation.loadFromNbt(nbt.getCompound(NBT_POS1));
        this.pos2 = WorldLocation.loadFromNbt(nbt.getCompound(NBT_POS2));
        this.roadWidth = nbt.getByte(NBT_ROAD_WIDTH);
        this.replaceBlocks = nbt.getBoolean(NBT_REAPLCE_BLOCKS);
        this.roadType = RoadType.getRoadTypeByIndex(nbt.getInt(NBT_ROAD_TYPE));
    }

    public static void handle(RoadBuilderBuildRoadPacket packet, NetworkPacketContext context) {        
        if (!(context.getPlayer() instanceof ServerPlayer sender) || sender.isSpectator() || !sender.isAlive()) return;
        final ServerLevel level = sender.serverLevel();
        ItemStack item = null;
        InteractionHand hand = null;

        if (sender.getItemInHand(InteractionHand.MAIN_HAND).getItem() instanceof RoadConstructionTool) {
            item = sender.getItemInHand(InteractionHand.MAIN_HAND);
            hand = InteractionHand.MAIN_HAND;
        } else if (sender.getItemInHand(InteractionHand.OFF_HAND).getItem() instanceof RoadConstructionTool) {
            item = sender.getItemInHand(InteractionHand.OFF_HAND);
            hand = InteractionHand.OFF_HAND;
        } else {
            return;
        }

        if (sender.getCooldowns().isOnCooldown(item.getItem()) || RoadConstructionUndo.isBuilding(sender)) return;
        if (packet.pos1 == null || packet.pos2 == null || packet.roadType == null
                || packet.roadType == RoadType.NONE || packet.roadWidth < 1
                || packet.roadWidth > ModCommonConfig.roadBuilderWidthLimit()
                || !packet.pos1.dimension.equals(level.dimension().location())
                || !packet.pos2.dimension.equals(level.dimension().location())) return;
        var tag = RoadConstructionTool.settings(item);
        var path = RoadConstructionTool.points(tag);
        if (path.size() < 2 || !packet.pos1.equals(path.get(0)) || !packet.pos2.equals(path.get(path.size() - 1))) return;
        boolean flat = !tag.getBoolean(RoadConstructionTool.GRADE);
        PacketStatus validity = RoadConstructionTool.validate(path, level, flat);
        if (!validity.noIssues()) {
            sender.displayClientMessage(RoadConstructionTool.selectionError(validity).withStyle(ChatFormatting.RED), true);
            return;
        }
        var line = RoadConstructionTool.trace(path, !tag.getBoolean(RoadConstructionTool.ANGULAR), flat);
        int lanes = tag.getInt(RoadConstructionTool.LANES);
        if (lanes < 1 || lanes > 8 || packet.roadWidth % lanes != 0) lanes = 1;
        int paintedLanes = tag.getBoolean(RoadConstructionTool.AUTOMATIC_MARKINGS) ? lanes : 0;
        final RoadBuildingData buildingData = RoadConstructionTool.prepareRoadBuilding(
            level, sender, hand, item, line, packet.roadWidth, packet.replaceBlocks, packet.roadType, paintedLanes);

        if (buildingData.blocks.isEmpty()) return;
        RoadConstructionTool.clearSelection(item);
        sender.getInventory().setChanged();
        var undo = RoadConstructionUndo.start(sender);
        ScheduledTask.create(buildingData, level, 1, buildingData.blocks.size(),
            (data, task) -> run(data, task, undo));
    }

    private static boolean run(RoadBuildingData data, ScheduledTaskContext context, RoadConstructionUndo.Build undo) {
        ServerPlayer player = (ServerPlayer)data.player;
        ServerLevel level = (ServerLevel)context.level();
        if (!player.isAlive() || player.isSpectator() || player.hasDisconnected() || player.level() != level) {
            return stop(data, undo, null);
        }
        boolean creative = player.isCreative();
        long deadline = System.nanoTime() + 2_000_000;
        int work = 0, checked = 0;
        while (data.nextBlock < data.blocks.size()) {
            var block = data.blocks.get(data.nextBlock);
            float[] marking = data.markings.getOrDefault(block.pos(), RoadConstructionTool.NO_MARKING);
            int cost = marking.length == 0 ? 1 : 2;
            if (work + cost > RoadConstructionTool.BUILD_WORK_PER_TICK
                    || checked != 0 && (checked & 3) == 0 && System.nanoTime() >= deadline) return true;
            data.nextBlock++;
            checked++;
            work += cost;
            ItemStack tool = player.getItemInHand(data.hand);
            if (tool.isEmpty() || !tool.is(data.toolItem)) return stop(data, undo, "tool_changed");
            BlockPos pos = block.pos();
            if (!level.hasChunkAt(pos)) return stop(data, undo, "area_unloaded");
            if (!player.mayBuild() || !level.mayInteract(player, pos)) return stop(data, undo, "protected");
            BlockState existing = level.getBlockState(pos);
            if (!data.replaceBlocks && !existing.isAir()) continue;
            if (creative
                    ? existing.getBlock().defaultDestroyTime() == Block.INDESTRUCTIBLE
                    : !((RoadConstructionTool)tool.getItem()).canReplaceBlock(existing)) continue;

            int layers = block.layers();
            BlockState plain = RoadConstructionTool.replacementState(data.roadType, layers);
            BlockState replacement = RoadConstructionTool.withMarking(plain, data.roadType, layers, marking);
            if (RoadConstructionTool.matchesPlannedRoad(level, pos, existing, replacement, marking)) continue;
            boolean paintOnly = RoadConstructionTool.canMarkInPlace(existing, plain, replacement, marking);
            if (replacement.getBlock() instanceof ConnectedRoadBlock)
                replacement = ConnectedRoadBlock.reconnect(replacement, level, pos);

            boolean slope = layers < 8;
            Item material = (slope ? data.roadType.getSlope() : data.roadType.getBlock()).asItem();
            int needed = paintOnly ? 0 : slope ? layers : 1;
            if (!creative && needed > 0 && player.getInventory().countItem(material) < needed)
                return stop(data, undo, "materials_missing");

            var change = undo.capture(level, pos, existing, replacement, material, creative ? 0 : needed, marking);
            // A creative-mode soil replacement only needs one block change.
            boolean direct = existing.isAir() || creative && existing.is(BlockTags.DIRT)
                && !existing.hasBlockEntity() && level.isEmptyBlock(pos.above());
            boolean removed = !paintOnly && !direct && level.destroyBlock(pos, !creative);
            if ((!paintOnly || existing != replacement) && !level.setBlockAndUpdate(pos, replacement)) {
                if (removed) undo.record(null);
                continue;
            }
            RoadConstructionTool.applyRoadMarking(level, pos, marking);
            undo.record(change);
            if (!creative && needed > 0) {
                consumeMaterial(player, material, needed);
                boolean[] broke = {false};
                tool.hurtAndBreak(1, player, holder -> {
                    holder.broadcastBreakEvent(data.hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
                    broke[0] = true;
                });
                if (broke[0]) return stop(data, undo, "tool_broken");
            }
        }
        if (level.dimension().location().equals(BuiltinDimensionTypes.NETHER.location())) {
            ModUtils.giveAdvancement(player, TrafficEngine.MOD_ID, "highway_to_hell", "req");
        } else if (level.dimension().location().equals(BuiltinDimensionTypes.END.location())) {
            ModUtils.giveAdvancement(player, TrafficEngine.MOD_ID, "final_destination", "req");
        }
        return stop(data, undo, null);
    }

    private static void consumeMaterial(ServerPlayer player, Item material, int count) {
        for (int slot = 0; slot < player.getInventory().getContainerSize() && count > 0; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.is(material)) continue;
            int removed = Math.min(count, stack.getCount());
            stack.shrink(removed);
            count -= removed;
        }
        player.getInventory().setChanged();
    }

    private static boolean stop(RoadBuildingData data, RoadConstructionUndo.Build undo, String reason) {
        undo.finish();
        data.player.getCooldowns().removeCooldown(data.toolItem);
        if (reason != null) {
            data.player.displayClientMessage(Component.translatable(
                "item.trafficengine.road_construction_tool.stopped." + reason).withStyle(ChatFormatting.YELLOW), true);
        }
        return false;
    }
}
