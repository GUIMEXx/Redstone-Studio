package fr.guimex.redstoneengineering.lab;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CpuScenarioTest {
    @Test void finalMismatchUsesTheLoadedImageAndFreezesTheTrace() {
        var cpu=new Cpu();
        var result=new CpuScenario(24,1,7).run(cpu);
        String contents=result.export();
        assertTrue(contents.contains("IN=24 R1 expected=7 observed=5 tick=15 HALT=true pass=false"));
        assertTrue(contents.contains("result=VALUE divergenceTick=15 PC=4 OUT=15"));
        assertTrue(contents.contains("traceRows=15 omitted=0"));
        assertTrue(contents.endsWith("15 @4 EXECUTE HALT"));
        assertTrue(cpu.write(Cpu.Image.program(cpu.read().profile(),"IN R1; HALT"),true));
        var correct=new CpuScenario(65535,1,65535).run(cpu);
        assertTrue(correct.passed());
        assertTrue(correct.export().contains("result=OK divergenceTick=-"));
        assertEquals(contents,result.export());
        assertEquals(Cpu.DEMO,result.image().source());
    }

    @Test void equalityWithoutHaltIsNotASuccess() {
        var cpu=new Cpu();
        assertTrue(cpu.write(Cpu.Image.program(cpu.read().profile(),"IN R2; JMP 0"),true));
        var result=new CpuScenario(37,2,37).run(cpu);
        assertFalse(result.passed());
        assertTrue(result.export().contains("IN=37 R2 expected=37 observed=37 tick=3072 HALT=false pass=false"));
        assertTrue(result.export().contains("result=NO_HALT divergenceTick=3072 PC=0 OUT=0"));
        assertTrue(result.export().contains("traceRows=128 omitted=2944"));
        assertTrue(result.trace().getFirst().startsWith("2945 @"));
        assertTrue(result.trace().getLast().startsWith("3072 @1 EXECUTE"));
    }

    @Test void invalidParametersAreRejectedBeforeExecution() {
        assertThrows(IllegalArgumentException.class,()->new CpuScenario(-1,0,0));
        assertThrows(IllegalArgumentException.class,()->new CpuScenario(0,4,0));
        assertThrows(IllegalArgumentException.class,()->new CpuScenario(0,0,65536));
    }
}
