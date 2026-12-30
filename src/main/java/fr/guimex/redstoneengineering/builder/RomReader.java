package fr.guimex.redstoneengineering.builder;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

/** Relevé progressif sans chargement forcé. Une case absente ou inaccessible ne vaut jamais zéro. */
public final class RomReader {
    private final RomAccess access;
    private final RomMemory memory;
    private final char[] bits;
    private final BitSet visited=new BitSet();
    private final Map<Integer,String> problems=new HashMap<>();
    private final boolean loaded;
    private boolean anchored;
    private int cursor;
    public record Result(List<String> words,int observed,int unknown,int next,Map<Integer,String> problems) {
        public Result {
            words=List.copyOf(words);
            problems=Map.copyOf(problems);
        }

        public int unread() { return unknown-anomalies(); }
        public int anomalies() { return problems.size(); }
        public String issue(int index) { return problems.getOrDefault(index,""); }
        public boolean unread(int index) {
            if (index<0 || words.isEmpty()) return false;
            int width=words.getFirst().length();
            return index<words.size()*width && words.get(index/width).charAt(index%width)=='?'
                    && !problems.containsKey(index);
        }
    }

    public RomReader(RomAccess access,RomMemory memory) {
        this(access,memory,false);
    }

    public RomReader(RomAccess access,RomMemory memory,boolean loaded) {
        this.loaded=loaded;
        this.access=access;
        this.memory=memory;
        bits=new char[memory.grid().size()];
        Arrays.fill(bits,'?');
    }

    private static boolean present(ServerPlayer player,@NonNull BlockPos pos) {
        var world=player.level();
        return world.isInWorldBounds(pos) && world.getWorldBorder().isWithinBounds(pos)
                && world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)!=null;
    }

    private static boolean wire(ServerPlayer player,@NonNull BlockPos pos) {
        var world=player.level();
        return present(player,pos) && world.getBlockState(pos).is(Blocks.REDSTONE_WIRE);
    }

    /** Sans décodeur vérifié, laisser le joueur délimiter le panneau dans l’assistant. */
    public static RomGrid detect(RomAccess access,@NonNull BlockPos start) {
        return RomDetector.detect(access,start);
    }

    // Autoriser la grille manuelle près du joueur, conserver la reconnaissance des décodeurs.
    // Les inversions sont des préférences logiques et ne changent aucune position physique.
    private void anchor(RomGrid g) {
        var player=access.authorize(false);
        var layout=g.layout();
        if (layout==null || !layout.decoder() || !g.banks().isEmpty()) {
            access.verify(memory);
            if (!RomStation.nearby(player,g)) throw new IllegalArgumentException("origin");
            anchored=true;
            return;
        }
        if (!RomSafety.reachable(player,g.origin())) {
            if (!RomDetector.visibleCell(player,g)) throw new IllegalArgumentException("origin");
            anchored=true;
            return;
        }
        RomGrid detected;
        try {
            detected=detect(access,g.origin());
        } catch (IllegalArgumentException ex) {
            if ("aim".equals(ex.getMessage())) throw new IllegalArgumentException("origin");
            throw ex;
        }
        if (!detected.origin().equals(g.origin()) || !java.util.Objects.equals(detected.layout(),g.layout()) || !detected.word().equals(g.word())
                || !detected.bit().equals(g.bit()) || detected.capacity()!=g.capacity()
                || detected.width()!=g.width()) throw new IllegalArgumentException("origin");
        anchored=true;
    }

    private void read(ServerPlayer player,int i,int a,int b,@NonNull BlockPos pos) {
        var g=memory.grid();
        if (!g.wiring().inputs().isEmpty()) {
            var facing=memory.state(new RomGrid.Cell(a,b,pos,true)).getValue(RepeaterBlock.FACING);
            var input=pos.relative(Objects.requireNonNull(facing));
            var output=pos.relative(facing.getOpposite());
            if (!present(player,input) || !present(player,output)) return;
            if (!wire(player,input) || !wire(player,output)) {
                problems.put(i,"wire");
                visited.set(i);
                return;
            }
        }
        if (g.mirror()) {
            var out=g.output(a,b);
            var input=pos.offset(pos.subtract(out));
            if (!present(player,out) || !present(player,input)) return;
            if (!wire(player,out) || !wire(player,input)) {
                problems.put(i,"wire");
                visited.set(i);
                return;
            }
        }
        BlockState state=player.level().getBlockState(pos);
        if (RomMemory.torch(state)) {
            try { RomSafety.stableTorch(player.level(),pos,state); }
            catch (IllegalArgumentException ex) {
                bits[i]='?';
                problems.put(i,RomMemory.describe(state));
                visited.set(i);
                return;
            }
        }
        bits[i]=memory.logical(a,b,state);
        if (bits[i]=='?') problems.put(i,RomMemory.describe(state));
        else problems.remove(i);
        visited.set(i);
    }

    /** Un seul appel sur le fil serveur par lot, avec droits réévalués et travail borné. */
    public Result scanAt(int address) {
        if (address<0 || address>=memory.grid().capacity()) throw new IllegalArgumentException("address");
        cursor=address*memory.grid().width();
        return scan();
    }

    public Result scan() {
        var player=access.authorize(false);
        var g=memory.grid();
        if (loaded) {
            if (!anchored) anchor(g);
            else if ((!(g.layout() instanceof MirrorLayout layout && layout.decoder()) || !g.banks().isEmpty())
                    && !RomStation.nearby(player,g)) throw new IllegalArgumentException("origin");
        }
        int remaining=Math.min(bits.length,loaded?1024:4096),rays=0;
        while (remaining-->0 && rays<128) {
            int i=cursor;
            cursor=(cursor+1)%bits.length;
            if (visited.get(i) && bits[i]!='?') continue;
            int a=i/g.width(),b=i%g.width();
            var pos=g.at(a,b);
            if (loaded) {
                if (!present(player,pos) || !player.mayInteract(player.level(),pos)) continue;
            } else {
                if (!player.isWithinBlockInteractionRange(pos,0)) continue;
                rays++;
                if (!RomSafety.reachable(player,pos)) continue;
            }
            read(player,i,a,b,pos);
        }
        int unknown=0,first=-1;
        List<String> words=new ArrayList<>(g.capacity());
        for (int i=0;i<bits.length;i++) {
            if (i%g.width()==0) words.add(new String(bits,i,g.width()));
            if (bits[i]=='?') {
                unknown++;
                if (first<0) first=i;
            }
        }
        int next=visited.nextClearBit(0);
        return new Result(List.copyOf(words),visited.cardinality(),unknown,next<bits.length?next:first,problems);
    }
}
