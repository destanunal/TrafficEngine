package com.destan.trafficengine.client.model.fabric;

import java.util.function.Supplier;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

public final class ShelterRenderLayersImpl {
    private ShelterRenderLayersImpl() {}

    public static BakedModel wrap(BakedModel original) {
        var renderer = RendererAccess.INSTANCE.getRenderer();
        if (renderer == null || !original.isVanillaAdapter()) return original;
        var finder = renderer.materialFinder();
        RenderMaterial solid = finder.blendMode(BlendMode.SOLID).find();
        RenderMaterial glass = finder.blendMode(BlendMode.TRANSLUCENT).find();
        return new ShelterModel(original, solid, glass);
    }

    private static final class ShelterModel extends ForwardingBakedModel {
        private static final Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH,
                Direction.SOUTH, Direction.WEST, Direction.EAST};
        private final RenderMaterial solid;
        private final RenderMaterial glass;

        private ShelterModel(BakedModel original, RenderMaterial solid, RenderMaterial glass) {
            wrapped = original;
            this.solid = solid;
            this.glass = glass;
        }

        @Override
        public boolean isVanillaAdapter() {
            return false;
        }

        @Override
        public void emitBlockQuads(BlockAndTintGetter level, BlockState state, BlockPos pos,
                Supplier<RandomSource> random, RenderContext context) {
            var emitter = context.getEmitter();
            for (Direction side : SIDES) {
                for (var quad : wrapped.getQuads(state, side, random.get())) {
                    String sprite = quad.getSprite().contents().name().getPath();
                    RenderMaterial material = sprite.equals("block/bus_shelter_glass")
                            || sprite.equals("block/bus_shelter_glass_frost") ? glass : solid;
                    emitter.fromVanilla(quad, material, side).emit();
                }
            }
        }
    }
}
