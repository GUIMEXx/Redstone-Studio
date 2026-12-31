package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

final class VerticalRouteTest {
    @ParameterizedTest
    @CsvSource({"0,0,42,1,0,AUTO","9,0,42,1,0,AUTO","9,6,42,1,0,AUTO",
            "9,6,42,1,3,AUTO","9,6,42,1,3,COMPACT","9,0,42,1,3,AUTO",
            "9,6,-42,1,0,AUTO","0,0,42,8,0,AUTO","9,6,168,1,3,AUTO","9,6,42,1,44,AUTO","9,6,42,1,-1,AUTO","24,20,42,1,0,AUTO"})
    void terrain(int x,int z,int height,int width,int wall,Mode mode) {
        var a=new BlockPos(0,120,0);
        var b=a.offset(x,height,z);
        var cfg=new Config(width,32,Layout.RIGHT,Layout.RIGHT,2,2,mode,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        var space=new Space() {
            int calls;
            public boolean clear(BlockPos p) {
                if (wall==-1 && (p.getY()==130 && p.getX()>=4 || p.getY()==152 && p.getX()<=5)) return false;
                return !p.equals(a.below()) && !p.equals(b.below()) &&
                        !(wall>0 && Math.abs(p.getY()-140)<3 && Math.abs(p.getX()-x)<=wall && Math.abs(p.getZ()-z)<=wall);
            }
            public int cost(BlockPos p,int bit) { calls++; return clear(p)?1:-1; }
        };
        long t=System.nanoTime();
        var plan=new BusPlanner(cfg,space,false).plan(a,b,null);
        System.out.println("vertical "+b+" "+width+" "+wall+" "+mode+" "+plan.reason()+" us="+(System.nanoTime()-t)/1000+
                " calls="+space.calls+" cells="+plan.lines().stream().mapToInt(l->l.path().size()).sum());
        assertTrue(plan.valid(),plan.reason());
        var slices=new Slices();
        Plan resumed=null;
        int steps=0;
        while (resumed==null && steps<100) {
            steps++;
            resumed=slices.advance(()->new BusPlanner(cfg,space,false).plan(a,b,null));
        }
        assertEquals(plan,resumed);
        assertEquals(0,slices.expanded());
        if (wall==44) assertTrue(steps>1);
        System.out.println("slices="+steps);
        if (height>0) assertTrue(plan.lines().stream().allMatch(line->
                java.util.stream.IntStream.range(2,line.path().size()).anyMatch(line::needsGlass)));
        assertEquals(width,plan.lines().size());
        for (var line:plan.lines()) {
            assertEquals(plan.lines().getFirst().ticks(),line.ticks());
            assertTrue(line.outputPower(15)>=cfg.minOutput());
            for (int i:line.delays().keySet()) assertTrue(line.straight(i));
            for (var p:line.path()) assertTrue(space.clear(p));
        }
    }
}
