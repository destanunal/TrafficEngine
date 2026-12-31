package com.destan.trafficengine.client.screen;

import com.destan.trafficengine.client.gui.TEText;
import java.util.ArrayList;
import java.util.List;
import com.destan.trafficengine.Constants;
import com.destan.trafficengine.block.TrafficLightBlock;
import com.destan.trafficengine.block.data.SignalLayout;
import com.destan.trafficengine.block.data.SignalLedSettings;
import com.destan.trafficengine.block.data.TrafficLightColor;
import com.destan.trafficengine.block.data.TrafficLightControlType;
import com.destan.trafficengine.block.data.TrafficLightIcon;
import com.destan.trafficengine.block.data.TrafficLightModel;
import com.destan.trafficengine.block.data.TrafficLightType;
import com.destan.trafficengine.block.entity.TrafficLightBlockEntity;
import com.destan.trafficengine.block.entity.TrafficLightControllerBlockEntity;
import com.destan.trafficengine.client.TrafficLightTextureManager;
import com.destan.trafficengine.client.ModGuiIcons;
import com.destan.trafficengine.client.gui.TrafficEngineScreen;
import com.destan.trafficengine.client.gui.components.TEButton;
import com.destan.trafficengine.client.gui.components.TESignalIcons;
import com.destan.trafficengine.client.gui.components.TECloseButton;
import com.destan.trafficengine.client.gui.components.TENumberBox;
import com.destan.trafficengine.client.gui.components.TEPanel;
import com.destan.trafficengine.client.gui.components.TEWorkbenchIcons;
import com.destan.trafficengine.client.gui.theme.TEColors;
import com.destan.trafficengine.client.widgets.trafficlight.TrafficLightConfig;
import com.destan.trafficengine.data.TrafficLightSchedule;
import com.destan.trafficengine.network.packets.cts.TrafficLightPacket;
import com.destan.trafficengine.network.packets.cts.TrafficLightSchedulePacket;
import com.destan.trafficengine.registry.ModBlocks;
import com.destan.trafficengine.registry.ModNetworkManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.destan.trafficengine.network.NetworkDirection;
import com.destan.trafficengine.util.Clipboard;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Native TE editor. Config/NBT, packets and the shared schedule editor remain unchanged. */
public class TrafficLightConfigScreen extends TrafficEngineScreen {
    private enum Tab { GENERAL, SIGNALS, CONTROL }
    private record FormLabel(Component text, int x, int y, int width, int height) {
        FormLabel(Component text, int x, int y, int width) {
            this(text, x, y, width, 12);
        }
    }

    private final TrafficLightConfig config;
    private final Component previewLabel = text("preview_label");
    private final ResourceLocation[] signalTextures = new ResourceLocation[TrafficLightModel.maxRequiredSlots()];
    private final Component invalidIdLabel = text("invalid_id");
    private boolean idEdited;
    private BlockState previewState;
    private Tab tab = Tab.GENERAL;
    private final List<TEButton> chrome = new ArrayList<>();
    private int previewTint = -1;
    private final List<AbstractWidget> form = new ArrayList<>();
    private final List<FormLabel> labels = new ArrayList<>();
    private final List<TENumberBox> numbers = new ArrayList<>();
    private TENumberBox phaseBox;
    private TEButton done;
    private int previewX, previewY, previewWidth, previewHeight;
    private int formX, formY, formWidth, formHeight;
    private float previewScale;
    private int lampX, lampY;
    private int selectedSignal = -1;
    private boolean closed, rebuildRequested;

    public TrafficLightConfigScreen(Level level,BlockPos pos){this(level,pos,0);}
    public TrafficLightConfigScreen(Level level, BlockPos pos, int face) {
        super(Component.translatable("gui.trafficengine.trafficlight.title").append(level.getBlockState(pos).getBlock() instanceof com.destan.trafficengine.block.DoubleTrafficLightBlock?Component.literal(" - ").append(Component.translatable(face==1?"gui.trafficengine.signal.back":"gui.trafficengine.signal.front")):Component.empty()));
        config = new TrafficLightConfig(level, pos, face);
    }

    private static Component text(String name) { return Component.translatable("gui.trafficengine.trafficlight." + name); }
    @Override protected void init() {
        rememberIdEdits();
        layoutWindow(472, 334);
        boolean compact = windowHeight < 315;
        chrome.clear();
        form.clear();
        numbers.clear();
        previewX = left + 12;
        previewY = top + (compact ? 40 : 47);
        previewWidth = Math.min(120, (windowWidth - 24) / 3);
        previewHeight = windowHeight - (compact ? 76 : 89);
        formX = previewX + previewWidth + 12;
        formY = top + (compact ? 66 : 80);
        formWidth = left + windowWidth - 12 - formX;
        formHeight = previewY + previewHeight - formY - 3;
        int tabWidth = formWidth / 3;
        for (Tab value : Tab.values()) {
            TEButton button = addRenderableWidget(new TEButton(formX + value.ordinal() * tabWidth, previewY,
                tabWidth - 3, compact ? 20 : 22, text("tab." + value.name().toLowerCase(java.util.Locale.ROOT)), b -> {
                    tab = value;
                    chrome.forEach(c -> c.setSelected(false));
                    ((TEButton)b).setSelected(true);
                    rebuildForm();
                }));
            button.setSelected(tab == value);
            chrome.add(button);
        }
        chrome.add(addRenderableWidget(new TECloseButton(left + windowWidth - 29, top + 8, 21, 19, b -> onClose())));
        chrome.add(addRenderableWidget(new TEButton(left + windowWidth - 164, top + windowHeight - 30, 72, 20,
            Component.translatable("gui.cancel"), b -> { closed = true; super.onClose(); })));
        done = addRenderableWidget(new TEButton(left + windowWidth - 86, top + windowHeight - 30, 74, 20,
            Component.translatable("gui.done"), b -> onClose()).primary());
        chrome.add(done);
        rebuildForm();
    }

