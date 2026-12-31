package fr.guimex.redstoneengineering.builder;

import net.minecraft.core.BlockPos;

public final class OffsetDescentJourney extends DescentJourney {
    public OffsetDescentJourney() {
        super(new BlockPos(24,106,29),new BlockPos(28,64,27),BusPlanner.Layout.EAST);
    }
}