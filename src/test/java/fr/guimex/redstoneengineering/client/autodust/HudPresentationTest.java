package fr.guimex.redstoneengineering.client.autodust;

import fr.guimex.redstoneengineering.config.HudPreferences;
import fr.guimex.redstoneengineering.config.HudPreferences.Format;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HudPresentationTest {
    private static final HudPreferences DEFAULTS = HudPreferences.defaults();
    private static final HudPreferences DETAILED = DEFAULTS.withAppearance(Format.DETAILED, 100, 94);

    @Test
    void toggleUsesCompactByDefault() {
        assertEquals(Format.COMPACT, HudPresentation.visibleFormat(DEFAULTS, AutoDustMode.TOGGLE, true));
    }

    @Test
    void holdForcesMinimalThenTheNextToggleUsesTheSameDetailedPreference() {
        var hud = new HudPresentation();
        hud.update(DETAILED, AutoDustMode.HOLD, true, true, 0);
        assertEquals(Format.MINIMAL, hud.format());
        hud.update(DETAILED, AutoDustMode.OFF, true, true, 1_000_000_000);
        assertNull(hud.format());
        assertEquals(Format.DETAILED, DETAILED.format());
        hud.update(DETAILED, AutoDustMode.TOGGLE, true, true, 1_050_000_000);
        assertEquals(Format.DETAILED, hud.format());
    }

    @Test
    void disabledAndOutOfContextHideBothModes() {
        var disabled = DETAILED.withVisibility(false, true);
        for (var mode : new AutoDustMode[]{AutoDustMode.TOGGLE, AutoDustMode.HOLD}) {
            assertNull(HudPresentation.visibleFormat(disabled, mode, true));
            assertNull(HudPresentation.visibleFormat(DETAILED, mode, false));
        }
        assertNull(HudPresentation.visibleFormat(DETAILED, AutoDustMode.OFF, true));
    }

    @Test
    void changingContextInterruptsTheExitImmediately() {
        var hud = new HudPresentation();
        hud.update(DEFAULTS, AutoDustMode.TOGGLE, true, false, 0);
        hud.beginExit(100_000_000);
        hud.update(DEFAULTS, AutoDustMode.OFF, false, true, 120_000_000);
        assertNull(hud.format());
        assertEquals(0, hud.alpha());
    }

    @Test
    void disabledAnimationsSnapBothWays() {
        var hud = new HudPresentation();
        hud.update(DEFAULTS, AutoDustMode.TOGGLE, true, false, 0);
        assertEquals(1, hud.alpha());
        assertEquals(0, hud.glow());
        hud.beginExit(1);
        hud.update(DEFAULTS, AutoDustMode.OFF, true, false, 1);
        assertNull(hud.format());
        assertEquals(0, hud.alpha());
    }

    @Test
    void timeBasedTransitionsCanReverseBeforeTheyFinish() {
        var hud = new HudPresentation();
        hud.update(DEFAULTS, AutoDustMode.TOGGLE, true, true, 0);
        hud.update(DEFAULTS, AutoDustMode.TOGGLE, true, true, 80_000_000);
        float duringEntry = hud.alpha();
        assertTrue(duringEntry > 0 && duringEntry < 1);
        assertTrue(hud.glow() > 0);
        hud.beginExit(80_000_000);
        hud.update(DEFAULTS, AutoDustMode.OFF, true, true, 130_000_000);
        float duringExit = hud.alpha();
        assertTrue(duringExit > 0 && duringExit < duringEntry);
        hud.update(DEFAULTS, AutoDustMode.TOGGLE, true, true, 130_000_000);
        assertEquals(duringExit, hud.alpha());
        hud.update(DEFAULTS, AutoDustMode.TOGGLE, true, true, 400_000_000);
        assertEquals(1, hud.alpha());
        assertEquals(0, hud.glow());
        hud.update(DETAILED, AutoDustMode.TOGGLE, true, true, 401_000_000);
        assertTrue(hud.alpha() < 1);
        hud.beginExit(500_000_000);
        hud.update(DETAILED, AutoDustMode.OFF, true, true, 650_000_000);
        assertNull(hud.format());
    }
}
