package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class MultiVerticalTest {
    private final BlockPos a=new BlockPos(0,100,0);
    private final Space empty=new Space() {
        public boolean clear(BlockPos p) { return true; }
        public int cost(BlockPos p,int bit) { return 1; }
    };
    private Config config(int width,Layout layout,int pitch,Vertical style) {
        return new Config(width,32,layout,layout,pitch,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(0,new Finish(Material.CONCRETE,DyeColor.RED)),
                null,null,false).vertical(style,style);
    }

    @ParameterizedTest
    @CsvSource({"1,64,5,3,RIGHT,2,AUTO","1,128,0,0,RIGHT,2,AUTO","8,42,12,5,RIGHT,2,AUTO",
            "32,64,0,0,RIGHT,2,AUTO","8,-42,0,0,RIGHT,3,AUTO","8,-42,0,0,RIGHT,2,TOWER",
            "8,-42,9,6,RIGHT,3,TOWER","8,42,10,3,UP,2,TOWER","4,-42,8,2,DOWN,2,TOWER",
            "8,42,0,0,RIGHT,2,TOWER","4,18,24,0,RIGHT,2,STAIR","4,-18,24,0,RIGHT,2,COMPACT",
            "4,18,24,0,UP,2,COMPACT","4,-18,24,0,RIGHT,2,STAIR","1,300,250,0,RIGHT,2,AUTO"})
    void route(int width,int dy,int dx,int dz,Layout layout,int pitch,Vertical style) {
        var b=a.offset(dx,dy,dz);
        var cfg=config(width,layout,pitch,style);
        var space=dx==12?new Space(){
            public boolean clear(BlockPos p) { return p.getY()!=120 || Math.abs(p.getX()-12)>4; }
            public int cost(BlockPos p,int bit) { return clear(p)?1:-1; }
        }:empty;
        var slices=new Slices();
        Plan result=null;
        int n=0;
        long total=0,peak=0;
        while (result==null && n++<136) {
            long t=System.nanoTime();
            result=slices.advance(()->new BusPlanner(cfg,space,false).plan(a,b,null));
            long elapsed=System.nanoTime()-t;
            peak=Math.max(peak,elapsed);
            total+=elapsed;
        }
        assertNotNull(result);
        System.out.println("R07D "+width+" "+dy+" "+dx+" "+style+" "+layout+" "+result.reason()+" slices="+n+
                " totalUs="+total/1000+" peakUs="+peak/1000+" cells="+result.lines().stream().mapToInt(l->l.path().size()).sum());
        assertTrue(result.valid(),result.reason());
        assertEquals(width,result.lines().size());
        var side=BusPlanner.right(a,b);
        var lanes=new HashMap<BlockPos,Integer>();
        for (var line:result.lines()) {
            assertEquals(BusPlanner.port(a,layout,line.bit(),cfg,side),line.path().getFirst());
            assertEquals(BusPlanner.port(b,layout,line.bit(),cfg,side),line.path().getLast());
            assertEquals(result.lines().getFirst().ticks(),line.ticks());
            assertTrue(line.outputPower(15)>=cfg.minOutput());
            for (var p:line.path()) {
                assertTrue(space.clear(p));
                assertNull(lanes.put(p,line.bit()));
                for (var dir:net.minecraft.core.Direction.Plane.HORIZONTAL) for (int h=-1;h<=1;h++)
                    assertEquals(line.bit(),lanes.getOrDefault(p.relative(Objects.requireNonNull(dir)).above(h),line.bit()));
            }
            boolean glass=java.util.stream.IntStream.range(2,line.path().size()).anyMatch(line::needsGlass);
            assertEquals(dy>0 && (style==Vertical.TOWER || style==Vertical.AUTO),glass);
        }
    }

    @Test void synchronizeToSlowestWithoutExtraTicks() {
        var b=a.east(10).south(3).above(42);
        var cfg=config(8,Layout.UP,2,Vertical.TOWER);
        var free=new Config(8,32,Layout.UP,Layout.UP,2,2,Mode.AUTO,false,true,true,cfg.base(),cfg.overrides(),
                null,null,false).vertical(Vertical.TOWER,Vertical.AUTO);
        var baseline=new BusPlanner(free,empty,false).plan(a,b,null);
        var sync=new BusPlanner(cfg,empty,false).plan(a,b,null);
        assertTrue(baseline.valid() && sync.valid());
        var delays=baseline.lines().stream().mapToInt(line->line.ticks()).summaryStatistics();
        assertTrue(delays.getMin()<delays.getMax());
        for (var line:sync.lines()) {
            assertEquals(delays.getMax(),line.ticks());
            assertTrue(line.outputPower(15)>=cfg.minOutput());
        }
    }

    @Test void savedStructuresAndOldJournals() {
        var cfg=config(8,Layout.RIGHT,2,Vertical.TOWER).vertical(Vertical.TOWER,Vertical.COMPACT);
        var json=BusJournal.JSON.toJsonTree(cfg).getAsJsonObject();
        assertEquals(cfg,BusJournal.JSON.fromJson(json,Config.class));
        json.remove("ascent");
        json.remove("descent");
        var old=BusJournal.JSON.fromJson(json,Config.class);
        assertEquals(Vertical.AUTO,old.ascent());
        assertEquals(Vertical.AUTO,old.descent());
    }

    @Test void tallSectionedBus() {
        var cfg=config(32,Layout.RIGHT,2,Vertical.TOWER);
        var route=new SectionRoute(a,a.above(260),new BuilderServer.Options(0,0,null,null,cfg),List.of());
        var slices=new Slices();
        SectionRoute.Shape shape=null;
        int steps=0;
        while (shape==null && steps++<136) shape=slices.advance(route::compute);
        assertNotNull(shape);
        assertTrue(steps>1);
        assertEquals(route.compute().signature(),shape.signature());
        assertEquals("",shape.error());
        assertTrue(shape.cells().size()>BusPlanner.MAX_CELLS);
        assertTrue(shape.power()>=cfg.minOutput());
        System.out.println("R07D sections cells="+shape.cells().size()+" power="+shape.power()+" delay="+shape.delay()+" steps="+steps);
    }

    @Test void noSilentFallback() {
        var cfg=config(8,Layout.RIGHT,2,Vertical.STAIR);
        var plan=new BusPlanner(cfg,empty,false).plan(a,a.above(42),null);
        assertEquals("structure",plan.reason());
        assertFalse(plan.valid());
    }
}
