package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BuilderServer.Options;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;

/** Géométrie pure. Aucun joueur, niveau, chunk ou état de bloc ne traverse cette frontière. */
final class SectionRoute implements Space {
    static final int LIMIT=12*1024;
    record Cell(Line line,int index) {
        BlockPos pos() { return line.path().get(index); }
        int bit() { return line.bit(); }
    }
    record Shape(List<Cell> cells,int delay,int power,long signature,String error) {
        static Shape fail(String reason) { return new Shape(List.of(),0,0,0,reason); }
    }

    private static final Executor WORKER=new ThreadPoolExecutor(1,1,30,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1),Thread.ofPlatform().daemon().name("Bus geometry").factory());
    private final BlockPos a,b;
    private final Options options;
    private final Config config;
    private final List<BlockPos> obstacles;
    private final Slices slices=new Slices();
    private CompletableFuture<Shape> pending;
    private int attempts;
    private volatile long nanos,peak;
    long nanos() { return nanos; }
    long peak() { return peak; }

    private Shape advance() {
        long start=System.nanoTime();
        try { return slices.advance(this::compute); }
        finally {
            long elapsed=System.nanoTime()-start;
            nanos+=elapsed;
            peak=Math.max(peak,elapsed);
        }
    }

    SectionRoute(BlockPos a,BlockPos b,Options options,List<BlockPos> obstacles) {
        this.a=a.immutable();
        this.b=b.immutable();
        this.options=options;
        this.obstacles=List.copyOf(obstacles);
        var c=options.bus();
        config=new Config(c.width(),c.limit(),c.start(),c.end(),c.pitch(),c.columns(),c.mode(),true,c.stairs(),
                true,c.base(),c.overrides(),c.branch(),null,false,List.of(),false,List.of(),c.minOutput(),c.copy(),
                c.ascent(),c.descent());
    }

    public int capacity() { return LIMIT; }
    public boolean clear(BlockPos p) {
        var avoid=options.avoid();
        if (options.blocked().contains(p) || avoid!=null && (avoid.contains(p) || avoid.contains(p.below()))) return false;
        for(var q:obstacles) {
            int dy=p.getY()-q.getY();
            if (dy>=-1 && dy<=2 && Math.abs(p.getX()-q.getX())+Math.abs(p.getZ()-q.getZ())<=1) return false;
        }
        return true;
    }
    public int cost(BlockPos p,int bit) { return clear(p)?1:-1; }

    // Une seule tranche en vol. Le tick serveur ne doit jamais attendre le travailleur.
    Shape poll() {
        try {
            if (pending==null) {
                if (++attempts>136) return Shape.fail("budget");
                pending=CompletableFuture.supplyAsync(this::advance,WORKER);
                return null;
            }
            if (!pending.isDone()) return null;
            var result=pending.getNow(null);
            pending=null;
            return result;
        } catch (CompletionException | RejectedExecutionException error) { return Shape.fail("budget"); }
    }

    Shape compute() {
        var planner=new BusPlanner(config,this,options.priority()==2);
        var pins=options.pins();
        Plan plan;
        if (pins.equals(BuilderServer.Pins.EMPTY)) plan=planner.plan(a,b,options.via());
        else {
            var side=BusPlanner.right(a,b);
            var from=new ArrayList<BlockPos>();
            var to=new ArrayList<BlockPos>();
            for(int bit=0;bit<config.width();bit++) {
                int slot=pins.reverse()?config.width()-1-bit:bit;
                from.add(pins.a().getOrDefault(bit,BusPlanner.port(a,config.start(),bit,config,side)));
                to.add(pins.b().getOrDefault(slot,BusPlanner.port(b,config.end(),slot,config,side)));
            }
            plan=planner.mapped(from,to);
        }
        if (!plan.valid()) return Shape.fail(plan.reason());
        var positions=new LinkedHashMap<BlockPos,Cell>();
        int delay=0,power=15;
        long signature=17;
        for(var line:plan.lines()) {
            delay=Math.max(delay,line.ticks());
            power=Math.min(power,line.outputPower(15));
            for(int i=0;i<line.path().size();i++) {
                var cell=new Cell(line,i);
                var p=Objects.requireNonNull(cell.pos());
                if (!clear(p)) return Shape.fail("path");
                boolean glass=line.needsGlass(i) || config.finish(line.bit()).material()==Material.GLASS;
                if (glass && (i+1<line.path().size() && line.path().get(i+1).getY()<p.getY()
                        || i>0 && line.delays().containsKey(i-1) && line.path().get(i-1).getY()<p.getY()))
                    return Shape.fail("glass");
                var existing=positions.putIfAbsent(p,cell);
                if (existing!=null) {
                    if (existing.bit()!=line.bit() || !line.copy() || i>line.fork()) return Shape.fail("contact");
                    continue;
                }
                if (positions.size()>LIMIT) return Shape.fail("capacity");
                if (positions.containsKey(p.below()) || positions.containsKey(p.above())) return Shape.fail("contact");
                signature=31*signature+p.asLong();
                signature=31*signature+line.bit()*16L+line.delays().getOrDefault(i,0)+(glass?8:0);
            }
        }
        if (positions.isEmpty() || power<config.minOutput()) return Shape.fail("power");
        return new Shape(List.copyOf(positions.values()),delay,power,signature,"");
    }
}
