package fr.guimex.redstoneengineering.instruments;

import fr.guimex.redstoneengineering.binary.UnsignedBitReader;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Mémoire bornée des mesures simultanées. Un -1 est une lacune, jamais un bit bas. */
public final class SignalTrace {
    public static final int UNKNOWN = -1;
    public static final int CAPACITY = 512;
    private List<Frame> cached;
    private final ArrayDeque<Frame> frames = new ArrayDeque<>();

    /** Échantillon immuable. Le premier canal du bus est par défaut le bit de poids fort. */
    public static final class Frame {
        public final long tick;
        public final long nanos;
        public final boolean reversed;
        private final int[] levels;

        public Frame(long tick, long nanos, boolean reversed, int... levels) {
            if (levels.length == 0 || levels.length > 32) throw new IllegalArgumentException("width");
            for (int level : levels) {
                if (level < UNKNOWN || level > 15) throw new IllegalArgumentException("level");
            }
            this.tick = tick;
            this.nanos = nanos;
            this.reversed = reversed;
            this.levels = levels.clone();
        }

        public int width() { return levels.length; }

        public int level(int channel) {
            return channel < 0 || channel >= levels.length ? UNKNOWN : levels[channel];
        }

        public boolean skippedAfter(Frame previous) {
            return previous!=null && previous.tick+1!=tick;
        }

        public boolean follows(Frame previous, int channel) {
            return previous != null && previous.tick + 1 == tick && previous.level(channel) >= 0 && level(channel) >= 0;
        }

        public boolean rising(Frame previous, int channel) {
            return follows(previous, channel) && previous.level(channel) == 0 && level(channel) > 0;
        }

        public String bus(int width, boolean reverse) {
            if (width < 1 || width > 32) throw new IllegalArgumentException("width");
            StringBuilder bits = new StringBuilder(width);
            for (int i = 0; i < width; i++) {
                int level = level(reverse ? width - 1 - i : i);
                bits.append(level < 0 ? '?' : level == 0 ? '0' : '1');
            }
            return bits.toString();
        }
    }

    /** Représentations d'un bus entièrement connu, sinon uniquement les bits disponibles. */
    public static String decode(String bits) {
        return decode(bits, null);
    }

    public static String decode(String bits, String signedLabel) {
        if (bits.indexOf('?') >= 0) return bits + "  ·  ?";
        long raw = UnsignedBitReader.readUnsigned(bits);
        long signed = bits.charAt(0) == '0' ? raw : raw - (1L << bits.length());
        if (signedLabel != null) return bits + " = " + raw + " · " + signedLabel + " " + signed;
        return bits + "  ·  " + raw + "  ·  0x" + Long.toHexString(raw).toUpperCase(Locale.ROOT) + "  ·  " + signed;
    }

    /** La première trame après une remise à zéro démarre une nouvelle plage. */
    public synchronized void add(Frame frame) {
        if (!frames.isEmpty() && frames.getLast().tick >= frame.tick) {
            throw new IllegalArgumentException("ticks must increase");
        }
        if (frames.size() == CAPACITY) frames.removeFirst();
        frames.addLast(frame);
        cached = null;
    }

    public synchronized List<Frame> snapshot() {
        if (cached == null) cached = List.copyOf(frames);
        return cached;
    }

    /** Conserve les mesures des voies stables. Un canal nouveau ou déplacé n'a pas de passé. */
    public synchronized void remap(int... sources) {
        if (sources.length == 0) { clear(); return; }
        if (sources.length > 32) throw new IllegalArgumentException("width");
        var kept = new ArrayDeque<Frame>();
        for (Frame f : frames) {
            var levels = new int[sources.length];
            for (int i = 0; i < levels.length; i++) levels[i] = f.level(sources[i]);
            kept.add(new Frame(f.tick, f.nanos, f.reversed, levels));
        }
        frames.clear();
        frames.addAll(kept);
        cached = null;
    }

    public synchronized void clear() {
        frames.clear();
        cached = null;
    }

    /** Statistiques du dernier segment continu. Les durées sont en ticks de jeu, le temps réel en secondes. */
    public record Stats(int min, int max, int rises, int edges, long lastRise, long period, long high,
                        double seconds, long shortestHigh, long shortStart, int length) {
        public double duty() {
            return period > 0 ? high * 100.0 / period : Double.NaN;
        }

        public double hz() {
            return seconds > 0 ? 1.0 / seconds : Double.NaN;
        }
    }

