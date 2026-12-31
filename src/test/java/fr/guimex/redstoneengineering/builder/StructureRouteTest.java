package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

final class StructureRouteTest {
    private final Space empty=new Space() {
        public boolean clear(BlockPos p) { return true; }
        public int cost(BlockPos p,int bit) { return 1; }
    };

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"16,25,1,6", "20,29,2,8", "24,29,2,8"})
    void singleLandingAndClassicSpiral(int height,int classicLength,int classicTicks,int classicExit) {
        for (var dir:Direction.Plane.HORIZONTAL) for (boolean zFirst:new boolean[]{false,true}) {
            var f=new StructureFixture(2,2,Objects.requireNonNull(dir),new BlockPos(0,200,0));
            var cfg=f.config();
            var legacy=new Config(2,32,cfg.start(),cfg.end(),3,2,Mode.AUTO,true,true,true,
                    cfg.base(),Map.of(),null,null,false);
            for (var option:List.of(cfg,legacy)) {
                var plan=new BusPlanner(option,empty,zFirst).plan(f.a(),f.a().below(height),null);
                assertTrue(plan.valid(),f+" "+plan.reason());
                assertEquals(2,plan.lines().size());
                boolean compact=option.mode()==Mode.COMPACT;
                for (var line:plan.lines()) {
                    var path=line.path();
                    var origin=f.port(false,line.bit());
                    var side=zFirst?f.side().getOpposite():f.side();
                    int steps=compact?(height==24?12:8):classicExit;
                    int landing=path.size()-1-steps;
                    System.out.println("R03B SPIRAL "+height+" "+option.mode()+" "+dir+" "+side+" "+line.bit()
                            +" cells="+path.size()+" RT="+line.ticks()+" relays="+line.delays());
                    assertEquals(compact?height+3:classicLength,path.size());
                    assertEquals(compact?1:classicTicks,line.ticks());
                    assertEquals(line.ticks(),line.delays().size());
                    assertEquals(origin,path.getFirst());
                    assertEquals(origin.below(height),path.getLast());
                    assertEquals(path.getLast(),path.get(path.size()-2).relative(dir).below());
                    // La dernière volée descend deux fois avant tout pas plat.
                    var base=Objects.requireNonNull(path.get(landing));
                    assertEquals(origin.below(height-(compact?steps:height/3)).relative(dir,compact?-2:0),base);
                    var first=base.relative(side).below();
                    assertEquals(first,path.get(landing+1));
                    assertEquals(first.relative(compact?dir:dir.getOpposite()).below(),path.get(landing+2));
                    assertEquals(base.getY()-(!compact && height!=24?2:3),path.get(landing+3).getY());
                }
            }
        }
    }

    @ParameterizedTest @ValueSource(ints={1,2,3,4})
    void rotatedStructures(int shape) {
        for (int width:new int[]{2,4,8}) for (var dir:Direction.Plane.HORIZONTAL) {
            var f=new StructureFixture(shape,width,Objects.requireNonNull(dir),new BlockPos(0,200,0));
            var plan=new BusPlanner(f.config(),empty,false).plan(f.a(),f.b(),null);
            assertTrue(plan.valid(),f+" "+plan.reason());
            assertEquals(width,plan.lines().size());
            if (shape>=3) assertEquals("interleaved",plan.reason());
            var cells=new HashSet<@org.jspecify.annotations.NonNull BlockPos>();
            for (var line:plan.lines()) {
                var path=line.path();
                assertEquals(f.port(false,line.bit()),path.getFirst());
                assertEquals(f.port(true,line.bit()),path.getLast());
                assertEquals(switch(shape) {case 1->4;default->1;},line.ticks(),f.toString());
                var origin=f.port(false,line.bit());
                if (shape==1) {
                    assertEquals(origin.relative(f.forward()).above(),path.get(1));
                    assertEquals(57,path.size());
                }
                if (shape==2) {
                    assertEquals(origin.relative(f.forward()).below(),path.get(1));
                    assertEquals(origin.below(4),path.get(4));
                    assertEquals(27,path.size());
                    assertEquals(1,line.delays().size());
                    assertEquals(f.port(true,line.bit()),path.getLast());
                    assertEquals(path.getLast(),path.get(path.size()-2).relative(f.forward()).below());
                }
                int dust=0;
                for (int i=0;i<path.size();i++) {
                    var p=Objects.requireNonNull(path.get(i));
                    assertTrue(cells.add(p) && cells.add(p.below()),p.toString());
                    if (i>0) {
                        var prev=Objects.requireNonNull(path.get(i-1));
                        int dy=p.getY()-prev.getY();
                        assertTrue(Math.abs(dy)<=1);
                        assertEquals(1,p.distManhattan(prev)-Math.abs(dy));
                        assertTrue(shape==1 || shape==4?dy>=0:dy<=0);
                    }
                    if (line.delays().containsKey(i)) {
                        assertTrue(line.straight(i) || shape==4 && path.get(i+1).getY()==p.getY()+1);
                        dust=0;
                    } else assertTrue(++dust<=15);
                }
            }
            for (int bit=0;bit<width;bit++) {
                assertFalse(cells.contains(f.port(false,bit).relative(f.forward().getOpposite())));
                assertFalse(cells.contains(f.port(true,bit).relative(f.forward())));
            }
            var x=cells.stream().mapToInt(BlockPos::getX).summaryStatistics();
            var y=cells.stream().mapToInt(BlockPos::getY).summaryStatistics();
            var z=cells.stream().mapToInt(BlockPos::getZ).summaryStatistics();
            var along=dir.getAxis()==Direction.Axis.X?x:z;
            var across=along==x?z:x;
            int length=along.getMax()-along.getMin()+1;
            int breadth=across.getMax()-across.getMin()+1;
            int height=y.getMax()-y.getMin()+1;
            assertEquals(switch(shape) {case 1->5; case 2->4; case 3->25; default->24;},length);
            assertEquals(shape==1?2*width-1:shape==2?3*width-1:2,breadth);
            assertEquals(shape==1?50:shape==2?26:20+2*width,height);
            if (width==4 && dir==Direction.EAST) for (var line:plan.lines()) {
                for (int i=0;i<line.path().size();i++) {
                    var p=line.path().get(i).subtract(f.a());
                    System.out.println("MODEL "+shape+","+line.bit()+","+i+","+p.getX()+","+p.getY()+","+p.getZ()
                            +","+line.delays().getOrDefault(i,0)+","+(line.needsGlass(i)?"glass":"wool"));
                }
            }
            System.out.println("R04 "+shape+" "+width+" "+dir+" "+RouteSelection.measure(plan,empty));
        }
    }
}
