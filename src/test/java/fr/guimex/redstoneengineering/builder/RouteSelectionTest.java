package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.RouteSelection.Metrics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class RouteSelectionTest {
    private final @org.jspecify.annotations.NonNull BlockPos a=new BlockPos(0,100,0);
    private final Set<BlockPos> corridors=RouteFixture.corridors(a);
    private final Space space=new Space() {
        public boolean clear(BlockPos p) { return true; }
        public int cost(BlockPos p,int bit) { return corridors.contains(p)?0:-1; }
    };

    private static Config config(Mode mode) {
        return new Config(1,32,Layout.RIGHT,Layout.RIGHT,2,2,mode,true,false,false,
                new Finish(Material.WOOL,DyeColor.PURPLE),Map.of(),null,null,false);
    }

    @Test void groupingEnvelopeResourcesAndMaximumDelay() {
        var empty=new Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) { return bit==0?0:1; }
        };
        var first=new Line(0,List.<BlockPos>of(a,a.east(),a.east(2)),Map.of(1,2));
        var b=a.south(2).above(2);
        var second=new Line(1,List.<BlockPos>of(b,b.east(),b.east(2)),Map.of(1,3));
        var pair=new Plan(List.<Line>of(first,second),-1,"");
        // Trois tranches de largeur 3 et hauteur 4. Deux relais, quatre poudres, trois supports.
        assertEquals(new Metrics(0,3,6,2,0,36,13,12),RouteSelection.measure(pair,empty));
        var c=a.south(4).above(2);
        var far=new Line(1,List.<BlockPos>of(c,c.east(),c.east(2)),Map.of(1,3));
        var loose=new Plan(List.<Line>of(first,far),-1,"");
        for (Mode mode:List.of(Mode.COMPACT,Mode.ORDERED,Mode.BALANCED))
            assertSame(pair,RouteSelection.choose(loose,pair,mode,empty));
    }

    private static void prefer(Mode mode,Metrics winner,Metrics loser) {
        assertTrue(winner.compare(loser,mode)<0,mode.name());
        assertTrue(loser.compare(winner,mode)>0,mode.name());
        assertEquals(0,winner.compare(winner,mode));
    }

    @Test void t05a() {
        var shortPath=new Metrics(0,4,40,3,4,90,46,8);
        var fastPath=new Metrics(0,3,46,3,4,100,52,8);
        prefer(Mode.FAST,fastPath,shortPath);
        prefer(Mode.SHORT,shortPath,fastPath);
    }

    @Test void oneTickOutweighsMoreThanOneHundredCells() {
        var slow=new Metrics(0,20,150,15,0,300,180,0);
        var fast=new Metrics(0,19,270,18,0,540,306,0);
        prefer(Mode.FAST,fast,slow);
        prefer(Mode.SHORT,slow,fast);
    }

    @Test void strategiesAndTies() {
        var base=new Metrics(0,4,40,3,4,90,46,8);
        prefer(Mode.COMPACT,base,new Metrics(0,1,30,1,0,91,32,0));
        prefer(Mode.ECONOMY,base,new Metrics(0,1,30,1,0,60,47,0));
        prefer(Mode.ORDERED,base,new Metrics(0,1,30,1,5,60,32,0));
        prefer(Mode.ORDERED,base,new Metrics(0,1,30,1,4,60,32,9));
        assertEquals(268,base.balanced());
        prefer(Mode.BALANCED,base,new Metrics(0,1,30,1,0,200,32,0));
        prefer(Mode.FAST,base,new Metrics(0,4,41,1,0,82,43,0));
        prefer(Mode.SHORT,base,new Metrics(0,5,40,1,0,80,42,0));
        for (Mode mode:List.of(Mode.FAST,Mode.SHORT)) {
            prefer(mode,base,new Metrics(0,4,40,4,0,80,42,0));
            prefer(mode,base,new Metrics(0,4,40,3,5,80,42,0));
        }
    }

    @Test void physicalCorridorsAndSymmetricSelection() {
        for (var mode:Mode.values()) if (mode.ranked()) {
            var cfg=config(mode);
            var b=a.east(38);
            var first=new BusPlanner(cfg,space,false).plan(a,b,null);
            var second=BusPlanner.alternate(cfg,space).plan(a,b,null);
            assertTrue(first.valid() && second.valid(),mode.name());
            var selected=RouteSelection.choose(first,second,mode,space);
            assertEquals(selected,RouteSelection.choose(second,first,mode,space));
            var metrics=RouteSelection.measure(selected,space);
            System.out.println(mode+" "+metrics);
            if (mode==Mode.FAST || mode==Mode.SHORT) {
                assertNotEquals(first,second);
                assertEquals(mode==Mode.FAST?47:45,metrics.length());
                assertEquals(mode==Mode.FAST?2:3,metrics.delay());
            }
            assertEquals(metrics.length()+2*metrics.repeaters(),metrics.resources());
        }
    }

    @Test void equalGeometryScoresRisksAndRejectedCandidates() {
        var left=new Plan(List.<Line>of(new Line(0,List.<BlockPos>of(a,a.north(),a.north().east(),a.east()),Map.of())),-1,"");
        var right=new Plan(List.<Line>of(new Line(0,List.<BlockPos>of(a,a.south(),a.south().east(),a.east()),Map.of())),-1,"");
        var risky=new Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) { return 1; }
            public int risks(BlockPos p,int bit) { return p.equals(a.north())?1:0; }
        };
        var free=new Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) { return 1; }
        };
        var budget=new Plan(List.of(),0,"budget");
        var invalid=new Plan(List.of(),0,"relay");
        for (var mode:Mode.values()) if (mode.ranked()) {
            assertEquals(RouteSelection.measure(left,free),RouteSelection.measure(right,free));
            assertEquals(RouteSelection.choose(left,right,mode,free),RouteSelection.choose(right,left,mode,free));
            assertSame(right,RouteSelection.choose(left,right,mode,risky));
            assertSame(left,RouteSelection.choose(invalid,left,mode,free));
            assertSame(left,RouteSelection.choose(left,budget,mode,free));
            assertSame(budget,RouteSelection.choose(invalid,budget,mode,free));
            assertSame(budget,RouteSelection.choose(budget,invalid,mode,free));
        }
    }

    @Test void exhaustedSearchIsDifferentFromSealedPort() {
        var b=a.east(20);
        for (int radius:List.of(1,2)) {
            var limit=new java.util.concurrent.atomic.AtomicBoolean();
            var ring=new Space() {
                public boolean clear(BlockPos p) { return true; }
                public int cost(BlockPos p,int bit) { return p.distManhattan(Objects.requireNonNull(b))==radius?-1:0; }
                public void limitReached() { limit.set(true); }
            };
            var plan=new BusPlanner(config(Mode.SHORT),ring,false).plan(a,b,null);
            assertFalse(plan.valid());
            assertEquals(radius==1?"path":"budget",plan.reason());
            assertEquals(radius==2,limit.get());
        }
    }
}
