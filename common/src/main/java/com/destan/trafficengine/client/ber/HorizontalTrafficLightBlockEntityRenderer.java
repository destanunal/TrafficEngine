package com.destan.trafficengine.client.ber;

import com.destan.trafficengine.client.ber.RenderContext;
import com.destan.trafficengine.client.ber.RotatableBlockEntityRenderer;
import com.destan.trafficengine.block.TrafficLightBlock;
import com.destan.trafficengine.block.data.TrafficLightColor;
import com.destan.trafficengine.block.data.TrafficLightIcon;
import com.destan.trafficengine.block.data.TrafficLightType;
import com.destan.trafficengine.block.entity.TrafficLightBlockEntity;
import com.destan.trafficengine.client.TrafficLightTextureManager;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.RenderType;

import java.util.Map;

public class HorizontalTrafficLightBlockEntityRenderer extends RotatableBlockEntityRenderer<TrafficLightBlockEntity> {

    private static final Map<String, Long> startTimes = BufferedTimerProperties.boundedMap(BufferedTimerProperties.PHASE_LIMIT);
    private static final Map<String, Long> knownDurations = BufferedTimerProperties.boundedMap(BufferedTimerProperties.PHASE_LIMIT);
    private static final Map<String, Integer> lastColorMap = BufferedTimerProperties.boundedMap(BufferedTimerProperties.LIGHT_LIMIT);
    private static final Map<String, Long> lastLitTimes = BufferedTimerProperties.boundedMap(BufferedTimerProperties.LIGHT_LIMIT);
    private static final long BLINK_HOLD_TICKS = 40L;

    private static boolean cacheLoaded = false;
    private static final BufferedTimerProperties timerPersistence = new BufferedTimerProperties(
        () -> net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("config/te_timers_hz.properties"), knownDurations);

    public HorizontalTrafficLightBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    private static void loadCache() { timerPersistence.load(); }
    private static void saveCache(String key, long duration) { timerPersistence.remember(key, duration); }
    public static void flushTimerCache() { timerPersistence.flush(false); }

    public static void clearRuntimeCache() {
        timerPersistence.flush(true);
        startTimes.clear();
        knownDurations.clear();
        lastColorMap.clear();
        lastLitTimes.clear();
        timerPersistence.reset();
        cacheLoaded = false;
    }

    private int getRealRemainingSeconds(TrafficLightBlockEntity be, int rawColorCode) {
        if (be.hasScheduleTiming()) return be.getScheduleRemainingSeconds();
        try {
            if (!cacheLoaded) {
                loadCache();
                cacheLoaded = true;
            }

            if (be.getLevel() != null && rawColorCode != 0) {
                long currentTime = be.getLevel().getGameTime();
                String lightKey = be.getTimingKey();
                String phaseKey = be.getTimingPhaseKey(rawColorCode);

                Integer lastCol = lastColorMap.get(lightKey);
                if (lastCol == null || lastCol != rawColorCode) {
                    if (lastCol != null) {
                        String lastPhaseKey = be.getTimingPhaseKey(lastCol);
                        long startTime = startTimes.getOrDefault(lastPhaseKey, currentTime);
                        long duration = currentTime - startTime;
                        if (duration > 10) {
                            saveCache(lastPhaseKey, duration);
                        }
                    }
                    long savedStart = be.getColorPhaseStart();
                    startTimes.put(phaseKey, savedStart >= 0 && savedStart <= currentTime ? savedStart : currentTime);
                    lastColorMap.put(lightKey, rawColorCode);
                }

                Long totalTicks = knownDurations.get(phaseKey);
                if (totalTicks != null) {
                    long startTime = startTimes.getOrDefault(phaseKey, currentTime);
                    long passedTicks = Math.max(0L, currentTime - startTime);
                    if (totalTicks <= 0L) return -1;
                    long remainingTicks = totalTicks - (passedTicks % totalTicks);
                    return (int) ((remainingTicks + 19) / 20);
                }
            }
        } catch (Exception e) {
            return -1;
        }
        return -1;
    }

