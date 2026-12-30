package fr.guimex.redstoneengineering.builder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Propositions de géométrie uniquement. Aucun accès hors des chunks déjà disponibles. */
public final class RomDetector {
    @FunctionalInterface
    interface View {
        @Nullable BlockState get(@NonNull BlockPos pos);
    }

    private final View view;
    private boolean missing;

    RomDetector(View view) { this.view=view; }

    private static RomDetector near(RomAccess access,@NonNull BlockPos start) {
        var player=access.authorize(false);
        if (!RomSafety.reachable(player,start)) throw new IllegalArgumentException("aim");
        return forPlayer(player);
    }

    private static RomDetector forPlayer(ServerPlayer player) {
        return new RomDetector(pos -> {
            var level=player.level();
            if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) return null;
            var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            return chunk==null?null:chunk.getBlockState(pos);
        });
    }

    public static RomGrid detect(RomAccess access,@NonNull BlockPos start) {
        return near(access,start).cpu(start);
    }

    /** Correction à proposer au joueur. Elle n'autorise ni une lecture étendue ni une pose. */
    public static RomGrid nearest(RomAccess access,@NonNull BlockPos start) {
        return near(access,start).nearby(start);
    }

    RomGrid nearby(@NonNull BlockPos start) {
        // Au plus treize sondages, y compris le point d'origine. Deux blocs représentent un étage.
        boolean unloaded=false;
        for (int distance=0;distance<=2;distance++) {
            RomGrid found=null;
            for (var axis:Direction.values()) {
                if (distance==0 && axis!=Direction.UP) continue;
                RomGrid candidate;
                try {
                    candidate=cpu(start.relative(Objects.requireNonNull(axis),distance));
                } catch (IllegalArgumentException ex) {
                    if ("unloaded".equals(ex.getMessage())) unloaded=true;
                    else if (!"uncertain".equals(ex.getMessage())) throw ex;
                    continue;
                }
                if (found!=null && !found.equals(candidate)) throw new IllegalArgumentException("uncertain");
                found=candidate;
            }
            if (found!=null) return found;
        }
        throw new IllegalArgumentException(unloaded?"unloaded":"uncertain");
    }

    public static RomGrid classic(RomAccess access,@NonNull BlockPos start,int width,int capacity) {
        return near(access,start).panel(start,width,capacity);
    }

    private @Nullable BlockState read(@NonNull BlockPos pos) {
        var state=view.get(pos);
        if (state==null) missing=true;
        return state;
    }

    private boolean wire(@NonNull BlockPos pos) {
        var state=read(pos);
        return state!=null && state.is(Blocks.REDSTONE_WIRE);
    }

    private IllegalArgumentException failure() {
        return new IllegalArgumentException(missing?"unloaded":"uncertain");
    }

    /** Le répéteur lit le bus, la torche l'inverse. Les sorties de sélection sont actives à zéro. */
    private int code(@NonNull BlockPos bottom,int count,@NonNull Direction towardBus) {
        int n=0;
        for (int i=0;i<count;i++) {
            var part=read(bottom.above(2*i));
            if (part==null) return -1;
            if (part.is(Blocks.REDSTONE_WALL_TORCH)
                    && part.getValue(BlockStateProperties.HORIZONTAL_FACING)==towardBus.getOpposite()) n|=1<<i;
            else if (!part.is(Blocks.REPEATER)
                    || part.getValue(BlockStateProperties.HORIZONTAL_FACING)!=towardBus) return -1;
        }
        return n;
    }

    /** Les deux faces d'une paire donnent la même réponse, y compris depuis la poudre centrale. */
    RomGrid cpu(@NonNull BlockPos start) {
        missing=false;
        boolean output=wire(start);
        RomGrid found=null;
        for (var axis:Direction.Plane.HORIZONTAL) {
            var toward=Objects.requireNonNull(axis);
            var cell=output?start.relative(toward.getOpposite()):start;
            var center=cell.relative(toward);
            if (!wire(center) || !wire(cell.relative(toward.getOpposite())) || !wire(cell.relative(toward,3))) continue;
            // Une rangée de six sélecteurs code 32 lignes sur chacune des deux faces.
            // Retrouver la base physique, indépendamment de la largeur et des séparateurs.
            for (int layer=0;layer<=30;layer++) {
                var low=cell.below(2*layer);
                int rowSide=code(low.below(16),6,toward);
                if (rowSide<0) continue;
                var opposite=low.relative(toward,2);
                if (code(opposite.below(16),6,toward.getOpposite())!=(rowSide^32)) continue;
                var mid=low.relative(toward);
                int width=0,group=0,bit=-1;
                for (int y=0;y<=32;y++) {
                    var bus=mid.above(2*y);
                    boolean present=wire(bus);
                    if (!present) {
                        if (width==0 || !wire(bus.above(2))) break;
                        if (group==0) group=width;
                        if (y!=width+width/group-1 || width%group!=0) { bit=-1; break; }
                        continue;
                    }
                    if (width>=16 || (group>0 && y!=width+width/group)
                            || !wire(bus.relative(toward,2)) || !wire(bus.relative(toward,-2))) {
                        bit=-1;
                        break;
                    }
                    if (y==layer) bit=width;
                    width++;
                }
                if (bit<0) continue;
                if (group==0) group=width;
                var inward=(rowSide&32)==0?toward:toward.getOpposite();
                int row=rowSide&31;
                for (var step:List.of(inward.getClockWise(),inward.getCounterClockWise())) {
                    var forward=Objects.requireNonNull(step);
                    for (int parity=0;parity<2;parity++) {
                        int depth=2*row+(row<16?parity:4-parity);
                        var bankStart=mid.relative(forward,-depth);
                        var selector=bankStart.relative(forward,-3).below(24);
                        int lines=0;
                        while (lines<4 && code(selector.above(2*lines),1,forward.getOpposite())>=0) lines++;
                        if (lines==0) continue;
                        int banks=1<<lines;
                        int bank=code(selector,lines,forward.getOpposite());
                        if (bank<0 || (bank&1)!=parity) continue;
                        var origin=bankStart.relative(inward,-7*bank-1);
                        var grid=new RomGrid(origin,origin.above(2),origin.relative(forward,2),width,banks*64,true,false,
                                new MirrorLayout(inward,banks,group,true));
                        int address=bank+banks*row+banks*32*(rowSide>>5);
                        if (!grid.at(address,width-1-bit).equals(cell)) continue;
                        if (found!=null && !found.equals(grid)) throw new IllegalArgumentException("uncertain");
                        found=grid;
                    }
                }
            }
        }
        if (found==null) throw failure();
        return found;
    }

    /** Une lecture étendue à distance du départ exige une signature complète depuis une case visible. */
    static boolean visibleCell(ServerPlayer player,RomGrid g) {
        var layout=g.layout();
        if (layout==null || !layout.decoder()) return false;
        var probe=forPlayer(player);
        var eye=player.getEyePosition();
        int attempts=0;
        for (int a=0;a<g.capacity();a++) {
            var base=layout.position(g.origin(),g.word(),a,0);
            if (Math.abs(base.getX()+.5-eye.x)>7 || Math.abs(base.getZ()+.5-eye.z)>7) continue;
            for (int i=0;i<g.width();i++) {
                var cell=layout.position(g.origin(),g.word(),a,i);
                if (Math.abs(cell.getY()+.5-eye.y)>7) continue;
                var center=cell.relative(layout.inward(),layout.side(a)==0?1:-1);
                for (var pos:List.of(cell,center)) {
                    var p=Objects.requireNonNull(pos);
                    if (!player.isWithinBlockInteractionRange(p,0) || !RomSafety.reachable(player,p)) continue;
                    if (++attempts>16) return false;
                    try {
                        var detected=probe.cpu(p);
                        if (detected.width()==g.width() && detected.capacity()==g.capacity()
                                && detected.origin().equals(g.origin()) && detected.word().equals(g.word())
                                && detected.bit().equals(g.bit()) && layout.equals(detected.layout())) return true;
                    } catch (IllegalArgumentException incomplete) {
                        // Une case endommagée ne sert pas de preuve. Essayer une autre case à portée.
                    }
                }
            }
        }
        return false;
    }

    private record Axis(@NonNull Direction dir,int pitch,int before,int size) {
        @NonNull BlockPos origin(@NonNull BlockPos pos) { return pos.relative(dir,-before*pitch); }
    }

    // Une ligne de données traverse deux poudres opposées. La poudre seule ne donne pas le sens.
    private boolean slot(@NonNull BlockPos p,@NonNull Direction axis) {
        var state=read(p);
        if (state==null || !(state.is(Blocks.REPEATER)
                || family(state)>=2)) return false;
        return wire(p.relative(axis)) && wire(p.relative(axis.getOpposite()));
    }

    private record Trace(@NonNull Direction dir,int start,List<Integer> offsets) {
        int size() { return offsets.size(); }
        int pitch() { return offsets.get(1); }
        @NonNull BlockPos origin(@NonNull BlockPos point) { return point.relative(dir,start); }
        boolean regular() {
            for(int i=2;i<size();i++) if(offsets.get(i)!=i*pitch()) return false;
            return true;
        }
    }

    private Trace trace(@NonNull BlockPos start,@NonNull Direction d,@NonNull Direction flow) {
        var offsets=new ArrayList<Integer>();
        offsets.add(0);
        for(int sign:new int[]{-1,1}) {
            int last=0;
            for(int n=1;n-last<=8;n++) {
                if (!slot(start.relative(d,sign*n),flow)) continue;
                if (offsets.size()>=256) throw failure();
                offsets.add(sign*n);
                last=n;
            }
        }
        offsets.sort(java.util.Comparator.naturalOrder());
        int base=offsets.getFirst();
        return new Trace(d,base,offsets.stream().map(n->n-base).toList());
    }

    RomGrid panel(@NonNull BlockPos start,int width,int capacity) {
        missing=false;
        Direction axis=null;
        for (var d:List.of(Direction.EAST,Direction.SOUTH)) {
            if (!slot(start,Objects.requireNonNull(d))) continue;
            if (axis!=null) throw failure();
            axis=d;
        }
        if (axis==null) return rectangle(start,width,capacity);
        var flow=Objects.requireNonNull(axis);
        var axes=new ArrayList<Trace>();
        for (var dir:List.of(Direction.EAST,Direction.SOUTH,Direction.UP)) {
            var line=trace(start,Objects.requireNonNull(dir),flow);
            if (line.size()>1) axes.add(line);
        }
        if (axes.size()!=2) throw failure();
        var a=axes.getFirst();
        var b=axes.getLast();
        if (a.size()*b.size()>4096) throw new IllegalArgumentException("limit");
        if (a.size()!=width && (b.size()==width || a.size()==capacity && b.size()!=capacity)) {
            var swap=a; a=b; b=swap;
        }
        var origin=a.origin(b.origin(start));
        var bit=origin.relative(a.dir(),a.pitch());
        var word=origin.relative(b.dir(),b.pitch());
        var grid=new RomGrid(origin,bit,word,a.size(),b.size(),false,false);
        if (!a.regular() || !b.regular()) {
            if (width!=a.size() || capacity!=b.size()) throw failure();
            grid=Objects.requireNonNull(grid.withBanks(List.<RomGrid.Bank>of(new RomGrid.Bank(origin,bit,word,b.size(),a.offsets(),b.offsets()))));
        }
        char[] inputs=new char[grid.size()];
        BlockState filler=null;
        int delay=0;
        for (int i=0;i<inputs.length;i++) {
            var p=grid.at(i/grid.width(),i%grid.width());
            if (!slot(p,flow) || slot(p,Objects.requireNonNull(flow.getClockWise()))) throw failure();
            var state=Objects.requireNonNull(read(p));
            if (!state.is(Blocks.REPEATER)) {
                if (filler!=null && filler!=state) throw failure();
                filler=state;
                continue;
            }
            var facing=state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            int ticks=state.getValue(BlockStateProperties.DELAY);
            if (facing.getAxis()!=flow.getAxis() || delay!=0 && ticks!=delay) throw failure();
            delay=ticks;
            inputs[i]=facing.name().charAt(0);
        }
        if (delay==0) throw failure();
        // Une seule direction par ligne ou colonne. Ne jamais propager un résultat déjà déduit.
        var inferred=inputs.clone();
        for (int i=0;i<inputs.length;i++) if (inputs[i]==0) {
            int w=grid.width();
            char row=consensus(inputs,i/w*w,1,w);
            char column=consensus(inputs,i%w,w,grid.capacity());
            if (row!=0 && column!=0 && row!=column) throw failure();
            inferred[i]=row!=0?row:column;
            if (inferred[i]==0) throw failure();
        }
        return new RomGrid(origin,bit,word,a.size(),b.size(),false,false,null,
                new RomGrid.Wiring(List.of(),List.of(),new String(inferred)),grid.banks());
    }

    private static char consensus(char[] inputs,int start,int stride,int count) {
        char found=0;
        for (int i=0;i<count;i++) {
            char sample=inputs[start+i*stride];
            if (sample==0) continue;
            if (found!=0 && found!=sample) return 0;
            found=sample;
        }
        return found;
    }

    private static int family(@Nullable BlockState state) {
        if (state==null || state.isAir() || !RomMemory.supported(state)) return 0;
        if (state.is(Blocks.REPEATER) || state.is(Blocks.COMPARATOR)
                || state.is(Blocks.REDSTONE_TORCH) || state.is(Blocks.REDSTONE_WALL_TORCH)) return 1;
        if (state.is(Blocks.STONE) || state.is(Blocks.SMOOTH_STONE)) return 2;
        return 3;
    }

    private @Nullable Axis line(@NonNull BlockPos start,@NonNull Direction dir,int type) {
        for (int pitch=1;pitch<=4;pitch++) {
            int before=0,after=0;
            while (before<256 && family(read(start.relative(dir,-(before+1)*pitch)))==type) before++;
            while (after<256 && family(read(start.relative(dir,(after+1)*pitch)))==type) after++;
            if (before+after==0) continue;
            if (before+after>=256) throw new IllegalArgumentException("uncertain");
            return new Axis(dir,pitch,before,before+after+1);
        }
        return null;
    }

    /** Axes réguliers uniquement. L'ordre proposé reste à valider, les trous ne valent jamais zéro. */
    RomGrid rectangle(@NonNull BlockPos start,int width,int capacity) {
        missing=false;
        int type=family(read(start));
        if (type==0) throw failure();
        List<Axis> axes=new ArrayList<>();
        for (var d:List.of(Direction.EAST,Direction.SOUTH,Direction.UP)) {
            var axis=line(start,Objects.requireNonNull(d),type);
            if (axis!=null) axes.add(axis);
        }
        if (axes.size()==1 && (width==1 || capacity==1))
            axes.add(new Axis(axes.getFirst().dir()==Direction.UP?Direction.EAST:Direction.UP,1,0,1));
        if (axes.size()!=2) throw failure();
        var a=axes.getFirst();
        var b=axes.getLast();
        if (a.size()*b.size()>4096) throw new IllegalArgumentException("limit");
        if (a.size()!=width && (b.size()==width || a.size()==capacity && b.size()!=capacity)) {
            var swap=a; a=b; b=swap;
        }
        var origin=a.origin(b.origin(start));
        var grid=new RomGrid(origin,origin.relative(a.dir(),a.pitch()),origin.relative(b.dir(),b.pitch()),
                a.size(),b.size(),false,false);
        var first=read(start);
        BlockState other=null;
        for (int w=0;w<grid.capacity();w++) for (int i=0;i<grid.width();i++) {
            var state=read(grid.at(w,i));
            if (state==null) throw failure();
            if (state==first || state==other) continue;
            if (other!=null || family(state)!=type && !state.isAir()) throw new IllegalArgumentException("uncertain");
            other=state;
        }
        if (other==null && type!=1) throw failure();
        return grid;
    }
}
