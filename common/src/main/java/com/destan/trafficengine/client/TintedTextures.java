package com.destan.trafficengine.client;

import com.destan.trafficengine.block.data.IColorBlockEntity;
import com.destan.trafficengine.block.data.IPaintableBlock;
import com.destan.trafficengine.block.data.RoadBlock;
import com.destan.trafficengine.block.entity.ColoredBlockEntity;
import com.destan.trafficengine.data.PaintColor;
import com.destan.trafficengine.item.BrushItem;
import com.destan.trafficengine.item.RoadMarkingMesh;
import com.destan.trafficengine.block.ConnectedRoadBlock;
import net.minecraft.client.color.block.BlockColor;
import net.minecraft.client.color.item.ItemColor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

public class TintedTextures {

    public static class TintedBlock implements BlockColor {
        @Override
        public int getColor(BlockState pState, BlockAndTintGetter pLevel, BlockPos pPos, int pTintIndex) {
            
            // Lamp supports already have tint 0 in their models. Only tint 1 is the light.
            if (pState.getBlock() instanceof com.destan.trafficengine.block.StreetLampBaseBlock && pTintIndex != 1) {
                return 0xFFFFFFFF;
            }
            if (pState.getBlock() instanceof IPaintableBlock block) {
                if (pLevel == null) {
                    return block.getDefaultColor().getAsARGB();
                }

                if (com.destan.trafficengine.util.LoadedRoadData.blockEntity(pLevel,pPos) instanceof IColorBlockEntity blockEntity) {
                    if (pState.getBlock() instanceof RoadBlock roadBlock && pTintIndex > 1
                            && blockEntity instanceof ColoredBlockEntity coloredBlockEntity) {
                        // Map renderers such as JourneyMap request one colour for the
                        // complete MODEL render shape instead of querying the model's
                        // individual tint indices (0 = base, 1 = marking). Prefer the
                        // marking so lane lines and road symbols remain visible there;
                        // plain/full-painted roads still fall back to their base colour.
                        PaintColor markingColor = coloredBlockEntity.getMarkingColor();
                        if (RoadMarkingMesh.connectedRoad(pState)) {
                            return roadMarkingMapColor(roadBlock, pState, coloredBlockEntity);
                        }
                        if (markingColor != PaintColor.NONE) {
                            return markingColor.getTextureColor().getAsARGB();
                        }

                        PaintColor baseColor = blockEntity.getColor();
                        return baseColor == PaintColor.NONE
                                ? roadBlock.getDefaultRoadType().getColor()
                                : baseColor.getTextureColor().getAsARGB();
                    }
                    if (pState.getBlock() instanceof RoadBlock && pTintIndex == 1
                            && blockEntity instanceof ColoredBlockEntity coloredBlockEntity) {
                        PaintColor markingColor = coloredBlockEntity.getMarkingColor();
                        if (markingColor != PaintColor.NONE) {
                            return markingColor.getTextureColor().getAsARGB();
                        }

                        // Full paint and legacy road markings may keep their
                        // original colour in the primary colour field. Do not
                        // replace that saved colour with white merely because
                        // the newer, separate marking field is empty.
                        PaintColor legacyColor = blockEntity.getColor();
                        return legacyColor == PaintColor.NONE
                                ? 0xFFFFFFFF
                                : legacyColor.getTextureColor().getAsARGB();
                    }
                    PaintColor c = blockEntity.getColor();
                    if (pState.getBlock() instanceof RoadBlock roadBlock && pTintIndex == 0
                            && c == PaintColor.NONE) {
                        // Original pattern-0 blocks stored their full-paint
                        // colour in the legacy marking field in some worlds.
                        // Keep those existing blocks visually identical.
                        if (isFullPaintBlock(pState)
                                && blockEntity instanceof ColoredBlockEntity coloredBlockEntity
                                && coloredBlockEntity.getMarkingColor() != PaintColor.NONE) {
                            return coloredBlockEntity.getMarkingColor().getTextureColor().getAsARGB();
                        }
                        return roadBlock.getDefaultRoadType().getColor();
                    }
                    return c == PaintColor.NONE ? block.getDefaultColor().getAsARGB() : c.getTextureColor().getAsARGB();
                }
            }
                        
            return 0;
        }

        private static boolean isFullPaintBlock(BlockState state) {
            String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
            return path.endsWith("_pattern_0") || path.endsWith("_slope_pattern_0");
        }
    }

    public static int roadMarkingMapColor(RoadBlock road, BlockState state, ColoredBlockEntity entity) {
        PaintColor base = entity.getColor();
        int background = base == PaintColor.NONE ? road.getDefaultRoadType().getColor() : base.getTextureColor().getAsARGB();
        PaintColor marking = entity.getMarkingColor();
        if (marking == PaintColor.NONE) return background;
        float[] mesh = entity.getStrokeVertices();
        // A stored empty stroke is a gap. An automatic line can derive its geometry from state.
        boolean automatic = entity.getAutomaticLinePosition() >= 0
                || state.getBlock() instanceof ConnectedRoadBlock && !state.getValue(ConnectedRoadBlock.STROKE);
        return strokeMapColor(background, marking.getTextureColor().getAsARGB(), mesh, automatic);
    }

    /** One map pixel per block. Keep even thin markings legible while preserving actual gaps. */
    static int strokeMapColor(int background, int paint, float[] mesh, boolean automatic) {
        double covered = 0;
        for (int i = 0; i + 11 < mesh.length; i += 12) {
            double x = mesh[i], z = mesh[i + 2];
            covered += Math.abs((mesh[i + 3] - x) * (mesh[i + 8] - z)
                    - (mesh[i + 5] - z) * (mesh[i + 6] - x)) / 2;
            covered += Math.abs((mesh[i + 6] - x) * (mesh[i + 11] - z)
                    - (mesh[i + 8] - z) * (mesh[i + 9] - x)) / 2;
        }
        return blendMapColor(background, paint, covered > 0 || automatic ? Math.max(.65, covered) : 0);
    }

    private static int blendMapColor(int background,int paint,double covered) {
        covered = Math.max(0, Math.min(1, covered));
        int color = 0xFF000000;
        for (int shift = 0; shift < 24; shift += 8) {
            int channel = (int) Math.round(((background >>> shift) & 255) * (1 - covered)
                    + ((paint >>> shift) & 255) * covered);
            color |= channel << shift;
        }
        return color;
    }

    public static class TintedItem implements ItemColor {
        @Override
        public int getColor(ItemStack pStack, int pTintIndex) {

            if (pStack.getItem() instanceof BlockItem blockItem) {
                if (blockItem.getBlock() instanceof IPaintableBlock coloredBlock) {
                    return coloredBlock.getDefaultColor().getAsARGB();
                }
            } else if (pStack.getItem() instanceof BrushItem) {                
                if (pTintIndex == 1) {
                    return BrushItem.getColor(pStack).getTextureColor().getAsARGB();
                } else {
                    return 0xFFFFFFFF;
                }
            }
            return 0;
        }
        
    }
    
}
