package fr.guimex.redstoneengineering.client.instruments;

import org.jspecify.annotations.NonNull;
import java.util.Objects;
import java.util.ArrayList;
import static fr.guimex.redstoneengineering.client.instruments.PhysicalCpu.*;
import fr.guimex.redstoneengineering.lab.EpisodeFive;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.List;
import java.util.Map;

/** Checks on a disposable CPU Episode 5 copy, independent of the player's viewing angle. */
public final class CpuStudyChecks {
    static Layout episodeFive() {
        var bus=new ArrayList<@NonNull BlockPos>();
        for (int y:new int[]{104,106,108,110,112,114,116,118,122,124,126,128,130,132,134,136})
            // Les quatre sorties d'opcode tournent vers l'est sur deux rangées alternées.
            bus.add(y<130?new BlockPos(-7,y,-754):new BlockPos(-6,y,y%4==0?-752:-753));
        return new Layout(Map.of())
                .with(CLK,List.of(new BlockPos(-28,108,-770)))
                .with(ADDRESS,row(new BlockPos(-10,81,-756),new BlockPos(-10,83,-756),10))
                .with(WORD,bus)
                .with("R1",row(new BlockPos(-42,122,-775),new BlockPos(-42,124,-775),8))
                .with("R2",row(new BlockPos(-42,121,-777),new BlockPos(-42,123,-777),8));
    }

    public static void preparePorts() {
        var encoded=episodeFive().encode();
        var legacy="5"+encoded.substring(1);
        if (!Layout.parse(legacy).equals(episodeFive())) throw new AssertionError("Legacy ports");
        if (!StudyPanel.SLOTS.get("cpu1","").isEmpty() && !StudyPanel.SLOTS.get("cpu1","").equals(encoded))
            throw new AssertionError("Use an isolated test config");
        if (!StudyPanel.SLOTS.put("cpu1",encoded)) throw new AssertionError("Test ports");
    }

    private CpuStudyChecks() {}
    public static void verify(ServerLevel level,int address) {
        BlockPos a=new BlockPos(-28,108,-769), b=a.west(2);
        var graph=new SpatialTrace(a,b,level::getBlockState);
        if (graph.delay!=4 || graph.path.size()!=3 || !new SpatialTrace(b,a,level::getBlockState).path.isEmpty())
            throw new AssertionError("Clock path");
        if (!new SpatialTrace(a,b,p->p.equals(a.west())?null:level.getBlockState(p)).path.isEmpty())
            throw new AssertionError("Missing repeater");
        int stairs=0;
        for (var p:BlockPos.betweenClosed(-46,90,-790,-7,138,-750)) {
            var state=level.getBlockState(Objects.requireNonNull(p));
            if (!state.is(Blocks.REDSTONE_WIRE)) continue;
            for (var dir:Direction.Plane.HORIZONTAL) {
                var q=p.relative(Objects.requireNonNull(dir)).above();
                if (!level.getBlockState(q).is(Blocks.REDSTONE_WIRE)) continue;
                if (!SpatialTrace.Part.read(state).joins(SpatialTrace.Part.read(level.getBlockState(q)),dir,1)) continue;
                var up=new SpatialTrace(p.immutable(),q,level::getBlockState);
                var down=new SpatialTrace(q,p.immutable(),level::getBlockState);
                if (up.path.size()!=2 || down.path.size()!=2) throw new AssertionError("Steps "+q);
                stairs++;
            }
        }
        if (stairs==0) throw new AssertionError("Missing stepped wires");
        var layout=episodeFive();
        if (!layout.equals(PhysicalCpu.Layout.parse(layout.encode()))) throw new AssertionError("Ports");
        var cpu=new PhysicalCpu(layout);
        cpu.update(level.getGameTime(),System.nanoTime(),p->{
            var s=level.getBlockState(Objects.requireNonNull(p));
            if (s.is(Blocks.REDSTONE_WIRE)) return s.getValue(RedstoneWireBlock.POWER);
            if (!s.hasProperty(BlockStateProperties.POWERED)) throw new AssertionError("Wrong port "+p+" "+s); return s.getValue(BlockStateProperties.POWERED)?15:0;
        });
        String decoded=cpu.instruction(EpisodeFive.PROFILE);
        System.out.println("CPU5 geometry "+stairs+" steps, "+decoded+" "+cpu.view.words());
        if (address==0) {
            if (!decoded.equals("LDI R1 9")) throw new AssertionError(decoded);
            return;
        }
        if (!decoded.equals("ADD R1 R1 R2") || !cpu.view.words().get("R1").equals("00001001")
                || !cpu.view.words().get("R2").equals("00010010")) throw new AssertionError("Register or word");
        var custom=new PhysicalCpu.Layout(Map.of("CLK",List.of(a),"END",List.of(b),
                "IR",PhysicalCpu.row(a,a.west(),3)));
        if (!custom.equals(PhysicalCpu.Layout.parse(custom.encode()))) throw new AssertionError("Custom layout");
        var narrow=new PhysicalCpu(custom);
        narrow.update(level.getGameTime(),System.nanoTime(),p->{
            var state=level.getBlockState(Objects.requireNonNull(p));
            return state.is(Blocks.REDSTONE_WIRE)?state.getValue(RedstoneWireBlock.POWER):state.getValue(BlockStateProperties.POWERED)?15:0;
        });
        if (!narrow.instruction("3\nZERO 000").equals("ZERO")) throw new AssertionError("Custom ISA");
    }
}
