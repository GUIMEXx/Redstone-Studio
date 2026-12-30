package fr.guimex.redstoneengineering.builder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.NonNull;

/** Deux entrées opposées par sortie. Le repère word est la paire suivante dans la profondeur. */
public record MirrorLayout(@NonNull Direction inward, int banks, int group, boolean decoder) {
    public MirrorLayout {
        if (inward.getStepY()!=0 || banks<1 || banks>16 || group<1 || group>16)
            throw new IllegalArgumentException("axis");
    }

    void validate(BlockPos o, BlockPos bit, BlockPos word, int width, int capacity) {
        int dx=word.getX()-o.getX(), dz=word.getZ()-o.getZ();
        if (width>16 || capacity<2 || capacity>64*banks || capacity%2!=0
                || !bit.equals(o.above(2)) || word.getY()!=o.getY()
                || Math.abs(dx)+Math.abs(dz)!=2 || dx*inward.getStepX()+dz*inward.getStepZ()!=0
                || (decoder && capacity!=banks*64))
            throw new IllegalArgumentException("axis");
        for (int a=0;a<capacity;a++) {
            BlockPos p=position(o,word,a,width-1);
            if (!RomGrid.valid(p) || !RomGrid.valid(p.relative(inward,side(a)==0?-1:1)))
                throw new IllegalArgumentException("bounds");
        }
    }

    int side(int address) { return decoder ? address/(banks*32) : address%2; }
    int partner(int address) { return decoder ? (address+banks*32)%(banks*64) : address^1; }

    @NonNull BlockPos position(BlockPos o, BlockPos word, int address, int index) {
        int bank=decoder ? address%banks : address/64;
        int row=decoder ? address/banks%32 : address/2%32;
        // La moitié opposée commence quatre blocs plus loin, après le bus transversal.
        int depth=2*row+(row<16 ? bank%2 : 4-bank%2);
        int height=2*(index+index/group);
        return o.relative(inward,7*bank+2*side(address))
                .offset((word.getX()-o.getX())/2*depth,height,(word.getZ()-o.getZ())/2*depth);
    }

    String encode() { return inward.getName()+","+banks+","+group+","+decoder; }

    static MirrorLayout decode(String value) {
        String[] parts=value.split(",",-1);
        if (parts.length!=4) throw new IllegalArgumentException("rom.format");
        var direction=Direction.byName(java.util.Objects.requireNonNull(parts[0]));
        if (direction==null) throw new IllegalArgumentException("rom.format");
        return new MirrorLayout(direction,Integer.parseInt(parts[1]),Integer.parseInt(parts[2]),
                Boolean.parseBoolean(parts[3]));
    }
}
