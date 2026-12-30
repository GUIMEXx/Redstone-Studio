package fr.guimex.redstoneengineering.instruments;

import java.util.List;
import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;

/** Dernière impulsion P1 reproduite sur P2, indépendamment de la forme du montage. */
public enum PulseCheck {
    INCOMPLETE, DIFFERENT, MATCH;

    public static PulseCheck sixTicks(List<Frame> trace) {
        final int delay=6;
        int rise=trace.size()-1;
        while (rise>0) {
            Frame frame=trace.get(rise), previous=trace.get(rise-1);
            if (!frame.follows(previous,0) || !frame.follows(previous,1)) return INCOMPLETE;
            if (frame.rising(previous,0)) break;
            rise--;
        }
        if (rise<=0) return INCOMPLETE;
        int fall=rise;
        while (fall<trace.size() && trace.get(fall).level(0)>0) fall++;
        if (fall+delay>=trace.size()) return INCOMPLETE;
        for (int i=rise-1;i<trace.size();i++) {
            boolean expected=i>=rise+delay && i<fall+delay;
            if ((trace.get(i).level(1)>0)!=expected) return DIFFERENT;
        }
        return MATCH;
    }
}
