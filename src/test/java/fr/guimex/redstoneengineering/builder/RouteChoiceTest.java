package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class RouteChoiceTest {
    private final BlockPos start=new BlockPos(0,90,0);
    private final Finish finish=new Finish(Material.WOOL,DyeColor.BLUE);

    @Test void synchronizeWithOneAdjustableRelayAndAvoidExistingDust() {
        var config=new Config(2,32,Layout.SOUTH,Layout.SOUTH,2,2,Mode.SYNC,true,false,true,
                finish,Map.of(),null,null,false,List.<BlockPos>of(start.south(2).east(48)),false,List.of(1,1));
        var space=new Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) { return 0; }
            public boolean relayAllowed(BlockPos p) { return !p.equals(start.east(15)); }
        };
        var plan=new BusPlanner(config,space,false).plan(start,start.east(23),null);
        assertTrue(plan.valid(),plan.reason());
        assertEquals(Map.of(14,3),plan.lines().getFirst().delays());
        assertEquals(3,plan.lines().getLast().ticks());
        assertEquals(3,plan.lines().getLast().delays().size());
    }

    @Test void cancellationDuringSearchIsFinalEvenIfRightsReturn() {
        var active=new java.util.concurrent.atomic.AtomicBoolean(true);
        var slices=new Slices(active::get);
        var cfg=new Config(1,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.ECONOMY,false,false,true,finish,Map.of(),null,null,false);
        var space=new Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) {
                if (p.equals(start.east(8))) active.set(false);
                return 0;
            }
        };
        assertNull(slices.advance(()->new BusPlanner(cfg,space,false).plan(start,start.east(80),null)));
        assertFalse(active.get());
        assertTrue(slices.expanded()>0 && slices.expanded()<1200);
        active.set(true);
        assertNull(slices.advance(()->{ throw new AssertionError("calcul réactivé"); }));
    }

    @Test void threeBarriersAndExistingSupports() {
        var space=new Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) {
                int x=p.getX(),z=p.getZ();
                if (x<0 || x>42 || z<0 || z>8 || z<2 && (x==6 || x==20 || x==34)) return -1;
                return z==4 || x==0 || x==42 ? 0:1;
            }
        };
        EnumMap<@org.jspecify.annotations.NonNull Mode,Line> paths=new EnumMap<>(Mode.class);
        for(var mode:List.of(Mode.FAST,Mode.ECONOMY,Mode.COMPACT)) {
            var cfg=new Config(1,32,Layout.RIGHT,Layout.RIGHT,2,2,mode,false,false,true,finish,Map.of(),null,null,false);
            var plan=new BusPlanner(cfg,space,false).plan(start,start.east(42),null);
            assertTrue(plan.valid(),mode+" "+plan.reason());
            var line=plan.lines().getFirst();
            assertTrue(line.path().stream().allMatch(p->space.cost(p,0)>=0));
            assertEquals(start.east(42),line.path().getLast());
            paths.put(java.util.Objects.requireNonNull(mode),line);
        }
        assertTrue(paths.get(Mode.ECONOMY).path().stream().allMatch(p->space.cost(p,0)==0));
        assertTrue(paths.get(Mode.COMPACT).path().size()<paths.get(Mode.ECONOMY).path().size());
        assertTrue(paths.get(Mode.FAST).ticks()<=paths.get(Mode.ECONOMY).ticks());
    }
}
