package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Classe uniquement des plans complets, après placement et compensation des relais. */
final class RouteSelection {
    private RouteSelection() {}

    record Metrics(int risks, int delay, int length, int repeaters, int turns,
                   long volume, int resources, long spread) {
        long balanced() {
            return 8L*delay + 2L*length + 3L*turns + volume + resources + spread;
        }

        private long[] priorities(Mode mode) {
            return switch (mode) {
                case FAST -> new long[]{delay,length,repeaters,turns};
                case SHORT -> new long[]{length,delay,repeaters,turns};
                case COMPACT -> new long[]{volume,length,delay,turns,repeaters};
                case ECONOMY -> new long[]{resources,delay,length,repeaters,turns};
                case ORDERED -> new long[]{turns,spread,length,delay,repeaters};
                case BALANCED -> new long[]{balanced(),delay,length,repeaters,turns};
                case AUTO, MANUAL, SYNC, FIXED -> throw new IllegalArgumentException(mode.name());
            };
        }

        int compare(Metrics other,Mode mode) {
            int safety=Integer.compare(risks,other.risks);
            return safety!=0?safety:Arrays.compare(priorities(mode),other.priorities(mode));
        }
    }

    private static final class Section {
        final IntSummaryStatistics side=new IntSummaryStatistics(), height=new IntSummaryStatistics();
        void add(int lateral,int y) { side.accept(lateral); height.accept(y); }
        long width() { return 1L+side.getMax()-side.getMin(); }
        long levels() { return 2L+height.getMax()-height.getMin(); } // support compris
    }

    static Metrics measure(Plan plan,Space space) {
        return new Measurement(plan).advance(space,null);
    }

    /** Le curseur reste sur la première cellule qui n'a pas encore été comptée. */
    static final class Measurement {
        final Plan plan;
        private final boolean alongX;
        private final Map<Integer,Section> sections=new HashMap<>();
        private final Map<BlockPos,Integer> occupied=new HashMap<>();
        private int risks,delay,length,repeaters,turns,resources,lane,i;
        private BlockPos previous,step;

        Measurement(Plan plan) {
            if (!plan.valid() || plan.lines().isEmpty()) throw new IllegalArgumentException("Invalid route");
            this.plan=plan;
            var first=plan.lines().getFirst().path();
            alongX=BusPlanner.right(first.getFirst(),first.getLast()).getAxis()==Direction.Axis.Z;
        }

        Metrics advance(Space space,Slices slice) {
            for (;lane<plan.lines().size();lane++,i=0) {
                var line=plan.lines().get(lane);
                for (;i<line.path().size();i++) {
                    if (slice!=null) slice.checkpoint(line.bit());
                    if (i==0) {
                        delay=Math.max(delay,line.ticks());
                        length+=line.path().size();
                        repeaters+=line.delays().size();
                        previous=step=null;
                    }
                    var p=line.path().get(i);
                    if (previous!=null) {
                        var next=p.subtract(Objects.requireNonNull(previous));
                        if (step!=null && !next.equals(Objects.requireNonNull(step))) turns++;
                        step=next;
                    }
                    previous=p;
                    if (occupied.putIfAbsent(p,line.bit())!=null) continue; // départ commun B/C
                    if (space.previewCoupling()) {
                        for (var d:Direction.Plane.HORIZONTAL) for (int dy=-1;dy<=1;dy++) {
                            var neighbor=p.relative(Objects.requireNonNull(d)).above(dy);
                            if (occupied.getOrDefault(neighbor,line.bit())!=line.bit()) risks++;
                        }
                    }
                    risks+=space.risks(line,i);
                    resources+=space.resources(line,i);
                    sections.computeIfAbsent(alongX?p.getX():p.getZ(),_->new Section())
                            .add(alongX?p.getZ():p.getX(),p.getY());
                }
            }
            long volume=0,spread=0;
            for (var section:sections.values()) {
                volume+=section.width()*section.levels();
                spread+=section.width()+section.levels()-3;
            }
            return new Metrics(risks,delay,length,repeaters,turns,volume,resources,spread);
        }
    }

    static Plan choose(Plan a,Plan b,Mode mode,Space space) {
        if (!a.valid() && !b.valid()) {
            if (a.reason().equals("budget")!=b.reason().equals("budget")) return a.reason().equals("budget")?a:b;
            int order=a.reason().compareTo(b.reason());
            if (order==0) order=Integer.compare(a.failed(),b.failed());
            return order<=0?a:b;
        }
        if (!a.valid()) return b;
        if (!b.valid()) return a;
        int order=measure(a,space).compare(measure(b,space),mode);
        if (order==0) order=compareGeometry(a,b);
        return order<=0?a:b;
    }

    static int compareGeometry(Plan a,Plan b) {
        int order=Integer.compare(a.lines().size(),b.lines().size());
        for (int j=0;order==0 && j<a.lines().size();j++) {
            var left=a.lines().get(j);
            var right=b.lines().get(j);
            order=Integer.compare(left.bit(),right.bit());
            if (order==0) order=Integer.compare(left.path().size(),right.path().size());
            for (int i=0;order==0 && i<left.path().size();i++) {
                order=left.path().get(i).compareTo(Objects.requireNonNull(right.path().get(i)));
                if (order==0) order=Integer.compare(left.delays().getOrDefault(i,0),right.delays().getOrDefault(i,0));
            }
        }
        return order==0?a.reason().compareTo(b.reason()):order;
    }
}
