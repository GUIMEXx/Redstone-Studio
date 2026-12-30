package fr.guimex.redstoneengineering.lab;

import java.util.List;

/** Un seul contrôle en fin d'exécution. Aucun résultat intermédiaire n'est présumé. */
public record CpuScenario(int input, int register, int expected) {
    public CpuScenario {
        if (input < 0 || input > 65535 || expected < 0 || expected > 65535 || register < 0 || register > 3)
            throw new IllegalArgumentException("IN 0–65535 · R0–R3 · 0–65535");
    }

    public Report run(Cpu cpu) {
        var image = cpu.read();
        cpu.reset();
        cpu.input(input);
        cpu.run(-1);
        return new Report(this,image,cpu.register(register),cpu.tick(),cpu.halted(),cpu.pc(),cpu.output(),cpu.trace());
    }

    public record Report(CpuScenario test, Cpu.Image image, int observed, int tick, boolean halted,
                         int pc, int output, List<String> trace) {
        public Report { trace = List.copyOf(trace); }

        public boolean passed() { return halted && observed == test.expected; }

        /** Rejoue l’image exacte du rapport, même après un changement de programme ou de microcode. */
        public Report replay() {
            Cpu isolated=new Cpu();
            if (!isolated.write(image,true)) throw new IllegalStateException("ROM");
            return test.run(isolated);
        }

        public String summary() {
            return "IN="+test.input+" R"+test.register+" expected="+test.expected+" observed="+observed
                    +" tick="+tick+" HALT="+halted+" pass="+passed();
        }

        public String export() {
            return "RE-CPU-TEST-1 · virtual\n"+image.export()+"\n"+summary()
                    +"\nROM=loaded reset=zero breakpoint=off instructionLimit="+Cpu.INSTRUCTION_LIMIT
                    +" tickUnit=microstep checkpoint=final"
                    +"\nresult="+(!halted ? "NO_HALT" : passed() ? "OK" : "VALUE")
                    +" divergenceTick="+(passed() ? "-" : tick)+" PC="+pc+" OUT="+output
                    +"\ntraceRows="+trace.size()+" omitted="+(tick-trace.size())+"\n"+String.join("\n",trace);
        }
    }
}
