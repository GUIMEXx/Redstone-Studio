package fr.guimex.redstoneengineering.lab;

import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;
import org.junit.jupiter.api.Test;

import static fr.guimex.redstoneengineering.lab.Bench.Operation.*;
import static org.junit.jupiter.api.Assertions.*;

class LaboratoryTest {
    @Test void rejectsEmptyOperandsWithADiagnostic() {
        var profile = Cpu.Profile.parse(Cpu.ISA, Cpu.ISA);
        for (String invalid : java.util.List.of(",", ",,,", " , , ", "HALT,", "ADD R0, , R1", "LDI R0,"))
            assertThrows(IllegalArgumentException.class, () -> profile.encode(invalid));
        assertEquals(profile.encode("LDI R0 5"), profile.encode("LDI R0, 5"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> profile.assemble("HALT; ,,,"))
                .getMessage().startsWith("@1"));
    }

    @Test void comparesInstrumentFramesDespiteGapsAndReversedBus() {
        var trace = java.util.List.<Frame>of(
                new Frame(20,1,false,0,15),
                new Frame(22,2,true,0,1),
                new Frame(23,3,false,0,-1),
                new Frame(24,4,false,15,13,5,8));
        assertEquals("01 ? 10 ?", TraceAlignment.capture(trace,2,4,1,1).observation());
        assertEquals("01 10 11", TraceAlignment.capture(trace,2,3,2,0).observation());
        assertEquals("1111", TraceAlignment.capture(trace,4,1,1,0).observation());
        assertEquals("?", TraceAlignment.capture(trace,5,1,1,0).observation());
        assertThrows(IllegalArgumentException.class, () -> TraceAlignment.capture(java.util.List.of(),2,1,1,0));
    }

    @Test void allThreeInputFunctionsRoundTrip() {
        for (int i = 0; i < 256; i++) {
            var f = Logic.parse(Logic.simplify(i));
            assertEquals(i, f.table());
            assertEquals(i, Logic.fromRows(f.rows()));
        }
        var original = Logic.parse("(NON A ET B ET C) OU (A ET B ET C)");
        assertEquals("B & C", Logic.simplify(original.table()));
        assertTrue(original.equivalent(Logic.parse("B AND C")));
        assertFalse(original.equivalent(Logic.parse("B XOR C")));
        assertThrows(IllegalArgumentException.class, () -> Logic.parse("A & (B | D)"));
    }

    @Test void xorObservesSettleDelayAndExhaustion() {
        var result = Bench.run(new Bench.Plan(1, XOR, XOR, 2, 2, 1, 0, 1));
        assertEquals(4, result.tested());
        assertEquals(11, result.last().tick());
        assertEquals(2, result.first().stream().filter(r -> r.actual() == 1).count());
        var early = Bench.run(new Bench.Plan(1, XOR, XOR, 1, 2, 1, 0, 2));
        assertEquals(2, early.tested());
        assertFalse(early.last().passed());
        var full = Bench.run(new Bench.Plan(8, ADD, ADD, 0, 0, 0, 0, 1));
        assertEquals(65536, full.tested());
        assertEquals(254, full.last().actual());
        assertThrows(IllegalArgumentException.class, () -> new Bench.Plan(8, ADD, ADD, 0, 0, 0, 0, 17));
    }

    @Test void reproducibleDivergenceAndRepair() {
        var fault = new Bench.Plan(8, XOR, OR, 4, 3, 42, 1000, 5);
        assertEquals(fault, Bench.Plan.read(fault.export()));
        assertThrows(IllegalArgumentException.class, () -> Bench.Plan.read(fault.export().replace("-1|", "-2|")));
        var r = Bench.run(fault);
        assertEquals(r, Bench.run(fault));
        assertFalse(r.last().passed());
        var repaired = Bench.run(new Bench.Plan(8, XOR, XOR, 4, 3, 42, 1000, 5));
        assertEquals(5000, repaired.tested());
        assertTrue(repaired.last().passed());
        assertTrue(r.export().contains("seed=42"));
        assertTrue(r.export().contains("expected,observed"));
    }

    @Test void acceptsFullSixtyFourPairs() {
        var pairs = "11 ".repeat(64).strip();
        var run = Circuit.halfAdder().simulate(pairs, true, -1);
        assertEquals(64, run.outputs().size());
        assertEquals(-1, run.firstDifference("01 ".repeat(64).strip()));
        assertThrows(IllegalArgumentException.class, () -> Circuit.halfAdder().simulate(pairs + " 00", true, -1));
    }

    @Test void simulatorRoundTripTimelineAndFaultIsolation() {
        var c = Circuit.halfAdder();
        assertEquals(c, Circuit.read(c.export()));
        String inputs = "00 01 10 11";
        var first = c.simulate(inputs, true, -1);
        assertEquals("00 10 10 01", String.join(" ", first.outputs()));
        assertEquals(first.outputs(), c.simulate(inputs, false, -1).outputs());
        assertEquals(first.outputs(), Circuit.empty().insertAdder(3, 0, 1).simulate(inputs, true, -1).outputs());
        assertEquals(-1, first.firstDifference("00 10 10 01"));
        assertEquals(2, first.firstDifference("00 10 ? 01"));
        assertEquals(3, first.firstDifference("00 10 10"));
        assertEquals(1, first.firstDifference("00 00 10 01"));
        assertEquals("00", c.simulate(inputs,true,3).outputs().getLast());
        assertEquals("01", first.frames().getLast().output());
    }

