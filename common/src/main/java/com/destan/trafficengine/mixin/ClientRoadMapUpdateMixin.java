package com.destan.trafficengine.mixin;

import com.destan.trafficengine.client.compat.JourneyMapRoadData;
import com.destan.trafficengine.registry.ModBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class ClientRoadMapUpdateMixin {
    @Inject(method = "handleBlockEntityData", at = @At("RETURN"))
    private void trafficengine$refreshRoadMap(ClientboundBlockEntityDataPacket packet, CallbackInfo callback) {
        if (packet.getType() == ModBlockEntities.COLORED_BLOCK_ENTITY.get()) {
            JourneyMapRoadData.roadUpdated(Minecraft.getInstance(), packet.getPos());
        }
    }
}
