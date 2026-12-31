package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class CalculationTest {
    private final BlockPos a=new BlockPos(0,170,0),b=a.offset(9,64,6);
    private final Config config=new Config(8,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.AUTO,true,true,true,
            new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
    private static final class Terrain implements Space {
        int calls;
        public boolean clear(BlockPos p) {
            return p.getY()!=202 || p.getX()<-16 || p.getX()>58 || p.getZ()<-32 || p.getZ()>48;
        }
        public int cost(BlockPos p,int bit) {
            calls++;
            return clear(p) && clear(p.below())?1:-1;
        }
    }

    @Test void electricalChecksShareTheSliceBudget() {
        var terrain=new Space() {
            int reads;
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) { return 1; }
            public int inputPower(BlockPos p) { reads++; return 15; }
        };
        var start=new BlockPos(11,100,13);
        var end=new BlockPos(11,64,4);
        var expected=new BusPlanner(config,terrain,false).structures(start,end,Vertical.AUTO);
        assertTrue(expected.valid());
        int reads=terrain.reads;
        terrain.reads=0;
        var slices=new Slices(1);
        Plan result=null;
        int peak=0;
        while (result==null && slices.steps()<4096) {
            int before=terrain.reads;
            result=slices.advance(()->new BusPlanner(config,terrain,false).structures(start,end,Vertical.AUTO));
            peak=Math.max(peak,terrain.reads-before);
        }
        assertEquals(expected,result);
        assertEquals(reads,terrain.reads);
        assertEquals(1,peak);
    }

    @Test void resumesInsideLaneWithoutRepeatingVisits() {
        var terrain=new Terrain();
        var expected=new BusPlanner(config,terrain,false).plan(a,b,null);
        assertTrue(expected.valid());
        int calls=terrain.calls;
        terrain.calls=0;
        var slices=new Slices(7);
        Plan actual=null;
        while (actual==null && slices.steps()<1000) actual=slices.advance(()->new BusPlanner(config,terrain,false).plan(a,b,null));
        assertEquals(expected,actual);
        assertEquals(calls,terrain.calls);
        assertTrue(slices.steps()>100);
        assertEquals(0,slices.expanded());
        System.out.println("R07E visits="+calls+" steps="+slices.steps()+" RT="+expected.lines().getFirst().ticks());
        for (var line:expected.lines()) {
            assertEquals(expected.lines().getFirst().ticks(),line.ticks());
            assertTrue(line.outputPower(15)>=config.minOutput());
            for (int i:line.delays().keySet()) assertTrue(line.straight(i));
        }
    }

    @Test void reconnectTwoFlightsAndBacktrack() {
        var space=new Space() {
            public boolean clear(BlockPos p) {
                if (p.getY()==186) return p.getX()<-16;
                if (p.getY()==218) return p.getX()>26;
                return true;
            }
            public int cost(BlockPos p,int bit) { return clear(p) && clear(p.below())?1:-1; }
        };
        var slices=new Slices(15);
        Plan result=null;
        while (result==null && slices.steps()<500) result=slices.advance(()->new BusPlanner(config,space,false).plan(a,b,null));
        assertNotNull(result);
        assertTrue(result.valid(),result.reason());
        assertEquals(0,slices.expanded());
        assertEquals(8,result.lines().size());
        for (var line:result.lines()) {
            var path=line.path();
            assertEquals(a.south(2*line.bit()),path.getFirst());
            assertEquals(b.south(2*line.bit()),path.getLast());
            assertEquals(result.lines().getFirst().ticks(),line.ticks());
            assertTrue(line.outputPower(15)>0);
            assertEquals(path.size(),new HashSet<>(path).size());
            int dust=0;
            for (int i=0;i<path.size();i++) {
                assertTrue(space.clear(path.get(i)));
                if (line.delays().containsKey(i)) {
                    assertTrue(line.straight(i));
                    dust=0;
                } else assertTrue(++dust<=15);
            }
        }
    }

    @Test void capacityIsSeparate() {
        assertEquals("capacity",new BusPlanner(config,new Terrain(),false).plan(a,a.above(1100),null).reason());
    }

    @Test void cancelReleasesWork() {
        var slices=new Slices(5);
        var terrain=new Terrain();
        assertNull(slices.advance(()->new BusPlanner(config,terrain,false).plan(a,b,null)));
        int calls=terrain.calls;
        slices.cancel();
        assertNull(slices.advance(()->new BusPlanner(config,terrain,false).plan(a,b,null)));
        assertTrue(slices.cancelled());
        assertEquals(calls,terrain.calls);
    }

    @Test void blockedPortIsNotAnExhaustedSearch() {
        var space=new Space() {
            public boolean clear(BlockPos p) { return false; }
            public int cost(BlockPos p,int bit) { return -1; }
        };
        var slices=new Slices(9);
        Plan result=null;
        while (result==null && slices.steps()<30) result=slices.advance(()->new BusPlanner(config,space,false).plan(a,b,null));
        assertNotNull(result);
        assertFalse(result.valid());
        assertNotEquals("budget",result.reason());
        assertEquals(0,slices.expanded());
    }

    @Test void resumeFrontier() {
        var terrain=new Terrain();
        var flat=new Config(1,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.FIXED,false,false,true,config.base(),Map.of(),null,null,false);
        var end=a.east(60).south(8);
        var expected=new BusPlanner(flat,terrain,false).plan(a,end,null);
        var slices=new Slices(3);
        Plan plan=null;
        while (plan==null && slices.steps()<1000) plan=slices.advance(()->new BusPlanner(flat,terrain,false).plan(a,end,null));
        assertTrue(expected.valid());
        assertEquals(expected,plan);
        assertTrue(slices.steps()>10);
        assertTrue(slices.expanded()<=slices.steps()*3);
    }
}
