package com.destan.trafficengine.client.screen;

import com.destan.trafficengine.client.gui.RoadAreaPreview;
import com.destan.trafficengine.client.gui.RoadLinePreview;
import com.destan.trafficengine.client.gui.ScaledTrafficEngineScreen;
import com.destan.trafficengine.client.gui.TEText;
import com.destan.trafficengine.client.gui.components.TEButton;
import com.destan.trafficengine.client.gui.components.TEPanel;
import com.destan.trafficengine.client.gui.theme.TEColors;
import com.destan.trafficengine.item.RoadCurveGeometry;
import com.destan.trafficengine.item.RoadPaintPlan;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

public class PaintBrushOptionsScreen extends ScaledTrafficEngineScreen {
    private static final String KEY = "gui.trafficengine.paint_brush.";
    private static final int WINDOW_WIDTH = 536;
    private static final int CONTENT_TOP = 46;
    private static final int CONTROL_WIDTH = 314;
    private static final int ROW_HEIGHT = 44;
    private static final int LABEL_HEIGHT = 14;
    private static final int BUTTON_HEIGHT = 22;
    private static final int BUTTON_GAP = 6;
    private static final int PAIR_WIDTH = (CONTROL_WIDTH - BUTTON_GAP) / 2;
    private static final int[] STYLE_ORDER = {RoadPaintPlan.DEFAULT_AUTO_STYLE, 1, 2, 0};
    private static final int[] POSITIONS = {1, 0, 2};

    private final PaintBrushScreen parent;
    private int controlsX, contentY, previewX, previewWidth, widthY;
    private boolean showDashGap, showPosition, showSpacing, showCenterColor;
    private RoadPaintPlan.Markings pathPreview;
    private final Component modeLabel = text("mode.title"), connectionsLabel = text("connection.title"),
            styleLabel = text("style.title"), pathLabel = text("path.title"), dashLabel = text("dash.title"),
            widthLabel = text("rows"), spacingLabel = text("curve_spacing"), previewLabel = text("preview"),
            positionLabel = text("position.title"), usageLabel = text("usage.title"), patternLabel = text("preview.pattern");
    private Component guide, connectionCaption;

    public PaintBrushOptionsScreen(PaintBrushScreen parent) {
        super(Component.translatable(KEY + "options"));
        this.parent = parent;
    }

    private static Component text(String suffix) {
        return Component.translatable(KEY + suffix);
    }

    private TEButton choice(int x, int y, int width, Component caption, boolean selected, Runnable action) {
        return addRenderableWidget(new TEButton(x, y, width, BUTTON_HEIGHT, caption, button -> {
            parent.areaStyle = 0;
            action.run();
            refreshEditor();
        }).selected(selected));
    }

    @Override protected float preferredScale() { return .94F; }

    @Override protected int minimumEditorHeight() {
        return Math.max(super.minimumEditorHeight(), footerY() + BUTTON_HEIGHT + 20);
    }

    private boolean hasDashGap() { return parent.batchPainting && parent.lineStyle == 1; }
    private boolean hasSpacing() { return parent.batchPainting && parent.lineStyle >= 0 && parent.paintWidth > 1; }
    private boolean hasCenterColor() { return hasSpacing() && RoadPaintPlan.hasCenterRow(parent.paintWidth); }
    private boolean hasPosition() {
        return parent.lineStyle >= 0 && (!parent.batchPainting || parent.pathShape == 0 && parent.paintWidth == 1);
    }

    private int widthOffset() { return CONTENT_TOP + (hasDashGap() ? 5 : 4) * ROW_HEIGHT; }

    private int previewBottom() { return previewHeight() == 94 ? 294 : hasPosition() ? 272 : 248; }

    private int footerY() {
        int lastControl = widthOffset() + (hasCenterColor() ? 2 * ROW_HEIGHT : (hasSpacing() ? ROW_HEIGHT : 0) + LABEL_HEIGHT);
        return Math.max(lastControl, previewBottom() + 8);
    }

