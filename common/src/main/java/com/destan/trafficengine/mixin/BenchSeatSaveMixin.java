package com.destan.trafficengine.mixin;

import com.destan.trafficengine.entity.BenchSeat;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class BenchSeatSaveMixin {
    @Inject(method = "addAdditionalSaveData", at = @At("RETURN"))
    private void trafficengine$saveStandingPosition(CompoundTag tag, CallbackInfo ci) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (!(player.getVehicle() instanceof BenchSeat seat)) return;
        // The temporary seat is not saved. Restore its rider at a safe standing position.
        var standing = seat.getDismountLocationForPassenger(player);
        var position = new ListTag();
        position.add(DoubleTag.valueOf(standing.x));
        position.add(DoubleTag.valueOf(standing.y));
        position.add(DoubleTag.valueOf(standing.z));
        tag.put("Pos", position);
    }
}