    @Override
    public void renderBlock(RenderContext<TrafficLightBlockEntity> graphics, float pPartialTick) {
        BlockState blockstate = graphics.blockEntity().getBlockState();
        boolean isCountdown = graphics.blockEntity().getTLType() == TrafficLightType.COUNTDOWN;

        boolean isRed = graphics.blockEntity().isColorEnabled(TrafficLightColor.RED, true);
        boolean isYellow = graphics.blockEntity().isColorEnabled(TrafficLightColor.YELLOW, true);
        boolean isGreen = graphics.blockEntity().isColorEnabled(TrafficLightColor.GREEN, true);

        int rawColorCode = 0;
        if (isRed && isYellow) rawColorCode = 4;
        else if (isRed) rawColorCode = 1;
        else if (isYellow) rawColorCode = 2;
        else if (isGreen) rawColorCode = 3;

        if (isCountdown && !graphics.blockEntity().hasScheduleTiming() && graphics.blockEntity().getLevel() != null) {
            String lightKey = graphics.blockEntity().getTimingKey();
            long gameTime = graphics.blockEntity().getLevel().getGameTime();
            if (rawColorCode != 0) {
                Long previousLit = lastLitTimes.get(lightKey);
                if (previousLit == null || previousLit.longValue() != gameTime) lastLitTimes.put(lightKey, gameTime);
            } else {
                Integer heldColor = lastColorMap.get(lightKey);
                Long lastLit = lastLitTimes.get(lightKey);
                if (heldColor != null && lastLit != null && gameTime >= lastLit && gameTime - lastLit <= BLINK_HOLD_TICKS) {
                    rawColorCode = heldColor;
                }
            }
        }

        int remainingSeconds = isCountdown && graphics.blockEntity().getLevel() != null && rawColorCode != 0
            ? getRealRemainingSeconds(graphics.blockEntity(), rawColorCode) : -1;

        int activeColorHex = 0xFFFFFFFF;
        boolean isAnyLightOn = false;
        boolean showTimer = false;

        if (isCountdown) {
            if (rawColorCode == 1) {
                activeColorHex = 0xFFFF0000;
                showTimer = true;
                isAnyLightOn = true;
            } else if (rawColorCode == 3) {
                activeColorHex = 0xFF00FF00;
                showTimer = true;
                isAnyLightOn = true;
            } else if (rawColorCode == 2 || rawColorCode == 4) {
                showTimer = false;
                isAnyLightOn = true;
            }
        }

        int slotCount = Math.min(graphics.blockEntity().getColorSlotCount(), blockstate.getValue(TrafficLightBlock.MODEL).getLightsCount());

        int timerSlotIndex = -1;
        if (isCountdown && showTimer) {
            if (slotCount == 1) {
                timerSlotIndex = 0;
            } else if (slotCount == 2) {
                // Kırmızı solda (0), Yeşil sağda (1) olduğu için
                // Kırmızı yanarken (1), sayaç yeşilin yerinde (1)
                // Yeşil yanarken (3), sayaç kırmızının yerinde (0)
                timerSlotIndex = (rawColorCode == 1) ? 1 : 0;
            } else if (slotCount == 3) {
                timerSlotIndex = 1; // Ortada
            } else if (slotCount >= 4) {
                timerSlotIndex = 3; // En sağda
            }
        }

        // Soldan Sağa çizim için başlangıç noktaları
        float startX = 1.0f;
        if (slotCount == 1) startX = 6.0f;
        else if (slotCount == 2) startX = 3.5f;
        else if (slotCount == 3) startX = 1.0f;
        else if (slotCount >= 4) startX = -1.5f;

        graphics.poseStack().pushPose();
        graphics.poseStack().translate(startX, 10.0f, 12.5f);

        TrafficLightIcon currentIcon = graphics.blockEntity().getIcon();

        // 1. IŞIKLARI ÇİZ (Artık +5.0f ile Soldan Sağa gidiyor)
        for (int i = 0; i < slotCount; i++) {
            TrafficLightColor slotColor = graphics.blockEntity().getColorOfSlot(i);
            boolean renderIcon = true;

            if (showTimer && i == timerSlotIndex) {
                renderIcon = false;
            }

            if (renderIcon && slotColor != null && graphics.blockEntity().isColorEnabled(slotColor, true) && !graphics.blockEntity().isScheduleBlinkOff()) {
                TrafficLightTextureManager.renderSlot(graphics, graphics.blockEntity(), i, currentIcon, slotColor, graphics.packedLight());
            } else {
                TrafficLightTextureManager.renderSlot(graphics, graphics.blockEntity(), i, currentIcon, TrafficLightColor.NONE, graphics.packedLight());
            }

            // Sağa doğru kaydır (+5.0f)
            graphics.poseStack().translate(5.0f, 0.0f, 0.0f);
        }
        graphics.poseStack().popPose();

        // 2. SAYACI ÇİZ
        if (showTimer && isAnyLightOn && timerSlotIndex != -1 && remainingSeconds > 0) {
            PoseStack pose = graphics.poseStack();
            pose.pushPose();
            pose.translate(startX + timerSlotIndex * 5 + 2, 8, 13.55f);
            TrafficLightBlockEntity light = graphics.blockEntity();
            TrafficLightBlockEntityRenderer.drawCountdown(pose, graphics.multiBufferSource().getBuffer(RenderType.gui()),
                remainingSeconds, activeColorHex);
            pose.popPose();
        }
    }
}
