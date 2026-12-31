package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class SplitBusTest {
    private final BlockPos a=new BlockPos(0,110,0);
    private final Space empty=new Space() {
        public boolean clear(BlockPos p) { return true; }
        public int cost(BlockPos p,int bit) { return 1; }
    };
    private Config stack(List<BlockPos> outputs,boolean alternating) {
        return new Config(8,64,Layout.UP,Layout.UP,2,4,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.LIGHT_GRAY),Map.of(),null,null,false,outputs,alternating);
    }

    @Test void stackedSideTapsLeaveRoomForReceivers() {
        for (var direction:Direction.Plane.HORIZONTAL) for (var layout:List.of(Layout.UP,Layout.DOWN)) {
            var dir=java.util.Objects.requireNonNull(direction);
            var b=a.relative(dir,16).above(10);
            var cfg=new Config(4,32,layout,layout,2,2,Mode.AUTO,true,true,true,
                    new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
            var space=new Space() {
                public boolean clear(BlockPos p) { return true; }
                public int cost(BlockPos p,int bit) { return 1; }
                public boolean relayAllowed(BlockPos p) {
                    int d=dir.getAxis()==Direction.Axis.X?p.getX():p.getZ();
                    return d!=0 && Math.abs(d)!=16;
                }
                public int inputPower(Line line) { return 5; }
                public int downstream(Line line) { return 5; }
            };
            var plan=new BusPlanner(cfg,space,false).plan(a,b,null);
            assertTrue(plan.valid(),plan.reason());
            assertEquals(4,plan.lines().size());
            for(var line:plan.lines()) {
                var path=line.path();
                assertEquals(path.getFirst().relative(dir),path.get(1));
                assertEquals(path.getLast().relative(dir.getOpposite()),path.get(path.size()-2));
                assertTrue(line.outputPower(5)>=5);
                assertEquals(plan.lines().getFirst().ticks(),line.ticks());
            }
        }
    }

    @Test void cpuStairRotatesWithItsPorts() {
        for (var dir:Direction.Plane.HORIZONTAL) {
            var side=dir.getClockWise();
            var b=a.relative(dir,23).relative(side).above(20);
            var plan=new BusPlanner(stack(List.of(),false),empty,false).plan(a,b,null);
            assertTrue(plan.valid());
            assertEquals("interleaved",plan.reason());
            assertEquals(8,plan.lines().size());
            for(var line:plan.lines()) {
                int bit=line.bit();
                assertEquals(b.above(2*bit),line.path().getLast());
                assertEquals(1,line.ticks());
                var relay=a.relative(dir,9).relative(side,1-bit%2).above(7+2*bit);
                assertEquals(relay,line.path().get(line.delays().keySet().iterator().next()));
            }
        }
    }

    @Test void separateOutputsPreserveEachBitExactlyOnce() {
        var b=a.south(12);
        var targets=List.<BlockPos>of(b,b.east(8),b.east(16));
        for(boolean alternate:List.of(false,true)) {
            var cfg=stack(targets.subList(1,3),alternate);
            for(int bit=0;bit<8;bit++) {
                int group=alternate?bit%3:bit/3;
                int slot=alternate?bit/3:bit%3;
                assertEquals(targets.get(group).above(slot*2),cfg.output(b,bit,Direction.WEST));
            }
        }
    }

    @Test void alternatingOutputsCrossOnTwoLevels() {
        var b=a.south(12);
        var cfg=new Config(8,64,Layout.RIGHT,Layout.RIGHT,2,4,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false,List.<BlockPos>of(b.west(10)),true);
        var plan=new BusPlanner(cfg,empty,false).plan(a,b,null);
        assertTrue(plan.valid(),plan.reason()+" "+plan.failed());
        for(var line:plan.lines()) {
            int bit=line.bit();
            assertEquals(b.west(2*(bit/2)+10*(bit%2)),line.path().getLast());
            assertEquals(1,line.ticks());
        }
    }

    @Test void refuseOverlappingOutputsWithoutPartialPlan() {
        var b=a.south(12);
        var plan=new BusPlanner(stack(List.<BlockPos>of(b.above(2)),false),empty,false).plan(a,b,null);
        assertFalse(plan.valid());
        assertTrue(plan.lines().isEmpty());
    }
}
