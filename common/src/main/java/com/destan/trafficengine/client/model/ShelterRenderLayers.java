package com.destan.trafficengine.client.model;

import dev.architectury.injectables.annotations.ExpectPlatform;
import net.minecraft.client.resources.model.BakedModel;

public final class ShelterRenderLayers {
    private ShelterRenderLayers() {}

    @ExpectPlatform
    public static BakedModel wrap(BakedModel model) {
        throw new AssertionError();
    }
}