    @Test void refusesLoopsAndUnknownSchematic() {
        var c = Circuit.empty().with(2,new Circuit.Cell(Circuit.Gate.NOT,0,0,1))
                .with(3,new Circuit.Cell(Circuit.Gate.WIRE,1,1,4));
        assertEquals(c, Circuit.fromSchematic(c.schematic()));
        assertThrows(IllegalArgumentException.class, Circuit.halfAdder()::schematic);
        assertThrows(IllegalArgumentException.class, () -> Circuit.fromSchematic("RE-RS-1|UNKNOWN<0"));
        assertThrows(IllegalArgumentException.class, () -> c.with(2,new Circuit.Cell(Circuit.Gate.NOT,2,2,1)));
        assertThrows(IllegalArgumentException.class, () -> Circuit.read("RE-SIM-2|"));
    }

    @Test void everyInstructionRoundTripsAndPortLoopTerminates() {
        var cpu = new Cpu();
        var profile = cpu.read().profile();
        for (var operation : Cpu.Op.values()) {
            String args = switch (Cpu.Profile.form(operation)) {
                case "RR" -> " R3 R2";
                case "RN" -> " R2 255";
                case "RA" -> " R3 31";
                case "R" -> " R0";
                case "A" -> " 31";
                default -> "";
            };
            String source = operation.name() + args;
            assertEquals(source, profile.decode(profile.encode(source)));
        }
        var image = Cpu.Image.program(profile,
                "LDI R0 3; LDI R1 1; ADD R2 R0; SUB R0 R1; JNZ R0 2; OUT R2; HALT");
        cpu.write(image,true);
        cpu.run(-1);
        assertEquals(6, cpu.output());
        assertTrue(cpu.halted());
        assertThrows(IllegalArgumentException.class, () -> Cpu.Image.read(image.export().replace("-1|", "-2|")));
        assertThrows(IllegalArgumentException.class, () -> Cpu.Image.read("RE-CPU-1|x|y"));
    }

    @Test void outOfOrderPathsSettleWithSeparateTicks() {
        var circuit = Circuit.halfAdder();
        var run = circuit.simulate("11 00",true,-1);
        assertEquals("01", run.outputs().getFirst());
        assertEquals(2,run.frames().get(run.ends().getFirst()).tick());
        assertEquals(5,run.frames().getLast().tick());
        assertEquals(1,run.frames().stream().filter(f->f.event().node()==3).findFirst().orElseThrow().tick());
        assertThrows(IllegalArgumentException.class,()->circuit.simulate("00 ".repeat(65),false,-1));
        assertThrows(IllegalArgumentException.class,()->circuit.simulate("00 ??",false,-1));
        assertThrows(IllegalArgumentException.class,()->Circuit.read(circuit.export()+";AND,0,1,1"));
    }

    @Test void programAndMicrosteps() {
        var cpu = new Cpu();
        assertEquals(32, cpu.read().words().size());
        cpu.run(2);
        assertEquals(2,cpu.pc());
        assertEquals(10,cpu.register(0));
        assertEquals(5,cpu.register(1));
        cpu.step();
        assertEquals(Cpu.Phase.DECODE,cpu.phase());
        cpu.step();
        assertEquals(Cpu.Phase.EXECUTE,cpu.phase());
        cpu.step();
        assertEquals(15,cpu.register(0));
        cpu.run(-1);
        assertTrue(cpu.halted());
        assertEquals(15,cpu.output());
        assertEquals(15,cpu.tick());
    }

    @Test void virtualRomRequiresAuthorizationAndBackup() {
        var cpu = new Cpu();
        var initial = cpu.read();
        var image = Cpu.Image.program(initial.profile(),"IN R3; STORE R3 255; LOAD R1 255; OUT R1; HALT");
        assertEquals(image,Cpu.Image.read(image.export()));
        assertFalse(cpu.differences(image).isEmpty());
        assertFalse(cpu.write(image,false));
        assertEquals(initial,cpu.read());
        assertTrue(cpu.write(image,true));
        cpu.input(65535);
        cpu.run(-1);
        assertEquals(65535,cpu.output());
        assertEquals(65535,cpu.memory(255));
        assertTrue(cpu.restore());
        assertEquals(initial,cpu.read());
    }

    @Test void badAddressesInvalidMicrocodeAndInfiniteJump() {
        var cpu = new Cpu();
        var profile = cpu.read().profile();
        assertEquals("JMP 31", profile.decode(profile.encode("JMP 31")));
        assertThrows(IllegalArgumentException.class, () -> profile.assemble("JMP 32"));
        assertThrows(IllegalArgumentException.class, () -> profile.assemble("ADD R4 R0"));
        assertThrows(IllegalArgumentException.class, () -> profile.assemble("HALT;".repeat(33)));
        assertThrows(IllegalArgumentException.class, () -> profile.decode(1));
        assertThrows(IllegalArgumentException.class, () -> Cpu.Profile.parse(Cpu.ISA,Cpu.ISA.replace("ADD","IN")));
        cpu.write(Cpu.Image.program(profile, "JMP 0"),true);
        cpu.run(-1);
        assertEquals(3072,cpu.tick());
        assertEquals(128,cpu.trace().size());
        var altered = Cpu.Profile.parse(Cpu.ISA,Cpu.ISA.replace("ADD","SUB"));
        cpu.write(Cpu.Image.program(altered,Cpu.DEMO),true);
        cpu.run(-1);
        assertEquals(5,cpu.output());
    }
}
