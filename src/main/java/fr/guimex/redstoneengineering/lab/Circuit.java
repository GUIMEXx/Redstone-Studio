package fr.guimex.redstoneengineering.lab;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.StringJoiner;

/**
 * Deux entrées A/B et quatre colonnes de deux cellules. Chaque connexion avance
 * d'au moins une colonne. La dernière colonne produit les sorties S et C.
 */
public record Circuit(List<Cell> cells) {
    public enum Gate {
        WIRE, NOT, XOR, AND, OR, SUM, CARRY;

        public boolean binary() {
            return this != WIRE && this != NOT;
        }

        int eval(int a, int b) {
            return switch (this) {
                case WIRE -> a;
                case NOT -> 1 - a;
                case SUM, XOR -> a ^ b;
                case CARRY, AND -> a & b;
                case OR -> a | b;
            };
        }
    }

    public record Cell(Gate gate, int left, int right, int delay) {
        public Cell {
            Objects.requireNonNull(gate);
            if (delay < 0 || delay > 15) throw new IllegalArgumentException("0…15");
        }
    }

    public record Event(int tick, int row, int node, int value, boolean fault) {}

    /** L'instantané n'altère ni le circuit de départ ni les événements déjà calculés. */
    public record Frame(int tick, int row, String state, Event event) {
        public String output() { return state.substring(8); }
    }

    public record Run(List<Frame> frames, List<Integer> ends) {
        public Run {
            frames = List.copyOf(frames);
            ends = List.copyOf(ends);
        }

        public List<String> outputs() {
            return ends.stream().map(index -> frames.get(index).output()).toList();
        }

        /** Indice à partir de zéro, −1 si les deux chronologies sont identiques. */
        public int firstDifference(String observation) {
            if (observation.length() > 200) throw new IllegalArgumentException("200");
            String[] actual = observation.strip().split("\\s+");
            for (String s : actual) if (!s.matches("[01]{2}|\\?")) throw new IllegalArgumentException("00…11 / ?");
            var expected = outputs();
            int size = Math.min(actual.length, expected.size());
            for (int i = 0; i < size; i++) if (!expected.get(i).equals(actual[i])) return i;
            return expected.size() == actual.length ? -1 : size;
        }
    }

    public Circuit {
        cells = List.copyOf(cells);
        if (cells.size() != 8) throw new IllegalArgumentException("8");
        for (int i = 0; i < 8; i++) {
            Cell c = cells.get(i);
            int limit = 2 + i / 2 * 2;
            if (c.left < 0 || c.left >= limit || c.right < 0 || c.right >= limit) {
                throw new IllegalArgumentException(name(i + 2) + " ← ?");
            }
        }
    }

    public static String name(int node) {
        return switch (node) {
            case 0 -> "A";
            case 1 -> "B";
            case 8 -> "S";
            case 9 -> "C";
            default -> Integer.toString(node);
        };
    }

    public static Circuit empty() {
        var cells = new ArrayList<Cell>();
        for (int i = 0; i < 8; i++) cells.add(new Cell(Gate.WIRE, i, i, 0));
        return new Circuit(cells);
    }

    public static Circuit halfAdder() {
        return empty().with(2, new Cell(Gate.XOR, 0, 1, 2)).with(3, new Cell(Gate.AND, 0, 1, 1));
    }

    public Circuit with(int node, Cell cell) {
        if (node < 2 || node > 9) throw new IllegalArgumentException("2…9");
        var next = new ArrayList<>(cells);
        next.set(node - 2, cell);
        return new Circuit(next);
    }

    /** Réutilise les deux sorties d'un demi-additionneur, avec les mêmes entrées. */
    public Circuit insertAdder(int column, int a, int b) {
        int n = 2 * column;
        return with(n, new Cell(Gate.SUM, a, b, 2)).with(n + 1, new Cell(Gate.CARRY, a, b, 1));
    }