    @Override protected void initEditor() {
        showDashGap = hasDashGap();
        showSpacing = hasSpacing();
        showCenterColor = hasCenterColor();
        showPosition = hasPosition();
        layoutWindow(WINDOW_WIDTH, footerY() + BUTTON_HEIGHT + 8);
        addCloseButton();

        controlsX = left + 16;
        contentY = top + CONTENT_TOP;
        previewX = controlsX + CONTROL_WIDTH + 18;
        previewWidth = left + windowWidth - 14 - previewX;
        widthY = top + widthOffset();
        parent.linePosition = RoadPaintPlan.normalizePosition(parent.batchPainting, parent.paintWidth,
                parent.pathShape, parent.linePosition);
        pathPreview = parent.batchPainting && parent.pathShape > 0
                ? RoadAreaPreview.curveSample(parent.pathShape, parent.paintWidth, parent.lineStyle, parent.dashGap,
                        parent.curveSpacing, parent.yellowCenter) : null;
        connectionCaption = text("connection." + (parent.lineStyle + 1));
        guide = text(!parent.batchPainting ? "usage.single" : switch (parent.pathShape) {
            case RoadCurveGeometry.CURVE -> "usage.curve";
            case RoadCurveGeometry.ROUNDABOUT -> "usage.roundabout";
            default -> "usage.batch";
        });

        int right = controlsX + PAIR_WIDTH + BUTTON_GAP;
        int y = contentY + LABEL_HEIGHT;
        choice(controlsX, y, PAIR_WIDTH, text("mode.single.short"), parent.areaStyle == 0 && !parent.batchPainting,
                () -> { parent.batchPainting = false; parent.pathShape = 0; });
        choice(right, y, PAIR_WIDTH, text("mode.batch.short"), parent.areaStyle == 0 && parent.batchPainting,
                () -> parent.batchPainting = true);
        y += ROW_HEIGHT;

        choice(controlsX, y, PAIR_WIDTH, text("connection.off.short"), parent.lineStyle < 0,
                () -> { parent.lineStyle = -1; parent.pathShape = 0; });
        choice(right, y, PAIR_WIDTH, text("connection.on.short"), parent.lineStyle >= 0, () -> {
            if (parent.lineStyle < 0) parent.lineStyle = RoadPaintPlan.DEFAULT_AUTO_STYLE;
        });
        y += ROW_HEIGHT;

        int styleWidth = (CONTROL_WIDTH - 3 * BUTTON_GAP) / STYLE_ORDER.length;
        for (int i = 0; i < STYLE_ORDER.length; i++) {
            int style = STYLE_ORDER[i];
            choice(controlsX + i * (styleWidth + BUTTON_GAP), y, styleWidth, text("style." + style),
                    parent.lineStyle == style, () -> parent.lineStyle = style).active = parent.lineStyle >= 0;
        }
        y += ROW_HEIGHT;

        int shapeWidth = (CONTROL_WIDTH - 2 * BUTTON_GAP) / 3;
        for (int i = 0; i < 3; i++) {
            int shape = i;
            choice(controlsX + i * (shapeWidth + BUTTON_GAP), y, shapeWidth, text("path." + shape),
                    parent.pathShape == shape, () -> {
                        parent.pathShape = shape;
                        if (shape > 0 && parent.lineStyle < 0) parent.lineStyle = RoadPaintPlan.DEFAULT_AUTO_STYLE;
                    }).active = parent.batchPainting;
        }

        if (showDashGap) {
            y += ROW_HEIGHT;
            choice(controlsX, y, PAIR_WIDTH, text("dash.city"), parent.dashGap == 2, () -> parent.dashGap = 2);
            choice(right, y, PAIR_WIDTH, text("dash.highway"), parent.dashGap == 4, () -> parent.dashGap = 4);
        }

        int rowWidth = (CONTROL_WIDTH - (RoadPaintPlan.MAX_WIDTH - 1) * BUTTON_GAP) / RoadPaintPlan.MAX_WIDTH;
        for (int row = 1; row <= RoadPaintPlan.MAX_WIDTH; row++) {
            int value = row;
            choice(controlsX + (row - 1) * (rowWidth + BUTTON_GAP), widthY + LABEL_HEIGHT, rowWidth,
                    Component.literal(Integer.toString(value)), parent.paintWidth == value, () -> parent.paintWidth = value)
                    .active = parent.batchPainting;
        }
        if (showSpacing) {
            int count = RoadPaintPlan.MAX_CURVE_SPACING - RoadPaintPlan.MIN_CURVE_SPACING + 1;
            int buttonWidth = (CONTROL_WIDTH - (count - 1) * BUTTON_GAP) / count;
            for (int spacing = RoadPaintPlan.MIN_CURVE_SPACING; spacing <= RoadPaintPlan.MAX_CURVE_SPACING; spacing++) {
                int value = spacing;
                int x = controlsX + (value - RoadPaintPlan.MIN_CURVE_SPACING) * (buttonWidth + BUTTON_GAP);
                choice(x, widthY + ROW_HEIGHT + LABEL_HEIGHT, buttonWidth, Component.literal(Integer.toString(value)),
                        parent.curveSpacing == value, () -> parent.curveSpacing = value);
            }
        }
        if (showCenterColor) {
            y = widthY + 2 * ROW_HEIGHT;
            choice(controlsX, y, PAIR_WIDTH, text("center.same"), !parent.yellowCenter, () -> parent.yellowCenter = false);
            choice(right, y, PAIR_WIDTH, text("center.yellow"), parent.yellowCenter, () -> parent.yellowCenter = true);
        }
        if (showPosition) {
            int positionWidth = (previewWidth - 28) / POSITIONS.length;
            for (int i = 0; i < POSITIONS.length; i++) {
                int position = POSITIONS[i];
                choice(previewX + 10 + i * (positionWidth + BUTTON_GAP), positionY() + LABEL_HEIGHT,
                        positionWidth, text("position." + position), parent.linePosition == position,
                        () -> parent.linePosition = position);
            }
        }
        addRenderableWidget(new TEButton(left + windowWidth - 106, top + footerY(), 90, BUTTON_HEIGHT,
                Component.translatable("gui.done"), button -> onClose()).primary());
    }

