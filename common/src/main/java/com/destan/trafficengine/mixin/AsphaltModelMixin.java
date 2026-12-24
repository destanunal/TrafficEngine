package com.destan.trafficengine.mixin;

import com.destan.trafficengine.block.PaintedAsphaltBlock;
import com.destan.trafficengine.block.BusShelterBlock;
import com.destan.trafficengine.client.model.ShelterRenderLayers;
import dev.architectury.platform.Platform;
import com.destan.trafficengine.block.SpeedBumpBlock;
import com.destan.trafficengine.block.CustomSpeedBumpBlock;
import com.destan.trafficengine.block.AsphaltSpeedBumpBlock;
import com.destan.trafficengine.client.model.GroundedSpeedBumpModel;
import com.destan.trafficengine.block.PaintedAsphaltSlope;
import com.destan.trafficengine.block.AsphaltSlope;
import com.destan.trafficengine.block.data.RoadBlock;
import com.destan.trafficengine.block.data.RoadType;
import com.destan.trafficengine.client.model.PreservedAsphaltModel;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(BlockModelShaper.class)
public abstract class AsphaltModelMixin {
    @ModifyVariable(method = "replaceCache", at = @At("HEAD"), argsOnly = true)
    private Map<BlockState, BakedModel> trafficengine$preserveAsphalt(Map<BlockState, BakedModel> models) {
        Map<BlockState, BakedModel> result = new HashMap<>(models);
        Map<PreservedAsphaltModel.CacheKey, BakedModel> wrappers = new HashMap<>();
        Map<BakedModel, BakedModel> groundedBumps = new HashMap<>();
        Map<RoadType, Map<BakedQuad, BakedQuad>> paintedQuads = new HashMap<>();
        BlockModelShaper shaper = (BlockModelShaper) (Object) this;
        for (var entry : models.entrySet()) {
            BlockState state = entry.getKey();
            if (state.getBlock() instanceof SpeedBumpBlock
                    || state.getBlock() instanceof CustomSpeedBumpBlock
                    || state.getBlock() instanceof AsphaltSpeedBumpBlock) {
                result.put(state, groundedBumps.computeIfAbsent(entry.getValue(),
                        model -> new GroundedSpeedBumpModel(model, state)));
                continue;
            }
            boolean slope = state.getBlock() instanceof PaintedAsphaltSlope;
            if (!(state.getBlock() instanceof PaintedAsphaltBlock) && !slope) continue;
            RoadBlock road = (RoadBlock) state.getBlock();
            RoadType type = road.getDefaultRoadType();
            if (type == RoadType.NONE || type == RoadType.CONCRETE) continue;
            BlockState baseState = slope
                    ? type.getSlope().defaultBlockState()
                            .setValue(AsphaltSlope.LAYERS, state.getValue(PaintedAsphaltSlope.LAYERS))
                            .setValue(AsphaltSlope.WATERLOGGED, state.getValue(PaintedAsphaltSlope.WATERLOGGED))
                    : type.getBlock().defaultBlockState();
            BakedModel base = models.get(baseState);
            if (base == null) continue;
            boolean fullPaint = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().endsWith("_pattern_0");
            boolean paintedBase = fullPaint || state.getValue(RoadBlock.BASE_PAINTED);
            // Multipart markings share one model across all heights. Keep their base
            // state in the cache key so each slope retains its own geometry and UVs.
            var key = new PreservedAsphaltModel.CacheKey(entry.getValue(), baseState, paintedBase, fullPaint);
            BakedModel wrapper = wrappers.computeIfAbsent(key, ignored -> {
                TextureAtlasSprite sprite = shaper.getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS)
                        // Pattern 0 uses this paint texture; retain it beneath later markings too.
                        .getSprite(ResourceLocation.fromNamespaceAndPath("trafficengine", "block/sign_blank"));
                return new PreservedAsphaltModel(entry.getValue(), base, baseState, sprite,
                        paintedBase, fullPaint, paintedQuads.computeIfAbsent(type, unused -> new ConcurrentHashMap<>()));
            });
            result.put(state, wrapper);
        }
        // Rebuilt on resource reload; wrappers and tinted quads share the atlas lifetime.
        TextureAtlasSprite white=shaper.getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS)
            .getSprite(ResourceLocation.fromNamespaceAndPath("trafficengine","block/patterns/1"));
        Map<BakedModel,BakedModel> strokes=new java.util.IdentityHashMap<>();
        for(var entry:result.entrySet()) {
            if(entry.getKey().getBlock() instanceof com.destan.trafficengine.block.ConnectedRoadSlopeBlock
                    || entry.getKey().getBlock() instanceof com.destan.trafficengine.block.ConnectedRoadBlock)
                entry.setValue(strokes.computeIfAbsent(entry.getValue(),model->com.destan.trafficengine.client.model.RoadStrokeModels.wrap(model,white)));
        }
        // Native joined casings are baked into chunks, sharing the front's existing join rules.
        Map<com.destan.trafficengine.client.model.RoadSignJoinedBakedModel.CacheKey,BakedModel> signs=new HashMap<>();
        for(var entry:result.entrySet()) {
            BlockState state=entry.getKey();
            if(state.getBlock() instanceof com.destan.trafficengine.block.RoadInformationSignBlock sign
                    &&sign.kind()!=com.destan.trafficengine.block.RoadInformationSignBlock.Kind.VARIABLE_SPEED) {
                var key=com.destan.trafficengine.client.model.RoadSignJoinedBakedModel.key(entry.getValue(),state);
                entry.setValue(signs.computeIfAbsent(key,ignored->com.destan.trafficengine.client.model.RoadSignModels.wrap(entry.getValue(),state)));
            }
        }
        if (Platform.isFabric()) {
            Map<BakedModel, BakedModel> shelters = new java.util.IdentityHashMap<>();
            for (var entry : result.entrySet()) {
                var block = entry.getKey().getBlock();
                if (block instanceof BusShelterBlock.Panel) {
                    entry.setValue(shelters.computeIfAbsent(entry.getValue(), ShelterRenderLayers::wrap));
                }
            }
        }
        return result;
    }

}
