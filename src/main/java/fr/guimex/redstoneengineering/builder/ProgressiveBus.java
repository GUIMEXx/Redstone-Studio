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
                         long planningNanos,long planningPeak,int maxWrites,long workerNanos,long workerPeak,String route,String message) {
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
            if (!canPlan(r) || entry.writes()>2*SectionRoute.LIMIT || entry.obstacles()!=null && entry.obstacles().size()>8)
                throw new IllegalArgumentException();
            var resumed=new ProgressiveBus(player,r,id);
            if (entry.obstacles()!=null) resumed.obstacles.addAll(entry.obstacles());
            resumed.signature=entry.signature();
            if (resumed.signature!=0) resumed.search=new SectionRoute(r.a(),r.b(),r.options(),resumed.obstacles);
            resumed.journal.geometry(resumed.obstacles,resumed.signature);
            if (resumed.search==null && entry.writes()>2*resumed.cells) throw new IllegalArgumentException();
            resumed.phase=Phase.RECOVER;
            resumed.writes=entry.writes();
            resumed.speed=entry.speed();
            resumed.saved=entry.writes();
            resumed.publish();
            job=resumed;
        } catch (java.io.IOException | RuntimeException error) {
            status=new Status(id,Phase.STOPPED,false,64,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,"",
                    "Sauvegarde illisible. / Cannot read saved build.");
        }
    }

    static boolean required(Request r) {
        var cfg=r.options().bus();
        var via=r.options().via();
        long length=via==null?BusPlanner.minimumCells(r.a(),r.b()):
                BusPlanner.minimumCells(r.a(),via)+BusPlanner.minimumCells(via,r.b())-1;
        long cells=length*cfg.width();
        if (cfg.branch()!=null) cells+=BusPlanner.minimumCells(r.a(),cfg.branch())*
                (cfg.copy().bits().isEmpty()?cfg.width():cfg.copy().bits().size());
        return !cfg.audit() && !cfg.split() && (r.options().progressive() || cells>BusPlanner.MAX_CELLS);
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

    static boolean canPlan(Request r) {
        var o=r.options();
        var c=o.bus();
        if (!c.valid() || c.audit() || c.split() || !c.supports() || c.replace()!=null || r.second()!=null
                || Objects.equals(r.a(),r.b()) || c.mode()==BusPlanner.Mode.MANUAL && o.via()==null
                || !o.pins().equals(Pins.EMPTY) && (o.via()!=null || c.branch()!=null)
                || o.pins().a().size()>c.width() || o.pins().b().size()>c.width()) return false;
        for(var entry:o.pins().a().entrySet()) if (entry.getKey()<0 || entry.getKey()>=c.width()
                || BusPlanner.minimumCells(r.a(),entry.getValue())>512) return false;
        for(var entry:o.pins().b().entrySet()) if (entry.getKey()<0 || entry.getKey()>=c.width()
                || BusPlanner.minimumCells(r.b(),entry.getValue())>512) return false;
        long minimum=BusPlanner.minimumCells(r.a(),r.b());
        return minimum<=1024 && minimum*c.width()<=SectionRoute.LIMIT &&
                (o.via()==null || BusPlanner.minimumCells(r.a(),o.via())<=1024 && BusPlanner.minimumCells(o.via(),r.b())<=1024)
                && (c.branch()==null || BusPlanner.minimumCells(r.a(),c.branch())<=1024);
    }

    static Result start(ServerPlayer player,Request r,long id) {
        if (!canPlan(r)) return new Result(0,r.tr("Vérifie les supports, les ports et la longueur du trajet.",
                "Check supports, ports and route length."));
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
    private String route;
    private SectionRoute search;
    private SectionRoute.Shape shape;
    private long signature;
    private int span;
    private final List<BlockPos> obstacles=new ArrayList<>();
    private final BusJournal journal;
    private int saved=-1;
    private boolean restoring;
    private final int length,width;
    private int cells,sections;
    private final Direction side,forward;
    private final Map<BlockPos,BlockState> placed=new HashMap<>();
    private Map<BlockPos,BlockState> guard=new HashMap<>();
    private final List<Edit> batch=new ArrayList<>();
    private BusPlanner.Line pattern;
    private Phase phase=Phase.PLAN;
    private boolean paused,memoryOnly;
    private String message="";
    private int speed=64,checked,completed,writes,ticks,maxWrites;
    private long nanos,peak,planning,planningPeak,workerNanos,workerPeak;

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
        span=COLUMNS*width;
        if (!supported(r)) search=new SectionRoute(r.a(),r.b(),r.options(),obstacles);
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
                shape!=null?shape.delay():pattern==null?0:pattern.ticks(),shape!=null?shape.power():pattern==null?0:pattern.outputPower(15),
                ticks,nanos,peak,planning,planningPeak,maxWrites,workerNanos,workerPeak,route,message+(memoryOnly?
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
        if (search!=null && shape==null) {
            var result=search.poll();
            if (result==null) { measure(start,plan,before); return; }
            workerNanos+=search.nanos();
            workerPeak=Math.max(workerPeak,search.peak());
            search=null;
            if (!result.error().isEmpty() || saved>=0 && (saved>2*result.cells().size() || signature!=result.signature())) {
                stop(result.error().equals("budget")?request.tr("Limite de calcul atteinte.","Search limit reached."):
                        result.error().equals("capacity")?request.tr("Le trajet dépasse la capacité des sections.",
                                "Route exceeds section capacity."):
                        result.error().startsWith("structure")?request.tr("Structure impossible ici. Essaie Automatique.",
                                "This structure does not fit here. Try Auto."):
                        request.tr("Trajet non vérifié. Essaie un autre passage.","Route not verified. Try another waypoint."));
                measure(start,plan,before);
                return;
            }
            shape=result;
            signature=result.signature();
            journal.geometry(obstacles,signature);
            cells=shape.cells().size();
            span=Math.max(COLUMNS*width,((cells+191)/192)*16);
            sections=(cells+span-1)/span;
            route=width+" bits · A "+request.a().toShortString()+" → B "+request.b().toShortString()+" · "+2*cells+request.tr(" blocs"," blocks");
        }
        if (shape==null && pattern==null && !timing()) stop(request.tr("Puissance inaccessible","Output power unreachable"));
        for(int i=0;job==this && i<CHECKS && Math.abs(writes-before)<speed && System.nanoTime()-start<SLICE_NS;i++) {
            if (phase==Phase.RESTORE) {
                if (!removeLast()) break;
                continue;
            }
            if (plan && saved>0 && placed.size()<saved) {
                if (!recoverPair(placed.size()/2)) break;
                continue;
            }
            var p=position(checked);
            var issue=check(p);
            if (issue!=null) {
                if (plan && saved<0 && obstacles.size()<8 && BusWorld.available(player,issue) && !obstacles.contains(issue)) {
                    obstacles.add(issue);
                    search=new SectionRoute(request.a(),request.b(),request.options(),obstacles);
                    shape=null;
                    checked=0;
                    message=request.tr("Détour · ","Detour · ")+issue.toShortString();
                    break;
                }
                stop(request.tr("Obstacle, modification ou zone inaccessible · ","Obstacle, change or unavailable area · ")+issue.toShortString());
                break;
            }
            if (phase==Phase.BUILD && !place(p)) {
                stop(request.tr("Pose refusée · ","Placement refused · ")+p.toShortString());
                break;
            }
            checked++;
            if (phase==Phase.BUILD && (checked==cells || checked%span==0)) {
                remember();
                completed++;
                if (checked==cells) { phase=Phase.VERIFY; checked=0; }
                break;
            }
            if (checked==(restoring?saved/2:cells)) {
                if (plan) {
                    completed=(writes/2)/span;
                    phase=restoring?Phase.RESTORE_READY:Phase.READY;
                } else complete();
                break;
            }
        }
        if (job==this && before!=writes) {
            if (journal.save(request,writes,speed)) saved=writes;
            else stop(request.tr("Sauvegarde impossible.","Cannot save progress."));
        }
        measure(start,plan,before);
    }

    private void measure(long start,boolean plan,int before) {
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
        if (shape!=null) return Objects.requireNonNull(shape.cells().get(index).pos());
        return BusPlanner.port(request.a(),config.start(),index%width,config,side)
                .relative(Objects.requireNonNull(forward),index/width);
    }

    private boolean recoverPair(int index) {
        var p=position(index);
        var base=support(index);
        if (BusWorld.available(player,p) && player.level().getBlockState(p.below())==base) {
            var state=player.level().getBlockState(p);
            var expected=signal(index);
            if (expected.is(Blocks.REPEATER)?state==expected:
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
        refreshDust(pos);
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

    private @NonNull BlockState support(int index) {
        if (shape==null) return BusWorld.block(config.finish(index%width));
        var cell=shape.cells().get(index);
        var finish=config.finish(cell.bit());
        return cell.line().needsGlass(cell.index())?Blocks.STAINED_GLASS.pick(finish.color()).defaultBlockState():BusWorld.block(finish);
    }

    private @NonNull BlockState signal(int index) {
        var line=shape==null?pattern:shape.cells().get(index).line();
        int i=shape==null?index/width:shape.cells().get(index).index();
        return line.delays().containsKey(i)?BusWorld.relay(line,i):Blocks.REDSTONE_WIRE.defaultBlockState();
    }

    private boolean place(@NonNull BlockPos p) {
        if (!put(p.below(),support(checked)) || !put(p,signal(checked))) return false;
        refreshDust(p);
        return true;
    }

    private void refreshDust(BlockPos pos) {
        for(var direction:Direction.Plane.HORIZONTAL) for(int y=-1;y<=1;y++) {
            var n=pos.relative(Objects.requireNonNull(direction)).above(y);
            var expected=placed.get(n);
            if (expected==null || !expected.is(Blocks.REDSTONE_WIRE)) continue;
            var now=player.level().getBlockState(n);
            if (!now.is(Blocks.REDSTONE_WIRE) || now.getValue(net.minecraft.world.level.block.RedstoneWireBlock.POWER)!=0) continue;
            placed.put(n,now);
            guard.replace(n,now);
        }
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
