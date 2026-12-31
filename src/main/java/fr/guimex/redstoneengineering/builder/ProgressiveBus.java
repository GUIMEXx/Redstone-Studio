package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NonNull;
import java.util.*;

/** Chantier éphémère du serveur intégré. Seul l'état immuable est lu par le client. */
public final class ProgressiveBus {
    public enum Phase { RECOVER, PLAN, READY, RESTORE_READY, RESTORE, BUILD, VERIFY, DONE, STOPPED }
    public enum Action { CHECK, REVIEW_RESTORE, RESTORE, CONFIRM, PAUSE, RESUME, SPEED, CANCEL, CLOSE }
    public record Status(long id,Phase phase,boolean paused,int speed,int checked,int cells,int sections,
                         int completed,int writes,int delay,int power,int ticks,long nanos,long peakNanos,
                         long planningNanos,long planningPeak,int maxWrites,String route,String message) {
        public boolean active() { return phase!=Phase.DONE && phase!=Phase.STOPPED; }
    }

    // 12 entrées d'historique au plus. Les coupes suivent des périodes de 16 cases.
    static final int COLUMNS=32, MAX_LENGTH=12*COLUMNS, CHECKS=128;
    private static final long SLICE_NS=3_000_000L;
    private static ProgressiveBus job;
    private static volatile Status status;
    public static Status status() { return status; }
    static boolean busy() { return job!=null; }
    private static ServerPlayer inspected;

    static void reset() { job=null; status=null; inspected=null; }

    static boolean needsCheck(ServerPlayer player) { return inspected!=player && !busy(); }

    static void discover(ServerPlayer player,long id) {
        if (inspected==player || busy()) return;
        inspected=player;
        try {
            var entry=new BusJournal(player).load();
            if (entry==null) return;
            var r=entry.route().request(player);
            if (!supported(r) || entry.writes()>2*BusPlanner.minimumCells(r.a(),r.b())*r.options().bus().width())
                throw new IllegalArgumentException();
            var resumed=new ProgressiveBus(player,r,id);
            resumed.phase=Phase.RECOVER;
            resumed.writes=entry.writes();
            resumed.speed=entry.speed();
            resumed.saved=entry.writes();
            resumed.publish();
            job=resumed;
        } catch (java.io.IOException | RuntimeException error) {
            status=new Status(id,Phase.STOPPED,false,64,0,0,0,0,0,0,0,0,0,0,0,0,0,"",
                    "Sauvegarde illisible. / Cannot read saved build.");
        }
    }

    static boolean required(Request r) {
        var cfg=r.options().bus();
        return !cfg.audit() && (r.options().progressive() || BusPlanner.minimumCells(r.a(),r.b())*cfg.width()>BusPlanner.MAX_CELLS);
    }

    static boolean supported(Request r) {
        var options=r.options();
        var cfg=options.bus();
        var a=r.a();
        var b=r.b();
        if (!cfg.valid() || cfg.audit() || !cfg.supports() || cfg.split() || cfg.branch()!=null
                || cfg.replace()!=null || cfg.start()!=cfg.end() || r.second()!=null || options.via()!=null
                || cfg.mode()==BusPlanner.Mode.MANUAL || !Pins.EMPTY.equals(options.pins())
                || a.getY()!=b.getY() || (a.getX()==b.getX())==(a.getZ()==b.getZ())
                || BusPlanner.minimumCells(a,b)>MAX_LENGTH) return false;
        var side=BusPlanner.right(a,b);
        return switch(cfg.start()) {
            case RIGHT, UP, DOWN -> true;
            case MATRIX -> false;
            default -> Direction.valueOf(Objects.requireNonNull(cfg.start().name())).getAxis()==side.getAxis();
        };
    }

    static Result start(ServerPlayer player,Request r,long id) {
        if (!supported(r)) return new Result(0,r.tr("Grand bus · prévois une ligne droite horizontale dans le vide, supports activés, mêmes axes, 384 positions maximum.",
                "Large bus · use a straight horizontal line in air, supports enabled, matching axes, up to 384 positions."));
        try {
            if (new BusJournal(player).load()!=null) return new Result(0,r.tr("Un chantier est sauvegardé.","A saved build exists."));
        } catch (java.io.IOException | RuntimeException ex) {
            return new Result(0,r.tr("Sauvegarde illisible.","Cannot read saved build."));
        }
        job=new ProgressiveBus(player,r,id);
        job.publish();
        return new Result(0,r.tr("Vérification du grand bus…","Checking large bus…"));
    }

