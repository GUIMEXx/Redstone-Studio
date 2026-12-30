package fr.guimex.redstoneengineering.workbench;

import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;

import java.util.ArrayList;
import java.util.List;

/** P1 seule ou P1 et son stimulus P2. Le format historique reste celui d'une capture simple. */
public record Recording(String setup, List<Frame> samples, boolean aligned) {
    public static final int LENGTH=64, BEFORE=8;

    public Recording(String setup,List<Frame> samples) { this(setup,samples,false); }

    public Recording {
        if (setup.isBlank() || setup.length() > 80 || setup.contains("\n") || samples.isEmpty()
                || samples.size() > 512) throw new IllegalArgumentException();
        samples = List.copyOf(samples);
        if (aligned) {
            if (samples.size()!=LENGTH || !samples.get(BEFORE).rising(samples.get(BEFORE-1),1))
                throw new IllegalArgumentException("P2");
            for (int i=0;i<samples.size();i++) {
                Frame f=samples.get(i);
                if (f.level(0)<0 || f.level(1)<0 || i>0 && !f.follows(samples.get(i-1),1))
                    throw new IllegalArgumentException("P1/P2");
            }
        }
    }

    /** Ne pas remplacer un front trop récent par un ancien essai déjà complet. */
    public static Recording triggered(String setup,List<Frame> trace) {
        for (int i=trace.size()-1;i>0;i--) {
            if (!trace.get(i).rising(trace.get(i-1),1)) continue;
            int start=i-BEFORE;
            if (start<0 || start+LENGTH>trace.size()) break;
            return new Recording(setup,trace.subList(start,start+LENGTH),true);
        }
        throw new IllegalArgumentException("P2");
    }

    /** Premier front de P1 à partir de la montée de P2. Aucun lien causal n'est déduit. */
    public int riseOffset() {
        if (aligned) for (int i=BEFORE;i<samples.size();i++)
            if (samples.get(i).rising(samples.get(i-1),0)) return i-BEFORE;
        return -1;
    }

    public String encode() {
        StringBuilder text = new StringBuilder(aligned ? "RE-P1-P2-1\n" : "RE-P1-1\n").append(setup);
        for (var point : samples) {
            text.append("\n").append(point.tick).append(",").append(point.nanos).append(",").append(point.level(0));
            if (aligned) text.append(",").append(point.level(1));
        }
        return text.toString();
    }

    public static Recording read(String data) {
        var lines = data.lines().toList();
        if (lines.size() < 3 || lines.size() > 514) throw new IllegalArgumentException();
        boolean aligned=lines.getFirst().equals("RE-P1-P2-1");
        if (!aligned && !lines.getFirst().equals("RE-P1-1")) throw new IllegalArgumentException();
        List<Frame> values = new ArrayList<>();
        for (String line : lines.subList(2, lines.size())) {
            String[] parts = line.split(",",-1);
            if (parts.length != (aligned ? 4 : 3)) throw new IllegalArgumentException();
            int p1=Integer.parseInt(parts[2]);
            int[] levels=aligned ? new int[]{p1,Integer.parseInt(parts[3])} : new int[]{p1};
            values.add(new Frame(Long.parseLong(parts[0]), Long.parseLong(parts[1]), false, levels));
        }
        return new Recording(lines.get(1), values, aligned);
    }

    /** -1 pour deux traces identiques. Une absence de données interdit la comparaison. */
    public int firstDifference(Recording other) {
        if (aligned!=other.aligned || !setup.equals(other.setup) || samples.size() != other.samples.size()) throw new IllegalArgumentException();
        int first = -1;
        for (int i = 0; i < samples.size(); i++) {
            var a = samples.get(i);
            var b = other.samples.get(i);
            if (a.level(0) < 0 || b.level(0) < 0 || i > 0 &&
                    (!a.follows(samples.get(i-1), 0) || !b.follows(other.samples.get(i-1), 0))) throw new IllegalArgumentException();
            if (aligned && a.level(1)!=b.level(1)) throw new IllegalArgumentException("P2");
            if (first < 0 && a.level(0) != b.level(0)) first = i;
        }
        return first;
    }
}
