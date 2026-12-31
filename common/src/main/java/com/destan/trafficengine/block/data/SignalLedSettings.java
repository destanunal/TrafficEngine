package com.destan.trafficengine.block.data;

import net.minecraft.nbt.CompoundTag;

public record SignalLedSettings(int brightness) {
    public static final SignalLedSettings DEFAULT = new SignalLedSettings(100);

    public SignalLedSettings {
        brightness = Math.max(10, Math.min(100, brightness));
    }

    public static SignalLedSettings read(CompoundTag tag) {
        return tag.contains("LedBrightness")
            ? new SignalLedSettings(tag.getInt("LedBrightness")) : DEFAULT;
    }

    public void write(CompoundTag tag) {
        tag.putInt("LedBrightness", brightness);
    }

    public int tint(int rgb) {
        int red = (rgb >> 16 & 255) * brightness / 100;
        int green = (rgb >> 8 & 255) * brightness / 100;
        int blue = (rgb & 255) * brightness / 100;
        return 0xff000000 | red << 16 | green << 8 | blue;
    }
}
