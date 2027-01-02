package fr.guimex.redstoneengineering.builder;

import org.jspecify.annotations.NonNull;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;

import java.util.*;

/** Coordonnées des fils, jamais celles des supports. Une marche avance aussi sur X ou Z. */
public final class BusPlanner {
    public static final int MAX_BITS=32, MAX_CELLS=8192;

    // Une marche avance aussi sur X ou Z.
    public static long minimumCells(BlockPos a,BlockPos b) {
        long horizontal=Math.abs((long)a.getX()-b.getX())+Math.abs((long)a.getZ()-b.getZ());
        return 1+Math.max(horizontal,Math.abs((long)a.getY()-b.getY()));
    }

    public static Map<Integer,BlockPos> spacedOutput(BlockPos a,BlockPos b,Config config,int pitch) {
        if (pitch<2 || pitch>16 || config.end()==Layout.MATRIX) return Map.of();
        var axis=config.end()==Layout.RIGHT?right(a,b):Direction.valueOf(Objects.requireNonNull(config.end().name()));
        var ports=new HashMap<Integer,BlockPos>();
        for(int i=0;i<config.width();i++) ports.put(i,b.relative(Objects.requireNonNull(axis),pitch*i));
        return Map.copyOf(ports);
    }

    public static int parallelWidth(BlockPos a,BlockPos b) {
        return (int)Math.min(MAX_BITS,MAX_CELLS/minimumCells(a,b));
    }
    public enum Layout { RIGHT, UP, DOWN, EAST, WEST, SOUTH, NORTH, MATRIX }
    public enum Mode { AUTO, COMPACT, FAST, ECONOMY, SYNC, MANUAL, FIXED, SHORT, ORDERED, BALANCED;
        boolean ranked() {
            return switch (this) {
                case FAST, SHORT, COMPACT, ECONOMY, ORDERED, BALANCED -> true;
                default -> false;
            };
        }
    }
    public enum Material { WOOL, CONCRETE, GLASS, TERRACOTTA }
    // TOWER désigne le verre à la montée et la spirale à la descente.
    public enum Vertical { AUTO, STAIR, COMPACT, TOWER }
    public record Finish(Material material,@NonNull DyeColor color) {}
    public record Config(int width,int limit,Layout start,Layout end,int pitch,int columns,
                         Mode mode,boolean sync,boolean stairs,boolean supports,Finish base,
                         Map<Integer,Finish> overrides,BlockPos branch,Finish replace,boolean audit,
                         List<BlockPos> outlets,boolean alternating,List<Integer> sizes,int minOutput,BusCopy copy,
                         Vertical ascent,Vertical descent) {
        public Config(int width,int limit,Layout start,Layout end,int pitch,int columns,
                      Mode mode,boolean sync,boolean stairs,boolean supports,Finish base,
                      Map<Integer,Finish> overrides,BlockPos branch,Finish replace,boolean audit,
                      List<BlockPos> outlets,boolean alternating,List<Integer> sizes,int minOutput,BusCopy copy) {
            this(width,limit,start,end,pitch,columns,mode,sync,stairs,supports,base,overrides,branch,replace,audit,
                    outlets,alternating,sizes,minOutput,copy,Vertical.AUTO,Vertical.AUTO);
        }
        public Config vertical(Vertical up,Vertical down) {
            return new Config(width,limit,start,end,pitch,columns,mode,sync,stairs,supports,base,overrides,branch,
                    replace,audit,outlets,alternating,sizes,minOutput,copy,up,down);
        }
        Vertical structure(int dy) { return dy>0?ascent:dy<0?descent:Vertical.AUTO; }
        public Config(int width,int limit,Layout start,Layout end,int pitch,int columns,
                      Mode mode,boolean sync,boolean stairs,boolean supports,Finish base,
                      Map<Integer,Finish> overrides,BlockPos branch,Finish replace,boolean audit,
                      List<BlockPos> outlets,boolean alternating,List<Integer> sizes,int minOutput) {
            this(width,limit,start,end,pitch,columns,mode,sync,stairs,supports,base,overrides,branch,replace,audit,
                    outlets,alternating,sizes,minOutput,BusCopy.ALL);
        }
        public Config withCopy(BlockPos c,BusCopy selection) {
            return new Config(width,limit,start,end,pitch,columns,mode,sync,stairs,supports,base,overrides,c,
                    replace,audit,outlets,alternating,sizes,minOutput,selection,ascent,descent);
        }
        boolean copies(int bit) { return branch!=null && copy.slot(bit)>=0; }
        BlockPos copyPort(int bit,Direction right) { return port(branch,end,copy.slot(bit),this,right); }
        public Config(int width,int limit,Layout start,Layout end,int pitch,int columns,
                      Mode mode,boolean sync,boolean stairs,boolean supports,Finish base,
                      Map<Integer,Finish> overrides,BlockPos branch,Finish replace,boolean audit,
                      List<BlockPos> outlets,boolean alternating,List<Integer> sizes) {
            this(width,limit,start,end,pitch,columns,mode,sync,stairs,supports,base,overrides,branch,replace,audit,
                    outlets,alternating,sizes,1);
        }
        public Config withMinOutput(int minimum) {
            return new Config(width,limit,start,end,pitch,columns,mode,sync,stairs,supports,base,overrides,branch,
                    replace,audit,outlets,alternating,sizes,minimum,copy,ascent,descent);
        }
        public Config(int width,int limit,Layout start,Layout end,int pitch,int columns,
                      Mode mode,boolean sync,boolean stairs,boolean supports,Finish base,
                      Map<Integer,Finish> overrides,BlockPos branch,Finish replace,boolean audit,
                      List<BlockPos> outlets,boolean alternating) {
            this(width,limit,start,end,pitch,columns,mode,sync,stairs,supports,base,overrides,branch,replace,audit,
                    outlets,alternating,List.of());
        }
        public Config(int width,int limit,Layout start,Layout end,int pitch,int columns,
                      Mode mode,boolean sync,boolean stairs,boolean supports,Finish base,
                      Map<Integer,Finish> overrides,BlockPos branch,Finish replace,boolean audit) {
            this(width,limit,start,end,pitch,columns,mode,sync,stairs,supports,base,overrides,branch,replace,audit,List.of(),false);
        }
        public Config {
            // Journaux antérieurs à ROUTE-07D.
            if (ascent==null) ascent=Vertical.AUTO;
            if (descent==null) descent=Vertical.AUTO;
            outlets=outlets.stream().<BlockPos>map(p->Objects.requireNonNull(p).immutable()).toList();
            sizes=List.copyOf(sizes);
            overrides=Map.copyOf(overrides);
            if (branch!=null) branch=branch.immutable();
        }
        public boolean split() { return !outlets.isEmpty(); }
        public boolean validSizes() {
            if (sizes.isEmpty()) return true;
            if (alternating || !split() || sizes.size()!=outlets.size()+1 || sizes.size()>256) return false;
            int total=0;
            for (int size:sizes) {
                if (size<1 || size>256) return false;
                total+=size;
            }
            return total==width;
        }
        public int count(int group) {
            if (!sizes.isEmpty()) return sizes.get(group);
            int n=outlets.size()+1;
            return width/n+(group<width%n?1:0);
        }
        public int first(int group) {
            if (!sizes.isEmpty()) {
                int offset=0;
                for (int i=0;i<group;i++) offset+=sizes.get(i);
                return offset;
            }
            int n=outlets.size()+1;
            return alternating?group:group*(width/n)+Math.min(group,width%n);
        }
        BlockPos output(BlockPos b,int bit,Direction right) {
            int n=outlets.size()+1;
            int group=alternating?bit%n:0;
            int slot=alternating?bit/n:bit;
            while (!alternating && group+1<n && slot>=count(group)) {
                slot-=count(group++);
            }
            return port(group==0?b:outlets.get(group-1),end,slot,this,right);
        }
        public Finish finish(int bit) { return overrides.getOrDefault(bit,base); }
        public boolean valid() {
            return copy!=null && copy.valid(width) && (branch==null?copy.equals(BusCopy.ALL):!audit)
                    && minOutput>=1 && minOutput<=15 && validSizes() && outlets.size()<width && (!split() || branch==null && !audit) && width>=1 && width<=limit && width<=MAX_BITS && limit<=256 && pitch>=2 && pitch<=16 && columns>=1
                    && columns<=256 && start!=null && end!=null && validFinish(base) && mode!=null
                    && (replace==null || validFinish(replace)) && overrides.size()<=MAX_BITS
                    && overrides.entrySet().stream().allMatch(e->e.getKey()>=0 && e.getKey()<MAX_BITS && validFinish(e.getValue()));
        }
        private static boolean validFinish(Finish value) {
            return value!=null && value.material()!=null && !Objects.isNull(value.color());
        }
    }

    interface Space {
        default int capacity() { return MAX_CELLS; }
        // -1 interdit, 0 support existant, 1 support à créer, 2 remplacement autorisé.
        int cost(BlockPos pos,int bit);
        boolean clear(BlockPos pos);
        default int inputPower(BlockPos pos) { return 15; }
        default int inputPower(Line line) { return inputPower(line.path.getFirst()); }
        default boolean unknownSource(Line line) { return false; }
        default int downstream(Line line) { return 1; }
        default boolean relayAllowed(BlockPos pos) { return true; }
        default boolean glass(BlockPos pos) { return false; }
        default int risks(BlockPos p,int bit) { return 0; }
        default int risks(Line line,int i) { return risks(line.path.get(i),line.bit); }
        default void limitReached() {}
        default int resources(Line line,int i) {
            return (line.delays.containsKey(i)?3:1)+(cost(line.path.get(i),line.bit)>0?1:0);
        }
        default boolean previewCoupling() { return false; }
    }
    record Line(int bit,List<BlockPos> path,Map<Integer,Integer> delays,int fork,boolean copy) {
        Line(int bit,List<BlockPos> path,Map<Integer,Integer> delays) {
            this(bit,path,delays,-1,false);
        }
        boolean needsGlass(int i) {
            return i>=2 && path.get(i).equals(path.get(i-2).above(2));
        }
        int ticks() { return delays.values().stream().mapToInt(value->value).sum(); }
        boolean straight(int i) {
            var p=path.get(i);
            var d=p.subtract(Objects.requireNonNull(path.get(i-1)));
            return d.getY()==0 && d.equals(path.get(i+1).subtract(p));
        }
        // Une marche reste une liaison entre deux poudres. Le premier fil après
        // un relais reçoit 15, quelle que soit la durée réglée sur celui-ci.
        int outputPower(int input) {
            int power=input;
            for (int i=1;i<path.size();i++) {
                if (power<=0) return 0;
                if (delays.containsKey(i)) power=15;
                else if (!delays.containsKey(i-1)) power--;
            }
            return power;
        }

        // Move only an existing relay. Preserve the delay, downstream range and forks.
        void earlierInput(int minimum,Space space) {
            if (fork>=0 || copy || delays.isEmpty() || !space.unknownSource(this)) return;
            for (var p:path) if (p.getY()!=path.getFirst().getY()) return;
            int first=Collections.min(delays.keySet());
            int next=path.size()-1+minimum;
            for (int i:delays.keySet()) if (i>first) next=Math.min(next,i);
            for (int i=Math.max(1,next-16);i<first;i++) {
                if (straight(i) && space.relayAllowed(path.get(i)) && space.risks(this,i)==0) {
                    delays.put(i,delays.remove(first));
                    return;
                }
            }
        }

        boolean ensureOutput(int input,int minimum,Space space) {
            if (outputPower(input)>=minimum) return true;
            // Une dernière régénération suffit si le préfixe est alimenté.
            int earliest=Math.max(Math.max(1,fork+1),path.size()-1-(16-minimum));
            for (int i=path.size()-2;i>=earliest;i--) {
                if (delays.containsKey(i)) break;
                if (straight(i) && space.relayAllowed(path.get(i))) {
                    delays.put(i,1);
                    return outputPower(input)>=minimum;
                }
            }
            return false;
        }

