package fr.guimex.redstoneengineering.client.instruments;

import org.jspecify.annotations.NonNull;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RedstoneSide;

import java.util.*;
import java.util.function.Function;

/** Graphe des liaisons directes observées. Les blocs opaques ne sont pas des relais implicites. */
final class SpatialTrace {
    static final int LIMIT = 4096;
    record Part(Direction output, int delay, boolean locked, int sides) {
        static Part read(BlockState s) {
            if (s.is(Blocks.REDSTONE_WIRE)) {
                int mask=0;
                for (var d:Direction.Plane.HORIZONTAL) {
                    var side=s.getValue(switch(d) {
                        case NORTH -> RedstoneWireBlock.NORTH;
                        case SOUTH -> RedstoneWireBlock.SOUTH;
                        case EAST -> RedstoneWireBlock.EAST;
                        default -> RedstoneWireBlock.WEST;
                    });
                    if (side!=RedstoneSide.NONE) mask|=1<<d.ordinal();
                    if (side==RedstoneSide.UP) mask|=256<<d.ordinal();
                }
                return new Part(null,0,false,mask);
            }
            if (!DiodeBlock.isDiode(s)) return null;
            boolean r=s.is(Blocks.REPEATER);
            return new Part(s.getValue(DiodeBlock.FACING).getOpposite(),
                    r?s.getValue(RepeaterBlock.DELAY)*2:2,r && s.getValue(RepeaterBlock.LOCKED),0);
        }
        boolean joins(Part other,Direction d,int dy) {
            if (locked || other.locked) return false;
            if (output!=null || other.output!=null) {
                if (dy!=0 || output!=null && output!=d || other.output!=null && other.output!=d) return false;
            }
            var back=d.getOpposite();
            if (output==null && (sides & (1<<d.ordinal()))==0) return false;
            if (other.output==null && (other.sides & (1<<back.ordinal()))==0) return false;
            return dy==0 || (dy>0 ? (sides & (256<<d.ordinal()))!=0 : (other.sides & (256<<back.ordinal()))!=0);
        }
    }

    // La marche haute peut transmettre vers le bas uniquement via un support conducteur.
    private final Map<BlockPos,BlockState> supports=new HashMap<>();
    private boolean descent(BlockPos high,Function<@NonNull BlockPos,BlockState> read) {
        var base=high.below();
        var support=read.apply(base);
        if (support==null || !support.isRedstoneConductor(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,base))
            return false;
        supports.put(high,support);
        return true;
    }

    boolean supportChanged(int index,Function<@NonNull BlockPos,BlockState> read) {
        var high=path.get(index);
        return index+1<path.size() && high.getY()>path.get(index+1).getY()
                && supports.get(high)!=read.apply(high.below());
    }

    final Map<BlockPos,Part> parts=new LinkedHashMap<>();
    final Map<BlockPos,List<BlockPos>> links=new LinkedHashMap<>();
    final Set<BlockPos> forks=new LinkedHashSet<>(), locked=new LinkedHashSet<>();
    List<BlockPos> path=List.of();
    int delay=-1, unknown;
    boolean automatic, partial;
    static long volume(BlockPos a,BlockPos b) {
        return (1L+Math.abs(a.getX()-b.getX()))*(1L+Math.abs(a.getY()-b.getY()))*(1L+Math.abs(a.getZ()-b.getZ()));
    }

