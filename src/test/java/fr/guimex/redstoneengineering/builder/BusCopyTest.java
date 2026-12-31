package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class BusCopyTest {
    private final BlockPos a=new BlockPos(-24,180,0);
    private final Space free=new Space() {
        public boolean clear(BlockPos p) { return true; }
        public int cost(BlockPos p,int bit) { return 1; }
    };

    private Config config(int width) {
        return new Config(width,32,Layout.UP,Layout.UP,2,2,Mode.SHORT,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
    }

    @Test void weakInputAtFork() {
        var weak=new Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) { return 1; }
            public int inputPower(Line line) {
                // Poudre en amont de A, dans l’axe de B seulement.
                return Objects.equals(line.path().get(1),a.east())?3:15;
            }
        };
        var cfg=config(1).withCopy(a.north(20),BusCopy.ALL);
        var plan=new BusPlanner(cfg,weak,false).plan(a,a.east(48),null);
        assertTrue(plan.valid(),plan.reason());
        for(var line:plan.lines()) assertTrue(line.outputPower(3)>0,line.toString());
    }

    @Test void selection() {
        assertEquals(List.of(0,3,4,5,12),BusCopy.parse("12, 0, 3-5",false).bits());
        for (String invalid:List.of("2,2","3-1","1,,2","-1","32","8","1-3,3","a"))
            assertFalse(BusCopy.parse(invalid,false).valid(8),invalid);
        assertEquals("A2 → C0, A5 → C1",BusCopy.parse("2,5",true).mapping(8));
    }

    @Test void classicAndCollisions() {
        var b=a.east(48);
        var cfg=config(8);
        assertEquals(8,new BusPlanner(cfg,free,false).plan(a,b,null).lines().size());
        for (var c:List.<BlockPos>of(a,b,b.above(2))) assertFalse(new BusPlanner(cfg.withCopy(c,BusCopy.ALL),free,false).plan(a,b,null).valid());
    }

    @Test void fullAndSelective() {
        for(boolean independent:new boolean[]{true,false}) {
            verify(8,"",14,independent);
            verify(8,"2,5",14,independent);
            verify(8,"5",14,independent);
            verify(8,"1-4",18,independent);
            verify(16,"0,3,5,12",34,independent);
        }
    }

    private void verify(int width,String bits,int distance,boolean independent) {
        var copy=BusCopy.parse(bits,independent);
        var c=a.east(18).north(distance);
        var cfg=config(width).withCopy(c,copy).withMinOutput(2);
        var plan=new BusPlanner(cfg,free,false).plan(a,a.east(48),null);
        assertTrue(plan.valid(),copy+" "+plan.failed()+" "+plan.reason());
        var main=plan.lines().stream().filter(l->!l.copy()).toList();
        var taps=plan.lines().stream().filter(l->l.copy()).toList();
        assertEquals(width,main.size());
        assertEquals(bits.isEmpty()?width:copy.bits().size(),taps.size());
        assertEquals(1,main.stream().map(l->l.ticks()).distinct().count());
        assertEquals(1,taps.stream().map(l->l.ticks()).distinct().count());
        if (!independent) assertEquals(main.getFirst().ticks(),taps.getFirst().ticks());
        if (independent && bits.isEmpty()) assertNotEquals(main.getFirst().ticks(),taps.getFirst().ticks());
        for(var l:main) assertEquals(a.east(48).above(l.bit()*2),l.path().getLast());
        for(int i=0;i<taps.size();i++) {
            var line=taps.get(i);
            assertEquals(c.above(i*2),line.path().getLast());
            assertEquals(i,copy.slot(line.bit()));
            var b=main.get(line.bit());
            assertEquals(18,line.fork());
            assertEquals(b.path().subList(0,19),line.path().subList(0,19));
            assertEquals(1,line.delays().get(15));
            for(int j=0;j<=18;j++) assertEquals(b.delays().get(j),line.delays().get(j));
            for(var arm:List.of(b,line)) {
                assertTrue(arm.delays().keySet().stream().anyMatch(k->k>18));
                assertTrue(arm.outputPower(15)>=2);
            }
        }
    }
}
