package com.destan.trafficengine.client.ber;

import com.destan.trafficengine.client.ber.RenderContext;
import com.destan.trafficengine.client.ber.RotatableBlockEntityRenderer;
import com.destan.trafficengine.block.TrafficLightBlock;
import com.destan.trafficengine.block.SignalLedBlock;
import com.destan.trafficengine.block.data.SignalLayout;
import com.destan.trafficengine.block.HorizontalTrafficLightBlock;
import com.destan.trafficengine.block.data.TrafficLightColor;
import com.destan.trafficengine.block.data.TrafficLightIcon;
import com.destan.trafficengine.block.data.TrafficLightType;
import com.destan.trafficengine.block.entity.TrafficLightBlockEntity;
import com.destan.trafficengine.client.TrafficLightTextureManager;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;
import com.mojang.math.Axis;

import java.util.Map;

public class TrafficLightBlockEntityRenderer extends RotatableBlockEntityRenderer<TrafficLightBlockEntity> {

    private static final Map<String, Long> startTimes = BufferedTimerProperties.boundedMap(BufferedTimerProperties.PHASE_LIMIT);
    private static final Map<String, Long> knownDurations = BufferedTimerProperties.boundedMap(BufferedTimerProperties.PHASE_LIMIT);
    private static final Map<String, Integer> lastColorMap = BufferedTimerProperties.boundedMap(BufferedTimerProperties.LIGHT_LIMIT);
    private static final Map<String, Long> lastLitTimes = BufferedTimerProperties.boundedMap(BufferedTimerProperties.LIGHT_LIMIT);
    private static final long BLINK_HOLD_TICKS = 40L;

    private static boolean cacheLoaded = false;
    private static final BufferedTimerProperties timerPersistence = new BufferedTimerProperties(
        () -> net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("config/te_timers.properties"), knownDurations);

    private final HorizontalTrafficLightBlockEntityRenderer horizontalRenderer; // YENİ EKLENEN SATIR

