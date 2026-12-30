package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class GlassBusTest {
    @Test void verticalGlassKeepsPortsClearAndProvidesLevelRepeaterSeats() {
        var start=new BlockPos(-7,170,-757);
        var config=new Config(4,64,Layout.RIGHT,Layout.RIGHT,2,4,Mode.AUTO,true,true,true,
                new Finish(Material.GLASS,DyeColor.BLUE),Map.of(),null,null,false);
        var space=new Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) { return 1; }
        };
        for (int height=2;height<=36;height+=2) {
            var plan=new BusPlanner(config,space,false).plan(start,start.above(height),null);
            assertTrue(plan.valid(),height+" "+plan.reason());
            assertEquals(4,plan.lines().size());
            var cells=new HashSet<BlockPos>();
            for (var line:plan.lines()) {
                var origin=start.south(2*line.bit());
                assertEquals(origin,line.path().getFirst());
                assertEquals(origin.above(height),line.path().getLast());
                int dust=0;
                for (int i=0;i<line.path().size();i++) {
                    var p=line.path().get(i);
                    assertTrue(cells.add(p) && cells.add(p.below()));
                    if (height<=14) assertEquals(origin.above(i).east(i%2),p);
                    if (line.delays().containsKey(i)) {
                        assertTrue(line.straight(i));
                        dust=0;
                    } else assertTrue(++dust<=15);
                }
            }
            for (int bit=0;bit<4;bit++) {
                assertFalse(cells.contains(start.south(2*bit).west()));
                assertFalse(cells.contains(start.above(height).south(2*bit).east()));
            }
        }
    }
}
