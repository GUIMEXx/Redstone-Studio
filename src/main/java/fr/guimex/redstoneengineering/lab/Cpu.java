package fr.guimex.redstoneengineering.lab;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

/**
 * Machine d'étude à quatre registres 16 bits, mémoire de données 256 × 16,
 * ROM 32 × 16 et deux ports d'entrée et sortie. Aucun accès au monde.
 */
public final class Cpu {
    public static final int INSTRUCTION_LIMIT = 1024;
    public static final String DEMO = "LDI R0 10; LDI R1 5; ADD R0 R1; OUT R0; HALT";
    public static final String ISA = "HALT LDI ADD SUB AND OR XOR MOV LOAD STORE JMP JNZ IN OUT NOT SHL";
    public enum Phase { FETCH, DECODE, EXECUTE }
    public enum Op {
        HALT, LDI, ADD, SUB, AND, OR, XOR, MOV, LOAD, STORE, JMP, JNZ, IN, OUT, NOT, SHL
    }

    /** Le rang d'un mnémonique fixe son opcode. Son microprogramme choisit une opération compatible. */
    public record Profile(List<Op> isa, List<Op> microcode) {
        public Profile {
            isa = List.copyOf(isa);
            microcode = List.copyOf(microcode);
            if (isa.size() != 16 || microcode.size() != 16 || isa.stream().distinct().count() != 16
                    || isa.getFirst() != Op.HALT) throw new IllegalArgumentException("16 · HALT = 0");
            for (int i = 0; i < 16; i++) {
                if (!form(isa.get(i)).equals(form(microcode.get(i)))) throw new IllegalArgumentException(isa.get(i).name());
            }
        }

        public static Profile parse(String isa, String microcode) {
            return new Profile(words(isa), words(microcode));
        }

        public static final String HARDWARE = "R4x16,ROM32x16,RAM256x16,PC5,ALU16,IN16,OUT16";

        public String export() {
            return "RE-PROFILE-1|" + HARDWARE + "|" + Image.join(isa) + "|" + Image.join(microcode);
        }

        public String exportIsa() {
            return "RE-ISA-1|" + Image.join(isa) + "|" + Image.join(microcode);
        }

        public static Profile read(String text) {
            if (text.length() > 400) throw new IllegalArgumentException("400");
            String[] fields = text.strip().split("\\|", -1);
            if (fields.length == 4 && fields[0].equals("RE-PROFILE-1") && fields[1].equals(HARDWARE))
                return parse(fields[2], fields[3]);
            if (fields.length == 3 && fields[0].equals("RE-ISA-1")) return parse(fields[1], fields[2]);
            throw new IllegalArgumentException("RE-PROFILE-1 / RE-ISA-1");
        }

        private static List<Op> words(String line) {
            if (line.length() > 160) throw new IllegalArgumentException("160");
            return Arrays.stream(line.trim().toUpperCase(Locale.ROOT).split("\\s+")).<Op>map(Op::valueOf).toList();
        }

        public int encode(String source) {
            if (source.length() > 1024) throw new IllegalArgumentException("1024");
            String line = source.strip().toUpperCase(Locale.ROOT);
            if (line.isEmpty() || line.startsWith(",") || line.endsWith(",") || line.matches(".*,\\s*,.*"))
                throw new IllegalArgumentException("opcode · R0…R3 / 0…255");
            String[] t = line.split("[,\\s]+", -1);
            Op op = Op.valueOf(t[0]);
            String form = form(op);
            if (t.length != form.length() + 1) throw new IllegalArgumentException(op.name() + " " + form);
            int word = isa.indexOf(op) << 12;
            for (int i = 0; i < form.length(); i++) {
                String operand = t[i + 1];
                switch (form.charAt(i)) {
                    case 'R' -> {
                        if (!operand.matches("R[0-3]")) throw new IllegalArgumentException("R0…R3");
                        word |= (operand.charAt(1) - '0') << (10 - 2 * i);
                    }
                    case 'A', 'N' -> {
                        int max = form.charAt(i) == 'A' ? 31 : 255;
                        int number = operand.startsWith("0X")
                                ? Integer.parseInt(operand.substring(2), 16) : Integer.parseInt(operand);
                        if (number < 0 || number > max) throw new IllegalArgumentException("0…" + max);
                        word |= number;
                    }
                    default -> throw new AssertionError();
                }
            }
            return word;
        }

