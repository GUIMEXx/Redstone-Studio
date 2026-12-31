package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NonNull;

/** Seuls les blocs créés dans l'air appartiennent au bus. Les supports vanilla restent en place. */
public final class BusLibrary {
    public record Selection(long id,BlockPos a,BlockPos b,Options options) {}
    record Group(int state,String name,List<Long> positions) {}
    record Saved(BusJournal.Route route,List<Group> groups) {}
    record Delta(Saved before,Saved after) {
        Delta inverse() { return new Delta(after,before); }
    }
    record Proposal(List<Edit> edits,Map<BlockPos,BlockState> guard,Delta delta,String report) {}
    private static volatile Selection selection;
    private static Saved selected;
    public static Selection selection() { return selection; }
    static void reset() { selection=null; selected=null; }

    private static Path file(ServerPlayer player,BlockPos a) {
        return BusJournal.path(player,"route-"+a.asLong());
    }

    private static Saved pack(Request r,Map<BlockPos,BlockState> states) {
        var groups=new LinkedHashMap<BlockState,List<Long>>();
        states.forEach((p,state)->groups.computeIfAbsent(state,_ -> new ArrayList<>()).add(p.asLong()));
        return grouped(r,groups);
    }

    private static Saved grouped(Request r,Map<BlockState,List<Long>> groups) {
        var list=new ArrayList<Group>();
        groups.forEach((state,positions)->list.add(new Group(Block.getId(state),state.toString(),positions)));
        var o=r.options();
        var route=new BusJournal.Route(r.a(),r.b(),new Options(o.lane(),o.priority(),o.via(),o.avoid(),o.bus(),o.blocked(),o.pins()),r.french());
        return new Saved(route,list);
    }

    private static Map<BlockPos,BlockState> unpack(Saved saved) {
        var result=new LinkedHashMap<BlockPos,BlockState>();
        for(var group:saved.groups) {
            var state=Block.stateById(group.state);
            if (state.isAir() || !state.toString().equals(group.name)) throw new IllegalArgumentException();
            for(long key:group.positions) if (result.put(BlockPos.of(key),state)!=null || result.size()>2*BusPlanner.MAX_CELLS)
                throw new IllegalArgumentException();
        }
        if (result.isEmpty()) throw new IllegalArgumentException();
        for(var e:result.entrySet()) {
            var state=e.getValue();
            if (wire(state)) continue;
            var above=result.get(e.getKey().above());
            if (above==null || !wire(above)) throw new IllegalArgumentException();
            boolean material=false;
            for(var color:net.minecraft.world.item.DyeColor.values())
                if (state.is(Blocks.WOOL.pick(color)) || state.is(Blocks.CONCRETE.pick(color))
                        || state.is(Blocks.DYED_TERRACOTTA.pick(color)) || state.is(Blocks.STAINED_GLASS.pick(color))) { material=true; break; }
            if (!material) throw new IllegalArgumentException();
        }
        return result;
    }

    // Same ownership and last-write rules as creation(), with a resumable grouping pass.
    static final class Creation {
        private Map<BlockPos,BlockState> states;
        private Iterator<Map.Entry<BlockPos,BlockState>> pending;
        private final Map<BlockState,List<Long>> groups=new LinkedHashMap<>();
        Creation(Request r) {
            if (r.second()==null && !r.options().bus().split() && r.options().pins().equals(Pins.EMPTY))
                states=new LinkedHashMap<>();
        }
        void add(Edit e) {
            if (states==null) return;
            if (e.before().is(Blocks.AIR)) states.put(e.pos(),e.after());
            else states=null;
        }
        Delta finish(Request r,Slices slice) {
            if (states==null) return null;
            if (pending==null) pending=states.entrySet().iterator();
            while (pending.hasNext()) {
                slice.checkpoint(slice.bit());
                var entry=pending.next();
                groups.computeIfAbsent(entry.getValue(),_->new ArrayList<>()).add(entry.getKey().asLong());
            }
            return new Delta(null,grouped(r,groups));
        }
    }

