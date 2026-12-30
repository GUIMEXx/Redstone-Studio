package fr.guimex.redstoneengineering.lab;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Laboratoire de mots binaires. Une unité temporelle est un tick virtuel. */
public final class Bench {
    public enum Operation {
        XOR, OR, AND, ADD, SUB;

        int eval(int a, int b, int mask) {
            return switch (this) {
                case XOR -> a ^ b;
                case OR -> a | b;
                case AND -> a & b;
                case ADD -> (a + b) & mask;
                case SUB -> (a - b) & mask;
            };
        }
    }

    /** Un échantillon lu avant la stabilisation observe la valeur du cycle précédent. */
    public record Plan(int bits, Operation expected, Operation implementation, int settle, int delay,
                       long seed, int samples, int cycles) {
        public Plan {
            if (bits < 1 || bits > 8 || settle < 0 || settle > 255 || delay < 0 || delay > 255
                    || samples < 0 || samples > 65_536 || cycles < 1 || cycles > 256) {
                throw new IllegalArgumentException("bits 1…8 · t 0…255 · n 0…65536 · × 1…256");
            }
            if ((long) (samples == 0 ? 1 << (2 * bits) : samples) * cycles > 1_048_576) {
                throw new IllegalArgumentException("≤ 1 048 576");
            }
        }

        /** Description compacte et versionnée, indépendante du rapport de résultats. */
        public String export() {
            return "RE-BENCH-1|" + bits + "|" + expected + "|" + implementation + "|"
                    + settle + "|" + delay + "|" + seed + "|" + samples + "|" + cycles;
        }

        public static Plan read(String settings) {
            if (settings.length() > 128) throw new IllegalArgumentException("128");
            String[] parts = settings.strip().split("\\|", -1);
            if (parts.length != 9 || !parts[0].equals("RE-BENCH-1")) throw new IllegalArgumentException("RE-BENCH-1");
            return new Plan(Integer.parseInt(parts[1]), Operation.valueOf(parts[2]), Operation.valueOf(parts[3]),
                    Integer.parseInt(parts[4]), Integer.parseInt(parts[5]), Long.parseLong(parts[6]),
                    Integer.parseInt(parts[7]), Integer.parseInt(parts[8]));
        }

        public int size() {
            return samples == 0 ? 1 << (bits * 2) : samples;
        }
    }

    public record Reading(int cycle, int index, int tick, int a, int b, int expected, int actual) {
        public boolean passed() {
            return expected == actual;
        }
    }

    public record Report(Scenario scenario, int tested, List<Reading> first, Reading last, int previousPair) {
        public Plan plan() { return scenario.plan(); }

        /** Rejoue l'étape à l'identique, y compris les entrées précédentes si la lecture est précoce. */
        public Reading replay(Operation device, int delay) {
            if (delay<0 || delay>255) throw new IllegalArgumentException("0…255");
            int bits=plan().bits(), mask=(1<<bits)-1;
            int settle=scenario.steps().isEmpty()?plan().settle():scenario.steps().get(last.index).settle();
            int previous=previousPair<0 ? 0 : device.eval(previousPair>>bits,previousPair&mask,mask);
            int actual=settle<delay ? previous : device.eval(last.a,last.b,mask);
            return new Reading(last.cycle,last.index,last.tick,last.a,last.b,last.expected,actual);
        }

        public String diagnostic() {
            if (last.passed()) return "OK";
            int settled=plan().implementation().eval(last.a,last.b,(1<<plan().bits())-1);
            return settled==last.expected ? "TIME" : "VALUE";
        }

        public String export() {
            var out = new StringBuilder("RE-LAB-1 · virtual\n" + scenario.export() + "\n" + plan() + "\n" + diagnostic()
                    + "\ntested=" + tested + "\ncycle,index,tick,A,B,expected,observed\n");
            for (var r : first) append(out, r);
            if (!first.contains(last)) append(out, last);
            return out.toString();
        }

        private static void append(StringBuilder out, Reading r) {
            out.append(r.cycle).append(',').append(r.index).append(',').append(r.tick).append(',')
                    .append(r.a).append(',').append(r.b).append(',').append(r.expected).append(',')
                    .append(r.actual).append('\n');
        }
    }

    private Bench() {}

    /** Arrêt au premier écart. La mémoire conserve les huit premiers résultats et le dernier. */
    public static Report run(Plan plan) {
        return run(new Scenario(plan,List.of()));
    }

    public static Report run(Scenario scenario) {
        var plan=scenario.plan();
        int mask = (1 << plan.bits) - 1;
        var random = new Random(plan.seed);
        var first = new ArrayList<Reading>(8);
        int previous = 0;
        int elapsed=0, previousPair=-1;
        int total = scenario.total();
        for (int i = 0; i < total; i++) {
            int index=i%scenario.size();
            var step=scenario.steps().isEmpty()?null:scenario.steps().get(index);
            int pair = step!=null ? (step.a()<<plan.bits)|step.b()
                    : plan.samples == 0 ? index : random.nextInt(1 << (2 * plan.bits));
            int settle=step==null?plan.settle:step.settle();
            int a = pair >> plan.bits;
            int b = pair & mask;
            int next = plan.implementation.eval(a, b, mask);
            int observed = settle < plan.delay ? previous : next;
            previous = next;
            int expected = step==null ? plan.expected.eval(a, b, mask) : step.expected();
            if (i < 8 || i + 1 == total || expected != observed) {
                var reading = new Reading(i / scenario.size(), index, elapsed + settle,
                        a, b, expected, observed);
                if (i < 8) first.add(reading);
                if (!reading.passed() || i + 1 == total) {
                    return new Report(scenario, i + 1, List.copyOf(first), reading,previousPair);
                }
            }
            previousPair=pair;
            elapsed+=Math.max(plan.delay,settle)+1;
        }
        throw new AssertionError();
    }
}
