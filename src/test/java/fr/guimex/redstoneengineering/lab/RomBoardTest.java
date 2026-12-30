package fr.guimex.redstoneengineering.lab;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static fr.guimex.redstoneengineering.lab.LogicBoard.*;
import static fr.guimex.redstoneengineering.lab.LogicBoard.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

final class RomBoardTest {
    private static final String PROFILE = "# mémoire d’essai\r\n12\r\nA 1111 u8\r\nB 01001100 s4";
    private static final String CODE = "A 171\n# commentaire\nB -8\nA 0\nB 7";

    private static Rom rom(String profile, String source, int capacity) {
        return new Rom(profile,Assembler.assemble(profile,source),capacity);
    }

    /** Câble une entrée par tranche d’adresse et une sortie par tranche de données. */
    private static LogicBoard wired(Rom memory) {
        var board = LogicBoard.empty().addRom(120,10,memory);
        Node rom = board.node(1);
        for (int i = 0; i < rom.inputs(); i++) {
            board = board.add(INPUT,0,50*i,rom.inputWidth(i))
                    .connect(new Port(board.nextId(),0),new Port(1,i));
        }
        for (int i = 0; i < rom.outputs(); i++) {
            board = board.add(OUTPUT,240,50*i,rom.outputWidth(i))
                    .connect(new Port(1,i),new Port(board.nextId(),0));
        }
        return board;
    }

    private static void address(BoardSession session, int value) {
        int count = session.board().node(1).inputs();
        for (int i = 0; i < count; i++) session.setInput(i + 2,(value >>> (8 * (count - 1 - i))) & 255);
    }

    private static void readAll(LogicBoard original, List<String> expected) {
        for (var board : List.of(original,LogicBoard.decode(original.encode()))) {
            assertEquals(original,board);
            var session = new BoardSession();
            session.load(board);
            Node memory = board.node(1);
            for (int a = 0; a < expected.size(); a++) {
                address(session,a);
                String bits = expected.get(a);
                int start = 0;
                for (int i = 0; i < memory.outputs(); i++) {
                    int end = bits.length() - 8 * (memory.outputs() - i - 1);
                    int wanted = Integer.parseInt(bits.substring(start,end),2);
                    assertEquals(wanted,session.read(1,i));
                    assertEquals(wanted,session.read(2 + memory.inputs() + i,0));
                    start = end;
                }
                assertEquals(bits.length(),start);
            }
        }
    }

    @Test void twelveBitRomKeepsHighNibbleSourceLinesAndProfileAfterReopening() {
        var board = wired(rom(PROFILE,CODE,4));
        Node memory = board.node(1);
        assertEquals(2,memory.inputWidth(0));
        assertEquals(4,memory.outputWidth(0));
        assertEquals(8,memory.outputWidth(1));
        assertThrows(IllegalArgumentException.class,() -> board.connect(new Port(1,1),new Port(3,0)));
        assertThrows(IllegalArgumentException.class,() -> board.connect(new Port(1,0),new Port(4,0)));
        readAll(board,List.of("111110101011","010011001000","111100000000","010011000111"));
        Rom reopened = LogicBoard.decode(board.encode()).node(1).rom();
        assertEquals(PROFILE,reopened.profile());
        assertEquals(3,reopened.image().words().get(1).line());
    }

    @Test void allThirtyTwoCpuAddressesMatchTheHistoricalMachine() {
        var cpu = Cpu.Image.program(Cpu.Profile.parse(Cpu.ISA,Cpu.ISA),Cpu.DEMO);
        var words = new ArrayList<Assembler.Word>();
        for (int i = 0; i < cpu.words().size(); i++) {
            String bits = Integer.toBinaryString(65536 + cpu.words().get(i)).substring(1);
            words.add(new Assembler.Word(i,bits,i + 1));
        }
        String profile = "16\nHALT 0000 z12\nLDI 0001 u2 z2 u8\nADD 0010 u2 u2 z8\nOUT 1101 u2 z10";
        var board = wired(new Rom(profile,new Assembler.Image(16,words),32));
        assertEquals(5,board.node(1).inputWidth(0));
        assertEquals(2,board.node(1).outputs());
        readAll(board,words.stream().map(word -> word.bits()).toList());
    }

