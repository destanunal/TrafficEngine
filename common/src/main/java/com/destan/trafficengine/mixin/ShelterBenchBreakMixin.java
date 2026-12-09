package com.destan.trafficengine.mixin;

import com.destan.trafficengine.block.BusShelterBlock.Panel;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerPlayerGameMode.class)
abstract class ShelterBenchBreakMixin {
    // Keep the normal tool, spawn protection and loader break checks. At the
    // last permission check, redirect a successful break to the attached seat.
    @WrapOperation(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;blockActionRestricted(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/GameType;)Z"))
    private boolean trafficengine$breakSeatFirst(ServerPlayer player, Level level, BlockPos pos, GameType gameType,
            Operation<Boolean> original) {
        if (original.call(player, level, pos, gameType)) return true;
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof Panel) || !state.getValue(Panel.BENCH)) return false;
        if (level.mayInteract(player, pos)) Panel.removeBench(state, level, pos, player);
        return true;
    }
}
