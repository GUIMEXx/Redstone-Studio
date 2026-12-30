package fr.guimex.redstoneengineering.lab;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CpuBridgeTest {
    @Test void roundTripAllOperationsAndExecuteDemo() {
        var profile=Cpu.Profile.parse(Cpu.ISA,Cpu.ISA);
        String definition=CpuBridge.definition(profile);
        for (String code:new String[]{Cpu.DEMO, "JMP 31;JNZ R3 31;LDI R2 255;LOAD R3 254;STORE R1 128;IN R3;OUT R2;NOT R3;SHL R1;SUB R2 R3;AND R0 R1;OR R3 R2;XOR R0 R2;MOV R3 R0;HALT"}) {
            var original=Cpu.Image.program(profile,code);
            var image=Assembler.assemble(definition,CpuBridge.source(original));
            assertEquals(32,image.words().size());
            assertEquals(original,CpuBridge.executable(profile,definition,image));
        }
        var demo=Assembler.assemble(definition,"LDI 0 10\nLDI 1 5\nADD 0 1\nOUT 0\nHALT");
        var cpu=new Cpu();
        var result=CpuBridge.executable(profile,definition,demo);
        if (!result.equals(cpu.read())) assertTrue(cpu.write(result,true));
        cpu.run(-1);
        assertEquals(15,cpu.register(0));
        assertEquals(15,cpu.output());
    }

    @Test void incompatibleProfileOrCapacityCannotReplaceCpu() {
        var cpu=new Cpu();
        var original=cpu.read();
        var p=original.profile();
        var definition=CpuBridge.definition(p);
        String other="16\nZERO 0000 z12";
        assertThrows(IllegalArgumentException.class,()->CpuBridge.executable(p,other,Assembler.assemble(other,"ZERO")));
        assertThrows(IllegalArgumentException.class,()->CpuBridge.executable(p,definition,
                Assembler.assemble(definition,"HALT\n".repeat(33))));
        assertThrows(IllegalArgumentException.class,()->Assembler.validate(definition,Assembler.assemble("1\nA 0","A")));
        assertEquals(original,cpu.read());
    }
}
