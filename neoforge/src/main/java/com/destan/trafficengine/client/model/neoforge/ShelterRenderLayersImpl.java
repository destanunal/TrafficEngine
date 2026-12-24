package com.destan.trafficengine.client.model.neoforge;

import net.minecraft.client.resources.model.BakedModel;

public final class ShelterRenderLayersImpl {
    private ShelterRenderLayersImpl() {}

    public static BakedModel wrap(BakedModel original) {
        // The multipart model already declares the render type of each part.
        return original;
    }
}