    public int getSignalFace(){return config.signalFace;}
    private void label(Component text, int y) {
        labels.add(new FormLabel(text, 5, y, formWidth - 10));
    }

    private <T extends AbstractWidget> T field(T widget) {
        form.add(addRenderableWidget(widget));
        return widget;
    }
    private TEButton button(int x, int y, int width, Component title, boolean selected, net.minecraft.client.gui.components.Button.OnPress action) {
        TEButton button = field(new TEButton(x, formY + y, width, 20, title, action));
        button.setSelected(selected);
        button.setTooltip(Tooltip.create(title));
        return button;
    }

    private void rebuildForm() {
        rememberIdEdits();
        boolean restorePhaseFocus = phaseBox != null && getFocused() == phaseBox;
        int cursor = restorePhaseFocus ? phaseBox.getCursorPosition() : 0;
        for (AbstractWidget widget : form) {
            if (getFocused() == widget) setFocused(null);
            removeWidget(widget);
        }
        form.clear();
        labels.clear();
        numbers.clear();
        phaseBox = null;
        rebuildRequested = false;
        previewState = (config.led == null ? ModBlocks.TRAFFIC_LIGHT.get() : config.led).defaultBlockState()
            .setValue(TrafficLightBlock.FACING, Direction.NORTH).setValue(TrafficLightBlock.MODEL, config.model);
        if (config.led == null) previewState = previewState.setValue(TrafficLightBlock.LAYOUT, config.layout);
        for (int i = 0; config.led == null && i < config.model.getLightsCount(); i++)
            signalTextures[i] = TrafficLightTextureManager.getRoundResourceLocation(config.signalSymbols.icon(i,config.icon), slotColor(i));
        previewTint=-1;
        if(com.destan.trafficengine.util.SignalFaces.get(config.level,config.blockPos,config.signalFace) instanceof com.destan.trafficengine.block.data.IColorBlockEntity painted
                && painted.getColor()!=com.destan.trafficengine.data.PaintColor.NONE)
            previewTint=painted.getColor().getTextureColor().getAsARGB();
        layoutPreview();
        switch (tab) {
            case GENERAL -> {
                if (config.led == null) generalSettings();
                else moduleSettings();
            }
            case SIGNALS -> {
                if (config.led == null) signalSettings();
                else brightnessSettings();
            }
            case CONTROL -> controlSettings();
        }
        if (restorePhaseFocus && phaseBox != null) {
            setFocused(phaseBox);
            phaseBox.setCursorPosition(Math.min(cursor, phaseBox.getValue().length()));
        }
    }

    private void moduleSettings() {
        boolean ground = config.led.isGround();
        label(text("module"), 1);
        int columns = ground && formHeight < 150 ? 2 : 1;
        int cell = (formWidth - 10) / columns;
        for (TrafficLightModel model : TrafficLightModel.values()) {
            if (!ground && model.ordinal() / 2 != config.model.ordinal() / 2) continue;
            int option = ground ? model.ordinal() : model.ordinal() % 2;
            int row = 14 + option / columns * 24;
            button(formX + 5 + option % columns * cell, row, cell - 3, text((ground ? "ground." : "pole.") + option),
                config.model == model, b -> {
                    config.model = model;
                    rebuildForm();
                });
        }
        if (ground) return;
        int follow = 67;
        label(text("follow"), follow);
        int half = (formWidth - 10) / 2;
        for (int i = 0; i < 2; i++) {
            TrafficLightIcon icon = i == 0 ? TrafficLightIcon.NONE : TrafficLightIcon.PEDESTRIAN;
            button(formX + 5 + i * half, follow + 13, half - 3, text(i == 0 ? "vehicles" : "walkers"), config.icon == icon, b -> {
                config.icon = icon;
                rebuildForm();
            });
        }
    }

    private void brightnessSettings() {
        label(text("brightness"), 1);
        int width = (formWidth - 10) / 5;
        for (int i = 0; i < 5; i++) {
            int brightness = (i + 1) * 20;
            button(formX + 5 + i * width, 14, width - 3, Component.literal(brightness + "%"),
                config.ledSettings.brightness() == brightness, b -> {
                    config.ledSettings = new SignalLedSettings(brightness);
                    rebuildForm();
                });
        }
    }

