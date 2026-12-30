package fr.guimex.redstoneengineering.instruments;

import fr.guimex.redstoneengineering.instruments.CircuitReport.Node;
import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;
import fr.guimex.redstoneengineering.workbench.Notebook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CircuitReportTest {
    private static Frame sample(int tick, int... levels) {
        return new Frame(tick, 50_000_000L*tick, tick>3, levels);
    }

    @Test void addingAndMovingPreservesOnlyUnchangedProbes() {
        var trace = new SignalTrace();
        trace.add(sample(1,15));
        var original=trace.snapshot();
        trace.remap(0,1);
        assertEquals("1?",trace.snapshot().getFirst().bus(2,false));
        trace.add(sample(2,0,9));
        trace.remap(1,-1);
        assertEquals("??",trace.snapshot().getFirst().bus(2,false));
        assertEquals("1?",trace.snapshot().getLast().bus(2,false));
        assertEquals(1,original.getFirst().width());
        trace.remap();
        assertTrue(trace.snapshot().isEmpty());
    }

    @Test void alignFirstFullFrameButNeverBridgeAnInterruption() {
        var frames=List.of(sample(1,0,-1),sample(2,15,0),sample(3,0,-1),sample(4,0,0));
        var aligned=SignalTrace.aligned(frames,2);
        assertEquals(3,aligned.size());
        assertEquals(-2,SignalTrace.difference(aligned,aligned,2));
    }

    @Test void replayReadsTheOriginalOrderAndNames(@TempDir Path temp) {
        var record = new TraceRecord(Instant.EPOCH,List.of("Entrée A","CLK"),
                List.of(sample(3,8,-1), sample(4,0,15)),3,4);
        var path=temp.resolve("traces.json");
        assertTrue(new Notebook(path).put("record.1",record.encode()));
        var loaded=TraceRecord.decode(new Notebook(path).get("record.1",""));
        assertEquals(record.encode(),loaded.encode());
        assertEquals(1,loaded.locate(4));
        assertEquals(-1,loaded.locate(1));
        assertEquals(50_000_000L,loaded.frames().getLast().nanos);
        assertTrue(loaded.markdown().contains("3 0 M 8?"));
        assertTrue(loaded.markdown().contains("4 50000000 L 0F"));
    }

    @Test void maximumRecordingFitsAndCentersTheSelectedTick() {
        var frames=new ArrayList<Frame>();
        for(int i=0;i<512;i++) frames.add(sample(i,new int[16]));
        var record=new TraceRecord(Instant.EPOCH,Collections.nCopies(16,"Clef"),frames,-1,-1);
        assertEquals(512,TraceRecord.decode(record.encode()).frames().size());
        assertEquals(0,record.window(1,20));
        assertEquals(90,record.window(100,20));
        assertEquals(492,record.window(511,20));
    }

    @Test void rejectUnknownVersionsBadWidthsAndReversedTime() {
        String header="RE1 "+Instant.EPOCH+" -1 -1\nA\n";
        for (String invalid : List.of("0 0 L 12","0 0 R 1","1 0 M Z","2 0 M 1\n1 2 L 0","1 0 M 0\n2 -1 M F"))
            assertThrows(IllegalArgumentException.class,()->TraceRecord.decode(header+invalid));
        assertThrows(IllegalArgumentException.class,()->TraceRecord.decode(header.replace("RE1","RE2")+"1 0 M 0"));
    }

    @Test void countAnalogChangesAndSkipUnknownOrDiscontinuousData() {
        var data=List.of(sample(1,7,0),sample(2,8,7),sample(3,-1,7),sample(4,0,6),sample(8,15,0));
        var stats=CircuitReport.activity(data,2);
        assertEquals(3,stats.changes());
        assertEquals(2,stats.peak());
        assertEquals(2,stats.peakTick());
        assertEquals(1,stats.missing());
        assertEquals(List.of(1,2),stats.perChannel());
        assertEquals(20,stats.tps(),0.001);
        assertEquals(2,CircuitReport.overlap(data,0,1));
    }

    @Test void equalConstantsAreNotEvidenceOfRedundancy() {
        var data=List.of(sample(1,0,0,0),sample(2,0,0,0),sample(3,1,1,0),sample(4,0,0,0));
        assertEquals(1,CircuitReport.twin(data,0,3));
        assertEquals(-1,CircuitReport.twin(data,2,3));
        var stable = List.of(sample(1,1,1),sample(2,1,1),sample(3,1,1),sample(4,1,1));
        assertEquals(-1,CircuitReport.twin(stable,0,2));
    }

    @Test void alternativeBranchesDistinguishTheShortestRouteFromTheLargestDelay() {
        var nodes = List.<Node>of(new Node(0,91,0,true,0,0,0), new Node(1,91,0,false,1,0,2),
                new Node(2,91,0,true,0,0,0), new Node(0,91,1,true,0,0,0),
                new Node(1,91,1,false,1,0,6), new Node(2,91,1,true,0,0,0));
        assertEquals(2,CircuitReport.route(nodes,0,2).delay());
        var branches = CircuitReport.branches(nodes,0,2);
        assertEquals(2,branches.count());
        assertFalse(branches.truncated());
        assertEquals(List.of(0,3,4,5,2),branches.slowest().channels());
        assertEquals(6,branches.slowest().delay());
        assertEquals(6,CircuitReport.slowest(nodes).slowest().delay());
        assertEquals(0,CircuitReport.branches(nodes,2,0).count());
    }

    @Test void correctedInputChangesTheEstimateAndAnUnknownMiddleBreaksTheRoute() {
        var input = new Node(0,91,0,true,0,0,0);
        var output = new Node(2,91,0,true,0,0,0);
        var nodes = List.<Node>of(input,new Node(1,91,0,false,1,0,6),output);
        int inferred = CircuitReport.suggestInput(nodes,2);
        assertEquals(0,inferred);
        assertEquals(6,CircuitReport.branches(nodes,inferred,2).slowest().delay());
        assertEquals(0,CircuitReport.branches(nodes,1,2).slowest().delay());
        var gap = List.<Node>of(input,new Node(1,91,0,false,0,0,0),output);
        assertEquals(-1,CircuitReport.suggestInput(gap,2));
        assertEquals(0,CircuitReport.branches(gap,0,2).count());
    }

    @Test void denseGridsReportPartialSearchAndNeverCountOneWireTwiceInAPath() {
        var nodes = new ArrayList<Node>();
        for (int x=0;x<4;x++) for (int z=0;z<4;z++) nodes.add(new Node(x,91,z,true,0,0,0));
        var result = CircuitReport.slowest(nodes);
        assertTrue(result.truncated());
        assertTrue(result.count()>0 && result.count()<=4096);
        var channels = result.slowest().channels();
        assertEquals(channels.size(),channels.stream().distinct().count());
    }

    @Test void truthTableWaitsForSettlingAndRecomputesWhenTheChosenOutputChanges() {
        var data = List.of(sample(0,0,0,1,0),sample(1,0,0,0,0),sample(2,0,15,0,0),
                sample(3,0,15,15,0),sample(4,15,0,0,0),sample(5,15,0,15,0),
                sample(6,15,15,15,0),sample(7,15,15,0,0));
        assertEquals("0110",CircuitReport.truthTable(data,0,1,2,1));
        assertEquals("0000",CircuitReport.truthTable(data,0,1,3,1));
        assertEquals("!!!!",CircuitReport.truthTable(data,0,1,2,0));
        var gaps = List.of(sample(0,0,0,0),sample(1,0,0,-1),sample(2,0,0,0),sample(4,0,0,0));
        assertEquals("????",CircuitReport.truthTable(gaps,0,1,2,1));
    }

    @Test void occlusionIsNeverReportedAsARemovalOrReplacement() {
        var missing = new CircuitReport.Component("",0,"","",false);
        var air = new CircuitReport.Component("block.minecraft.air",0,"","",false);
        var original = new CircuitReport.Component("repeater",1,"east","",false);
        assertFalse(missing.differsFrom(original));
        assertFalse(original.differsFrom(missing));
        assertFalse(original.differsFrom(original));
        assertTrue(air.differsFrom(original));
        assertTrue(new CircuitReport.Component("repeater",2,"east","",false).differsFrom(original));
        assertTrue(new CircuitReport.Component("repeater",1,"west","",false).differsFrom(original));
        assertTrue(new CircuitReport.Component("repeater",1,"east","",true).differsFrom(original));
    }

    @Test void routesRespectRearInputsAndExcludeSourceDelay() {
        List<Node> nodes = List.<Node>of(new Node(0,91,0,false,1,0,4),new Node(1,91,0,true,0,0,0),
                new Node(2,91,0,false,1,0,2),new Node(2,91,1,true,0,0,0));
        var path=CircuitReport.route(nodes,0,2);
        assertEquals(List.of(0,1,2),path.channels());
        assertEquals(2,path.delay());
        assertTrue(CircuitReport.route(nodes,2,0).channels().isEmpty());
        assertTrue(CircuitReport.isolated(nodes,3));
        assertFalse(CircuitReport.isolated(nodes,0));
    }
}
