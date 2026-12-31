package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.phys.shapes.CollisionContext;
import java.util.concurrent.CompletableFuture;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NonNull;
import java.util.*;

/** Chantier éphémère du serveur intégré. Seul l'état immuable est lu par le client. */
public final class ProgressiveBus {
    public enum Phase { RECOVER, PLAN, READY, RESTORE_READY, RESTORE, BUILD, VERIFY, DONE, STOPPED }
    public enum Action { CHECK, REVIEW_RESTORE, RESTORE, CONFIRM, PAUSE, RESUME, SPEED, CANCEL, CLOSE }
    public record Status(long id,Phase phase,boolean paused,int speed,int checked,int cells,int sections,
                         int completed,int writes,int delay,int power,int ticks,long nanos,long peakNanos,
                         long planningNanos,long planningPeak,int maxWrites,long workerNanos,long workerPeak,String route,String message,
                         int totalWrites,int overruns) {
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

    static void reset() {
        if (job!=null) job.pending.join();
        job=null; status=null; inspected=null;
    }

    static boolean needsCheck(ServerPlayer player) { return inspected!=player && !busy(); }

    static void discover(ServerPlayer player,long id) {
        if (inspected==player || busy()) return;
        inspected=player;
        try {
            var entry=new BusJournal(player).load();
            if (entry==null) return;
            var r=entry.route().request(player);
            if (entry.format()==2) {
                var resumed=new ProgressiveBus(player,r,id,true);
                resumed.journal.exact(entry.signature());
                resumed.exact=resumed.new Confirmed(resumed.journal.read(entry.signature()));
                if (entry.writes()>resumed.cells) throw new IllegalArgumentException();
                resumed.phase=Phase.RECOVER;
                resumed.writes=resumed.saved=entry.writes();
                resumed.speed=entry.speed();
                resumed.publish();
                job=resumed;
                return;
            }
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
                    "Sauvegarde illisible. / Cannot read saved build.",0,0);
        }
    }

    static boolean automatic(int edits,int neighbors) {
        return edits>64 || neighbors>CHECKS*4;
    }