    @Test void sixtyFiveBitsUseOneHighBitAndEightCompleteBytes() {
        var memory = rom("65\nA 0 u64\nB 1 u64","A 0x0123456789ABCDEF\nB 0\nB 0xFF",3);
        var board = wired(memory);
        assertEquals(9,board.node(1).outputs());
        assertEquals(1,board.node(1).outputWidth(0));
        for (int i = 1; i < 9; i++) assertEquals(8,board.node(1).outputWidth(i));
        readAll(board,List.of("0" + "0000000100100011010001010110011110001001101010111100110111101111",
                "1" + "0".repeat(64),"1" + "0".repeat(56) + "1".repeat(8)));
    }

    @Test void addressAbove255UsesBothPinsAndNeverWrapsOrInventsZero() {
        var memory = rom("9\nA 0 u8\nB 1 u8","A 0\n".repeat(256) + "B 42",300);
        var board = wired(memory);
        var s = new BoardSession();
        s.load(board);
        assertEquals(1,board.node(1).inputWidth(0));
        assertEquals(8,board.node(1).inputWidth(1));
        address(s,256);
        assertEquals(1,s.read(1,0));
        assertEquals(42,s.read(1,1));
        for (int value : List.of(257,299,300,511)) {
            address(s,value);
            assertEquals(UNKNOWN,s.read(1,0));
            assertEquals(UNKNOWN,s.read(1,1));
        }
        address(s,0);
        assertEquals(0,s.read(1,0));
        s.edit(board.unplug(new Port(1,0)));
        assertEquals(UNKNOWN,s.read(1,1));
        s.edit(board.unplug(new Port(1,1)));
        assertEquals(UNKNOWN,s.read(1,0));
    }

    @Test void reloadKeepsWiresAndIsIndependentOfTheInsertedCopy() {
        var original = wired(rom(PROFILE,CODE,4));
        var both = original.insert(original,400,0);
        var replacement = rom(PROFILE,"B 0",4);
        var s = new BoardSession();
        s.load(both);
        s.edit(both.reloadRom(1,replacement));
        assertEquals(both.links(),s.board().links());
        assertEquals(4,s.read(1,0));
        assertEquals(15,s.read(5,0));
        assertEquals(replacement,s.board().node(1).at(5,5).rom());
        assertEquals(s.board(),LogicBoard.decode(s.board().encode()));
        assertTrue(s.undo());
        assertEquals(both,s.board());
        assertTrue(s.redo());
        assertEquals(replacement,s.board().node(1).rom());
    }

    @Test void invalidLoadsDoNotOverwritePreviousContentOrItsHistory() {
        var memory = rom(PROFILE,CODE,4);
        var good = wired(memory);
        var s = new BoardSession();
        s.load(good);
        assertThrows(IllegalArgumentException.class,() -> s.edit(good.reloadRom(1,rom(PROFILE,CODE,5))));
        assertThrows(IllegalArgumentException.class,() -> s.edit(good.reloadRom(1,rom("1\nA 1","A",4))));
        assertThrows(IllegalArgumentException.class,() -> s.edit(good.reloadRom(2,memory)));
        assertThrows(IllegalArgumentException.class,() -> rom(PROFILE,CODE,3));
        assertThrows(IllegalArgumentException.class,() -> rom(PROFILE,CODE,4097));
        assertThrows(IllegalArgumentException.class,() -> new Rom("12\nA 0 u11",memory.image(),4));
        assertThrows(IllegalArgumentException.class,() -> s.load(LogicBoard.decode(
                good.encode().replace("1:111110101011","1:000000000000"))));
        assertEquals(good,s.board());
        assertEquals(171,s.read(1,1));
        assertTrue(s.undo());
        assertEquals(LogicBoard.empty(),s.board());
    }

    @Test void classicBoardsRemainByteIdenticalAndOversizeDocumentsAreRejected() {
        String old = "RE-BOARD-1\nN 1 INPUT 0 0 1 1\nN 2 OUTPUT 90 0 1 0\nL 1 0 2 0";
        assertEquals(old,LogicBoard.decode(old).encode());
        var single = wired(rom("1\nLOW 0","LOW",1));
        assertEquals(1,single.node(1).inputWidth(0));
        readAll(single,List.of("0"));
        assertThrows(IllegalArgumentException.class,() -> LogicBoard.decode(single.encode()
                .replace("RE-BOARD-ROM-1","RE-BOARD-1")));
        assertThrows(IllegalArgumentException.class,() -> LogicBoard.empty().add(ROM,0,0,1));
        var large = rom("16\nA 0 u15","A 0\n".repeat(3200),3200);
        assertThrows(IllegalArgumentException.class,() -> LogicBoard.empty().addRom(0,0,large));
    }
}