        boolean balance(int target,Space space) {
            int remaining=target-ticks();
            // Utiliser les crans libres avant d’ajouter une diode sur le trajet.
            for (var entry:delays.entrySet()) {
                if (remaining==0) break;
                if (entry.getKey()<=fork) continue;
                int extra=Math.min(remaining,4-entry.getValue());
                entry.setValue(entry.getValue()+extra);
                remaining-=extra;
            }
            for(int i=Math.max(1,fork+1);i<path.size()-1 && remaining>0;i++) {
                if (delays.containsKey(i) || !straight(i) || !space.relayAllowed(path.get(i))) continue;
                int extra=Math.min(remaining,4);
                delays.put(i,extra);
                remaining-=extra;
            }
            return remaining==0;
        }
    }
    record Plan(List<Line> lines,int failed,String reason) {
        boolean valid() { return failed<0; }
    }

    private final Config config;
    private final Mode guide;
    private final Space space;
    private final Set<BlockPos> occupied=new HashSet<>(), headroom=new HashSet<>();
    private final Map<BlockPos,Integer> ports=new HashMap<>();
    private final Map<BlockPos,Integer> lanes=new HashMap<>();
    private final Set<BlockPos> access=new HashSet<>();
    private final boolean zFirst,flat;
    private final int capacity;
    private int budget=65000, cells, priorityBit=-1;
    private static final Direction[] X={Direction.EAST,Direction.WEST,Direction.NORTH,Direction.SOUTH};
    private static final Direction[] Z={Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST};
    private static final int[] HEIGHTS={0,1,-1};

    BusPlanner(Config config,Space space,boolean zFirst) {
        this(config,space,zFirst,false);
    }

    private BusPlanner(Config config,Space space,boolean zFirst,boolean flat) {
        this(config,space,zFirst,flat,config.mode);
    }

    private BusPlanner(Config config,Space space,boolean zFirst,boolean flat,Mode guide) {
        this.guide=guide;
        this.flat=flat;
        this.config=config;
        this.space=space;
        capacity=Math.min(SectionRoute.LIMIT,space.capacity());
        this.zFirst=zFirst;
    }

    // Diversifier le second essai sans modifier les contraintes ni le mode de classement.
    static BusPlanner alternate(Config config,Space space) {
        var guide=switch(config.mode) {
            case SHORT, COMPACT, ECONOMY, BALANCED -> Mode.FAST;
            case FAST, ORDERED -> Mode.SHORT;
            default -> config.mode;
        };
        return new BusPlanner(config,space,true,false,guide);
    }

    static BlockPos port(BlockPos origin,Layout layout,int bit,Config cfg,Direction right) {
        int row=layout==Layout.MATRIX ? bit/cfg.columns : 0;
        int col=layout==Layout.MATRIX ? bit%cfg.columns : bit;
        var axis=switch(layout) {
            case RIGHT,MATRIX -> right;
            default -> Direction.valueOf(Objects.requireNonNull(layout.name()));
        };
        return origin.relative(Objects.requireNonNull(axis),col*cfg.pitch).above(row*cfg.pitch);
    }

    public static @NonNull Layout oppositeSide(BlockPos a,BlockPos b) {
        return Layout.valueOf(right(a,b).getOpposite().name());
    }

    static Direction right(BlockPos a,BlockPos b) {
        int x=b.getX()-a.getX(),z=b.getZ()-a.getZ();
        return Math.abs(x)>=Math.abs(z) ? (x>=0?Direction.SOUTH:Direction.NORTH)
                : (z>=0?Direction.WEST:Direction.EAST);
    }

    // Une voie par hauteur au-dessus du croisement. Les deux approches
    // restent parallèles pour retrouver chaque sortie sans mélanger les bits.
    private Plan crossover(List<BlockPos> from,List<BlockPos> to) {
        var lines=new ArrayList<Line>();
        var main=right(from.getFirst(),to.getLast()).getCounterClockWise();
        var side=main.getClockWise();
        int cellsNeeded=0;
        for (int bit=0;bit<config.width;bit++) {
            var start=from.get(bit);
            var end=to.get(bit);
            int rise=2*bit;
            var delta=end.subtract(Objects.requireNonNull(start));
            int run=delta.getX()*main.getStepX()+delta.getZ()*main.getStepZ();
            int shift=delta.getX()*side.getStepX()+delta.getZ()*side.getStepZ();
            if (start.getY()!=end.getY() || run<2*rise+6 || config.finish(bit).material==Material.GLASS
                    || (long)cellsNeeded+run+Math.abs(shift)+1>capacity) return fail(bit,"path");
            var path=new ArrayList<BlockPos>();
            for (int i=0;i<=run;i++) {
                int h=Math.max(0,Math.min(rise,Math.min(i,run-i)-1));
                var p=start.relative(main,i).above(h);
                path.add(i<=run/2?p:p.relative(side,shift));
                if (i==run/2) for (int j=1;j<=Math.abs(shift);j++) path.add(p.relative(side,j*Integer.signum(shift)));
            }
            cellsNeeded+=path.size();
            if (!reusable(path,bit,false)) return fail(bit,"path");
            var line=new Line(bit,path,new TreeMap<>());
            if (!claim(line,false)) return fail(bit,"contact");
            lines.add(line);
        }
        return finish(lines,false);
    }

    Plan mapped(List<BlockPos> from,List<BlockPos> to) {
        if (config.structure(to.getFirst().getY()-from.getFirst().getY())!=Vertical.AUTO) return fail(0,"structurePorts");
        if (config.stairs && config.width>=2 && from.getFirst().getY()==from.getLast().getY()
                && to.getFirst().getY()==to.getLast().getY()
                && from.getLast().subtract(Objects.requireNonNull(from.getFirst())).equals(to.getFirst().subtract(Objects.requireNonNull(to.getLast())))) {
            var crossed=new BusPlanner(config,space,zFirst).crossover(from,to);
            if (crossed.valid()) return crossed;
        }
        if (config.stairs && config.start==config.end && (config.start==Layout.UP || config.start==Layout.DOWN)) {
            Plan best=null;
            long bestCost=Long.MAX_VALUE;
            // Décalage transversal après la montée (négatif), au palier ou avant la montée.
            for (int bend:new int[]{-9,9,0,7}) for (int side:new int[]{1,-1}) {
                var route=new BusPlanner(config,space,zFirst).elbow(from,to,side,bend);
                if (!route.valid()) continue;
                if (config.mode.ranked()) {
                    best=best==null?route:RouteSelection.choose(best,route,config.mode,space);
                    continue;
                }
                long cost=compactCost(route);
                if (cost<bestCost) {
                    best=route;
                    bestCost=cost;
                }
            }
            if (best!=null) return best;
        }
        for (int bit=0;bit<config.width;bit++)
            if (!reserve(from.get(bit),bit) || !reserve(to.get(bit),bit)) return fail(bit,"ports");
        var lines=new ArrayList<Line>();
        for (int bit=0;bit<config.width;bit++) {
            var path=search(from.get(bit),to.get(bit),bit,false);
            if (path.size()<2) return fail(bit,budget<=0?"budget":"path");
            var line=new Line(bit,path,new TreeMap<>());
            if (!claim(line,false)) return fail(bit,"contact");
            lines.add(line);
        }
        return finish(lines,false);
    }

    // Une enveloppe par tranche mesure les débordements, même quand les
    // extrémités imposent la même boîte englobante à toutes les variantes.
    private long compactCost(Plan plan) {
        long cost=0;
        var slices=new HashMap<Integer,IntSummaryStatistics>();
        var first=plan.lines.getFirst().path;
        boolean x=right(first.getFirst(),first.getLast()).getAxis()==Direction.Axis.Z;
        for (var line:plan.lines) {
            cost+=line.path.size()*8L+line.ticks()*10L;
            for (var p:line.path) {
                slices.computeIfAbsent(x?p.getX():p.getZ(),_->new IntSummaryStatistics()).accept(x?p.getZ():p.getX());
                cost+=space.risks(p,line.bit)*100000L;
            }
        }
        for (var span:slices.values()) cost+=span.getMax()-span.getMin();
        return cost;
    }

    // Rejoindre le coude à plat, puis alterner les volées sur deux colonnes.
    private Plan elbow(List<BlockPos> from,List<BlockPos> to,int side,int bend) {
        var lines=new ArrayList<Line>();
        var main=right(from.getFirst(),to.getFirst()).getCounterClockWise();
        var across=main.getClockWise();
        for (int bit=0;bit<config.width;bit++) {
            var p=from.get(bit);
            var end=to.get(bit);
            var delta=end.subtract(Objects.requireNonNull(p));
            int run=delta.getX()*main.getStepX()+delta.getZ()*main.getStepZ();
            int shift=delta.getX()*across.getStepX()+delta.getZ()*across.getStepZ();
            int rise=Math.abs(delta.getY());
            int flights=(rise+9)/10;
            boolean compact=bend<0;
            int landing=compact?2:3;
            int extra=run-rise-landing*(flights-1);
            if (rise==0 || extra<6 || Math.abs(shift)<2 || (long)run+Math.abs(shift)+cells>8190)
                return fail(bit,"path");
            int offset=(bit%2)*side;
            var path=new ArrayList<BlockPos>();
            path.add(p);
            int cross=bend==0?0:Math.min(Math.abs(shift)-2,Math.abs(bend))*Integer.signum(shift);
            if (cross!=0 && flights<2) return fail(bit,"path");
            int lead=shift+offset-cross;
            for (int j=0;j<Math.abs(lead);j++)
                path.add(p=p.relative(lead<0?across.getOpposite():across));
            for (int j=0;j<3;j++) path.add(p=p.relative(main));
            for (int f=0;f<flights;f++) {
                if (f>0) {
                    path.add(p=p.relative(main));
                    if (!compact && f==1) for (int j=0;j<Math.abs(cross);j++)
                        path.add(p=p.relative(cross<0?across.getOpposite():across));
                    for (int j=1;j<landing;j++) path.add(p=p.relative(main));
                }
                for (int j=f*rise/flights;j<(f+1)*rise/flights;j++) {
                    var q=p.relative(main).above(Integer.signum(delta.getY()));
                    if (!space.clear((delta.getY()>0?p:q).above())) return fail(bit,"path");
                    path.add(p=q);
                }
            }
            path.add(p=p.relative(main));
            int exit=(compact?cross:0)-offset;
            for (int j=0;j<Math.abs(exit);j++) path.add(p=p.relative(exit<0?across.getOpposite():across));
            for (int j=4;j<extra;j++) path.add(p=p.relative(main));
            if (!p.equals(end)) return fail(bit,"ports");
            for (var cell:path) if (space.cost(cell,bit)<0) return fail(bit,"path");
            var line=new Line(bit,path,new TreeMap<>());
            if (!claim(line,false)) return fail(bit,"contact");
            lines.add(line);
        }
        return finish(lines,true);
    }

    // Un coude avant et après la tour. Les deux passes du routeur inversent les axes.
    private void horizontal(List<BlockPos> path,BlockPos target) {
        for (int pass=0;pass<2;pass++) {
            boolean x=(pass==0)!=zFirst;
            var p=path.getLast();
            int delta=x?target.getX()-p.getX():target.getZ()-p.getZ();
            var dir=x?Direction.EAST:Direction.SOUTH;
            for (int i=1;i<=Math.abs(delta);i++) path.add(p.relative(dir,Integer.signum(delta)*i));
        }
    }

    // Ne conserver aucun état du monde entre ticks. Rejouer le meilleur essai
    // sur les blocs actuels avant de comparer les candidats suivants.
    private record VerticalKey(BlockPos a,BlockPos b,Config config,boolean zFirst,boolean coupling) {}
    private static final class VerticalCursor {
        final VerticalKey key;
        int visited,winner;
        BundleWork pending;
        Plan best;
        RouteSelection.Measurement scoring;
        RouteSelection.Metrics score;
        int valid;
        VerticalCursor(VerticalKey key) { this.key=key; }
    }

