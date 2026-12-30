package fr.guimex.redstoneengineering.client.shortcut;

import fr.guimex.redstoneengineering.client.shortcut.ShortcutState.Shortcut;
import fr.guimex.redstoneengineering.client.shortcut.ShortcutState.Signal;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ShortcutStateTest {
    private final ShortcutState<@NonNull String> state = new ShortcutState<>();

    @Test
    void menuFiresOnceEvenWhenTheSamePressIsDeliveredTwice() {
        assertEquals(Signal.MENU, state.press(Shortcut.MENU, "menu", true));
        assertEquals(Signal.NONE, state.press(Shortcut.MENU, "menu", true));
        assertEquals(Signal.NONE, state.release("unrelated"));
        assertEquals(Signal.NONE, state.press(Shortcut.MENU, "menu", true));
        state.release("menu");
        assertEquals(Signal.MENU, state.press(Shortcut.MENU, "menu", true));
    }

    @Test
    void deniedPressDoesNotBecomeACommandWhenContextChanges() {
        assertEquals(Signal.NONE, state.press(Shortcut.MENU, "menu", false));
        assertEquals(Signal.NONE, state.press(Shortcut.MENU, "menu", true));
        state.release("menu");
        assertEquals(Signal.MENU, state.press(Shortcut.MENU, "menu", true));
    }

    @Test
    void toggleOnlyChangesOnFreshPressAndIgnoresRelease() {
        assertEquals(Signal.TOGGLE_ON, state.press(Shortcut.TOGGLE, "toggle", true));
        assertEquals(Signal.NONE, state.press(Shortcut.TOGGLE, "toggle", true));
        assertEquals(Signal.NONE, state.release("toggle"));
        assertTrue(state.active());
        assertEquals(Signal.OFF, state.press(Shortcut.TOGGLE, "toggle", true));
        assertFalse(state.active());
    }

    @Test
    void holdEndsOnlyOnItsOwnRelease() {
        assertEquals(Signal.HOLD_ON, state.press(Shortcut.HOLD, "hold", true));
        assertEquals("hold", state.holdingKey());
        assertEquals(Signal.NONE, state.release("another"));
        assertEquals(Signal.NONE, state.press(Shortcut.HOLD, "hold", true));
        assertEquals(Signal.OFF, state.release("hold"));
        assertNull(state.holdingKey());
        assertEquals(Signal.NONE, state.release("hold"));
    }

    @Test
    void rejectedNullPressKeepsThePreviousHeldKey() {
        assertEquals(Signal.HOLD_ON, state.press(Shortcut.HOLD, "hold", true));
        // Cet appel viole volontairement le contrat pour vérifier le rejet à l'exécution.
        @SuppressWarnings("null")
        Executable invalidPress = () -> state.press(Shortcut.HOLD, null, true);
        assertThrows(NullPointerException.class, invalidPress);

        assertEquals("hold", state.holdingKey());
        assertEquals(Signal.OFF, state.release("hold"));
    }

    @Test
    void holdDoesNotReplaceAnActiveToggle() {
        assertEquals(Signal.TOGGLE_ON, state.press(Shortcut.TOGGLE, "toggle", true));
        assertEquals(Signal.NONE, state.press(Shortcut.HOLD, "hold", true));
        assertEquals(Signal.NONE, state.release("hold"));
        assertTrue(state.active());
    }

    @Test
    void toggleCanStopAnActiveHold() {
        state.press(Shortcut.HOLD, "hold", true);
        assertEquals(Signal.OFF, state.press(Shortcut.TOGGLE, "toggle", true));
        assertEquals(Signal.NONE, state.release("hold"));
        assertFalse(state.active());
    }

    @Test
    void contextChangeStopsPlacementAndRejectsAnOldHeldPress() {
        state.press(Shortcut.HOLD, "hold", true);
        state.stop();
        assertFalse(state.active());
        assertEquals(Signal.NONE, state.press(Shortcut.HOLD, "hold", true));
        assertEquals(Signal.NONE, state.release("hold"));
        assertEquals(Signal.HOLD_ON, state.press(Shortcut.HOLD, "hold", true));
    }

    @Test
    void resetAllowsAFreshPressAfterFocusLossWithoutALateRelease() {
        state.press(Shortcut.TOGGLE, "toggle", true);
        state.reset();
        assertFalse(state.active());
        assertEquals(Signal.TOGGLE_ON, state.press(Shortcut.TOGGLE, "toggle", true));
    }

    @Test
    void rebindingAHeldKeyAcceptsTheNewPressAndIgnoresTheOldRelease() {
        assertEquals(Signal.HOLD_ON, state.press(Shortcut.HOLD, "old", true));
        assertEquals(Signal.HOLD_ON, state.press(Shortcut.HOLD, "new", true));
        assertEquals(Signal.NONE, state.release("old"));
        assertEquals("new", state.holdingKey());
        assertEquals(Signal.OFF, state.release("new"));
    }
}
