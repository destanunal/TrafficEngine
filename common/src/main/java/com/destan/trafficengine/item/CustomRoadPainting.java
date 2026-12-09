package com.destan.trafficengine.item;

import com.destan.trafficengine.block.AsphaltBlock;
import com.destan.trafficengine.block.AsphaltSlope;
import com.destan.trafficengine.block.ConnectedRoadBlock;
import com.destan.trafficengine.block.PaintedAsphaltSlope;
import com.destan.trafficengine.block.data.RoadBlock;
import com.destan.trafficengine.block.entity.ColoredBlockEntity;
import com.destan.trafficengine.data.PaintColor;
import com.destan.trafficengine.data.PixelPattern;
import com.destan.trafficengine.registry.ModBlocks;
import com.destan.trafficengine.util.ItemData;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;

/** A stencil is baked into the existing road chunk mesh, including partial-height roads. */
public final class CustomRoadPainting {
    private CustomRoadPainting() {}

    public static InteractionResult use(UseOnContext context, PixelPattern pattern, CompoundTag brushData) {
        var level = context.getLevel();
        var player = context.getPlayer();
        var pos = context.getClickedPos();
        var stack = context.getItemInHand();
        var old = level.getBlockState(pos);
        if (player == null || !RoadPainting.isRoad(old) || context.getClickedFace() != Direction.UP)
            return InteractionResult.PASS;
        if (!level.isLoaded(pos) || !level.mayInteract(player, pos) || !player.mayUseItemAt(pos, Direction.UP, stack))
            return InteractionResult.FAIL;

        ColoredBlockEntity previous = level.getBlockEntity(pos) instanceof ColoredBlockEntity colored ? colored : null;
        boolean client = level.isClientSide;
        if (player.isShiftKeyDown()) {
            if (previous == null || previous.getCustomRoadPattern().isEmpty()) return InteractionResult.PASS;
            if (!client) {
                brushData.putLongArray(ColoredBlockEntity.CUSTOM_ROAD_PATTERN, previous.getCustomRoadPattern().bits());
                brushData.putBoolean("custom_road_enabled", true);
                brushData.putInt(RoadPainting.STYLE, -1);
                brushData.putInt(RoadPainting.AREA_STYLE, 0);
                brushData.putBoolean(RoadPainting.BATCH, false);
                RoadPainting.clearSelection(brushData);
                brushData.putInt(BrushItem.NBT_COLOR, previous.getMarkingColor().getIndex());
                ItemData.set(stack, brushData);
                player.getInventory().setChanged();
                player.displayClientMessage(Component.translatable("item.trafficengine.paint_brush.copied"), true);
            }
            return InteractionResult.sidedSuccess(client);
        }
        if (pattern.isEmpty()) return InteractionResult.PASS;
        int paint = brushData.getInt(BrushItem.NBT_PAINT);
        if (!player.isCreative() && paint < 1) return InteractionResult.FAIL;
        PaintColor marking = PaintColor.getByIndex(brushData.getInt(BrushItem.NBT_COLOR));
        boolean slope = old.getBlock() instanceof AsphaltSlope || old.getBlock() instanceof PaintedAsphaltSlope;
        var type = old.getBlock() instanceof RoadBlock road ? road.getDefaultRoadType() : ((AsphaltBlock)old.getBlock()).getDefaultRoadType();
        var target = (slope ? ModBlocks.CONNECTED_SLOPES : ModBlocks.CONNECTED_ROADS).get(type);
        if (target == null) return InteractionResult.FAIL;
        var block = target.get();
        boolean rotating = old.getBlock() == block && previous != null
                && previous.getCustomRoadPattern().equals(pattern) && previous.getMarkingColor() == marking;
        // Vanilla prediction rolls back block states. Replacing an existing block entity's paint
        // waits for the authoritative data so a denied edit cannot leave a client-only stencil.
        if (client && !rotating && old.hasBlockEntity()) return InteractionResult.SUCCESS;

        PaintColor base = previous == null ? PaintColor.NONE : previous.getColor();
        boolean painted = old.hasProperty(RoadBlock.BASE_PAINTED) && old.getValue(RoadBlock.BASE_PAINTED);
        if (!painted && previous != null && BuiltInRegistries.BLOCK.getKey(old.getBlock()).getPath().endsWith("_pattern_0")) {
            if (previous.getMarkingColor() != PaintColor.NONE) base = previous.getMarkingColor();
            painted = base != PaintColor.NONE;
        }
        var state = old;
        if (rotating) {
            state = old.setValue(RoadBlock.FACING, old.getValue(RoadBlock.FACING).getClockWise());
        } else {
            state = block.defaultBlockState().setValue(RoadBlock.FACING, player.getDirection())
                    .setValue(RoadBlock.BASE_PAINTED, painted);
            if (slope) {
                state = state.setValue(PaintedAsphaltSlope.LAYERS, old.getValue(PaintedAsphaltSlope.LAYERS))
                        .setValue(PaintedAsphaltSlope.WATERLOGGED, old.getValue(PaintedAsphaltSlope.WATERLOGGED));
            } else {
                state = ConnectedRoadBlock.reconnect(state.setValue(ConnectedRoadBlock.STROKE, true), level, pos);
            }
        }

        var undo = client ? null : RoadPaintUndo.begin(level, player, stack, List.of(pos));
        int flags = client && !rotating ? Block.UPDATE_INVISIBLE : Block.UPDATE_ALL;
        if (old != state && !level.setBlock(pos, state, flags)) return InteractionResult.FAIL;
        if (!rotating && level.getBlockEntity(pos) instanceof ColoredBlockEntity colored) {
            colored.setCustomRoadMarking(base, marking, pattern);
        }
        if (!client) {
            if (!rotating && !player.isCreative()) {
                brushData.putInt(BrushItem.NBT_PAINT, paint - 1);
                ItemData.set(stack, brushData);
            }
            RoadPaintUndo.finish(undo);
            player.getInventory().setChanged();
            level.playSound(null, pos, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.BLOCKS, .8F, 2);
        }
        return InteractionResult.sidedSuccess(client);
    }
}