    private Plan vertical(BlockPos a,BlockPos b) {
        var slice=Slices.current();
        var cursor=slice==null?null:slice.vertical(new VerticalKey(a,b,config,zFirst,space.previewCoupling()));
        int attempt=0;
        int dy=b.getY()-a.getY();
        var foot=b.atY(a.getY());
        var middle=a.offset((b.getX()-a.getX())/2,0,(b.getZ()-a.getZ())/2);
        var anchors=new LinkedHashSet<>(List.of(a,foot,middle,new BlockPos(a.getX(),a.getY(),b.getZ()),
                new BlockPos(b.getX(),a.getY(),a.getZ())));
        Plan best=fail(0,"path");
        var mode=config.mode.ranked()?config.mode:Mode.SHORT;
        // Élargir le détour seulement si aucun palier plus proche ne convient.
        for (int radius:new int[]{0,5,-1,12,24,48}) {
            boolean split=radius<0;
            if (split) {
                if (dy<30 || a.equals(foot)) continue;
                anchors.clear();
                anchors.add(a);
            } else if (radius>0) {
                anchors.clear();
                for (var dir:X) anchors.add(middle.relative(Objects.requireNonNull(dir),radius));
            }
            for (var anchor:anchors) for (var direction:zFirst?Z:X) {
                Slices.checkCurrent();
                attempt++;
                if (slice!=null && cursor!=null) {
                    if (attempt<=cursor.visited) {
                        if (attempt!=cursor.winner) continue;
                        cursor.winner=0;
                    } else {
                        if (slice.remaining<=0) throw new Yield();
                        slice.remaining-=a.distManhattan(Objects.requireNonNull(b))+2*Math.abs(radius)+16;
                        cursor.visited=attempt;
                    }
                }
                var dir=Objects.requireNonNull(direction);
                var origin=Objects.requireNonNull(anchor);
                var trial=new BusPlanner(config,space,zFirst);
                if (a.equals(foot)) {
                    trial.access.add(a.relative(towerForward().getOpposite()));
                    trial.access.add(b.relative(towerForward()));
                }
                var path=new ArrayList<BlockPos>();
                path.add(a);
                horizontal(path,origin);
                var top=origin.atY(b.getY());
                if (split) {
                    var halfway=origin.above(dy/2);
                    var lower=ladder(origin,halfway,0,dir);
                    if (lower.isEmpty()) continue;
                    path.addAll(lower.subList(1,lower.size()));
                    origin=foot.atY(halfway.getY());
                    horizontal(path,origin);
                    top=origin.atY(b.getY());
                }
                var tower=dy>0?ladder(origin,top,0,dir):spiral(origin,top,0,dir.getClockWise(),dir);
                if (tower.isEmpty()) continue;
                path.addAll(tower.subList(1,tower.size()));
                horizontal(path,b);
                if (path.size()>capacity || path.stream().anyMatch(p->space.cost(p,0)<0)) continue;
                var line=new Line(0,path,new TreeMap<>());
                if (!trial.claim(line,false)) continue;
                var candidate=trial.finish(List.of(line),false);
                if (candidate.valid()) {
                    best=RouteSelection.choose(best,candidate,mode,space);
                    if (cursor!=null && best==candidate) cursor.winner=attempt;
                }
            }
            if (best.valid()) break;
        }
        return best;
    }

    // Générer une seule volée à l'origine. Les supports et les dégagements
    // réels sont vérifiés après translation, indépendamment pour chaque bit.
    private List<BlockPos> towerModel(int dy,@NonNull Direction forward,@NonNull Direction side,boolean solid) {
        return towerModel(dy,forward,side,solid,false);
    }

    private List<BlockPos> towerModel(int dy,@NonNull Direction forward,@NonNull Direction side,boolean solid,boolean turnBack) {
        var top=BlockPos.ZERO.above(dy);
        var model=new BusPlanner(config,new Space() {
            public boolean clear(BlockPos p) { return !solid || !p.equals(top.below()); }
            public int cost(BlockPos p,int bit) { return 1; }
            public int capacity() { return capacity; }
        },zFirst);
        return dy>0?model.ladder(BlockPos.ZERO,top,0,forward):model.spiral(BlockPos.ZERO,top,0,side,forward,turnBack);
    }

    private boolean clearLine(Line line) {
        var path=line.path;
        for (int i=0;i<path.size();i++) {
            var p=Objects.requireNonNull(path.get(i));
            if (space.cost(p,line.bit)<0) return false;
            if (i==0) continue;
            var prev=Objects.requireNonNull(path.get(i-1));
            if (p.getY()==prev.getY()) continue;
            var air=(p.getY()>prev.getY()?prev:p).above();
            if (!space.clear(air) && !(p.getY()>prev.getY() && space.glass(air))) return false;
        }
        return true;
    }

    private Plan stairs(BlockPos a,BlockPos b,boolean compact) {
        int dy=b.getY()-a.getY(), rise=Math.abs(dy);
        var side=right(a,b);
        var forward=side.getCounterClockWise();
        int run=Math.max(Math.abs(a.getX()-b.getX()),Math.abs(a.getZ()-b.getZ()));
        if (compact && config.width>1 && (config.start==Layout.UP || config.start==Layout.DOWN))
            return interleaved(a,b,side);
        int length=compact?12:8;
        int flights=(rise+length-1)/length;
        int spare=run-rise-2*(flights-1);
        if (spare<0 || !a.relative(forward,run).above(dy).equals(b)) return fail(0,"structure");
        var lines=new ArrayList<Line>();
        for (int bit=0;bit<config.width;bit++) {
            var p=port(a,config.start,bit,config,side);
            var path=new ArrayList<BlockPos>();
            path.add(p);
            for (int i=0;i<spare/2;i++) path.add(p=p.relative(forward));
            for (int f=0;f<flights;f++) {
                if (f>0) for (int j=0;j<2;j++) path.add(p=p.relative(forward));
                for (int i=f*rise/flights;i<(f+1)*rise/flights;i++)
                    path.add(p=p.relative(forward).above(Integer.signum(dy)));
            }
            while (path.size()<=run) path.add(p=p.relative(forward));
            var line=new Line(bit,path,new TreeMap<>());
            if (!clearLine(line) || !claim(line,false)) return fail(bit,"structure");
            lines.add(line);
        }
        return finish(lines,false);
    }

    // Décaler les coudes avant la tour. Pour les étages, sortir latéralement
    // sur des colonnes distinctes, puis revenir à la hauteur de chaque sortie.
    static final Space EMPTY_VOLUME=new Space() {
        public boolean clear(BlockPos p) { return true; }
        public int cost(BlockPos p,int bit) { return 1; }
    };

    // Un essai possède ses réservations. Un échec abandonne tout le groupe.
    private static final class BundleWork {
        final BusPlanner trial;
        final Electrical checks=new Electrical();
        final List<Line> lines=new ArrayList<>();
        List<BlockPos> model=List.of();
        List<BlockPos> upper=List.of();
        Line current;
        int position;
        int summit,exitAttempt;
        boolean mirrored;
        int used;
        BundleWork(BusPlanner trial) { this.trial=trial; }
    }

    private record Joint(int offset,int height,int exit,Direction axis,int stagger) {
        Joint(int offset,int height,int exit,Direction axis) { this(offset,height,exit,axis,0); }
        Joint(int offset,int height,int exit) { this(offset,height,exit,null); }
    }

    private Plan bundle(BlockPos a,BlockPos b,Joint joint,boolean stacked,BundleWork work) {
        int offset=joint.offset;
        boolean folded=joint.height<0;
        int dy=b.getY()-a.getY();
        int run=Math.max(Math.abs(a.getX()-b.getX()),Math.abs(a.getZ()-b.getZ()));
        var side=joint.axis!=null?joint.axis:run==0?towerForward().getClockWise():Objects.requireNonNull(right(a,b));
        var forward=side.getCounterClockWise();
        if (joint.axis!=null) run=(b.getX()-a.getX())*forward.getStepX()+(b.getZ()-a.getZ())*forward.getStepZ();
        int shift=(b.getX()-a.getX())*side.getStepX()+(b.getZ()-a.getZ())*side.getStepZ();
        boolean spread=joint.stagger==0 && dy<0 && config.width>1 && !stacked && (config.pitch==2 || shift!=0 || offset>0);
        int span=(config.width-1)*config.pitch;
        int distance=offset==0?run:offset<0?0:run+offset;
        if (shift!=0 || spread) distance=Math.max(distance,span+4+(spread?run:0)+Math.max(offset,0));
        boolean rear=offset<-1 && !stacked && dy>0;
        if (rear) distance=Math.min(offset,run-span-4);
        if (joint.axis!=null) distance=offset;
        if (stacked) distance=run+5+Math.abs(offset);
        if (joint.stagger!=0) distance=offset;
        // Deux approches et le retour central consomment au minimum
        // 4 × distance − run, avant les paliers et les voies décalées.
        if (folded && (4L*distance-run+Math.abs(shift)-dy+1)*config.width>capacity)
            return fail(0,"capacity");
        boolean turnBack=folded || joint.stagger!=0 && run==0 && shift==0;
        var face=turnBack?forward:rear?forward.getOpposite():dy<0 && distance>run?side:forward;
        var across=joint.stagger!=0?(joint.exit==0?side:side.getOpposite()):face==side?forward:zFirst?side.getOpposite():side;
        if (work.model.isEmpty()) {
            boolean solid=false;
            for (int i=0;i<config.width;i++) {
                var start=port(a,config.start,i,config,side);
                var end=port(b,config.end,i,config,side);
                if (!reserve(start,i) || !reserve(end,i)) return fail(i,"ports");
                if (distance==run && !space.clear(end.below()) && !space.glass(end.below())) solid=true;
            }
            if (folded) {
                work.upper=towerModel(dy-joint.height,forward.getOpposite(),across,false,true);
                if (work.upper.isEmpty()) return fail(0,"structure");
            } else if (joint.height>0) {
                work.upper=towerModel(dy-joint.height,forward,side,false);
                if (work.upper.isEmpty()) return fail(0,"structure");
            }
            work.model=towerModel(joint.height!=0?joint.height:dy,face,across,solid,turnBack);
            if (work.model.isEmpty()) return fail(0,"structure");
        }
        var model=work.model;
        var slice=Slices.current();
        if (slice!=null) slice.phase=2;
        int startCells=work.used;
        for (int bit=work.lines.size();bit<config.width;bit++) {
            Slices.checkCurrent();
            if (slice!=null && (space==EMPTY_VOLUME || space instanceof SectionRoute) && work.used>startCells
                    && (work.used-startCells>=384 || slice.timeUp())) slice.pauseLine(bit);
            if (work.current==null) {
                var start=port(a,config.start,bit,config,side);
                var end=port(b,config.end,bit,config,side);
                var path=new ArrayList<BlockPos>();
                path.add(start);
                int reach=distance+(bit%2)*joint.stagger+(dy<0 && stacked?4*(bit%3):0);
                var foot=start.relative(forward,reach);
                int lane=config.start==Layout.RIGHT || config.start.name().equals(side.name())?bit:config.width-1-bit;
                if (rear || joint.stagger!=0) {
                    walk(path,forward,reach);
                } else if (stacked) {
                    foot=foot.relative(side,Math.max(0,shift)+4+bit*3);
                    walk(path,side,Math.max(0,shift)+4+bit*3);
                    walk(path,forward,reach);
                } else {
                    foot=foot.relative(side,spread?Math.max(shift,0)+Math.max(0,6-config.pitch)*lane:shift);
                    if (!bend(path,foot,lane,side,0)) return fail(bit,"structure");
                }
                for (int j=1;j<model.size();j++) path.add(foot.offset(Objects.requireNonNull(model.get(j))));
                if (folded) {
                    // Les deux spirales font demi-tour. Le palier central repart
                    // en sens inverse, donc les pistes intérieures sont inversées.
                    var landing=end.relative(forward,-reach).atY(start.getY()+joint.height);
                    if (!bend(path,landing,config.width-1-lane,side.getOpposite(),0)) return fail(bit,"landing");
                    for (int j=1;j<work.upper.size();j++) path.add(landing.offset(Objects.requireNonNull(work.upper.get(j))));
                    walk(path,forward,reach);
                } else if (joint.height>0) {
                    // Le dernier point de chaque portion est le premier de la suivante.
                    // Ne le compter qu'une fois et garder ses deux voisins pour les relais.
                    var landing=end.relative(forward,joint.exit).atY(start.getY()+joint.height);
                    if (!bend(path,landing,lane,side,0)) return fail(bit,"structure");
                    for (int j=1;j<work.upper.size();j++) path.add(landing.offset(Objects.requireNonNull(work.upper.get(j))));
                    walk(path,forward,-joint.exit);
                } else if (rear) {
                    work.summit=path.size();
                    work.exitAttempt=0;
                    if (!bend(path,end,lane,side,0)) return fail(bit,"structure");
                } else if (spread) {
                    var tail=new ArrayList<BlockPos>();
                    tail.add(end);
                    if (!bend(tail,path.getLast(),lane,side,0)) return fail(bit,"structure");
                    for (int i=tail.size()-2;i>=0;i--) path.add(tail.get(i));
                } else {
                    walk(path,forward,run-reach);
                    if (stacked) walk(path,side,shift-Math.max(0,shift)-4-bit*3);
                }
                if ((work.used+=path.size())>capacity) return fail(bit,"capacity");
                if (!Objects.equals(path.getLast(),end)) return fail(bit,"structure");
                work.current=new Line(bit,path,new TreeMap<>());
                // L'entrée éteinte est estimée à 15. Régénérer avant la première
                // volée pour accepter aussi une ligne amont déjà atténuée.
                if (joint.stagger!=0) {
                    int launch=folded?Math.min(12,reach-1):1;
                    if (!work.current.straight(launch) || !space.relayAllowed(path.get(launch))) return fail(bit,"relay");
                    work.current.delays.put(launch,1);
                }
            }
            var line=work.current;
            while (work.position<line.path.size()) {
                if (slice!=null && (!(space instanceof BusWorld) || slice.calculation!=null)) slice.checkpoint(bit);
                int i=work.position;
                var p=line.path.get(i);
                boolean obstacle=space.cost(p,bit)<0;
                if (obstacle && !folded && joint.stagger!=0 && !work.mirrored) {
                    // Conserver les bits terminés et le raccord horizontal. Inverser
                    // seulement le sens d'enroulement autour de l'axe de cette piste.
                    int foot=distance+(bit%2)*joint.stagger;
                    if (i>foot && i<foot+model.size()-1) {
                        var path=line.path;
                        var center=path.get(foot);
                        for (int j=foot+1;j<i;j++) {
                            var q=path.get(j);
                            occupied.remove(q);
                            lanes.remove(q);
                            if (q.getY()<path.get(j-1).getY()) headroom.remove(q.above());
                        }
                        for (int j=1;j<model.size();j++) {
                            var q=Objects.requireNonNull(model.get(j));
                            int lateral=q.getX()*side.getStepX()+q.getZ()*side.getStepZ();
                            path.set(foot+j,center.offset(q).relative(side,-2*lateral));
                        }
                        work.mirrored=true;
                        work.position=foot+1;
                        continue;
                    }
                }
                if (obstacle || !claimCell(line,i)) {
                    if (joint.stagger!=0) return fail(bit,obstacle?"obstacle":"clearance");
                    // Au-dessus de la tour, seul le raccord plat change. Conserver les
                    // autres bits et toutes les réservations jusqu'au sommet inclus.
                    if (joint.axis==null || !rear || i<work.summit || work.exitAttempt>=2)
                        return fail(bit,"structure");
                    var path=line.path;
                    for (int j=work.summit;j<i;j++) {
                        occupied.remove(path.get(j));
                        lanes.remove(path.get(j));
                    }
                    var end=path.getLast();
                    path.subList(work.summit,path.size()).clear();
                    int lane=config.start.name().equals(side.name())?bit:config.width-1-bit;
                    if (!bend(path,end,lane,side,++work.exitAttempt==1?-2:2)) return fail(bit,"structure");
                    work.position=work.summit;
                    continue;
                }
                if (i>0) {
                    var prev=line.path.get(i-1);
                    if (p.getY()!=prev.getY()) {
                        var air=(p.getY()>prev.getY()?prev:p).above();
                        if (!space.clear(air) && !(p.getY()>prev.getY() && space.glass(air))) return fail(bit,"structure");
                    }
                }
                work.position++;
            }
            work.lines.add(line);
            work.mirrored=false;
            work.current=null;
            work.position=0;
        }
        if (slice!=null) slice.phase=4;
        long start=slice==null?0:System.nanoTime();
        try {
            return finish(work.lines,false,joint.stagger!=0?Math.max(2,config.minOutput):config.minOutput,
                    work.checks,slice!=null && (!(space instanceof BusWorld) || slice.calculation!=null)?slice:null);
        } finally {
            if (slice!=null) slice.electricalNanos+=System.nanoTime()-start;
        }
    }