    public static void control(MinecraftServer server,long id,Action action) {
        if (!server.isSameThread()) throw new IllegalStateException("Server thread required");
        var current=job;
        if (current==null) {
            var last=status;
            if (action==Action.CLOSE && last!=null && last.id==id) { status=null; if (last.writes>0) inspected=null; }
            return;
        }
        if (current.id!=id) return;
        // La politique du monde peut être initialisée après la découverte du fichier.
        if (current.phase==Phase.RECOVER) current.revision=Permissions.revision();
        if (!current.allowed(server)) return;
        switch(action) {
            case CHECK, REVIEW_RESTORE -> {
                if (current.phase!=Phase.RECOVER) return;
                current.restoring=action==Action.REVIEW_RESTORE && current.saved>0;
                current.phase=Phase.PLAN;
            }
            case RESTORE -> {
                if (current.phase!=Phase.RESTORE_READY) return;
                current.phase=Phase.RESTORE;
                current.checked=current.writes/2;
            }
            case PAUSE -> { if (current.phase!=Phase.READY) current.paused=true; }
            case RESUME -> current.paused=false;
            case SPEED -> {
                current.speed=current.speed==128?16:current.speed*2;
                if (current.saved>=0 && !current.journal.save(current.request,current.writes,current.speed))
                    current.stop(current.request.tr("Écriture impossible.","Cannot save."));
            }
            case CANCEL -> {
                if (current.saved>=0 && !current.journal.clear()) return;
                current.stop(current.request.tr("Annulé","Cancelled"));
            }
            case CONFIRM -> {
                if (current.phase==Phase.READY && !current.paused) {
                    if (!current.journal.save(current.request,current.writes,current.speed)) {
                        current.stop(current.request.tr("Écriture impossible.","Cannot save."));
                        break;
                    }
                    current.saved=current.writes;
                    current.phase=Phase.BUILD;
                    current.checked=current.writes/2;
                    if (current.checked==current.cells) { current.phase=Phase.VERIFY; current.checked=0; }
                }
            }
            case CLOSE -> { return; }
        }
        current.publish();
    }

    static void tick(MinecraftServer server) {
        var current=job;
        if (current==null) return;
        if (current.phase==Phase.RECOVER) return;
        if (!current.allowed(server)) {
            current.stop(current.request.tr("Autorisation modifiée","Permission changed"));
        } else if (current.paused || current.phase==Phase.READY || current.phase==Phase.RESTORE_READY) return;
        else current.step();
        current.publish();
    }

    private final ServerPlayer player;
    private final Request request;
    private final BusPlanner.Config config;
    private final long id;
    private long revision;
    private final String route;
    private final BusJournal journal;
    private int saved=-1;
    private boolean restoring;
    private final int length,width,cells,sections;
    private final Direction side,forward;
    private final Map<BlockPos,BlockState> placed=new HashMap<>();
    private Map<BlockPos,BlockState> guard=new HashMap<>();
    private final List<Edit> batch=new ArrayList<>();
    private BusPlanner.Line pattern;
    private Phase phase=Phase.PLAN;
    private boolean paused,memoryOnly;
    private String message="";
    private int speed=64,checked,completed,writes,ticks,maxWrites;
    private long nanos,peak,planning,planningPeak;

    private ProgressiveBus(ServerPlayer player,Request r,long id) {
        this.player=player;
        request=r;
        journal=new BusJournal(player);
        config=r.options().bus();
        this.id=id;
        revision=Permissions.revision();
        length=(int)BusPlanner.minimumCells(r.a(),r.b());
        width=config.width();
        cells=width*length;
        sections=(length+COLUMNS-1)/COLUMNS;
        route=width+" bits · A "+r.a().toShortString()+" → B "+r.b().toShortString()+" · "+(2*cells)+r.tr(" blocs"," blocks");
        side=BusPlanner.right(r.a(),r.b());
        forward=side.getCounterClockWise();
    }

