package fr.guimex.redstoneengineering.instruments;

import java.util.List;

/** Les temps de sonde proviennent de la trace. Les deux jauges globales sont relevées à la lecture. */
public record PerformanceSample(CircuitReport.Activity activity,int frames,double mspt,long usedMiB) {
    public static PerformanceSample read(List<SignalTrace.Frame> trace,int width,double mspt,long usedMiB) {
        return new PerformanceSample(CircuitReport.activity(trace,width),trace.size(),mspt,usedMiB);
    }

    public boolean complete() {
        return frames>1 && activity.intervals()==frames-1 && activity.missing()==0
                && activity.seconds()>0 && !activity.perChannel().isEmpty();
    }

    public double changesPerTick() {
        return complete() ? (double)activity.changes()/activity.intervals() : Double.NaN;
    }

    /** Comparer les mêmes voies sur autant de GT, même si les durées réelles diffèrent. */
    public Difference since(PerformanceSample baseline) {
        if (!complete() || !baseline.complete() || frames!=baseline.frames
                || activity.perChannel().size()!=baseline.activity.perChannel().size())
            throw new IllegalArgumentException("GT");
        return new Difference(activity.seconds()-baseline.activity.seconds(),activity.tps()-baseline.activity.tps(),
                mspt-baseline.mspt,usedMiB-baseline.usedMiB,activity.changes()-baseline.activity.changes(),
                changesPerTick()-baseline.changesPerTick());
    }

    public record Difference(double seconds,double tps,double mspt,long usedMiB,int changes,double changesPerTick) {}
}