    /** Supprime uniquement les paires terminales de fils directs, sans perdre les délais. */
    public int span() {
        int width = 4;
        while (width > 1 && direct(2 * width - 2) && direct(2 * width - 1)) width--;
        return width;
    }

    private boolean direct(int index) {
        Cell c = cells.get(index);
        return c.gate == Gate.WIRE && c.left == index && c.delay == 0;
    }

    /** Copie un bloc à deux entrées et deux sorties. Ses entrées deviennent la colonne précédente. */
    public Circuit insert(int column, Circuit block) {
        int width = block.span();
        if (column < 1 || column > 5 - width) throw new IllegalArgumentException("1…" + (5 - width));
        int offset = 2 * (column - 1);
        var next = new ArrayList<>(cells);
        for (int i = 0; i < width * 2; i++) {
            var source = block.cells.get(i);
            next.set(i + offset, new Cell(source.gate, source.left + offset, source.right + offset, source.delay));
        }
        return new Circuit(next);
    }

    /** Raccorde une sortie à une entrée d’une colonne ultérieure. Aucun cycle implicite. */
    public Circuit connect(int source, int destination, boolean lower) {
        if (destination < 2 || destination > 9 || source < 0 || source / 2 >= destination / 2)
            throw new IllegalArgumentException("A/B → S/C");
        Cell previous = cells.get(destination - 2);
        if (!previous.gate.binary()) return with(destination, new Cell(previous.gate, source, source, previous.delay));
        return with(destination, new Cell(previous.gate, lower ? previous.left : source,
                lower ? source : previous.right, previous.delay));
    }

    /** Événements dont dépend une sortie à la ligne indiquée, dans l’ordre temporel simulé. */
    public List<Event> causes(Run run, int row, int output) {
        if (row < 0 || row >= run.ends.size() || output < 0 || output > 9) throw new IllegalArgumentException("A…C");
        boolean[] needed = new boolean[10];
        needed[output] = true;
        for (int n = output; n >= 2; n--) {
            if (!needed[n]) continue;
            Cell cell = cells.get(n - 2);
            needed[cell.left] = true;
            if (cell.gate.binary()) needed[cell.right] = true;
        }
        int end = run.ends.get(row);
        return run.frames.subList(end - 9, end + 1).stream().map(frame -> frame.event()).filter(e -> needed[e.node]).toList();
    }

    /** Une capture ABSC garde l’ordre réel des quatre voies. Un trou n’est jamais converti en zéro. */
    public record Comparison(int row, int firstUnknown, int checked, String expected, String measured, boolean inputMismatch) {}

    public static Comparison compare(Run run, String observed, boolean withInputs) {
        if (observed.length() > 320) throw new IllegalArgumentException("64");
        String[] readings = observed.strip().split("\\s+");
        if (readings.length > 64) throw new IllegalArgumentException("64");
        for (var entry : readings) {
            if (!entry.equals("?") && !entry.matches(withInputs ? "[01]{4}" : "[01]{2}"))
                throw new IllegalArgumentException(withInputs ? "ABSC / ?" : "SC / ?");
        }
        int gap = -1, checked = 0;
        for (int i = 0; i < run.ends.size(); i++) {
            Frame frame = run.frames.get(run.ends.get(i));
            if (i >= readings.length || readings[i].equals("?")) {
                if (gap < 0) gap = i;
                continue;
            }
            String expected = (withInputs ? frame.state.substring(0, 2) : "") + frame.output();
            checked++;
            if (!readings[i].equals(expected)) return new Comparison(i, gap, checked, expected, readings[i],
                    withInputs && !readings[i].regionMatches(0, expected, 0, 2));
        }
        int extra = readings.length > run.ends.size() ? run.ends.size() : -1;
        return new Comparison(extra, gap, checked, "", "", false);
    }