    private boolean allowed(MinecraftServer server) {
        return revision==Permissions.revision() && Permissions.allowed(Right.MEASURE)
                && Permissions.allowed(Right.BULK) && BuilderServer.eligible(server,player,request);
    }

    private void publish() {
        status=new Status(id,phase,paused,speed,checked,cells,sections,completed,writes,
                pattern==null?0:pattern.ticks(),pattern==null?0:pattern.outputPower(15),
                ticks,nanos,peak,planning,planningPeak,maxWrites,route,message+(memoryOnly?
                request.tr(" · sauvegarde en mémoire seulement"," · in-memory backup only"):""));
    }

    // Un seul profil électrique pour des lignes parallèles identiques dans le vide.
    // Les indices restent absolus, y compris au passage d'une section à la suivante.
    private boolean timing() {
        var path=new ArrayList<BlockPos>(length);
        for (int i=0;i<length;i++) path.add(request.a().relative(Objects.requireNonNull(forward),i));
        pattern=new BusPlanner.Line(0,path,new TreeMap<>());
        var empty=new BusPlanner.Space() {
            public boolean clear(BlockPos p) { return true; }
            public int cost(BlockPos p,int bit) { return 1; }
        };
        return new BusPlanner(config,empty,false).finish(List.of(pattern),false).valid();
    }

    private void step() {
        long start=System.nanoTime();
        boolean plan=phase==Phase.PLAN;
        int before=writes;
        if (pattern==null && !timing()) stop(request.tr("Puissance inaccessible","Output power unreachable"));
        for(int i=0;job==this && i<CHECKS && Math.abs(writes-before)<speed && System.nanoTime()-start<SLICE_NS;i++) {
            if (phase==Phase.RESTORE) {
                if (!removeLast()) break;
                continue;
            }
            if (plan && saved>0 && placed.size()<saved) {
                if (!recoverPair(placed.size()/2)) break;
                continue;
            }
            int column=checked/width;
            int bit=checked%width;
            var p=BusPlanner.port(request.a(),config.start(),bit,config,side).relative(Objects.requireNonNull(forward),column);
            var issue=check(p);
            if (issue!=null) {
                stop(request.tr("Obstacle, modification ou zone inaccessible · ","Obstacle, change or unavailable area · ")+issue.toShortString());
                break;
            }
            if (phase==Phase.BUILD && !place(p,bit,column)) {
                stop(request.tr("Pose refusée · ","Placement refused · ")+p.toShortString());
                break;
            }
            checked++;
            if (phase==Phase.BUILD && (checked==cells || checked%(COLUMNS*width)==0)) {
                remember();
                completed++;
                if (checked==cells) { phase=Phase.VERIFY; checked=0; }
                break;
            }
            if (checked==(restoring?saved/2:cells)) {
                if (plan) {
                    completed=(writes/2)/(COLUMNS*width);
                    phase=restoring?Phase.RESTORE_READY:Phase.READY;
                } else complete();
                break;
            }
        }
        if (job==this && before!=writes) {
            if (journal.save(request,writes,speed)) saved=writes;
            else stop(request.tr("Sauvegarde impossible.","Cannot save progress."));
        }
        long elapsed=System.nanoTime()-start;
        ticks++;
        nanos+=elapsed;
        peak=Math.max(peak,elapsed);
        if (plan) { planning+=elapsed; planningPeak=Math.max(planningPeak,elapsed); }
        maxWrites=Math.max(maxWrites,Math.abs(writes-before));
    }

    private void complete() {
        if (!journal.clear()) message=request.tr("Sauvegarde conservée.","Saved build retained.");
        phase=Phase.DONE;
        job=null;
    }

    private @NonNull BlockPos position(int index) {
        return BusPlanner.port(request.a(),config.start(),index%width,config,side)
                .relative(Objects.requireNonNull(forward),index/width);
    }