    static Result confirmed(ServerPlayer player,Request r,long id,List<Edit> edits,Map<BlockPos,BlockState> guard,BusLibrary.Delta delta) {
        var current=new ProgressiveBus(player,r,id,true);
        try {
            if (current.journal.load()!=null) return new Result(0,r.tr("Un chantier est sauvegardé.","A saved build exists."));
        } catch (java.io.IOException | RuntimeException error) {
            return new Result(0,r.tr("Sauvegarde illisible.","Cannot read saved build."));
        }
        current.exact=current.new Confirmed(edits,guard,delta);
        job=current;
        current.publish();
        return new Result(0,r.tr("Vérification avant construction…","Checking before building…"));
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
        if (current.id!=id || current.pendingStop!=null) return;
        // La politique du monde peut être initialisée après la découverte du fichier.
        if (current.phase==Phase.RECOVER) current.revision=Permissions.revision();
        if (!current.allowed(server)) return;
        switch(action) {
            case CHECK, REVIEW_RESTORE -> {
                if (action==Action.REVIEW_RESTORE && current.exact!=null && current.phase==Phase.BUILD && current.writes>0) {
                    current.paused=false;
                    current.restoring=true;
                    current.checked=0;
                    current.phase=Phase.PLAN;
                    break;
                }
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
                if (current.saved>=0 && (!current.pending.join() || !current.journal.save(current.request,current.writes,current.speed)))
                    current.stop(current.request.tr("Écriture impossible.","Cannot save."));
            }
            case CANCEL -> {
                current.pending.join();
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
                    current.checked=current.exact==null?current.writes/2:current.writes;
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
        if (!current.pending.isDone()) return;
        if (current.pendingStop!=null) {
            String reason=current.pendingStop;
            current.pendingStop=null;
            if (!current.pending.join()) reason+=current.request.tr(" · sauvegarde impossible"," · save failed");
            current.stop(reason);
        } else if (!current.pending.join() && (current.exact==null || !current.exact.recording)) {
            current.stop(current.request.tr("Sauvegarde impossible.","Cannot save progress."));
        } else if (!current.allowed(server)) {
            current.stop(current.request.tr("Autorisation modifiée","Permission changed"));
        } else if (current.paused || current.phase==Phase.READY || current.phase==Phase.RESTORE_READY) return;
        else if (current.exact!=null) current.exact.step();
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
    private String pendingStop;
    private Confirmed exact;
    private CompletableFuture<Boolean> pending=CompletableFuture.completedFuture(true);
    private int overruns;

    private void saveProgress() {
        int count=writes,rate=speed;
        saved=count;
        pending=CompletableFuture.supplyAsync(()->journal.save(request,count,rate));
    }
    private boolean restoring;
    private final int length,width;
    private int cells,sections;
    private final Direction side,forward;
    private final Map<BlockPos,BlockState> placed=new HashMap<>();
    private Map<BlockPos,BlockState> guard=new HashMap<>();
    private final List<Edit> batch=new ArrayList<>();
    private boolean sectionPending;
    private final List<Edit> reverseBatch=new ArrayList<>();
    private BusPlanner.Line pattern;
    private Phase phase=Phase.PLAN;
    private boolean paused,memoryOnly;
    private String message="";
    private int speed=64,checked,completed,writes,ticks,maxWrites;
    private long nanos,peak,planning,planningPeak,workerNanos,workerPeak;

    private ProgressiveBus(ServerPlayer player,Request r,long id) {
        this(player,r,id,false);
    }

    private ProgressiveBus(ServerPlayer player,Request r,long id,boolean confirmed) {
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
        if (!confirmed && !supported(r)) search=new SectionRoute(r.a(),r.b(),r.options(),obstacles);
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
                request.tr(" · sauvegarde en mémoire seulement"," · in-memory backup only"):""),exact==null?2*cells:cells,overruns);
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
        // A section boundary can coincide with a full tick of writes. Snapshot
        // the undo states before resuming placement, on a fresh server budget.
        if (sectionPending) {
            if (prepareReverse(start)) {
                remember();
                completed++;
                if (checked==cells) { phase=Phase.VERIFY; checked=0; }
            }
            measure(start,false,before);
            return;
        }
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
        for(int i=0;job==this && i<CHECKS && Math.abs(writes-before)<speed && System.nanoTime()-start<SLICE_NS-400_000;i++) {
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
                sectionPending=true;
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
        if (job==this && pendingStop==null && before!=writes) saveProgress();
        measure(start,plan,before);
    }

    private void measure(long start,boolean plan,int before) {
        long elapsed=System.nanoTime()-start;
        ticks++;
        nanos+=elapsed;
        if (elapsed>SLICE_NS) overruns++;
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

    private boolean prepareReverse(long start) {
        while (reverseBatch.size()<batch.size()) {
            var e=batch.get(reverseBatch.size());
            guard.remove(e.pos());
            reverseBatch.add(new Edit(e.pos(),Objects.requireNonNull(placed.get(e.pos())),e.before(),
                    Objects.requireNonNull(placed.getOrDefault(e.pos().below(),e.support())),false));
            if (start!=0 && reverseBatch.size()%64==0 && System.nanoTime()-start>=SLICE_NS/2) return false;
        }
        return true;
    }

    private void remember() {
        if (batch.isEmpty()) return;
        // A stop must publish the complete prefix before control returns to the player.
        prepareReverse(0);
        if (!BuilderServer.rememberSection(batch,reverseBatch,guard)) memoryOnly=true;
        reverseBatch.clear();
        sectionPending=false;
        batch.clear();
        guard=new HashMap<>();
    }

    // Les sections historiques reconstruisent des paires air/support. Ici les ports
    // et supports existants rendent ce modèle inexact. Garder les Edit confirmés.
    private final class Confirmed {
        final List<Edit> source;
        final List<Edit> order=new ArrayList<>();
        final List<Edit> wires=new ArrayList<>();
        final List<Edit> inputs=new ArrayList<>();
        int inputCount;
        final Set<BlockPos> connectLast=new HashSet<>();
        final Map<BlockPos,Edit> targets=new HashMap<>();
        final Map<BlockPos,BlockState> neighbors;
        final Map<Integer,String> palette=new HashMap<>();
        final long[] changes,surroundings;
        final BusLibrary.Delta delta;
        Iterator<Map.Entry<BlockPos,BlockState>> cursor;
        int offset;
        boolean initial;
        final List<Edit> reverse=new ArrayList<>();
        final Map<BlockState,List<Long>> groups=new LinkedHashMap<>();
        boolean recording;

        Confirmed(List<Edit> edits,Map<BlockPos,BlockState> around,BusLibrary.Delta record) {
            source=edits;
            neighbors=around;
            delta=record;
            initial=true;
            changes=new long[4*edits.size()];
            surroundings=new long[2*around.size()];
            initialize(edits.size());
            for (int bit=0;bit<width;bit++) {
                var port=Objects.requireNonNull(request.options().pins().a().getOrDefault(bit,
                        BusPlanner.port(request.a(),config.start(),bit,config,side)));
                connectLast.add(port);
                // Si la poudre en A existe déjà, différer le raccord qui la rejoint.
                if (around.containsKey(port)) for (var dir:Direction.Plane.HORIZONTAL)
                    for (int y=-1;y<=1;y++) connectLast.add(port.relative(Objects.requireNonNull(dir)).above(y));
            }
        }

        Confirmed(BusJournal.Image image) {
            source=List.of();
            inputCount=image.inputs();
            neighbors=new HashMap<>();
            changes=image.edits();
            surroundings=image.neighbors();
            palette.putAll(image.palette());
            for (int i=0;i<changes.length;i+=4) {
                var e=new Edit(BlockPos.of(changes[i]),state(changes[i+1]),state(changes[i+2]),state(changes[i+3]),false);
                if (targets.put(e.pos(),e)!=null || e.before().hasBlockEntity() || e.after().hasBlockEntity()
                        || !material(e.after()) || !e.before().isAir() && (config.replace()==null
                        || e.before()!=BusWorld.block(config.replace()))) throw new IllegalArgumentException();
                order.add(e);
            }
            for (int i=0;i<surroundings.length;i+=2)
                neighbors.put(BlockPos.of(surroundings[i]),state(surroundings[i+1]));
            delta=image.library()?BusLibrary.creation(request,order):null;
            initialize(order.size());
        }

        private boolean material(BlockState state) {
            if (signal(state)) return true;
            for (int bit=0;bit<width;bit++) {
                var finish=config.finish(bit);
                if (state==BusWorld.block(finish) || state.is(Blocks.STAINED_GLASS.pick(finish.color()))) return true;
            }
            return false;
        }

        private void initialize(int count) {
            cells=count;
            sections=1;
            route=width+" bits · A "+request.a().toShortString()+" → B "+request.b().toShortString();
        }

        private @NonNull BlockState state(long number) {
            int code=Math.toIntExact(number);
            var value=Block.stateById(code);
            if (!value.toString().equals(palette.get(code))) throw new IllegalArgumentException();
            return value;
        }

        private int code(BlockState value) {
            int number=Block.getId(value);
            palette.computeIfAbsent(number,_ -> value.toString());
            return number;
        }

        private boolean signal(BlockState value) {
            return value.is(Blocks.REDSTONE_WIRE) || value.is(Blocks.REPEATER);
        }

        private boolean matches(BlockState expected,BlockState actual) {
            if (actual==expected) return true;
            if (actual==null || expected==null) return false;
            if (expected.is(Blocks.REDSTONE_WIRE)) return actual.is(Blocks.REDSTONE_WIRE);
            return expected.is(Blocks.REPEATER) && actual.is(Blocks.REPEATER)
                    && actual.getValue(RepeaterBlock.FACING)==expected.getValue(RepeaterBlock.FACING)
                    && actual.getValue(RepeaterBlock.DELAY).equals(expected.getValue(RepeaterBlock.DELAY))
                    && !actual.getValue(RepeaterBlock.LOCKED);
        }

        private void conflict(BlockPos pos) {
            stop(request.tr("Bloc modifié ou inaccessible · ","Changed or unavailable block · ")+pos.toShortString());
        }

        private boolean neighbor(@NonNull BlockPos p) {
            var current=BuilderServer.loadedState(player.level(),p);
            if (current==null) return false;
            var expected=placed.get(p);
            if (expected!=null) return matches(expected,current);
            var future=targets.get(p);
            if (future!=null) return current==future.before();
            var old=neighbors.get(p);
            return old==null || old==current || writes>0 && old.is(Blocks.REDSTONE_WIRE) && current.is(Blocks.REDSTONE_WIRE);
        }

        private boolean clear(@NonNull BlockPos pos) {
            if (!BusWorld.available(player,pos)) { conflict(pos); return false; }
            for (int y=-1;y<=1;y++) {
                var p=pos.above(y);
                if (!neighbor(p)) { conflict(p); return false; }
                for (var dir:Direction.Plane.HORIZONTAL) {
                    var q=p.relative(Objects.requireNonNull(dir));
                    if (!neighbor(q)) { conflict(q); return false; }
                }
            }
            return true;
        }

        private void validate() {
            if (checked<cells) {
                var e=initial?source.get(checked):order.get(checked);
                var p=e.pos();
                var level=player.level();
                if (!BusWorld.available(player,p)) { conflict(p); return; }
                var actual=level.getBlockState(p);
                if (checked<writes) {
                    if (!matches(e.after(),actual) || restoring && placed.containsKey(p) && placed.get(p)!=actual) {
                        conflict(p);
                        return;
                    }
                    placed.put(p,actual);
                } else if (!restoring && (actual!=e.before() || level.getBlockState(p.below())!=placed.getOrDefault(p.below(),e.support())
                        || BuilderServer.scheduledRepeater(level,p,actual)
                        || !level.isUnobstructed(e.after(),p,CollisionContext.empty()))) {
                    conflict(p);
                    return;
                }
                if (initial) {
                    if (targets.put(p,e)!=null) { conflict(p); return; }
                    if (!signal(e.after())) order.add(e);
                    else if (connectLast.contains(p)) inputs.add(e);
                    else wires.add(e);
                }
                checked++;
                return;
            }
            // Tous les supports avant les signaux. Remonter les lignes de B/C vers A.
            if (initial && !wires.isEmpty()) { order.add(wires.removeLast()); return; }
            if (initial && !inputs.isEmpty()) { order.add(inputs.removeLast()); inputCount++; return; }
            if (initial && offset<changes.length) {
                var e=order.get(offset/4);
                changes[offset++]=e.pos().asLong();
                changes[offset++]=code(e.before());
                changes[offset++]=code(e.after());
                changes[offset++]=code(e.support());
                return;
            }
            if (cursor==null) cursor=neighbors.entrySet().iterator();
            if (cursor.hasNext()) {
                var entry=cursor.next();
                var p=Objects.requireNonNull(entry.getKey());
                if (!neighbor(p)) { conflict(p); return; }
                if (initial) {
                    surroundings[offset-changes.length]=p.asLong();
                    surroundings[offset-changes.length+1]=code(entry.getValue());
                    offset+=2;
                }
                return;
            }
            cursor=null;
            if (!initial) {
                phase=restoring?Phase.RESTORE_READY:Phase.READY;
                return;
            }
            initial=false;
            long key=UUID.randomUUID().getLeastSignificantBits();
            journal.exact(key);
            var image=new BusJournal.Image(key,palette,changes,surroundings,delta!=null,inputCount);
            int rate=speed;
            pending=CompletableFuture.supplyAsync(()->journal.store(image) && journal.save(request,0,rate));
            saved=0;
            checked=0;
            phase=Phase.BUILD;
        }

        private void writeNext(boolean remove) {
            var e=order.get(remove?writes-1:writes);
            var p=e.pos();
            if (!clear(p)) return;
            var level=player.level();
            var support=level.getBlockState(p.below());
            if (support!=placed.getOrDefault(p.below(),e.support()) && !matches(placed.get(p.below()),support)) {
                conflict(p.below());
                return;
            }
            var now=level.getBlockState(p);
            if (remove && now!=placed.get(p)) { conflict(p); return; }
            var change=remove?new Edit(p,now,e.before(),support,false):new Edit(p,e.before(),e.after(),support,false);
            if (!BuilderServer.write(player,change,List.of(),remove,true)) { conflict(p); return; }
            if (remove) {
                placed.remove(p);
                writes--;
            } else {
                placed.put(p,level.getBlockState(p));
                writes++;
            }
            refreshDust(p);
            checked=writes;
            if (remove && writes==0) complete();
            if (!remove && writes==cells) { phase=Phase.VERIFY; checked=0; }
        }

        private void verify() {
            if (checked<cells) {
                var e=order.get(checked++);
                if (!clear(e.pos())) return;
                var level=player.level();
                var state=level.getBlockState(e.pos());
                reverse.add(new Edit(e.pos(),state,e.before(),level.getBlockState(e.pos().below()),false));
                if (delta!=null) groups.computeIfAbsent(state,_ -> new ArrayList<>()).add(e.pos().asLong());
                return;
            }
            if (cursor==null) cursor=neighbors.entrySet().iterator();
            if (cursor.hasNext()) {
                var p=Objects.requireNonNull(cursor.next().getKey());
                if (!neighbor(p)) { conflict(p); return; }
                guard.put(p,player.level().getBlockState(p));
                return;
            }
            if (delta!=null && !recording) {
                recording=true;
                pending=BusLibrary.recordConfirmed(player,delta,groups);
                return;
            }
            if (!pending.join()) message=request.tr("Fiche du bus non enregistrée.","Bus record not saved.");
            history(true);
            completed=1;
            complete();
        }

        private void history(boolean success) {
            if (!success) {
                reverse.clear();
                for (int i=0;i<writes;i++) {
                    var e=order.get(i);
                    var p=e.pos();
                    var expected=placed.get(p);
                    if (expected==null) return;
                    reverse.add(new Edit(p,expected,e.before(),Objects.requireNonNull(placed.getOrDefault(p.below(),e.support())),false));
                }
            }
            if (!BuilderServer.rememberSection(order.subList(0,writes),reverse,success?guard:neighbors,success?delta:null))
                memoryOnly=true;
        }

        void step() {
            long start=System.nanoTime();
            int before=writes;
            var stage=phase;
            int inputStart=cells-inputCount;
            for (int i=0;i<CHECKS*8 && job==ProgressiveBus.this && pendingStop==null && phase==stage && pending.isDone()
                    && Math.abs(writes-before)<speed && System.nanoTime()-start<SLICE_NS-400_000;i++) {
                if (stage==Phase.BUILD && writes==inputStart && writes>before) break;
                switch (stage) {
                    case PLAN -> validate();
                    case BUILD, RESTORE -> writeNext(stage==Phase.RESTORE);
                    case VERIFY -> verify();
                    default -> throw new IllegalStateException();
                }
            }
            if (job==ProgressiveBus.this && pendingStop==null && before!=writes) saveProgress();
            measure(start,stage==Phase.PLAN,before);
        }
    }

    static void undone(long id,int count,ServerPlayer player) {
        if (status==null || status.id!=id || status.phase!=Phase.STOPPED || status.writes!=count) return;
        var journal=new BusJournal(player);
        try {
            var entry=journal.load();
            if (entry==null || entry.writes()!=count) return;
            if (entry.format()==2) journal.exact(entry.signature());
            journal.clear();
        } catch (java.io.IOException | RuntimeException error) {
            // Une sauvegarde qui ne correspond plus au préfixe doit être conservée.
        }
    }

    private void stop(String reason) {
        // Un obstacle peut survenir après plusieurs écritures dans cette tranche.
        // Publier l'arrêt et permettre l'annulation seulement après la sauvegarde
        // du préfixe réel. Le format historique ne sait relire que des paires.
        if ((phase==Phase.BUILD || phase==Phase.RESTORE) && saved>=0 && saved!=writes
                && (exact!=null || writes%2==0)) {
            pendingStop=reason;
            saveProgress();
            return;
        }
        boolean prefix=exact!=null?placed.size()==writes:batch.size()==writes;
        if (exact!=null && writes>0) exact.history(false);
        remember();
        if (prefix && writes>0) BuilderServer.linkInterrupted(id,writes);
        phase=Phase.STOPPED;
        message=reason+(writes==0?"":request.tr(" · pose arrêtée, Annuler par section"," · stopped, Undo by section"));
        job=null;
    }
}
