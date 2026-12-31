package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

final class BusPlannerTest {
    private static final BlockPos A=new BlockPos(0,100,0);
    private final Set<BlockPos> forbidden=new HashSet<>();
    private final Space world=new Space() {
        public int cost(BlockPos p,int bit) { return clear(p)?1:-1; }
        public boolean clear(BlockPos p) { return !forbidden.contains(p); }
    };

    private Plan plan(Layout start,Layout end,int width,BlockPos b,BlockPos branch) {
        var config=new Config(width,64,start,end,2,4,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),branch,null,false);
        var plan=new BusPlanner(config,world,false).plan(A,b,null);
        if (!plan.valid()) plan=new BusPlanner(config,world,true).plan(A,b,null);
        assertTrue(plan.valid(),plan.reason()+" "+plan.failed());
        assertEquals(1,plan.lines().stream().map(line->line.ticks()).distinct().count());
        for(var line:plan.lines()) {
            int length=0;
            for(int i=0;i<line.path().size();i++) {
                assertFalse(forbidden.contains(line.path().get(i)));
                if (line.delays().containsKey(i)) {
                    assertTrue(line.straight(i));
                    assertTrue(line.delays().get(i)<=4);
                    length=0;
                } else assertTrue(++length<=15);
            }
        }
        return plan;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(Mode.class)
    void horizontalMatrix(Mode mode) {
        for (int width:new int[]{1,2,4,8,14,16,24,32}) {
            boolean sync=width%4==0;
            var config=new Config(width,32,Layout.SOUTH,Layout.SOUTH,2,2,mode,sync,true,true,
                    new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
            var via=mode==Mode.MANUAL?A.east(20):null;
            var plan=new BusPlanner(config,world,false).plan(A,A.east(48),via);
            assertTrue(plan.valid(),width+" "+plan.reason());
            assertEquals(width,plan.lines().size());
            for (var line:plan.lines()) {
                var start=A.south(2*line.bit());
                assertEquals(start,line.path().getFirst());
                assertEquals(start.east(48),line.path().getLast());
                if (via!=null) assertTrue(line.path().contains(start.east(20)));
                assertTrue(line.outputPower(15)>0);
                if (sync || mode==Mode.SYNC) assertEquals(plan.lines().getFirst().ticks(),line.ticks());
            }
        }
    }

    @Test void economyUsesNearbySupportsInThreeDimensions() {
        var config=new Config(2,32,Layout.SOUTH,Layout.SOUTH,2,2,Mode.ECONOMY,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        var existing=new Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) {
                return p.getY()==100 && (p.getZ()==-1 || p.getZ()==3)?0:1;
            }
        };
        var plan=new BusPlanner(config,existing,false).plan(A,A.east(48),null);
        assertTrue(plan.valid(),plan.reason());
        for (var line:plan.lines())
            assertTrue(line.path().stream().filter(p->existing.cost(p,line.bit())==0).count()>=44);
    }

    @Test void oppositeRowsAndParallelNeighbour() {
        var config=new Config(2,32,Layout.SOUTH,Layout.NORTH,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        for (int x=0;x<=32;x++) {
            forbidden.add(A.east(x).north(2));
            forbidden.add(A.east(x).north(4));
        }
        var end=A.east(32).south(8);
        var plan=new BusPlanner(config,world,false).plan(A,end,null);
        assertTrue(plan.valid(),plan.reason());
        for (var line:plan.lines()) {
            assertEquals(A.south(line.bit()*2),line.path().getFirst());
            assertEquals(end.north(line.bit()*2),line.path().getLast());
            for (var p:line.path()) assertTrue(p.getZ()>=0);
        }
    }

    @Test void verticalAndHorizontal() {
        for(var layout:List.of(Layout.UP,Layout.RIGHT,Layout.DOWN,Layout.MATRIX))
            assertEquals(16,plan(layout,layout,16,A.east(140),null).lines().size());
    }

    @Test void conversion() {
        plan(Layout.UP,Layout.SOUTH,3,A.east(40).above(4),null);
        plan(Layout.SOUTH,Layout.UP,4,A.east(50),null);
    }

    @Test void heightsAndObstacles() {
        plan(Layout.UP,Layout.UP,2,A.east(40).below(4),null);
        forbidden.add(A.east(7));
        plan(Layout.UP,Layout.UP,1,A.east(24).below(3),null);
        plan(Layout.UP,Layout.UP,1,A.east(20).south(8).above(3),null);
    }

    @Test void foldedRiserAndWideAdapter() {
        plan(Layout.UP,Layout.UP,1,A.above(8),null);
        plan(Layout.UP,Layout.SOUTH,16,A.east(64),null);
        plan(Layout.SOUTH,Layout.UP,16,A.east(64),null);
    }

    @Test void branches() {
        assertEquals(4,plan(Layout.UP,Layout.UP,2,A.east(28),A.north(45)).lines().size());
    }
}