    public static Stats analyze(List<Frame> data, int channel) {
        int start = data.size() - 1;
        if (start < 0 || data.get(start).level(channel) < 0) {
            return new Stats(-1, -1, 0, 0, -1, -1, -1, -1, -1, -1, 0);
        }
        while (start > 0 && data.get(start).follows(data.get(start - 1), channel)) start--;
        int min = 15, max = 0, rises = 0, edges = 0;
        long period = -1, high = -1, lastHigh = -1, shortest = -1, shortStart = -1;
        double seconds = -1;
        Frame rise = null, previous = null;
        for (int i = start; i < data.size(); i++) {
            Frame frame = data.get(i);
            int level = frame.level(channel);
            min = Math.min(min, level);
            max = Math.max(max, level);
            if (frame.rising(previous, channel)) {
                if (rise != null) {
                    period = frame.tick - rise.tick;
                    high = lastHigh;
                    seconds = (frame.nanos - rise.nanos) / 1e9;
                }
                rise = frame;
                rises++;
                edges++;
            } else if (previous != null && previous.level(channel) > 0 && level == 0) {
                edges++;
                if (rise != null) {
                    lastHigh = frame.tick - rise.tick;
                    if (shortest < 0 || lastHigh < shortest) {
                        shortest = lastHigh;
                        shortStart = rise.tick;
                    }
                }
            }
            previous = frame;
        }
        return new Stats(min, max, rises, edges, rise == null ? -1 : rise.tick, period, high,
                seconds, shortest, shortStart, data.size() - start);
    }

    /** Cadence sur la fin contiguë de la capture. Les lacunes ne sont pas un ralentissement. */
    public static double recentTps(List<Frame> data) {
        int end=data.size()-1, start=end;
        while (start>0 && end-start<100 && !data.get(start).skippedAfter(data.get(start-1))) start--;
        if (start==end) return Double.NaN;
        long elapsed=data.get(end).nanos-data.get(start).nanos;
        return elapsed>0 ? (end-start)*1e9/elapsed : Double.NaN;
    }

    /** Plage des cycles terminés sur la dernière suite de mesures contiguës. */
    public record Cycles(int count, long min, long max) {
        public boolean irregular() { return count>1 && min!=max; }
    }

    public static Cycles cycles(List<Frame> data,int channel) {
        long min=Long.MAX_VALUE, max=0;
        int count=0;
        Frame later=null;
        for (int i=data.size()-1;i>0;i--) {
            Frame frame=data.get(i), prev=data.get(i-1);
            if (!frame.follows(prev,channel)) break;
            if (!frame.rising(prev,channel)) continue;
            if (later!=null) {
                long period=later.tick-frame.tick;
                min=Math.min(min,period);
                max=Math.max(max,period);
                count++;
            }
            later=frame;
        }
        return count==0 ? new Cycles(0,-1,-1) : new Cycles(count,min,max);
    }

    /** Un seul front de sortie après une entrée isolée, sans réutiliser le cycle précédent. */
    public static Optional<Long> responseDelay(List<Frame> data,int input,int output) {
        if (input==output) return Optional.empty();
        Frame in=null;
        Long delay=null;
        boolean ambiguous=false;
        for (int i=1;i<data.size();i++) {
            Frame frame=data.get(i), prev=data.get(i-1);
            if (!frame.follows(prev,input) || !frame.follows(prev,output)) {
                in=null;
                delay=null;
                ambiguous=false;
                continue;
            }
            if (frame.rising(prev,input)) {
                ambiguous=prev.level(output)>0 || (in!=null && delay==null);
                in=frame;
                delay=null;
            }
            if (in!=null && frame.rising(prev,output)) {
                if (delay!=null) ambiguous=true;
                delay=frame.tick-in.tick;
            }
        }
        return ambiguous ? Optional.empty() : Optional.ofNullable(delay);
    }

    /** Derniers fronts montants de deux voies sur un segment commun, sans interprétation causale. */
    public static Optional<Long> offset(List<Frame> data, int first, int second) {
        return offset(data, first, second, false);
    }

    public static Optional<Long> offsetNanos(List<Frame> data, int first, int second) {
        return offset(data, first, second, true);
    }

    private static Optional<Long> offset(List<Frame> data, int first, int second, boolean elapsed) {
        Long a = null, b = null;
        for (int i = data.size() - 1; i > 0; i--) {
            Frame now = data.get(i), prev = data.get(i - 1);
            if (!now.follows(prev, first) || !now.follows(prev, second)) break;
            if (a == null && now.rising(prev, first)) a = elapsed ? now.nanos : now.tick;
            if (b == null && now.rising(prev, second)) b = elapsed ? now.nanos : now.tick;
            if (a != null && b != null) return Optional.of(b - a);
        }
        return Optional.empty();
    }

