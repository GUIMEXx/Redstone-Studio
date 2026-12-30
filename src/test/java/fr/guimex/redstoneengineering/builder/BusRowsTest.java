package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

final class BusRowsTest {
    @Test void signedPitchAndTies() {
        var p=new BlockPos(0,100,0);
        for (var axis:Direction.values()) for (int step:new int[]{2,3,7,16}) {
            var cells=Set.of(p.relative(axis,step),p.relative(axis,2*step));
            var rows=BusRows.detect(p,3,null,cells::contains);
            assertEquals(1,rows.size());
            assertEquals(axis,rows.getFirst().axis());
            assertEquals(step,rows.getFirst().pitch());
        }
        assertEquals(2,BusRows.detect(p,2,null,Set.of(p.above(2),p.below(2))::contains).size());
        assertTrue(BusRows.detect(p,4,Direction.SOUTH,q->q.getY()==100 && q.getX()==0).isEmpty());
    }

    @Test void staggeredElbow() {
        var a=new BlockPos(-7,118,-571);
        var b=new BlockPos(-41,138,-583);
        var ports=new ArrayList<BlockPos>();
        var ends=new ArrayList<BlockPos>();
        for (int shift:new int[]{0,2,2,2,5,4,5,4}) {
            ends.add(b.below(2*ports.size()));
            ports.add(a.below(2*ports.size()).south(shift));
        }
        for (int width:List.of(7,8)) {
            var rows=BusRows.detect(a,width,Direction.SOUTH,ports::contains);
            assertEquals(1,rows.size());
            assertEquals(ports.subList(0,width),rows.getFirst().ports());
            var cfg=new Config(width,64,Layout.DOWN,Layout.DOWN,2,4,Mode.AUTO,true,true,true,
                    new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
            var plan=new BusPlanner(cfg,new Space() {
                public boolean clear(BlockPos p) { return true; }
                public int cost(BlockPos p,int bit) { return 1; }
            },false).mapped(rows.getFirst().ports(),ends.subList(0,width));
            assertTrue(plan.valid(),plan.reason()+" "+plan.failed());
            assertEquals(width,plan.lines().size());
            var cells=new HashMap<BlockPos,Integer>();
            for (var line:plan.lines()) {
                assertEquals(3,line.ticks());
                assertEquals(line.path().getFirst().distManhattan(java.util.Objects.requireNonNull(line.path().getLast()))-20+1,line.path().size());
                for (var point:line.path()) {
                    assertNull(cells.put(point,line.bit()));
                    for (var dir:Direction.Plane.HORIZONTAL) for (int h=-1;h<=1;h++)
                        assertEquals(line.bit(),cells.getOrDefault(point.relative(java.util.Objects.requireNonNull(dir)).above(h),line.bit()));
                }
                assertEquals(ports.get(line.bit()),line.path().getFirst());
                assertEquals(ends.get(line.bit()),line.path().getLast());
                assertEquals(plan.lines().getFirst().ticks(),line.ticks());
            }
        }
    }
}
