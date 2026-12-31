package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class BusPowerTest {
    private final BlockPos a=new BlockPos(0,200,0);
    private final Config config=new Config(1,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.SHORT,true,false,true,
            new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
    private final Space free=new Space() {
        public boolean clear(BlockPos p) { return true; }
        public int cost(BlockPos p,int bit) { return 1; }
    };

    @Test void unknownFeedMovesOnlyTheNecessaryRelay() {
        var space=new Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) { return 1; }
            public boolean unknownSource(Line line) { return true; }
            public int downstream(Line line) { return 4; }
        };
        var route=new BusPlanner(config,space,false).plan(a,a.east(18),null);
        assertTrue(route.valid());
        var line=route.lines().getFirst();
        assertEquals(1,line.ticks());
        assertEquals(java.util.Set.of(6),line.delays().keySet());
        assertEquals(4,line.outputPower(6));
        assertEquals(0,line.outputPower(5));
    }

    @Test void existingDustBothSides() {
        for(int up=0;up<=15;up++) for(int down=0;down<=15;down++) {
            int power=15-up,required=1+down;
            var space=new Space() {
                public boolean clear(BlockPos p) { return true; }
                public int cost(BlockPos p,int bit) { return 1; }
                public int inputPower(Line line) { return power; }
                public int downstream(Line line) { return required; }
            };
            var plan=new BusPlanner(config,space,false).plan(a,a.east(8),null);
            assertEquals(power>0 && required<=15,plan.valid(),up+" / "+down);
            if (!plan.valid()) {
                assertEquals(power==0?"input":"downstream",plan.reason());
                continue;
            }
            var line=plan.lines().getFirst();
            assertTrue(line.outputPower(power)>=required);
            if (power-8>=required) assertTrue(line.delays().isEmpty());
            assertTrue(line.delays().keySet().stream().allMatch(i->line.straight(i)));
        }
    }

    @Test void independentReceiverOnC() {
        var cfg=new Config(1,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.AUTO,true,true,true,
                config.base(),Map.of(),a.west(9),null,false);
        var space=new Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) { return 1; }
            public int downstream(Line line) { return line.copy()?15:1; }
        };
        var plan=new BusPlanner(cfg,space,false).plan(a,a.east(20),null);
        assertTrue(plan.valid(),plan.reason());
        assertEquals(15,plan.lines().getLast().outputPower(15));
        assertEquals(plan.lines().getFirst().ticks(),plan.lines().getLast().ticks());
    }

    @Test void thresholdsAndBounds() {
        assertFalse(config.withMinOutput(0).valid());
        assertFalse(config.withMinOutput(16).valid());
        for (int length:new int[]{3,14,15,16,17,31,32,33,81}) for (int min=1;min<=15;min++) {
            var plan=new BusPlanner(config.withMinOutput(min),free,false).plan(a,a.east(length-1),null);
            assertTrue(plan.valid(),length+" "+min);
            var line=plan.lines().getFirst();
            assertTrue(line.outputPower(15)>=min);
            assertFalse(line.delays().containsKey(0) || line.delays().containsKey(length-1));
        }
    }

    @Test void predictionsMatchMeasuredStructureOutputs() {
        // Puissances stabilisées de StructureJourney, masque 255, huit pistes.
        for(int shape=1;shape<=4;shape++) for(var dir:net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var f=new StructureFixture(shape,8,Objects.requireNonNull(dir),Objects.requireNonNull(a));
            var plan=new BusPlanner(f.config(),free,false).plan(a,f.b(),null);
            assertTrue(plan.valid(),plan.reason());
            assertEquals(8,plan.lines().size());
            for(var line:plan.lines()) {
                int measured=switch(shape) {
                    case 1 -> 7;
                    case 2 -> 3;
                    case 3 -> 4-line.bit()%2;
                    default -> 2-line.bit()%2;
                };
                assertEquals(measured,line.outputPower(15),f+" bit="+line.bit());
            }
        }
    }

    @Test void synchronizationNeedsRoomForTheExtraDelay() {
        var shortLine=new Line(0,List.<BlockPos>of(a,a.east()),new TreeMap<>());
        var longPath=new ArrayList<BlockPos>();
        for(int i=0;i<17;i++) longPath.add(a.south(2).east(i));
        var lines=List.<Line>of(shortLine,new Line(1,longPath,new TreeMap<>()));
        var plan=new BusPlanner(config,free,false).finish(lines,false);
        assertFalse(plan.valid());
        assertEquals("sync",plan.reason());
    }

    @Test void noLandingIsNotAnImpossiblePath() {
        var plan=new BusPlanner(config.withMinOutput(15),free,false).plan(a,a.east(),null);
        assertFalse(plan.valid());
        assertEquals("power",plan.reason());
    }

    @Test void slopeAndBranches() {
        var cfg=new Config(1,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.AUTO,true,true,true,
                config.base(),Map.of(),a.west(9),null,false).withMinOutput(12);
        var plan=new BusPlanner(cfg,free,false).plan(a,a.east(20),null);
        assertTrue(plan.valid(),plan.reason());
        assertEquals(2,plan.lines().size());
        for (var line:plan.lines()) {
            assertTrue(line.outputPower(15)>=12);
            assertEquals(plan.lines().getFirst().ticks(),line.ticks());
        }
        var slope=new Line(0,List.<BlockPos>of(a,a.east().above(),a.east(2)),Map.of());
        assertEquals(2,slope.outputPower(4));
        assertEquals(0,slope.outputPower(2));
    }

    @Test void t06BalancesTicksAndPreservesPower() {
        var lines=new ArrayList<Line>();
        for (int rt:new int[]{3,5,4,2}) {
            int bit=lines.size();
            var path=new ArrayList<BlockPos>();
            for(int i=0;i<=16*rt;i++) path.add(a.south(2*bit).east(i));
            lines.add(new Line(bit,path,new TreeMap<>()));
        }
        var plan=new BusPlanner(config,free,false).finish(lines,false);
        assertTrue(plan.valid(),plan.reason());
        assertEquals(List.of(3,5,4,2),lines.stream().map(l->l.delays().size()).toList());
        for (var line:lines) {
            assertEquals(5,line.ticks());
            assertEquals(15,line.outputPower(15));
        }
    }
}
