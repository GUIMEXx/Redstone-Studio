package fr.guimex.redstoneengineering.instruments;

import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Copie autonome et bornée. Aucun identifiant de monde, de joueur ou de machine. */
public record TraceRecord(Instant saved, List<String> names, List<Frame> frames, long markA, long markB) {
    private static final String SCALE = "0123456789ABCDEF";
    public TraceRecord {
        names = List.copyOf(names);
        frames = List.copyOf(frames);
        if (saved == null || names.isEmpty() || names.size() > 16 || frames.isEmpty()
                || frames.size() > SignalTrace.CAPACITY || markA < -1 || markB < -1) throw invalid();
        for (String name : names)
            if (name.length() > 32 || name.chars().anyMatch(Character::isISOControl)) throw invalid();
        Frame prev = null;
        for (Frame f : frames) {
            if (f.width() != names.size() || f.tick < 0 ||
                    prev != null && (f.tick <= prev.tick || f.nanos < prev.nanos)) throw invalid();
            prev = f;
        }
    }

    private static IllegalArgumentException invalid() { return new IllegalArgumentException("Invalid trace"); }

    /** Format texte. Un niveau par chiffre hexadécimal, M ou L pour le poids de la première voie. */
    public String encode() {
        var b = new StringBuilder("RE1 ").append(saved).append(' ').append(markA).append(' ').append(markB)
                .append('\n').append(String.join("\t", names));
        for (Frame f : frames) {
            b.append('\n').append(f.tick).append(' ').append(Math.subtractExact(f.nanos, frames.getFirst().nanos))
                    .append(f.reversed ? " L " : " M ");
            for (int i = 0; i < names.size(); i++) b.append(f.level(i) < 0 ? '?' : SCALE.charAt(f.level(i)));
        }
        return b.toString();
    }

    public static TraceRecord decode(String raw) {
        if (raw == null || raw.length() > 65536) throw invalid();
        String[] lines = raw.split("\n", SignalTrace.CAPACITY + 3);
        if (lines.length < 3 || lines.length > SignalTrace.CAPACITY + 2) throw invalid();
        var header = lines[0].split(" ", 5);
        if (header.length != 4 || !header[0].equals("RE1")) throw invalid();
        var names = List.of(lines[1].split("\t", -1));
        if (names.size() > 16) throw invalid();
        var samples = new ArrayList<Frame>();
        for (int k = 2; k < lines.length; k++) {
            var row = lines[k].split(" ", 5);
            if (row.length != 4 || !(row[2].equals("L") || row[2].equals("M"))
                    || row[3].length() != names.size()) throw invalid();
            var values = new int[names.size()];
            for (int i = 0; i < values.length; i++) {
                char c = row[3].charAt(i);
                values[i] = SCALE.indexOf(c);
                if (values[i] < 0 && c != '?') throw invalid();
            }
            long nanos = Long.parseLong(row[1]);
            if (nanos < 0 || k == 2 && nanos != 0) throw invalid();
            samples.add(new Frame(Long.parseLong(row[0]), nanos, row[2].equals("L"), values));
        }
        return new TraceRecord(Instant.parse(header[1]), names, samples,
                Long.parseLong(header[2]), Long.parseLong(header[3]));
    }

    /** Durée réelle entre deux repères encore présents, même après réimportation. */
    public java.util.OptionalLong markerDuration() {
        int a = locate(markA), b = locate(markB);
        if (a < 0 || b < 0) return java.util.OptionalLong.empty();
        long elapsed = frames.get(Math.max(a,b)).nanos - frames.get(Math.min(a,b)).nanos;
        return elapsed < 0 ? java.util.OptionalLong.empty() : java.util.OptionalLong.of(elapsed);
    }

    public int locate(long tick) {
        for (int i = 0; i < frames.size(); i++) if (frames.get(i).tick == tick) return i;
        return -1;
    }

    /** Index de départ avec le curseur centré lorsque les données disponibles le permettent. */
    public int window(int cursor, int span) {
        if (span < 1 || cursor < 0 || cursor >= frames.size()) throw invalid();
        return Math.clamp(cursor - span / 2, 0, Math.max(0, frames.size() - span));
    }

    /** Les niveaux, les noms et l'ordre du bus sont ceux de l'enregistrement. */
    public String markdown() {
        return "# Redstone Studio · " + saved + "\n\nGT · ns · MSB/LSB · 0…F (0…15) · ?\n\n"
                + "```text\n" + encode().replace('`', '\'') + "\n```\n";
    }
}