    private void selectLayout(SignalLayout layout) {
        if (layout == config.layout) return;
        config.layout = layout;
        if (layout.modular()) {
            config.model = TrafficLightModel.FOUR_LIGHTS;
            config.icon = TrafficLightIcon.NONE;
            config.type = TrafficLightType.NOCOUNTDOWN;
            config.colors[0] = TrafficLightColor.RED;
            config.colors[1] = layout == SignalLayout.PAIR ? TrafficLightColor.GREEN : TrafficLightColor.YELLOW;
            config.colors[2] = layout == SignalLayout.PAIR ? TrafficLightColor.RED : TrafficLightColor.GREEN;
            config.colors[3] = TrafficLightColor.GREEN;
            config.customMask = com.destan.trafficengine.data.PixelPattern.EMPTY;
            config.signalSymbols = com.destan.trafficengine.data.SignalSymbols.DEFAULT;
            if (layout == SignalLayout.PAIR) {
                for (int i = 0; i < 4; i++) config.signalSymbols = config.signalSymbols.with(i,
                    i < 2 ? TrafficLightIcon.LEFT : TrafficLightIcon.RIGHT, null);
            } else {
                config.signalSymbols = config.signalSymbols.with(3,
                    layout == SignalLayout.LEFT ? TrafficLightIcon.LEFT : TrafficLightIcon.RIGHT, null);
            }
        }
        selectedSignal = -1;
        rebuildForm();
    }

    private void generalSettings() {
        boolean compact = formHeight < 190;
        int spacing = compact ? 35 : 41;
        int usable = formWidth - 10;
        int row = 0;
        if (config.supportsLayout) {
            label(text("housing"), 1);
            int cell = usable / SignalLayout.values().length;
            for (SignalLayout layout : SignalLayout.values()) {
                button(formX + 5 + layout.ordinal() * cell, 13, cell - 3,
                    text("layout." + layout.getSerializedName()), config.layout == layout, b -> selectLayout(layout));
            }
            row += spacing;
        }
        if (config.layout == SignalLayout.PAIR) return;
        boolean split = compact && !config.layout.modular();
        int timerWidth = split ? usable / 2 : usable;
        labels.add(new FormLabel(text("timer_label"), 5, row + 1, timerWidth - 3));
        int typeWidth = timerWidth / TrafficLightType.values().length;
        for (TrafficLightType type : TrafficLightType.values()) {
            button(formX + 5 + type.ordinal() * typeWidth, row + 13, typeWidth - 3, type.getValueTranslation(), config.type == type, b -> {
                config.type = type;
                rebuildForm();
            });
        }
        if (config.layout.modular()) return;
        int modelX = split ? timerWidth : 0;
        if (!split) row += spacing;
        labels.add(new FormLabel(text("model_label"), 5 + modelX, row + 1, usable - modelX - 3));
        int modelWidth = (usable - modelX) / TrafficLightModel.values().length;
        for (TrafficLightModel model : TrafficLightModel.values()) {
            TEButton choice = button(formX + 5 + modelX + model.ordinal() * modelWidth, row + 13, modelWidth - 3,
                Component.literal(Integer.toString(model.getLightsCount())), config.model == model, b -> {
                    boolean expandTwoLights = config.model == TrafficLightModel.TWO_LIGHTS && model == TrafficLightModel.THREE_LIGHTS;
                    config.model = model;
                    config.useTwoLightColors();
                    if (expandTwoLights) {
                        config.colors[0] = TrafficLightColor.RED;
                        config.colors[1] = TrafficLightColor.YELLOW;
                        config.colors[2] = TrafficLightColor.GREEN;
                    }
                    selectedSignal = Math.min(selectedSignal, model.getLightsCount() - 1);
                    rebuildForm();
                });
            choice.setTooltip(Tooltip.create(model.getValueTranslation()));
        }
        row += spacing;
        label(text("icon_label"), row);
        TrafficLightIcon[] icons = TrafficLightIcon.getAllowedForType(config.type);
        int cell = usable / icons.length;
        int size = Math.min(cell - 2, compact ? 19 : 26);
        int y = row + 12;
        int start = formX + (formWidth - icons.length * cell) / 2;
        for (int i = 0; i < icons.length; i++) {
            TrafficLightIcon icon = icons[i];
            int x = start + i * cell + (cell - size) / 2;
            IconButton choice = field(new IconButton(x, formY + y, size, icon, b -> {
                config.icon = icon;
                if (icon == TrafficLightIcon.PEDESTRIAN) {
                    config.model = TrafficLightModel.TWO_LIGHTS;
                    selectedSignal = -1;
                }
                config.signalSymbols = com.destan.trafficengine.data.SignalSymbols.DEFAULT;
                config.customMask = com.destan.trafficengine.data.PixelPattern.EMPTY;
                config.useTwoLightColors();
                rebuildForm();
            }));
            choice.setSelected(config.customMask.isEmpty() && config.icon == icon);
        }
        Component addTitle = Component.translatable("gui.trafficengine.stencil.add_icon");
        int addY = y + size + (compact ? 2 : 5);
        CustomIconButton add = field(new CustomIconButton(formX + 5, formY + addY, usable, compact ? 18 : 22, addTitle));
        add.setSelected(!config.customMask.isEmpty());
    }

