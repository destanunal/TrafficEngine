package com.destan.trafficengine.registry;

import com.destan.trafficengine.TrafficEngine;
import com.destan.trafficengine.entity.BenchSeat;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(TrafficEngine.MOD_ID, Registries.ENTITY_TYPE);

    public static final RegistrySupplier<EntityType<BenchSeat>> BENCH_SEAT = ENTITIES.register("bench_seat",
            () -> EntityType.Builder.<BenchSeat>of(BenchSeat::new, MobCategory.MISC).sized(.01F, .01F)
                    .noSummon().noSave().clientTrackingRange(4).updateInterval(Integer.MAX_VALUE)
                    .build("trafficengine:bench_seat"));

    private ModEntities() {}

    public static void register() {
        ENTITIES.register();
    }
}
