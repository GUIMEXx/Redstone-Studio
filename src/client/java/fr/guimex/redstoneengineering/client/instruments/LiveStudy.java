package fr.guimex.redstoneengineering.client.instruments;

import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.*;

/** Une seule acquisition explicite par session. Toutes les lectures se font en fin de tick serveur. */
final class LiveStudy {
    record Request(BlockPos a,BlockPos b,PhysicalCpu cpu,long revision) {}
    record Result(SpatialTrace graph,int samples,int observed,boolean ambiguous,int difference,BlockPos changed) {}
    private record Reference(List<BlockPos> path,SpatialTrace.Trial trial) {}
    private volatile Request request;
    private Request running;
    private volatile Reference reference;
    private SpatialTrace graph;
    private SpatialTrace.Trial trial;
    private long tick;
    private volatile boolean save;
    volatile Result result;
    final StudyPanel panel=new StudyPanel();

    void scan(BlockPos a,BlockPos b) {
        stop();
        request=new Request(a,b,null,Permissions.revision());
    }
    void watch(PhysicalCpu.Layout layout) {
        stop();
        request=new Request(null,null,new PhysicalCpu(layout),Permissions.revision());
    }
    void stop() { request=null; result=null; save=false; }
    void clear() { stop(); reference=null; }
    void remember() { save=true; }
    boolean saved() { return reference!=null; }
    PhysicalCpu cpu() { var r=request;return r==null?null:r.cpu; }
    boolean scanning() { var r=request;return r!=null && r.cpu==null; }

    private static BlockState state(CircuitSession session,ServerLevel world,BlockPos pos) {
        if (!world.isInWorldBounds(Objects.requireNonNull(pos))) return null;
        var chunk=world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        return chunk!=null && session.visible(world,pos)?chunk.getBlockState(pos):null;
    }
    private static int power(BlockState state) {
        if (state==null) return -1;
        if (state.is(Blocks.REDSTONE_WIRE)) return state.getValue(RedstoneWireBlock.POWER);
        if (state.hasProperty(BlockStateProperties.POWERED)) return state.getValue(BlockStateProperties.POWERED)?15:0;
        if (state.hasProperty(BlockStateProperties.LIT)) return state.getValue(BlockStateProperties.LIT)?15:0;
        if (state.is(Blocks.REDSTONE_BLOCK)) return 15;
        return -1;
    }

    void sample(CircuitSession session,ServerLevel world) {
        var r=request;
        if (r==null) { running=null; graph=null; trial=null; return; }
        var player=session.server.getPlayerList().getPlayer(session.owner);
        if (r.revision!=Permissions.revision() || !Permissions.allowed(Right.ADVANCED)
                || r.cpu!=null && !Permissions.allowed(Right.LAB)
                || player==null || !player.isCreative() || !player.isAlive() || session.server.getPlayerCount()!=1) {
            clear();return;
        }
        long now=world.getGameTime();
        if (r.cpu!=null) {
            r.cpu.update(now,System.nanoTime(),pos->power(state(session,world,pos)));
            return;
        }
        if (r!=running) {
            running=r;
            graph=new SpatialTrace(r.a,r.b,pos->state(session,world,pos));
            trial=new SpatialTrace.Trial();
            tick=now-1;
        }
        if (now==tick) return;
        if (now!=tick+1) trial=new SpatialTrace.Trial();
        tick=now;
        var path=graph.path;
        BlockPos changed=null;
        if (!path.isEmpty() && path.size()<=64) {
            int[] values=new int[path.size()];
            for (int j=0;j<values.length;j++) {
                var p=path.get(j);
                var s=state(session,world,p);
                if (s==null || !graph.parts.get(p).equals(SpatialTrace.Part.read(s))
                        || graph.supportChanged(j,base->state(session,world,base))) {
                    changed=p;
                    trial=new SpatialTrace.Trial();
                    break;
                }
                values[j]=power(s);
            }
            if (changed==null) trial.accept(values);
        }
        if (request!=r) return;
        if (save && trial.samples.size()==SpatialTrace.Trial.WINDOW) {
            reference=new Reference(path,trial);save=false;
        }
        var ref=reference;
        int difference=ref==null?-3:!ref.path.equals(path)?-4:trial.difference(ref.trial);
        result=new Result(graph,trial.samples.size(),trial.measured,trial.ambiguous,difference,changed);
    }
}