    private TrafficLightColor slotColor(int slot) {
        return slot < config.colors.length && config.colors[slot] != null ? config.colors[slot] : TrafficLightColor.NONE;
    }
    private void signalSettings() {
        for (int slot = 0; slot < config.model.getLightsCount(); slot++) {
            final int index = slot;
            int rowStep = Math.min(62, formHeight / config.model.getLightsCount());
            int row = slot * rowStep;
            label(text("signal_number").copy().append(" " + (slot + 1)), row + 1);
            List<TrafficLightColor> allowed = new ArrayList<>();
            for (TrafficLightColor color : TrafficLightColor.getAllowedForType(config.type, true)) {
                if (config.icon == TrafficLightIcon.PEDESTRIAN && config.model == TrafficLightModel.TWO_LIGHTS
                        && color == TrafficLightColor.YELLOW) continue;
                allowed.add(color);
            }
            int colorWidth = (formWidth - 34) / allowed.size();
            int height = Math.min(24, rowStep - 15);
            Component title = Component.translatable("gui.trafficengine.stencil.add_drawing");
            TEButton pencil = field(new TEButton(formX + formWidth - 28, formY + row + 13, 22, height,
                title, b -> editSignalSymbol(index)) {
                @Override protected void renderLabel(GuiGraphics g, int color) {
                    TEWorkbenchIcons.draw(g, ModGuiIcons.EDIT, getX() + 3, getY() + (getHeight() - 16) / 2, color);
                }
            });
            pencil.setTooltip(Tooltip.create(title));
            for (int i = 0; i < allowed.size(); i++) {
                TrafficLightColor color = allowed.get(i);
                SignalButton choice = field(new SignalButton(formX + 5 + i * colorWidth, formY + row + 13,
                    colorWidth - 3, index, color, b -> {
                        config.colors[index] = color;
                        selectedSignal = index;
                        rebuildForm();
                    }));
                choice.fitHeight(height);
                choice.setSelected(slotColor(slot) == color);
            }
        }
    }

    private void editSignalSymbol(int slot){
        selectedSignal=slot;
        minecraft.setScreen(new SignalSymbolScreen(this,slot,config.signalSymbols,value->{config.signalSymbols=value;rebuildRequested=true;}));
    }
    private boolean crossing() { return config.icon == TrafficLightIcon.PEDESTRIAN || config.icon == TrafficLightIcon.BIKE; }
    private void controlSettings() {
        int modeWidth = sideBySideIds() ? (formWidth - 10) / 2 - 3 : formWidth - 13;
        labels.add(new FormLabel(text("control_label"), 5, 1, modeWidth));
        TrafficLightControlType[] modes = TrafficLightControlType.values();
        button(formX + 5, 14, modeWidth, config.controlType.getValueTranslation(), false, b -> {
            config.controlType = modes[(config.controlType.ordinal() + 1) % modes.length];
            rebuildForm();
        }).setTooltip(Tooltip.create(config.controlType.getValueDescriptionTranslation()));
        switch (config.controlType) {
            case STATIC -> staticSettings();
            case OWN_SCHEDULE -> scheduleSettings();
            case REMOTE -> remoteSettings();
        }
    }

    private void staticSettings() {
        label(text("set_enabled_colors"), 45);
        TrafficLightColor[] colors = TrafficLightColor.getAllowedForType(config.type, false);
        int colorWidth = (formWidth - 11) / colors.length;
        for (int i = 0; i < colors.length; i++) {
            TrafficLightColor color = colors[i];
            SignalButton choice = field(new SignalButton(formX + 5 + i * colorWidth, formY + 58, colorWidth - 3, color, b -> {
                if (config.led != null) {
                    boolean enabled = config.enabledColors.contains(color);
                    config.enabledColors.clear();
                    if (!enabled) config.enabledColors.add(color);
                    rebuildForm();
                    return;
                }
                if (!config.enabledColors.remove(color)) config.enabledColors.add(color);
                ((TEButton)b).setSelected(config.enabledColors.contains(color));
            }));
            choice.setSelected(config.enabledColors.contains(color));
        }
    }

