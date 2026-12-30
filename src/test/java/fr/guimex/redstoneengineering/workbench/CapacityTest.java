package fr.guimex.redstoneengineering.workbench;

import fr.guimex.redstoneengineering.lab.BoardSession;
import fr.guimex.redstoneengineering.lab.LogicBoard;
import fr.guimex.redstoneengineering.lab.LogicBoard.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

final class CapacityTest {
    @Test void blockedBackupDuringLargeCommitKeepsLastRevision(@TempDir Path temp) throws Exception {
        var path=temp.resolve("notes.json");
        var book=new Notebook(path);
        String payload="x".repeat(64000);
        long start=System.nanoTime();
        assertTrue(book.put("row",payload));
        var bytes=Files.readAllBytes(path);
        var obstacle=Files.createDirectory(temp.resolve("notes.json.bak"));
        Files.writeString(obstacle.resolve("keep"),"blocked");
        assertFalse(book.putPair("row","edited","other","new"));
        assertArrayEquals(bytes,Files.readAllBytes(path));
        assertEquals(payload,new Notebook(path).get("row",""));
        assertEquals("",book.get("other",""));
        try(var list=Files.list(temp)) {assertEquals(2,list.count());}
        System.out.println("M10 STORAGE bytes="+bytes.length+" ms="+(System.nanoTime()-start)/1e6);
    }

    @Test void clockedBoardAtNodeLimit() {
        var nodes=new ArrayList<Node>();
        var wires=new ArrayList<Link>();
        nodes.add(new Node(1,Kind.CLOCK,0,0,1,0));
        for(int i=2;i<=LogicBoard.LIMIT;i++) {
            nodes.add(new Node(i,Kind.NOT,i*100,0,1,0));
            wires.add(new Link(new Port(i-1,0),new Port(i,0)));
        }
        var session=new BoardSession();
        session.load(new LogicBoard(nodes,wires));
        long[] times=new long[1000];
        for(int i=0;i<times.length;i++) {
            long start=System.nanoTime();
            session.step();
            int output=session.read(LogicBoard.LIMIT,0);
            times[i]=System.nanoTime()-start;
            assertEquals(1-session.read(1,0),output);
        }
        Arrays.sort(times);
        System.out.println("M10 SIM nodes="+nodes.size()+" p50us="+times[500]/1000+" p95us="+times[950]/1000+" maxUs="+times[999]/1000);
    }
}
