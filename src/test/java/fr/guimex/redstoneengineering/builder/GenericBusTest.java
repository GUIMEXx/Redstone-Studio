package fr.guimex.redstoneengineering.builder;

import static java.util.Objects.requireNonNull;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

final class GenericBusTest {
    private final BlockPos a=new BlockPos(17,89,-27);

    @Test void capacityAccountsForBothEndsAndSteps() {
        assertEquals(32,BusPlanner.parallelWidth(a,a.east(255)));
        assertEquals(31,BusPlanner.parallelWidth(a,a.east(256)));
        assertEquals(16,BusPlanner.parallelWidth(a,a.north(511).above(70)));
        assertEquals(0,BusPlanner.parallelWidth(a,a.east(8192)));
        for(int bits:new int[]{32,33,64}) {
            var cfg=new Config(bits,64,Layout.RIGHT,Layout.RIGHT,2,4,Mode.AUTO,true,false,true,
                    new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
            assertEquals(bits==32,cfg.valid());
        }
    }

    @Test void unequalPitchAndDiagonal() {
        for (var ports:List.of(List.of(requireNonNull(a),a.north(3),a.north(5),a.north(10)),
                List.of(Objects.requireNonNull(a),a.west(2).below(2),a.west(4).below(4),a.west(6).below(6)))) {
            var found=BusRows.detect(a,4,null,ports::contains);
            assertEquals(1,found.size());
            assertEquals(ports,found.getFirst().ports());
        }
    }

    @Test void grid() {
        var grid=List.of(Objects.requireNonNull(a),a.east(3),a.east(6),a.below(2),a.below(2).east(3),a.below(2).east(6));
        var found=BusRows.detect(a,6,Direction.SOUTH,grid::contains);
        assertEquals(1,found.size());
        assertEquals(grid,found.getFirst().ports());
    }

    private BusPlanner planner(int width,java.util.function.Predicate<BlockPos> clear) {
        var cfg=new Config(width,64,Layout.RIGHT,Layout.RIGHT,2,4,Mode.AUTO,true,false,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        return new BusPlanner(cfg,new Space() {
            public boolean clear(BlockPos p) { return clear.test(p); }
            public int cost(BlockPos p,int bit) { return clear(p)?1:-1; }
        },false);
    }

    @Test void splitAroundWallAndReturnInOrder() {
        for (var direction:Direction.Plane.HORIZONTAL) {
            var d=Objects.requireNonNull(direction);
            var wall=new HashSet<BlockPos>();
            for(int i=0;i<7;i++)wall.add(a.relative(d,12).relative(d.getClockWise(),i));
            var end=a.relative(d,24);
            var result=planner(4,p->!wall.contains(p)).plan(a,end,null);
            assertTrue(result.valid(),result.reason());
            for(var line:result.lines()) {
                assertTrue(Collections.disjoint(line.path(),wall));
                assertEquals(end.relative(d.getClockWise(),2*line.bit()),line.path().getLast());
                assertTrue(line.path().contains(a.relative(d,12).relative(d.getClockWise(),
                        2*line.bit()+(line.bit()<2?-3:3))));
            }
        }
    }

    @Test void reversedOutputsStaySeparate() {
        var cfg=new Config(4,64,Layout.RIGHT,Layout.RIGHT,2,4,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        var planner=new BusPlanner(cfg,new Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) { return 1; }
        },false);
        var from=List.<BlockPos>of(a,a.east(2),a.east(4),a.east(6));
        var to=from.reversed().stream().<BlockPos>map(p->p.north(26)).toList();
        var plan=planner.mapped(from,to);
        assertTrue(plan.valid(),plan.reason());
        for (var line:plan.lines()) {
            assertEquals(from.get(line.bit()),line.path().getFirst());
            assertEquals(to.get(line.bit()),line.path().getLast());
        }
    }

    @Test void searchContinuesAcrossTicks() {
        var slices=new Slices();
        var end=a.east(1300);
        Plan result=null;
        int ticks=0;
        while(result==null && ticks++<12)
            result=slices.advance(()->planner(1,_->true).plan(a,end,null));
        assertNotNull(result);
        assertTrue(result.valid(),result.reason());
        assertTrue(ticks>1);
        assertEquals(1301,result.lines().getFirst().path().size());
    }

    @Test void stalePathDoesNotSurviveResume() {
        var slices=new Slices();
        var end=a.east(1300);
        assertNull(slices.advance(()->planner(1,_->true).plan(a,end,null)));
        var result=slices.advance(()->planner(1,p->!p.equals(a.east(3))).plan(a,end,null));
        assertTrue(result==null || !result.valid() || !result.lines().getFirst().path().contains(a.east(3)));
    }
}