    private void scheduleSettings() {
        button(formX + 5, 45, formWidth - 13, text("edit_schedule"), false,
            b -> minecraft.setScreen(new TrafficLightScheduleEditor(this, config.level, config.blockPos)));
        int half = (formWidth - 11) / 2;
        button(formX + 5, 71, half - 3, Constants.textCopy, false, b -> {
            if (com.destan.trafficengine.util.SignalFaces.get(config.level,config.blockPos,config.signalFace) instanceof TrafficLightControllerBlockEntity controller) {
                Clipboard.put(TrafficLightSchedule.class, controller.getScheduleForEditing());
            } else if (com.destan.trafficengine.util.SignalFaces.get(config.level,config.blockPos,config.signalFace) instanceof TrafficLightBlockEntity light) {
                Clipboard.put(TrafficLightSchedule.class, light.getSchedule());
            }
        });
        button(formX + 5 + half, 71, half - 3, Constants.textPaste, false, b ->
            Clipboard.get(TrafficLightSchedule.class).ifPresent(schedule ->
                ModNetworkManager.UPDATE_TRAFFIC_LIGHT_SCHEDULE.send(NetworkDirection.toServer(),
                    new TrafficLightSchedulePacket(config.blockPos, List.of(schedule)).withFace(config.signalFace))));
        button(formX + 5, 97, formWidth - 13, scheduleStatus(), config.scheduleEnabled, b -> {
            config.scheduleEnabled = !config.scheduleEnabled;
            b.setMessage(scheduleStatus());
            ((TEButton)b).setSelected(config.scheduleEnabled);
        });
    }
    private Component scheduleStatus() {
        return text("schedule_status").copy().append(": ").append(config.scheduleEnabled ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF);
    }

    private boolean sideBySideIds() {
        return config.controlType == TrafficLightControlType.REMOTE && formHeight < 186;
    }

    private void remoteSettings() {
        boolean split = sideBySideIds();
        int offset = split ? (formWidth - 10) / 2 : 0;
        int row = split ? 1 : 45;
        String key = config.icon == TrafficLightIcon.PEDESTRIAN ? "pedestrian_stop_id"
            : config.icon == TrafficLightIcon.BIKE ? "bicycle_stop_id" : "set_phase_id";
        Component help = text(key + ".description");
        int width = formWidth - 13 - offset;
        labels.add(new FormLabel(text(key), 5 + offset, row, width));
        phaseBox = field(new TENumberBox(font, formX + 5 + offset, formY + row + 13, width,
            config.phaseId, text(key), TrafficLightSchedule::isValidPhaseId, value -> {
                config.phaseId = value;
                if (config.additionalPedestrianStopIds.remove(value)) rebuildRequested = true;
            }));
        phaseBox.centered();
        phaseBox.setTooltip(Tooltip.create(help));
        numbers.add(phaseBox);
        int y = split ? 38 : 85;
        if (config.layout.modular()) {
            boolean separate = config.secondaryId != 0;
            Component title = text(config.layout == SignalLayout.PAIR ? "right_id" : "side_id");
            button(formX + 5, y, formWidth - 13, title, separate, b -> {
                config.secondaryId = separate ? 0 : config.phaseId == 1 ? 2 : 1;
                rebuildForm();
            });
            y += 24;
            if (separate) {
                TENumberBox secondary = field(new TENumberBox(font, formX + 5, formY + y, formWidth - 13,
                    config.secondaryId, title, TrafficLightSchedule::isValidPhaseId, value -> config.secondaryId = value));
                secondary.centered();
                numbers.add(secondary);
                y += 24;
            }
        } else if (crossing()) {
            y = stopGrid(y);
        }
        int available = formHeight - y - 2;
        if (available >= 22) labels.add(new FormLabel(help, 5, y, formWidth - 13, available));
    }

    private int stopGrid(int y) {
        boolean bike = config.icon == TrafficLightIcon.BIKE;
        int columns = formWidth >= 250 ? 4 : 3;
        int cell = (formWidth - 10) / columns;
        int index = 0;
        if (!config.additionalPedestrianStopIds.isEmpty()) {
            label(text(bike ? "additional_bicycle_stop_id" : "additional_stop_id"), y);
            y += 13;
        }
        for (int savedId : config.additionalPedestrianStopIds.stream().sorted().toList()) {
            int x = formX + 5 + index % columns * cell;
            int row = y + index / columns * 22;
            int[] currentId = {savedId};
            TENumberBox extra = field(new TENumberBox(font, x, formY + row, cell - 23, savedId,
                text("additional_stop_id"), value -> TrafficLightSchedule.isValidPhaseId(value) && value != config.phaseId
                    && (value == currentId[0] || !config.additionalPedestrianStopIds.contains(value)), value -> {
                        config.additionalPedestrianStopIds.remove(currentId[0]);
                        config.additionalPedestrianStopIds.add(value);
                        currentId[0] = value;
                    }));
            extra.centered();
            numbers.add(extra);
            button(x + cell - 21, row, 18, Component.literal("×"), false, b -> {
                config.additionalPedestrianStopIds.remove(currentId[0]);
                rebuildForm();
            }).setTooltip(Tooltip.create(text("remove_stop_id")));
            index++;
        }
        if (index < 8) {
            int column = index % columns;
            int width = (columns - column) * cell - 3;
            Component title = text(bike ? "add_bicycle_stop_id" : "add_stop_id");
            button(formX + 5 + column * cell, y + index / columns * 22, width,
                width < 96 ? Component.literal("+") : title, false, b -> {
                    int next = 1;
                    while (next == config.phaseId || config.additionalPedestrianStopIds.contains(next)) next++;
                    config.additionalPedestrianStopIds.add(next);
                    rebuildForm();
                }).setTooltip(Tooltip.create(title));
            index++;
        }
        return y + ((index + columns - 1) / columns) * 22 + 3;
    }

