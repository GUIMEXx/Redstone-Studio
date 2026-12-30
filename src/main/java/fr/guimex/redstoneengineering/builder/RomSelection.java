package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.lab.Assembler;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.NonNull;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;

/** Les deux extrémités sont des cases incluses. Aucun accès au monde. */
public final class RomSelection {
    private RomSelection() {}

    public static Assembler.Image fill(Assembler.Image original,int count,String profile) {
        if (count<=original.words().size()) return original;
        if (count>4096 || (long)count*original.width()>65536) throw new IllegalArgumentException("capacity");
        try {
            var nop=Assembler.assemble(profile,"NOP");
            if (nop.width()!=original.width() || nop.words().size()!=1) throw new IllegalArgumentException();
            var words=new ArrayList<>(original.words());
            while (words.size()<count)
                words.add(new Assembler.Word(words.size(),nop.words().getFirst().bits(),1));
            return new Assembler.Image(original.width(),words);
        } catch (IllegalArgumentException ex) { throw new IllegalArgumentException("nop",ex); }
    }

    private static @NonNull BlockPos step(BlockPos delta,int count) {
        if(count==1&&delta.equals(BlockPos.ZERO))return BlockPos.ZERO;
        if (count<2 || delta.equals(BlockPos.ZERO) || delta.getX()%(count-1)!=0
                || delta.getY()%(count-1)!=0 || delta.getZ()%(count-1)!=0) throw new IllegalArgumentException("spacing");
        return new BlockPos(delta.getX()/(count-1),delta.getY()/(count-1),delta.getZ()/(count-1));
    }

    public static RomGrid corners(@NonNull BlockPos first,@NonNull BlockPos last,int width,int words,Direction.Axis bits,boolean low) {
        var d=last.subtract(first);
        var b=new BlockPos(bits==Direction.Axis.X?d.getX():0,bits==Direction.Axis.Y?d.getY():0,bits==Direction.Axis.Z?d.getZ():0);
        var w=d.subtract(b);
        return new RomGrid(first,first.offset(step(b,width)),first.offset(step(w,words)),width,words,low,false,null);
    }

    /** Le premier bit désigné est le poids fort de l’adresse zéro. */
    public static RomGrid adjacent(@NonNull BlockPos first,BlockPos nextBit,BlockPos nextWord,int width,int words) {
        if ((width>1 && nextBit==null) || (words>1 && nextWord==null))
            throw new IllegalArgumentException("markers");
        return new RomGrid(first,width==1?first:java.util.Objects.requireNonNull(nextBit),
                words==1?first:java.util.Objects.requireNonNull(nextWord),width,words,false,false);
    }

    public static RomGrid guide(@NonNull BlockPos high,@NonNull BlockPos low,@NonNull BlockPos next,int width,int words) {
        return new RomGrid(high,high.offset(step(low.subtract(high),width)),next,width,words,false,false,null);
    }

    public static RomGrid weights(RomGrid grid,@NonNull BlockPos high,@NonNull BlockPos low) {
        for(int a=0;a<grid.capacity();a++) {
            var first=grid.at(a,0);
            var last=grid.at(a,grid.width()-1);
            if (first.equals(high)&&last.equals(low)) return grid;
            if (first.equals(low)&&last.equals(high)) {
                int[] bits=new int[grid.width()],words=new int[grid.capacity()];
                for(int i=0;i<bits.length;i++)bits[i]=grid.physicalBit(bits.length-1-i);
                for(int i=0;i<words.length;i++)words[i]=grid.physicalWord(i);
                return grid.remap(bits,words);
            }
        }
        throw new IllegalArgumentException("endpoints");
    }

    public static RomGrid output(RomGrid grid,@NonNull BlockPos start,@NonNull BlockPos dust) {
        Direction dir=null;
        for(var d:Direction.values()) if(start.relative(d).equals(dust)){dir=d;break;}
        if (dir==null || dir.getStepY()!=0 || !start.relative(dir).equals(dust)) throw new IllegalArgumentException("output");
        if(grid.mirror()) {
            for(int a=0;a<grid.capacity();a++)for(int i=0;i<grid.width();i++)
                if(grid.at(a,i).equals(start)&&grid.output(a,i).equals(dust))return grid;
        }
        if(!grid.origin().equals(start) || !grid.banks().isEmpty())throw new IllegalArgumentException("output");
        var layout=grid.layout();
        return new RomGrid(grid.origin(),grid.bit(),grid.word(),grid.width(),grid.capacity(),grid.reverseBits(),grid.reverseWords(),
                new MirrorLayout(dir,layout==null?16:layout.banks(),layout==null?8:layout.group(),layout!=null&&layout.decoder()),grid.wiring());
    }

    /** Intervalles logiques inclusifs. Autorise l'échange de deux groupes de même longueur. */
    public static int[] exchange(int[] input,String a,String b,boolean bits) {
        try {
            int[] first=range(a,input.length,bits),second=range(b,input.length,bits);
            if(first.length!=second.length) throw new IllegalArgumentException("range");
            int[] result=input.clone();
            boolean[] used=new boolean[input.length];
            for(int i=0;i<first.length;i++) {
                int left=first[i],right=second[i];
                if(left==right||used[left]||used[right]) throw new IllegalArgumentException("range");
                used[left]=used[right]=true;
                result[left]=input[right];
                result[right]=input[left];
            }
            return result;
        }catch(NumberFormatException ex){throw new IllegalArgumentException("range",ex);}
    }

    private static int[] range(String text,int count,boolean bits) {
        String[] parts=text.trim().split("-",-1);
        if(parts.length>2)throw new IllegalArgumentException("range");
        int a=Integer.parseInt(parts[0]),b=Integer.parseInt(parts[parts.length-1]);
        if(a<0||b<0||a>=count||b>=count)throw new IllegalArgumentException("range");
        int[] values=new int[Math.abs(a-b)+1];
        for(int i=0;i<values.length;i++) {
            int index=a+i*Integer.compare(b,a);
            values[i]=bits?count-1-index:index;
        }
        return values;
    }

    public static List<Integer> offsets(String value) {
        if(value.isBlank())return List.of();
        try {return java.util.Arrays.stream(value.trim().split("[, ]+")).map(Integer::valueOf).toList();}
        catch(NumberFormatException e){throw new IllegalArgumentException("spacing",e);}
    }
}