    private static void walk(List<BlockPos> path,@NonNull Direction dir,int steps) {
        for (int i=0;i<Math.abs(steps);i++) path.add(path.getLast().relative(dir,Integer.signum(steps)));
    }

    Plan structures(BlockPos a,BlockPos b,Vertical style) {
        boolean stacked=config.width>1 && (config.start==Layout.UP || config.start==Layout.DOWN);
        boolean transverse=config.width>1 && !stacked && config.start!=Layout.RIGHT && config.start!=Layout.MATRIX
                && (a.getX()!=b.getX() || a.getZ()!=b.getZ())
                && towerForward().getAxis()==right(a,b).getAxis();
        boolean offsetDescent=b.getY()<=a.getY()-15 && a.getX()!=b.getX() && a.getZ()!=b.getZ();
        if (config.width>1 && config.start==Layout.MATRIX || transverse &&
                (style==Vertical.STAIR || style==Vertical.COMPACT || b.getY()<=a.getY() && !offsetDescent))
            return fail(0,"structurePorts");
        if (style==Vertical.STAIR || style==Vertical.COMPACT) return stairs(a,b,style==Vertical.COMPACT);
        var slice=Slices.current();
        var cursor=slice==null?null:slice.vertical(new VerticalKey(a,b,config,zFirst,space.previewCoupling()));
        int attempt=0;
        int span=(config.width-1)*config.pitch;
        int[] offsets=!stacked && b.getY()>a.getY() && config.width>1
                ?new int[]{0,-1,5,span+5,span+12,span+24,-5,-12,-24,-48}
                :new int[]{0,-1,5,span+5,span+12,span+24};
        var joints=new ArrayList<Joint>();
        int rise=b.getY()-a.getY();
        int corridor=Math.max(Math.abs(a.getX()-b.getX()),Math.abs(a.getZ()-b.getZ()));
        // Ports superposés : conserver l'axe des bits et revenir vers B
        // au dernier tour au lieu de déployer chaque piste sur six blocs.
        if (corridor==0 && rise<=-6 && config.pitch==2 && config.mode==Mode.COMPACT && config.width>1 && !stacked) {
            var row=towerForward().getClockWise();
            for (int reach:new int[]{2,4,8}) {
                for (int gap:new int[]{2,3,4,5}) {
                    for (var axis:List.of(row,row.getOpposite())) {
                        if (config.start==Layout.RIGHT && axis!=row) continue;
                        for (int mirror=0;mirror<2;mirror++)
                            joints.add(new Joint(reach,0,mirror,axis,gap));
                    }
                }
            }
        }
        // Deux rangées décalées dans le couloir A–B. Chaque spirale emprunte
        // une colonne latérale, sans écarter les ports ni inverser les bits.
        if (rise<=-15 && !stacked && !transverse && config.width>1 && config.pitch==2
                && corridor>=8 && (a.getX()==b.getX() || a.getZ()==b.getZ())) {
            for (int gap:new int[]{5,6,4}) {
                if (gap>corridor-4) continue;
                int first=(corridor-gap)/2;
                for (int mirror=0;mirror<2;mirror++) {
                    joints.add(new Joint(first,0,mirror,null,gap));
                    joints.add(new Joint(corridor-first,0,mirror,null,-gap));
                }
            }
        }
        // Projeter le déplacement sur la normale de la rangée réelle, y
        // compris quand le décalage transversal domine la distance A–B.
        if (offsetDescent && config.width>1 && !stacked) {
            var row=config.start==Layout.RIGHT?right(a,b):towerForward().getClockWise();
            for (int margin:new int[]{8,14,24}) {
                for (var axis:List.of(row,row.getOpposite())) {
                    if (config.start==Layout.RIGHT && axis!=row) continue;
                    var dir=axis.getCounterClockWise();
                    int run=(b.getX()-a.getX())*dir.getStepX()+(b.getZ()-a.getZ())*dir.getStepZ();
                    int reach=Math.max(4,Math.floorDiv(span+margin+run+1,2));
                    for (int level:new LinkedHashSet<>(List.of(-rise/2,18,-rise-18))) {
                        if (level<6 || -rise-level<6) continue;
                        for (int mirror=0;mirror<2;mirror++)
                            joints.add(new Joint(reach,-level,mirror,axis,6));
                    }
                }
            }
        }
        int paired=joints.size();
        var state=cursor==null?new VerticalCursor(new VerticalKey(a,b,config,zFirst,space.previewCoupling())):cursor;
        if (transverse && rise>0) {
            // L'axe de la rangée est explicite. Projeter le déplacement sur sa
            // normale et comparer les deux côtés, avec le coude en bas ou en haut.
            var row=towerForward().getClockWise();
            for (int margin:new int[]{6,10,18,30,50}) {
                for (var axis:List.of(row,row.getOpposite())) {
                    var dir=axis.getCounterClockWise();
                    int run=(b.getX()-a.getX())*dir.getStepX()+(b.getZ()-a.getZ())*dir.getStepZ();
                    int reach=span+margin;
                    joints.add(new Joint(Math.max(reach,run+2),0,0,axis));
                    joints.add(new Joint(Math.min(run-reach,-2),0,0,axis));
                }
            }
            joints.sort(Comparator.comparingInt(j->{
                var dir=j.axis.getCounterClockWise();
                int run=(b.getX()-a.getX())*dir.getStepX()+(b.getZ()-a.getZ())*dir.getStepZ();
                return Math.abs(j.offset)+Math.abs(run-j.offset);
            }));
        } else if (!transverse) for (int offset:offsets) joints.add(new Joint(offset,0,0));
        if (!transverse && !stacked && config.width>1 && rise>=36) {
            for (int height:new int[]{rise/2,rise/3,2*rise/3})
                for (int entry:new int[]{-12,-24}) for (int exit:new int[]{12,24})
                    joints.add(new Joint(entry,height,exit));
        }
        for (var joint:joints) {
            if (++attempt<=state.visited) continue;
            if (state.best!=null && (attempt>paired || state.valid>=3)) break;
            var work=cursor!=null && cursor.pending!=null?cursor.pending:new BundleWork(new BusPlanner(config,space,zFirst));
            if (cursor!=null && slice!=null && (!(space instanceof BusWorld) || slice.calculation!=null)) cursor.pending=work;
            var result=state.scoring==null?work.trial.bundle(a,b,joint,stacked,work):state.scoring.plan;
            if (cursor!=null) cursor.pending=null;
            if (result.reason.equals("ports")) return result;
            if (result.valid()) {
                if (joint.stagger==0) return result;
                if (slice!=null) slice.phase=3;
                if (state.scoring==null) state.scoring=new RouteSelection.Measurement(result);
                long start=slice==null?0:System.nanoTime();
                RouteSelection.Metrics metrics;
                try {
                    metrics=state.scoring.advance(space,slice);
                } finally {
                    if (slice!=null) slice.scoringNanos+=System.nanoTime()-start;
                }
                state.scoring=null;
                state.valid++;
                int order=state.score==null?-1:metrics.compare(state.score,config.mode.ranked()?config.mode:Mode.BALANCED);
                if (order<0 || order==0 && RouteSelection.compareGeometry(result,state.best)<0) {
                    state.best=result;
                    state.score=metrics;
                }
            } else if (slice!=null) slice.reject(result.reason);
            if (cursor!=null && slice!=null) {
                cursor.visited=attempt;
                if (attempt<joints.size() && slice.timeUp()) throw new Yield();
            }
        }
        return state.best==null?fail(0,"structure"):state.best;
    }