    private void rememberIdEdits() {
        idEdited |= hasEditedNumber();
    }

    private boolean hasEditedNumber() {
        for (int i = 0; i < numbers.size(); i++) {
            if (numbers.get(i).hasBeenEdited()) return true;
        }
        return false;
    }
    @Override public void tick() {
        if (rebuildRequested) rebuildForm();
        for (TENumberBox box : numbers) box.tick();
        done.active = validNumbers();
    }

    private boolean showIdWarning() {
        return tab == Tab.CONTROL && config.controlType == TrafficLightControlType.REMOTE
            && (idEdited || hasEditedNumber()) && !validNumbers();
    }
    private boolean validNumbers() {
        if (config.controlType == TrafficLightControlType.REMOTE && !validIds()) return false;
        for (TENumberBox box : numbers) if (!box.isValid()) return false;
        return true;
    }
    private boolean validIds() {
        if (!TrafficLightSchedule.isValidPhaseId(config.phaseId)) return false;
        if (!config.additionalPedestrianStopIds.isEmpty()) {
            for (int id : config.additionalPedestrianStopIds) {
                if (!TrafficLightSchedule.isValidPhaseId(id) || id == config.phaseId) return false;
            }
        }
        return true;
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && mouseX >= previewX && mouseX < previewX + previewWidth && mouseY >= previewY && mouseY < previewY + previewHeight) {
            selectedSignal = -1;
            for (int i = 0; config.led == null && i < config.model.getLightsCount(); i++) {
                int sy = lampY + Math.round((config.layout.y(i) - 2) * previewScale);
                float sx = lampX + (config.layout.x(i) - 2) * previewScale;
                if (mouseX >= sx && mouseX < sx + 4 * previewScale
                        && mouseY >= sy && mouseY < sy + 4 * previewScale) { selectedSignal = i; break; }
            }
            tab = selectedSignal < 0 ? Tab.GENERAL : Tab.SIGNALS;
            // Refresh the selected tab along with its controls.
            for (int i = 0; i < 3; i++) chrome.get(i).setSelected(i == tab.ordinal());
            rebuildForm();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
    @Override public void onClose() {
        if (closed) return;
        if (config.controlType == TrafficLightControlType.REMOTE && !validIds() && tab != Tab.CONTROL) {
            tab = Tab.CONTROL;
            for (int i = 0; i < 3; i++) chrome.get(i).setSelected(i == tab.ordinal());
            rebuildForm();
        }
        for (TENumberBox box : numbers) if (!box.isValid()) {
            setFocused(box);
            return;
        }
        if (!validNumbers()) return;
        closed = true;
        int maxSlots = TrafficLightModel.maxRequiredSlots();
        TrafficLightColor[] safeColors = new TrafficLightColor[maxSlots];
        for (int i = 0; i < maxSlots; i++) safeColors[i] = slotColor(i);
        ModNetworkManager.UPDATE_TRAFFIC_LIGHT_PACKET.send(NetworkDirection.toServer(), new TrafficLightPacket(
            config.blockPos, config.enabledColors, config.type, config.model, config.icon, config.controlType,
            safeColors, config.phaseId, config.additionalPedestrianStopIds, config.scheduleEnabled).withAppearance(config.layout, config.ledSettings, config.secondaryId).withMask(config.customMask).withSymbols(config.signalSymbols).withFace(config.signalFace));
        super.onClose();
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderWindow(g);
        TEPanel.draw(g, previewX, previewY, previewWidth, previewHeight);
        TEPanel.draw(g, formX, formY - 3, formWidth, formHeight + 6);
        TEText.drawWrappedCentered(g, font, previewLabel, previewX + 4, previewY + 4, previewWidth - 8, 16, TEColors.MUTED);
        renderPreview(g);
        for (FormLabel label : labels) {
            TEText.drawWrappedCentered(g, font, label.text, formX + label.x, formY + label.y,
                label.width, label.height, TEColors.MUTED);
        }
        for (AbstractWidget widget : form) widget.render(g, mouseX, mouseY, partialTick);
        for (TEButton widget : chrome) widget.render(g, mouseX, mouseY, partialTick);
        if (showIdWarning()) {
            TEText.drawWrappedCentered(g, font, invalidIdLabel, left + 12,
                top + windowHeight - 30, windowWidth - 184, 20, 0xFFE86A63);
        }
    }

    private void layoutPreview() {
        float modelHeight = config.led != null || config.layout.modular() ? 16 : Math.max(16, config.model.getTotalHitboxHeight());
        previewScale = Math.min(6, Math.min((previewHeight - 35) / modelHeight, (previewWidth - 20) / 16f));
        float center = (config.layout.x(0) + config.layout.x(3)) / 2;
        lampX = previewX + previewWidth / 2 - Math.round(center * previewScale);
        lampY = previewY + 24 + Math.round((previewHeight - 30 - modelHeight * previewScale) / 2);
    }
    private void renderPreview(GuiGraphics g) {
        g.flush();
        Lighting.setupForEntityInInventory();
        g.pose().pushPose();
        g.pose().translate(lampX + 16 * previewScale, lampY + 16 * previewScale, 100);
        g.pose().scale(-16 * previewScale, -16 * previewScale, -16 * previewScale);
        if (config.led != null && config.led.isGround()) {
            g.pose().translate(0, 0, 1);
            g.pose().mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
        }
        var renderer=minecraft.getBlockRenderer();
        renderer.getModelRenderer().renderModel(g.pose().last(),
            g.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.entityCutoutNoCull(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)),
            previewState,renderer.getBlockModel(previewState),(previewTint>>>16&255)/255F,(previewTint>>>8&255)/255F,(previewTint&255)/255F,
            LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
        g.flush();
        g.pose().popPose();
        Lighting.setupFor3DItems();
        if (config.led != null) {
            renderLedPreview(g);
            return;
        }
        // Overlay the same signal textures at their model coordinates, in front of the housing.
        g.pose().pushPose();
        g.pose().translate(0, 0, 160);
        RenderSystem.enableBlend();
        boolean timer = tab != Tab.SIGNALS && config.led == null && config.icon == TrafficLightIcon.PEDESTRIAN
            && config.model == TrafficLightModel.TWO_LIGHTS && config.type == TrafficLightType.COUNTDOWN;
        for (int i = 0; i < config.model.getLightsCount(); i++) {
            int sx = lampX + Math.round((config.layout.x(i) - 2) * previewScale);
            int sy = lampY + Math.round((config.layout.y(i) - 2) * previewScale);
            int size = Math.round(4 * previewScale);
            var mask=config.signalSymbols.mask(i,config.customMask);
            if (timer && i == 1) {
                g.blit(TrafficLightTextureManager.getRoundResourceLocation(TrafficLightIcon.NONE, TrafficLightColor.NONE),
                    sx, sy, size, size, 0, 0, 16, 16, 16, 16);
            } else if (mask.isEmpty()) g.blit(signalTextures[i], sx, sy, size, size, 0, 0, 16, 16, 16, 16);
            else {
                g.fill(sx, sy, sx + size, sy + size, 0xFF11151B);
                TrafficLightColor color = slotColor(i);
                int tint = color == TrafficLightColor.RED ? 0xFFFF2020 : color == TrafficLightColor.YELLOW ? 0xFFFFCF20 : color == TrafficLightColor.GREEN ? 0xFF20FF40 : -1;
                if (color != TrafficLightColor.NONE) for (var rect : mask.rectangles())
                    g.fill(sx + rect.x() * size / 16, sy + rect.y() * size / 16, sx + (rect.x() + rect.width()) * size / 16, sy + (rect.y() + rect.height()) * size / 16, tint);
            }
            if (selectedSignal == i) {
                TEPanel.outline(g, sx - 2, sy - 2, size + 4, size + 4, TEColors.SELECTION_BORDER);
                TEPanel.outline(g, sx - 1, sy - 1, size + 2, size + 2, TEColors.SELECTION_BORDER);
            }
        }
        if (timer) {
            g.pose().pushPose();
            g.pose().translate(lampX + 8 * previewScale, lampY + 8.5f * previewScale, 1);
            g.pose().scale(previewScale, previewScale, 1);
            com.destan.trafficengine.client.ber.TrafficLightBlockEntityRenderer.drawCountdown(g.pose(),
                g.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.gui()), 12, 0xffff2020);
            g.pose().popPose();
        }
        g.flush();
        RenderSystem.disableBlend();
        g.pose().popPose();
    }

