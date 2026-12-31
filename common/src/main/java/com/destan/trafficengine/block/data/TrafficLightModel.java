package com.destan.trafficengine.block.data;

import java.util.Arrays;
import java.util.function.Supplier;

import com.destan.trafficengine.client.gui.GuiIcon;
import com.destan.trafficengine.data.TranslatableEnum;
import com.destan.trafficengine.TrafficEngine;
import com.destan.trafficengine.client.ModGuiIcons;

public enum TrafficLightModel implements TranslatableEnum {
	ONE_LIGHT("single", () -> ModGuiIcons.TRAFFIC_LIGHT_1_LIGHT.getAsSprite(16, 16), 1, 9.25f, 15.75f),
	TWO_LIGHTS("double", () -> ModGuiIcons.TRAFFIC_LIGHT_2_LIGHTS.getAsSprite(16, 16), 2, 4.75f, 15.75f),
	THREE_LIGHTS("tripple", () -> ModGuiIcons.TRAFFIC_LIGHT_3_LIGHTS.getAsSprite(16, 16), 3, -0.25f, 15.75f),
	FOUR_LIGHTS("quadruple", () -> ModGuiIcons.TRAFFIC_LIGHT_4_LIGHTS.getAsSprite(16, 16), 4, -6.25f, 15.75f);
	private String name;
	private Supplier<GuiIcon> icon;
	private byte lightsCount;
	private float hitboxBottom;
	private float hitboxTop;

	private TrafficLightModel(String name, Supplier<GuiIcon> icon, int lightsCount, float hitboxBottom, float hitboxTop) {
		this.name = name;
		this.icon = icon;
		this.lightsCount = (byte)lightsCount;
		this.hitboxBottom = hitboxBottom;
		this.hitboxTop = hitboxTop;
	}

	public String getName() {
		return this.name;
	}

	public GuiIcon getIcon() {
		return icon.get();
	}

	public byte getLightsCount() {
		return this.lightsCount;
	}

	public float getHitboxBottom() {
		return hitboxBottom;
	}

	public float getHitboxTop() {
		return hitboxTop;
	}

	public float getTotalHitboxHeight() {
		return Math.abs(getHitboxTop() - getHitboxBottom());
	}

	public static TrafficLightModel getModelByLightsCount(byte lightsCount) {
		return Arrays.stream(TrafficLightModel.values()).filter(x -> x.getLightsCount() == lightsCount).findFirst().orElse(TrafficLightModel.THREE_LIGHTS);
	}

	@Override
	public String getSerializedName() {
		return name;
	}

	@Override
	public Data getTranslationData() {
		return new Data(TrafficEngine.MOD_ID, "trafficlightmodel", name);
	}

	public static byte maxRequiredSlots() {
		return (byte)Arrays.stream(TrafficLightModel.values()).mapToInt(x -> x.getLightsCount()).max().getAsInt();
	}
}