    public TrafficLightBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
        this.horizontalRenderer = new HorizontalTrafficLightBlockEntityRenderer(context); // YENİ EKLENEN SATIR
    }

    private static final int[] DIGIT_SEGMENTS = {
            0b0111111, 0b0000110, 0b1011011, 0b1001111, 0b1100110,
            0b1101101, 0b1111101, 0b0000111, 0b1111111, 0b1101111
    };

    private static void loadCache() { timerPersistence.load(); }
    private static void saveCache(String key, long duration) { timerPersistence.remember(key, duration); }
    public static void flushTimerCache() { timerPersistence.flush(false); }

    public static void clearRuntimeCache() {
        TrafficLightTextureManager.clearStencilCache();
        timerPersistence.flush(true);
        startTimes.clear();
        knownDurations.clear();
        lastColorMap.clear();
        lastLitTimes.clear();
        timerPersistence.reset();
        cacheLoaded = false;
    }

    private static void drawRect(VertexConsumer vc, PoseStack poseStack, float x, float y, float w, float h, int color) {
        Matrix4f m = poseStack.last().pose();
        int a = (color >> 24) & 0xFF;
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;

        vc.vertex(m, x, y, 0).color(r, g, b, a).endVertex();
        vc.vertex(m, x + w, y, 0).color(r, g, b, a).endVertex();
        vc.vertex(m, x + w, y + h, 0).color(r, g, b, a).endVertex();
        vc.vertex(m, x, y + h, 0).color(r, g, b, a).endVertex();

        vc.vertex(m, x + w, y, 0).color(r, g, b, a).endVertex();
        vc.vertex(m, x, y, 0).color(r, g, b, a).endVertex();
        vc.vertex(m, x, y + h, 0).color(r, g, b, a).endVertex();
        vc.vertex(m, x + w, y + h, 0).color(r, g, b, a).endVertex();
    }

    private static void renderDigit(PoseStack poseStack, VertexConsumer vc, int digit, float width, float height, float thickness, int color) {
        if (digit < 0 || digit > 9) return;
        int mask = DIGIT_SEGMENTS[digit];
        float mid = height / 2.0f;

        if ((mask & 0b0000001) != 0) drawRect(vc, poseStack, 0, 0, width, thickness, color);
        if ((mask & 0b0000010) != 0) drawRect(vc, poseStack, width - thickness, 0, thickness, mid, color);
        if ((mask & 0b0000100) != 0) drawRect(vc, poseStack, width - thickness, mid, thickness, mid, color);
        if ((mask & 0b0001000) != 0) drawRect(vc, poseStack, 0, height - thickness, width, thickness, color);
        if ((mask & 0b0010000) != 0) drawRect(vc, poseStack, 0, mid, thickness, mid, color);
        if ((mask & 0b0100000) != 0) drawRect(vc, poseStack, 0, 0, thickness, mid, color);
        if ((mask & 0b1000000) != 0) drawRect(vc, poseStack, 0, mid - thickness / 2.0f, width, thickness, color);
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
        BlockState state = graphics.blockEntity() == null ? null : graphics.blockEntity().getBlockState();
        if (state != null && state.getBlock() instanceof com.destan.trafficengine.block.LedCurvedPoleBlock pole) {
            renderArm(graphics, pole.cellCount() == 10);
            return;
        }
        if (state != null && state.getBlock() instanceof SignalLedBlock module) {
            renderModule(graphics, module, state.getValue(TrafficLightBlock.MODEL).ordinal());
            return;
        }
        boolean diagonal = state != null
            && !(state.getBlock() instanceof HorizontalTrafficLightBlock)
            && state.hasProperty(TrafficLightBlock.DIAGONAL)
            && state.getValue(TrafficLightBlock.DIAGONAL);

        if (diagonal) {
            graphics.poseStack().pushPose();
            graphics.poseStack().translate(8.0f, 8.0f, 8.0f);
            graphics.poseStack().mulPose(Axis.YP.rotationDegrees(-45.0f));
            graphics.poseStack().translate(-8.0f, -8.0f, -8.0f);
        }

        try {
            renderOriented(graphics, graphics.blockEntity(), pPartialTick);
            if(graphics.blockEntity() instanceof com.destan.trafficengine.block.entity.DoubleTrafficLightBlockEntity light) {
                graphics.poseStack().pushPose();
                graphics.poseStack().translate(8,8,8);graphics.poseStack().mulPose(Axis.YP.rotationDegrees(180));graphics.poseStack().translate(-8,-8,-8);
                renderOriented(graphics,light.face(1),pPartialTick);
                graphics.poseStack().popPose();
            }
        } finally {
            if (diagonal) {
                graphics.poseStack().popPose();
            }
        }
    }

    // Paired outer and inner edge points from the mast's side quads, in master-local units.
    private static final float[] ARM = {
        11.06585f, 7.63592f, 16f, 7f, 16f, 9f, 11.56981f, 9.57139f,
        6.33894f, 9.51234f, 10.29346f, 7.94254f, 10.87084f, 9.84904f, 7.29225f, 11.27052f,
        10.29346f, 7.94254f, 11.06585f, 7.63592f, 11.56981f, 9.57139f, 10.87084f, 9.84904f,
        2.00796f, 12.54191f, 6.33894f, 9.51234f, 7.29225f, 11.27052f, 3.32467f, 14.04732f,
        -0.7604f, 15.35054f, 2.00796f, 12.54191f, 3.32467f, 14.04732f, 0.7604f, 16.64946f,
        -1.76522f, 16.59459f, -0.7604f, 15.35054f, 0.7604f, 16.64946f, -0.17591f, 17.80871f,
        -4.84595f, 21.50775f, -2.25241f, 17.37157f, -0.63273f, 18.53748f, -3.0646f, 22.41703f,
        -2.25241f, 17.37157f, -1.76522f, 16.59459f, -0.17591f, 17.80871f, -0.63273f, 18.53748f,
        -7.12652f, 27.09218f, -4.84595f, 21.50775f, -3.0646f, 22.41703f, -5.2197f, 27.69556f,
        -8.5275f, 33.13714f, -8.27477f, 32.04666f, -6.31018f, 32.40176f, -6.5502f, 33.4376f,
        -8.27477f, 32.04666f, -7.12652f, 27.09218f, -5.2197f, 27.69556f, -6.31018f, 32.40176f,
        -9f, 39.41641f, -8.5275f, 33.13714f, -6.5502f, 33.4376f, -7f, 39.41641f,
        -9f, 48f, -9f, 39.41641f, -7f, 39.41641f, -7f, 48f,
        -9f, 55f, -9f, 48f, -7f, 48f, -7f, 55f,
        -9f, 57f, -9f, 55f, -7f, 55f, -7f, 57f,
        -9f, 64f, -9f, 57f, -7f, 57f, -7f, 64f
    };

    private static final float[] THIN_CHANNEL = stripVertices(.275f);
    private static final float[] WIDE_CHANNEL = stripVertices(.07f);
    private static final float[] THIN_ARM = stripVertices(.35f);
    private static final float[] WIDE_ARM = stripVertices(.15f);

    private static float[] stripVertices(float inset) {
        float[] vertices = new float[ARM.length];
        for (int i = 0; i < ARM.length; i += 8) {
            for (int v = 0; v < 4; v++) {
                int p = i + v * 2, opposite = i + 6 - v * 2;
                vertices[p] = ARM[p] + (ARM[opposite] - ARM[p]) * inset;
                vertices[p + 1] = ARM[p + 1] + (ARM[opposite + 1] - ARM[p + 1]) * inset;
            }
        }
        return vertices;
    }

    @Override
    public boolean shouldRenderOffScreen(TrafficLightBlockEntity entity) {
        return entity.getBlockState().getBlock() instanceof com.destan.trafficengine.block.LedCurvedPoleBlock;
    }

    private static void renderArm(RenderContext<TrafficLightBlockEntity> graphics, boolean twin) {
        TrafficLightBlockEntity light = graphics.blockEntity();
        int rgb = light.ledColor();
        boolean wide = light.wideStrip();
        VertexConsumer buffer = graphics.multiBufferSource().getBuffer(RenderType.gui());
        Matrix4f matrix = graphics.poseStack().last().pose();
        // Both arms face the same side in master coordinates. The reverse is bare metal.
        drawArmStrip(matrix, buffer, twin, wide ? WIDE_CHANNEL : THIN_CHANNEL, 6.986f, 0xFF090A0C);
        if (rgb != 0) drawArmStrip(matrix, buffer, twin, wide ? WIDE_ARM : THIN_ARM, 6.97f, light.getLedSettings().tint(rgb));
    }

    private static void drawArmStrip(Matrix4f matrix, VertexConsumer buffer, boolean twin, float[] vertices,
                                     float x, int tint) {
        for (int arm = 0; arm < (twin ? 2 : 1); arm++) {
            for (int i = 0; i < vertices.length; i += 8) {
                for (int v = 0; v < 4; v++) {
                    int j = i + (arm == 0 ? v : 3 - v) * 2;
                    float y = vertices[j];
                    float z = arm == 1 ? 16 - vertices[j + 1] : vertices[j + 1];
                    buffer.vertex(matrix, x, y, z).color(tint >> 16 & 255, tint >> 8 & 255, tint & 255, 255).endVertex();
                }
            }
        }
    }

    // Only the portions outside the baked pole need a channel. Keep the edges coplanar without overlap.
    private static void drawChannel(VertexConsumer buffer, PoseStack pose, float x, float width,
                                    float y, float length, boolean foot, boolean lit) {
        final int black = 0xFF090A0C;
        float rim = width < 1 ? .15f : .16f;
        if (lit) {
            drawRect(buffer, pose, x - rim, y, rim, length, black);
            drawRect(buffer, pose, x + width, y, rim, length, black);
            if (foot) drawRect(buffer, pose, x, y + length - .25f, width, .25f, black);
        } else drawRect(buffer, pose, x - rim, y, width + 2 * rim, length, black);
    }

    private void renderModule(RenderContext<TrafficLightBlockEntity> graphics, SignalLedBlock module, int model) {
        TrafficLightBlockEntity light = graphics.blockEntity();
        int rgb = light.ledColor();
        int span = !module.isGround() && model < 2 ? light.stripSpan() : 0;
        if (rgb == 0 && span == 0) return;
        int color = rgb == 0 ? 0 : light.getLedSettings().tint(rgb);
        PoseStack pose = graphics.poseStack();
        VertexConsumer buffer = graphics.multiBufferSource().getBuffer(RenderType.gui());
        pose.pushPose();
        if (module.isGround()) {
            pose.translate(0, 15.485f, 0);
            pose.mulPose(Axis.XP.rotationDegrees(90));
            switch (model) {
                case 0 -> drawRect(buffer, pose, 5.5f, 5.5f, 5, 5, color);
                case 1 -> {
                    drawRect(buffer, pose, 5.5f, 6.5f, 5, 3, color);
                    drawRect(buffer, pose, 6.5f, 5.5f, 3, 1, color);
                    drawRect(buffer, pose, 6.5f, 9.5f, 3, 1, color);
                }
                case 2 -> {
                    int m = SignalLedBlock.arms(light.getBlockState());
                    drawRect(buffer, pose, 7, 7, 2, 2, color);
                    if ((m & 1) != 0) drawRect(buffer, pose, 7, 9, 2, 7, color);
                    if ((m & 2) != 0) drawRect(buffer, pose, 0, 7, 7, 2, color);
                    if ((m & 4) != 0) drawRect(buffer, pose, 7, 0, 2, 7, color);
                    if ((m & 8) != 0) drawRect(buffer, pose, 9, 7, 7, 2, color);
                }
                default -> drawRect(buffer, pose, 0, 13, 16, 2, color);
            }
        } else {
            int m = SignalLedBlock.arms(light.getBlockState());
            float width = (model & 1) == 0 ? .6f : 1.4f;
            float a = 8 - width / 2;
            boolean foot = (span & TrafficLightBlockEntity.STRIP_FOOT) != 0;
            int below = span & 127;
            int above = span >>> 8;
            pose.translate(0, 0, 9.015f);
            float top = (m & 16) != 0 ? -above : a;
            float bottom = (m & 32) != 0 ? 16 + below - (foot ? .25f : 0) : 16 - a;
            if (span != 0) {
                boolean side = (m & 1) != 0;
                if (side) {
                    pose.pushPose();
                    pose.translate(9.015f, 0, -1.015f);
                    pose.mulPose(Axis.YP.rotationDegrees(90));
                }
                float x = side ? -width / 2 : a;
                if (top < 0) drawChannel(buffer, pose, x, width, top, above, false, rgb != 0);
                if (bottom > 16) drawChannel(buffer, pose, x, width, 16, below, foot, rgb != 0);
                if (side) pose.popPose();
                if (rgb == 0) {
                    pose.popPose();
                    return;
                }
            }
            if ((m & 1) == 0) {
                drawRect(buffer, pose, a, top, width, bottom - top, color);
                if ((m & 2) != 0) drawRect(buffer, pose, 0, a, a, width, color);
                if ((m & 8) != 0) drawRect(buffer, pose, 16 - a, a, a, width, color);
            }
            if ((m & 5) != 0) {
                pose.translate(9.015f, 0, -1.015f);
                pose.mulPose(Axis.YP.rotationDegrees(90));
                float left = (m & 1) != 0 ? -8 : -width / 2;
                float right = (m & 4) != 0 ? 8 : width / 2;
                drawRect(buffer, pose, left, a, right - left, width, color);
                if ((m & 1) != 0) drawRect(buffer, pose, -width / 2, top, width, bottom - top, color);
            }
        }
        pose.popPose();
    }

    private void renderOriented(RenderContext<TrafficLightBlockEntity> graphics, TrafficLightBlockEntity be, float pPartialTick) {
        if (be.getBlockState().getBlock() instanceof com.destan.trafficengine.block.WarningLightBlock) {
            WarningLightRenderer.render(graphics); return;
        }
        if (be.getBlockState().getBlock() instanceof HorizontalTrafficLightBlock) {
            this.horizontalRenderer.renderBlock(graphics, pPartialTick);
            return;
        }

        BlockState blockstate = be.getBlockState();
        SignalLayout layout = SignalLayout.of(blockstate);
        boolean isCountdown = be.getTLType() == TrafficLightType.COUNTDOWN && layout != SignalLayout.PAIR;

        boolean isRed = be.isColorEnabled(TrafficLightColor.RED, true);
        boolean isYellow = be.isColorEnabled(TrafficLightColor.YELLOW, true);
        boolean isGreen = be.isColorEnabled(TrafficLightColor.GREEN, true);

        int rawColorCode = 0;
        if (isRed && isYellow) rawColorCode = 4;
        else if (isRed) rawColorCode = 1;
        else if (isYellow) rawColorCode = 2;
        else if (isGreen) rawColorCode = 3;

        if (isCountdown && !be.hasScheduleTiming() && be.getLevel() != null) {
            String lightKey = be.getTimingKey();
            long gameTime = be.getLevel().getGameTime();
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

        int remainingSeconds = isCountdown && be.getLevel() != null && rawColorCode != 0
            ? getRealRemainingSeconds(be, rawColorCode) : -1;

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

        graphics.poseStack().pushPose();
        // New vertical lenses sit against the bezel, not on the legacy floating plane.
        float lensOffset=TrafficLightTextureManager.usesRoundLenses(blockstate.getBlock())?-0.5F:0F;
        graphics.poseStack().translate(layout.x(0) - 2, layout.y(0) + 2, 13 + lensOffset);
        TrafficLightIcon currentIcon = be.getIcon();

        int slotCount = Math.min(be.getColorSlotCount(), blockstate.getValue(TrafficLightBlock.MODEL).getLightsCount());

        // Keep the side arrow available while the centre lens shows the timer.
        int timerSlot = switch (slotCount) {
            case 4 -> layout.modular() ? 1 : 3;
            case 3 -> 1;
            case 2 -> rawColorCode == 1 ? 1 : 0;
            default -> 0;
        };
        boolean blinkOff = be.isScheduleBlinkOff();
        for (int i = 0; i < slotCount; i++) {
            TrafficLightColor slotColor = be.getColorOfSlot(i);
            boolean timer = i == timerSlot && (showTimer || isCountdown && slotCount == 1);
            boolean secondary = be.secondaryId() != 0 && layout.secondarySlot(i);
            if (!timer && slotColor != null && (secondary ? be.secondaryEnabled(slotColor)
                    : !blinkOff && be.isColorEnabled(slotColor, true))) {
                TrafficLightTextureManager.renderSlot(graphics, be, i, currentIcon, slotColor, graphics.packedLight());
            } else {
                TrafficLightTextureManager.renderSlot(graphics, be, i, currentIcon, TrafficLightColor.NONE, graphics.packedLight());
            }
            if (i + 1 < slotCount) graphics.poseStack().translate(layout.x(i + 1) - layout.x(i), layout.y(i + 1) - layout.y(i), 0);
        }
        graphics.poseStack().popPose();

        if (showTimer && isAnyLightOn && remainingSeconds > 0) {
            PoseStack pose = graphics.poseStack();
            pose.pushPose();
            pose.translate(8, layout.y(timerSlot), 14.05f + lensOffset);
            drawCountdown(pose, graphics.multiBufferSource().getBuffer(RenderType.gui()), remainingSeconds,
                activeColorHex);
            pose.popPose();
        }
    }

    /** Caller positions the origin at the centre of the unlit round lens. */
    public static void drawCountdown(PoseStack pose, VertexConsumer vc, int remainingSeconds, int activeColorHex) {
        float digitWidth = 1.6f;
        float digitHeight = 3.2f;
        float digitThickness = 0.4f;
        float digitSpacing = 0.8f;

        int value = Math.min(999, remainingSeconds);
        int divisor = value >= 100 ? 100 : value >= 10 ? 10 : 1;
        int digits = divisor == 100 ? 3 : divisor == 10 ? 2 : 1;
        int narrowDigits = 0;
        for (int place = divisor; place > 0; place /= 10) {
            if (value / place % 10 == 1) narrowDigits++;
        }
        float totalWidth = narrowDigits * digitThickness + (digits - narrowDigits) * digitWidth + (digits - 1) * digitSpacing;
        float scale = com.destan.trafficengine.client.model.TrafficLensGeometry.countdownScale(digits, narrowDigits);
        pose.scale(scale, scale, 1.0f);
        pose.translate(-totalWidth / 2.0f, -digitHeight / 2.0f, 0);
        for (int place = divisor; place > 0; place /= 10) {
            int digit = value / place % 10;
            float digitActualWidth = digit == 1 ? digitThickness : digitWidth;
            renderDigit(pose, vc, digit, digitActualWidth, digitHeight, digitThickness, activeColorHex);
            if (place > 1) pose.translate(digitActualWidth + digitSpacing, 0, 0);
        }
    }
}
