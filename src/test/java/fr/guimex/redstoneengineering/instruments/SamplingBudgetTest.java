package fr.guimex.redstoneengineering.instruments;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SamplingBudgetTest {
    @Test void hysteresisAndExplicitGaps() {
        var budget = new SamplingBudget();
        for (int i=0;i<19;i++) assertFalse(budget.skip(i,49,20,8,false));
        assertTrue(budget.skip(19,49,20,8,false));
        assertFalse(budget.skip(20,40,20,8,false));
        assertTrue(budget.skip(21,40,20,8,false));
        for (int i=22;i<61;i++) budget.skip(i,30,20,8,false);
        assertTrue(budget.limited());
        assertFalse(budget.skip(61,30,20,8,false));
        assertFalse(budget.limited());
    }

    @Test void breakpointsAndShortTracesKeepFullResolution() {
        var budget = new SamplingBudget();
        for (int i=0;i<51;i++) assertFalse(budget.skip(i,60,20,7,false));
        for (int i=51;i<100;i++) budget.skip(i,26,40,16,false);
        assertTrue(budget.limited());
        assertFalse(budget.skip(101,26,40,16,true));
        assertFalse(budget.limited());
    }
}