    Plan plan(BlockPos a,BlockPos b,BlockPos via) {
        int dy=b.getY()-a.getY();
        var style=config.structure(dy);
        if (style!=Vertical.AUTO && (via!=null || config.split() || config.branch!=null
                || !config.stairs || config.start!=config.end)) return fail(0,"structurePorts");
        if (config.split()) {
            if (config.valid() && config.alternating && config.outlets.size()==1 && config.stairs
                    && config.start==Layout.RIGHT && config.end==Layout.RIGHT && via==null
                    && a.getY()==b.getY() && (a.getX()==b.getX() || a.getZ()==b.getZ())) {
                for (int upper=1;upper>=0;upper--) {
                    var overpass=new BusPlanner(config,space,zFirst).crossing(a,b,upper);
                    if (overpass.valid()) return overpass;
                }
            }
            return compute(a,b,via);
        }
        int dx=Math.abs(a.getX()-b.getX()), dz=Math.abs(a.getZ()-b.getZ());
        int rise=Math.abs(b.getY()-a.getY());
        if (config.valid() && config.stairs && config.branch==null && via==null && config.start==config.end
                && (style!=Vertical.AUTO || config.width>1 && rise>14 && rise>Math.max(dx,dz)
                    && (config.mode==Mode.AUTO || config.mode==Mode.COMPACT || config.mode==Mode.SYNC || dy<0 && (config.mode.ranked() || config.mode==Mode.FIXED)))) {
            if (minimumCells(a,b)*config.width>capacity) return fail(0,"capacity");
            var group=structures(a,b,style);
            if (group.valid()) return group;
            if (style!=Vertical.AUTO) return fail(group.failed,group.reason.equals("relay")?"structure":group.reason);
        }
        if (config.valid() && config.width==1 && config.stairs && config.branch==null && via==null
                && rise>14 && rise>Math.max(dx,dz) && minimumCells(a,b)<=capacity
                && (config.mode==Mode.AUTO || config.mode==Mode.COMPACT || config.mode==Mode.SYNC)) {
            var composed=vertical(a,b);
            if (composed.valid()) return composed;
        }
        if (config.valid() && config.width>1 && config.stairs && config.branch==null && via==null
                && config.start==config.end && (config.start==Layout.UP || config.start==Layout.DOWN)
                && Math.min(dx,dz)<=1 && rise>0 && Math.max(dx,dz)>=rise+2 && (long)(dx+dz+1)*config.width<=capacity
                && (config.mode==Mode.AUTO || config.mode==Mode.COMPACT || config.mode==Mode.SYNC)) {
            var side=right(a,b);
            for (var dir:List.of(side,side.getOpposite())) {
                var ramp=new BusPlanner(config,space,zFirst).interleaved(a,b,dir);
                if (ramp.valid()) return ramp;
            }
        }
        if (config.valid() && config.stairs && config.branch==null && via==null
                && config.start==config.end && (config.start==Layout.RIGHT
                    || config.start==oppositeSide(a,b))
                && dx>0 && dz>0 && b.getY()-a.getY()>Math.max(dx,dz)) {
            for (int offset:new int[]{0,-1,1,-2,2}) {
                var ramp=new BusPlanner(config,space,zFirst).compute(a,b,null,true,offset,offset);
                if (ramp.valid()) return ramp;
                if (ramp.reason.equals("budget")) break;
            }
        }
        if (config.valid() && config.width>1 && config.start==Layout.RIGHT && config.end==Layout.RIGHT
                && config.branch==null && config.mode!=Mode.ECONOMY && a.getY()==b.getY()
                && (via==null ? a.getX()!=b.getX() && a.getZ()!=b.getZ() : via.getY()==a.getY())) {
            // Un détour entre deux murs peut demander de tourner plus tôt à l'aller
            // et plus tard au retour. Borner les essais avant la recherche générale.
            for (int offset:new int[]{0,-1,1,-2,2,-3,3,-4,4}) {
                var candidate=new BusPlanner(config,space,zFirst);
                var bends=candidate.compute(a,b,via,true,offset,via==null?offset:-offset);
                if (bends.valid()) return bends;
                if (bends.reason.equals("budget")) break;
                if (via!=null && offset!=0) {
                    var same=new BusPlanner(config,space,zFirst).compute(a,b,via,true,offset,offset);
                    if (same.valid()) return same;
                }
            }
        }
        if (via==null && config.width>1 && config.branch==null && config.start==config.end && a.getY()==b.getY()
                && (a.getX()==b.getX() || a.getZ()==b.getZ()) && !a.equals(b)
                && config.mode!=Mode.ECONOMY && (config.start==Layout.RIGHT || config.start==Layout.UP || config.start==Layout.DOWN)) {
            var bypass=bypass(a,b);
            if (bypass!=null) return bypass;
        }
        var result=compute(a,b,via);
        // Libérer les pistes déjà tracées et réserver en premier la plus contrainte.
        if (!result.valid() && result.failed>0 && config.branch==null
                && Set.of("path","contact","budget","relay").contains(result.reason)) {
            var retry=new BusPlanner(config,space,zFirst);
            retry.priorityBit=result.failed;
            var alternate=retry.compute(a,b,via);
            if (alternate.valid()) return alternate;
        }
        // Une rampe peut manquer de paliers pour les relais. Essayer de longer l’obstacle.
        if (result.reason.equals("relay") && config.stairs && a.getY()==b.getY()
                && config.start==config.end && (via==null || via.getY()==a.getY())
                && (config.branch==null || config.branch.getY()==a.getY())) {
            var detour=new BusPlanner(config,space,zFirst,true).compute(a,b,via);
            if (detour.valid()) return detour;
        }
        return result;
    }

    // Deux groupes contournent un obstacle puis retrouvent leur ordre.
    private Plan bypass(BlockPos a,BlockPos b) {
        int run=a.distManhattan(Objects.requireNonNull(b));
        if (run<8 || (long)(run+1)*config.width>capacity) return null;
        var side=right(a,b);
        var forward=side.getCounterClockWise();
        for (int shift=0;shift<=Math.min(12,config.width*config.pitch);shift++) {
            var candidate=new BusPlanner(config,space,zFirst);
            var lines=new ArrayList<Line>();
            for (int bit=0;bit<config.width;bit++) {
                var origin=port(a,config.start,bit,config,side);
                var dir=bit<config.width/2?side.getOpposite():side;
                int lead=2+(config.start==Layout.RIGHT?Math.min(bit,config.width-1-bit)*config.pitch:0);
                if (shift>0 && 2*lead+2>run) break;
                var path=new ArrayList<BlockPos>();
                path.add(origin);
                for (int i=0;i<run;i++) {
                    if (i==lead || i==run-lead) for (int n=0;n<shift;n++)
                        path.add(path.getLast().relative(i==lead?Objects.requireNonNull(dir):dir.getOpposite()));
                    path.add(path.getLast().relative(forward));
                }
                if (!Objects.equals(path.getLast(),port(b,config.end,bit,config,side))) break;
                var line=new Line(bit,path,new TreeMap<>());
                if (path.stream().anyMatch(p->space.cost(p,line.bit)<0 || space.risks(p,line.bit)>0)
                        || !candidate.claim(line,false)) break;
                lines.add(line);
            }
            if (lines.size()==config.width) {
                var result=candidate.finish(lines,false);
                if (result.valid()) return result;
            }
        }
        return null;
    }

    private Plan compute(BlockPos a,BlockPos b,BlockPos via) {
        return compute(a,b,via,false,0,0);
    }

    // Sans déplacement horizontal, l’axe des bits indique la droite du montage.
    private @NonNull Direction towerForward() {
        return switch(config.start) {
            case NORTH, EAST, SOUTH, WEST -> Direction.valueOf(Objects.requireNonNull(config.start.name())).getCounterClockWise();
            default -> Direction.EAST;
        };
    }

    private Plan compute(BlockPos a,BlockPos b,BlockPos via,boolean parallel,int offset,int exitOffset) {
        if (!config.valid() || a.equals(Objects.requireNonNull(b))) return fail(0,"markers");
        var right=right(a,b);
        if (config.branch==null && config.start==config.end && a.getX()==b.getX() && a.getZ()==b.getZ()
                && config.start!=Layout.UP && config.start!=Layout.DOWN && config.start!=Layout.MATRIX) {
            var facing=towerForward();
            for (int bit=0;bit<config.width;bit++) {
                access.add(port(a,config.start,bit,config,right).relative(facing.getOpposite()));
                access.add(port(b,config.end,bit,config,right).relative(facing));
            }
        }
        for (int bit=0;bit<config.width;bit++) {
            if (!reserve(port(a,config.start,bit,config,right),bit)
                    || !reserve(config.output(b,bit,right),bit)
                    || config.copies(bit) && !reserve(config.copyPort(bit,right),bit))
                return fail(bit,"ports");
        }
        var lines=new ArrayList<Line>();
        for(int index=0;index<config.width;index++) {
            int bit=priorityBit<0?index:index==0?priorityBit:index<=priorityBit?index-1:index;
            var from=port(a,config.start,bit,config,right);
            var to=config.output(b,bit,right);
            BlockPos middle=via==null ? null : port(via,config.start,bit,config,right);
            List<BlockPos> path;
            if (parallel) {
                path=new ArrayList<>();
                path.add(from);
                if (middle!=null && !bend(path,middle,bit,right,offset)) return fail(bit,"path");
                if (to.getY()>from.getY()) {
                    if (!risingBend(path,to,bit,right,exitOffset)) return fail(bit,"path");
                } else if (!bend(path,to,bit,right,exitOffset)) return fail(bit,"path");
                for (var p:path) if (blocked(p,bit,null) || space.cost(p,bit)<0) return fail(bit,"path");
            } else if (middle==null || Objects.equals(middle,from) || Objects.equals(middle,to)) {
                path=bit>0 && !config.split() ? adapter(a,b,bit,right) : List.of();
                if (path.isEmpty()) path=search(from,to,bit,false);
            }
            else {
                path=search(from,middle,bit,false);
                if (!path.isEmpty()) {
                    var tail=search(middle,to,bit,false);
                    if (tail.isEmpty()) path=List.of();
                    else path.addAll(tail.subList(1,tail.size()));
                }
            }
            if (path.size()<2) return fail(bit,budget<=0?"budget":"path");
            var line=new Line(bit,path,new TreeMap<>());
            if (!claim(line,false)) return fail(bit,"contact");
            if (!config.copies(bit)) {
                lines.add(line);
                continue;
            }
            var destination=config.copyPort(bit,right);
            int fork=via==null?junction(line,destination):0;
            var tail=branchPath(line.path.get(fork),destination,bit);
            if (tail.isEmpty() && fork>0 && budget>0) {
                fork=0;
                tail=branchPath(from,destination,bit);
            }
            if (tail.size()<3) return fail(bit,budget<=0?"budget":tail.isEmpty()?"path":"isolation");
            if (!claim(new Line(bit,tail,new TreeMap<>()),true)) return fail(bit,"contact");
            var joined=new ArrayList<>(line.path.subList(0,fork));
            joined.addAll(tail);
            lines.add(new Line(bit,path,line.delays,fork,false));
            lines.add(new Line(bit,joined,new TreeMap<>(),fork,true));
        }
        if (priorityBit>=0) lines.sort(Comparator.comparingInt(line->line.bit()));
        return finish(lines,false);
    }

    // Les deux demi-bus se croisent à deux hauteurs, sans partager de support.
    private Plan crossing(BlockPos a,BlockPos b,int upper) {
        var right=right(a,b);
        var forward=right.getCounterClockWise();
        int run=a.distManhattan(Objects.requireNonNull(b));
        int pitch=config.pitch;
        int offset=3+(config.count(0)-1)*pitch;
        if (run<offset+3) return fail(0,"path");
        if ((long)run*config.width>capacity) return fail(0,"capacity");
        var lines=new ArrayList<Line>();
        for (int bit=0;bit<config.width;bit++) {
            int group=bit%2;
            var from=port(a,Layout.RIGHT,bit,config,right);
            var to=config.output(b,bit,right);
            var turn=group==0?3+bit/2*pitch:run-3-bit/2*pitch;
            int shift=to.distManhattan(from.relative(forward,run));
            var across=Objects.requireNonNull(group==0?right.getOpposite():right);
            if (shift>capacity || !Objects.equals(from.relative(forward,run).relative(across,shift),to)
                    || group==upper && config.finish(bit).material==Material.GLASS) return fail(bit,"path");
            var path=new ArrayList<BlockPos>();
            for (int i=0;i<=run;i++) {
                int height=group==upper?Math.min(2,Math.min(i,run-i)):0;
                var p=from.relative(forward,i).above(height);
                if (i<=turn) path.add(p);
                if (i==turn) for (int j=1;j<=shift;j++) path.add(p.relative(across,j));
                if (i>turn) path.add(p.relative(across,shift));
            }
            if ((cells+=path.size())>capacity) return fail(bit,"capacity");
            for (int i=0;i<path.size();i++) {
                var cell=path.get(i);
                if (space.cost(cell,bit)<0) return fail(bit,"path");
                if (i>0 && cell.getY()!=path.get(i-1).getY()) {
                    var lower=cell.getY()<path.get(i-1).getY()?cell:path.get(i-1);
                    if (!space.clear(lower.above())) return fail(bit,"path");
                }
            }
            var line=new Line(bit,path,new TreeMap<>());
            if (!claim(line,false)) return fail(bit,"contact");
            lines.add(line);
        }
        cells=0;
        return finish(lines,false);
    }