    private int previewHeight() {
        return parent.batchPainting && parent.paintWidth > 1 ? 94 : 46;
    }

    private int positionY() {
        return contentY + 34 + previewHeight() + 22;
    }

    private void label(GuiGraphics graphics, Component text, int y) {
        TEText.drawWrappedLeft(graphics, font, text, controlsX, y, CONTROL_WIDTH, LABEL_HEIGHT, TEColors.MUTED);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float tick) {
        beginWindow(g);
        label(g, modeLabel, contentY);
        label(g, connectionsLabel, contentY + ROW_HEIGHT);
        label(g, styleLabel, contentY + 2 * ROW_HEIGHT);
        label(g, pathLabel, contentY + 3 * ROW_HEIGHT);
        if (showDashGap) label(g, dashLabel, contentY + 4 * ROW_HEIGHT);
        TEText.drawWrappedCentered(g, font, widthLabel, controlsX, widthY, CONTROL_WIDTH, LABEL_HEIGHT, TEColors.MUTED);
        if (showSpacing)
            TEText.drawWrappedCentered(g, font, spacingLabel, controlsX, widthY + ROW_HEIGHT,
                    CONTROL_WIDTH, LABEL_HEIGHT, TEColors.MUTED);

        int panelBottom = top + previewBottom();
        TEPanel.draw(g, previewX, contentY, previewWidth, panelBottom - contentY);
        int x = previewX + 10, width = previewWidth - 20;
        TEText.drawWrappedLeft(g, font, previewLabel, x, contentY + 8, width, 16, TEColors.ACCENT);
        drawPreview(g, x, contentY + 34, width, previewHeight());
        TEText.drawWrappedLeft(g, font, connectionCaption, x, positionY() - 20, width, 16, TEColors.TEXT);
        if (showPosition)
            TEText.drawWrappedLeft(g, font, positionLabel, x, positionY(), width, LABEL_HEIGHT, TEColors.MUTED);
        int guideY = positionY() + (showPosition ? ROW_HEIGHT : 11);
        TEText.drawWrappedLeft(g, font, usageLabel, x, guideY, width, 16, TEColors.ACCENT);
        TEText.drawWrappedLeft(g, font, guide, x, guideY + 16, width, panelBottom - guideY - 22, TEColors.TEXT);
        finishWindow(g, mouseX, mouseY, tick);
    }

    private void drawPreview(GuiGraphics g, int x, int y, int width, int height) {
        if (pathPreview != null) {
            RoadAreaPreview.draw(g, pathPreview, x, y, width, height, parent.paintTint());
            return;
        }
        g.fill(x, y, x + width, y + height, 0xFF1C1E20);
        if (parent.lineStyle < 0) {
            TEText.drawWrappedCentered(g, font, patternLabel, x + 2, y + 2,
                    width - 4, height - 4, TEColors.TEXT);
            return;
        }
        RoadLinePreview.straight(g, x, y, width, height, parent.lineStyle, parent.batchPainting ? parent.paintWidth : 1,
                parent.dashGap, parent.linePosition, false, parent.paintTint(), parent.curveSpacing,
                showCenterColor && parent.yellowCenter);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
}
