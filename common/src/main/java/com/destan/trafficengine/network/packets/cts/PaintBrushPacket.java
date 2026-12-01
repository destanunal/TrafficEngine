package com.destan.trafficengine.network.packets.cts;
import com.destan.trafficengine.util.ItemData;

import com.destan.trafficengine.Constants;
import com.destan.trafficengine.item.BrushItem;
import com.destan.trafficengine.item.RoadPainting;
import com.destan.trafficengine.item.RoadPaintPlan;
import com.destan.trafficengine.network.PacketStatus;
import com.destan.trafficengine.network.NetworkPacketContext;
import com.destan.trafficengine.network.NetworkPacketData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

public class PaintBrushPacket extends NetworkPacketData {
    private int pattern, lineStyle, width, dashGap, linePosition, areaStyle, areaShape, pathShape;
    private int curveSpacing = RoadPaintPlan.LINE_SPACING;
    private boolean batch, offhand, yellowCenter;
    private boolean customEnabled;
    private String category;
    private static String validCategory(String value) {
        if (value == null) return null;
        return switch (value) {
            case "ALL", "LINES", "ARROWS", "LETTERS", "NUMBERS", "SYMBOLS", "FAVORITES" -> value;
            default -> null;
        };
    }
    public PaintBrushPacket withCategory(String value) { category = validCategory(value); return this; }
    public PaintBrushPacket withCurveSpacing(int spacing) {
        curveSpacing = RoadPaintPlan.normalizeCurveSpacing(spacing);
        return this;
    }
    public PaintBrushPacket withYellowCenter(boolean enabled) {
        yellowCenter = enabled;
        return this;
    }
    private com.destan.trafficengine.data.PixelPattern custom = com.destan.trafficengine.data.PixelPattern.EMPTY;
    public PaintBrushPacket withPattern(com.destan.trafficengine.data.PixelPattern pattern, boolean enabled) { custom = pattern; customEnabled = enabled && !pattern.isEmpty(); return this; }
    public PaintBrushPacket(PacketStatus status) { super(status); }
    public PaintBrushPacket(int pattern, int lineStyle, boolean batch, int width, int dashGap, int linePosition, int areaStyle, int areaShape, InteractionHand hand) {
        this(pattern,lineStyle,batch,width,dashGap,linePosition,areaStyle,areaShape,0,hand);
    }
    public PaintBrushPacket(int pattern, int lineStyle, boolean batch, int width, int dashGap, int linePosition, int areaStyle, int areaShape, int pathShape, InteractionHand hand) {
        super(PacketStatus.OK); this.pattern=pattern; this.lineStyle=lineStyle; this.batch=batch;
        this.width=com.destan.trafficengine.item.RoadPaintPlan.normalizeWidth(width); this.offhand=hand==InteractionHand.OFF_HAND;
        this.dashGap=dashGap; this.linePosition=Math.max(0,Math.min(2,linePosition));
        this.pathShape=com.destan.trafficengine.item.RoadCurveGeometry.normalize(pathShape);
        this.linePosition=com.destan.trafficengine.item.RoadPaintPlan.normalizePosition(batch,this.width,this.pathShape,this.linePosition);
        this.areaStyle=Math.max(0,Math.min(3,areaStyle));this.areaShape=Math.max(0,Math.min(2,areaShape));
    }
    @Override protected void write(CompoundTag nbt) {
        if (category != null) nbt.putString(BrushItem.NBT_CATEGORY, category);
        nbt.putBoolean("custom_road_enabled", customEnabled);
        if (!custom.isEmpty()) nbt.putLongArray("custom_road_pattern", custom.bits());
        nbt.putInt("Data",pattern);nbt.putInt("line_style",lineStyle);nbt.putBoolean("batch",batch);
        nbt.putInt("width",width);nbt.putBoolean("offhand",offhand);
        nbt.putInt("dash_gap",dashGap);nbt.putInt("line_position",linePosition);
        nbt.putInt("path_shape",pathShape);
        nbt.putInt(RoadPainting.CURVE_SPACING,curveSpacing);
        nbt.putBoolean(RoadPainting.YELLOW_CENTER,yellowCenter);
        nbt.putInt("area_style",areaStyle);nbt.putInt("area_shape",areaShape);
    }
    @Override protected void read(CompoundTag nbt) {
        category = validCategory(nbt.getString(BrushItem.NBT_CATEGORY));
        custom = com.destan.trafficengine.data.PixelPattern.of(nbt.getLongArray("custom_road_pattern"));
        customEnabled = nbt.getBoolean("custom_road_enabled") && !custom.isEmpty();
        pattern=nbt.getInt("Data");lineStyle=nbt.contains("line_style")?nbt.getInt("line_style"):-1;
        batch=nbt.getBoolean("batch");width=nbt.getInt("width");offhand=nbt.getBoolean("offhand");
        dashGap=nbt.getInt("dash_gap")==4?4:2;linePosition=Math.max(0,Math.min(2,nbt.getInt("line_position")));
        pathShape=com.destan.trafficengine.item.RoadCurveGeometry.normalize(nbt.getInt("path_shape"));
        curveSpacing=RoadPaintPlan.normalizeCurveSpacing(nbt.getInt(RoadPainting.CURVE_SPACING));
        yellowCenter=nbt.getBoolean(RoadPainting.YELLOW_CENTER);
        linePosition=com.destan.trafficengine.item.RoadPaintPlan.normalizePosition(batch,width,pathShape,linePosition);
        areaStyle=Math.max(0,Math.min(3,nbt.getInt("area_style")));areaShape=Math.max(0,Math.min(2,nbt.getInt("area_shape")));
    }
    public static void handle(PaintBrushPacket packet, NetworkPacketContext context) {
        if (!(context.getPlayer() instanceof ServerPlayer sender) || packet.pattern<0 || packet.pattern>=Constants.MAX_ASPHALT_PATTERNS) return;
        var stack=sender.getItemInHand(packet.offhand?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND);
        if (!(stack.getItem() instanceof BrushItem)) return;
        CompoundTag tag=ItemData.getOrCreate(stack);tag.putInt(BrushItem.NBT_PATTERN,packet.pattern);
        if (packet.category != null) tag.putString(BrushItem.NBT_CATEGORY, packet.category);
        tag.putInt(RoadPainting.STYLE,Math.max(-1,Math.min(3,packet.lineStyle)));
        tag.putBoolean(RoadPainting.BATCH,packet.batch);tag.putInt(RoadPainting.WIDTH,com.destan.trafficengine.item.RoadPaintPlan.normalizeWidth(packet.width));
        tag.putInt(RoadPainting.DASH_GAP,packet.dashGap==4?4:2);
        tag.putInt(RoadPainting.POSITION,com.destan.trafficengine.item.RoadPaintPlan.normalizePosition(packet.batch,packet.width,packet.pathShape,packet.linePosition));
        tag.putInt(RoadPainting.PATH,packet.pathShape);
        tag.putInt(RoadPainting.CURVE_SPACING,packet.curveSpacing);
        tag.putBoolean(RoadPainting.YELLOW_CENTER,packet.yellowCenter);
        tag.putInt(RoadPainting.AREA_STYLE,packet.areaStyle);tag.putInt(RoadPainting.AREA_SHAPE,packet.areaShape);
        if (packet.custom.isEmpty()) tag.remove("custom_road_pattern");
        else tag.putLongArray("custom_road_pattern", packet.custom.bits());
        tag.putBoolean("custom_road_enabled", packet.customEnabled);
        if (packet.customEnabled) {
            tag.putInt(RoadPainting.STYLE,-1);
            tag.putInt(RoadPainting.AREA_STYLE,0); tag.putInt(RoadPainting.PATH,0); tag.putBoolean(RoadPainting.BATCH,false);
        }
        RoadPainting.clearSelection(tag);ItemData.set(stack,tag);sender.getInventory().setChanged();
    }
}
