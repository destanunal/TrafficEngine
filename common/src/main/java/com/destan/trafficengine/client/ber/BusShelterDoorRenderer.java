package com.destan.trafficengine.client.ber;

import com.destan.trafficengine.block.BusShelterDoorBlock;
import com.destan.trafficengine.block.BusShelterDoorControl;
import com.destan.trafficengine.block.BusShelterDoorControl.Mount;
import com.destan.trafficengine.block.BusShelterDoorLeafBlock;
import com.destan.trafficengine.block.entity.BusShelterDoorBlockEntity;
import com.destan.trafficengine.registry.ModBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;

import static com.destan.trafficengine.block.BusShelterBlock.NEGATIVE;
import static com.destan.trafficengine.block.BusShelterBlock.POSITIVE;

public final class BusShelterDoorRenderer implements BlockEntityRenderer<BusShelterDoorBlockEntity> {
    private static final Quaternionf[] ROTATIONS = new Quaternionf[4];

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL)
            ROTATIONS[facing.get2DDataValue()] = Axis.YP.rotationDegrees(180F - facing.toYRot());
    }

    private final BlockRenderDispatcher blocks;
    private final BlockState[][][] leaves = new BlockState[2][2][2];
    private final BlockState idleControl;
    private final BlockState activeControl;

    public BusShelterDoorRenderer(BlockEntityRendererProvider.Context context) {
        blocks = context.getBlockRenderDispatcher();
        idleControl = ModBlocks.BUS_SHELTER_DOOR_CONTROL.get().defaultBlockState();
        activeControl = idleControl.setValue(BusShelterDoorControl.Model.ACTIVE, true);
        BlockState base = ModBlocks.BUS_SHELTER_DOOR_LEAF.get().defaultBlockState();
        for (int wide = 0; wide < 2; wide++) for (int right = 0; right < 2; right++) for (int glass = 0; glass < 2; glass++) {
            leaves[wide][right][glass] = base.setValue(BusShelterDoorLeafBlock.WIDE, wide != 0)
                    .setValue(BusShelterDoorLeafBlock.RIGHT, right != 0).setValue(BusShelterDoorLeafBlock.GLASS, glass != 0);
        }
    }

    @Override
    public void render(BusShelterDoorBlockEntity door, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay) {
        BlockState state = door.getBlockState();
        int joint = state.getValue(BusShelterDoorBlock.JOINT);
        float progress = door.progress(partialTick);
        pose.pushPose();
        pose.translate(.5, 0, .5);
        pose.mulPose(ROTATIONS[state.getValue(BusShelterDoorBlock.FACING).get2DDataValue()]);
        pose.translate(-.5, 0, -.5);
        int wide = joint == 0 ? 0 : 1;
        // Both leaves ride one track. The inside edge parks flush with the fixed jamb.
        float travel = progress * (wide == 0 ? 7.125F : 15.125F) / 16F;
        if (joint != NEGATIVE) renderLeaf(leaves[wide][0], -travel, pose, buffers, light, overlay);
        if (joint != POSITIVE) renderLeaf(leaves[wide][1], travel, pose, buffers, light, overlay);
        renderControl(state, door.isMoving(), pose, buffers, light, overlay);
        pose.popPose();
    }

    private void renderControl(BlockState door, boolean moving, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Mount mount = door.getValue(BusShelterDoorBlock.CONTROL);
        if (!mount.hasButton()) return;
        pose.pushPose();
        if (mount == Mount.HEADER) {
            pose.translate(5F / 16F, 30F / 16F, -17.6875F / 16F);
            pose.scale(.375F, .25F, 2.125F);
        } else {
            pose.translate(mount.lateralOffset(), 1, 0);
        }
        BlockState control = moving ? activeControl : idleControl;
        blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()),
                control, blocks.getBlockModel(control), 1, 1, 1, light, overlay);
        pose.popPose();
    }

    private void renderLeaf(BlockState[] leaf, float offset, PoseStack pose, MultiBufferSource buffers,
            int light, int overlay) {
        pose.pushPose();
        pose.translate(offset, 0, 0);
        blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.solidBlockSheet()),
                leaf[0], blocks.getBlockModel(leaf[0]), 1, 1, 1, light, overlay);
        blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.translucentCullBlockSheet()),
                leaf[1], blocks.getBlockModel(leaf[1]), 1, 1, 1, light, overlay);
        pose.popPose();
    }

    public AABB getRenderBoundingBox(BlockEntity entity) {
        return entity instanceof BusShelterDoorBlockEntity door ? door.renderBounds()
                : new AABB(entity.getBlockPos());
    }

    @Override
    public boolean shouldRenderOffScreen(BusShelterDoorBlockEntity door) {
        // Keep the leaves visible when they extend into a section beside or above their own.
        var pos = door.getBlockPos();
        var facing = door.getBlockState().getValue(BusShelterDoorBlock.FACING);
        int lateral = (facing.getAxis() == Direction.Axis.Z ? pos.getX() : pos.getZ()) & 15;
        return lateral == 0 || lateral == 15 || (pos.getY() & 15) == 15;
    }
}
