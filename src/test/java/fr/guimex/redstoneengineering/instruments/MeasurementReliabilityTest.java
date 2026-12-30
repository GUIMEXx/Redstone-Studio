package fr.guimex.redstoneengineering.instruments;

import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MeasurementReliabilityTest {
    private static Frame sample(int tick,int a,int b) {
        return new Frame(tick,tick*100_000_000L,false,a,b);
    }

    @Test void irregularClockAtTenTicksPerSecond() {
        var data=new ArrayList<Frame>();
        for(int v:new int[]{0,15,0,0,15,15,0,0,0,15}) data.add(sample(data.size(),v,0));
        assertEquals(new SignalTrace.Cycles(2,3,5),SignalTrace.cycles(data,0));
        var stats=SignalTrace.analyze(data,0);
        assertEquals(40.0,stats.duty(),0.001);
        assertEquals(2.0,stats.hz(),0.001);
        data.add(sample(11,0,0));
        assertEquals(0,SignalTrace.cycles(data,0).count());
        assertTrue(Double.isNaN(SignalTrace.recentTps(data)));
        data.add(sample(12,15,0));
        assertEquals(10.0,SignalTrace.recentTps(data),0.001);
    }

    @Test void replayDetectsOrderEvenWithSymmetricBitsAndRetainsSkippedTicks() {
        var data=List.<Frame>of(sample(1,0,0),new Frame(2,200_000_000L,true,15,15),sample(5,-1,0));
        var record=new TraceRecord(Instant.EPOCH,List.of("A","B"),data,-1,-1);
        var copy=TraceRecord.decode(record.encode()).frames();
        assertTrue(copy.getLast().skippedAfter(copy.get(1)));
        assertEquals(-1,copy.getLast().level(0));
        assertEquals(1,SignalTrace.difference(List.<Frame>of(data.getFirst(),sample(2,15,15),data.getLast()),copy,2));
    }

    @Test void delayRequiresOneResponseToLatestStimulus() {
        var data=new ArrayList<>(List.<Frame>of(sample(0,0,0),sample(1,15,0),sample(2,0,15),sample(3,0,0)));
        assertEquals(1L,SignalTrace.responseDelay(data,0,1).orElseThrow().longValue());
        data.add(sample(4,15,0));
        assertTrue(SignalTrace.responseDelay(data,0,1).isEmpty());
        data.add(sample(5,0,0));
        data.add(sample(6,15,15));
        assertTrue(SignalTrace.responseDelay(data,0,1).isEmpty());
        data.add(sample(8,0,0));
        data.add(sample(9,15,15));
        assertEquals(0L,SignalTrace.responseDelay(data,0,1).orElseThrow().longValue());
        data.add(sample(10,0,0));
        data.add(sample(11,0,15));
        assertTrue(SignalTrace.responseDelay(data,0,1).isEmpty());
    }

    @Test void torchWindowStopsAtUnknownAndExcludesOldFalls() {
        var data=new ArrayList<Frame>();
        for(int tick=0;tick<=61;tick++) data.add(sample(tick,tick<16 && tick%2==0?15:0,0));
        assertEquals(8,CircuitReport.torchFalls(data,0,0));
        assertEquals(0,CircuitReport.torchFalls(data,0,15));
        data.add(sample(62,0,0));
        assertEquals(7,CircuitReport.torchFalls(data,0,0));
        data.set(14,sample(14,-1,0));
        assertEquals(0,CircuitReport.torchFalls(data,0,0));
    }
}