    SpatialTrace(BlockPos a,BlockPos b,Function<@NonNull BlockPos,BlockState> read) {
        if (volume(a,b)>LIMIT) throw new IllegalArgumentException("volume");
        for (var pos:BlockPos.betweenClosed(Objects.requireNonNull(a),Objects.requireNonNull(b))) {
            var s=read.apply(Objects.requireNonNull(pos));
            if (s==null) { unknown++; continue; }
            var part=Part.read(s);
            if (part!=null) parts.put(pos.immutable(),part);
        }
        var incoming=new HashMap<BlockPos,Set<BlockPos>>();
        for (var p:parts.keySet()) {
            var part=parts.get(p);
            if (part.locked) locked.add(p);
            var out=new ArrayList<BlockPos>();
            links.put(p,out);
            for (var d:Direction.Plane.HORIZONTAL) for (int dy=-1;dy<=1;dy++) {
                var q=p.relative(Objects.requireNonNull(d)).above(dy);
                var other=parts.get(q);
                if (other!=null && part.joins(other,d,dy) && (dy>=0 || descent(p,read))) {
                    out.add(q);
                    incoming.computeIfAbsent(q,_->new HashSet<>()).add(p);
                }
            }
        }
        automatic=!parts.containsKey(a)||!parts.containsKey(b);
        var starts=new ArrayList<BlockPos>();
        for (var p:parts.keySet()) {
            var adj=new HashSet<>(links.get(p));
            var in=incoming.getOrDefault(p,Set.of());
            adj.addAll(in);
            if (adj.size()>2) forks.add(p);
            if (!links.get(p).isEmpty() && (in.isEmpty() || adj.size()==1)) starts.add(p);
        }
        if (!automatic) search(a,b);
        else {
            if (starts.isEmpty() && !parts.isEmpty()) starts.add(parts.keySet().iterator().next());
            partial=starts.size()>32;
            for (var from:starts.stream().limit(32).toList()) search(from,null);
        }
    }

    // Un plus court chemin par destination, puis le plus lent parmi ces candidats.
    private void search(BlockPos start,BlockPos target) {
        Map<BlockPos,BlockPos> parent=new HashMap<>();
        Map<BlockPos,Integer> ticks=new HashMap<>();
        var queue=new ArrayDeque<BlockPos>();
        queue.add(start);
        ticks.put(start,0);
        BlockPos best=null;
        while (!queue.isEmpty()) {
            var p=queue.remove();
            for (var q:links.get(p)) if (!ticks.containsKey(q)) {
                parent.put(q,p);
                int t=ticks.get(p)+parts.get(q).delay;
                ticks.put(q,t);
                queue.add(q);
                if ((target==null || target.equals(Objects.requireNonNull(q))) && t>=delay) { best=q; delay=t; }
            }
        }
        if (best==null) return;
        var list=new ArrayList<BlockPos>();
        for (var p=best;p!=null;p=parent.get(p)) list.add(p);
        Collections.reverse(list);
        path=List.copyOf(list);
    }

    /** Compare deux fenêtres alignées, exclusivement sur les mêmes entrées observées. */
    static final class Trial {
        static final int WINDOW=32;
        final List<int[]> samples=new ArrayList<>();
        int previous=-1, previousOutput=-1, measured=-1;
        boolean ambiguous;
        void accept(int[] values) {
            if (samples.size()>=WINDOW) return;
            int last=values.length-1;
            boolean front=previous==0 && values[0]>0;
            previous=values[0];
            boolean simultaneous=previousOutput==0 && values[last]>0;
            previousOutput=values[last];
            if (samples.isEmpty() && !front) return;
            if (front && !samples.isEmpty() && measured<0) ambiguous=true;
            if (samples.isEmpty() && values[last]>0) {
                if (simultaneous) measured=0;
                else ambiguous=true;
            }
            if (!samples.isEmpty() && samples.getLast()[last]==0 && values[last]>0 && measured<0)
                measured=samples.size();
            samples.add(values);
        }
        int difference(Trial ref) {
            if (samples.size()!=WINDOW || ref.samples.size()!=WINDOW) return -2;
            for (int t=0;t<WINDOW;t++) if (samples.get(t)[0]!=ref.samples.get(t)[0]) return -2;
            for (int t=0;t<WINDOW;t++) for (int j=1;j<samples.get(t).length;j++)
                if (samples.get(t)[j]!=ref.samples.get(t)[j]) return t*64+j;
            return -1;
        }
    }
}
