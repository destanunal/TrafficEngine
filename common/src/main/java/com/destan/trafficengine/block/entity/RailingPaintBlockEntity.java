package com.destan.trafficengine.block.entity;

import com.destan.trafficengine.block.PedestrianRailingBlock;
import com.destan.trafficengine.block.data.IColorBlockEntity;
import com.destan.trafficengine.block.data.RailingPaintSection;
import com.destan.trafficengine.data.PaintColor;
import com.destan.trafficengine.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

/** One shared paint entity per railing block. Paint changes invalidate only that model. */
public final class RailingPaintBlockEntity extends SyncedBlockEntity implements IColorBlockEntity {
    private static final String NBT_INFILL = "infill_color";
    private static final int BARE_METAL = 0xFFA2A4A6;
    private record Coat(PaintColor frame, PaintColor infill) {
        boolean isBare() { return frame == PaintColor.NONE && infill == PaintColor.NONE; }
    }
    private static final Coat BARE = new Coat(PaintColor.NONE, PaintColor.NONE);
    private volatile Coat coat = BARE;

    public RailingPaintBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.RAILING_PAINT_BLOCK_ENTITY.get(), pos, state);
    }

    @Override public void setLevel(net.minecraft.world.level.Level world) {
        super.setLevel(world);
        schedulePaintVariant();
    }

    private void schedulePaintVariant() {
        // Old saves can contain dye on a gray block state. Normalize it after loading.
        if (level != null && !level.isClientSide && hasPaint() && getBlockState().getValue(PedestrianRailingBlock.GRAY))
            level.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    public boolean hasPaint() { return !coat.isBare(); }

    public static int tint(boolean gray, PaintColor color) {
        if (gray) return 0xFFFFFFFF;
        return color == PaintColor.NONE ? BARE_METAL : color.getTextureARGB();
    }

    public PaintColor colorForQuad(int index) {
        Coat current = coat;
        return index == 1 ? current.infill() : current.frame();
    }

    @Override public PaintColor getColor() {
        Coat current = coat;
        return current.frame() == PaintColor.NONE ? current.infill() : current.frame();
    }

    @Override public void setColor(PaintColor value) {
        paint(RailingPaintSection.ALL, value);
    }

    public boolean paint(RailingPaintSection section, PaintColor value) {
        if (level == null || level.isClientSide || value == null) return false;
        Coat current = coat;
        PaintColor frame = section == RailingPaintSection.INFILL ? current.frame() : value;
        PaintColor infill = section == RailingPaintSection.FRAME ? current.infill() : value;
        boolean gray = frame == PaintColor.NONE && infill == PaintColor.NONE;
        BlockState state = getBlockState();
        if (frame == current.frame() && infill == current.infill() && state.getValue(PedestrianRailingBlock.GRAY) == gray)
            return false;
        coat = gray ? BARE : new Coat(frame, infill);
        if (state.getValue(PedestrianRailingBlock.GRAY) != gray)
            level.setBlockAndUpdate(worldPosition, state.setValue(PedestrianRailingBlock.GRAY, gray));
        notifyUpdate();
        return true;
    }

    private static PaintColor readColor(CompoundTag tag, String key, PaintColor fallback) {
        if (!tag.contains(key)) return fallback;
        int index = tag.getInt(key);
        return index >= -1 && index <= 15 ? PaintColor.getByIndex(index) : PaintColor.NONE;
    }

    @Override public void loadAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider provider) {
        Coat before = coat;
        super.loadAdditional(tag, provider);
        PaintColor frame = readColor(tag, NBT_COLOR, PaintColor.NONE);
        // Existing saves contain one color. Apply it to both sections.
        PaintColor infill = readColor(tag, NBT_INFILL, frame);
        coat = frame == PaintColor.NONE && infill == PaintColor.NONE ? BARE : new Coat(frame, infill);
        schedulePaintVariant();
        if (level != null && level.isClientSide) {
            BlockState state = getBlockState();
            boolean gray = coat.isBare();
            if (tag.contains(NBT_COLOR) && state.getValue(PedestrianRailingBlock.GRAY) != gray)
                level.setBlock(worldPosition, state.setValue(PedestrianRailingBlock.GRAY, gray), 2 | 16);
            if (!coat.equals(before)) {
                level.sendBlockUpdated(worldPosition, state, state, 3);
                level.setBlocksDirty(worldPosition, state, state);
            }
        }
    }

    @Override protected void saveAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        Coat current = coat;
        tag.putInt(NBT_COLOR, current.frame().getIndex());
        if (current.frame() != current.infill()) tag.putInt(NBT_INFILL, current.infill().getIndex());
    }
}
