package fr.guimex.redstoneengineering.builder;

import static java.util.Objects.requireNonNull;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class BusBudgetTest {
    private final BlockPos a=new BlockPos(0,90,0), b=a.east(20);
    private final Config config=new Config(1,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.FIXED,
            false,false,true,new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);

    @Test void weakSourceNeedsEarlierRelay() {
        var space=new Space() {
            public boolean clear(BlockPos pos) { return true; }
            public int cost(BlockPos pos,int bit) { return 0; }
            public int inputPower(BlockPos pos) { return 4; }
        };
        var route=new BusPlanner(config,space,false).plan(a,b,null);
        assertTrue(route.valid());
        assertTrue(route.lines().getFirst().delays().containsKey(4));
    }

    private Space ring(int distance) {
        return new Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) { return p.distManhattan(requireNonNull(b))==distance?-1:0; }
        };
    }

    @Test void sealedPortStopsBeforeExploringTheVolume() {
        var slices=new Slices();
        var result=slices.advance(()->new BusPlanner(config,ring(1),false).plan(a,b,null));
        assertNotNull(result);
        assertFalse(result.valid());
        assertEquals(0,slices.expanded());
    }

    @Test void keepCompleteVariantWhenLaterSearchesExhaustTheBudget() {
        var slices=new Slices();
        Plan result=null;
        for (int step=0;step<140 && result==null;step++) {
            result=slices.advance(()->{
                var first=new BusPlanner(config,ring(-1),false).plan(a,b,null);
                for (int i=0;i<3;i++) {
                    var other=new BusPlanner(config,ring(2),i%2==0).plan(a,b,null);
                    assertFalse(other.valid());
                }
                return first;
            });
        }
        assertNotNull(result);
        assertTrue(result.valid());
        assertEquals(b,result.lines().getFirst().path().getLast());
        assertEquals(156000,slices.expanded());
    }
}
