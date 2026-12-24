package com.destan.trafficengine.mixin;

import com.destan.trafficengine.block.BusShelterDoorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.ticks.ScheduledTick;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunk.class)
abstract class ShelterDoorChunkMixin {
    @Inject(method = "registerAllBlockEntitiesAfterLevelLoad", at = @At("TAIL"))
    private void trafficengine$restoreOldShelterDoors(CallbackInfo ci) {
        LevelChunk chunk = (LevelChunk) (Object) this;
        if (!(chunk.getLevel() instanceof ServerLevel level)) return;
        var sections = chunk.getSections();
        int originX = chunk.getPos().getMinBlockX();
        int originZ = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int index = 0; index < sections.length; index++) {
            var section = sections[index];
            if (!section.maybeHas(state -> state.getBlock() instanceof BusShelterDoorBlock
                    && state.getValue(BusShelterDoorBlock.HALF) == DoubleBlockHalf.LOWER)) continue;
            int originY = chunk.getSectionYFromSectionIndex(index) << 4;
            // Doors in worlds saved before the sensor was added have no block entity tag.
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                var state = section.getBlockState(x, y, z);
                if (state.getBlock() instanceof BusShelterDoorBlock
                        && state.getValue(BusShelterDoorBlock.HALF) == DoubleBlockHalf.LOWER) {
                    pos.set(originX + x, originY + y, originZ + z);
                    BlockPos door = pos.immutable();
                    if (chunk.getBlockEntity(door, LevelChunk.EntityCreationType.CHECK) == null)
                        chunk.getBlockEntity(door, LevelChunk.EntityCreationType.IMMEDIATE);
                    chunk.getBlockTicks().schedule(new ScheduledTick<>(state.getBlock(), door,
                            level.getGameTime() + 1, level.nextSubTickCount()));
                }
            }
        }
    }
}
