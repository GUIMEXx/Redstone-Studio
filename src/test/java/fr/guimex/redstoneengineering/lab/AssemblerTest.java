package fr.guimex.redstoneengineering.lab;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static fr.guimex.redstoneengineering.lab.Assembler.*;
import static org.junit.jupiter.api.Assertions.*;

final class AssemblerTest {
    private static final String TWELVE = "12\nLONG 1111 u8\nCOURT 01001100 s4";
    private static final String FOUR = "4\nLIRE 0 u3\nPOSER 10 u2\nFIN 11 u2";

    @Test void fourBitReferenceImageRetainsAddressesAndPhysicalSourceLines() {
        var image = assemble(FOUR,"# essai\r\n\r\nPOSER 3\r\n LIRE 5 # exemple\rFIN 0\nLIRE 1");
        assertEquals(4,image.width());
        assertEquals(List.of(new Word(0,"1011",3), new Word(1,"0101",4),
                new Word(2,"1100",5), new Word(3,"0001",6)),image.words());
        for (int i = 0; i < 16; i++) {
            String bits = Integer.toBinaryString(i + 16).substring(1);
            String line = decode(FOUR,bits);
            assertEquals(bits,assemble(FOUR,line).words().getFirst().bits());
        }
    }

    @Test void variableOpcodesAndSignedBoundsRoundTrip() {
        var image = assemble(TWELVE,"Long 0xFF\ncourt -8\ncourt 7\nLONG 0b0101");
        assertEquals(List.of("111111111111","010011001000","010011000111","111100000101"),
                image.words().stream().map(word -> word.bits()).toList());
        assertEquals("COURT -8",decode(TWELVE,"010011001000"));
        assertEquals("LONG 255",decode(TWELVE,"111111111111"));
        for (String line : List.of("LONG -1","LONG 256","COURT -9","COURT 8","LONG 0x-1","LONG ++1"))
            assertThrows(Problem.class,() -> assemble(TWELVE,line),line);
    }

    @Test void longWordsNeverPassThroughAnIntegerSizedRegister() {
        String profile = "65\nN 0 u64\nS 1 s64";
        var image = assemble(profile,"N 0\nN 18446744073709551615\nS -9223372036854775808");
        assertEquals("0".repeat(65),image.words().getFirst().bits());
        assertEquals("0" + "1".repeat(64),image.words().get(1).bits());
        assertEquals("11" + "0".repeat(63),image.words().get(2).bits());
        assertEquals("N 18446744073709551615",decode(profile,image.words().get(1).bits()));
        assertEquals("S -9223372036854775808",decode(profile,image.words().get(2).bits()));
        assertThrows(Problem.class,() -> assemble(profile,"N 18446744073709551616"));
        assertThrows(Problem.class,() -> assemble(profile,"S -9223372036854775809"));
        String opcode = "001".repeat(40);
        assertEquals(opcode,assemble("120\nFIN " + opcode,"FIN").words().getFirst().bits());
    }

    @Test void reservedBitsAndExplicitRangesAreCheckedInBothDirections() {
        String profile = "9\nX 01 u2[1..3] z1 s4[-5..-1]\nHALT 111111111";
        assertEquals("011001011",assemble(profile,"x 2, -5").words().getFirst().bits());
        assertEquals("X 2 -5",decode(profile,"011001011"));
        assertEquals("HALT",decode(profile,"111111111"));
        assertThrows(Problem.class,() -> assemble(profile,"X 0 -4"));
        assertThrows(Problem.class,() -> assemble(profile,"X 1 0"));
        for (String bits : List.of("011011011","010001011","011000000","1111","000000000","01100101X"))
            assertThrows(Problem.class,() -> decode(profile,bits),bits);
    }

