package fr.guimex.redstoneengineering.lab;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class RomListingTest {
    private static final String PROFILE="8\nAJOUT 10 s3 z1 u2[1..3]\nFIN 00000000";

    @Test void exhaustiveSignedRangesPaddingAndUnknownOpcodesReassembleExactly() {
        var words=new ArrayList<String>();
        for (int n=0;n<256;n++) words.add(Integer.toBinaryString(n+256).substring(1));
        var listing=RomListing.decode(PROFILE,words);
        assertTrue(listing.importable());
        assertEquals(256-8*3-1,listing.rawCount());
        assertEquals("FIN",listing.lines().getFirst());
        assertEquals("AJOUT -4 1",listing.lines().get(0b10100001));
        assertEquals("AJOUT 3 3",listing.lines().get(0b10011011));
        assertEquals(".bits 10000000",listing.lines().get(128));
        assertEquals(".bits 10000101",listing.lines().get(133));
        assertEquals(".bits 11111111",listing.lines().getLast());
        var image=Assembler.assemble(PROFILE,listing.source());
        for (int i=0;i<256;i++) assertEquals(new Assembler.Word(i,words.get(i),i+1),image.words().get(i));
        assertThrows(Assembler.Problem.class,()->Assembler.validate(PROFILE,image));
        assertThrows(Assembler.Problem.class,()->Assembler.decode(PROFILE,"10000000"));
    }

    @Test void unreadableBitsPreserveAddressAndHexGroupsWithoutInventingAnInstruction() {
        var words=new ArrayList<>(List.of("00001","1?010","10101","00000"));
        var listing=RomListing.decode("5\nFIN 00000\nUN 00001",words);
        words.clear();
        assertFalse(listing.importable());
        assertEquals(1,listing.rawCount());
        assertEquals("UN\n?\n.bits 10101\nFIN",listing.source());
        assertEquals("ADDR\tBIN\tHEX\tASM\n0\t00001\t01\tUN\n1\t1?010\t1?\t?\n"
                +"2\t10101\t15\t.bits 10101\n3\t00000\t00\tFIN\n",listing.export());
        assertThrows(UnsupportedOperationException.class,()->listing.lines().clear());
        assertThrows(Assembler.Problem.class,()->Assembler.assemble("5\nFIN 00000\nUN 00001",listing.source()));
    }

    @Test void wrongWidthOrBrokenProfileStillAllowsInspectionButNeverReplacement() {
        for (String profile:List.of("4\nFIN 0000","","8\nA 0 u7\nB 0 u7")) {
            var listing=RomListing.decode(profile,List.of("00110100","00000000"));
            assertFalse(listing.importable());
            assertEquals(2,listing.rawCount());
            assertTrue(listing.export().contains("0\t00110100\t34\t.bits 00110100\n"));
            assertTrue(listing.export().contains("1\t00000000\t00\t.bits 00000000\n"));
        }
    }

    @Test void rawDirectiveChecksTheFullWordAndKeepsSourceLine() {
        var image=Assembler.assemble(PROFILE,"# test\r\n.BITS 00000001 # réserve\nFIN");
        assertEquals(new Assembler.Word(0,"00000001",2),image.words().getFirst());
        for (String invalid:List.of(".bits",".bits 0",".bits 01111111?"," .bits 0000?000",
                ".bits 000000000",".bits 0b110011",".bits 00000000 1",".bits 00000000,")) {
            var ex=assertThrows(Assembler.Problem.class,()->Assembler.assemble(PROFILE,"FIN\n"+invalid));
            assertFalse(ex.profile());
            assertEquals(2,ex.line());
            assertTrue(ex.message(true).contains("ligne 2"));
            assertTrue(ex.message(false).contains("line 2"));
        }
        assertThrows(Assembler.Problem.class,()->Assembler.assemble("8\n.bits 00000000",".bits 00000000"));
    }

    @Test void oversizedListingRemainsExportableAndNeverGetsTruncatedToFitTheEditor() {
        var listing=RomListing.decode(PROFILE,Collections.nCopies(4096,"11111111"));
        assertFalse(listing.importable());
        assertEquals(4096,listing.rawCount());
        assertEquals(4096,listing.source().lines().count());
        assertTrue(listing.export().endsWith("4095\t11111111\tFF\t.bits 11111111\n"));
        String bits="1".repeat(4096);
        var wide=RomListing.decode("4096\nFIN "+"0".repeat(4096),List.of(bits));
        assertTrue(wide.importable());
        assertTrue(wide.export().contains("\t"+"F".repeat(1024)+"\t"));
    }

    @Test void inconsistentGridIsRejectedBeforeImport() {
        for (var invalid:List.of(List.<String>of(),List.of(""),List.of("000","00"),
                List.of("0102"),List.of("0".repeat(4097)),Collections.nCopies(4097,"0")))
            assertThrows(IllegalArgumentException.class,()->RomListing.decode(PROFILE,invalid));
    }

    @Test void comparisonIgnoresSourceFormattingButPreservesLengthAndOrder() {
        var listing=RomListing.decode(PROFILE,List.of("00000000","00000001"));
        assertTrue(listing.matches(Assembler.assemble(PROFILE,"# test\nFIN\n\n.bits 00000001")));
        assertFalse(listing.matches(Assembler.assemble(PROFILE,".bits 00000001\nFIN")));
        assertFalse(listing.matches(Assembler.assemble(PROFILE,"FIN")));
        assertFalse(listing.matches(Assembler.assemble("1\nA 0\nB 1","A\nB")));
    }
}
