package com.destan.trafficengine.client.screen;

import com.destan.trafficengine.block.data.RoadType;
import com.destan.trafficengine.client.gui.TEChrome;
import com.destan.trafficengine.client.gui.TEText;
import com.destan.trafficengine.client.gui.TrafficEngineScreen;
import com.destan.trafficengine.client.gui.components.TEButton;
import com.destan.trafficengine.item.RoadConstructionPlan;
import com.destan.trafficengine.item.RoadConstructionPlan.Point;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import com.destan.trafficengine.client.gui.components.TEPanel;
import com.destan.trafficengine.client.gui.theme.TEColors;
import com.destan.trafficengine.config.ModCommonConfig;
import com.destan.trafficengine.data.WorldLocation;
import com.destan.trafficengine.item.RoadConstructionTool;
import com.destan.trafficengine.network.NetworkDirection;
import com.destan.trafficengine.network.packets.cts.RoadBuilderBuildRoadPacket;
import com.destan.trafficengine.network.packets.cts.RoadBuilderDataPacket;
import com.destan.trafficengine.network.packets.cts.RoadBuilderResetPacket;
import com.destan.trafficengine.network.packets.cts.RoadBuilderUndoPacket;
import com.destan.trafficengine.registry.ModNetworkManager;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public class RoadConstructionToolScreen extends TrafficEngineScreen {
    private static final int WINDOW_WIDTH = 504, WINDOW_HEIGHT = 362;
    private static final int PADDING = 12, GAP = 6, CONTENT_WIDTH = WINDOW_WIDTH - PADDING * 2;
    private static final int MAP_WIDTH = 230, MAP_HEIGHT = 104, MATERIAL_ICON_SIZE = 12;
    private static final Component RESOURCES = text("resources");
    private static final Component HELP_TITLE = text("help_title"), HELP = text("help");
    private static final Component SELECT_POINTS = text("select_points"), NO_CHANGES = text("no_changes");
    private static final Component CREATIVE = text("creative_resources");
    private final RoadConstructionTool tool;
    private final List<WorldLocation> path;
    private final Map<RoadType, TEButton> materials = new EnumMap<>(RoadType.class);
    private final List<Strip> strips = new ArrayList<>();
    private final int[] px = new int[RoadConstructionPlan.MAX_POINTS], py = new int[RoadConstructionPlan.MAX_POINTS];
    private record Strip(int x, int y, int right, int color) {}

    private byte roadWidth;
    private final int maxWidth;
    private int lanes, laneWidth;
    private boolean showHelp;
    private boolean angular, grade, replaceExisting, automaticMarkings, dirtyPlan, closeHandled, validRoute, hasChanges;
    private RoadType roadType;
    private double uiScale;
    private final Component[] positions = new Component[RoadConstructionPlan.MAX_POINTS];
    private boolean settingsChanged;
    private Component routeSummary, total, laneLabel, widthLabel, hint;
    private int blocksNeeded, slopesNeeded;
    private ItemStack blockIcon, slopeIcon;
    private int inventoryRevision = -1;
    private Component costStatus = SELECT_POINTS, blocksCost = Component.empty(), slopesCost = Component.empty();
    private int blockColor, slopeColor;
    private TEButton build, fewer, more, narrower, wider, remove, clear;

    public RoadConstructionToolScreen(ItemStack stack) {
        super(text("title"));
        tool = (RoadConstructionTool)stack.getItem();
        var tag = RoadConstructionTool.settings(stack);
        path = RoadConstructionTool.points(tag);
        maxWidth = ModCommonConfig.roadBuilderWidthLimit();
        int width = Math.max(1, Math.min(maxWidth, tag.getByte(RoadConstructionTool.NBT_ROAD_WIDTH)));
        lanes = Math.max(1, Math.min(8, tag.getInt(RoadConstructionTool.LANES)));
        if (width % lanes != 0) lanes = 1;
        settingsChanged = width != tag.getByte(RoadConstructionTool.NBT_ROAD_WIDTH);
        laneWidth = width / lanes;
        angular = tag.getBoolean(RoadConstructionTool.ANGULAR);
        grade = tag.getBoolean(RoadConstructionTool.GRADE);
        automaticMarkings = tag.getBoolean(RoadConstructionTool.AUTOMATIC_MARKINGS);
        replaceExisting = tag.getBoolean(RoadConstructionTool.NBT_REPLACE_BLOCKS);
        roadType = RoadType.getRoadTypeByIndex(tag.getInt(RoadConstructionTool.NBT_ROAD_TYPE));
        if (roadType == RoadType.NONE) roadType = RoadConstructionTool.DEFAULT_ROAD_TYPE;
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("gui.trafficengine.road_builder." + key, arguments);
    }

    private Component replaceLabel() {
        return text("replace_blocks").copy().append(" · ").append(replaceExisting
            ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF);
    }

    private Component markingsLabel() {
        return text("automatic_markings").copy().append(" · ").append(automaticMarkings
            ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF);
    }

    private TEButton step(int x, int y, boolean count, int delta) {
        TEButton button = new TEButton(x, top + y, 24, 20, Component.literal(delta > 0 ? "+" : "−"), b -> {
            settingsChanged = true;
            if (count) lanes += delta;
            else laneWidth += delta;
            refreshWidth();
        });
        button.setTooltip(Tooltip.create(text(count ? "lanes" : "lane_width")));
        return addRenderableWidget(button);
    }

    private void refreshWidth() {
        roadWidth = (byte)(lanes * laneWidth);
        total = text("total", roadWidth, maxWidth);
        laneLabel = text("lanes").copy().append("  ·  " + lanes);
        widthLabel = text("lane_width").copy().append("  ·  " + laneWidth);
        fewer.active = lanes > 1;
        more.active = lanes < 8 && (lanes + 1) * laneWidth <= maxWidth;
        narrower.active = laneWidth > 1;
        wider.active = lanes * (laneWidth + 1) <= maxWidth;
        dirtyPlan = true;
    }

    @Override protected void init() {
        uiScale = Math.min(1.0, Math.min(width / (WINDOW_WIDTH + 12.0), height / (WINDOW_HEIGHT + 12.0)));
        windowWidth = WINDOW_WIDTH;
        windowHeight = WINDOW_HEIGHT;
        left = ((int)(width / uiScale) - WINDOW_WIDTH) / 2;
        top = ((int)(height / uiScale) - WINDOW_HEIGHT) / 2;
        int x = left + PADDING, controls = x + 260;
        remove = addRenderableWidget(new TEButton(x + 8, top + 182, 112, 20, text("pop"),
            b -> delete(path.size() - 1)));
        clear = addRenderableWidget(new TEButton(x + 126, top + 182, 112, 20, text("clear"), b -> delete(-1)));
        remove.setTooltip(Tooltip.create(text("edit_hint")));
        fewer = step(controls, 66, true, -1);
        more = step(controls + 188, 66, true, 1);
        narrower = step(controls, 91, false, -1);
        wider = step(controls + 188, 91, false, 1);
        refreshWidth();
        addRenderableWidget(new TEButton(controls, top + 120, 212, 24, text(angular ? "straight" : "smooth"), b -> {
            settingsChanged = true;
            angular = !angular;
            b.setMessage(text(angular ? "straight" : "smooth"));
            dirtyPlan = true;
        }));
        addRenderableWidget(new TEButton(controls, top + 149, 212, 24, text(grade ? "grade" : "flat"), b -> {
            settingsChanged = true;
            grade = !grade;
            b.setMessage(text(grade ? "grade" : "flat"));
            dirtyPlan = true;
        }));
        addRenderableWidget(new TEButton(controls, top + 178, 103, 24, replaceLabel(), button -> {
            settingsChanged = true;
            replaceExisting = !replaceExisting;
            button.setMessage(replaceLabel());
            dirtyPlan = true;
        })).setTooltip(Tooltip.create(text("tooltip.replace_blocks")));
        var markings = new TEButton(controls + 109, top + 178, 103, 24, markingsLabel(), button -> {
            settingsChanged = true;
            automaticMarkings = !automaticMarkings;
            button.setMessage(markingsLabel());
            ((TEButton)button).setSelected(automaticMarkings);
            dirtyPlan = true;
        }).selected(automaticMarkings);
        addRenderableWidget(markings).setTooltip(Tooltip.create(text("tooltip.automatic_markings")));

        materials.clear();
        int tile = (CONTENT_WIDTH - GAP * 3) / 4 - 6;
        for (RoadType type : RoadType.values()) {
            if (type == RoadType.NONE) continue;
            int index = materials.size();
            int row = index / 4;
            int rowWidth = (4 - row) * (tile + GAP) - GAP;
            int px = x + (CONTENT_WIDTH - rowWidth) / 2 + (index % 4) * (tile + GAP);
            ItemStack icon = new ItemStack(type.getBlock());
            var button = new TEButton(px, top + 218 + row * 32, tile, 29, icon.getHoverName(), pressed -> {
                if (roadType == type) return;
                settingsChanged = true;
                materials.get(roadType).setSelected(false);
                roadType = type;
                materials.get(type).setSelected(true);
                dirtyPlan = true;
            }) {
                @Override protected void renderLabel(GuiGraphics g, int color) {
                    renderMaterialIcon(g, icon, getX() + (width - MATERIAL_ICON_SIZE) / 2, getY() + 2);
                    center(g, getMessage(), getX(), getY() + 15, width, 13, color);
                }
            };
            button.setTooltip(Tooltip.create(icon.getHoverName()));
            materials.put(type, addRenderableWidget(button.selected(type == roadType)));
        }

        int footerY = top + WINDOW_HEIGHT - 30;
        int buttonWidth = (CONTENT_WIDTH - GAP * 3) / 4;
        addRenderableWidget(new TEButton(x, footerY, buttonWidth, 20, text("reset"), button -> {
            ModNetworkManager.RESET_ROAD_BUILDER.send(NetworkDirection.toServer(), new RoadBuilderResetPacket());
            closeWithoutSaving();
        })).setTooltip(Tooltip.create(text("tooltip.reset")));
        addRenderableWidget(new TEButton(x + buttonWidth + GAP, footerY, buttonWidth, 20, text("undo"), button -> {
            ModNetworkManager.ROAD_BUILDER_UNDO.send(NetworkDirection.toServer(), new RoadBuilderUndoPacket());
            onClose();
        })).setTooltip(Tooltip.create(text("tooltip.undo")));
        addRenderableWidget(new TEButton(x + 2 * (buttonWidth + GAP), footerY, buttonWidth, 20,
            CommonComponents.GUI_DONE, button -> onClose()));
        build = addRenderableWidget(new TEButton(x + CONTENT_WIDTH - buttonWidth, footerY, buttonWidth, 20,
            text("build"), button -> buildRoad(), true));
        var help = addRenderableWidget(new TEButton(left + WINDOW_WIDTH - 55, top + 8, 21, 19,
            Component.literal("?"), button -> {
                showHelp = !showHelp;
                ((TEButton)button).setSelected(showHelp);
            }));
        help.setSelected(showHelp);
        help.setTooltip(Tooltip.create(HELP_TITLE));
        addCloseButton();

        updatePlan();
    }

    private void delete(int index) {
        int action = index < 0 ? RoadBuilderResetPacket.CLEAR : RoadBuilderResetPacket.POINT + index;
        if (index < 0) path.clear();
        else path.remove(index);
        ModNetworkManager.RESET_ROAD_BUILDER.send(NetworkDirection.toServer(), new RoadBuilderResetPacket(action));
        updatePlan();
    }

    private void updatePlan() {
        dirtyPlan = false;
        blocksNeeded = slopesNeeded = 0;
        hasChanges = false;
        strips.clear();
        remove.active = clear.active = !path.isEmpty();
        routeSummary = text("summary", path.size(), 0);
        validRoute = false;
        hint = SELECT_POINTS;
        if (path.size() >= 2 && minecraft.level != null) {
            var status = RoadConstructionTool.validate(path, minecraft.level, !grade);
            if (status.noIssues()) {
                var line = RoadConstructionTool.trace(path, !angular, !grade);
                var plan = RoadConstructionTool.calculateRoad(minecraft.level, line, roadWidth, replaceExisting, automaticMarkings ? lanes : 0);
                if (plan.unloaded()) {
                    hint = Component.translatable("item.trafficengine.road_construction_tool.stopped.area_unloaded");
                } else {
                    var count = tool.countBlocksNeeded(minecraft.level, plan, roadType, minecraft.player.isCreative());
                    blocksNeeded = count.blocksCount;
                    slopesNeeded = count.slopesCount;
                    validRoute = true;
                    hasChanges = count.changed;
                    prepareMap(line, plan);
                }
            } else hint = RoadConstructionTool.selectionError(status);
        }
        blockIcon = new ItemStack(roadType.getBlock());
        slopeIcon = new ItemStack(roadType.getSlope());
        build.active = validRoute && hasChanges;
        build.setTooltip(Tooltip.create(validRoute
            ? build.active ? text("tooltip.build") : NO_CHANGES : hint));
        updateInventory();
    }

    // Compress the plan into horizontal runs once per edit. Drawing never samples the world.
    private void prepareMap(List<Point> line, RoadConstructionTool.Plan plan) {
        double x0 = Double.POSITIVE_INFINITY, z0 = x0, x1 = -x0, z1 = -x0, distance = 0;
        Point prev = line.get(0);
        for (Point p : line) {
            x0 = Math.min(x0, p.x());
            x1 = Math.max(x1, p.x());
            z0 = Math.min(z0, p.z());
            z1 = Math.max(z1, p.z());
            distance += prev.distance(p);
            prev = p;
        }
        routeSummary = text("summary", path.size(), Math.round(distance));
        for (var anchor : path) {
            x0 = Math.min(x0, anchor.x);
            x1 = Math.max(x1, anchor.x);
            z0 = Math.min(z0, anchor.z);
            z1 = Math.max(z1, anchor.z);
        }
        double scale = Math.min((MAP_WIDTH - 8) / (x1 - x0 + roadWidth + 1),
            (MAP_HEIGHT - 8) / (z1 - z0 + roadWidth + 1));
        double cx = (x1 + x0) / 2, cz = (z1 + z0) / 2;
        int[] pixels = new int[MAP_WIDTH * MAP_HEIGHT];
        for (var cell : plan.blocks()) {
            BlockPos pos = cell.pos();
            int x = Math.max(0, (int)Math.round(MAP_WIDTH / 2 + (pos.getX() - cx - .5) * scale));
            int y = Math.max(0, (int)Math.round(MAP_HEIGHT / 2 + (pos.getZ() - cz - .5) * scale));
            int endX = Math.min(MAP_WIDTH, Math.max(x + 1, (int)Math.round(MAP_WIDTH / 2 + (pos.getX() - cx + .5) * scale)));
            int endY = Math.min(MAP_HEIGHT, Math.max(y + 1, (int)Math.round(MAP_HEIGHT / 2 + (pos.getZ() - cz + .5) * scale)));
            for (int row = y; row < endY; row++) java.util.Arrays.fill(pixels, row * MAP_WIDTH + x, row * MAP_WIDTH + endX, 0xFF537C7A);
        }
        for (var marking : plan.markings().entrySet()) {
            double baseX = MAP_WIDTH / 2.0 + (marking.getKey().getX() - cx - .5) * scale;
            double baseZ = MAP_HEIGHT / 2.0 + (marking.getKey().getZ() - cz - .5) * scale;
            paintPreview(pixels, marking.getValue(), baseX, baseZ, scale);
        }
        for (int y = 0; y < MAP_HEIGHT; y++) {
            int offset = y * MAP_WIDTH;
            for (int x = 0; x < MAP_WIDTH;) {
                int color = pixels[offset + x], start = x++;
                while (x < MAP_WIDTH && pixels[offset + x] == color) x++;
                if (color != 0) strips.add(new Strip(start, y, x, color));
            }
        }
        for (int i = 0; i < path.size(); i++) {
            positions[i] = Component.literal((i + 1) + "  ·  " + path.get(i).getLocationBlockPos().toShortString());
            px[i] = MAP_WIDTH / 2 + (int)Math.round((path.get(i).x - cx) * scale);
            py[i] = MAP_HEIGHT / 2 + (int)Math.round((path.get(i).z - cz) * scale);
        }
    }

    private static void paintPreview(int[] pixels, float[] mesh, double baseX, double baseZ, double scale) {
        for (int start = 0; start < mesh.length; start += 12) {
            double minX = 1, minZ = 1, maxX = 0, maxZ = 0, centreX = 0, centreZ = 0;
            for (int corner = start; corner < start + 12; corner += 3) {
                double x = mesh[corner], z = mesh[corner + 2];
                minX = Math.min(minX, x);
                minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x);
                maxZ = Math.max(maxZ, z);
                centreX += x * .25;
                centreZ += z * .25;
            }
            boolean covered = false;
            int x0 = Math.max(0, (int)Math.floor(baseX + minX * scale));
            int z0 = Math.max(0, (int)Math.floor(baseZ + minZ * scale));
            int x1 = Math.min(MAP_WIDTH, (int)Math.ceil(baseX + maxX * scale));
            int z1 = Math.min(MAP_HEIGHT, (int)Math.ceil(baseZ + maxZ * scale));
            for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) {
                double localX = (x + .5 - baseX) / scale, localZ = (z + .5 - baseZ) / scale;
                boolean positive = false, negative = false;
                for (int corner = start; corner < start + 12; corner += 3) {
                    int next = corner == start + 9 ? start : corner + 3;
                    double cross = (mesh[next] - mesh[corner]) * (localZ - mesh[corner + 2])
                        - (mesh[next + 2] - mesh[corner + 2]) * (localX - mesh[corner]);
                    positive |= cross > 1e-7;
                    negative |= cross < -1e-7;
                }
                int pixel = z * MAP_WIDTH + x;
                if (!(positive && negative) && pixels[pixel] != 0) {
                    pixels[pixel] = TEColors.TEXT;
                    covered = true;
                }
            }
            if (!covered) {
                int x = (int)Math.floor(baseX + centreX * scale), z = (int)Math.floor(baseZ + centreZ * scale);
                if (x >= 0 && x < MAP_WIDTH && z >= 0 && z < MAP_HEIGHT && pixels[z * MAP_WIDTH + x] != 0)
                    pixels[z * MAP_WIDTH + x] = TEColors.TEXT;
            }
        }
    }

    private void updateInventory() {
        var inventory = minecraft.player.getInventory();
        inventoryRevision = inventory.getTimesChanged();
        boolean creative = minecraft.player.isCreative();
        if (!validRoute || !hasChanges) {
            costStatus = validRoute ? NO_CHANGES : hint;
            return;
        }
        int blocks = creative ? blocksNeeded : inventory.countItem(blockIcon.getItem());
        int slopes = creative ? slopesNeeded : inventory.countItem(slopeIcon.getItem());
        blockColor = blocks >= blocksNeeded ? TEColors.TEXT : TEColors.DANGER;
        slopeColor = slopes >= slopesNeeded ? TEColors.TEXT : TEColors.DANGER;
        blocksCost = creative ? Component.literal(Integer.toString(blocksNeeded)) : text("stock", blocks, blocksNeeded);
        slopesCost = creative ? Component.literal(Integer.toString(slopesNeeded)) : text("stock", slopes, slopesNeeded);
        costStatus = creative ? CREATIVE : text("inventory_resources");
    }

    @Override public void tick() {
        if (dirtyPlan) updatePlan();
        else if (inventoryRevision != minecraft.player.getInventory().getTimesChanged()) updateInventory();
    }

    private void updateStackData() {
        if (!settingsChanged) return;
        ModNetworkManager.UPDATE_ROAD_BUILDER.send(NetworkDirection.toServer(),
            new RoadBuilderDataPacket(replaceExisting, roadWidth, roadType, lanes, angular, grade, automaticMarkings));
    }

    private void buildRoad() {
        if (dirtyPlan) updatePlan();
        if (!build.active) return;
        updateStackData();
        ModNetworkManager.ROAD_BUILDER_BUILD_ROAD.send(NetworkDirection.toServer(),
            new RoadBuilderBuildRoadPacket(path.get(0), path.get(path.size() - 1), roadWidth, replaceExisting, roadType));
        closeWithoutSaving();
    }

    private void closeWithoutSaving() {
        closeHandled = true;
        onClose();
    }

    @Override public void onClose() {
        if (!closeHandled) {
            closeHandled = true;
            updateStackData();
        }
        super.onClose();
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        int index = pointAt(x / uiScale, y / uiScale);
        if (button == 1 && index >= 0) {
            delete(index);
            return true;
        }
        return super.mouseClicked(x / uiScale, y / uiScale, button);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        return super.mouseReleased(x / uiScale, y / uiScale, button);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return super.mouseDragged(x / uiScale, y / uiScale, button, dx / uiScale, dy / uiScale);
    }

    @Override public void mouseMoved(double x, double y) {
        super.mouseMoved(x / uiScale, y / uiScale);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, TEColors.OVERLAY);
        g.pose().pushPose();
        g.pose().scale((float)uiScale, (float)uiScale, 1);
        TEChrome.drawCentered(g, font, left, top, WINDOW_WIDTH, WINDOW_HEIGHT, title);
        int x = left + PADDING;
        TEPanel.draw(g, x, top + 43, 246, 167);
        int hover = pointAt(mouseX / uiScale, mouseY / uiScale);
        center(g, showHelp ? HELP_TITLE : hover >= 0 ? positions[hover] : routeSummary, x, top + 44, 246, 22, TEColors.TEXT);
        int mx = x + 8, my = top + 69;
        g.fill(mx, my, mx + MAP_WIDTH, my + MAP_HEIGHT, TEColors.FIELD);
        if (showHelp) {
            center(g, HELP, mx + 6, my + 4, MAP_WIDTH - 12, MAP_HEIGHT - 8, TEColors.TEXT);
        } else if (validRoute) {
            g.drawManaged(() -> {
                for (int i = 0; i < strips.size(); i++) {
                    Strip s = strips.get(i);
                    g.fill(mx + s.x, my + s.y, mx + s.right, my + s.y + 1, s.color);
                }
            });
            for (int i = 0; i < path.size(); i++) {
                int u = mx + px[i], v = my + py[i];
                int color = hover == i ? TEColors.DANGER : i == 0 ? TEColors.ACCENT : TEColors.TEXT;
                g.fill(u - 3, v - 3, u + 4, v + 4, TEColors.INK);
                g.fill(u - 2, v - 2, u + 3, v + 3, color);
            }
        } else center(g, hint, mx + 6, my, MAP_WIDTH - 12, MAP_HEIGHT, TEColors.MUTED);
        TEPanel.draw(g, x + 252, top + 43, 228, 167);
        center(g, total, x + 254, top + 44, 224, 21, TEColors.ACCENT);
        center(g, laneLabel, x + 284, top + 66, 164, 20, TEColors.TEXT);
        center(g, widthLabel, x + 284, top + 91, 164, 20, TEColors.TEXT);
        renderResources(g, x);
        super.render(g, (int)(mouseX / uiScale), (int)(mouseY / uiScale), partialTick);
        g.pose().popPose();
    }

    private int pointAt(double x, double y) {
        if (showHelp || !validRoute) return -1;
        int nearest = -1;
        double best = 36;
        for (int i = 0; i < path.size(); i++) {
            double dx = x - left - PADDING - 8 - px[i], dy = y - top - 69 - py[i];
            if (dx * dx + dy * dy < best) {
                best = dx * dx + dy * dy;
                nearest = i;
            }
        }
        return nearest;
    }

    private void renderResources(GuiGraphics g, int x) {
        int y = top + 289;
        TEPanel.draw(g, x, y, CONTENT_WIDTH, 35);
        if (!build.active) {
            center(g, costStatus, x, y, CONTENT_WIDTH, 35, TEColors.MUTED);
            return;
        }
        int segment = CONTENT_WIDTH / 3;
        center(g, RESOURCES, x, y + 3, segment, 14, TEColors.TEXT);
        center(g, costStatus, x, y + 17, segment, 14, TEColors.MUTED);
        renderCost(g, x + segment, y, segment, blockIcon, blocksCost, blockColor);
        renderCost(g, x + segment * 2, y, segment, slopeIcon, slopesCost, slopeColor);
    }

    private void renderCost(GuiGraphics g, int x, int y, int w, ItemStack icon, Component caption, int color) {
        int gap = 5;
        int labelWidth = Math.min(w - MATERIAL_ICON_SIZE - gap - 8,
            (int)Math.ceil(TEText.width(font, caption) * TEText.layoutScale(g)) + 2);
        int iconX = x + (w - MATERIAL_ICON_SIZE - gap - labelWidth) / 2;
        renderMaterialIcon(g, icon, iconX, y + (35 - MATERIAL_ICON_SIZE) / 2);
        TEText.drawWrappedCentered(g, font, caption, iconX + MATERIAL_ICON_SIZE + gap, y, labelWidth, 35, color);
    }

    private static void renderMaterialIcon(GuiGraphics g, ItemStack icon, int x, int y) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(MATERIAL_ICON_SIZE / 16f, MATERIAL_ICON_SIZE / 16f, 1);
        g.renderItem(icon, 0, 0);
        pose.popPose();
    }

    private void center(GuiGraphics g, Component label, int x, int y, int w, int h, int color) {
        TEText.drawWrappedCentered(g, font, label, x + 4, y, w - 8, h, color);
    }
}
