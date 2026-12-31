package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class SectionRouteTest {
    private static final BlockPos A=new BlockPos(-140,180,0);
    private Config cfg(int width,Layout start,Layout end) {
        return new Config(width,32,start,end,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
    }

    private SectionRoute.Shape verify(BlockPos b,Config config,BlockPos via,Pins pins,List<BlockPos> obstacles) {
        var o=new Options(0,0,via,null,config,Set.of(),pins,true);
        var shape=new SectionRoute(A,b,o,obstacles).compute();
        assertEquals("",shape.error(),config.toString());
        assertEquals(shape.cells().size(),shape.cells().stream().map(c->c.pos()).distinct().count());
        assertEquals(config.width(),shape.cells().stream().map(c->c.bit()).distinct().count());
        for(var c:shape.cells()) {
            assertEquals(shape.delay(),c.line().ticks());
            assertTrue(c.line().outputPower(15)>=config.minOutput());
        }
        return shape;
    }

    @Test void structures() {
        for(int i=1;i<=4;i++) {
            var f=new StructureFixture(i,2,Direction.EAST,Objects.requireNonNull(A));
            verify(f.b(),f.config(),null,Pins.EMPTY,List.of());
        }
    }

    @Test void largeTurn() {
        var b=A.east(200).south(90);
        var shape=verify(b,cfg(32,Layout.UP,Layout.UP),A.east(200),Pins.EMPTY,List.of());
        assertEquals(9312,shape.cells().size());
        assertTrue(shape.cells().stream().anyMatch(c->Objects.equals(c.pos(),A.east(200).above(62))));
    }

    @Test void transitions() {
        verify(A.east(50),cfg(4,Layout.SOUTH,Layout.UP),null,Pins.EMPTY,List.of());
        verify(A.east(40).above(4),cfg(3,Layout.UP,Layout.SOUTH),null,Pins.EMPTY,List.of());
        verify(A.east(40).below(4),cfg(2,Layout.UP,Layout.UP),null,Pins.EMPTY,List.of());
    }

    @Test void pitches() {
        var b=A.east(50);
        var config=cfg(3,Layout.UP,Layout.UP);
        var pins=new Pins(Map.of(),BusPlanner.spacedOutput(A,b,config,3),false);
        var path=verify(b,config,null,pins,List.of());
        for(int i=0;i<3;i++) {
            int bit=i;
            assertTrue(path.cells().stream().anyMatch(c->c.bit()==bit && Objects.equals(c.pos(),b.above(bit*3))));
        }
    }

    @Test void tapAndObstacle() {
        var config=cfg(8,Layout.UP,Layout.UP).withCopy(A.east(18).north(14),BusCopy.parse("2,5",false));
        var tap=verify(A.east(48),config,null,Pins.EMPTY,List.of());
        assertEquals(420,tap.cells().size());
        var detour=verify(A.east(48),cfg(1,Layout.UP,Layout.UP),null,Pins.EMPTY,List.<BlockPos>of(A.east(12)));
        assertTrue(detour.cells().stream().noneMatch(c->Objects.equals(c.pos(),A.east(12))));
    }
}