    // Deux colonnes décalées d'un étage. Un palier de deux pas ménage le relais.
    private Plan interleaved(BlockPos a,BlockPos b,Direction side) {
        int dy=b.getY()-a.getY(), rise=Math.abs(dy);
        int run=Math.max(Math.abs(a.getX()-b.getX()),Math.abs(a.getZ()-b.getZ()));
        int flights=(rise+11)/12, spare=run-rise-2*flights;
        // Sur laine ou béton, le relais alimente directement le bloc de la marche suivante.
        boolean shortLanding=spare<0 && dy>0 && rise>=14 && rise<=25 && run==rise+3;
        if (shortLanding) { flights=2;spare=0; }
        if (spare<0) return fail(0,"relay");
        var forward=right(a,b).getCounterClockWise();
        var foot=a.relative(forward,run).atY(b.getY());
        boolean staggered=!Objects.equals(foot,b);
        if (staggered && !Objects.equals(foot.relative(Objects.requireNonNull(side)),b)) return fail(0,"ports");
        var lines=new ArrayList<Line>();
        for (int bit=0;bit<config.width;bit++) {
            var path=new ArrayList<BlockPos>();
            var p=port(a,config.start,bit,config,side);
            path.add(p);
            boolean shifted=((bit&1)!=0)^staggered;
            if (shifted) path.add(p=p.relative(Objects.requireNonNull(side)));
            int relay=-1;
            int lead=1+spare/2;
            for (int i=0;i<lead;i++) path.add(p=p.relative(forward));
            for (int f=0;f<flights;f++) {
                int steps=shortLanding?(f==0?rise-13:13):(f+1)*rise/flights-f*rise/flights;
                for (int i=0;i<steps;i++) {
                    var q=p.relative(forward).above(Integer.signum(dy));
                    if (!space.clear((dy>0?p:q).above())) return fail(bit,"path");
                    path.add(p=q);
                }
                int flatSteps=f+1==flights?1+spare-spare/2:shortLanding?1:2;
                if (shortLanding && f==0) relay=path.size();
                for (int i=0;i<flatSteps;i++) path.add(p=p.relative(forward));
            }
            if ((bit&1)!=0) path.add(p=p.relative(staggered?Objects.requireNonNull(side):side.getOpposite()));
            if (!Objects.equals(p,port(b,config.end,bit,config,side))) return fail(bit,"ports");
            // Keep the sideways jog off existing port dust. Otherwise the line can
            // run back along its own load and hide the downstream repeater.
            if (!staggered && shifted && (!space.relayAllowed(path.getFirst()) || !space.relayAllowed(p))) {
                int tail=1+spare-spare/2;
                if (lead<2 || tail<2) return fail(bit,"relay");
                int inset=Math.min(2,Math.min(lead,tail)-1);
                var start=path.getFirst();
                for (int j=1;j<=inset;j++) {
                    path.set(j,start.relative(forward,j));
                    path.set(path.size()-1-j,p.relative(forward,-j));
                }
            }
            for (var cell:path) if (space.cost(cell,bit)<0) return fail(bit,"path");
            var line=new Line(bit,path,new TreeMap<>());
            if (relay>=0) {
                if (!space.relayAllowed(path.get(relay)) || config.finish(bit).material==Material.GLASS || space.glass(path.get(relay+1).below()))
                    return fail(bit,"relay");
                line.delays.put(relay,1);
            }
            if (!claim(line,false)) return fail(bit,"contact");
            lines.add(line);
        }
        return finish(lines,true);
    }

    Plan finish(List<Line> lines,boolean woven) {
        return finish(lines,woven,config.minOutput,new Electrical(),null);
    }

    // Une ligne terminée a déjà consommé sa capacité et reçu ses relais.
    // Les deux passes reprennent avant la première ligne encore intacte.
    private static final class Electrical {
        int powered,balanced,input,b,c;
    }

    private Plan finish(List<Line> lines,boolean woven,int minimumOutput,Electrical state,Slices slice) {
        // C suit immédiatement B et reçoit la même entrée, même si le T est en A.
        int input=state.input;
        for (;state.powered<lines.size();state.powered++) {
            var line=lines.get(state.powered);
            if (slice!=null) slice.checkpoint(line.bit);
            var path=line.path;
            int bit=line.bit;
            if ((cells+=path.size())>capacity) return fail(bit,"capacity");
            if (!line.copy) input=space.inputPower(line);
            if (input<1) return fail(bit,"input");
            int start=0, reach=input;
            if (line.fork>=0) {
                // Même géométrie et mêmes crans sur les deux vues du tronc.
                int fork=line.fork;
                while (fork-start>=reach) {
                    int relay=relayBefore(line,start,Math.min(fork-1,start+reach));
                    if (relay<=start) return fail(bit,"relay");
                    line.delays.put(relay,1);
                    start=relay+1;
                    reach=15;
                }
                int remaining=reach-(fork-start);
                // Un relais orienté sur chaque bras bloque le retour depuis B ou C.
                int isolation=relayBefore(line,fork,Math.min(fork+remaining,path.size()-2));
                if (isolation<=fork) return fail(bit,"isolation");
                line.delays.put(isolation,1);
                start=isolation+1;
                reach=15;
            } else if (!line.delays.isEmpty()) {
                int preset=line.delays.keySet().iterator().next();
                if (preset>reach) return fail(bit,"relay");
                start=preset+1;
                reach=15;
            }
            while (path.size()-start>reach) {
                int i=relayBefore(line,start,Math.min(start+reach,path.size()-2));
                if (i<=start) return fail(bit,"relay");
                line.delays.put(i,1);
                start=i+1;
                reach=15;
            }
            int load=space.downstream(line);
            if (load>15) return fail(bit,"downstream");
            if (!line.ensureOutput(input,Math.max(minimumOutput,load),space))
                return fail(bit,load>minimumOutput?"downstreamRelay":"power");
            if (config.branch==null && !woven)
                line.earlierInput(Math.max(minimumOutput,load),space);
            state.input=input;
            if (line.copy) state.c=Math.max(state.c,line.ticks());
            else state.b=Math.max(state.b,line.ticks());
        }
        boolean sync=config.branch!=null || config.sync || config.mode==Mode.SYNC;
        int b=state.b,c=state.c;
        for (;state.balanced<lines.size();state.balanced++) {
            var line=lines.get(state.balanced);
            if (slice!=null) slice.checkpoint(line.bit);
            int target=config.copy.independent()?(line.copy?c:b):Math.max(b,c);
            if (sync && (!line.balance(target,space) || line.ticks()!=target)) return fail(line.bit,"sync");
            if (!line.copy) input=space.inputPower(line);
            if (line.outputPower(input)<Math.max(minimumOutput,space.downstream(line))) return fail(line.bit,"power");
            state.input=input;
        }
        // La prévisualisation ne place le tronc qu'une fois.
        for(int i=1;i<lines.size();i++) {
            var arm=lines.get(i);
            if (!arm.copy) continue;
            var trunk=lines.get(i-1);
            for (int j=0;j<=arm.fork;j++)
                if (!Objects.equals(trunk.delays.get(j),arm.delays.get(j))) return fail(arm.bit,"sync");
        }
        return new Plan(List.copyOf(lines),-1,woven?"interleaved":"");
    }

    private int relayBefore(Line line,int start,int i) {
        while (i>start && (!line.straight(i) || !space.relayAllowed(line.path.get(i)))) i--;
        return i;
    }

    private Plan fail(int bit,String reason) { return new Plan(List.of(),bit,reason); }

    // Dans un coude, la piste intérieure tourne en premier. Garder les deux
    // extrémités droites pour le raccordement et la traversée du passage.
    private boolean bend(List<BlockPos> path,BlockPos end,int bit,Direction right,int turnOffset) {
        var forward=right.getCounterClockWise();
        var delta=end.subtract(Objects.requireNonNull(path.getLast()));
        int run=delta.getX()*forward.getStepX()+delta.getZ()*forward.getStepZ();
        int shift=delta.getX()*right.getStepX()+delta.getZ()*right.getStepZ();
        int span=(config.width-1)*config.pitch;
        if (run<0 || shift!=0 && run<span+4 || (long)run+Math.abs(shift)+path.size()+cells>capacity) return false;
        int row=shift>0 ? config.width-1-bit : bit;
        int turn=shift==0 ? -1 : Math.clamp((run-span)/2+turnOffset,2,run-span-2)+row*config.pitch;
        var side=shift>0?right:right.getOpposite();
        for (int i=0;i<run;i++) {
            if (i==turn) for (int j=0;j<Math.abs(shift);j++) path.add(path.getLast().relative(side));
            path.add(path.getLast().relative(forward));
        }
        return path.getLast().equals(end);
    }
    // Décaler les pistes à plat avant de monter. Si les coudes manquent
    // de place, prolonger le pied du bus et revenir vers B en haut.
    private boolean risingBend(List<BlockPos> path,BlockPos end,int bit,Direction right,int offset) {
        var forward=right.getCounterClockWise();
        var start=path.getFirst();
        int run=Math.max(Math.abs(start.getX()-end.getX()),Math.abs(start.getZ()-end.getZ()));
        int extra=Math.max(0,(config.width-1)*config.pitch+4-run);
        var top=end.relative(forward,extra);
        // Gagner un niveau avant le premier coude pour franchir les fils sous le bus.
        boolean lift=end.getY()-start.getY()>7;
        var foot=top.atY(start.getY()+(lift?1:0));
        if (lift) path.set(0,start.above());
        int lane=config.start==Layout.RIGHT?bit:config.width-1-bit;
        if (!bend(path,foot,lane,right,offset)) return false;
        if (lift) {
            path.set(0,start);
            if (!space.clear(start.above())) return false;
        }
        var climb=ladder(foot,top,bit,forward);
        if (climb.isEmpty()) return false;
        path.addAll(climb.subList(1,climb.size()));
        for (int i=1;i<=extra;i++) path.add(top.relative(forward.getOpposite(),i));
        return true;
    }

    // Sur une ligne droite, une dérivation perpendiculaire économise le préfixe A → jonction.
    private int junction(Line main,BlockPos end) {
        var path=main.path;
        var a=path.getFirst();
        var b=path.getLast();
        if (a.getY()!=b.getY() || (a.getX()!=b.getX() && a.getZ()!=b.getZ())
                || a.distManhattan(Objects.requireNonNull(b))+1!=path.size()) return 0;
        for (int i=1;i<path.size()-2;i++) {
            var p=path.get(i);
            if ((a.getX()!=b.getX()?p.getX()==end.getX():p.getZ()==end.getZ())
                    && Math.abs(p.getX()-end.getX())+Math.abs(p.getZ()-end.getZ())>=2) return i;
        }
        return 0;
    }

