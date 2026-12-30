package fr.guimex.redstoneengineering.instruments;

import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class SignalTraceTest {
    @Test void simultaneousCpuEdgesAreFlaggedUntilADistinctEdgeOrGap() {
        var data=new ArrayList<Frame>();
        for(int i=0;i<4;i++) data.add(new Frame(i,i+1,false,i%2,i%2));
        assertTrue(SignalTrace.cpuRates(data,0,1).sameEdges());
        data.add(new Frame(4,5,false,0,0));
        data.add(new Frame(5,6,false,1,0));
        assertFalse(SignalTrace.cpuRates(data,0,1).sameEdges());
        data.add(new Frame(8,9,false,1,1));
        assertFalse(SignalTrace.cpuRates(data,0,1).sameEdges());
    }

    @Test void replayUsesRecordedElapsedTimeEvenForReversedMarkers() {
        var data = List.<Frame>of(new Frame(78001, 123, false, 0), new Frame(78002, 71000123, false, 15));
        var trace = new TraceRecord(java.time.Instant.EPOCH, List.of("A"), data, 78002, 78001);
        assertEquals(71000000L, TraceRecord.decode(trace.encode()).markerDuration().orElseThrow());
        assertTrue(new TraceRecord(trace.saved(), trace.names(), data, 78000, 78002).markerDuration().isEmpty());
        assertTrue(new TraceRecord(trace.saved(), trace.names(), data, -1, -1).markerDuration().isEmpty());
    }

    @Test void realOffsetRetainsSignAndRejectsMissingSamples() {
        var data = List.<Frame>of(new Frame(1, 0, false, 0, 0), new Frame(2, 50000000, false, 0, 15),
                new Frame(3, 120000000, false, 15, 15));
        assertEquals(-70000000L, SignalTrace.offsetNanos(data,0,1).orElseThrow());
        assertEquals(70000000L, SignalTrace.offsetNanos(data,1,0).orElseThrow());
        assertTrue(SignalTrace.offsetNanos(List.<Frame>of(data.getFirst(),data.getLast()),0,1).isEmpty());
    }

    @Test void compactBusDistinguishesSignAndMissingData() {
        assertEquals("00 = 0 · signé 0", SignalTrace.decode("00","signé"));
        assertEquals("01 = 1 · signé 1", SignalTrace.decode("01","signé"));
        assertEquals("10 = 2 · signed -2", SignalTrace.decode("10","signed"));
        assertEquals("11 = 3 · signed -1", SignalTrace.decode("11","signed"));
        assertEquals("1?  ·  ?", SignalTrace.decode("1?","signed"));
        assertTrue(SignalTrace.decode("11").contains("0x3"));
    }

    private static Frame sample(int tick, int... values) {
        return new Frame(tick, tick * 50_000_000L, false, values);
    }

    @Test void findsOnlyProbedHorizontalWireBridges() {
        var a=new WireMap.Point(0,0,0,true);
        var b=new WireMap.Point(2,0,0,true);
        var mid=new WireMap.Point(1,0,0,true);
        assertEquals(List.of(0,2,1),WireMap.path(List.<WireMap.Point>of(a,b,mid)));
        assertTrue(WireMap.path(List.<WireMap.Point>of(a,b,new WireMap.Point(1,1,0,true))).isEmpty());
        assertTrue(WireMap.path(List.<WireMap.Point>of(a,b,new WireMap.Point(1,0,0,false))).isEmpty());
        assertTrue(WireMap.path(List.<WireMap.Point>of(a,b)).isEmpty());
    }

    @Test void separatesCommitAndClockRates() {
        var d=List.<Frame>of(sample(0,0,0),sample(1,1,1),sample(2,0,0),sample(3,1,0),sample(4,0,0));
        assertEquals(10,SignalTrace.risesPerSecond(d,0),0.001);
        assertEquals(5,SignalTrace.risesPerSecond(d,1),0.001);
        assertTrue(Double.isNaN(SignalTrace.risesPerSecond(d,2)));
    }

    @Test void clockEveryFourTicksAndCommitEveryTwelveUseTheSameElapsedTime() {
        for (int tps : List.of(20,10)) {
            var data = new ArrayList<Frame>();
            for (int t = 0; t <= 36; t++) {
                data.add(new Frame(t,t*1_000_000_000L/tps,false,t%4==1 ? 15 : 0,-1,t%12==1 ? 7 : 0));
            }
            var rates = SignalTrace.cpuRates(data,0,2);
            assertEquals(36,rates.intervals());
            assertEquals(9,rates.clocks());
            assertEquals(3,rates.commits());
            assertEquals(tps/4.0,rates.clockHz(),1e-9);
            assertEquals(tps/12.0,rates.instructionsPerSecond(),1e-9);
            var exchanged = SignalTrace.cpuRates(data,2,0);
            assertEquals(rates.clockHz(),exchanged.instructionsPerSecond());
            assertEquals(rates.instructionsPerSecond(),exchanged.clockHz());
        }
    }

    @Test void stoppedCpuCanKeepClockingAndHeldEndCountsOnlyOneCommit() {
        var data = new ArrayList<Frame>();
        for (int t = 0; t <= 40; t++) data.add(sample(t,t%4==1 ? 15 : 0,t==0 ? 0 : 1 + t%15));
        var all = SignalTrace.cpuRates(data,0,1);
        assertEquals(1,all.commits());
        assertEquals(0.5,all.instructionsPerSecond());
        var stopped = SignalTrace.cpuRates(data.subList(20,41),0,1);
        assertEquals(5,stopped.clockHz());
        assertEquals(0,stopped.instructionsPerSecond());
        assertEquals(0,stopped.commits());
    }

    @Test void occultationOnEitherChannelBreaksBothCpuRatesWithoutInventingAnEdge() {
        for (Frame gap : List.<Frame>of(sample(2,-1,0),sample(2,0,-1))) {
            var data = new ArrayList<>(List.<Frame>of(sample(0,0,0),sample(1,15,15),gap));
            assertTrue(Double.isNaN(SignalTrace.cpuRates(data,0,1).clockHz()));
            data.add(sample(3,15,15));
            assertTrue(Double.isNaN(SignalTrace.cpuRates(data,0,1).instructionsPerSecond()));
            data.add(sample(4,0,15));
            data.add(sample(5,15,15));
            var rates = SignalTrace.cpuRates(data,0,1);
            assertEquals(2,rates.intervals());
            assertEquals(1,rates.clocks());
            assertEquals(10,rates.clockHz());
            assertEquals(0,rates.instructionsPerSecond());
        }
    }

    @Test void cpuRatesRequireDistinctChannelsAndAdjacentTimedFrames() {
        var skipped = List.<Frame>of(sample(0,0,0),sample(2,1,1));
        var sameTime = List.<Frame>of(sample(0,0,0),new Frame(1,0,false,1,1));
        for (var data : List.of(skipped,sameTime)) {
            var rates = SignalTrace.cpuRates(data,0,1);
            assertTrue(Double.isNaN(rates.clockHz()));
            assertTrue(Double.isNaN(rates.instructionsPerSecond()));
        }
        var valid = List.<Frame>of(sample(1,0,0),sample(2,1,1));
        assertEquals(0,SignalTrace.cpuRates(valid,0,0).intervals());
        assertEquals(0,SignalTrace.cpuRates(valid,0,2).intervals());
    }

    @Test void tracksAnalogExtremaAndReset() {
        var trace = new SignalTrace();
        int tick = 0;
        for (int level : new int[]{0,8,15,3}) trace.add(sample(tick++,level));
        var stats = SignalTrace.analyze(trace.snapshot(),0);
        assertEquals(0,stats.min());
        assertEquals(15,stats.max());
        assertEquals(1,stats.rises());
        assertEquals(-1,stats.period());
        trace.clear();
        trace.add(sample(85,7));
        assertEquals(7,SignalTrace.analyze(trace.snapshot(),0).min());
    }

    @Test void clockUsesActualElapsedTime() {
        for (int tps : new int[]{20,10}) {
            List<Frame> clock = new ArrayList<>();
            for (int i=0;i<20;i++) {
                clock.add(new Frame(i,i*1_000_000_000L/tps,false,i>0 && (i-1)%16<4 ? 15 : 0));
            }
            var t = SignalTrace.analyze(clock,0);
            assertEquals(16,t.period());
            assertEquals(4,t.high());
            assertEquals(25,t.duty(),0.001);
            assertEquals(16.0/tps,t.seconds(),0.001);
            assertEquals(tps/16.0,t.hz(),0.001);
        }
    }

    @Test void gapsBreakEdgesAndPeriods() {
        for (int gap : new int[]{-1,0}) {
            var data = new ArrayList<>(List.<Frame>of(sample(0,0),sample(1,8),sample(2,0)));
            if (gap<0) data.add(sample(3,gap));
            data.add(sample(4,15));
            data.add(sample(5,0));
            data.add(sample(6,5));
            var stats=SignalTrace.analyze(data,0);
            assertEquals(1,stats.rises());
            assertEquals(-1,stats.period());
            assertEquals(3,stats.length());
            assertEquals(-1,stats.shortestHigh());
            assertEquals(-2,SignalTrace.difference(data,data,1));
        }
    }

    @Test void busRemembersOrderAndUnknown() {
        var f = new Frame(1,1,true,0,0,0,8);
        assertEquals("1000",f.bus(4,f.reversed));
        assertEquals("0001",f.bus(4,false));
        assertEquals("11010110  ·  214  ·  0xD6  ·  -42",SignalTrace.decode("11010110"));
        assertEquals("?1  ·  ?",SignalTrace.decode(sample(1,-1,1).bus(2,false)));
        assertThrows(IllegalArgumentException.class, () -> sample(1,16));
        assertThrows(IllegalArgumentException.class, () -> sample(1,-2));
    }

    @Test void measuresEdgeOffsetAndShortestCompletePulseOnly() {
        var d = List.<Frame>of(sample(0,0,0),sample(1,1,0),sample(2,0,0),sample(3,0,1));
        assertEquals(2L,SignalTrace.offset(d,0,1).orElseThrow().longValue());
        assertEquals(1,SignalTrace.analyze(d,0).shortestHigh());
        assertEquals(-1,SignalTrace.analyze(d,1).shortestHigh());
        assertTrue(SignalTrace.offset(List.<Frame>of(sample(0,0,0),sample(1,1,-1),sample(2,1,1)),0,1).isEmpty());
    }

    @Test void distinguishesOrFromXorAndFindsWriteViolation() {
        var d = List.<Frame>of(sample(1,0,0,0),sample(2,0,1,1),sample(3,1,0,1),sample(4,1,1,1));
        assertEquals(4,SignalTrace.mismatch(d,"0110").orElseThrow().tick);
        assertTrue(SignalTrace.mismatch(d,"0111").isEmpty());
        assertEquals(4,SignalTrace.violation(d,0,1));
        assertEquals(-1,SignalTrace.violation(List.<Frame>of(sample(1,1,0),sample(3,1,1)),0,1));
    }

    @Test void memoryIsBoundedAndSnapshotsAreIndependent() {
        var trace = new SignalTrace();
        int[] values = {8};
        trace.add(sample(0,values));
        var original=trace.snapshot();
        values[0]=0;
        for (int i=1;i<=SignalTrace.CAPACITY;i++) trace.add(sample(i,0));
        assertEquals(8,original.getFirst().level(0));
        assertEquals(1,trace.snapshot().getFirst().tick);
        assertThrows(IllegalArgumentException.class, () -> trace.add(sample(2,0)));
    }

    @Test void comparesRelativeTicksWithoutHidingUnknownValues() {
        var a = List.<Frame>of(sample(10,8),sample(11,7));
        assertEquals(1,SignalTrace.difference(a,List.<Frame>of(sample(20,8),sample(21,5)),1));
        assertEquals(-1,SignalTrace.difference(a,List.<Frame>of(sample(20,8),sample(21,7)),1));
        assertEquals(-2,SignalTrace.difference(a,List.<Frame>of(sample(20,-1),sample(21,7)),1));
    }
}
