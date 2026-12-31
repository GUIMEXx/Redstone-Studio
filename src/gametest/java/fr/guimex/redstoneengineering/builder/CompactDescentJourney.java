package fr.guimex.redstoneengineering.builder;

import net.minecraft.core.BlockPos;

public final class CompactDescentJourney extends DescentJourney {
    public CompactDescentJourney() {
        super(new BlockPos(46,127,27),new BlockPos(46,81,27),BusPlanner.Layout.EAST,9,BusPlanner.Mode.COMPACT);
    }
}