    /** Première variation logique de DATA pendant deux ticks consécutifs de WRITE haut. */
    public static long violation(List<Frame> data, int write, int value) {
        for (int i = 1; i < data.size(); i++) {
            Frame f = data.get(i), p = data.get(i - 1);
            if (f.follows(p, write) && f.follows(p, value) && f.level(write) > 0 && p.level(write) > 0
                    && (f.level(value) > 0) != (p.level(value) > 0)) return f.tick;
        }
        return -1;
    }

    /** Compare une sortie aux quatre valeurs attendues en ordre 00, 01, 10, 11. */
    public static Optional<Frame> mismatch(List<Frame> data, String expected) {
        if (!expected.matches("[01]{4}")) throw new IllegalArgumentException("table");
        for (Frame f : data) {
            if (f.level(0) < 0 || f.level(1) < 0 || f.level(2) < 0) continue;
            int index = (f.level(0) > 0 ? 2 : 0) + (f.level(1) > 0 ? 1 : 0);
            if ((expected.charAt(index) == '1') != (f.level(2) > 0)) return Optional.of(f);
        }
        return Optional.empty();
    }

    /** Fronts montants par seconde sur le dernier segment, calculés séparément par voie. */
    public static double risesPerSecond(List<Frame> data, int channel) {
        var t = analyze(data,channel);
        if (t.length()<2) return Double.NaN;
        long duration = data.getLast().nanos-data.get(data.size()-t.length()).nanos;
        return perSecond(t.rises(),duration);
    }

    private static double perSecond(int count, long nanos) {
        return nanos > 0 ? count * 1e9 / nanos : Double.NaN;
    }

    /** Comptages et durée commune de CLK et END. Sans intervalle mesuré, les débits sont inconnus. */
    public record CpuRates(int clocks, int commits, int intervals, long nanos, boolean sameEdges) {
        public CpuRates(int clocks,int commits,int intervals,long nanos) {
            this(clocks,commits,intervals,nanos,false);
        }
        public double clockHz() { return perSecond(clocks,nanos); }
        public double instructionsPerSecond() { return perSecond(commits,nanos); }
    }

    /**
     * Mesure les fronts montants sur le dernier segment continu des deux voies choisies.
     * Une validation maintenue à l'état haut ne compte qu'une fois. L'état du premier
     * échantillon ne constitue jamais une transition, notamment après une occultation.
     */
    public static CpuRates cpuRates(List<Frame> data, int clock, int done) {
        if (clock == done || data.size() < 2) return new CpuRates(0,0,0,0);
        int start = data.size() - 1;
        int clocks = 0, commits = 0;
        boolean sameEdges=true;
        while (start > 0) {
            Frame frame = data.get(start), previous = data.get(start - 1);
            if (!frame.follows(previous,clock) || !frame.follows(previous,done)
                    || frame.nanos - previous.nanos <= 0) break;
            if (frame.rising(previous,clock)!=frame.rising(previous,done)) sameEdges=false;
            if (frame.rising(previous,clock)) clocks++;
            if (frame.rising(previous,done)) commits++;
            start--;
        }
        return new CpuRates(clocks,commits,data.size() - 1 - start,data.getLast().nanos - data.get(start).nanos,sameEdges && clocks>=2);
    }

    /** Ignore le début incomplet dû à l'ajout successif de sondes, sans sauter les lacunes suivantes. */
    public static List<Frame> aligned(List<Frame> data, int width) {
        for (int i = 0; i < data.size(); i++) {
            if (!data.get(i).bus(width,false).contains("?")) return data.subList(i, data.size());
        }
        return List.of();
    }

    /** Comparaison des niveaux et de l’ordre du bus depuis les deux débuts. -1 indique un préfixe égal, -2 une lacune. */
    public static int difference(List<Frame> left, List<Frame> right, int width) {
        int size = Math.min(left.size(), right.size());
        for (int i = 0; i < size; i++) {
            Frame a = left.get(i), b = right.get(i);
            if (a.tick - left.getFirst().tick != i || b.tick - right.getFirst().tick != i) return -2;
            if (a.bus(width, false).contains("?") || b.bus(width, false).contains("?")) return -2;
            if (width>1 && a.reversed!=b.reversed) return i;
            if (!Arrays.equals(a.levels, 0, width, b.levels, 0, width)) return i;
        }
        return size == 0 ? -2 : -1;
    }
}
