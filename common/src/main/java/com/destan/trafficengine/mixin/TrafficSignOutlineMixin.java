package com.destan.trafficengine.mixin;

import com.destan.trafficengine.client.BenchSelectionOutline;
import com.destan.trafficengine.client.BusShelterOutline;
import com.destan.trafficengine.client.TrafficSignOutline;
import com.destan.trafficengine.block.BusShelterBlock;
import com.destan.trafficengine.block.BusShelterDoorBlock;
import com.destan.trafficengine.block.BusShelterDoorControl;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class TrafficSignOutlineMixin {
    @Inject(method = "blockChanged", at = @At("HEAD"))
    private void trafficengine$invalidateBenchOutline(BlockGetter level, BlockPos pos, BlockState oldState,
            BlockState newState, int flags, CallbackInfo ci) {
        if (oldState != newState && (BusShelterBlock.hasBench(oldState) || BusShelterBlock.hasBench(newState))) {
            BenchSelectionOutline.invalidate(level, pos);
        }
    }


    @Inject(method="renderHitOutline",at=@At("HEAD"),cancellable=true)
    private void trafficengine$cleanSignOutline(PoseStack pose,VertexConsumer lines,Entity camera,double x,double y,double z,BlockPos pos,BlockState state,CallbackInfo ci) {
        com.destan.trafficengine.client.BlueprintPreview.render(pose,lines,x,y,z);
        boolean door = state.getBlock() instanceof BusShelterDoorBlock;
        boolean glass = state.getBlock() instanceof BusShelterBlock.Panel;
        if ((door || glass) && Minecraft.getInstance().hitResult instanceof BlockHitResult hit) {
            AABB button = null;
            if (door) {
                button = BusShelterDoorControl.headerHit(state, pos, hit.getLocation());
            } else {
                var control = BusShelterDoorControl.glassHit(camera.level(), pos, state, hit.getLocation());
                if (control != null) button = control.bounds();
            }
            if (button != null) {
                double ox = pos.getX() - x, oy = pos.getY() - y, oz = pos.getZ() - z;
                LevelRenderer.renderLineBox(pose, lines, ox + button.minX, oy + button.minY, oz + button.minZ,
                        ox + button.maxX, oy + button.maxY, oz + button.maxZ, 0F, 0F, 0F, .4F);
                ci.cancel();
                return;
            }
        }
        if (door) {
            if (state.getValue(BusShelterDoorBlock.OPEN)) return;
            int baseY = state.getValue(BusShelterDoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                    ? pos.getY() : pos.getY() - 1;
            BusShelterOutline.renderDoor(pose, lines, state, pos.getX() - x, baseY - y, pos.getZ() - z);
            ci.cancel();
            return;
        }
        if (state.getBlock() instanceof BusShelterBlock.Bench) {
            BenchSelectionOutline.render(pose, lines, state, pos, x, y, z);
            ci.cancel();
            return;
        }
        if (glass) {
            var hit = net.minecraft.client.Minecraft.getInstance().hitResult;
            var bench = BusShelterBlock.Panel.benchOutline(state, pos,
                    hit instanceof net.minecraft.world.phys.BlockHitResult blockHit ? blockHit : null);
            if (bench == null) {
                BusShelterOutline.render(pose, lines, state, pos.getX() - x, pos.getY() - y, pos.getZ() - z);
            } else {
                BenchSelectionOutline.render(pose, lines, state, pos, x, y, z);
            }
            ci.cancel();
            return;
        }
        if(TrafficSignOutline.render(pose,lines,state,pos,x,y,z))ci.cancel();
    }
}
