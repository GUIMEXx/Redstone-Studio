package fr.guimex.redstoneengineering.builder;

import org.jspecify.annotations.NonNull;
import fr.guimex.redstoneengineering.builder.BuilderServer.Edit;
import fr.guimex.redstoneengineering.builder.BuilderServer.Request;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import java.util.*;

/** Consultation sur le fil serveur, sans ticket de chargement ni lecture hors du monde. */
final class BusWorld implements BusPlanner.Space {
    private final ServerPlayer player;
    private final Request request;
    private final BusPlanner.Config config;
    private Set<BlockPos> surveyed=Set.of();
    private final Map<BlockPos,Integer> costs=new HashMap<>();
    private int currentBit=-1;
    private boolean unloaded, relaxed, coupling, limited;
    @Override public void limitReached() { limited=true; }

    @Override public int resources(BusPlanner.Line line,int i) {
        var p=Objects.requireNonNull(line.path().get(i));
        var level=player.level();
        if (level.getBlockState(p).is(Blocks.REDSTONE_WIRE)) return 0;
        var support=level.getBlockState(p.below());
        var style=config.finish(line.bit());
        var desired=line.needsGlass(i)?Blocks.STAINED_GLASS.pick(style.color()).defaultBlockState():block(style);
        boolean create=support.isAir() || config.replace()!=null && support==block(config.replace()) && support!=desired;
        return (create?1:0)+(line.delays().containsKey(i)?3:1);
    }
    @Override public boolean previewCoupling() { return coupling; }
    BlockPos blockedAt() { return blocker!=null?blocker:obstruction; }
    private final Map<BlockPos,Integer> ends=new HashMap<>();
    private record Cell(int bit,BlockPos pos) {}
    private final Map<Cell,Set<BlockPos>> risks=new HashMap<>();
    @Override public int risks(BlockPos p,int bit) {
        return risks.getOrDefault(new Cell(bit,p),Set.of()).size();
    }
    private BlockPos blocker;
    private String reason="";

    private int reject(BlockPos p,String detail) {
        if (blocker==null || ends.containsKey(p)) {
            blocker=p;
            reason=detail;
        }
        return -1;
    }
    private BlockPos obstruction;
    private final Map<BlockPos,List<Edit>> ports=new HashMap<>();

    private BlockPos terminal(BlockPos origin,boolean input) {
        if (!available(player,origin)) return null;
        var level=player.level();
        var state=level.getBlockState(Objects.requireNonNull(origin));
        if (!DiodeBlock.isDiode(state)) return origin;
        var facing=state.getValue(RepeaterBlock.FACING);
        return origin.relative(input?facing.getOpposite():Objects.requireNonNull(facing));
    }

    private boolean connect(BlockPos origin,BlockPos cell,BusPlanner.Layout layout,Direction right,List<BlockPos> row) {
        return connect(origin,cell,layout,right,row,config.width());
    }