    static Delta creation(Request r,List<Edit> edits) {
        if (r.second()!=null || r.options().bus().split() || !r.options().pins().equals(Pins.EMPTY)) return null;
        var states=new LinkedHashMap<BlockPos,BlockState>();
        for(var e:edits) {
            if (!e.before().is(Blocks.AIR)) return null;
            states.put(e.pos(),e.after());
        }
        return new Delta(null,pack(r,states));
    }

    // Les états réels ont été regroupés au fil du contrôle final sur le serveur.
    // Le travail asynchrone ne reçoit que le chemin et la fiche figée.
    static java.util.concurrent.CompletableFuture<Boolean> recordConfirmed(ServerPlayer player,Delta delta,
            Map<BlockState,List<Long>> groups) {
        reset();
        var target=file(player,delta.after.route.a());
        var packed=new ArrayList<Group>();
        groups.forEach((state,positions)->packed.add(new Group(Block.getId(state),state.toString(),positions)));
        var saved=new Saved(delta.after.route,packed);
        return java.util.concurrent.CompletableFuture.supplyAsync(()->{
            try {
                BusJournal.atomic(target,BusJournal.encode(saved));
                return true;
            } catch (IOException | RuntimeException error) { return false; }
        });
    }

    static boolean record(ServerPlayer player,Delta delta) {
        if (delta==null) return true;
        reset();
        try {
            var before=delta.before;
            var after=delta.after;
            if (after!=null) {
                var cells=unpack(after);
                cells.replaceAll((p,_)->player.level().getBlockState(Objects.requireNonNull(p)));
                var actual=pack(after.route.request(player),cells);
                BusJournal.atomic(file(player,after.route.a()),BusJournal.encode(actual));
            }
            if (before!=null && (after==null || !Objects.equals(after.route.a(),before.route.a())))
                Files.deleteIfExists(file(player,before.route.a()));
            return true;
        } catch (IOException | RuntimeException error) { return false; }
    }

    private static boolean wire(BlockState s) { return s.is(Blocks.REDSTONE_WIRE) || s.is(Blocks.REPEATER); }

    private static boolean safe(ServerPlayer player,Map<BlockPos,BlockState> cells,Map<BlockPos,BlockState> guard) {
        var level=player.level();
        for(var e:cells.entrySet()) {
            var p=Objects.requireNonNull(e.getKey());
            if (!BusWorld.available(player,p) || level.getBlockState(p)!=e.getValue()) return false;
            if (e.getValue().is(Blocks.REDSTONE_WIRE) && e.getValue().getValue(RedstoneWireBlock.POWER)>0
                    || e.getValue().is(Blocks.REPEATER) && (e.getValue().getValue(RepeaterBlock.POWERED)
                    || e.getValue().getValue(RepeaterBlock.LOCKED))) return false;
            for(var side:Direction.values()) for(int y=-1;y<=1;y++) {
                var n=p.relative(side).above(y);
                if (cells.containsKey(n)) continue;
                var state=level.getBlockState(n);
                guard.put(n,state);
                if (state.isAir()) continue;
                // Un support préexistant est conservé. Un raccord inconnu interdit le retrait.
                if (state.hasBlockEntity() || state.isSignalSource() || wire(state) || !state.isSolidRender()
                        || state.getBlock() instanceof FallingBlock || state.is(Blocks.TNT) || state.is(Blocks.OBSERVER)
                        || state.is(Blocks.PISTON) || state.is(Blocks.STICKY_PISTON) || state.is(Blocks.REDSTONE_LAMP)) return false;
            }
        }
        return true;
    }

    // Repère A seul. Une direction de départ unique et une rangée régulière sont nécessaires.
    private static Request infer(ServerPlayer player,Request r) {
        var a=r.a();
        if (!BusWorld.available(player,a)) return null;
        var level=player.level();
        Direction forward=null;
        for(var d:Direction.Plane.HORIZONTAL) {
            if (!wire(level.getBlockState(a.relative(Objects.requireNonNull(d))))) continue;
            if (forward!=null) return null;
            forward=d;
        }
        if (forward==null) return null;
        var rows=BusRows.scan(a,BusPlanner.MAX_BITS,p->BusWorld.available(player,p)?
                level.getBlockState(Objects.requireNonNull(p)):null);
        if (rows.size()>1) return null;
        int n=rows.isEmpty()?1:rows.getFirst().ports().size();
        int pitch=rows.isEmpty()?2:rows.getFirst().pitch();
        var axis=rows.isEmpty()?Layout.RIGHT:Layout.valueOf(Objects.requireNonNull(rows.getFirst().axis().name()));
        var b=a;
        for(int i=1;i<=BusPlanner.MAX_CELLS/n;i++) {
            var next=b.relative(forward);
            if (!BusWorld.available(player,next)) return null;
            if (!wire(level.getBlockState(next))) break;
            b=next;
        }
        var original=r.options().bus();
        var cfg=new Config(n,32,axis,axis,pitch,2,Mode.AUTO,true,true,true,original.base(),Map.of(),null,null,false);
        return new BusJournal.Route(a,b,new Options(0,0,null,null,cfg),r.french()).request(player);
    }