    private List<BlockPos> branchPath(BlockPos start,BlockPos end,int bit) {
        int dx=end.getX()-start.getX(),dz=end.getZ()-start.getZ();
        int run=Math.abs(dx)+Math.abs(dz),rise=end.getY()-start.getY();
        int height=Math.abs(rise);
        if ((dx==0 || dz==0) && run>=2 && run<capacity && (height==0 || config.stairs && !flat)) {
            var forward=right(start,end).getCounterClockWise();
            // Espacer le début des volées sur une extraction verticale compactée.
            int lead=height==0?0:2+2*config.copy.slot(bit);
            int flats=height==0?0:2*((height-1)/10);
            if (lead+height+flats<=run) {
                var path=new ArrayList<BlockPos>();
                path.add(start);
                for (int i=1;i<=run;i++) {
                    int n=Math.max(0,i-lead);
                    int climbed=Math.min(height,10*(n/12)+Math.min(10,n%12));
                    path.add(start.relative(forward,i).above(Integer.signum(rise)*climbed));
                }
                if (reusable(path,bit,true)) return path;
            }
        }
        return search(start,end,bit,true);
    }

    private boolean reserve(BlockPos p,int bit) { return ports.putIfAbsent(p,bit)==null; }

    private boolean blocked(BlockPos p,int bit,BlockPos allowed) {
        if (access.contains(p) || access.contains(p.below())) return true;
        if (headroom.contains(p) || headroom.contains(p.below())) return true;
        for(int y=-1;y<=1;y++) {
            var q=p.above(y);
            if (occupied.contains(q) || ports.getOrDefault(q,bit)!=bit) return true;
            for(var d:X) {
                var n=q.relative(Objects.requireNonNull(d));
                // Deux bits peuvent se toucher dans une proposition à risque, jamais partager une case.
                if (occupied.contains(n) && !Objects.equals(n,allowed)
                        && (!space.previewCoupling() || lanes.get(n)==bit)) return true;
                if (!space.previewCoupling() && ports.getOrDefault(n,bit)!=bit) return true;
            }
        }
        return false;
    }

    private boolean claim(Line line,boolean branch) {
        for(int i=branch?1:0;i<line.path.size();i++) if (!claimCell(line,i)) return false;
        return true;
    }

    private boolean claimCell(Line line,int i) {
        var path=line.path;
        var p=path.get(i);
        var prev=i==0?null:path.get(i-1);
        if (blocked(p,line.bit,prev)) return false;
        occupied.add(p);
        lanes.put(p,line.bit);
        if (prev!=null && p.getY()!=prev.getY()) {
            var air=(p.getY()<prev.getY()?p:prev).above();
            if (occupied.contains(air) || occupied.contains(air.above())) return false;
            // Le verre de la marche suivante laisse monter le signal à travers lui.
            if (i+1>=path.size() || !line.needsGlass(i+1)) headroom.add(air);
        }
        return true;
    }

    // Un coude par étage, puis une rampe par colonne. Les étages ne se croisent jamais.
    private List<BlockPos> adapter(BlockPos a,BlockPos b,int bit,Direction right) {
        var from=port(a,config.start,bit,config,right);
        var to=port(b,config.end,bit,config,right);
        boolean reverse=config.end==Layout.UP || config.end==Layout.DOWN;
        if(reverse) { var tmp=from;from=to;to=tmp; }
        Direction forward=right.getCounterClockWise();
        var sideways=switch(reverse?config.start:config.end) {
            case RIGHT -> right;
            case NORTH,SOUTH,EAST,WEST -> Direction.valueOf(Objects.requireNonNull((reverse?config.start:config.end).name()));
            default -> null;
        };
        if (sideways==null || sideways.getAxis()!=right.getAxis() || a.getY()!=b.getY()
                || a.getX()!=b.getX() && a.getZ()!=b.getZ() || !config.stairs
                || !reverse && config.start!=Layout.UP && config.start!=Layout.DOWN) return List.of();
        if (reverse) forward=forward.getOpposite();
        var path=new ArrayList<BlockPos>();
        var p=from;
        path.add(p);
        int run=a.distManhattan(Objects.requireNonNull(b));
        int rise=Math.abs(from.getY()-to.getY());
        if (run<8+rise+3*(rise/9)) return List.of();
        for(int i=1;i<=run;i++) {
            if (i==3) for(int j=0;j<bit*config.pitch;j++) {
                p=p.relative(sideways);
                path.add(p);
            }
            int dy=i>=7 && (i-7)%12<9 ? Integer.compare(to.getY(),p.getY()):0;
            var q=p.relative(forward).above(dy);
            if (dy!=0 && !space.clear((dy>0?p:q).above())) return List.of();
            p=q;
            path.add(p);
        }
        if (!p.equals(to)) return List.of();
        for (var q:path) if (blocked(q,bit,null) || space.cost(q,bit)<0) return List.of();
        if (reverse) Collections.reverse(path);
        return path;
    }

    // Deux colonnes alternées. Les paliers opposés ramènent la sortie sur l'axe.
    private List<BlockPos> ladder(BlockPos start,BlockPos end,int bit,@NonNull Direction forward) {
        int height=end.getY()-start.getY();
        if (height<2 || height>capacity-cells || start.getX()!=end.getX()
                || start.getZ()!=end.getZ()) return List.of();
        var path=new ArrayList<BlockPos>();
        path.add(start);
        // Décaler le départ d'une case pour revenir sur l'axe après un nombre impair de marches.
        boolean odd=height%2!=0;
        if (odd) path.add(start.relative(forward));
        // Nombre impair de volées, pour compenser tous les déplacements latéraux.
        int flights=height<=14?1:((height+11)/12)|1;
        int pairs=(height+1)/2;
        // Une arrivée opaque ne doit pas recouvrir l'avant-dernière marche.
        boolean solidExit=height>=7 && !space.clear(end.below()) && !space.glass(end.below());
        boolean extend=solidExit && flights>1 && pairs/flights<3;
        int flight=0;
        int landing=2*((pairs+flights-1)/flights)-(odd?1:0);
        for (int y=1;y<=height;y++) {
            boolean back=flight%2!=0;
            var p=path.getLast();
            boolean east=odd && y<=2 ? y==1 : (y%2!=height%2)!=back;
            if (solidExit && y==height) east=true;
            if (solidExit && !extend && y==height-3) east=false;
            var q=p.above().relative(east?forward:forward.getOpposite());
            path.add(q);
            if (y==landing && y<height) {
                var dir=back?forward:forward.getOpposite();
                path.add(q.relative(Objects.requireNonNull(dir)));
                path.add(q.relative(Objects.requireNonNull(dir),2));
                if (extend && flight==0) {
                    path.add(q.relative(Objects.requireNonNull(dir),3));
                    path.add(q.relative(Objects.requireNonNull(dir),4));
                }
                flight++;
                landing+=2*(pairs/flights+(flight<pairs%flights?1:0));
            }
        }
        if (!path.getLast().equals(end)) return List.of();
        for (int i=0;i<path.size();i++) {
            var p=path.get(i);
            if (blocked(p,bit,null) || space.cost(p,bit)<0) return List.of();
            if (i+1<path.size() && path.get(i+1).getY()>p.getY()) {
                var above=p.above();
                if (!space.clear(above) && !space.glass(above)) return List.of();
            }
        }
        return path;
    }

    // Chaque tour monte ou descend de trois ou quatre marches. Les paliers
    // alternent de côté pour ramener le dernier tour sur l'axe des repères.
    private List<BlockPos> spiral(BlockPos start,BlockPos end,int bit,Direction side) {
        return spiral(start,end,bit,side,towerForward());
    }

    private List<BlockPos> spiral(BlockPos start,BlockPos end,int bit,Direction side,@NonNull Direction forward) {
        return spiral(start,end,bit,side,forward,false);
    }

    private List<BlockPos> spiral(BlockPos start,BlockPos end,int bit,Direction side,@NonNull Direction forward,boolean turnBack) {
        int height=Math.abs(end.getY()-start.getY());
        if (height<3 || height>capacity-cells) return List.of();
        int rise=Integer.signum(end.getY()-start.getY());
        // Deux volées de quatre à douze marches peuvent partager un seul palier.
        boolean bridge=!turnBack && rise<0 && config.mode==Mode.COMPACT && height>12 && height<=24 && height%4==0;
        int flights=bridge?2:((height+11)/12)|1;
        var path=new ArrayList<BlockPos>();
        path.add(start);
        for (int f=0;f<flights;f++) {
            int steps=height/flights+(f<height%flights?1:0);
            if (bridge) {
                int upper=4*((height+7)/8);
                steps=f==0?upper:height-upper;
            }
            Direction out=f%2==0?forward:forward.getOpposite();
            int turns=(steps+3)/4;
            // Un tour rectangulaire si la hauteur ne se décompose pas en 3 et 4.
            int width=steps==5?2:1;
            if (width>1) turns=1;
            int flats=turns*(2*width+2)-steps;
            for (int t=0;t<turns;t++) {
                int level=width==1?Math.min(1,flats):flats;
                flats-=level;
                for (int i=0;i<2*width+2;i++) {
                    Direction d=i<width?out:i==width?side:i<=2*width?out.getOpposite():side.getOpposite();
                    // Sur une seule volée, changer le sens du dernier tour.
                    // Son premier pas doit s'éloigner de la marche précédente.
                    boolean singleTurnBack=turnBack && flights==1;
                    boolean exit=rise<0 && f==flights-1 && (!singleTurnBack || t==turns-1);
                    if (exit) {
                        // La dernière poudre doit pointer vers la lampe en aval.
                        var heading=turnBack?forward.getOpposite():forward;
                        var lateral=singleTurnBack?side.getOpposite():side;
                        d=i==0?lateral:i<=width?heading.getOpposite():i==width+1?lateral.getOpposite():heading;
                        // Revenir de deux cases sur l’axe après le palier unique.
                        if (bridge && t==0 && i==1) d=forward;
                    }
                    // Descendre avant le retour sous le palier pour garder deux niveaux libres.
                    // Garder deux marches entre la colonne latérale et les lignes
                    // voisines aux deux extrémités d'une descente en demi-tour.
                    int flatStart=exit?2:0;
                    if (turnBack && f==0) flatStart=2;
                    if (turnBack && exit && t==turns-1) flatStart=1;
                    boolean flatStep=i>=flatStart && i<flatStart+level;
                    path.add(path.getLast().relative(Objects.requireNonNull(d)).above(flatStep?0:rise));
                }
            }
            if (f+1<flights) {
                path.add(path.getLast().relative(out.getOpposite()));
                path.add(path.getLast().relative(out.getOpposite()));
            }
        }
        if (!path.getLast().equals(end)) return List.of();
        for (int i=1;i<path.size();i++) {
            var p=path.get(i);
            var prev=path.get(i-1);
            if (blocked(p,bit,null) || space.cost(p,bit)<0) return List.of();
            if (p.getY()!=prev.getY() && !space.clear((rise>0?prev:p).above())) return List.of();
        }
        return path;
    }

    // Seule la frontière A* survit au tick. À la reprise, les chemins sont revérifiés
    // dans le monde courant avant la création de l'aperçu.
    private record Key(BlockPos start,BlockPos end,int bit,boolean branch,boolean zFirst,boolean flat,
                       boolean coupling,int budget,Mode guide) {}
    private static final class Frontier {
        final Key key;
        PriorityQueue<Node> queue=new PriorityQueue<>(Comparator.comparingInt((Node n)->n.score()).thenComparingInt(n->n.distance()));
        Map<BlockPos,Integer> best=new HashMap<>();
        int used;
        List<BlockPos> path;
        Frontier(Key key) {
            this.key=key;
            queue.add(new Node(Objects.requireNonNull(key.start),0,0,distance(key.start,key.end),null));
            best.put(key.start,0);
        }
        void finish(List<BlockPos> result) {
            path=List.copyOf(result);
            queue=null;
            best=null;
        }
    }

    private static final class Yield extends RuntimeException {
        private static final long serialVersionUID=1L;
        Yield() { super(null,null,false,false); }
    }

