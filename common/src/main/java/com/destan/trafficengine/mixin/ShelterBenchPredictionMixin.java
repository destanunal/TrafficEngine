package com.destan.trafficengine.mixin;

import com.destan.trafficengine.block.BusShelterBlock.Panel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
abstract class ShelterBenchPredictionMixin {
    @Inject(method = "destroyBlock", at = @At("HEAD"), cancellable = true)
    private void trafficengine$keepGlassOnPredictedBreak(BlockPos pos, CallbackInfoReturnable<Boolean> callback) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof Panel && state.getValue(Panel.BENCH)) callback.setReturnValue(true);
    }
}