    private void renderLedPreview(GuiGraphics g) {
        int model = config.model.ordinal();
        boolean ground = config.led.isGround();
        boolean vertical = !ground && model < 2;
        float width = ground ? (model < 2 ? 5 : 16) : (vertical ? (model == 0 ? .6f : 1.4f) : 16);
        float height = ground ? (model < 2 ? 5 : 2) : (vertical ? 16 : (model == 2 ? .6f : 1.4f));
        float center = ground && model == 3 ? 14 : 8;
        if (config.controlType == TrafficLightControlType.STATIC && config.enabledColors.isEmpty()) return;
        int rgb = config.enabledColors.contains(TrafficLightColor.RED) ? 0xff283a
            : config.enabledColors.contains(TrafficLightColor.YELLOW) ? 0xffd830 : 0x32eb62;
        g.pose().pushPose();
        g.pose().translate(lampX, lampY, 160);
        g.pose().scale(previewScale / 10, previewScale / 10, 1);
        int tint = config.ledSettings.tint(rgb);
        if (ground && model == 1) {
            g.fill(55, 65, 105, 95, tint);
            g.fill(65, 55, 95, 65, tint);
            g.fill(65, 95, 95, 105, tint);
        } else {
            g.fill(Math.round(80 - width * 5), Math.round(center * 10 - height * 5),
                Math.round(80 + width * 5), Math.round(center * 10 + height * 5), tint);
        }
        g.pose().popPose();
    }