    private boolean recoverPair(int index) {
        var p=position(index);
        var base=BusWorld.block(config.finish(index%width));
        if (BusWorld.available(player,p) && player.level().getBlockState(p.below())==base) {
            var state=player.level().getBlockState(p);
            int i=index/width;
            if (pattern.delays().containsKey(i)?state==BusWorld.relay(pattern,i):
                    state.is(Blocks.REDSTONE_WIRE) && state.getValue(net.minecraft.world.level.block.RedstoneWireBlock.POWER)==0) {
                placed.put(p.below(),base);
                placed.put(p,state);
                return true;
            }
        }
        stop(request.tr("Vérifie le bloc ou charge la zone · ","Check block or load area · ")+p.toShortString());
        return false;
    }

    private boolean removeLast() {
        var pos=position(checked-1);
        var problem=check(pos);
        if (problem!=null || !remove(pos) || !remove(pos.below())) {
            stop(request.tr("Restauration interrompue · ","Restore stopped · ")+(problem==null?pos:problem).toShortString());
            return false;
        }
        if (--checked==0) { complete(); return false; }
        if (checked>=width) {
            var prev=position(checked-width);
            placed.replace(prev,player.level().getBlockState(prev));
        }
        return true;
    }

    private boolean remove(@NonNull BlockPos pos) {
        var edit=new Edit(pos,Objects.requireNonNull(placed.get(pos)),Blocks.AIR.defaultBlockState(),
                player.level().getBlockState(pos.below()),false);
        if (!BuilderServer.write(player,edit,List.of(),false,true)) return false;
        placed.remove(pos);
        writes--;
        return true;
    }

    // Le gabarit d'air est vérifié lors du calcul, juste avant chaque paire et en fin de pose.
    private BlockPos check(@NonNull BlockPos p) {
        var avoid=request.options().avoid();
        if (!BusWorld.available(player,p) || request.options().blocked().contains(p)
                || avoid!=null && (avoid.contains(p) || avoid.contains(p.below()))) return p;
        for(int dy=-2;dy<=1;dy++) {
            var q=p.above(dy);
            if (!matches(q)) return q;
            for(var d:Direction.Plane.HORIZONTAL) {
                var n=q.relative(Objects.requireNonNull(d));
                if (!matches(n)) return n;
            }
        }
        return null;
    }

    private boolean matches(@NonNull BlockPos pos) {
        var expected=placed.getOrDefault(pos,Blocks.AIR.defaultBlockState());
        if (player.level().getBlockState(pos)!=expected) return false;
        if (phase==Phase.BUILD) guard.putIfAbsent(pos,expected);
        return true;
    }

    private boolean place(@NonNull BlockPos p,int bit,int column) {
        if (!put(p.below(),BusWorld.block(config.finish(bit)))) return false;
        var state=pattern.delays().containsKey(column)?BusWorld.relay(pattern,column):Blocks.REDSTONE_WIRE.defaultBlockState();
        if (!put(p,Objects.requireNonNull(state))) return false;
        // La poudre précédente vient éventuellement de changer de forme.
        if (column>0) {
            var previous=p.relative(forward.getOpposite());
            var now=player.level().getBlockState(previous);
            placed.put(previous,now);
            guard.replace(previous,now);
        }
        return true;
    }

    private boolean put(@NonNull BlockPos pos,@NonNull BlockState state) {
        var level=player.level();
        var edit=new Edit(pos,Blocks.AIR.defaultBlockState(),state,level.getBlockState(pos.below()),false);
        if (!BuilderServer.write(player,edit,List.of(),false,true)) return false;
        batch.add(edit);
        placed.put(pos,level.getBlockState(pos));
        writes++;
        return true;
    }

    private void remember() {
        if (batch.isEmpty()) return;
        var reverse=new ArrayList<Edit>(batch.size());
        for(var e:batch) {
            guard.remove(e.pos());
            reverse.add(new Edit(e.pos(),Objects.requireNonNull(placed.get(e.pos())),e.before(),
                    Objects.requireNonNull(placed.getOrDefault(e.pos().below(),e.support())),false));
        }
        if (!BuilderServer.rememberSection(batch,reverse,guard)) memoryOnly=true;
        batch.clear();
        guard=new HashMap<>();
    }

    private void stop(String reason) {
        remember();
        phase=Phase.STOPPED;
        message=reason+(writes==0?"":request.tr(" · pose arrêtée, Annuler par section"," · stopped, Undo by section"));
        job=null;
    }
}
