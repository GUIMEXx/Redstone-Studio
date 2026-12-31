package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class ProgressiveBusTest {
    private static final BlockPos A=new BlockPos(-150,180,0);

    @Test void confirmedPreviewBudget() {
        assertFalse(ProgressiveBus.automatic(12,75));
        assertFalse(ProgressiveBus.automatic(64,512));
        assertTrue(ProgressiveBus.automatic(65,100));
        assertTrue(ProgressiveBus.automatic(32,513));
        assertTrue(ProgressiveBus.automatic(1584,4000));
        assertTrue(ProgressiveBus.automatic(2216,6000));
    }

    private Request bus(BlockPos end,Layout layout,int width,BlockPos via) {
        var cfg=new Config(width,32,layout,layout,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        return new Request(new UUID(0,0),null,A,end,Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,width,
                true,null,null,"",new Options(0,0,via,null,cfg));
    }

    @Test void explicitSelection() {
        var r=bus(A.north(64),Layout.UP,8,null);
        var options=new Options(0,0,null,null,r.options().bus(),Set.of(),Pins.EMPTY,true);
        var selected=new Request(r.owner(),r.dimension(),A,r.b(),Tool.BUS,r.output(),1,false,r.dye(),8,true,null,null,"",options);
        assertFalse(ProgressiveBus.required(r));
        assertTrue(ProgressiveBus.required(selected));
        assertTrue(ProgressiveBus.supported(selected));
    }

    @Test void bounded() {
        assertFalse(ProgressiveBus.required(bus(A.east(8),Layout.RIGHT,2,null)));
        assertFalse(ProgressiveBus.required(bus(A.east(255),Layout.UP,32,null)));
        assertTrue(ProgressiveBus.required(bus(A.east(256),Layout.UP,32,null)));
        assertTrue(ProgressiveBus.supported(bus(A.east(383),Layout.UP,32,null)));
        assertFalse(ProgressiveBus.supported(bus(A.east(384),Layout.UP,32,null)));
        assertEquals(8192,BusPlanner.MAX_CELLS);
        assertTrue(ProgressiveBus.COLUMNS*BusPlanner.MAX_BITS<=BusPlanner.MAX_CELLS);
    }

    @Test void axes() {
        for(var direction:Direction.Plane.HORIZONTAL) {
            var b=A.relative(Objects.requireNonNull(direction),300);
            for(var axis:List.of(Layout.UP,Layout.DOWN,Layout.RIGHT)) {
                var r=bus(b,axis,32,null);
                assertTrue(ProgressiveBus.supported(r));
                var side=BusPlanner.right(A,b);
                var cfg=r.options().bus();
                for(int bit=0;bit<32;bit++)
                    assertEquals(cfg.output(b,bit,side),BusPlanner.port(A,axis,bit,cfg,side).relative(direction,300));
            }
        }
        assertFalse(ProgressiveBus.supported(bus(A.east(300),Layout.EAST,32,null)));
        assertFalse(ProgressiveBus.supported(bus(A.east(300).north(),Layout.UP,32,null)));
        assertFalse(ProgressiveBus.supported(bus(A.east(300).above(),Layout.UP,32,null)));
        assertFalse(ProgressiveBus.supported(bus(A.east(300),Layout.UP,32,A.north())));
    }
}
