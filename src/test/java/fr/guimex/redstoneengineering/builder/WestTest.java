package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class WestTest {
    private static final BlockPos A=new BlockPos(-12,57,12);
    private static Plan check(Layout layout,int width,int height,int run,Space space) {
        var row=Direction.valueOf(Objects.requireNonNull(layout.name()));
        var b=A.relative(row,-5).relative(row.getCounterClockWise(),run).above(height);
        var cfg=new Config(width,32,layout,layout,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        var slices=new Slices(64);
        Plan plan=null;
        while (plan==null && slices.steps()<3500) plan=slices.advance(()->new BusPlanner(cfg,space,false).plan(A,b,null));
        assertNotNull(plan);
        System.out.println("R07F "+layout+" "+width+" "+b+" steps="+slices.steps()+" expanded="+slices.expanded()+
                " us="+slices.searchNanos()/1000+" "+plan.reason());
        assertTrue(plan.valid(),plan.reason());
        assertEquals(0,slices.expanded());
        assertEquals(width,plan.lines().size());
        var owned=new HashMap<BlockPos,Integer>();
        for (var line:plan.lines()) {
            assertEquals(A.relative(row,line.bit()*2),line.path().getFirst());
            assertEquals(b.relative(row,line.bit()*2),line.path().getLast());
            assertEquals(plan.lines().getFirst().ticks(),line.ticks());
            assertTrue(line.outputPower(15)>=cfg.minOutput());
            for (var i:line.delays().keySet()) assertTrue(line.straight(i));
            assertTrue(java.util.stream.IntStream.range(2,line.path().size()).anyMatch(line::needsGlass));
            for (var p:line.path()) {
                assertNull(owned.put(p,line.bit()));
                for (int dy=-1;dy<=1;dy++) for (var d:Direction.Plane.HORIZONTAL)
                    assertEquals(line.bit(),owned.getOrDefault(p.above(dy).relative(Objects.requireNonNull(d)),line.bit()));
            }
        }
        return plan;
    }

    @Test void owner() { check(Layout.WEST,8,47,1,BusPlanner.EMPTY_VOLUME); }

    @Test void lastLaneMovesTheWholeGroup() {
        var space=new Space() {
            int refused;
            public boolean clear(BlockPos p) { return !p.equals(A.west(14).south(4)); }
            public int cost(BlockPos p,int bit) {
                if (clear(p)) return 1;
                assertEquals(7,bit);
                refused++;
                return -1;
            }
        };
        var plan=check(Layout.WEST,8,47,1,space);
        assertEquals(1,space.refused);
        for (var line:plan.lines()) assertEquals(A.west(2*line.bit()).north(),line.path().get(1));
    }

    @Test void retriesOnlyTheBlockedExit() {
        var space=new Space() {
            int visits,blocked;
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) {
                if (p.equals(new BlockPos(-12,57,-7))) visits++;
                if (p.equals(new BlockPos(-11,57,15)) || p.equals(new BlockPos(-11,104,-4))) {
                    blocked++;
                    return -1;
                }
                return 1;
            }
        };
        var plan=check(Layout.WEST,8,47,1,space);
        assertEquals(2,space.blocked);
        assertEquals(1,space.visits);
        assertTrue(plan.lines().getFirst().path().contains(new BlockPos(-11,104,-5)));
    }

    @Test void rotationsAndWidths() {
        for (var layout:List.of(Layout.NORTH,Layout.EAST,Layout.SOUTH,Layout.WEST))
            for (int rise:new int[]{46,47,48}) check(layout,8,rise,1,BusPlanner.EMPTY_VOLUME);
        for (int n:new int[]{16,32}) check(Layout.WEST,n,47,1,BusPlanner.EMPTY_VOLUME);
        for (int run:new int[]{-1,0}) check(Layout.WEST,8,47,run,BusPlanner.EMPTY_VOLUME);
    }
}
