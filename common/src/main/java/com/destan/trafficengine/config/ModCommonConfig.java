package com.destan.trafficengine.config;

import com.destan.trafficengine.TrafficEngine;
import net.minecraftforge.common.ForgeConfigSpec;

public class ModCommonConfig {
    private static final int DEFAULT_ROAD_WIDTH_LIMIT = 21;

    public static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    

    public static final ForgeConfigSpec.ConfigValue<Integer> ROAD_BUILDER_MAX_ROUTE;
    public static final ForgeConfigSpec.ConfigValue<Integer> ROAD_BUILDER_MAX_ROAD_WIDTH;
    public static final ForgeConfigSpec.ConfigValue<Double> ROAD_BUILDER_MAX_SLOPE;

    public static final ForgeConfigSpec.ConfigValue<Integer> ROAD_SALT_PRESERVATION;
    public static final ForgeConfigSpec.ConfigValue<Integer> ROAD_SALT_RANGE;
    public static final ForgeConfigSpec.ConfigValue<Integer> ROAD_SALT_SPEED;
    public static final ForgeConfigSpec.ConfigValue<Boolean> ROAD_SALT_DAMAGE;

    public static int roadBuilderWidthLimit() {
        int limit = ROAD_BUILDER_MAX_ROAD_WIDTH.get();
        return limit == 9 ? DEFAULT_ROAD_WIDTH_LIMIT : limit;
    }

    static {
        BUILDER.push(TrafficEngine.MOD_ID + "_common_config");
        
            
        
            

        ROAD_BUILDER_MAX_ROUTE = BUILDER.comment("Total horizontal length of the selected road segments. (Default: 256)")
            .defineInRange("road_construction_tool.max_route_length", 256, 0, 256);

        ROAD_BUILDER_MAX_ROAD_WIDTH = BUILDER.comment("Max total road width in blocks, across all lanes. A legacy value of 9 uses the current default (21).")
            .defineInRange("road_construction_tool.max_width", DEFAULT_ROAD_WIDTH_LIMIT, 1, 31);
        
        ROAD_BUILDER_MAX_SLOPE = BUILDER.comment("Max slope of roads built by the road construction tool. (Default: 4.0)")
            .define("road_construction_tool.max_slope", 4.0D);
        

        ROAD_SALT_PRESERVATION = BUILDER.comment("How quickly road salt should be used up. Set to -1 to disable (road salt always persists). Higher values increase durability. (Default: 64)")
            .defineInRange("gameplay.road_salt.preservation", 100, -1, Short.MAX_VALUE);
        ROAD_SALT_RANGE = BUILDER.comment("The range of road salt in which snow melts. (Default: 3)")
            .defineInRange("gameplay.road_salt.range", 3, 1, 8);
        ROAD_SALT_SPEED = BUILDER.comment("The base speed of the road salt. (Default: 100)")
            .defineInRange("gameplay.road_salt.speed", 100, 1, Short.MAX_VALUE);            
        ROAD_SALT_DAMAGE = BUILDER.comment("Whether road salt should damage the environment. (Default: ON)")
            .define("gameplay.road_salt.enable_environmental_damage", true);

        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
