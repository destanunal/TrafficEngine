package com.destan.trafficengine.client.ber;

import com.destan.trafficengine.block.RoadInformationSignBlock.Kind;
import com.destan.trafficengine.block.RoadInformationSignBlock;
import com.destan.trafficengine.block.WritableTrafficSign;
import com.destan.trafficengine.block.entity.RoadInformationSignBlockEntity;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import org.joml.Quaternionf;

public class RoadInformationSignRenderer extends BaseBlockEntityRenderer<RoadInformationSignBlockEntity> {
    // A fixed physical clearance keeps the thin border ahead of the baked casing
    // at shallow angles; cached render layers provide the remaining depth bias.
    private static final double ARTWORK_CLEARANCE = 1.0 / 1024;
    private static final Quaternionf[] ROTATIONS = new Quaternionf[8];
    static {
        int[] degrees = {90, 0, -90, 180};
        for (int i = 0; i < degrees.length; i++) {
            ROTATIONS[i * 2] = Axis.YP.rotationDegrees(degrees[i]);
            ROTATIONS[i * 2 + 1] = Axis.YP.rotationDegrees(degrees[i] - 45);
        }
    }
    private final Font font;
    private final RoadSignGraphics.LayoutCache layouts = new RoadSignGraphics.LayoutCache();
    public RoadInformationSignRenderer(BlockEntityRendererProvider.Context context) { super(context); font = context.getFont(); }
    @Override protected void renderSafe(RenderContext<RoadInformationSignBlockEntity> graphics, float tick) {
        var sign = graphics.blockEntity();
        Kind kind = sign.kind();
        boolean mounted=sign.getBlockState().getValue(RoadInformationSignBlock.POST_MOUNTED);
        boolean wallMounted=sign.getBlockState().getValue(RoadInformationSignBlock.WALL_MOUNTED);
        int rotation = switch (sign.getBlockState().getValue(WritableTrafficSign.FACING)) {
            case EAST -> 0; case SOUTH -> 2; case WEST -> 4; default -> 6;
        };
        if (sign.getBlockState().getValue(RoadInformationSignBlock.DIAGONAL)) rotation++;
        var pose = graphics.poseStack(); pose.pushPose();
        pose.translate(0.5, RoadInformationSignBlock.topHeight(kind,mounted,sign.getBlockState().getValue(RoadInformationSignBlock.HANGING))/16, 0.5);
        pose.mulPose(ROTATIONS[rotation]);
        pose.translate(0, 0, 0.5-RoadInformationSignBlock.frontDepth(kind,mounted,wallMounted)/16+ARTWORK_CLEARANCE);
        pose.scale(1F/96, -1F/96, 1F/96); pose.translate(-RoadSignGraphics.width(kind)/2F, 0, 0);
        new RoadSignGraphics(pose, graphics.multiBufferSource(), font,
            kind == Kind.VARIABLE_SPEED ? LightTexture.FULL_BRIGHT : net.minecraft.client.renderer.LevelRenderer.getLightColor(sign.getLevel(),sign.frontLightPosition()), true, layouts.get(sign.getLevel(),sign.getBlockPos().asLong())).draw(kind,
                sign.destinations(),
                sign.arrows(),
                sign.distances(),sign.route(),sign.theme(),sign.displayedSpeed(),sign.enabled(),sign.design(),sign.horizontalConnections());
        pose.popPose();
    }
    @Override public boolean shouldRenderOffScreen(RoadInformationSignBlockEntity sign) {
        return sign.kind()!=Kind.VARIABLE_SPEED || sign.getBlockState().getValue(RoadInformationSignBlock.POST_MOUNTED);
    }
}
