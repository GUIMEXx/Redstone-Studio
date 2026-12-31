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
    public enum Phase { PLAN, READY, BUILD, VERIFY, DONE, STOPPED }
    public enum Action { CONFIRM, PAUSE, RESUME, SPEED, CANCEL, CLOSE }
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
    static void reset() { job=null; status=null; }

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
        job=new ProgressiveBus(player,r,id);
        job.publish();
        return new Result(0,r.tr("Vérification du grand bus…","Checking large bus…"));
    }

    public static void control(MinecraftServer server,long id,Action action) {
        if (!server.isSameThread()) throw new IllegalStateException("Server thread required");
        var current=job;
        if (current==null) {
            var last=status;
            if (action==Action.CLOSE && last!=null && last.id==id) status=null;
            return;
        }
        if (current.id!=id || !current.allowed(server)) return;
        switch(action) {
            case PAUSE -> { if (current.phase!=Phase.READY) current.paused=true; }
            case RESUME -> current.paused=false;
            case SPEED -> current.speed=current.speed==128?16:current.speed*2;
            case CANCEL -> current.stop(current.request.tr("Annulé","Cancelled"));
            case CONFIRM -> {
                if (current.phase==Phase.READY && !current.paused) {
                    current.phase=Phase.BUILD;
                    current.checked=0;
                }
            }
            case CLOSE -> { return; }
        }
        current.publish();
    }

    static void tick(MinecraftServer server) {
        var current=job;
        if (current==null) return;
        if (!current.allowed(server)) {
            current.stop(current.request.tr("Autorisation modifiée","Permission changed"));
        } else if (current.paused || current.phase==Phase.READY) return;
        else current.step();
        current.publish();
    }

    private final ServerPlayer player;
    private final Request request;
    private final BusPlanner.Config config;
    private final long id,revision;
    private final String route;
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
        for(int i=0;job==this && i<CHECKS && writes-before<speed && System.nanoTime()-start<SLICE_NS;i++) {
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
            if (checked==cells) {
                if (plan) phase=Phase.READY;
                else { phase=Phase.DONE; job=null; }
                break;
            }
        }
        long elapsed=System.nanoTime()-start;
        ticks++;
        nanos+=elapsed;
        peak=Math.max(peak,elapsed);
        if (plan) { planning+=elapsed; planningPeak=Math.max(planningPeak,elapsed); }
        maxWrites=Math.max(maxWrites,writes-before);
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
