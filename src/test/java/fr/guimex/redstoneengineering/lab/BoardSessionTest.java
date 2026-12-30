package fr.guimex.redstoneengineering.lab;

import org.junit.jupiter.api.Test;
import java.util.List;
import static fr.guimex.redstoneengineering.lab.LogicBoard.*;
import static fr.guimex.redstoneengineering.lab.LogicBoard.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class BoardSessionTest {
    private static LogicBoard link(LogicBoard board,int from,int to,int index) {
        return board.connect(new Port(from,0),new Port(to,index));
    }

    private static BoardSession fixture(Kind kind, int width) {
        var node = new Node(1,kind,0,0,width,0);
        LogicBoard board = LogicBoard.empty().add(kind,0,0,width);
        for (int i=0;i<node.inputs();i++)
            board=link(board.add(INPUT,10*i,-5,node.inputWidth(i)),i+2,1,i);
        var session = new BoardSession();
        session.load(board);
        return session;
    }

    @Test void halfAdderRestoresBothGatesAndAllSixWiresInOneUndo() {
        var b=LogicBoard.empty().add(INPUT,0,0,1).add(INPUT,0,70,1)
                .add(XOR,116,0,1).add(AND,116,70,1).add(OUTPUT,232,0,1).add(OUTPUT,232,70,1);
        b=link(link(link(b,1,3,0),2,3,1),3,5,0);
        b=link(link(link(b,1,4,0),2,4,1),4,6,0);
        var s=new BoardSession();
        s.load(b);
        for (int i=0;i<4;i++) {
            s.setInput(1,i/2);
            s.setInput(2,i%2);
            var saved=s.board();
            s.edit(saved.remove(java.util.Set.of(3,4)));
            assertEquals(4,s.board().nodes().size());
            assertTrue(s.board().links().isEmpty());
            assertTrue(s.undo());
            assertEquals(saved,s.board());
            assertEquals("0110".charAt(i)-'0',s.read(5,0));
            assertEquals("0001".charAt(i)-'0',s.read(6,0));
        }
    }

    @Test void allGateTablesAndDecoder() {
        for (var k : List.of(AND,OR,XOR,NAND,NOR,XNOR,SUM,CARRY,DECODE,NOT,WIRE,OUTPUT)) {
            var s=fixture(k,1);
            for (int i=0;i<4;i++) {
                s.setInput(2,i/2);
                if (s.board().node(1).inputs()>1) s.setInput(3,i%2);
                if (k==DECODE) {
                    for (int pin=0;pin<4;pin++) assertEquals(pin==i?1:0,s.read(1,pin));
                } else {
                    String table=switch(k) {
                        case AND,CARRY -> "0001"; case OR -> "0111"; case XOR,SUM -> "0110";
                        case NAND -> "1110"; case NOR -> "1000"; case XNOR -> "1001";
                        case NOT -> "1100"; default -> "0011";
                    };
                    assertEquals(table.charAt(i)-'0',s.read(1,0),k.name());
                }
            }
        }
    }

    @Test void muxAndEveryBusWord() {
        for (int w=1;w<=8;w++) {
            var mux=fixture(MUX,w);
            mux.setInput(3,(1<<w)-1);
            assertEquals(0,mux.read(1,0));
            mux.setInput(4,1);
            assertEquals((1<<w)-1,mux.read(1,0));
            var s=fixture(SPLIT,w);
            var b=s.board().add(JOIN,70,0,w);
            for(int i=0;i<w;i++) b=b.connect(new Port(1,i),new Port(3,i));
            s.load(b);
            for(int word=0;word<1<<w;word++) {
                s.setInput(2,word);
                assertEquals(word,s.read(3,0));
                for(int pin=0;pin<w;pin++) assertEquals((word>>(w-1-pin))&1,s.read(1,pin));
            }
        }
    }

    @Test void risingEdgeAndRegisterHold() {
        for (Kind k : List.of(D,T,REGISTER)) {
            int v=k==REGISTER?173:1;
            var s=fixture(k,k==REGISTER?8:1);
            s.setInput(2,v);
            assertEquals(0,s.read(1,0));
            s.setInput(3,1);
            s.setInput(2,0);
            s.setInput(3,0);
            assertEquals(v,s.read(1,0));
            s.setInput(2,k==T?1:0);
            s.setInput(3,1);
            assertEquals(0,s.read(1,0));
        }
    }

    @Test void jkSetHoldToggleReset() {
        var s=fixture(JK,1);
        int index=0;
        int[] expected={1,1,0,1,0};
        for (int pair : new int[]{2,0,3,3,1}) {
            s.setInput(2,pair/2); s.setInput(3,pair%2); s.setInput(4,1); s.setInput(4,0);
            assertEquals(expected[index++],s.read(1,0));
        }
    }

    @Test void simultaneousStorageAndFeedback() {
        var b=LogicBoard.empty().add(CLOCK,0,0,1).add(T,20,0,1).add(D,40,0,1).add(INPUT,0,10,1);
        b=link(link(link(link(b,1,2,1),1,3,1),4,2,0),2,3,0);
        var s=new BoardSession();
        s.load(b); s.setInput(4,1);
        s.step();
        assertEquals(1,s.read(2,0));
        assertEquals(0,s.read(3,0));
        s.step(); s.step();
        assertEquals(0,s.read(2,0));
        assertEquals(1,s.read(3,0));
        s.reset();
        assertEquals(0,s.tick());
        assertDoesNotThrow(()->link(s.board(),3,3,0));
    }

    @Test void undoAndIndependentInstancesSurviveReload() {
        var s=fixture(D,1);
        var copy=s.board().insert(s.board(),100,200);
        assertEquals(copy,LogicBoard.decode(copy.encode()));
        s.load(copy);
        s.setInput(2,1); s.setInput(3,1);
        assertEquals(1,s.read(1,0)); assertEquals(0,s.read(4,0));
        s.edit(s.board().replace(s.board().node(1).at(5,5)));
        assertEquals(1,s.read(1,0));
        var saved=s.board();
        s.edit(saved.remove(1));
        assertEquals(2,s.board().links().size());
        assertTrue(s.undo()); assertEquals(saved,s.board());
        assertEquals(1,s.read(1,0));
        assertTrue(s.redo()); assertEquals(5,s.board().nodes().size());
    }

    @Test void connectTwoReusableCopiesThroughTheirBoundaryPorts() {
        var inverter=LogicBoard.empty().add(INPUT,0,0,1).add(NOT,90,0,1).add(OUTPUT,180,0,1);
        inverter=link(link(inverter,1,2,0),2,3,0);
        var s=new BoardSession();
        s.load(link(inverter.insert(inverter,280,0),3,4,0));
        assertEquals(1,s.read(3,0));
        assertEquals(0,s.read(6,0));
        s.setInput(1,1);
        assertEquals(0,s.read(3,0));
        assertEquals(1,s.read(6,0));
        s.edit(s.board().unplug(new Port(4,0)));
        assertEquals(1,s.read(6,0));
        s.setInput(4,1);
        assertEquals(0,s.read(6,0));
    }

    @Test void invalidWiringCannotDamageDocument() {
        var b=LogicBoard.empty().add(NOT,0,0,1).add(INPUT,20,10,4);
        assertThrows(IllegalArgumentException.class,()->link(b,1,1,0));
        assertThrows(IllegalArgumentException.class,()->link(b,2,1,0));
        assertThrows(IllegalArgumentException.class,()->link(b,2,3,0));
        assertThrows(IllegalArgumentException.class,()->LogicBoard.decode("RE-BOARD-2"));
        assertThrows(IllegalArgumentException.class,()->LogicBoard.decode(b.encode()+"\nN 1 T 1 1 1 0"));
        var s=new BoardSession();
        s.load(b);
        assertEquals(UNKNOWN,s.read(1,0));
    }
}
