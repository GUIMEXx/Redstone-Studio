package fr.guimex.redstoneengineering.builder;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NonNull;

/** One port, one direction. Stop at the first device on each branch. */
final class PortTrace {
    private static final int MAX_DUST=48, MAX_DISTANCE=16;
    private record Step(@NonNull BlockPos pos,int loss) {}
    final Set<BlockPos> dust=new HashSet<>();
    final Map<BlockPos,BlockState> guard=new HashMap<>();
    private final @NonNull ServerLevel level;
    private int measured,available,required=1;
    private boolean source,ambiguous,receiver;
    boolean connected,incompatible;

    private BlockState read(@NonNull BlockPos pos) {
        var state=guard.computeIfAbsent(pos,p->BuilderServer.loadedState(level,Objects.requireNonNull(p)));
        if (state==null) ambiguous=true;
        return state;
    }

    PortTrace(@NonNull ServerLevel level,@NonNull BlockPos port,@NonNull Direction outside,boolean input,Map<BlockPos,Integer> ports) {
        this.level=level;
        var initial=read(port);
        if (initial==null) return;
        boolean existing=initial.is(Blocks.REDSTONE_WIRE);
        if (input && existing) measured=initial.getValue(RedstoneWireBlock.POWER);
        var queue=new ArrayDeque<Step>();
        dust.add(port);
        queue.add(new Step(port,0));
        while (!queue.isEmpty()) {
            var step=queue.remove();
            var p=step.pos;
            int loss=step.loss;
            int branches=0;
            for (var dir:Direction.Plane.HORIZONTAL) {
                if (loss==0 && (dir==outside.getOpposite() || !existing && dir!=outside)) continue;
                var q=p.relative(Objects.requireNonNull(dir));
                if (ports.containsKey(q) || dust.contains(q)) continue;
                var state=read(q);
                if (state==null) continue;
                if (DiodeBlock.isDiode(state)) {
                    connected=true;
                    var facing=state.getValue(DiodeBlock.FACING);
                    // A tap on an existing line sees both the driver and its load.
                    // A receiving diode cannot supply A, but does not oppose a valid driver.
                    if (input && facing==dir.getOpposite()) {
                        receiver=true;
                        branches++;
                        continue;
                    }
                    if (facing!=(input?dir:dir.getOpposite())) {
                        if ((loss>0 || dir==outside) && facing.getAxis()==dir.getAxis()) incompatible=true;
                        ambiguous=true;
                        continue;
                    }
                    if (state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.LOCKED)) {
                        incompatible=true;
                        continue;
                    }
                    if (!input) required=Math.max(required,loss+1);
                    else if (state.is(Blocks.REPEATER)) supply(loss);
                    else ambiguous=true;
                    branches++;
                    continue;
                }
                if (input && (state.is(Blocks.REDSTONE_BLOCK) || state.is(Blocks.REDSTONE_TORCH)
                        || state.is(Blocks.REDSTONE_WALL_TORCH))) {
                    connected=true;
                    supply(loss);
                    branches++;
                    continue;
                }
                if (!state.is(Blocks.REDSTONE_WIRE)) {
                    // Follow a dust step only with headroom and the correct support.
                    if (state.isAir()) {
                        var below=read(q.below());
                        if (below==null || !below.is(Blocks.REDSTONE_WIRE)) continue;
                        var support=read(p.below());
                        if (support==null || !input && !support.isRedstoneConductor(level,p.below())) {
                            ambiguous=true;
                            continue;
                        }
                        q=q.below();
                        state=below;
                    } else {
                        var above=read(q.above());
                        if (above==null || !above.is(Blocks.REDSTONE_WIRE)) continue;
                        var head=read(p.above());
                        if (head==null || head.isRedstoneConductor(level,p.above())
                                || input && !state.isRedstoneConductor(level,q)) {
                            ambiguous=true;
                            continue;
                        }
                        q=q.above();
                        state=above;
                    }
                }
                if (ports.containsKey(q) || dust.contains(q)) continue;
                connected=true;
                branches++;
                if (input && loss==0 && !existing && dir==outside) {
                    int power=state.getValue(RedstoneWireBlock.POWER);
                    if (power>0) measured=power-1;
                    if (power==1) incompatible=true;
                }
                if (loss>=MAX_DISTANCE || dust.size()>=MAX_DUST) {
                    ambiguous=true;
                    continue;
                }
                dust.add(q);
                queue.add(new Step(q,loss+1));
            }
            if (branches>1 || loss>0 && branches==0) ambiguous=true;
        }
    }

    private void supply(int loss) {
        if (source) ambiguous=true;
        source=true;
        available=Math.max(available,15-loss);
    }

    boolean assumed() { return measured==0 && !source; }
    boolean uncertain() { return ambiguous || assumed(); }
    boolean uncertainLoad() { return ambiguous; }
    boolean active() { return measured>0; }
    int input() {
        if (incompatible || receiver && !source && measured==0) return 0;
        return measured>0?measured:source?available:15;
    }
    int minimum() { return incompatible?16:required; }
}
