package com.destan.trafficengine.registry;

import com.destan.trafficengine.TrafficEngine;
import com.destan.trafficengine.block.entity.ColoredBlockEntity;
import com.destan.trafficengine.block.entity.EmptyBlockEntity;
import com.destan.trafficengine.block.entity.HouseNumberSignBlockEntity;
import com.destan.trafficengine.block.entity.LedDeviceBlockEntity;
import com.destan.trafficengine.block.entity.StreetLampBlockEntity;
import com.destan.trafficengine.block.entity.StreetSignBlockEntity;
import com.destan.trafficengine.block.entity.TownSignBlockEntity;
import com.destan.trafficengine.block.entity.TrafficLightBlockEntity;
import com.destan.trafficengine.block.entity.TrafficLightControllerBlockEntity;
import com.destan.trafficengine.block.entity.TrafficLightRequestButtonBlockEntity;
import com.destan.trafficengine.block.entity.TrafficSignBlockEntity;
import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

public class ModBlockEntities {

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(TrafficEngine.MOD_ID, Registries.BLOCK_ENTITY_TYPE);

    public static final RegistrySupplier<BlockEntityType<com.destan.trafficengine.block.entity.RailingPaintBlockEntity>> RAILING_PAINT_BLOCK_ENTITY = BLOCK_ENTITIES.register(
        "railing_paint", () -> BlockEntityType.Builder.of(com.destan.trafficengine.block.entity.RailingPaintBlockEntity::new,
            ModBlocks.PEDESTRIAN_RAILING.get(), ModBlocks.PEDESTRIAN_RAILING_GATE.get(), ModBlocks.SLOPED_PEDESTRIAN_RAILING.get()).build(null));

    public static final RegistrySupplier<BlockEntityType<com.destan.trafficengine.block.entity.BusShelterDoorBlockEntity>> BUS_SHELTER_DOOR =
            BLOCK_ENTITIES.register("bus_shelter_door", () -> BlockEntityType.Builder.of(
                    com.destan.trafficengine.block.entity.BusShelterDoorBlockEntity::new, ModBlocks.BUS_SHELTER_DOOR.get()).build(null));

    public static final RegistrySupplier<BlockEntityType<com.destan.trafficengine.block.entity.BoomBarrierBlockEntity>> BOOM_BARRIER_BLOCK_ENTITY = BLOCK_ENTITIES.register(
        "boom_barrier", () -> BlockEntityType.Builder.of(com.destan.trafficengine.block.entity.BoomBarrierBlockEntity::new, ModBlocks.BOOM_BARRIER.get()).build(null));

    public static final RegistrySupplier<BlockEntityType<com.destan.trafficengine.block.entity.RoadInformationSignBlockEntity>> ROAD_INFORMATION_SIGN_BLOCK_ENTITY = BLOCK_ENTITIES.register(
        "road_information_sign", () -> BlockEntityType.Builder.of(com.destan.trafficengine.block.entity.RoadInformationSignBlockEntity::new,
            ModBlocks.LARGE_ROAD_DIRECTION_SIGN.get(), ModBlocks.HIGHWAY_DIRECTION_SIGN.get(), ModBlocks.ROAD_DIRECTION_SIGN.get(), ModBlocks.VARIABLE_SPEED_SIGN.get()).build(null));

    public static final RegistrySupplier<BlockEntityType<TrafficLightBlockEntity>>
            TRAFFIC_LIGHT_BLOCK_ENTITY = BLOCK_ENTITIES.register(
            "traffic_light_block_entity",
            () -> BlockEntityType.Builder.of(
                    TrafficLightBlockEntity::create,
                    ModBlocks.TRAFFIC_LIGHT.get(),
                    ModBlocks.ILLUMINATED_POLE.get(), ModBlocks.LED_CURVED_TRAFFIC_POLE.get(), ModBlocks.LED_DOUBLE_CURVED_TRAFFIC_POLE.get(), ModBlocks.CROSSING_LIGHT.get(),
                    ModBlocks.HORIZONTAL_TRAFFIC_LIGHT.get(), ModBlocks.WARNING_LIGHT.get(), ModBlocks.DOUBLE_TRAFFIC_LIGHT.get()
            ).build(null)
    );

    public static final RegistrySupplier<BlockEntityType<LedDeviceBlockEntity>>
            LED_DEVICE_BLOCK_ENTITY = BLOCK_ENTITIES.register(
            "led_device_block_entity",
            () -> BlockEntityType.Builder.of(
                    LedDeviceBlockEntity::new,
                    ModBlocks.TRAFFIC_DISPLAY.get(), ModBlocks.LARGE_TRAFFIC_DISPLAY.get(), ModBlocks.LED_LIGHT.get()
            ).build(null)
    );