        public String decode(int word) {
            if (word < 0 || word > 65535) throw new IllegalArgumentException("0000…FFFF");
            Op op = isa.get(word >>> 12);
            var result = new StringBuilder(op.name());
            String form = form(op);
            for (int i = 0; i < form.length(); i++) {
                if (form.charAt(i) == 'R') result.append(" R").append((word >> (10 - i * 2)) & 3);
                else result.append(' ').append(word & 255);
            }
            if (encode(result.toString()) != word) throw new IllegalArgumentException("0x%04X".formatted(word));
            return result.toString();
        }

        public int[] assemble(String program) {
            if (program.length() > 1024 || program.isBlank()) throw new IllegalArgumentException("1…1024");
            var lines = program.strip().split("[;\\r\\n]+");
            if (lines.length < 1 || lines.length > 32) throw new IllegalArgumentException("ROM 1…32");
            int[] words = new int[32];
            for (int i = 0; i < lines.length; i++) {
                try {
                    words[i] = encode(lines[i]);
                } catch (IllegalArgumentException ex) {
                    throw new IllegalArgumentException("@" + i + " · " + lines[i].strip() + " · " + ex.getMessage(), ex);
                }
            }
            return words;
        }

        public String disassemble(int[] words) {
            if (words.length != 32) throw new IllegalArgumentException("ROM 32");
            var lines = new StringJoiner("; ");
            int last = 31;
            while (last > 0 && words[last - 1] == 0 && words[last] == 0) last--;
            for (int i = 0; i <= last; i++) lines.add(decode(words[i]));
            return lines.toString();
        }

        public static String form(Op op) {
            return switch (op) {
                case HALT -> "";
                case JMP -> "A";
                case JNZ -> "RA";
                case LDI, LOAD, STORE -> "RN";
                case IN, OUT, NOT, SHL -> "R";
                default -> "RR";
            };
        }
    }

    public record Image(Profile profile, List<Integer> words) {
        public Image {
            words = List.copyOf(words);
            if (words.size() != 32) throw new IllegalArgumentException("ROM 32");
            for (var word : words) profile.decode(word);
        }

        public static Image program(Profile profile, String source) {
            return new Image(profile, Arrays.stream(profile.assemble(source)).boxed().toList());
        }

        public String source() {
            return profile.disassemble(words.stream().mapToInt(value -> value.intValue()).toArray());
        }

        public String export() {
            return "RE-CPU-1|" + join(profile.isa) + "|" + join(profile.microcode) + "|" + source();
        }

        private static String join(List<Op> ops) {
            return String.join(" ", ops.stream().map(op -> op.name()).toList());
        }

        public static Image read(String text) {
            if (text.length() > 1500) throw new IllegalArgumentException("1500");
            var parts = text.strip().split("\\|",-1);
            if (parts.length != 4 || !parts[0].equals("RE-CPU-1")) throw new IllegalArgumentException("RE-CPU-1");
            return program(Profile.parse(parts[1], parts[2]), parts[3]);
        }
    }

    private final int[] reg = new int[4];
    private final int[] ram = new int[256];
    private long revision;
    private MemoryEdit lastChange;
    private int pc;
    private int ir;
    private int input;
    private int output;
    private int tick;
    private boolean halted;
    private Phase phase;
    private String bus;
    private Image rom;
    private Image backup;
    private final ArrayList<String> trace = new ArrayList<>();

    public Cpu() {
        rom = Image.program(Profile.parse(ISA, ISA), DEMO);
        reset();
    }

    public void reset() {
        revision++;
        lastChange = null;
        Arrays.fill(reg, 0);
        Arrays.fill(ram, 0);
        pc = ir = output = tick = 0;
        halted = false;
        phase = Phase.FETCH;
        bus = "—";
        trace.clear();
    }

    public List<String> differences(Image candidate) {
        var result = new ArrayList<String>();
        if (!rom.profile.equals(candidate.profile)) result.add("ISA / µ");
        for (int i = 0; i < 32; i++) {
            int old = rom.words.get(i);
            int next = candidate.words.get(i);
            if (old != next) {
                result.add("@%02d  %04X → %04X  Δ %s".formatted(i, old, next,
                        Integer.toBinaryString(65536 | (old ^ next)).substring(1)));
            }
        }
        return List.copyOf(result);
    }

