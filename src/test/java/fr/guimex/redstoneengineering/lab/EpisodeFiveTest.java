package fr.guimex.redstoneengineering.lab;

import org.junit.jupiter.api.Test;

import java.util.List;

import static fr.guimex.redstoneengineering.lab.EpisodeFive.PROFILE;
import static org.junit.jupiter.api.Assertions.*;

final class EpisodeFiveTest {
    private static String bits(int word) {
        return Integer.toBinaryString(0x10000 | word).substring(1);
    }

    @Test void physicalSamplesAndRegisterOrder() {
        var listing=RomListing.decode(PROFILE,List.of(bits(0x8108),bits(0x2112)));
        assertEquals(EpisodeFive.DEMO,listing.source());
        assertTrue(listing.matches(Assembler.assemble(PROFILE,EpisodeFive.DEMO)));
        assertEquals("SUB R4 R0 R1",Assembler.decode(PROFILE,bits(0x3401)));
        assertEquals("XOR R1 R2 R3",Assembler.decode(PROFILE,bits(0x6123)));
        assertEquals("RSH R2 R2",Assembler.decode(PROFILE,bits(0x7202)));
        assertEquals(bits(0x8005),Assembler.assemble(PROFILE,"LDI R0 5").words().getFirst().bits());
        assertEquals(bits(0x8fff),Assembler.assemble(PROFILE,"LDI R15 255").words().getFirst().bits());
        assertThrows(Assembler.Problem.class,()->Assembler.assemble(PROFILE,"LDI R16 1"));
        assertThrows(Assembler.Problem.class,()->Assembler.assemble(PROFILE,"LDI R1 256"));
    }

    @Test void allPhysicalWordsSurviveAnImportEvenWhenNotCanonical() {
        var names=List.of("NOP","","ADD","SUB","NOR","AND","XOR","RSH","LDI");
        for (int base=0;base<65536;base+=512) {
            var words=java.util.stream.IntStream.range(base,base+512).mapToObj(EpisodeFiveTest::bits).toList();
            var listing=RomListing.decode(PROFILE,words);
            assertTrue(listing.importable());
            assertTrue(listing.matches(Assembler.assemble(PROFILE,listing.source())));
            for(int i=0;i<512;i++){
                int word=base+i,op=word>>>12;
                String expected=op>8 || op==1 || op==0 && word!=0 || op==7 && (word&240)!=0
                        ?".bits":names.get(op);
                assertEquals(expected,listing.lines().get(i).split(" ")[0],words.get(i));
            }
        }
    }

    @Test void aHoleIsNotAnOpcode() {
        var listing=RomListing.decode(PROFILE,List.of("00?0000000001011",bits(0x0005)));
        assertFalse(listing.importable());
        assertEquals(List.of("?",".bits 0000000000000101"),listing.lines());
    }
}