    /**
     * Simule les temps de stabilisation par niveau, sans prétendre reproduire les
     * impulsions intermédiaires du moteur redstone. Le défaut force une sortie à zéro.
     */
    public Run simulate(String inputs, boolean timed, int faultNode) {
        if (inputs.length() > 191 || faultNode < -1 || faultNode > 9) throw new IllegalArgumentException("A…C");
        String[] rows = inputs.strip().split("\\s+");
        if (rows.length > 64) throw new IllegalArgumentException("64");
        var frames = new ArrayList<Frame>();
        var ends = new ArrayList<Integer>();
        int start = 0;
        var state = "??????????".toCharArray();
        for (int row = 0; row < rows.length; row++) {
            if (!rows[row].matches("[01]{2}")) throw new IllegalArgumentException("00…11");
            int[] values = new int[10];
            int[] times = new int[10];
            var events = new ArrayList<Event>(10);
            for (int node = 0; node < 10; node++) {
                if (node < 2) {
                    values[node] = rows[row].charAt(node) - '0';
                    times[node] = start;
                } else {
                    Cell c = cells.get(node - 2);
                    values[node] = c.gate.eval(values[c.left], values[c.right]);
                    times[node] = timed ? Math.max(times[c.left], c.gate.binary() ? times[c.right] : 0) + c.delay : start;
                }
                if (node == faultNode) values[node] = 0;
                events.add(new Event(times[node], row, node, values[node], node == faultNode));
            }
            events.sort(Comparator.comparingInt((Event event) -> event.tick()).thenComparingInt(event -> event.node()));
            for (Event e : events) {
                state[e.node] = (char) ('0' + e.value);
                frames.add(new Frame(e.tick, row, new String(state), e));
            }
            ends.add(frames.size() - 1);
            start = events.getLast().tick + 1;
        }
        return new Run(frames, ends);
    }

    public String export() {
        var out = new StringJoiner(";", "RE-SIM-1|", "");
        for (Cell c : cells) out.add(c.gate + "," + c.left + "," + c.right + "," + c.delay);
        return out.toString();
    }

    public static Circuit read(String text) {
        if (text.length() > 512 || !text.startsWith("RE-SIM-1|")) throw new IllegalArgumentException("RE-SIM-1");
        var result = new ArrayList<Cell>();
        for (String entry : text.substring(9).split(";", -1)) {
            String[] fields = entry.split(",", -1);
            if (fields.length != 4) throw new IllegalArgumentException("4");
            result.add(new Cell(Gate.valueOf(fields[0]), Integer.parseInt(fields[1]),
                    Integer.parseInt(fields[2]), Integer.parseInt(fields[3])));
        }
        return new Circuit(result);
    }

    /** Schéma abstrait et annoté de composants isolés, en ticks redstone. */
    public String schematic() {
        var out = new StringJoiner(";", "RE-RS-1|", "");
        for (Cell c : cells) {
            String part;
            if (c.gate == Gate.WIRE && c.delay == 0) part = "DUST";
            else if (c.gate == Gate.WIRE && c.delay <= 4) part = "REPEATER" + c.delay;
            else if (c.gate == Gate.NOT && c.delay == 1) part = "TORCH";
            else throw new IllegalArgumentException(c.gate + " / " + c.delay);
            out.add(part + "<" + c.left);
        }
        return out.toString();
    }

    public static Circuit fromSchematic(String text) {
        if (text.length() > 512 || !text.startsWith("RE-RS-1|")) throw new IllegalArgumentException("RE-RS-1");
        var result = new ArrayList<Cell>();
        for (String item : text.substring(8).toUpperCase(Locale.ROOT).split(";",-1)) {
            if (!item.matches("(DUST|TORCH|REPEATER[1-4])<[0-7]")) throw new IllegalArgumentException(item);
            int pin = item.charAt(item.length() - 1) - '0';
            boolean torch = item.startsWith("TORCH");
            int delay = torch ? 1 : item.startsWith("DUST") ? 0 : item.charAt(8) - '0';
            result.add(new Cell(torch ? Gate.NOT : Gate.WIRE, pin, pin, delay));
        }
        return new Circuit(result);
    }
}
