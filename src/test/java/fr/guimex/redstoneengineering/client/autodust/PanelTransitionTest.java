package fr.guimex.redstoneengineering.client.autodust;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PanelTransitionTest {
    @Test
    void samplingMoreFramesDoesNotChangeTheCurve() {
        var transition = new PanelTransition();
        transition.animateTo(1, 0, 220_000_000);
        assertEquals(0, transition.valueAt(0));
        assertEquals(.875f, transition.valueAt(110_000_000), .00001f);

        var frequent = new PanelTransition();
        frequent.animateTo(1, 0, 220_000_000);
        for (long time = 0; time < 110_000_000; time += 5_000_000) {
            frequent.valueAt(time);
        }
        assertEquals(transition.valueAt(110_000_000), frequent.valueAt(110_000_000));
        assertEquals(1, transition.valueAt(220_000_000));
    }

    @Test
    void reversingAProgressiveTransitionStartsAtItsCurrentValue() {
        var transition = new PanelTransition();
        transition.animateTo(1, 0, 220_000_000);
        long changed = 75_000_000;
        float current = transition.valueAt(changed);

        transition.animateTo(0, changed, 160_000_000, PanelTransition.Curve.EASE_IN);
        assertEquals(current, transition.valueAt(changed), .00001f);
        assertEquals(current * .875f, transition.valueAt(155_000_000), .00001f);
        assertEquals(0, transition.valueAt(235_000_000));
    }

    @Test
    void snappingMakesTheNewPositionImmediateAndCancelsTheOldDestination() {
        var transition = new PanelTransition();
        transition.animateTo(96, 0, 150_000_000);
        transition.snap(12);
        assertEquals(12, transition.target());
        assertEquals(12, transition.valueAt(10_000_000));
        assertEquals(12, transition.valueAt(155_000_000));
    }
}
