package com.destan.trafficengine.block.entity;

import com.destan.trafficengine.block.LedDeviceBlock;
import com.destan.trafficengine.block.TrafficSignPostBlock;
import com.destan.trafficengine.block.data.IColorBlockEntity;
import com.destan.trafficengine.data.PaintColor;
import com.destan.trafficengine.registry.ModBlockEntities;
import com.destan.trafficengine.block.entity.SyncedBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public class LedDeviceBlockEntity extends SyncedBlockEntity implements IColorBlockEntity {
    private static final int PIXEL_COUNT = 64;
    private int color = 0xFFFFFFFF;
    private int intervalTicks = 20;
    private String message = "";
    private String[] messageLines = {""};
    private long pixels = 0L;
    // Solid-color panels store only the existing global color in memory.
    private int[] pixelColors;
    private boolean scrolling = false;
    private int scrollSpeed = 1;
    private boolean manualEnabled = true;
    private boolean controllerEnabled = false;
    private PaintColor paintColor = PaintColor.NONE;

    public LedDeviceBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.LED_DEVICE_BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        color = tag.contains("color") ? tag.getInt("color") : 0xFFFFFFFF;
        intervalTicks = tag.contains("interval") ? Math.max(2, tag.getInt("interval")) : 20;
        message = tag.contains("message") ? tag.getString("message") : "";
        if ("TRAFFICENGINE|BY DESTAN".equals(message)) message = "";
        messageLines = message.split("\\|", -1);
        scrolling = tag.getBoolean("scrolling");
        scrollSpeed = Mth.clamp(tag.contains("scroll_speed") ? tag.getInt("scroll_speed") : 1, 1, 3);
        pixels = tag.contains("pixels") ? tag.getLong("pixels") : 0L;
        applyPixelColors(tag.getIntArray("pixel_colors"));
        manualEnabled = !tag.contains("manual_enabled") || tag.getBoolean("manual_enabled");
        controllerEnabled = tag.getBoolean("controller_enabled");
        paintColor = tag.contains("paint_color") ? PaintColor.getByIndex(tag.getInt("paint_color")) : PaintColor.NONE;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        tag.putInt("color", color);
        tag.putInt("interval", intervalTicks);
        tag.putBoolean("scrolling", scrolling);
        tag.putInt("scroll_speed", scrollSpeed);
        tag.putString("message", message);
        tag.putLong("pixels", pixels);
        tag.putIntArray("pixel_colors", pixelColors != null ? pixelColors : getPixelColors());
        tag.putBoolean("manual_enabled", manualEnabled);
        tag.putBoolean("controller_enabled", controllerEnabled);
        tag.putInt("paint_color", paintColor.getIndex());
        super.saveAdditional(tag, provider);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, LedDeviceBlockEntity blockEntity) {
        if (level.isClientSide || level.getGameTime() % 20 != 0) return;
        BlockState mounted = LedDeviceBlock.resolveMount(state, level, pos);
        if (mounted != state) {
            level.setBlockAndUpdate(pos, mounted);
            state = level.getBlockState(pos);
        }
        LedDeviceBlock.ensureDisplayParts(level, pos, state);
    }

    public boolean isActive() {
        return manualEnabled || controllerEnabled || (level != null && level.hasNeighborSignal(worldPosition));
    }

    public boolean isLit() {
        return isActive();
    }

    public void configure(int color, int intervalTicks, String message, long pixels, int[] pixelColors, boolean enabled) {
        this.color = 0xFF000000 | (color & 0xFFFFFF);
        this.intervalTicks = Mth.clamp(intervalTicks, 2, 1200);
        int slots = ((LedDeviceBlock)getBlockState().getBlock()).getDeviceType().getMessageSlots();
        int maxMessageLength = slots * 96 + Math.max(0, slots - 1);
        this.message = message == null ? "" : message.substring(0, Math.min(maxMessageLength, message.length()));
        this.messageLines = this.message.split("\\|", -1);
        this.pixels = pixels;
        applyPixelColors(pixelColors);
        this.manualEnabled = enabled;
        notifyUpdate();
    }

    public boolean isScrolling() { return scrolling; }
    public int getScrollSpeed() { return scrollSpeed; }
    public void setScrolling(boolean enabled, int speed) { scrolling=enabled;scrollSpeed=Mth.clamp(speed,1,3);notifyUpdate(); }

    private void applyPixelColors(int[] values) {
        // Legacy panels have only a global color and a bit mask.
        if (values != null && values.length == PIXEL_COUNT) {
            int uniform = opaque(color);
            for (int value : values) {
                if (opaque(value) == uniform) continue;
                int[] palette = values.clone();
                for (int i = 0; i < palette.length; i++) palette[i] = opaque(palette[i]);
                pixelColors = palette;
                return;
            }
        }
        pixelColors = null;
    }

    private static int opaque(int argb) {
        return 0xFF000000 | argb;
    }

    public int[] getPixelColors() {
        if (pixelColors != null) return pixelColors.clone();
        int[] palette = new int[PIXEL_COUNT];
        java.util.Arrays.fill(palette, opaque(color));
        return palette;
    }

    public int getPixelColor(int index) {
        return pixelColors == null ? opaque(color) : pixelColors[index];
    }
    public int getLedColor() { return color; }
    public int getIntervalTicks() { return intervalTicks; }
    public String getMessage() { return message; }
    public String[] getMessageLines() { return messageLines; }
    public long getPixels() { return pixels; }
    public boolean isManualEnabled() { return manualEnabled; }
    public void setManualEnabled(boolean value) { manualEnabled = value; notifyUpdate(); }
    @Override public PaintColor getColor() { return paintColor; }
    @Override public void setColor(PaintColor value) {
        paintColor = value;
        if (value != PaintColor.NONE) {
            color = value.getTextureColor().getAsARGB();
            applyPixelColors(null);
        }
        notifyUpdate();
    }
    public void setControllerEnabled(boolean value) {
        if (controllerEnabled != value) {
            controllerEnabled = value;
            notifyUpdate();
        }
    }
}