    @Test void profileRejectsOverlapsAndMissingOrInvalidFieldsBeforeReadingSource() {
        for (String profile : List.of("", "0", "4", "4097", "4\nOP", "4\nOP 0 u3\nop 1 u3",
                "4\nOP 01 u2\nALT 01 s2", "4\nA 0 u3\nB 01 u2", "4\nA 1 u3\nB 1111",
                "4\nA 00z1", "4\nA 00 u1", "4\nA 0 s4", "4\nA 0 u0", "4\nA 0 q3",
                "4\nA 0 z3[0..0]", "4\nA 0 u3[-1..3]", "4\nA 0 s3[2..1]", "4\nA 0 s3[-4..4]",
                "4\nA 0 s99999999999999999999999")) {
            assertTrue(assertThrows(Problem.class,() -> assemble(profile,"?"),profile).profile());
        }
        // Le préfixe 0 n'est pas ambigu si le deuxième bit est imposé à zéro par z1.
        String profile = "4\nA 0 z1 u2\nB 01 u2";
        assertEquals("A 2",decode(profile,"0010"));
        assertEquals("B 2",decode(profile,"0110"));
    }

    @Test void bilingualDiagnosticsPointAtRawTokenRegardlessOfLineEndings() {
        var problem = assertThrows(Problem.class,() -> assemble(FOUR,
                "# exemple\r\nLIRE 2 # ok\r\n  \n  POSER,  4 # hors plage"));
        assertFalse(problem.profile());
        assertEquals(4,problem.line());
        assertEquals(11,problem.column());
        assertTrue(problem.message(true).contains("ligne 4, colonne 11"));
        assertTrue(problem.message(false).contains("line 4, column 11"));
        assertTrue(problem.message(false).contains("0…3"));
        assertTrue(problem.message(true).contains("trouvé 4"));
        var duplicate = assertThrows(Problem.class,() -> assemble("# profil\r\n4\r\n A 0 u3\r\n  B 01 u2","A 1"));
        assertTrue(duplicate.profile());
        assertEquals(4,duplicate.line());
        assertEquals(5,duplicate.column());
        assertEquals(6,assertThrows(Problem.class,() -> assemble(FOUR," LIRE")).column());
        assertEquals(8,assertThrows(Problem.class,() -> assemble(FOUR,"LIRE 2 3")).column());
        for (String line : List.of("# vide", "INCONNU", ",LIRE 1", "LIRE,,1", "LIRE 1, # fin", "LIRE 1;LIRE 2"))
            assertFalse(assertThrows(Problem.class,() -> assemble(FOUR,line),line).profile());
    }

    @Test void completionKeepsValidOperandsAndSuggestsOnlyReassemblableLines() {
        String profile = "8\nADD 00 u3 s3\nADDRE 01 u3[2..6] z3\nFIN 11111111";
        assertEquals(List.of("ADD 0 0","ADDRE 2"),complete(profile,"Ad"));
        assertEquals(List.of("  ADD 0x4 0 # aide"),complete(profile,"  ADD 0x4, # aide"));
        assertEquals(List.of("ADD 4 -1"),complete(profile,"ADD 4 -1"));
        for (String draft : List.of("ADD 8","ADD 3,,","FIN 7","ADD 1\nFIN","# aide"))
            assertTrue(complete(profile,draft).isEmpty(),draft);
        assertTrue(complete("incorrect","ADD").isEmpty());
        for (String line : complete(profile,"")) assertEquals(1,assemble(profile,line).words().size());
    }

    @Test void imageIsImmutableContiguousBoundedAndNeverTruncated() {
        List<Word> words = new ArrayList<>();
        words.add(new Word(0,"0001",1));
        var image = new Image(4,words);
        words.clear();
        assertEquals(1,image.words().size());
        assertThrows(UnsupportedOperationException.class,() -> image.words().clear());
        assertThrows(IllegalArgumentException.class,() -> new Word(0,"0021",1));
        assertThrows(IllegalArgumentException.class,() -> new Image(4,List.<Word>of(new Word(1,"0001",1))));
        assertThrows(IllegalArgumentException.class,() -> new Image(8,image.words()));
        assertEquals(4097,assertThrows(Problem.class,() -> assemble(FOUR,"LIRE 0\n".repeat(4097))).line());
    }
}
