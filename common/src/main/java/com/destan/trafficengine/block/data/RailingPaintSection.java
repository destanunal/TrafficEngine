package com.destan.trafficengine.block.data;

import com.destan.trafficengine.block.PedestrianRailingBlock;
import com.destan.trafficengine.block.PedestrianRailingGateBlock;
import com.destan.trafficengine.block.SlopedPedestrianRailingBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The brush uses the same two paint sections on all railing models. */
public enum RailingPaintSection {
    ALL, FRAME, INFILL;

    public static RailingPaintSection at(BlockState state, BlockPos pos, Vec3 hit) {
        double x = hit.x - pos.getX() - .5;
        double z = hit.z - pos.getZ() - .5;
        double y = (hit.y - pos.getY()) * 16;
        if (state.getBlock() instanceof PedestrianRailingGateBlock) {
            Direction facing = state.getValue(PedestrianRailingGateBlock.FACING);
            double across = x * -facing.getStepZ() + z * facing.getStepX();
            double depth = x * facing.getStepX() + z * facing.getStepZ();
            if (Math.abs(across) >= 6.0 / 16 && Math.abs(depth) <= 1.3 / 16) return FRAME;
            return y >= 15 || y <= 3.5 ? FRAME : INFILL;
        }

        y += state.getValue(PedestrianRailingBlock.SINK) * 2;
        if (state.getBlock() instanceof SlopedPedestrianRailingBlock) {
            Direction facing = state.getValue(SlopedPedestrianRailingBlock.FACING);
            double along = x * facing.getStepX() + z * facing.getStepZ();
            if (Math.abs(along) <= 1.1 / 16 || Math.abs(along - 1) <= 1.1 / 16) return FRAME;
            if (along < 0) return y >= 15 || y <= 3.5 ? FRAME : INFILL;
            int rise = state.getValue(SlopedPedestrianRailingBlock.RISE);
            boolean descending = state.getValue(SlopedPedestrianRailingBlock.DESCENDING);
            if (descending) rise = Math.min(rise, 8 - state.getValue(PedestrianRailingBlock.SINK));
            // The model uses steps centred at each sixteenth of the panel.
            double grade = (Math.floor(Math.min(along, 15.999 / 16) * 16) + .5) / 16;
            y -= (descending ? -2 : 2) * rise * grade;
            return y >= 15 || y <= SlopedPedestrianRailingBlock.lowerRailHeight(rise) + 1 ? FRAME : INFILL;
        }
        if (Math.max(Math.abs(x), Math.abs(z)) <= 1.251 / 16) return FRAME;
        return y >= 15 || y <= 3.4 ? FRAME : INFILL;
    }
}
