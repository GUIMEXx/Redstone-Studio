package fr.guimex.redstoneengineering.core;

import fr.guimex.redstoneengineering.core.ModuleLifecycle.Context;
import fr.guimex.redstoneengineering.core.ModuleLifecycle.State;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModuleLifecycleTest {
    private int actions;
    private int stops;
    private int otherActions;
    private int otherStops;
    private final ModuleLifecycle module = new ModuleLifecycle("example", () -> stops++);

    @Test
    void startsOutsideSessionWithItsOwnIdentifier() {
        assertEquals("example", module.id());
        assertEquals(State.OUT_OF_SESSION, module.state());
        assertFalse(module.activate(null));
        assertFalse(module.deactivate(null));
        assertFalse(module.runIfActive(null, this::recordAction));
        assertEquals(0, actions);
        assertEquals(0, stops);
    }

    @Test
    void runsOnlyAfterManualActivationInAnOpenContext() {
        Context context = module.openContext();
        assertEquals(State.DISABLED, module.state());
        assertFalse(module.runIfActive(context, this::recordAction));
        assertEquals(0, actions);

        assertTrue(module.activate(context));
        assertEquals(State.ACTIVE, module.state());
        assertTrue(module.runIfActive(context, this::recordAction));
        assertEquals(1, actions);
        assertEquals(0, stops);
    }

    @Test
    void repeatedActivationLeavesTheCurrentActivationInPlace() {
        Context context = module.openContext();
        assertTrue(module.activate(context));
        assertFalse(module.activate(context));

        assertEquals(State.ACTIVE, module.state());
        assertEquals(0, stops);
        assertTrue(module.deactivate(context));
        assertEquals(1, stops);
    }

    @Test
    void stoppingTwiceReleasesOnceAndBlocksWorkUntilExplicitlyReactivated() {
        Context context = module.openContext();
        assertTrue(module.activate(context));

        assertTrue(module.deactivate(context));
        assertEquals(State.DISABLED, module.state());
        assertFalse(module.deactivate(context));
        assertFalse(module.runIfActive(context, this::recordAction));
        assertEquals(0, actions);
        assertEquals(1, stops);

        assertTrue(module.activate(context));
        assertTrue(module.runIfActive(context, this::recordAction));
        assertEquals(1, actions);
        assertEquals(1, stops);
    }

    @Test
    void closingAnActiveSessionRejectsItsContextEvenAfterReconnecting() {
        Context previous = module.openContext();
        assertTrue(module.activate(previous));

        module.closeContext();
        module.closeContext();
        assertEquals(State.OUT_OF_SESSION, module.state());
        assertFalse(module.activate(previous));
        assertFalse(module.runIfActive(previous, this::recordAction));
        assertEquals(1, stops);

        Context next = module.openContext();
        assertEquals(State.DISABLED, module.state());
        assertFalse(module.activate(previous));
        assertFalse(module.runIfActive(next, this::recordAction));
        assertEquals(0, actions);
        assertTrue(module.activate(next));
    }

    @Test
    void losingEligibilityWhileDisabledStillInvalidatesTheContext() {
        Context previous = module.openContext();
        module.closeContext();
        assertEquals(State.OUT_OF_SESSION, module.state());
        assertFalse(module.activate(previous));
        assertEquals(0, stops);

        Context eligibleAgain = module.openContext();
        assertEquals(State.DISABLED, module.state());
        assertFalse(module.activate(previous));
        assertTrue(module.activate(eligibleAgain));
    }

    @Test
    void replacingAnActiveContextRejectsOldActionsAndStops() {
        Context previous = module.openContext();
        assertTrue(module.activate(previous));

        Context current = module.openContext();
        assertEquals(State.DISABLED, module.state());
        assertEquals(1, stops);
        assertFalse(module.activate(previous));
        assertTrue(module.activate(current));
        assertFalse(module.deactivate(previous));
        assertFalse(module.runIfActive(previous, this::recordAction));
        assertEquals(0, actions);
        assertTrue(module.runIfActive(current, this::recordAction));
        assertEquals(1, actions);
    }

    @Test
    void stopsOneInstanceWithoutStoppingOrReleasingAnother() {
        ModuleLifecycle other = new ModuleLifecycle("other", () -> otherStops++);
        Context first = module.openContext();
        Context second = other.openContext();
        assertFalse(module.activate(second));
        assertTrue(module.activate(first));
        assertTrue(other.activate(second));

        assertTrue(module.deactivate(first));
        assertFalse(module.runIfActive(first, this::recordAction));
        assertFalse(other.deactivate(first));
        assertFalse(other.runIfActive(first, () -> otherActions++));
        assertTrue(other.runIfActive(second, () -> otherActions++));
        assertEquals(0, actions);
        assertEquals(1, stops);
        assertEquals(1, otherActions);
        assertEquals(0, otherStops);
    }

    @Test
    void processingIsAlreadyBlockedWhenCleanupStarts() {
        class ObservedModule {
            final ModuleLifecycle lifecycle = new ModuleLifecycle("observed", this::stop);
            final Context context = lifecycle.openContext();

            void stop() {
                assertEquals(State.DISABLED, lifecycle.state());
                assertFalse(lifecycle.runIfActive(context, ModuleLifecycleTest.this::recordAction));
            }
        }

        ObservedModule observed = new ObservedModule();
        assertTrue(observed.lifecycle.activate(observed.context));
        assertTrue(observed.lifecycle.deactivate(observed.context));
        assertEquals(0, actions);
    }

    @Test
    void cleanupFailureLeavesTheModuleDisabled() {
        IllegalStateException error = new IllegalStateException("cleanup failed");
        ModuleLifecycle failing = new ModuleLifecycle("failing", () -> {
            throw error;
        });
        Context context = failing.openContext();
        assertTrue(failing.activate(context));

        assertSame(error, assertThrows(IllegalStateException.class, () -> failing.deactivate(context)));
        assertEquals(State.DISABLED, failing.state());
        assertFalse(failing.runIfActive(context, this::recordAction));
        assertFalse(failing.deactivate(context));
        assertEquals(0, actions);
    }

    @Test
    void cleanupFailureDuringContextReplacementLeavesTheModuleOutsideSession() {
        ModuleLifecycle failing = new ModuleLifecycle("failing", () -> {
            throw new IllegalStateException("cleanup failed");
        });
        Context previous = failing.openContext();
        assertTrue(failing.activate(previous));

        assertThrows(IllegalStateException.class, failing::openContext);
        assertEquals(State.OUT_OF_SESSION, failing.state());
        assertFalse(failing.activate(previous));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " \t"})
    void rejectsBlankIdentifiers(String id) {
        assertThrows(IllegalArgumentException.class, () -> new ModuleLifecycle(id, () -> {}));
    }

    @Test
    void rejectsMissingRequiredArguments() {
        assertThrows(NullPointerException.class, () -> new ModuleLifecycle(null, () -> {}));
        assertThrows(NullPointerException.class, () -> new ModuleLifecycle("example", null));
        assertThrows(NullPointerException.class, () -> module.runIfActive(null, null));
    }

    private void recordAction() {
        actions++;
    }
}
