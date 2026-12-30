package fr.guimex.redstoneengineering.lab;

import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;

import java.util.ArrayList;
import java.util.List;

/** Lecture ponctuelle d'un historique. Toute case absente ou inconnue reste explicitement inconnue. */
public final class TraceAlignment {
    private TraceAlignment() {}

    public record Capture(long start, long end, int stride, List<String> rows) {
        public Capture {
            rows = List.copyOf(rows);
        }

        public String observation() {
            return String.join(" ", rows);
        }
    }

    /**
     * Aligne la dernière sortie sur un tick explicite. L'ordre des sondes est celui
     * de chaque trame, avec l'option d'inversion enregistrée par l'instrument.
     */
    public static Capture capture(List<Frame> trace, int width, int count, int stride, int offset) {
        if (trace.isEmpty()) throw new IllegalArgumentException("∅");
        if (width < 1 || width > 16 || count < 1 || count > 64 || stride < 1 || stride > 511
                || offset < 0 || offset > 511) throw new IllegalArgumentException("1–16 bits / 1–64 / 0–511 GT");
        var rows = new ArrayList<String>(count);
        long end = trace.getLast().tick - offset;
        long start = end - (long) stride * (count - 1);
        int index = 0;
        for (int i = 0; i < count; i++) {
            long tick = start + (long) stride * i;
            while (index < trace.size() && trace.get(index).tick < tick) index++;
            String bits = "?";
            if (index < trace.size() && trace.get(index).tick == tick) {
                Frame frame = trace.get(index);
                bits = frame.bus(width, frame.reversed);
            }
            rows.add(bits.indexOf('?') < 0 ? bits : "?");
        }
        return new Capture(start, end, stride, rows);
    }
}
