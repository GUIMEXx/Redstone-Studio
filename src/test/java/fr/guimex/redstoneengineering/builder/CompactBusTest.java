package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

final class CompactBusTest {
    private final BlockPos a=new BlockPos(0,170,0);
    private final Set<BlockPos> blocked=new HashSet<>();
    private Plan route(BlockPos b,BlockPos via,Material material) {
        var cfg=new Config(4,64,Layout.RIGHT,Layout.RIGHT,2,4,Mode.AUTO,true,true,true,
                new Finish(material,DyeColor.BLUE),Map.of(),null,null,false);
        var plan=new BusPlanner(cfg,new Space() {
            public boolean clear(BlockPos p) { return !blocked.contains(p); }
            public int cost(BlockPos p,int bit) { return clear(p)?1:-1; }
        },false).plan(a,b,via);
        assertTrue(plan.valid(),b+" "+plan.reason()+" "+plan.failed());
        assertEquals(4,plan.lines().size());
        var cells=new HashSet<BlockPos>();
        for (var line:plan.lines()) {
            int dust=0;
            for(int i=0;i<line.path().size();i++) {
                var p=line.path().get(i);
                assertFalse(blocked.contains(p));
                assertTrue(cells.add(p) && cells.add(p.below()));
                if(line.delays().containsKey(i)) {
                    assertTrue(line.straight(i));
                    dust=0;
                } else assertTrue(++dust<=15);
            }
        }
        return plan;
    }

    @Test void odd() {
        for(int h=3;h<=35;h+=2) {
            for(var line:route(a.above(h),null,Material.GLASS).lines()) {
                var start=a.south(2*line.bit());
                assertEquals(start,line.path().getFirst());
                assertEquals(start.above(h),line.path().getLast());
                assertTrue(line.path().size()<=h+6);
                assertTrue(line.path().stream().allMatch(p->p.getZ()==start.getZ()));
            }
        }
    }

    @Test void shiftBlockedCorner() {
        blocked.add(a.north(11).east(7));
        var via=a.north(16).east(8);
        for (var line:route(a.north(32),via,Material.CONCRETE).lines()) {
            assertTrue(line.path().contains(via.east(2*line.bit())));
            assertTrue(line.path().stream().allMatch(p->p.getY()==170));
            assertEquals(49,line.path().size());
        }
    }

    @Test void rotated() {
        for(var direction:net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var right=direction.getClockWise();
            var b=a.relative(direction,24).relative(right,7);
            for(var line:route(b,null,Material.CONCRETE).lines()) {
                assertEquals(32,line.path().size());
                assertEquals(b.relative(right,line.bit()*2),line.path().getLast());
                assertTrue(line.path().stream().allMatch(p->p.getY()==170));
            }
        }
    }

    @Test void doubleBend() {
        for(int offset:new int[]{8,-8}) {
            var via=a.north(16).east(offset);
            for(var line:route(a.north(32),via,Material.CONCRETE).lines()) {
                assertTrue(line.path().contains(via.east(2*line.bit())));
                assertEquals(49,line.path().size());
                assertTrue(line.path().stream().allMatch(p->p.getY()==170));
            }
        }
    }
}