    /** L'autorisation porte seulement sur l'image virtuelle dont l'aperçu a été accepté. */
    public boolean write(Image proposed, boolean approved) {
        if (!approved) return false;
        var copy = Image.read(proposed.export());
        if (!copy.equals(proposed)) throw new IllegalArgumentException("ROM");
        backup = rom;
        rom = copy;
        reset();
        return read().equals(proposed);
    }

    public boolean restore() {
        return backup != null && write(backup, true);
    }

    public Image read() { return rom; }
    public int register(int index) { return reg[index]; }
    public int memory(int index) { return ram[index]; }
    public int output() { return output; }
    public int pc() { return pc; }
    public int tick() { return tick; }
    public Phase phase() { return phase; }
    public String bus() { return bus; }
    public boolean halted() { return halted; }
    public List<String> trace() { return List.copyOf(trace); }
    public String current() { return rom.profile.decode(rom.words.get(pc)); }

    public record MemoryEdit(int address, int before, int after, long revision) {
        public MemoryEdit {
            if (address < 0 || address >= 256 || before < 0 || before > 65535 || after < 0 || after > 65535)
                throw new IllegalArgumentException("RAM 0…255 / 0…65535");
        }
        public String difference() {
            return "RAM[%d]  %04X → %04X  Δ %s".formatted(address, before, after,
                    Integer.toBinaryString(65536 | (before ^ after)).substring(1));
        }
    }

    public MemoryEdit preview(int address, int after) {
        if (address < 0 || address >= ram.length) throw new IllegalArgumentException("RAM 0…255");
        return new MemoryEdit(address, ram[address], after, revision);
    }

    public boolean patch(MemoryEdit change, boolean approved) {
        if (!approved || !change.equals(preview(change.address(), change.after()))) return false;
        lastChange = change;
        ram[change.address()] = change.after();
        revision++;
        return memory(change.address()) == change.after();
    }

    public MemoryEdit undoPreview() {
        return lastChange == null ? null : preview(lastChange.address(), lastChange.before());
    }

    public void input(int value) {
        if (value < 0 || value > 65535) throw new IllegalArgumentException("0…65535");
        input = value;
    }

    public void step() {
        if (halted) return;
        revision++;
        int address = pc;
        Phase before = phase;
        switch (phase) {
            case FETCH -> {
                ir = rom.words.get(pc);
                bus = "ROM[%02d] → IR %04X".formatted(pc, ir);
                phase = Phase.DECODE;
            }
            case DECODE -> {
                bus = rom.profile.decode(ir) + " → µ" + rom.profile.microcode.get(ir >>> 12);
                phase = Phase.EXECUTE;
            }
            case EXECUTE -> {
                execute(rom.profile.microcode.get(ir >>> 12));
                phase = Phase.FETCH;
            }
        }
        if (trace.size() == 128) trace.removeFirst();
        trace.add(++tick + " @" + address + " " + before + " " + bus);
    }

    public void instruction() {
        do step(); while (!halted && phase != Phase.FETCH);
    }

    /** S'arrête avant lecture de l'adresse, à HALT ou après 1 024 instructions. */
    public void run(int breakpoint) {
        if (breakpoint < -1 || breakpoint > 31) throw new IllegalArgumentException("−1…31");
        for (int i = 0; i < INSTRUCTION_LIMIT && !halted; i++) {
            if (phase == Phase.FETCH && pc == breakpoint) return;
            instruction();
        }
    }

    private void execute(Op op) {
        int d = (ir >> 10) & 3;
        int src = reg[(ir >> 8) & 3];
        int n = ir & 255;
        int next = (pc + 1) & 31;
        int value = reg[d];
        switch (op) {
            case HALT -> { halted = true; bus = "HALT"; return; }
            case STORE -> { ram[n] = value; bus = "RAM[" + n + "] ← " + value; }
            case OUT -> { output = value; bus = "OUT ← " + output; }
            case JMP, JNZ -> {
                if (op == Op.JMP || value != 0) next = n;
                bus = "PC ← " + next;
            }
            default -> {
                reg[d] = 65535 & switch (op) {
                    case LDI -> n;
                    case LOAD -> ram[n];
                    case IN -> input;
                    case NOT -> ~value;
                    case SHL -> value << 1;
                    case MOV -> src;
                    case ADD -> value + src;
                    case SUB -> value - src;
                    case AND -> value & src;
                    case OR -> value | src;
                    case XOR -> value ^ src;
                    default -> throw new AssertionError();
                };
                bus = "R" + d + " ← " + reg[d];
            }
        }
        pc = next;
    }
}
