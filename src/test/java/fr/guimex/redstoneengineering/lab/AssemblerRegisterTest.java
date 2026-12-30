package fr.guimex.redstoneengineering.lab;

import org.junit.jupiter.api.Test;

import java.util.List;

import static fr.guimex.redstoneengineering.lab.Assembler.*;
import static org.junit.jupiter.api.Assertions.*;

final class AssemblerRegisterTest {
    @Test void editableExamplesGiveTheRequestedBitsAndCanonicalRegister() {
        assertEquals("LDI R0 5",LDI_SOURCE);
        assertEquals("001100000101",assemble(LDI_12,LDI_SOURCE).words().getFirst().bits());
        assertEquals("0011000000000101",assemble(LDI_16,LDI_SOURCE).words().getFirst().bits());
        assertEquals(LDI_SOURCE,decode(LDI_12,"001100000101"));
        assertEquals(LDI_SOURCE,decode(LDI_16,"0011000000000101"));
        assertEquals(assemble(LDI_12,LDI_SOURCE),assemble(LDI_12,"ldi r0, 0x5 # note"));
        assertEquals("0011111111111111",assemble(LDI_16,"LDI R15 255").words().getFirst().bits());
    }

    @Test void everyRegisterAndImmediateRoundTripsThroughAListing() {
        for (String profile:List.of(LDI_12,LDI_16)) {
            int length=profile.equals(LDI_12)?4:8;
            var expected=new java.util.ArrayList<String>();
            var source=new java.util.ArrayList<String>();
            for (int r=0;r<16;r++) for (int n=0;n<(1<<length);n++) {
                source.add("LDI R"+r+" "+n);
                expected.add("0011"+Integer.toBinaryString((16+r)<<length|n).substring(1));
            }
            var listing=RomListing.decode(profile,expected);
            assertEquals(source,listing.lines());
            assertEquals(expected,assemble(profile,listing.source()).words().stream().map(w -> w.bits()).toList());
        }
    }

    @Test void separateFieldsAndCompletionRespectRegisterRanges() {
        String profile="12\nADD 00 r3[1..7] r3 s3 z1";
        assertEquals(List.of("ADD R1 R0 0"),complete(profile,"A"));
        assertEquals(List.of("ADD r2 R0 0"),complete(profile,"ADD r2,"));
        assertTrue(complete(profile,"ADD R0").isEmpty());
        assertEquals("000101111100",assemble(profile,"ADD R2, R7, -2").words().getFirst().bits());
        assertEquals("ADD R2 R7 -2",decode(profile,"000101111100"));
        assertThrows(Problem.class,()->decode(profile,"000001111100"));
        assertThrows(Problem.class,()->assemble("8\nA 0000 r4[-1..7]","A R0"));
    }

    @Test void registerAndImmediateErrorsLocateTheSourceOperand() {
        for (String bad:List.of("R16","R9999999","R-1","R","R0x1","5","R+2")) {
            var issue=assertThrows(Problem.class,()->assemble(LDI_12,"# comment\nLDI "+bad+" 5"));
            assertFalse(issue.profile());
            assertEquals(2,issue.line());
            assertEquals(5,issue.column());
            assertTrue(issue.message(true).contains("registre R0…R15"));
            assertTrue(issue.message(false).contains("register R0…R15"));
        }
        for (String bad:List.of("16","-1","R1")) {
            var issue=assertThrows(Problem.class,()->assemble(LDI_12,"LDI R1 "+bad));
            assertEquals(8,issue.column());
        }
        assertThrows(Problem.class,()->assemble(LDI_16,"LDI R0 256"));
    }
}