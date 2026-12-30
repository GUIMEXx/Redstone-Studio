package fr.guimex.redstoneengineering.instruments;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static fr.guimex.redstoneengineering.instruments.PulseCheck.*;

class PulseCheckTest {
    @Test void checkBothEdgesAndRefuseGaps() {
        var trace=new ArrayList<SignalTrace.Frame>();
        for (int i=0;i<20;i++) trace.add(new SignalTrace.Frame(i,i,false,
                i>=2 && i<11?14:0,i>=8 && i<17?15:0));
        assertEquals(MATCH,sixTicks(trace));
        assertEquals(INCOMPLETE,sixTicks(trace.subList(0,17)));
        assertEquals(INCOMPLETE,sixTicks(List.of()));
        var hole=new ArrayList<>(trace);
        hole.remove(4);
        assertEquals(INCOMPLETE,sixTicks(hole));
        trace.set(16,new SignalTrace.Frame(16,16,false,0,0));
        assertEquals(DIFFERENT,sixTicks(trace));
        trace.add(new SignalTrace.Frame(20,20,false,15,0));
        assertEquals(INCOMPLETE,sixTicks(trace));
        for (int i=21;i<=27;i++) trace.add(new SignalTrace.Frame(i,i,false,0,0));
        assertEquals(DIFFERENT,sixTicks(trace));
    }
}
