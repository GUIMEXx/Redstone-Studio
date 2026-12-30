package fr.guimex.redstoneengineering.instruments;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class PerformanceSampleTest {
    private static SignalTrace.Frame frame(long tick,int ms,int... levels) {
        return new SignalTrace.Frame(tick,ms*1_000_000L,false,levels);
    }

    private static PerformanceSample baseline() {
        return PerformanceSample.read(List.of(frame(5,0,0,0),frame(6,50,12,15),frame(7,100,0,0)),2,10,123);
    }

    @Test void compareInGameTicksAndKeepTheElapsedSecondsSeparate() {
        var replay=PerformanceSample.read(List.of(frame(9,1200,0,0),frame(10,1300,12,0),frame(11,1400,0,0)),2,15,111);
        var delta=replay.since(baseline());
        assertEquals(-2,delta.changes());
        assertEquals(-1,delta.changesPerTick());
        assertEquals(.1,delta.seconds(),1e-8);
        assertEquals(-10,delta.tps(),1e-8);
        assertEquals(5,delta.mspt());
        assertEquals(-12,delta.usedMiB());
    }

    @Test void noComparisonIfTimeOrSamplesAreMissingOrWindowsDiffer() {
        var first=frame(5,0,0,0);
        var last=frame(7,100,0,0);
        for (var trace:List.of(List.of(first),List.of(first,last),List.of(first,frame(6,50,-1,15),last),
                List.of(first,frame(6,0,0,15),frame(7,0,0,0)))) {
            var sample=PerformanceSample.read(trace,2,3,200);
            assertFalse(sample.complete());
            assertTrue(Double.isNaN(sample.changesPerTick()));
            assertThrows(IllegalArgumentException.class,()->sample.since(baseline()));
        }
        var shorter=PerformanceSample.read(List.of(first,frame(6,50,0,0)),2,3,200);
        assertThrows(IllegalArgumentException.class,()->shorter.since(baseline()));
        var one=PerformanceSample.read(List.of(first,frame(6,50,0,0),last),1,3,200);
        assertThrows(IllegalArgumentException.class,()->one.since(baseline()));
    }
}
