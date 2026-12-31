package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;

final class DescentTest {
    @ParameterizedTest
    @CsvSource({"8,42,EAST,4,2,2","8,42,NORTH,4,2,2","8,42,WEST,4,2,2","8,42,SOUTH,4,2,2",
            "4,36,EAST,-3,6,2","14,64,WEST,5,-2,2","16,48,NORTH,-6,-3,3","32,42,EAST,4,2,2",
            "8,128,SOUTH,2,9,2","8,47,EAST,-4,2,2","8,42,EAST,4,2,3","8,42,RIGHT,2,7,2",
            "8,15,EAST,4,2,2","4,20,NORTH,3,1,2","8,25,SOUTH,2,1,2","8,30,WEST,2,3,2"})
    void offset(int width,int height,Layout layout,int shift,int run,int pitch) {
        var a=new BlockPos(24,106,29);
        var side=layout==Layout.RIGHT?Direction.EAST:Direction.valueOf(Objects.requireNonNull(layout.name()));
        var b=a.relative(side,shift).relative(side.getCounterClockWise(),run).below(height);
        var cfg=new Config(width,32,layout,layout,pitch,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        var slices=new Slices(180);
        Plan plan=null;
        while (plan==null && slices.steps()<900 && slices.expanded()==0)
            plan=slices.advance(()->new BusPlanner(cfg,BusPlanner.EMPTY_VOLUME,false).plan(a,b,null));
        System.out.println("XZ "+width+" "+b+" "+layout+" "+pitch+" steps="+slices.steps()+" rejected="+slices.rejections());
        assertNotNull(plan);
        assertTrue(plan.valid(),plan.reason());
        assertEquals(0,slices.expanded());
        assertEquals(width,plan.lines().size());
        var occupied=new HashMap<BlockPos,Integer>();
        for (var line:plan.lines()) {
            assertEquals(a.relative(side,line.bit()*pitch),line.path().getFirst());
            assertEquals(b.relative(side,line.bit()*pitch),line.path().getLast());
            assertTrue(line.outputPower(14)>=2);
            assertEquals(plan.lines().getFirst().ticks(),line.ticks());
            for (int relay:line.delays().keySet()) assertTrue(line.straight(relay));
            for (var p:line.path()) {
                assertNull(occupied.put(p,line.bit()));
                for (int dy=-1;dy<=1;dy++) for (var d:Direction.Plane.HORIZONTAL)
                    assertEquals(line.bit(),occupied.getOrDefault(p.above(dy).relative(Objects.requireNonNull(d)),line.bit()));
            }
        }
    }

    @org.junit.jupiter.api.Test void moveLandingForObstacle() {
        var a=new BlockPos(24,106,29);
        var b=new BlockPos(28,64,27);
        var cfg=new Config(8,32,Layout.EAST,Layout.EAST,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        var wall=new Space() {
            public boolean clear(BlockPos p) {
                return !p.equals(a.north(13).below()) && !p.equals(a.south()) && !p.equals(b.north());
            }
            public int cost(BlockPos p,int bit) { return clear(p)?1:-1; }
        };
        var slices=new Slices(180);
        Plan plan=null;
        while (plan==null && slices.steps()<200 && slices.expanded()==0)
            plan=slices.advance(()->new BusPlanner(cfg,wall,false).plan(a,b,null));
        assertNotNull(plan);
        assertTrue(plan.valid(),plan.reason());
        assertEquals(0,slices.expanded());
        assertTrue(slices.rejections().contains("obstacle"));
        for (var line:plan.lines()) {
            assertTrue(line.path().stream().allMatch(wall::clear));
            assertTrue(line.outputPower(14)>=2);
            assertEquals(plan.lines().getFirst().ticks(),line.ticks());
        }
    }

    @ParameterizedTest
    @CsvSource({"9,46,EAST","9,46,WEST","9,46,NORTH","9,46,SOUTH","8,42,RIGHT","16,64,EAST","32,46,EAST","4,20,NORTH"})
    void compactVertical(int width,int height,Layout row) {
        var a=new BlockPos(46,127,27);
        var b=a.below(height);
        var cfg=new Config(width,32,row,row,2,2,Mode.COMPACT,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        var slices=new Slices(110);
        Plan plan=null;
        while (plan==null && slices.steps()<900 && slices.expanded()==0)
            plan=slices.advance(()->new BusPlanner(cfg,BusPlanner.EMPTY_VOLUME,false).plan(a,b,null));
        assertNotNull(plan);
        assertTrue(plan.valid(),plan.reason());
        assertEquals(0,slices.expanded());
        assertEquals(width,plan.lines().size());
        var side=row==Layout.RIGHT?Direction.SOUTH:Direction.valueOf(Objects.requireNonNull(row.name()));
        var occupied=new HashMap<BlockPos,Integer>();
        var bounds=net.minecraft.world.level.levelgen.structure.BoundingBox.encapsulatingPositions(
                Objects.requireNonNull(plan.lines().stream().flatMap(line->line.path().stream()).toList())).orElseThrow();
        System.out.println("Compact "+row+" "+width+" "+height+" "+bounds+" "+RouteSelection.measure(plan,BusPlanner.EMPTY_VOLUME)
                +" rejected="+slices.rejections());
        assertTrue(bounds.getXSpan()*bounds.getZSpan()<=10*(2*width+1));
        for (var line:plan.lines()) {
            assertEquals(a.relative(side,line.bit()*2),line.path().getFirst());
            assertEquals(b.relative(side,line.bit()*2),line.path().getLast());
            assertTrue(line.outputPower(14)>=2);
            assertEquals(plan.lines().getFirst().ticks(),line.ticks());
            for (int relay:line.delays().keySet()) assertTrue(line.straight(relay));
            for (var p:line.path()) {
                assertNull(occupied.put(p,line.bit()));
                for (int dy=-1;dy<=1;dy++) for (var d:Direction.Plane.HORIZONTAL)
                    assertEquals(line.bit(),occupied.getOrDefault(p.above(dy).relative(Objects.requireNonNull(d)),line.bit()));
            }
        }
        if (width==9 && height==46) {
            var metrics=RouteSelection.measure(plan,BusPlanner.EMPTY_VOLUME);
            assertTrue(metrics.length()<1269 && metrics.delay()<=12 && metrics.repeaters()<=84);
            assertEquals(plan,new BusPlanner(cfg,BusPlanner.EMPTY_VOLUME,false).plan(a,b,null));
        }
    }

    @org.junit.jupiter.api.Test void compactVerticalCanLeaveOnOtherSide() {
        var a=new BlockPos(46,127,27);
        var b=a.below(46);
        var cfg=new Config(9,32,Layout.EAST,Layout.EAST,2,2,Mode.COMPACT,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        var space=new Space() {
            public boolean clear(BlockPos p) { return !p.equals(a.east(16).north()); }
            public int cost(BlockPos p,int bit) { return clear(p)?1:-1; }
        };
        var plan=new BusPlanner(cfg,space,false).plan(a,b,null);
        assertTrue(plan.valid(),plan.reason());
        assertEquals(9,plan.lines().size());
        for (var line:plan.lines()) {
            assertEquals(a.east(line.bit()*2).south(),line.path().get(1));
            assertEquals(b.east(line.bit()*2),line.path().getLast());
            assertTrue(line.path().stream().allMatch(space::clear));
            assertEquals(plan.lines().getFirst().ticks(),line.ticks());
        }
    }

    @org.junit.jupiter.api.Test void localMirror() {
        var a=new BlockPos(11,100,13);
        var b=new BlockPos(11,64,4);
        var cfg=new Config(8,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        // Les deux côtés du groupe sont contraints en sens opposés.
        var space=new Space() {
            public boolean clear(BlockPos p) {
                return p.getY()!=98 || p.getX()!=10 && p.getX()!=26;
            }
            public int cost(BlockPos p,int bit) { return clear(p)?1:-1; }
        };
        var slices=new Slices(39);
        Plan plan=null;
        while (plan==null && slices.steps()<200)
            plan=slices.advance(()->new BusPlanner(cfg,space,false).plan(a,b,null));
        assertNotNull(plan);
        assertTrue(plan.valid(),plan.reason());
        assertEquals(0,slices.expanded());
        for (var line:plan.lines()) {
            assertEquals(50,line.path().size());
            assertTrue(line.path().stream().allMatch(space::clear));
            assertTrue(line.outputPower(14)>=2);
        }
    }

    @ParameterizedTest
    @CsvSource({"8,-36,NORTH,AUTO","8,-36,EAST,SHORT","8,-36,WEST,FAST","8,-36,SOUTH,ORDERED","8,-36,NORTH,FIXED",
            "4,-42,EAST,ECONOMY","14,-64,NORTH,COMPACT","16,-128,SOUTH,BALANCED","32,-36,NORTH,AUTO",
            "1,42,NORTH,AUTO","4,64,EAST,AUTO","8,128,WEST,AUTO"})
    void corridor(int width,int height,Direction forward,Mode mode) {
        var a=new BlockPos(11,100,13);
        var b=a.relative(Objects.requireNonNull(forward),9).above(height);
        var cfg=new Config(width,32,Layout.RIGHT,Layout.RIGHT,2,2,mode,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
        var slices=new Slices(96);
        Plan plan=null;
        while (plan==null && slices.steps()<900)
            plan=slices.advance(()->new BusPlanner(cfg,BusPlanner.EMPTY_VOLUME,false).plan(a,b,null));
        assertNotNull(plan);
        System.out.println("R07I "+width+" "+height+" "+mode+" cells="+plan.lines().stream().mapToInt(l->l.path().size()).sum()
                +" expanded="+slices.expanded()+" rejected="+slices.rejections());
        assertTrue(plan.valid(),plan.reason());
        assertEquals(width,plan.lines().size());
        assertEquals(0,slices.expanded());
        var lines=new HashMap<BlockPos,Integer>();
        for (var line:plan.lines()) {
            assertEquals(plan.lines().getFirst().ticks(),line.ticks());
            assertTrue(line.outputPower(15)>0);
            assertEquals(a.relative(forward.getClockWise(),line.bit()*2),line.path().getFirst());
            assertEquals(b.relative(forward.getClockWise(),line.bit()*2),line.path().getLast());
            if (height==-36) assertTrue(line.path().size()<=55);
            for (var p:line.path()) {
                assertNull(lines.put(p,line.bit()));
                for (int dy=-1;dy<=1;dy++) for (var d:Direction.Plane.HORIZONTAL)
                    assertEquals(line.bit(),lines.getOrDefault(p.above(dy).relative(Objects.requireNonNull(d)),line.bit()));
            }
        }
    }
}