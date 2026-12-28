package com.destan.trafficengine.block.entity;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import java.util.Arrays;
import com.destan.trafficengine.block.data.IColorBlockEntity;
import com.destan.trafficengine.block.data.RoadBlock;
import com.destan.trafficengine.data.PaintColor;
import com.destan.trafficengine.data.PixelPattern;
import com.destan.trafficengine.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class ColoredBlockEntity extends SyncedBlockEntity implements IColorBlockEntity {

    // Properties
    private PixelPattern customRoadPattern = PixelPattern.EMPTY;
    public static final String CUSTOM_ROAD_PATTERN = "custom_road_pattern";
    protected PaintColor color = PaintColor.NONE;
    // Road blocks use a second tint for their painted marking. Keeping this
    // separate lets a white/blue marking sit on an already painted road.
    private PaintColor markingColor = PaintColor.NONE;
    private static final String NBT_MARKING_COLOR = "marking_color";
    private static final float[] EMPTY_STROKE = new float[0];
    private static final Cache<StrokeKey, float[]> SHARED_STROKES = CacheBuilder.newBuilder()
        .maximumWeight(16_384).weigher((StrokeKey key, float[] vertices) -> vertices.length).build();

    private record StrokeKey(float[] vertices) {
        @Override public int hashCode() { return Arrays.hashCode(vertices); }
        @Override public boolean equals(Object other) {
            return other instanceof StrokeKey key && Arrays.equals(vertices, key.vertices);
        }
    }

    private static float[] sharedStroke(float[] vertices, boolean copy) {
        if (vertices.length == 0) return EMPTY_STROKE;
        float[] existing = SHARED_STROKES.getIfPresent(new StrokeKey(vertices));
        if (existing != null) return existing;
        float[] stored = copy ? vertices.clone() : vertices;
        existing = SHARED_STROKES.asMap().putIfAbsent(new StrokeKey(stored), stored);
        return existing == null ? stored : existing;
    }

    private float[] strokeVertices = EMPTY_STROKE;
    private int roadDashGap=2;
    private int automaticLinePosition=-1;
    public int getAutomaticLinePosition() {return automaticLinePosition;}
    public int getRoadDashGap() {return roadDashGap;}
    /** Read-only geometry shared by blocks with identical strokes. */
    public float[] getStrokeVertices() {return strokeVertices;}
    public void setStrokeVertices(float[] vertices) {
        setStrokeVertices(vertices,2);
    }
    public void setStrokeVertices(float[] vertices,int dashGap) {
        setStrokeVertices(vertices,dashGap,-1);
    }
    public void setStrokeVertices(float[] vertices,int dashGap,int automaticPosition) {
        setRoadStroke(color, markingColor, vertices, dashGap, automaticPosition);
    }

    public void setRoadStroke(PaintColor base, PaintColor marking, float[] vertices, int dashGap, int automaticPosition) {
        color = base;
        markingColor = marking;
        customRoadPattern = PixelPattern.EMPTY;
        roadDashGap=dashGap==4?4:2;
        automaticLinePosition=Math.max(-1,Math.min(2,automaticPosition));
        strokeVertices = sharedStroke(vertices, true);
        notifyUpdate();
        if (level != null && level.isClientSide) {
            refreshRoadMeshes();
            level.sendBlockUpdated(getBlockPos(),getBlockState(),getBlockState(),3);
        }
    }
    private void refreshRoadMeshes() {
        refreshRoadMeshes(true);
    }

    private void refreshRoadMeshes(boolean neighbours) {
        if (level == null || !level.isClientSide || isRemoved()) return;
        com.destan.trafficengine.client.model.RoadStrokeModels.refresh(this);
        if (!neighbours || !com.destan.trafficengine.item.RoadMarkingMesh.connectedRoad(getBlockState())) return;
        // Changes to a lane's position can change its neighbours even if their block
        // states stay identical. Include one-level slope/asphalt transitions too.
        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) for (int dy=-1;dy<=1;dy++) {
            BlockPos pos=getBlockPos().relative(side).offset(0,dy,0);
            if (com.destan.trafficengine.util.LoadedRoadData.blockEntity(level,pos) instanceof ColoredBlockEntity neighbour
                    && com.destan.trafficengine.item.RoadMarkingMesh.connectedRoad(neighbour.getBlockState())
                    && com.destan.trafficengine.item.RoadMarkingMesh.automaticPosition(neighbour.getBlockState(), neighbour) >= 0) {
                com.destan.trafficengine.client.model.RoadStrokeModels.refresh(neighbour);
                level.sendBlockUpdated(pos,neighbour.getBlockState(),neighbour.getBlockState(),3);
            }
        }
    }
    @Override public void setRemoved() {
        // Chunk packet replacement iterates its entity map while calling this.
        // Looking up neighbours here could insert entities into that same map.
        super.setRemoved();
    }

    protected ColoredBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public ColoredBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COLORED_BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    public void loadAdditional(CompoundTag compound, HolderLookup.Provider provider) {
        PaintColor previousColor = this.color;
        PaintColor previousMarkingColor = this.markingColor;
        float[] previousStroke=strokeVertices;
        PixelPattern previousPattern = customRoadPattern;
        int previousAutomaticPosition=automaticLinePosition;
        super.loadAdditional(compound, provider);
        PixelPattern pattern = compound.contains(CUSTOM_ROAD_PATTERN, net.minecraft.nbt.Tag.TAG_LONG_ARRAY)
            ? PixelPattern.of(compound.getLongArray(CUSTOM_ROAD_PATTERN)) : PixelPattern.EMPTY;
        boolean patternChanged = !previousPattern.equals(pattern);
        if (patternChanged) customRoadPattern = pattern;
        int savedPosition=compound.contains("road_auto_position")?compound.getInt("road_auto_position"):-2;
        automaticLinePosition=customRoadPattern.isEmpty() && savedPosition>=-2 && savedPosition<=2?savedPosition:-1;
        roadDashGap=compound.getInt("road_dash_gap")==4?4:2;
        strokeVertices = customRoadPattern.isEmpty() ? readStroke(compound) : patternChanged ? patternVertices() : previousStroke;
        this.color = PaintColor.getByIndex(compound.getInt(NBT_COLOR));
        if (compound.contains(NBT_MARKING_COLOR)) {
            this.markingColor = PaintColor.getByIndex(compound.getInt(NBT_MARKING_COLOR));
        } else if (getBlockState().getBlock() instanceof RoadBlock) {
            // Older worlds stored a road marking's colour in the single
            // "color" field. Migrate it instead of silently turning it white.
            this.markingColor = this.color;
            this.color = PaintColor.NONE;
        } else {
            this.markingColor = PaintColor.NONE;
        }
        // Colour arrives in block-entity data, after the block-state update.
        // Rebuild the client mesh now instead of waiting for a second click.
        if (level != null && level.isClientSide
                && (previousColor != this.color || previousMarkingColor != this.markingColor

                    || patternChanged || previousAutomaticPosition!=automaticLinePosition
                    || !java.util.Arrays.equals(previousStroke,strokeVertices))) {
            refreshRoadMeshes(previousPattern.isEmpty() || customRoadPattern.isEmpty());
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 3);
        }
    }    

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        if (!customRoadPattern.isEmpty()) tag.putLongArray(CUSTOM_ROAD_PATTERN, customRoadPattern.bits());
        tag.putInt(NBT_COLOR, color.getIndex());
        tag.putInt(NBT_MARKING_COLOR, markingColor.getIndex());
        if (roadDashGap != 2) tag.putInt("road_dash_gap", roadDashGap);
        tag.putInt("road_auto_position",automaticLinePosition);
        if(strokeVertices.length>0 && customRoadPattern.isEmpty()) {
            int[] packed=new int[strokeVertices.length];
            for(int i=0;i<packed.length;i++)packed[i]=Float.floatToRawIntBits(strokeVertices[i]);
            tag.putIntArray("road_stroke",packed);
        }
    }

    private static float[] readStroke(CompoundTag tag) {
        if (!tag.contains("road_stroke", net.minecraft.nbt.Tag.TAG_INT_ARRAY)) return EMPTY_STROKE;
        int[] packed = tag.getIntArray("road_stroke");
        if (packed.length == 0 || packed.length > 384 || packed.length % 12 != 0) return EMPTY_STROKE;
        float[] vertices = new float[packed.length];
        for (int i = 0; i < vertices.length; i++) {
            float value = Float.intBitsToFloat(packed[i]);
            if (!Float.isFinite(value) || value < 0 || value > 1.01F) return EMPTY_STROKE;
            vertices[i] = value;
        }
        return sharedStroke(vertices, false);
    }

    /* GETTERS AND SETTERS */
    @Override
    public void setColor(PaintColor color) {
        this.color = color;
        notifyUpdate();
        getLevel().sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 3);
    }

    @Override
    public PaintColor getColor() {
        return this.color;
    }

    public PaintColor getMarkingColor() {
        return markingColor;
    }

    public void setRoadColors(PaintColor baseColor, PaintColor newMarkingColor) {
        this.color = baseColor;
        this.markingColor = newMarkingColor;
        notifyUpdate();
        getLevel().sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 3);
    }

    public PixelPattern getCustomRoadPattern() { return customRoadPattern; }
    private float[] patternVertices() {
        if (level == null || !level.isClientSide || !getBlockState().hasProperty(RoadBlock.FACING)) return EMPTY_STROKE;
        int turns = switch (getBlockState().getValue(RoadBlock.FACING)) {
            case EAST -> 1; case SOUTH -> 2; case WEST -> 3; default -> 0;
        };
        return customRoadPattern.sharedRoadVertices((float)com.destan.trafficengine.item.RoadMarkingMesh.height(getBlockState()) + com.destan.trafficengine.item.RoadMarkingMesh.LIFT, turns);
    }
    public void setCustomRoadMarking(PaintColor baseColor, PaintColor marking, PixelPattern pattern) {
        boolean touchesConnections = customRoadPattern.isEmpty() || pattern.isEmpty();
        this.color = baseColor;
        this.markingColor = marking;
        customRoadPattern = pattern;
        automaticLinePosition = -1;
        strokeVertices = pattern.isEmpty() ? EMPTY_STROKE : patternVertices();
        notifyUpdate();
        if (level != null && level.isClientSide) {
            refreshRoadMeshes(touchesConnections);
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }


    @Override public void setLevel(Level level) {
        super.setLevel(level);
        if (!customRoadPattern.isEmpty()) strokeVertices = patternVertices();
    }

    @Override public void setBlockState(BlockState state) {
        BlockState before = getBlockState();
        super.setBlockState(state);
        if (level == null || !level.isClientSide || customRoadPattern.isEmpty() || !state.hasProperty(RoadBlock.FACING)) return;
        boolean heightChanged = com.destan.trafficengine.item.RoadMarkingMesh.height(before)
                != com.destan.trafficengine.item.RoadMarkingMesh.height(state);
        if (heightChanged || !before.hasProperty(RoadBlock.FACING)
                || before.getValue(RoadBlock.FACING) != state.getValue(RoadBlock.FACING)) {
            strokeVertices = patternVertices();
            refreshRoadMeshes(heightChanged);
        }
    }

}
