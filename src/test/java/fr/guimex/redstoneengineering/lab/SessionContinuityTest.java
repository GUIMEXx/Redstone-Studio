package fr.guimex.redstoneengineering.lab;

import static java.util.Objects.requireNonNull;

import org.junit.jupiter.api.Test;

import static fr.guimex.redstoneengineering.lab.LogicBoard.*;
import static fr.guimex.redstoneengineering.lab.LogicBoard.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

final class SessionContinuityTest {
    private static LogicBoard link(LogicBoard b,int from,int to,int pin) {
        return b.connect(new Port(from,0),new Port(to,pin));
    }

    @Test void restoreClockStorageAndUnknownBeforeNextEdge() {
        var b=LogicBoard.empty().add(CLOCK,0,0,1).add(INPUT,0,50,1)
                .add(D,80,0,1).add(T,80,50,1).add(JK,80,100,1).add(D,80,150,1);
        for (int id=3;id<=6;id++) {
            if (id!=6) b=link(b,2,id,0);
            b=link(b,1,id,id==5?2:1);
        }
        b=link(b,2,5,1);
        var live=new BoardSession();
        live.load(b);
        live.setInput(2,1);
        live.manualStep();
        var copy=new BoardSession();
        copy.open(live.save());
        assertEquals(live.board(),copy.board());
        assertEquals(1,copy.tick());
        for (int id=3;id<=5;id++) assertEquals(1,copy.read(id,0));
        assertEquals(UNKNOWN,copy.read(6,0));
        live.step();
        live.step();
        copy.manualStep();
        copy.manualStep();
        assertEquals(live.save(),copy.save());
        assertEquals(0,copy.read(4,0));
        assertTrue(copy.undo());
        assertEquals(2,copy.tick());
        assertEquals(1,copy.read(4,0));
        assertTrue(copy.redo());
        copy.reset();
        assertTrue(copy.undo());
        assertEquals(live.save(),copy.save());
        copy.step();
        assertFalse(copy.redo());
    }

    @Test void nestedRegistersRemapByIdentityAndRemainIndependent() {
        var unit=LogicBoard.empty().add(INPUT,0,0,8).add(INPUT,0,50,1)
                .add(REGISTER,90,0,8).add(OUTPUT,180,0,8);
        unit=link(link(link(unit,1,3,0),2,3,1),3,4,0);
        var wrapper=LogicBoard.empty().add(INPUT,0,0,8).add(INPUT,0,50,1)
                .insertChip(unit,"Reg",90,0).add(OUTPUT,180,0,8);
        wrapper=link(link(link(wrapper,1,3,0),2,4,0),6,7,0);
        var s=new BoardSession();
        s.load(LogicBoard.empty().insertChip(wrapper,"Nested",30,90));
        s.setInput(1,171);
        s.setInput(2,1);
        String snapshot=s.save();
        s.step();
        s.insert(snapshot,300,90);
        assertEquals(1,s.tick());
        assertEquals(171,s.read(14,0));
        s.setInput(9,0);
        s.setInput(8,42);
        s.setInput(9,1);
        var reopened=new BoardSession();
        reopened.open(s.save());
        assertEquals(s.board(),reopened.board());
        assertEquals(171,reopened.read(7,0));
        assertEquals(42,reopened.read(14,0));
    }

    @Test void crossedDecoderOutputsKeepTheirPortsAndMultiplexerTableAfterResume() {
        var b=LogicBoard.empty().add(INPUT,0,0,1).add(INPUT,0,70,1).add(INPUT,0,140,1)
                .add(DECODE,100,0,1).add(MUX,240,40,1).add(OUTPUT,360,0,1).add(OUTPUT,360,90,1);
        b=link(link(b,1,4,0),2,4,1)
                .connect(new Port(4,3),new Port(5,0))
                .connect(new Port(4,0),new Port(5,1))
                .connect(new Port(4,1),new Port(7,0));
        b=link(link(b,3,5,2),5,6,0);
        var original=new BoardSession();
        original.load(b);
        original.manualStep();
        var copy=new BoardSession();
        copy.open(original.save());
        var selected=Logic.parse("(A ET B ET NON C) OU (NON A ET NON B ET C)").rows();
        var separate=Logic.parse("NON A ET B").rows();
        for (int row=0;row<8;row++) {
            for (int i=1;i<=3;i++) copy.setInput(i,(row>>(3-i))&1);
            assertEquals(selected.charAt(row)-'0',copy.read(6,0));
            assertEquals(separate.charAt(row)-'0',copy.read(7,0));
        }
    }

    @Test void legacyDocumentAndRejectedStateLeaveHistoryIntact() {
        var s=new BoardSession();
        var b=LogicBoard.empty().add(CLOCK,0,0,1).add(T,90,0,1);
        s.open(b.encode());
        s.manualStep();
        var data=s.save();
        for (String invalid:new String[]{data.replace("2=0","2=2"),data.replace("2=0","1=0"),
                data.replace(" 1 "," -2 "),data.replace(" 2=0","")}) {
            assertThrows(IllegalArgumentException.class,()->s.open(invalid));
            assertEquals(data,s.save());
        }
        assertTrue(s.undo());
        assertEquals(0,s.tick());
        assertEquals(b,s.board());
    }

    @Test void reportReplaysItsOwnMicrocodeWhileAnotherProgramIsPaused() {
        var cpu=new Cpu();
        var profile=Cpu.Profile.parse(Cpu.ISA,Cpu.ISA.replace("ADD","SUB"));
        cpu.write(Cpu.Image.program(profile,"IN R3; LDI R1 7; ADD R3 R1; HALT"),true);
        var report=new CpuScenario(3,3,65532).run(cpu);
        assertTrue(report.passed());
        cpu.write(Cpu.Image.program(Cpu.Profile.parse(Cpu.ISA,Cpu.ISA),"LDI R2 34; OUT R2; HALT"),true);
        cpu.run(1);
        cpu.step();
        var trace=cpu.trace();
        assertEquals(report,report.replay());
        assertEquals(report.export(),report.replay().export());
        assertEquals(trace,cpu.trace());
        assertEquals(Cpu.Phase.DECODE,cpu.phase());
        assertEquals(34,cpu.register(2));
    }

    @Test void mixedOpcodeWidthsAcrossSigned32BitListing() {
        String definition="32\nLOAD 0001 r4 s24\nBRANCH 11111111 u24";
        String code="# entrée\r\n\r\nLOAD R15 -8388608\r\nBRANCH 0x000005\r\nLOAD R0 8388607";
        var image=Assembler.assemble(definition,code);
        assertEquals(3,image.words().getFirst().line());
        var listing=RomListing.decode(definition,image.words().stream().map(word->requireNonNull(word).bits()).toList());
        assertEquals("1F800000",listing.hex(0));
        assertEquals("FF000005",listing.hex(1));
        assertEquals("107FFFFF",listing.hex(2));
        assertTrue(listing.importable());
        assertTrue(listing.matches(Assembler.assemble(definition,listing.source())));
        var problem=assertThrows(Assembler.Problem.class,()->Assembler.assemble(definition,code+"\nLOAD R0 8388608"));
        assertEquals(6,problem.line());
    }
}