    static Result inspect(ServerPlayer player,Request r,long id) {
        reset();
        var path=file(player,r.a());
        var hints=new ArrayList<@NonNull Ghost>();
        var unknown=new Result(0,r.tr("Bus inconnu. Vérifie A, B, le pas et la largeur.","Unknown bus. Check A, B, spacing and width."));
        try {
            boolean known=Files.exists(path);
            Saved saved;
            if (known) {
                if (Files.isSymbolicLink(path) || Files.size(path)>1048576) return unknown;
                saved=BusJournal.decode(Files.readString(path),Saved.class);
                if (!Objects.equals(saved.route.a(),r.a()) || !saved.route.options().bus().valid()) return unknown;
            } else {
                if (Objects.equals(r.a(),r.b())) {
                    var guessed=infer(player,r);
                    if (guessed==null) return unknown;
                    r=guessed;
                }
                var cfg=r.options().bus();
                var side=BusPlanner.right(r.a(),r.b());
                var forward=side.getCounterClockWise();
                long length=BusPlanner.minimumCells(r.a(),r.b());
                if (length<2 || length*cfg.width()>BusPlanner.MAX_CELLS || cfg.start()!=cfg.end() || cfg.split()
                        || cfg.branch()!=null || !Objects.equals(r.a().relative(forward,(int)length-1),r.b())) return unknown;
                var found=new LinkedHashMap<BlockPos,BlockState>();
                for(int bit=0;bit<cfg.width();bit++) {
                    var start=BusPlanner.port(r.a(),cfg.start(),bit,cfg,side);
                    for(int i=0;i<length;i++) {
                        var p=start.relative(forward,i);
                        if (!BusWorld.available(player,p)) return unknown;
                        var state=player.level().getBlockState(p);
                        if (!wire(state) || found.put(p,state)!=null || state.is(Blocks.REPEATER)
                                && state.getValue(RepeaterBlock.FACING)!=forward.getOpposite()) return unknown;
                    }
                }
                saved=pack(r,found);
            }
            var cells=unpack(saved);
            boolean valid=safe(player,cells,new HashMap<>());
            for(var e:cells.entrySet()) if (wire(e.getValue()))
                hints.add(new Ghost(Objects.requireNonNull(e.getKey()),false,true,null,valid?0xff53ec87:0xffff9450));
            if (!valid) return new Result(0,r.tr("Bloc modifié ou branche inconnue. Retrait bloqué.",
                    "Changed block or unknown branch. Removal blocked."),"",List.copyOf(hints));
            selected=saved;
            selection=new Selection(id,saved.route.a(),saved.route.b(),saved.route.options());
            return new Result(0,(known?r.tr("Bus enregistré","Saved bus"):r.tr("Lignes détectées · supports conservés","Detected lines · supports kept"))
                    +" · "+selection.options.bus().width()+" bits · A "+selection.a.toShortString()+" → B "+selection.b.toShortString(),
                    "",List.copyOf(hints));
        } catch (IOException | RuntimeException error) { return unknown; }
    }

    private static Proposal fail(String message) { return new Proposal(List.of(),Map.of(),null,message); }

