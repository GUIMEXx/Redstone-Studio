package fr.guimex.redstoneengineering.workbench;

import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TrialAlignmentTest {
    private static ArrayList<Frame> trace(int start,int lag) {
        var data=new ArrayList<Frame>();
        for (int i=0;i<90;i++) data.add(new Frame(i+start,50_000_000L*i,false,i<15+lag?0:15,i<15?0:15,7));
        return data;
    }

    @Test void compareSameStimulusAtDifferentTimesAndKeepOnlyTwoChannels() {
        var first=Recording.triggered("step",trace(50,2));
        var second=Recording.read(Recording.triggered("step",trace(330,6)).encode());
        assertEquals(2,first.riseOffset());
        assertEquals(6,second.riseOffset());
        assertEquals(64,first.samples().size());
        assertEquals(57,first.samples().getFirst().tick);
        assertEquals(2,second.samples().getFirst().width());
        assertEquals(10,first.firstDifference(second));
        assertEquals(-1,first.firstDifference(Recording.read(first.encode())));
        var plain=new Recording("step",first.samples());
        assertTrue(plain.encode().startsWith("RE-P1-1\n"));
        assertEquals(1,Recording.read(plain.encode()).samples().getFirst().width());
        assertThrows(IllegalArgumentException.class,()->first.firstDifference(plain));
    }

    @Test void evenALateInputMismatchInvalidatesAnEarlierOutputDifference() {
        var a=Recording.triggered("step",trace(0,2));
        var data=trace(0,6);
        data.set(70,new Frame(70,0,false,15,14));
        var b=Recording.triggered("step",data);
        assertThrows(IllegalArgumentException.class,()->a.firstDifference(b));
        assertThrows(IllegalArgumentException.class,()->a.firstDifference(Recording.triggered("other",trace(0,2))));
    }

    @Test void rejectGapsTruncatedWindowsAndASecondRiseThatIsStillTooRecent() {
        for (int unknown:new int[]{0,1}) {
            var data=trace(0,2);
            data.set(24,new Frame(24,0,false,unknown==0?-1:15,unknown==1?-1:15));
            assertThrows(IllegalArgumentException.class,()->Recording.triggered("test",data));
        }
        var missing=trace(0,2);
        missing.remove(54);
        assertThrows(IllegalArgumentException.class,()->Recording.triggered("test",missing));
        var history=trace(0,2);
        assertThrows(IllegalArgumentException.class,()->Recording.triggered("test",history.subList(8,90)));
        history.set(80,new Frame(80,0,false,15,0));
        assertThrows(IllegalArgumentException.class,()->Recording.triggered("test",history));
        assertThrows(IllegalArgumentException.class,()->Recording.triggered("test",List.of()));
    }

    @Test void noRiseOnTheOutputAndNoReconstructionOfMissingColumns() {
        var result=Recording.triggered("test",trace(0,100));
        assertEquals(-1,result.riseOffset());
        assertThrows(IllegalArgumentException.class,()->Recording.read(result.encode().replaceFirst(",0,0",",0")));
        assertThrows(IllegalArgumentException.class,()->Recording.read(result.encode().replace("RE-P1-P2-1","RE-P1-1")));
    }
}
