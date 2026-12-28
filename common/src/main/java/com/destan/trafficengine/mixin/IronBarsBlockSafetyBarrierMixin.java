package com.destan.trafficengine.mixin;

import com.destan.trafficengine.block.TemporaryPedestrianFenceBlock;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Extend the neighbour's arm to the shared block boundary, including wooden fences.
@Mixin(IronBarsBlock.class)
public abstract class IronBarsBlockSafetyBarrierMixin {
    @ModifyReturnValue(method = "attachsTo", at = @At("RETURN"))
    private boolean trafficengine$connectBarrier(boolean connected, BlockState neighbour) {
        return connected || neighbour.getBlock() instanceof TemporaryPedestrianFenceBlock;
    }
}