    public static final RegistrySupplier<BlockEntityType<TrafficLightControllerBlockEntity>>
            TRAFFIC_LIGHT_CONTROLLER_BLOCK_ENTITY = BLOCK_ENTITIES.register(
            "traffic_light_controller_block_entity",
            () -> BlockEntityType.Builder.of(
                    TrafficLightControllerBlockEntity::new,
                    ModBlocks.TRAFFIC_LIGHT_CONTROLLER.get()
            ).build(null)
    );

    public static final RegistrySupplier<BlockEntityType<TrafficLightRequestButtonBlockEntity>>
            TRAFFIC_LIGHT_REQUEST_BUTTON_BLOCK_ENTITY = BLOCK_ENTITIES.register(
            "traffic_light_request_button_block_entity",
            () -> BlockEntityType.Builder.of(
                    TrafficLightRequestButtonBlockEntity::new,
                    ModBlocks.TRAFFIC_LIGHT_REQUEST_BUTTON.get()
            ).build(null)
    );

    public static final RegistrySupplier<BlockEntityType<ColoredBlockEntity>>
            COLORED_BLOCK_ENTITY = BLOCK_ENTITIES.register(
            "colored_block_entity",
            () -> BlockEntityType.Builder.of(
                    ColoredBlockEntity::new,
                    ModBlocks.COLORED_BLOCKS.stream()
                            .map(RegistrySupplier::get)
                            .toArray(Block[]::new)
            ).build(null)
    );

    public static final RegistrySupplier<BlockEntityType<EmptyBlockEntity>>
            EMPTY_BLOCK_ENTITY = BLOCK_ENTITIES.register(
            "road_salt_block_entity",
            () -> BlockEntityType.Builder.of(
                    EmptyBlockEntity::new,
                    ModBlocks.ROAD_SALT.get()
            ).build(null)
    );

    public static final RegistrySupplier<BlockEntityType<StreetLampBlockEntity>>
            STREET_LAMP_BLOCK_ENTITY = BLOCK_ENTITIES.register(
            "street_lamp_block_entity",
            () -> BlockEntityType.Builder.of(
                    StreetLampBlockEntity::new,
                    ModBlocks.STREET_LAMP.get(),
                    ModBlocks.DOUBLE_STREET_LAMP.get(),
                    ModBlocks.SMALL_DOUBLE_STREET_LAMP.get(),
                    ModBlocks.FLUORESCENT_TUBE_LAMP.get()
            ).build(null)
    );

    public static final RegistrySupplier<BlockEntityType<TownSignBlockEntity>>
            TOWN_SIGN_BLOCK_ENTITY = BLOCK_ENTITIES.register(
            "town_sign_block_entity",
            () -> BlockEntityType.Builder.of(
                    TownSignBlockEntity::new,
                    ModBlocks.TOWN_SIGN.get()
            ).build(null)
    );

    public static final RegistrySupplier<BlockEntityType<StreetSignBlockEntity>>
            STREET_SIGN_BLOCK_ENTITY = BLOCK_ENTITIES.register(
            "street_sign_block_entity",
            () -> BlockEntityType.Builder.of(
                    StreetSignBlockEntity::new,
                    ModBlocks.STREET_SIGN.get()
            ).build(null)
    );

    public static final RegistrySupplier<BlockEntityType<HouseNumberSignBlockEntity>>
            HOUSE_NUMBER_SIGN_BLOCK_ENTITY = BLOCK_ENTITIES.register(
            "house_number_sign_block_entity",
            () -> BlockEntityType.Builder.of(
                    HouseNumberSignBlockEntity::new,
                    ModBlocks.HOUSE_NUMBER_SIGN.get()
            ).build(null)
    );

    public static final RegistrySupplier<BlockEntityType<TrafficSignBlockEntity>>
            TRAFFIC_SIGN_BLOCK_ENTITY = BLOCK_ENTITIES.register(
            "traffic_sign_block_entity",
            () -> BlockEntityType.Builder.of(
                    TrafficSignBlockEntity::new,
                    ModBlocks.TRAFFIC_SIGN.get(),
                    ModBlocks.DOUBLE_TRAFFIC_SIGN.get()
            ).build(null)
    );

    public static void register() {
        BLOCK_ENTITIES.register();
    }
}