    private final class IconButton extends TEButton {
        private final TrafficLightIcon icon;
        IconButton(int x, int y, int size, TrafficLightIcon icon, OnPress action) {
            super(x, y, size, size, icon.getValueTranslation(), action);
            this.icon = icon;
            setTooltip(Tooltip.create(getMessage()));
        }
        @Override protected void renderLabel(GuiGraphics g, int color) {
            TESignalIcons.draw(g, icon, getX() + (width - 16) / 2, getY() + (height - 16) / 2, color);
        }
    }
    private final class CustomIconButton extends TEButton {
        CustomIconButton(int x, int y, int width, int height, Component title) {
            super(x, y, width, height, title, b ->
                minecraft.setScreen(new PixelPatternScreen(TrafficLightConfigScreen.this, config.customMask,
                    value -> { config.customMask = value; config.signalSymbols=com.destan.trafficengine.data.SignalSymbols.DEFAULT; rebuildRequested = true; })));
            setTooltip(Tooltip.create(getMessage()));
        }
        @Override protected void renderLabel(GuiGraphics g, int color) {
            float scale = TEText.layoutScale(g);
            int textWidth = Math.round(TEText.width(font,getMessage()) * scale);
            if (width < textWidth + 34) {
                super.renderLabel(g, color);
                return;
            }
            int x = getX() + (width - 22 - textWidth) / 2;
            TEWorkbenchIcons.draw(g, ModGuiIcons.EDIT, x, getY() + (height - 16) / 2, color);
            TEText.drawString(g, font, getMessage(), x + 22,
                TEText.centeredY(g, font, getMessage(), getY(), height), color, false);
        }
    }

    private final class SignalButton extends TEButton {
        private final ResourceLocation texture;
        private final com.destan.trafficengine.data.PixelPattern symbolMask;
        private final int symbolTint;
        private final boolean symbolOn;
        void fitHeight(int value){height=value;}
        SignalButton(int x,int y,int width,TrafficLightColor color,OnPress action){this(x,y,width,-1,color,action);}
        SignalButton(int x, int y, int width, int slot, TrafficLightColor color, OnPress action) {
            super(x, y, width, 24, color.getValueTranslation(), action);
            TrafficLightIcon icon=slot<0?config.icon:config.signalSymbols.icon(slot,config.icon);
            symbolMask=slot<0?config.customMask:config.signalSymbols.mask(slot,config.customMask);
            symbolOn=color!=TrafficLightColor.NONE;
            symbolTint=color==TrafficLightColor.RED?0xFFFF2020:color==TrafficLightColor.YELLOW?0xFFFFCF20:color==TrafficLightColor.GREEN?0xFF20FF40:-1;
            this.texture = TrafficLightTextureManager.getResourceLocation(symbolMask.isEmpty()?icon:TrafficLightIcon.NONE,
                symbolMask.isEmpty()?color:TrafficLightColor.NONE);
            setTooltip(Tooltip.create(color.getValueTranslation().copy().append("\n").append(color.getValueDescriptionTranslation())));
        }
        @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean selected = active && isSelected(), hover = active && isHoveredOrFocused();
            int border = selected ? TEColors.SELECTION_BORDER : hover ? TEColors.SELECTION_BORDER : TEColors.BORDER;
            int inset = selected ? 2 : 1;
            rounded(g, getX(), getY(), width, height, border);
            rounded(g, getX() + inset, getY() + inset, width - inset * 2, height - inset * 2,
                selected ? TEColors.SELECTED : hover ? TEColors.HOVER : TEColors.FIELD);
            renderLabel(g, TEColors.TEXT);
            if (selected && width >= 50 && height >= 22) {
                int x = getX() + width - 21, y = getY() + 5;
                rounded(g, x, y, 14, 14, TEColors.SELECTED);
                TEWorkbenchIcons.draw(g, ModGuiIcons.CHECK, x - 1, y - 1, TEColors.TEXT);
            } else if (selected) {
                g.fill(getX() + 7, getY() + height - 3, getX() + width - 7, getY() + height - 2, TEColors.SELECTION_BORDER);
            }
        }
        private void rounded(GuiGraphics g, int x, int y, int w, int h, int color) {
            g.fill(x + 3, y, x + w - 3, y + h, color);
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
            g.fill(x, y + 3, x + w, y + h - 3, color);
        }
        @Override protected void renderLabel(GuiGraphics g, int color) {
            // Draw the cached icon while retaining the accessible button message.
            int size = Math.min(16, Math.min(width - 6,height - 6));
            RenderSystem.enableBlend();
            int x=getX()+(width-size)/2,y=getY()+(height-size)/2;
            g.blit(texture,x,y,size,size,0,0,16,16,16,16);
            if(symbolOn&&!symbolMask.isEmpty()){
                var rects=symbolMask.rectangles();
                for(int i=0;i<rects.size();i++){
                    var rect=rects.get(i);
                    g.fill(x+rect.x()*size/16,y+rect.y()*size/16,x+(rect.x()+rect.width())*size/16,y+(rect.y()+rect.height())*size/16,symbolTint);
                }
            }
            RenderSystem.disableBlend();
        }
    }
}
