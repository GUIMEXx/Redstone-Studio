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