    static Proposal edit(ServerPlayer player,Request r) {
        var o=r.options();
        var cfg=o.bus();
        var old=selected;
        var pick=selection;
        String conflict=r.tr("Le circuit a changé. Sélectionne-le à nouveau.","Circuit changed. Select it again.");
        if (old==null || pick==null || Math.abs(o.edit())!=pick.id || cfg.audit() || cfg.split()
                || !o.pins().equals(Pins.EMPTY) || r.second()!=null) return fail(conflict);
        var existing=unpack(old);
        var guard=new HashMap<BlockPos,BlockState>();
        if (!safe(player,existing,guard)) return fail(conflict);
        var level=player.level();
        var next=new LinkedHashMap<BlockPos,BlockState>();
        boolean delete=o.edit()<0;
        if (!delete) {
            var empty=new Space() {
                public boolean clear(BlockPos p) {
                    return BusWorld.available(player,p) && (existing.containsKey(p) || level.getBlockState(Objects.requireNonNull(p)).is(Blocks.AIR));
                }
                public int cost(BlockPos p,int bit) {
                    if (!clear(p) || o.blocked().contains(p) || o.avoid()!=null && (o.avoid().contains(p) || o.avoid().contains(p.below()))) return -1;
                    if (clear(p.below())) return cfg.supports()?1:-1;
                    var base=level.getBlockState(p.below());
                    return base.isSolidRender() && !base.hasBlockEntity() && !base.isSignalSource()?0:-1;
                }
            };
            var plan=new BusPlanner(cfg,empty,o.priority()==2).plan(r.a(),r.b(),o.via());
            if (!plan.valid()) return fail(plan.reason().equals("budget")?r.tr("Calcul limité.","Search limit reached."):
                    r.tr("Trajet indisponible. Vérifie le bit ","Cannot route. Check bit ")+plan.failed());
            for(var line:plan.lines()) for(int i=0;i<line.path().size();i++) {
                var p=Objects.requireNonNull(line.path().get(i));
                if (empty.cost(p,line.bit())<0) return fail(conflict);
                var finish=cfg.finish(line.bit());
                if (empty.clear(p.below())) next.put(p.below(),line.needsGlass(i)?
                        Blocks.STAINED_GLASS.pick(finish.color()).defaultBlockState():BusWorld.block(finish));
                next.put(p,line.delays().containsKey(i)?BusWorld.relay(line,i):Blocks.REDSTONE_WIRE.defaultBlockState());
            }
        }
        var all=new LinkedHashMap<>(existing);
        for(var p:next.keySet()) all.putIfAbsent(p,Blocks.AIR.defaultBlockState());
        // Une ancienne case de signal ne doit pas recevoir un support, ni l'inverse.
        for(var e:next.entrySet()) {
            if (!wire(e.getValue())) continue;
            var p=e.getKey();
            var support=next.getOrDefault(p.below(),level.getBlockState(p.below()));
            if (wire(support) || support.isAir()) return fail(conflict);
        }
        if (!safe(player,all,guard)) return fail(conflict);
        var remove=new ArrayList<Edit>();
        var bases=new ArrayList<Edit>();
        var signals=new ArrayList<Edit>();
        var drop=new ArrayList<Edit>();
        for(var e:all.entrySet()) {
            var p=Objects.requireNonNull(e.getKey());
            var before=e.getValue();
            var after=Objects.requireNonNull(next.getOrDefault(p,Blocks.AIR.defaultBlockState()));
            if (before==after || before.is(Blocks.REDSTONE_WIRE) && after.is(Blocks.REDSTONE_WIRE)) {
                guard.put(p,before);
                continue;
            }
            if (!before.isAir() && !after.isAir() && wire(before)!=wire(after)) return fail(conflict);
            var edit=new Edit(p,Objects.requireNonNull(before),after,level.getBlockState(p.below()),false);
            (after.isAir()?(wire(before)?remove:drop):(wire(after)?signals:bases)).add(edit);
            guard.remove(p);
        }
        remove.addAll(drop);
        remove.addAll(bases);
        remove.addAll(signals);
        if (remove.isEmpty()) return fail(r.tr("Aucun changement.","No changes."));
        if (remove.size()>2*BusPlanner.MAX_CELLS) return fail(r.tr("Trop de blocs à modifier.","Too many changes."));
        return new Proposal(List.copyOf(remove),Collections.unmodifiableMap(guard),new Delta(old,delete?null:pack(r,next)),
                delete?r.tr("Retirer le bus · ","Remove bus · "):r.tr("Modifier le bus · ","Edit bus · "));
    }
}