    private boolean connect(BlockPos origin,BlockPos cell,BusPlanner.Layout layout,Direction right,List<BlockPos> row,int count) {
        if (Objects.equals(origin,cell)) return true;
        var level=player.level();
        var facing=level.getBlockState(Objects.requireNonNull(origin)).getValue(RepeaterBlock.FACING);
        for (int bit=0;bit<count;bit++) {
            var port=endpoint(origin,layout,bit,right,row);
            if (!available(player,port)) return false;
            var state=level.getBlockState(Objects.requireNonNull(port));
            if (!DiodeBlock.isDiode(state) || state.getValue(DiodeBlock.FACING)!=facing
                    || state.getValue(RepeaterBlock.POWERED) || state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.LOCKED)
                    || level.getBlockTicks().hasScheduledTick(Objects.requireNonNull(port),state.getBlock())) return false;
            var adjacent=endpoint(cell,layout,bit,right,row);
            ports.put(adjacent,List.<Edit>of(new Edit(port,state,state,level.getBlockState(port.below()),true)));
        }
        return true;
    }
    BusWorld(ServerPlayer player,Request request) {
        this(player,request,request.options().bus());
    }

    private BusWorld(ServerPlayer player,Request request,BusPlanner.Config config) {
        this.player=player;
        this.request=request;
        this.config=config;
    }

    static boolean available(ServerPlayer player,BlockPos p) {
        var level=player.level();
        if (!level.isInWorldBounds(p.above()) || !level.isInWorldBounds(p.below(2))
                || !level.getWorldBorder().isWithinBounds(p)) return false;
        for(int x=(p.getX()-3)>>4;x<=(p.getX()+3)>>4;x++)
            for(int z=(p.getZ()-3)>>4;z<=(p.getZ()+3)>>4;z++)
                if (level.getChunkSource().getChunkNow(x,z)==null) return false;
        return player.mayInteract(level,p) && player.mayInteract(level,p.below());
    }

    static int tint(BlockState before,BlockState after) {
        return before.isAir()?materialTint(after):0xFFFF9450;
    }

    static int materialTint(BlockState after) {
        if (after.is(Blocks.REDSTONE_WIRE) || after.is(Blocks.REPEATER)) return 0;
        for(var dye:net.minecraft.world.item.DyeColor.values())
            if (after.is(Blocks.WOOL.pick(dye)) || after.is(Blocks.CONCRETE.pick(dye))
                    || after.is(Blocks.DYED_TERRACOTTA.pick(dye)) || after.is(Blocks.STAINED_GLASS.pick(dye))) return 0xff000000|dye.getTextureDiffuseColor();
        return 0;
    }

    static @NonNull BlockState block(BusPlanner.Finish style) {
        return switch(style.material()) {
            case WOOL -> Blocks.WOOL.pick(style.color()).defaultBlockState();
            case CONCRETE -> Blocks.CONCRETE.pick(style.color()).defaultBlockState();
            case GLASS -> Blocks.STAINED_GLASS.pick(style.color()).defaultBlockState();
            case TERRACOTTA -> Blocks.DYED_TERRACOTTA.pick(style.color()).defaultBlockState();
        };
    }

    @Override public boolean glass(BlockPos p) {
        if (!available(player,p)) return false;
        var state=player.level().getBlockState(Objects.requireNonNull(p));
        return state.is(Blocks.GLASS) || state.getBlock() instanceof net.minecraft.world.level.block.StainedGlassBlock;
    }

    @Override public boolean clear(BlockPos p) {
        return available(player,p) && player.level().getBlockState(Objects.requireNonNull(p)).isAir();
    }

    @Override public int cost(BlockPos p,int bit) {
        if (currentBit!=bit) {
            currentBit=bit;
            costs.clear();
        }
        if (costs.size()>90000) { limited=true; return -1; }
        return costs.computeIfAbsent(p,this::inspect);
    }

    private int inspect(BlockPos p) {
        BusPlanner.Slices.checkCurrent();
        var level=player.level();
        if (!available(player,p)) { unloaded=true; return -1; }
        if (request.options().blocked().contains(p)) return -1;
        var avoid=request.options().avoid();
        if (avoid!=null && (avoid.contains(p)||avoid.contains(p.below())))
            return reject(p,tr("Le trajet passe par une zone exclue. Déplace le passage.","Route crosses an excluded area. Move the waypoint."));
        var state=level.getBlockState(Objects.requireNonNull(p));
        var allowed=ports.getOrDefault(p,List.of());
        if (!ends.isEmpty()) {
            for (var dir:Direction.Plane.HORIZONTAL) for (int dy=-1;dy<=1;dy++) {
                var n=p.relative(Objects.requireNonNull(dir)).above(dy);
                if (ends.getOrDefault(n,-1)!=currentBit) continue;
                var wire=level.getBlockState(n);
                if (!wire.is(Blocks.REDSTONE_WIRE)) continue;
                allowed=new ArrayList<>(allowed);
                allowed.add(new Edit(n,wire,wire,level.getBlockState(n.below()),true));
            }
        }
        if (!surveyed.isEmpty()) {
            if (surveyed.contains(p)) return 0;
            allowed=new ArrayList<>();
            for(var d:Direction.Plane.HORIZONTAL) for (int dy=-2;dy<=1;dy++) {
                var q=p.relative(Objects.requireNonNull(d)).above(dy);
                if (surveyed.contains(q)) {
                    var existing=level.getBlockState(q);
                    allowed.add(new Edit(q,existing,existing,level.getBlockState(q.below()),true));
                }
            }
        }
        boolean dust=state.is(Blocks.REDSTONE_WIRE);
        if (!state.isAir() && !(dust && (ends.containsKey(p) || relaxed))
                && (config.replace()==null || state!=block(config.replace()) || !safeReplacement(p)))
            return reject(p,tr("Case occupée. Déplace le repère ou le passage.","Occupied cell. Move the marker or waypoint."));
        Set<BlockPos> contacts=relaxed || terminal(p,currentBit)?new LinkedHashSet<>():null;
        if (dust && contacts!=null && !ends.containsKey(p)) contacts.add(p);
        if (!BuilderServer.isolated(level,p,allowed,contacts))
            return reject(p,tr("Composant voisin protégé. Décale le trajet.","Protected component nearby. Shift the route."));
        var support=level.getBlockState(p.below());
        if (support.hasBlockEntity() || support.isSignalSource() || support.is(Blocks.OBSERVER)
                || support.is(Blocks.TNT) || support.is(Blocks.REDSTONE_LAMP)
                || level.getBlockState(p.above()).isSignalSource())
            return reject(p,tr("Composant protégé au-dessus ou en dessous.","Protected component above or below."));
        if (support.isAir()) {
            if (!config.supports()) return reject(p,tr("Active « Créer les supports ».","Enable Build supports."));
            if (!BuilderServer.isolated(level,p.below(),allowed,contacts)) return reject(p,tr("Support près d’un circuit protégé.","Support near protected circuitry."));
            if (!level.isUnobstructed(Blocks.STONE.defaultBlockState(),p.below(),CollisionContext.empty())) {
                obstruction=p.below();
                return -1;
            }
            recordContacts(p,contacts);
            return state.isAir()?1:2;
        }
        if (!Blocks.REDSTONE_WIRE.defaultBlockState().canSurvive(level,p))
            return reject(p,tr("Support incompatible. Vise un bloc plein.","Invalid support. Aim at a solid block."));
        recordContacts(p,contacts);
        return state.isAir()?0:2;
    }

    private String tr(String fr,String en) { return request.tr(fr,en); }
    private String problem(BusPlanner.Plan plan) {
        if (config.width()>1 && plan.reason().equals("ports") && !Objects.equals(request.a(),request.b()))
            return tight(plan.failed(),null);
        return "Bit "+plan.failed()+" · "+switch(plan.reason()) {
            case "input" -> tr("A ne reçoit aucun signal utilisable. Vérifie la portée, le sens et le verrouillage du relais amont.",
                    "No usable signal at A. Check upstream range, direction and repeater lock.");
            case "downstream" -> tr("Sortie hors de portée ou relais incompatible. Vérifie le sens et le verrouillage du relais suivant.",
                    "Output out of range or incompatible. Check the next repeater’s direction and lock.");
            case "downstreamRelay" -> tr("Le circuit suivant demande plus de puissance. Prévois un palier avant la sortie.",
                    "The next circuit needs more power. Leave a flat section before the output.");
            case "power" -> tr("Sortie minimale inaccessible. Prévois un palier avant la sortie ou réduis le minimum.",
                    "Minimum output unreachable. Leave a flat section before the output or lower the minimum.");
            case "isolation" -> tr("Pas de place pour isoler B et C. Prévois une section droite sur chaque branche.",
                    "Cannot isolate B and C. Leave a straight section on each branch.");
            case "relay" -> tr("Prévois une section droite et plate pour le répéteur.","Leave a straight, flat section for a repeater.");
            case "sync" -> tr("Pas de palier pour synchroniser. Allonge le tracé.","No room to synchronize. Extend the path.");
            case "capacity" -> tr("Le trajet dépasse 8 192 cases. Active la construction par étapes.",
                    "Route exceeds 8,192 cells. Enable section building.");
            case "budget" -> tr("Limite de calcul atteinte. Essaie un trajet plus court.","Search limit reached. Try a shorter route.");
            case "structure" -> tr("Pas assez de place pour cette structure ou ses relais. Essaie Automatique.",
                    "No room for this structure or its repeaters. Try Auto.");
            case "structurePorts" -> tr("Cette structure exige deux rangées parallèles sans dérivation ni passage. Essaie Automatique.",
                    "This structure needs parallel rows without branches or waypoints. Try Auto.");
            case "ports","markers" -> tr("Repères confondus ou largeur invalide.","Overlapping ports or invalid width.");
            case "contact" -> tr("Deux fils risquent de se toucher. Déplace le passage ou change l’écart.","Wires may connect. Move the waypoint or adjust spacing.");
            default -> obstruction!=null?tr("Libère le support (joueur ou entité) en ","Move away from the support at ")+obstruction.toShortString()
                    : unloaded ? tr("Rapproche-toi pour charger tout le trajet.","Move closer to load the entire route.")
                    : tr("Pas de trajet isolé. Vérifie les ports, le passage et les supports.",
                         "No isolated path. Check endpoints, waypoint and supports.");
        };
    }

    private String tight(int bit,BlockPos pos) {
        String where=pos==null?"":" · "+pos.toShortString();
        return tr("Espace insuffisant pour ","Not enough room for ")+config.width()+" bits · bit "+bit+where
                +tr(". Réduis la largeur ou déplace les repères.",". Reduce width or move the markers.");
    }

    record Result(List<Edit> edits,String report,Map<BlockPos,BlockState> guard,List<BuilderServer.Contact> contacts,Set<BlockPos> connections,BuilderServer.RouteStats stats) {
        Result(List<Edit> edits,String report,Map<BlockPos,BlockState> guard,List<BuilderServer.Contact> contacts,Set<BlockPos> connections) {
            this(edits,report,guard,contacts,connections,null);
        }
        Result(List<Edit> edits,String report,Map<BlockPos,BlockState> guard) {this(edits,report,guard,List.of(),Set.of());}
    }
    private Result fail(String reason) { return new Result(List.of(),reason,Map.of()); }

    private List<BlockPos> starts=List.of(), targets=List.of();

    private List<BusRows.Row> rows(BlockPos origin) {
        return BusRows.scan(origin,config.width(),p->available(player,p)?player.level().getBlockState(Objects.requireNonNull(p)):null);
    }

    private Result detect() {
        if (!request.options().pins().a().isEmpty() || !request.options().pins().b().isEmpty()) return prepareSide();
        var left=rows(request.a());
        var right=rows(request.b());
        if (left.isEmpty() && right.isEmpty()) return null;
        for (var list:List.of(left,right)) {
            String name=list==left?"A":"B";
            if (list.size()>1) return fail(name+tr(" · Plusieurs rangées. Choisis l’axe dans Bus.",
                    " · Multiple rows. Choose the axis under Bus."));
            if (!list.isEmpty() && list.getFirst().ports().size()<config.width())
                return fail(name+" · "+list.getFirst().ports().size()+"/"+config.width()
                        +tr(" bits repérés. Vérifie le pas ou la largeur."," bits found. Check spacing or width."));
        }
        var a=(left.isEmpty()?right:left).getFirst();
        var b=(right.isEmpty()?left:right).getFirst();
        var detected=new BusPlanner.Config(config.width(),config.limit(),BusPlanner.Layout.valueOf(a.axis().name()),
                BusPlanner.Layout.valueOf(b.axis().name()),a.pitch(),config.columns(),config.mode(),config.sync(),
                config.stairs(),config.supports(),config.base(),config.overrides(),null,null,false).withMinOutput(config.minOutput())
                .vertical(config.ascent(),config.descent());
        var world=new BusWorld(player,request,detected);
        world.starts=left.isEmpty()?translate(b.ports(),request.a()):a.ports();
        world.targets=right.isEmpty()?translate(a.ports(),request.b()):b.ports();
        var result=world.prepareSide();
        blocker=world.blockedAt();
        return new Result(result.edits(),"Auto · A "+a.label()+" · B "+b.label()+" · "+result.report(),
                result.guard(),result.contacts(),result.connections(),result.stats());
    }

    private static List<BlockPos> translate(List<BlockPos> row,BlockPos origin) {
        return row.stream().<BlockPos>map(p->origin.offset(p.subtract(Objects.requireNonNull(row.getFirst())))).toList();
    }

    Result prepare() {
        var running=BusPlanner.Slices.current();
        if (running!=null && running.calculation!=null) return running.calculation.advance();
        if (config.branch()!=null) {
            var c=terminal(config.branch(),false);
            if (c==null) return fail(tr("Charge la sortie C.","Load output C."));
            if (!Objects.equals(c,config.branch())) {
                var other=new BusWorld(player,request,config.withCopy(c,config.copy()));
                var result=other.prepareSide();
                blocker=other.blockedAt();
                return result;
            }
        }
        if (config.mode()==BusPlanner.Mode.AUTO && config.width()>1 && !config.audit() && !config.split()
                && config.branch()==null && request.options().via()==null && config.replace()==null
                && config.start()==config.end() && (config.start()==BusPlanner.Layout.UP || config.start()==BusPlanner.Layout.DOWN)) {
            var a=rows(request.a());
            var b=rows(request.b());
            if (a.size()==1 && b.size()==1 && a.getFirst().ports().size()==config.width()
                    && b.getFirst().ports().size()==config.width() && a.getFirst().axis()==b.getFirst().axis()
                    && a.getFirst().axis().getAxis()==Direction.Axis.Y) {
                if (!config.start().name().equals(a.getFirst().axis().name()))
                    return fail(tr("Fils détectés vers ","Wires detected along ")+a.getFirst().label()
                            +tr(". Choisis Auto ou impose l’axe en mode manuel.",". Use Auto or set a manual route."));
                if (config.pitch()==a.getFirst().pitch() && config.pitch()==b.getFirst().pitch()) return detect();
            }
        }
        if (!config.split() && config.mode()==BusPlanner.Mode.AUTO && config.width()>1 && !config.audit()
                && config.start()==BusPlanner.Layout.RIGHT && config.end()==BusPlanner.Layout.RIGHT
                && config.pitch()==2 && config.branch()==null && config.replace()==null && request.options().via()==null) {
            var auto=detect();
            if (auto!=null) return auto;
        }
        var slice=BusPlanner.Slices.current();
        var a=request.a();
        var b=request.b();
        int dy=b.getY()-a.getY();
        if (slice!=null && config.width()>1 && config.stairs() && config.supports() && !config.audit()
                && a.getX()==b.getX() && a.getZ()==b.getZ()
                && config.mode()==BusPlanner.Mode.AUTO && !config.split() && config.branch()==null
                && config.start()==config.end() && config.replace()==null && request.second()==null
                && request.options().via()==null && request.options().pins().equals(BuilderServer.Pins.EMPTY)
                && Math.abs(dy)>Math.max(14,Math.max(Math.abs(a.getX()-b.getX()),Math.abs(a.getZ()-b.getZ())))
                && BusPlanner.minimumCells(a,b)*config.width()<=BusPlanner.MAX_CELLS) {
            if (slice.direct==null || !slice.direct.matches(player,request)) slice.direct=new Direct();
            var result=slice.direct.vertical(slice,dy);
            if (result!=null) {
                slice.direct=null;
                return result;
            }
        }
        if (slice!=null && request.second()==null && !config.audit() && config.supports()
                && config.mode()==BusPlanner.Mode.AUTO && !config.split() && config.branch()==null
                && request.options().via()==null && config.replace()==null && request.options().pins().equals(BuilderServer.Pins.EMPTY)
                && config.start()==config.end() && (config.start()==BusPlanner.Layout.UP
                        || config.start()==BusPlanner.Layout.DOWN || config.start()==BusPlanner.Layout.RIGHT)
                && a.getY()==b.getY() && ((a.getX()==b.getX()) != (a.getZ()==b.getZ()))) {
            long length=BusPlanner.minimumCells(a,b);
            if (length<=256 && length*config.width()>=512 && length*config.width()<=BusPlanner.MAX_CELLS) {
                if (slice.direct==null || !slice.direct.matches(player,request)) slice.direct=new Direct();
                var result=slice.direct.advance(slice);
                if (result!=null) {
                    slice.direct=null;
                    return result;
                }
                // Si la recherche générale suspend son travail, ne pas relancer le précontrôle.
            }
        }
        var first=prepareSide();
        if (!request.options().pins().equals(BuilderServer.Pins.EMPTY)) return first;
        if (config.split() || config.mode()!=BusPlanner.Mode.AUTO || config.width()<2 || config.audit()
                || config.start()!=BusPlanner.Layout.RIGHT || config.end()!=BusPlanner.Layout.RIGHT
                || config.branch()!=null || config.replace()!=null || request.options().via()!=null)
            return first;
        var right=BusPlanner.right(request.a(),request.b());
        if (!first.edits().isEmpty() && first.contacts().isEmpty()) return describe(first,right);
        // Ne pas déplacer une rangée de raccordements existants.
        var side=BusPlanner.oppositeSide(request.a(),request.b());
        for (var origin:List.of(request.a(),request.b())) {
            for (int bit=0;bit<config.width();bit++) {
                var port=BusPlanner.port(origin,config.start(),bit,config,right);
                if (!available(player,port) || !clear(BusPlanner.port(origin,side,bit,config,right))) return first;
                var state=player.level().getBlockState(Objects.requireNonNull(port));
                if (state.isSignalSource() || state.is(Blocks.REDSTONE_WIRE) || DiodeBlock.isDiode(state)) return first;
            }
        }
        var mirrored=new BusPlanner.Config(config.width(),config.limit(),side,side,config.pitch(),config.columns(),
                config.mode(),config.sync(),config.stairs(),config.supports(),config.base(),config.overrides(),null,null,false).withMinOutput(config.minOutput())
                .vertical(config.ascent(),config.descent());
        var other=new BusWorld(player,request,mirrored).prepareSide();
        if (other.edits().isEmpty() || !other.contacts().isEmpty()) return first;
        blocker=obstruction=null;
        return describe(other,right.getOpposite());
    }

    /** Lignes droites dans le vide. Au moindre voisin, reprendre le routeur complet.
     * Le contrôle de conflit relit toutes les cases et leur voisinage avant aperçu et avant pose. */
    final class Direct {
        private final List<Edit> bases=new ArrayList<>(), signals=new ArrayList<>();
        private final Map<BlockPos,BlockState> guard=new HashMap<>();
        private final Set<BlockPos> connections=new LinkedHashSet<>();
        private final Direction side=BusPlanner.right(request.a(),request.b());
        private final Direction dir=Direction.getNearest(request.b().subtract(Objects.requireNonNull(request.a())),Direction.NORTH);
        private final int length=(int)BusPlanner.minimumCells(request.a(),request.b());
        private int bit,relays;
        boolean fallback;

        boolean matches(ServerPlayer owner,Request r) { return player==owner && request.equals(r); }

        private int output;
        private BusPlanner.Plan towers;
        private int low=Integer.MAX_VALUE,high,minimum=15,glassSteps;

        // Même précontrôle que les lignes droites. Au moindre bloc existant,
        // revenir au calcul complet avec les règles de raccordement des ports.
        Result vertical(BusPlanner.Slices slice,int dy) {
            if (fallback) return null;
            if (towers==null) {
                towers=new BusPlanner(config,BusPlanner.EMPTY_VOLUME,request.options().priority()==2)
                        .structures(request.a(),request.b(),config.structure(dy));
                if (!towers.valid()) { fallback=true;return null; }
                if (slice.timeUp()) slice.pauseLine(0);
            }
            int count=0;
            while (bit<config.width()) {
                var line=towers.lines().get(bit);
                if (dy<0 && config.finish(bit).material()==BusPlanner.Material.GLASS || !append(line)) {
                    fallback=true;
                    return null;
                }
                low=Math.min(low,line.ticks());
                high=Math.max(high,line.ticks());
                minimum=Math.min(minimum,output);
                count+=line.path().size();
                bit++;
                if (count>=192 || slice.timeUp()) slice.pauseLine(bit-1);
            }
            slice.describe(towers,config.structure(dy)==BusPlanner.Vertical.AUTO?(dy>0?"glass":"spiral"):config.structure(dy).name());
            bases.addAll(signals);
            for (var edit:bases) guard.remove(edit.pos());
            String report=config.width()+" bits · "+signals.size()+tr(" cases · "," cells · ")+relays+
                    tr(" relais · "," repeaters · ")+low+(low==high?"":"–"+high)+tr(" RT · sortie min. "," RT · min output ")+minimum+
                    tr(" · entrée supposée 15"," · assumed input 15")+
                    (glassSteps>0?tr(" · verre auto × "," · auto glass × ")+glassSteps:"")+" · ";
            return new Result(List.copyOf(bases),report,Collections.unmodifiableMap(guard),List.of(),Set.copyOf(connections),
                    new BuilderServer.RouteStats(bases.size(),relays,low,high,minimum,minimum,glassSteps));
        }

        Result advance(BusPlanner.Slices slice) {
            if (fallback) return null;
            int stop=Math.min(config.width(),bit+Math.max(1,192/length));
            while (bit<stop) {
                if (!append()) { fallback=true; return null; }
                bit++;
            }
            if (bit<config.width()) slice.pauseLine(bit);
            bases.addAll(signals);
            for (var edit:bases) guard.remove(edit.pos());
            return new Result(List.copyOf(bases),config.width()+" bits · "+signals.size()
                    +tr(" cases · "," cells · ")+relays+tr(" relais · "," repeaters · ")+(relays/config.width())
                    +tr(" RT estimés · sortie prévue "," estimated RT · predicted output ")+output+tr(" · entrée supposée 15. "," · assumed input 15. "),
                    Collections.unmodifiableMap(guard),List.of(),Set.copyOf(connections),
                    new BuilderServer.RouteStats(bases.size(),relays,relays/config.width(),relays/config.width(),output,output,0));
        }

        private boolean append() {
            var start=BusPlanner.port(request.a(),config.start(),bit,config,side);
            var path=new ArrayList<BlockPos>(length);
            for (int i=0;i<length;i++) path.add(start.relative(Objects.requireNonNull(dir),i));
            return append(new BusPlanner.Line(bit,path,new TreeMap<>()));
        }

        private boolean append(BusPlanner.Line line) {
            var path=line.path();
            var level=player.level();
            for (var pos:path) {
                if (!available(player,pos) || cost(pos,bit)!=1) return false;
                for (int dy=-2;dy<=1;dy++) {
                    var q=pos.above(dy);
                    if (!guard.computeIfAbsent(q,n->level.getBlockState(Objects.requireNonNull(n))).isAir()) return false;
                    for (var d:Direction.Plane.HORIZONTAL) {
                        var neighbor=q.relative(Objects.requireNonNull(d));
                        if (!guard.computeIfAbsent(neighbor,n->level.getBlockState(Objects.requireNonNull(n))).isAir()) return false;
                    }
                }
            }
            if (!Objects.equals(path.getLast(),config.output(request.b(),bit,side))) return false;
            if (towers==null && !new BusPlanner(config,BusWorld.this,false).finish(List.<BusPlanner.Line>of(line),false).valid()) return false;
            output=line.outputPower(15);
            connections.add(path.getFirst());
            connections.add(path.getLast());
            relays+=line.delays().size();
            var material=block(config.finish(bit));
            for (int i=0;i<path.size();i++) {
                var p=Objects.requireNonNull(path.get(i));
                var base=p.below();
                var air=Objects.requireNonNull(guard.get(p));
                var support=Objects.requireNonNull(guard.get(base));
                var desired=material;
                if (line.needsGlass(i)) {
                    desired=Blocks.STAINED_GLASS.pick(config.finish(bit).color()).defaultBlockState();
                    glassSteps++;
                }
                bases.add(new Edit(base,support,desired,Objects.requireNonNull(guard.get(base.below())),false));
                var signal=line.delays().containsKey(i)?relay(line,i):Blocks.REDSTONE_WIRE.defaultBlockState();
                signals.add(new Edit(p,air,Objects.requireNonNull(signal),support,false));
            }
            return true;
        }
    }

    private Result describe(Result result,Direction direction) {
        String axis=switch(direction) {
            case EAST -> "+X";
            case WEST -> "−X";
            case NORTH -> "−Z";
            default -> "+Z";
        };
        return new Result(result.edits(),"Auto · "+axis+" · "+result.report(),result.guard(),result.contacts(),result.connections(),result.stats());
    }

    private BlockPos endpoint(BlockPos origin,BusPlanner.Layout layout,int bit,Direction right,List<BlockPos> row) {
        return row.isEmpty()?BusPlanner.port(origin,layout,bit,config,right)
                :origin.offset(row.get(bit).subtract(Objects.requireNonNull(row.getFirst())));
    }

    // Seule la continuité d'un port dans l'axe du tracé est intentionnelle.
    // Les branches latérales et les entrées de verrouillage restent à vérifier.
    // Seuls les ports déclarés du bit sont des raccords. Un coude ou un passage ne l’est pas.
    private boolean terminal(BlockPos p,int bit) {
        return ends.getOrDefault(p,-1)==bit;
    }

    // Le côté libre du port dépend de la géométrie finale, inconnue pendant inspect.
    private boolean intended(BusPlanner.Line line,int i,@NonNull BlockPos neighbor) {
        var path=line.path();
        boolean input=i==0;
        if (!input && i!=path.size()-1) return false;
        var p=Objects.requireNonNull(path.get(i));
        if (!terminal(p,line.bit()) || ends.containsKey(neighbor)) return false;
        var inside=path.get(input?1:i-1);
        var outside=Objects.requireNonNull(Direction.getNearest(p.subtract(inside.atY(p.getY())),Direction.NORTH));
        if (!p.relative(outside).equals(neighbor)) return false;
        var state=player.level().getBlockState(neighbor);
        return state.is(Blocks.REDSTONE_WIRE) || DiodeBlock.isDiode(state)
                && state.getValue(DiodeBlock.FACING)==(input?outside:outside.getOpposite());
    }

    // The lower dust was found while checking the support, not the repeater.
    // Only the last straight relay feeding its own existing stacked port qualifies.
    private boolean separateFloor(BusPlanner.Line line,int i,BlockPos neighbor) {
        if (config.pitch()!=2 || config.end()!=BusPlanner.Layout.UP && config.end()!=BusPlanner.Layout.DOWN
                || i!=line.path().size()-2 || !line.delays().containsKey(i)) return false;
        var end=Objects.requireNonNull(line.path().getLast());
        if (!neighbor.equals(end.below(2)) || !terminal(end,line.bit())
                || Math.abs(ends.getOrDefault(neighbor,-2)-line.bit())!=1) return false;
        var level=player.level();
        var support=end.below();
        var state=level.getBlockState(support);
        return level.getBlockState(end).is(Blocks.REDSTONE_WIRE)
                && level.getBlockState(neighbor).is(Blocks.REDSTONE_WIRE)
                && state.isRedstoneConductor(level,support) && !state.isSignalSource() && !state.hasBlockEntity();
    }

    @Override public int risks(BusPlanner.Line line,int i) {
        var neighbors=risks.get(new Cell(line.bit(),line.path().get(i)));
        if (neighbors==null) return 0;
        int count=0;
        for (var n:neighbors) if (!intended(line,i,Objects.requireNonNull(n)) && !separateFloor(line,i,n)) count++;
        return count;
    }

    private void recordContacts(BlockPos p,Set<BlockPos> contacts) {
        if (contacts==null || contacts.isEmpty()) return;
        if (!contacts.isEmpty()) risks.put(new Cell(currentBit,p),contacts);
    }

    private Result prepareSide() {
        var a=request.a();
        var b=request.b();
        if (config.audit()) return audit(a,b);
        if (config.split()) {
            for (var end:config.outlets()) {
                if (!available(player,end)) return fail(tr("Charge la sortie en ","Load output at ")+end.toShortString());
                if (DiodeBlock.isDiode(player.level().getBlockState(Objects.requireNonNull(end))))
                    return fail(tr("Vise le support avant le répéteur ou le comparateur.","Aim at the support before the repeater or comparator."));
            }
        }
        a=terminal(a,true);
        b=terminal(b,false);
        if (a==null || b==null) return fail(tr("Charge les deux extrémités.","Load both endpoints."));
        var right=BusPlanner.right(a,b);
        var pins=request.options().pins();
        boolean custom=!pins.equals(BuilderServer.Pins.EMPTY);
        if (custom && (config.split() || config.branch()!=null || request.options().via()!=null
                || !Objects.equals(a,request.a()) || !Objects.equals(b,request.b())))
            return fail(tr("Ports personnalisés · vise deux fils sans dérivation ni passage.",
                    "Custom ports require two wires without branches or waypoints."));
        var from=new ArrayList<BlockPos>();
        var to=new ArrayList<BlockPos>();
        long minimum=0;
        boolean mapped=false;
        for(int bit=0;bit<config.width();bit++) {
            var source=endpoint(a,config.start(),bit,right,starts);
            var target=targets.isEmpty()?config.output(b,bit,right):endpoint(b,config.end(),bit,right,targets);
            if (custom) {
                int slot=pins.reverse()?config.width()-1-bit:bit;
                source=pins.a().getOrDefault(bit,source);
                target=pins.b().getOrDefault(slot,targets.isEmpty()?config.output(b,slot,right):targets.get(slot));
                if (!available(player,source) || !available(player,target))
                    return fail(tr("Port hors zone chargée · bit ","Port outside loaded area · bit ")+bit);
                if (ends.containsKey(source) || ends.containsKey(target) || Objects.equals(source,target))
                    return fail(tr("Port déjà attribué · bit ","Port already in use · bit ")+bit);
            }
            minimum+=BusPlanner.minimumCells(source,target);
            if (minimum>BusPlanner.MAX_CELLS)
                return fail(tr("Plus de 8 192 cases. Réduis la largeur ou découpe le trajet.",
                        "Over 8,192 cells. Use fewer bits or split the route."));
            from.add(source);
            to.add(target);
            mapped|=!Objects.equals(source,BusPlanner.port(a,config.start(),bit,config,right)) || !Objects.equals(target,config.output(b,bit,right));
            if (config.width()>1 && bit>0 && config.replace()==null) {
                for (var port:List.of(from.get(bit),to.get(bit))) {
                    if (!available(player,port)) return fail(tr("Zone inaccessible · ","Area unavailable · ")+port.toShortString());
                    var state=player.level().getBlockState(Objects.requireNonNull(port));
                    if (!state.isAir() && !state.is(Blocks.REDSTONE_WIRE)) {
                        blocker=port;
                        return fail(tight(bit,port));
                    }
                }
            }
            ends.put(source,bit);
            ends.put(target,bit);
            if (config.copies(bit)) {
                var c=config.copyPort(bit,right);
                if (!available(player,c)) return fail(tr("Sortie C hors zone · ","Output C outside loaded area · ")+c.toShortString());
                ends.put(c,bit);
            }
        }
        if (config.split() && !Objects.equals(b,request.b()))
            return fail(tr("Vise le support avant le répéteur ou le comparateur en B.","Aim at the support before the repeater or comparator at B."));
        int copies=config.copy().bits().isEmpty()?config.width():config.copy().bits().size();
        if (!connect(request.a(),a,config.start(),right,starts) || !connect(request.b(),b,config.end(),right,targets)
                || config.branch()!=null && !connect(request.options().bus().branch(),config.branch(),config.end(),right,List.of(),copies))
            return fail(tr("Vérifie sens, pas et repos des répéteurs ou comparateurs.","Check repeater or comparator direction, spacing and power."));
        var via=request.options().via();
        if (config.mode()==BusPlanner.Mode.MANUAL && via==null)
            return fail(tr("Choisis un passage dans Trajet.","Pick a waypoint under Path."));
        int priority=request.options().priority();
        var slices=BusPlanner.Slices.current();
        int rise=b.getY()-a.getY();
        if (slices!=null) slices.layout(config);
        if (slices!=null && !slices.tried && !mapped && !relaxed && via==null && config.width()>1
                && (config.mode()==BusPlanner.Mode.AUTO || rise<0 && (config.mode().ranked() || config.mode()==BusPlanner.Mode.FIXED))
                && config.stairs() && config.branch()==null && !config.split()
                && config.start()==config.end() && config.structure(rise)==BusPlanner.Vertical.AUTO
                && Math.abs(rise)>Math.max(14,Math.max(Math.abs(a.getX()-b.getX()),Math.abs(a.getZ()-b.getZ())))) {
            slices.tried=true;
            slices.calculation=new Calculation(a,b,slices);
            return slices.calculation.advance();
        }
        var planner=new BusPlanner(config,this,priority==2);
        var plan=mapped?planner.mapped(from,to):planner.plan(a,b,via);
        String variants="";
        BusPlanner.Plan alternative=null;
        // Une ligne droite sans contact, de longueur minimale, est identique sur les deux axes.
        boolean direct=plan.valid() && !config.split() && config.branch()==null && via==null
                && a.getY()==b.getY() && (a.getX()==b.getX() || a.getZ()==b.getZ())
                && config.start()==config.end() && !relaxed && risks.isEmpty()
                && plan.lines().stream().mapToLong(line->line.path().size()).sum()==minimum;
        if (priority==0 && !mapped && !direct) {
            var other=BusPlanner.alternate(config,this).plan(a,b,via);
            if (config.mode().ranked()) {
                var chosen=RouteSelection.choose(plan,other,config.mode(),this);
                if (plan.valid() && other.valid() && !plan.equals(other)) {
                    alternative=chosen==plan?other:plan;
                    variants=chosen==plan?"X · ":"Z · ";
                }
                plan=chosen;
            } else {
                boolean takeZ=other.valid() && (!plan.valid() || score(other)<score(plan));
                if (other.valid() && plan.valid() && score(other)!=score(plan))
                    variants="X "+score(plan)+" · Z "+score(other)+tr(" points de coût · "," cost points · ")+(takeZ?"Z. ":"X. ");
                if (takeZ) plan=other;
            }
        }
        if (!plan.valid() && !BusPlanner.Slices.exhausted()
                && (plan.reason().equals("path") || plan.reason().equals("contact") || plan.reason().equals("budget"))
                && (!relaxed || config.branch()==null && !coupling && config.width()>1)) {
            // Recalcul indépendant, uniquement si aucune variante isolée ne passe.
            var fallback=new BusWorld(player,request,config);
            fallback.starts=starts;
            fallback.targets=targets;
            fallback.limited=limited || plan.reason().equals("budget");
            fallback.relaxed=true;
            fallback.coupling=relaxed;
            var result=fallback.prepareSide();
            blocker=fallback.blockedAt();
            obstruction=null;
            return result;
        }
        if (!plan.valid()) {
            if (plan.reason().equals("capacity")) return fail(problem(plan));
            if (BusPlanner.Slices.exhausted())
                return fail("Bit "+plan.failed()+tr(" · Limite totale de recherche atteinte."," · Total search limit reached."));
            if (limited || plan.reason().equals("budget"))
                return fail("Bit "+plan.failed()+tr(" · Limite de calcul atteinte. Essaie un trajet plus court.",
                        " · Search limit reached. Try a shorter route."));
            if (config.width()>1 && config.supports() && !plan.reason().equals("budget")) {
                for(int bit=0;bit<config.width();bit++) {
                    for(var port:List.of(from.get(bit),to.get(bit))) {
                        if (available(player,port) && player.level().getBlockState(port.below()).isAir()
                                && player.level().getBlockState(port.below(2)).is(Blocks.REDSTONE_WIRE)) {
                            blocker=port.below();
                            return fail(tight(bit,blocker)+tr(" Fil sous le support. Essaie l’autre côté.",
                                    " Wire below support. Try the other side."));
                        }
                    }
                }
            }
            if (blocker!=null && plan.reason().equals("path"))
                return fail("Bit "+plan.failed()+tr(" · Obstacle testé en "," · Tested obstacle at ")
                        +blocker.toShortString()+" · "+reason);
            return fail(problem(plan));
        }
        blocker=obstruction=null;
        var selected=previewPlan(plan,variants);
        // Une géométrie valide peut encore échouer sur le verre ou un support réel.
        if (alternative!=null && selected.edits().isEmpty()) {
            var second=previewPlan(alternative,tr("Autre variante · ","Alternate route · "));
            if (!second.edits().isEmpty()) return second;
        }
        return selected;
    }

    final class Calculation {
        private final BlockPos a,b;
        private final BusPlanner.Slices slice;
        private final BusPlanner planner;
        private BusPlanner.Plan plan;
        private final Draft draft=new Draft();

        Calculation(BlockPos a,BlockPos b,BusPlanner.Slices slice) {
            this.a=a;
            this.b=b;
            this.slice=slice;
            planner=new BusPlanner(config,BusWorld.this,request.options().priority()==2);
        }

        Result advance() {
            if (plan==null) {
                plan=planner.structures(a,b,BusPlanner.Vertical.AUTO);
                if (!plan.valid()) {
                    slice.calculation=null;
                    if (!available(player,a) || !available(player,b))
                        return fail(tr("Cette partie du monde n’est pas chargée.","This area is not loaded."));
                    // Revenir au moteur général sur une tranche neuve.
                    slice.pauseLine(plan.failed());
                }
            }
            if (draft.lane==0 && draft.index==0) slice.describe(plan,a.getY()>b.getY()?"spiral":"glass");
            slice.preparing();
            return draft.advance(plan,"",slice);
        }
    }

    private Result previewPlan(BusPlanner.Plan plan,String variants) {
        var active=BusPlanner.Slices.current();
        if (active!=null) active.describe(plan,config.structure(request.b().getY()-request.a().getY()).name());
        return new Draft().advance(plan,variants,null);
    }

    private final class Draft {
        final LinkedHashSet<BuilderServer.Contact> contacts=new LinkedHashSet<>();
        final Set<BlockPos> connections=new LinkedHashSet<>();
        final List<Edit> bases=new ArrayList<>();
        final Map<BlockPos,Edit> signals=new LinkedHashMap<>();
        final Map<BlockPos,BlockState> guard=new HashMap<>();
        int low=Integer.MAX_VALUE,high,repeaters,glassSteps,min=15,max,weakest=15;
        int input,lane,index,checked,removed,replaced;
        int required=1,needed;
        final Map<BlockPos,Integer> external=new HashMap<>();
        boolean isolated(PortTrace trace,int bit) {
            for (var p:trace.dust) {
                var other=external.putIfAbsent(p,bit);
                if (other!=null && other!=bit) return false;
            }
            return true;
        }
        final Set<BlockPos> counted=new HashSet<>();
        boolean uncertain,assumed,measured,inferred,connected;
        List<Edit> edits;

        Result advance(BusPlanner.Plan plan,String variants,BusPlanner.Slices slice) {
            if (coupling) {
                var lanes=new HashMap<BlockPos,Integer>();
                for (var line:plan.lines()) for (var p:line.path()) {
                    for (var dir:Direction.Plane.HORIZONTAL) for (int dy=-1;dy<=1;dy++) {
                        var n=p.relative(Objects.requireNonNull(dir)).above(dy);
                        var other=lanes.get(n);
                        if (other!=null && other!=line.bit())
                            contacts.add(new BuilderServer.Contact(line.bit(),p,n,other));
                    }
                    lanes.put(p,line.bit());
                }
            }
            var level=player.level();
            for (;lane<plan.lines().size();lane++,index=0) {
                var line=plan.lines().get(lane);
                var load=trace(line,false);
                if (index==0) {
                    if (!line.copy()) {
                        var supply=trace(line,true);
                        if (!isolated(supply,line.bit()))
                            return fail(tr("Entrées reliées entre bits · bit ","Inputs connected across bits · bit ")+line.bit());
                        input=supply.input();
                        measured|=supply.active();
                        inferred|=!supply.active() && !supply.assumed();
                        assumed|=supply.assumed();
                        uncertain|=supply.uncertain();
                        connected|=supply.connected;
                        supply.guard.forEach(guard::putIfAbsent);
                    }
                    if (!isolated(load,line.bit()))
                        return fail(tr("Sorties reliées entre bits · bit ","Outputs connected across bits · bit ")+line.bit());
                    load.guard.forEach(guard::putIfAbsent);
                    connected|=load.connected;
                    uncertain|=load.uncertainLoad();
                    required=Math.max(required,load.minimum());
                    int first=line.delays().isEmpty()?line.path().size()-1+Math.max(load.minimum(),config.minOutput())
                            :Collections.min(line.delays().keySet());
                    needed=Math.max(needed,first);
                    // Compter une seule fois les relais de portée aux extrémités,
                    // même si B et C partagent le premier.
                    if (!line.delays().isEmpty()) {
                        int last=Collections.max(line.delays().keySet());
                        if (input<15 && line.path().size()>input) {
                            var without=new TreeMap<>(line.delays());
                            without.remove(first);
                            var trial=new BusPlanner.Line(line.bit(),line.path(),without);
                            if (trial.outputPower(input)<config.minOutput()) counted.add(line.path().get(first));
                        }
                        if (load.minimum()>config.minOutput()) {
                            var without=new TreeMap<>(line.delays());
                            without.remove(last);
                            int bare=new BusPlanner.Line(line.bit(),line.path(),without).outputPower(input);
                            if (bare>=config.minOutput() && bare<load.minimum()) counted.add(line.path().get(last));
                        }
                    }
                }
                weakest=Math.min(weakest,input);
                int power=line.outputPower(input);
                if (power<Math.max(config.minOutput(),load.minimum()))
                    return fail(tr("Puissance insuffisante au raccordement.","Insufficient signal at connection."));
                min=Math.min(min,power);
                max=Math.max(max,power);
                low=Math.min(low,line.ticks());
                high=Math.max(high,line.ticks());
                var path=line.path();
                for(;index<path.size();index++) {
                    if (slice!=null) slice.checkpoint(line.bit());
                    int i=index;
                    var p=path.get(i);
                    if (signals.containsKey(p)) continue;
                    if (slice!=null) {
                        currentBit=line.bit();
                        if (inspect(p)<0) return fail(tr("Passage modifié ou inaccessible en ","Route changed or unavailable at ")+p.toShortString());
                        if (power<config.minOutput()) return fail(tr("Puissance insuffisante.","Insufficient signal strength."));
                    }
                    if (terminal(p,line.bit()))
                        connections.add(p);
                    for (var n:risks.getOrDefault(new Cell(line.bit(),p),Set.of())) {
                        if (intended(line,i,Objects.requireNonNull(n)) || separateFloor(line,i,n)) continue;
                        // Une poudre deux niveaux plus bas ne rejoint pas la nouvelle poudre.
                        if (n.getY()==p.getY()-2 && level.getBlockState(n).is(Blocks.REDSTONE_WIRE)
                                && !line.delays().containsKey(i)) continue;
                        contacts.add(new BuilderServer.Contact(line.bit(),p,n,ends.getOrDefault(n,-1)));
                    }
                    // Un bloc conducteur adjacent peut relayer une alimentation forte
                    // située à deux cases, hors du voisinage de la poudre.
                    for (var side:Direction.Plane.HORIZONTAL) {
                        var block=p.relative(Objects.requireNonNull(side));
                        var state=level.getBlockState(block);
                        guard.putIfAbsent(block,state);
                        if (!state.isRedstoneConductor(level,block)) continue;
                        for (var d:Direction.values()) {
                            var source=block.relative(d);
                            if (source.equals(p)) continue;
                            var neighbor=guard.computeIfAbsent(source,n->level.getBlockState(Objects.requireNonNull(n)));
                            if (neighbor.getDirectSignal(level,source,d)>0
                                    || DiodeBlock.isDiode(neighbor) && neighbor.getValue(DiodeBlock.FACING)==d)
                                contacts.add(new BuilderServer.Contact(line.bit(),p,source,ends.getOrDefault(source,-1)));
                        }
                    }
                    boolean down=i+1<path.size() && path.get(i+1).getY()<p.getY();
                    var base=p.below();
                    var support=level.getBlockState(base);
                    boolean autoGlass=line.needsGlass(i) && config.finish(line.bit()).material()!=BusPlanner.Material.GLASS;
                    if (line.needsGlass(i) && !support.isAir() && !glass(base))
                        return fail(tr("Verre requis · ","Glass required · ")+base.toShortString());
                    if (level.getBlockState(p).is(Blocks.REDSTONE_WIRE)) {
                        if (down && !level.getBlockState(p.below()).isRedstoneConductor(level,p.below()))
                            return fail(descentMessage(p.below()));
                        if (line.delays().containsKey(i))
                            return fail(tr("Relais sur poudre existante. Décale le passage · ","Repeater on existing dust. Move waypoint · ")+p.toShortString());
                        continue;
                    }
                    var desired=autoGlass?Blocks.STAINED_GLASS.pick(config.finish(line.bit()).color()).defaultBlockState()
                            :block(config.finish(line.bit()));
                    if (autoGlass && support.isAir()) glassSteps++;
                    if (support.isAir() || config.replace()!=null && support==block(config.replace()) && support!=desired) {
                        if (!support.isAir() && !safeReplacement(base))
                            return fail(tr("Support lié au circuit. Remplacement refusé.","Attached support. Replacement refused."));
                        bases.add(new Edit(base,support,desired,level.getBlockState(base.below()),false));
                        support=desired;
                    }
                    if (i>0 && line.delays().containsKey(i-1) && p.getY()>path.get(i-1).getY()
                            && !support.isRedstoneConductor(level,base))
                        return fail(tr("Prévois un bloc conducteur après le relais.","Use a conductive block after the repeater."));
                    if (down && !support.isRedstoneConductor(level,base))
                        return fail(descentMessage(base));
                    var after=Blocks.REDSTONE_WIRE.defaultBlockState();
                    if (line.delays().containsKey(i)) {
                        after=relay(line,i);
                        repeaters++;
                    }
                    signals.put(p,new Edit(p,level.getBlockState(p),after,level.getBlockState(base),false));
                }
            }
            if (config.branch()!=null && !contacts.isEmpty()) {
                var contact=contacts.getFirst();
                return fail(tr("Dérivation non isolée · contact en ","Unisolated branch · contact at ")+contact.neighbor().toShortString());
            }
            if (edits==null) {
                edits=new ArrayList<>(bases);
                edits.addAll(signals.values());
            }
            for(;checked<edits.size();checked++) {
                if (slice!=null) slice.checkpoint(lane-1);
                var e=edits.get(checked);
                for(int dy=-1;dy<=1;dy++) {
                    var q=e.pos().above(dy);
                    guard.computeIfAbsent(q,pos->level.getBlockState(Objects.requireNonNull(pos)));
                    for(var dir:Direction.Plane.HORIZONTAL) {
                        var n=q.relative(Objects.requireNonNull(dir));
                        guard.computeIfAbsent(n,pos->level.getBlockState(Objects.requireNonNull(pos)));
                    }
                }
            }
            if (edits.isEmpty()) return fail(tr("Liaison déjà en place.","Already connected."));
            if (removed==0) {
                for (var c:contacts) guard.putIfAbsent(c.neighbor(),level.getBlockState(c.neighbor()));
                for (var end:ends.keySet()) guard.putIfAbsent(end,level.getBlockState(Objects.requireNonNull(end)));
            }
            for (;removed<edits.size();removed++) {
                if (slice!=null && removed%32==0) slice.checkpoint(lane-1);
                var edit=edits.get(removed);
                guard.remove(edit.pos());
                if (!edit.before().isAir()) replaced++;
            }
            String report=variants+(replaced>0?replaced+tr(" remplacements · "," replacements · "):"")+config.width()+" bits · "+signals.size()+tr(" cases · "," cells · ")+repeaters
                    +tr(" relais · "," repeaters · ")+low+(low==high?"":"–"+high)+" RT"
                    +tr(" estimés · sortie prévue "," estimated · predicted output ")+min+(min==max?"":"–"+max)
                    +(assumed?"":tr(" · entrée min. "," · min input ")+weakest)+". ";
            if (connected || assumed) {
                if (measured) report+=tr("Entrée active mesurée. ","Active input measured. ");
                if (inferred) report+=tr("Entrée calculée si la source s’allume. ","Input calculated if the source turns on. ");
                report+=tr("Puissance requise en entrée (max.) ","Required input (max.) ")+needed
                        +tr(" · sortie min. réglée "," · output setting ")+config.minOutput()
                        +tr(" · circuit suivant ≥ "," · next circuit ≥ ")+required
                        +tr(" · relais de raccordement "," · connection repeaters ")+counted.size()+". ";
            }
            if (assumed) report+=tr("Entrée inconnue estimée à 15, sans garantie. ",
                    "Unknown input assumed to be 15, not guaranteed. ");
            if (uncertain && !assumed) report+=tr("Circuit partiellement identifié, portée non garantie. ",
                    "Circuit partially identified, range not guaranteed. ");
            if ("interleaved".equals(plan.reason())) report=tr("Escalier imbriqué · ","Interleaved stairs · ")+report;
            if (request.options().pins().reverse()) report=tr("B inversé · ","B reversed · ")+report;
            if (config.branch()!=null) {
                var b=plan.lines().stream().filter(line->!line.copy()).findFirst().orElseThrow();
                var c=plan.lines().stream().filter(line->line.copy()).findFirst().orElseThrow();
                report="B "+b.ticks()+" RT · C "+c.ticks()+" RT · "+config.copy().mapping(config.width())+" · "+report;
            }
            if (config.split()) report=(config.outlets().size()+1)+tr(" sorties · "," outputs · ")+report;
            if (glassSteps>0) report=tr("Montée · verre auto × ","Climb · auto glass × ")+glassSteps+" · "+report;
            return new Result(List.copyOf(edits),report,Collections.unmodifiableMap(guard),List.copyOf(contacts),Set.copyOf(connections),
                    new BuilderServer.RouteStats(edits.size(),repeaters,low,high,min,max,glassSteps));
        }
    }

    static @NonNull BlockState relay(BusPlanner.Line line,int i) {
        var path=line.path();
        var facing=Objects.requireNonNull(Direction.getNearest(path.get(i-1).subtract(Objects.requireNonNull(path.get(i))),Direction.NORTH));
        return Objects.requireNonNull(Blocks.REPEATER.defaultBlockState().<Direction,Direction>setValue(RepeaterBlock.FACING,facing)
                .setValue(RepeaterBlock.DELAY,line.delays().get(i)));
    }

    private String descentMessage(BlockPos pos) {
        return tr("Le signal ne descend pas sur verre. Utilise de la laine ou du béton · ",
                "Signals cannot travel down glass. Use wool or concrete · ")+pos.toShortString();
    }

    private boolean safeReplacement(BlockPos p) {
        var level=player.level();
        for (var d:Direction.values()) {
            var s=level.getBlockState(p.relative(d));
            if (!s.isAir() && (!s.isSolidRender() || s.isSignalSource() || s.hasBlockEntity() || s.getBlock() instanceof FallingBlock)) return false;
        }
        return true;
    }

    private record Port(BlockPos pos,Direction outside,boolean input) {}
    private final Map<Port,PortTrace> traces=new HashMap<>();

    private PortTrace trace(BusPlanner.Line line,boolean input) {
        var path=line.path();
        var p=Objects.requireNonNull(input?path.getFirst():path.getLast());
        var inside=path.get(input?1:path.size()-2);
        var outside=Objects.requireNonNull(Direction.getNearest(p.subtract(inside.atY(p.getY())),Direction.NORTH));
        return traces.computeIfAbsent(new Port(p,outside,input),_->new PortTrace(player.level(),p,outside,input,ends));
    }

    @Override public int inputPower(BusPlanner.Line line) {
        return trace(line,true).input();
    }

    @Override public boolean unknownSource(BusPlanner.Line line) {
        var port=trace(line,true);
        return port.connected && port.assumed();
    }

    @Override public int downstream(BusPlanner.Line line) {
        return trace(line,false).minimum();
    }
    @Override public boolean relayAllowed(BlockPos pos) {
        return config.audit() || !player.level().getBlockState(Objects.requireNonNull(pos)).is(Blocks.REDSTONE_WIRE);
    }

    private int score(BusPlanner.Plan plan) {
        int score=0;
        for (var line:plan.lines()) {
            for (var p:line.path()) score+=risks(p,line.bit())*10000;
            score+=line.path().size()+line.ticks()*2;
        }
        return score;
    }

    private Result audit(BlockPos a,BlockPos b) {
        var level=player.level();
        var right=BusPlanner.right(a,b);
        int gaps=0,cross=0,delayMin=Integer.MAX_VALUE,delayMax=0,excess=0,loss=0,relays=0;
        var seen=new HashSet<BlockPos>();
        for(int bit=0;bit<config.width();bit++) {
            var p=BusPlanner.port(a,config.start(),bit,config,right);
            var end=config.output(b,bit,right);
            var origin=p;
            BlockPos prev=null;
            int ticks=0,run=0,length=0;
            while(true) {
                if (!available(player,p) || seen.size()>=BusPlanner.MAX_CELLS)
                    return fail(tr("Analyse incomplète. Rapproche-toi ou réduis la zone.","Incomplete scan. Move closer or shrink the area."));
                if (!seen.add(p)) { cross++;break; }
                var s=level.getBlockState(Objects.requireNonNull(p));
                if (s.is(Blocks.REDSTONE_WIRE)) { if (++run==16) loss++; }
                else if (s.is(Blocks.REPEATER)) {
                    relays++;
                    ticks+=s.getValue(RepeaterBlock.DELAY);
                    if (prev!=null && !p.relative(Objects.requireNonNull(s.<Direction>getValue(RepeaterBlock.FACING))).equals(prev)) gaps++;
                    run=0;
                } else { gaps++;break; }
                length++;
                if (Objects.equals(p,end)) break;
                BlockPos next=null;
                for (var dir:Direction.Plane.HORIZONTAL) for (int dy=-1;dy<=1;dy++) {
                    var q=p.relative(Objects.requireNonNull(dir)).above(dy);
                    if (Objects.equals(q,prev)) continue;
                    var n=level.getBlockState(q);
                    if (n.is(Blocks.REDSTONE_WIRE) || n.is(Blocks.REPEATER)) {
                        if (next!=null) cross++;
                        else next=q;
                    }
                }
                if (next==null) { gaps++;break; }
                if (s.is(Blocks.REPEATER) && !p.relative(s.getValue(RepeaterBlock.FACING).getOpposite()).equals(next))
                    return fail(tr("Sortie du relais mal orientée · ","Repeater output misaligned · ")+p.toShortString());
                if (next.getY()<p.getY() && !level.getBlockState(p.below()).isRedstoneConductor(level,p.below()))
                    return fail(descentMessage(p.below()));
                if (next.getY()!=p.getY()) {
                    var head=(next.getY()<p.getY()?next:p).above();
                    if (level.getBlockState(head).isRedstoneConductor(level,head))
                        return fail(tr("Marche bloquée · ","Blocked step · ")+head.toShortString());
                }
                prev=p;
                p=next;
            }
            delayMin=Math.min(delayMin,ticks);
            delayMax=Math.max(delayMax,ticks);
            excess+=Math.max(0,length-1-Math.max(Math.abs(end.getY()-origin.getY()),
                    Math.abs(origin.getX()-end.getX())+Math.abs(origin.getZ()-end.getZ())));
        }
        String diagnostic=tr("Diagnostic indicatif · coupures/sens ","Estimate · gaps/direction ")+gaps
                +tr(" · contacts ou branches "," · contacts or branches ")+cross+tr(" · pertes "," · losses ")+loss
                +" · "+delayMin+"–"+delayMax+" RT · "+excess+tr(" cases au-delà du minimum."," cells over minimum.");
        if (cross!=0 || gaps!=0 || config.branch()!=null) return fail(diagnostic);
        surveyed=seen;
        var compact=new BusPlanner.Config(config.width(),config.limit(),config.start(),config.end(),config.pitch(),
                config.columns(),BusPlanner.Mode.COMPACT,config.sync(),config.stairs(),config.supports(),
                config.base(),config.overrides(),null,null,true).withMinOutput(config.minOutput());
        var plan=new BusPlanner(compact,this,false).plan(a,b,null);
        if (!plan.valid()) return fail(diagnostic);
        var candidate=new LinkedHashMap<BlockPos,BlockState>();
        int newRelays=0;
        for(var line:plan.lines()) {
            newRelays+=line.delays().size();
            for(int i=0;i<line.path().size();i++) {
                var p=line.path().get(i);
                candidate.put(p,line.delays().containsKey(i)?relay(line,i):Blocks.REDSTONE_WIRE.defaultBlockState());
            }
        }
        if (candidate.size()>=seen.size() && newRelays>=relays && loss==0) return fail(diagnostic);
        var hints=new ArrayList<Edit>();
        for(var p:seen) if (!candidate.containsKey(p)) candidate.put(p,Blocks.AIR.defaultBlockState());
        for(var entry:candidate.entrySet()) {
            var p=entry.getKey();
            var old=level.getBlockState(Objects.requireNonNull(p));
            var proposed=entry.getValue();
            if (!old.is(proposed.getBlock()) || proposed.is(Blocks.REPEATER)
                    && (old.getValue(RepeaterBlock.FACING)!=proposed.getValue(RepeaterBlock.FACING)
                    || !old.getValue(RepeaterBlock.DELAY).equals(proposed.getValue(RepeaterBlock.DELAY)))) hints.add(new Edit(p,old,Objects.requireNonNull(entry.getValue()),level.getBlockState(p.below()),false));
        }
        return new Result(hints,diagnostic+tr(" Proposition visuelle · relais "," Visual suggestion · repeaters ")
                +relays+" → "+newRelays+tr(". Aucune écriture.",". Read only."),Map.of());
    }
}