    public static final class Slices {
        private static final ThreadLocal<Slices> ACTIVE=new ThreadLocal<>();
        BusWorld.Direct direct;
        BusWorld.Calculation calculation;
        boolean tried;
        private Object owner,request;
        private long revision;
        boolean bind(Object player,Object current,long rights) {
            if (owner==null) { owner=player; request=current; revision=rights; }
            return !stopped && owner==player && request.equals(current) && revision==rights;
        }
        BuilderServer.BusPreview preview;
        private final Map<String,Integer> rejected=new TreeMap<>();
        private void reject(String reason) { rejected.put(reason,rejected.getOrDefault(reason,0)+1); }
        public String rejections() { return rejected.toString(); }
        private int phase;
        public int phase() { return preview!=null || previewAt!=0?5:phase; }
        private String geometry="—";
        private String layout="—";
        public String layout() { return layout; }
        void layout(Config cfg) {
            layout=cfg.start()+" → "+cfg.end()+" / "+cfg.pitch();
        }
        private int planned,sections;
        public String geometry() { return geometry; }
        public int planned() { return planned; }
        public int sections() { return sections; }
        void describe(Plan plan,String structure) {
            geometry=structure;
            planned=sections=0;
            for (var line:plan.lines()) {
                planned=Math.max(planned,line.bit+1);
                int prior=2;
                for (int i=1;i<line.path.size();i++) {
                    int slope=Integer.signum(line.path.get(i).getY()-line.path.get(i-1).getY());
                    if (slope!=prior) sections++;
                    prior=slope;
                }
            }
        }
        private int allowance=1200,steps,operations;
        private boolean stopped;
        private long previewAt;
        private long searchTime,previewTime,peak;
        long electricalNanos,scoringNanos;
        private int overruns;
        Slices(int work) { this(); allowance=Math.clamp(work,1,1200); }
        public void cancel() { cancelled=true; }
        public boolean cancelled() { return cancelled; }
        public int steps() { return steps; }
        public long searchNanos() { return searchTime; }
        public long previewNanos() { return previewTime; }
        public long peakNanos() { return peak; }
        public int overruns() { return overruns; }
        void preparing() { if (previewAt==0) previewAt=clock.getAsLong(); }
        void checkpoint(int lane) {
            checkActive();
            if (operations++>0 && (remaining<=0 || timeUp())) pauseLine(lane);
            remaining--;
        }
        static Slices current() { return ACTIVE.get(); }
        void pauseLine(int lane) { bit=lane; checkActive(); throw new Yield(); }
        private final List<Frontier> searches=new ArrayList<>();
        private final List<VerticalCursor> verticals=new ArrayList<>();
        private int verticalIndex;
        private long deadline;
        boolean timeUp() { return clock.getAsLong()>=deadline; }
        private VerticalCursor vertical(VerticalKey key) {
            if (verticalIndex<verticals.size() && !verticals.get(verticalIndex).key.equals(key))
                verticals.subList(verticalIndex,verticals.size()).clear();
            if (verticalIndex==verticals.size()) verticals.add(new VerticalCursor(key));
            return verticals.get(verticalIndex++);
        }
        private int index,remaining,bit,expanded;
        private final java.util.function.BooleanSupplier valid;
        private final java.util.function.LongSupplier clock;
        private volatile boolean cancelled;
        public Slices() { this(()->true); }
        public Slices(java.util.function.BooleanSupplier valid) { this(valid,System::nanoTime); }
        Slices(java.util.function.BooleanSupplier valid,java.util.function.LongSupplier clock) {
            this.valid=Objects.requireNonNull(valid);
            this.clock=Objects.requireNonNull(clock);
        }
        private void checkActive() {
            if (cancelled || !valid.getAsBoolean()) {
                cancelled=true;
                searches.clear();
                verticals.clear();
                calculation=null;
                preview=null;
                direct=null;
                throw new Yield();
            }
        }
        static void checkCurrent() {
            var current=ACTIVE.get();
            if (current!=null) current.checkActive();
        }
        public boolean checkingLines() { return direct!=null && !direct.fallback; }
        public int bit() { return bit; }
        public int expanded() { return expanded; }
        // L’épuisement termine la variante en cours sans jeter les trajets déjà calculés.
        private static final int LIMIT=156000;
        static boolean exhausted() {
            var current=ACTIVE.get();
            return current!=null && (current.stopped || current.expanded>=LIMIT);
        }
        public <T> @org.jspecify.annotations.Nullable T advance(java.util.function.Supplier<T> action) {
            index=0;
            verticalIndex=0;
            long start=clock.getAsLong();
            // Garder une marge pour le retour au serveur après le dernier contrôle.
            deadline=start+2_650_000L;
            previewAt=preview==null?0:start;
            operations=0;
            remaining=allowance;
            if (++steps>4096) stopped=true;
            ACTIVE.set(this);
            try {
                checkActive();
                var result=action.get();
                checkActive();
                return result;
            }
            catch (Yield pause) { return null; }
            finally {
                ACTIVE.remove();
                long end=clock.getAsLong();
                long split=previewAt==0?end:previewAt;
                searchTime+=split-start;
                previewTime+=end-split;
                peak=Math.max(peak,end-start);
                if (end-start>3_000_000L) overruns++;
            }
        }
        private Frontier resume(Key key) {
            if (index<searches.size() && !searches.get(index).key.equals(key))
                searches.subList(index,searches.size()).clear();
            if (index==searches.size()) searches.add(new Frontier(key));
            return searches.get(index++);
        }
    }

    private boolean reusable(List<BlockPos> path,int bit,boolean branch) {
        for (int i=0;i<path.size();i++) {
            var p=path.get(i);
            if (space.cost(p,bit)<0 || i>0 && blocked(p,bit,branch && i==1?path.getFirst():null)) return false;
            if (i==0) continue;
            var prev=path.get(i-1);
            if (prev.getY()!=p.getY()) {
                var air=(prev.getY()<p.getY()?prev:p).above();
                if (occupied.contains(air) || occupied.contains(air.above()) || !space.clear(air)) return false;
            }
        }
        return true;
    }

    private record Node(@NonNull BlockPos p,int cost,int score,int distance,Node parent) {}
    private static int distance(BlockPos p,BlockPos end) {
        return Math.max(Math.abs(p.getY()-end.getY()),Math.abs(p.getX()-end.getX())+Math.abs(p.getZ()-end.getZ()));
    }
    private List<BlockPos> search(BlockPos start,BlockPos end,int bit,boolean branch) {
        if (space.cost(start,bit)<0 || space.cost(end,bit)<0 || blocked(end,bit,null) || !branch && blocked(start,bit,null)) return List.of();
        int run=Math.abs(start.getX()-end.getX())+Math.abs(start.getZ()-end.getZ());
        boolean direct=config.stairs && !flat && !branch && config.branch==null
                && ports.containsKey(start) && ports.containsKey(end);
        if (direct && end.getY()-start.getY()>run && (start.getX()==end.getX() || start.getZ()==end.getZ())) {
            var forward=run==0?towerForward():right(start,end).getCounterClockWise();
            if (run>0 && run<capacity-cells) {
                var foot=end.atY(start.getY());
                var climb=ladder(foot,end,bit,forward);
                if (!climb.isEmpty()) {
                    var path=new ArrayList<BlockPos>();
                    for(int i=0;i<run;i++) {
                        var p=start.relative(forward,i);
                        if(blocked(p,bit,null) || space.cost(p,bit)<0) break;
                        path.add(p);
                    }
                    if(path.size()==run) {
                        path.addAll(climb);
                        return path;
                    }
                }
            } else if (config.mode==Mode.COMPACT || config.finish(bit).material()==Material.GLASS || config.width>1 && config.pitch==2) {
                var climb=ladder(start,end,bit,forward);
                if (!climb.isEmpty()) return climb;
            }
        }
        if (config.stairs && !flat && start.getX()==end.getX() && start.getZ()==end.getZ()) {
            var forward=towerForward();
            var path=spiral(start,end,bit,zFirst?forward.getCounterClockWise():forward.getClockWise());
            if (!path.isEmpty()) return path;
            if (direct) {
                var climb=ladder(start,end,bit,forward);
                if (!climb.isEmpty()) return climb;
            }
        }
        // Une arrivée entourée de blocs peut coûter toute la recherche depuis A.
        // Vérifier qu’au moins un dernier pas est possible avant de parcourir le volume.
        boolean entrance=false;
        for (var dir:X) {
            for (int dy:HEIGHTS) {
                if (dy!=0 && (flat || !config.stairs)) continue;
                var near=end.relative(Objects.requireNonNull(dir)).above(dy);
                if (near.equals(start) || !blocked(near,bit,branch?start:null) && space.cost(near,bit)>=0) {
                    entrance=true;
                    break;
                }
            }
            if (entrance) break;
        }
        if (!entrance) return List.of();
        boolean stack=config.width>1 && config.start==config.end && (config.start==Layout.DOWN || config.start==Layout.UP);
        var slice=Slices.ACTIVE.get();
        var key=new Key(start,end,bit,branch,zFirst,flat,space.previewCoupling(),budget,guide);
        var frontier=slice==null?new Frontier(key):slice.resume(key);
        budget-=frontier.used;
        if (frontier.path!=null && frontier.path.isEmpty() && budget<=0) space.limitReached();
        if (frontier.path!=null)
            return reusable(frontier.path,bit,branch)?new ArrayList<>(frontier.path):List.of();
        var queue=frontier.queue;
        var best=frontier.best;
        while(!queue.isEmpty() && budget>0) {
            if (slice!=null) {
                slice.checkActive();
                if (Slices.exhausted()) { budget=0; break; }
                slice.bit=bit;
                if (slice.remaining--<=0 || slice.operations++>0 && slice.timeUp()) throw new Yield();
                slice.phase=1;
                slice.expanded++;
            }
            budget--;
            frontier.used++;
            var node=queue.remove();
            var p=node.p;
            if (node.cost!=best.get(p)) continue;
            if (p.equals(end)) {
                var path=new ArrayList<BlockPos>();
                for(var it=node;it!=null;it=it.parent) path.add(it.p);
                Collections.reverse(path);
                frontier.finish(path);
                return slice==null || reusable(path,bit,branch)?path:List.of();
            }
            for (var d:zFirst?Z:X) for(int dy:HEIGHTS) {
                if (dy!=0 && (flat || !config.stairs)) continue;
                var q=p.relative(Objects.requireNonNull(d)).above(dy);
                int cost=node.cost+10;
                if (best.getOrDefault(q,Integer.MAX_VALUE)<=cost) continue;
                if (node.parent!=null && q.getX()==node.parent.p.getX() && q.getZ()==node.parent.p.getZ()) continue;
                if (blocked(q,bit,branch && node.parent==null?start:null)) continue;
                if (dy!=0) {
                    var air=(dy>0?p:q).above();
                    if (occupied.contains(air) || occupied.contains(air.above()) || !space.clear(air)) continue;
                    cost+=guide==Mode.COMPACT?6:guide==Mode.SHORT?0:2;
                }
                int support=space.cost(q,bit);
                if (support<0) continue;
                if (support>0) cost+=switch(guide) {
                    case ECONOMY -> 12;
                    case COMPACT, SHORT -> 0;
                    default -> 1;
                };
                if (support==2) cost+=30;
                // En dernier recours, préférer un détour aux branchements supplémentaires.
                cost+=space.risks(q,bit)*120;
                if (node.parent!=null && !p.subtract(node.parent.p).equals(q.subtract(p)))
                    cost+=switch(guide) {
                        case ORDERED -> 14;
                        case FAST -> 8;
                        case BALANCED -> 3;
                        case SHORT -> 0;
                        default -> 1;
                    };
                if (cost>=best.getOrDefault(q,Integer.MAX_VALUE)) continue;
                best.put(q,cost);
                int left=distance(q,end);
                int estimate=left*(guide==Mode.SHORT || guide==Mode.FAST?10:budget<32000?16:12);
                // En volume libre, une case neuve coûte 10 + 12. Une estimation
                // de 12 ouvre un volume de détours qui épuise le budget commun.
                // Guider les faisceaux 3D alignés comme les étages, tout en
                // gardant le coût réduit des supports existants dans le score.
                if (guide==Mode.ECONOMY && config.width>1 && config.stairs && !flat
                        && start.getY()==end.getY() && (start.getX()==end.getX() || start.getZ()==end.getZ()))
                    estimate=left*21;
                if (stack && guide!=Mode.SHORT) {
                    // Garder les étages proches de leurs deux ports sans interdire de détour.
                    int height=Math.abs(q.getY()-end.getY());
                    estimate=left*21+height*12;
                }
                queue.add(new Node(q,cost,cost+estimate,left,node));
            }
        }
        if (budget<=0) space.limitReached();
        frontier.finish(List.of());
        return List.of();
    }
}
