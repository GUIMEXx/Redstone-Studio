package fr.guimex.redstoneengineering.builder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import java.util.*;
import java.util.function.Function;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.state.BlockState;
import java.util.function.Predicate;

/** Rangées de ports visibles depuis le premier bit. Le sens décrit l'ordre physique. */
public final class BusRows {
    private BusRows() {}

    public static int suggestWidth(BlockPos origin,int limit,Function<BlockPos,BlockState> read) {
        var rows=scan(origin,limit,read);
        return rows.size()==1?rows.getFirst().ports.size():0;
    }

    static List<Row> scan(BlockPos origin,int width,Function<BlockPos,BlockState> read) {
        var state=read.apply(origin);
        if (state==null) return List.of();
        boolean dust=state.is(Blocks.REDSTONE_WIRE);
        if (!dust && !DiodeBlock.isDiode(state)) return List.of();
        Direction back=null;
        if (dust) {
            for (var d:Direction.Plane.HORIZONTAL) {
                var next=origin.relative(Objects.requireNonNull(d));
                var neighbor=read.apply(next);
                if (neighbor==null) return List.of();
                if (!neighbor.is(Blocks.REDSTONE_WIRE) && !DiodeBlock.isDiode(neighbor)) continue;
                if (back!=null) return List.of();
                back=d;
            }
            if (back==null) return List.of();
        }
        var along=back;
        return BusRows.detect(origin,width,back,p->{
            var other=read.apply(p);
            if (other==null || !other.is(state.getBlock())) return false;
            if (!dust) return other.getValue(DiodeBlock.FACING)==state.getValue(DiodeBlock.FACING);
            var next=p.relative(Objects.requireNonNull(along));
            var neighbor=read.apply(next);
            if (neighbor==null) return false;
            return neighbor.is(Blocks.REDSTONE_WIRE) || DiodeBlock.isDiode(neighbor);
        });
    }


    record Row(Direction axis,int pitch,List<BlockPos> ports,String shape) {
        String label() {
            return (axis.getAxisDirection()==Direction.AxisDirection.POSITIVE?"+":"−")
                    +axis.getAxis().name()+" × "+pitch+shape;
        }
    }

    static List<Row> detect(BlockPos origin, int width, Direction back, Predicate<BlockPos> matches) {
        var best=new ArrayList<Row>();
        int score=0;
        for (var axis:Direction.values()) {
            if (back!=null && axis.getAxis()==back.getAxis()) continue;
            for (int pitch=2;pitch<=16;pitch++) {
                var ports=new ArrayList<BlockPos>();
                ports.add(origin);
                int shifted=0;
                for (int bit=1;bit<width;bit++) {
                    var p=origin.relative(axis,bit*pitch);
                    if (!matches.test(p)) {
                        if (back==null || axis.getAxis()!=Direction.Axis.Y) break;
                        int d=1;
                        while (d<=6 && !matches.test(p.relative(back,d))) d++;
                        if (d>6) break;
                        p=p.relative(back,d);
                        shifted++;
                    }
                    ports.add(p);
                }
                if (ports.size()<2) continue;
                int value=ports.size()*width-shifted;
                if (value>score) {
                    score=value;
                    best.clear();
                }
                if (value==score) best.add(new Row(axis,pitch,List.copyOf(ports),""));
                if (ports.size()==width) break;
            }
        }
        if (width<3 || !best.isEmpty() && best.getFirst().ports.size()==width) return best;
        // Sans rangée régulière complète, chercher les prochains ports réels.
        var alternatives=new ArrayList<Row>();
        for (var axis:Direction.values()) {
            if (back!=null && axis.getAxis()==back.getAxis()) continue;
            var ports=new ArrayList<BlockPos>();
            ports.add(origin);
            int first=0;
            while (ports.size()<width) {
                int step=2;
                var pos=ports.getLast();
                while (step<=16 && !matches.test(pos.relative(axis,step))) step++;
                if (step>16) break;
                if (first==0) first=step;
                ports.add(pos.relative(axis,step));
            }
            if (ports.size()==width) alternatives.add(new Row(axis,first,List.copyOf(ports)," …"));
            if (axis.getAxis()==Direction.Axis.Y) continue;
            for (int sign:new int[]{1,-1}) {
                for (int pitch=2;pitch<=16;pitch++) {
                    var diagonal=new ArrayList<BlockPos>();
                    for (int i=0;i<width;i++) {
                        var p=origin.relative(axis,i*pitch).above(sign*i*pitch);
                        if (i>0 && !matches.test(p)) break;
                        diagonal.add(p);
                    }
                    if (diagonal.size()==width) {
                        alternatives.add(new Row(axis,pitch,List.copyOf(diagonal),sign>0?" +Y":" −Y"));
                        break;
                    }
                }
                int columns=ports.size();
                if (columns<2 || columns>=width) continue;
                for (int dy=2;dy<=16;dy++) {
                    var grid=new ArrayList<>(ports);
                    for (int i=columns;i<width;i++) {
                        var p=ports.get(i%columns).above(sign*dy*(i/columns));
                        if (!matches.test(p)) break;
                        grid.add(p);
                    }
                    if (grid.size()==width) {
                        alternatives.add(new Row(axis,first,List.copyOf(grid)," / "+columns+" × "+dy+(sign>0?" +Y":" −Y")));
                        break;
                    }
                }
            }
        }
        // Une matrice complète est plus spécifique que sa diagonale.
        if (alternatives.stream().anyMatch(row->row.shape.contains("/")))
            alternatives.removeIf(row->!row.shape.contains("/"));
        return alternatives.isEmpty()?best:alternatives;
    }
}
