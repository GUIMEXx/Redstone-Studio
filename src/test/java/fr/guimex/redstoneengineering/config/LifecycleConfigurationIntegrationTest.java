package fr.guimex.redstoneengineering.config;

import fr.guimex.redstoneengineering.config.AutoDustFilter.Color;
import fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily;
import fr.guimex.redstoneengineering.core.ModuleLifecycle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static fr.guimex.redstoneengineering.config.ConfigurationStore.LoadStatus.INVALID;
import static fr.guimex.redstoneengineering.config.ConfigurationStore.LoadStatus.LOADED;
import static fr.guimex.redstoneengineering.config.ConfigurationStore.LoadStatus.MISSING;
import static fr.guimex.redstoneengineering.config.ConfigurationStore.LoadStatus.UNSUPPORTED_VERSION;
import static fr.guimex.redstoneengineering.core.ModuleLifecycle.State.DISABLED;
import static fr.guimex.redstoneengineering.core.ModuleLifecycle.State.OUT_OF_SESSION;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static org.junit.jupiter.api.Assertions.*;

final class LifecycleConfigurationIntegrationTest {
    private static final AutoDustFilter BLUE_WOOL = new AutoDustFilter(Set.of(SupportFamily.WOOL), Set.of(Color.BLUE));
    private static final AutoDustFilter RED_CONCRETE = new AutoDustFilter(Set.of(SupportFamily.CONCRETE), Set.of(Color.RED));

    @TempDir
    Path temporary;

    @Test
    void defaultsAreAvailableAtStartupAndWrittenOnlyOnExplicitSave() throws IOException {
        Path file = temporary.resolve("config/redstoneengineering.json");
        var store = new ConfigurationStore(file);
        var lifecycle = new ModuleLifecycle("autodust", () -> fail("Aucune activation à libérer"));

        assertEquals(MISSING, store.current().primaryStatus());
        assertEquals(AutoDustFilter.defaults(), store.current().filter());
        assertFalse(Files.exists(file.getParent()));
        assertEquals(OUT_OF_SESSION, lifecycle.state());
        assertFalse(lifecycle.activate(null));
        assertEquals(DISABLED, openDisabledContext(lifecycle));

        store.restoreDefaults();
        assertTrue(Files.isRegularFile(file));
        assertEquals(LOADED, new ConfigurationStore(file).current().primaryStatus());
        assertEquals(AutoDustFilter.defaults(), new ConfigurationStore(file).current().filter());
        assertEquals(DISABLED, lifecycle.state());
    }

    @Test
    void filterAndActivationStayIndependentAcrossDimensionReconnectAndRestart() throws IOException {
        Path file = temporary.resolve("redstoneengineering.json");
        var store = new ConfigurationStore(file);
        var stops = new AtomicInteger();
        var actions = new AtomicInteger();
        var lifecycle = new ModuleLifecycle("autodust", stops::incrementAndGet);
        var overworld = lifecycle.openContext();

        assertFalse(lifecycle.runIfActive(overworld, actions::incrementAndGet));
        assertTrue(lifecycle.activate(overworld));
        store.save(BLUE_WOOL);
        byte[] expected = Files.readAllBytes(file);
        assertTrue(process(lifecycle, overworld, store, Color.BLUE, actions));
        assertTrue(process(lifecycle, overworld, store, Color.RED, actions));
        assertEquals(1, actions.get());

        assertTrue(lifecycle.deactivate(overworld));
        assertFalse(process(lifecycle, overworld, store, Color.BLUE, actions));
        assertEquals(1, stops.get());
        assertTrue(lifecycle.activate(overworld));

        var nether = lifecycle.openContext();
        assertEquals(DISABLED, lifecycle.state());
        assertFalse(lifecycle.activate(overworld));
        assertFalse(process(lifecycle, overworld, store, Color.BLUE, actions));
        assertFalse(process(lifecycle, nether, store, Color.BLUE, actions));
        assertEquals(BLUE_WOOL, store.current().filter());
        assertEquals(2, stops.get());
        assertTrue(lifecycle.activate(nether));
        assertTrue(process(lifecycle, nether, store, Color.BLUE, actions));

        lifecycle.closeContext();
        assertEquals(OUT_OF_SESSION, lifecycle.state());
        assertFalse(lifecycle.activate(nether));
        var reconnected = lifecycle.openContext();
        assertEquals(DISABLED, lifecycle.state());
        assertFalse(process(lifecycle, reconnected, store, Color.BLUE, actions));
        assertEquals(3, stops.get());
        assertEquals(2, actions.get());
        assertArrayEquals(expected, Files.readAllBytes(file));

        var restartedStore = new ConfigurationStore(file);
        var restartedModule = new ModuleLifecycle("autodust", () -> fail("Aucune activation à libérer"));
        assertEquals(BLUE_WOOL, restartedStore.current().filter());
        assertEquals(OUT_OF_SESSION, restartedModule.state());
        assertFalse(restartedModule.activate(reconnected));
        assertEquals(DISABLED, openDisabledContext(restartedModule));
    }

    @Test
    void separateProfilesKeepIndependentPreferencesAndContexts() throws IOException {
        Path firstFile = temporary.resolve("first/config/redstoneengineering.json");
        Path secondFile = temporary.resolve("second/config/redstoneengineering.json");
        var firstStore = new ConfigurationStore(firstFile);
        var secondStore = new ConfigurationStore(secondFile);
        var first = new ModuleLifecycle("autodust", () -> {});
        var second = new ModuleLifecycle("autodust", () -> {});
        var firstContext = first.openContext();
        var secondContext = second.openContext();
        firstStore.save(BLUE_WOOL);
        secondStore.save(RED_CONCRETE);

        assertFalse(second.activate(firstContext));
        assertTrue(first.activate(firstContext));
        assertEquals(DISABLED, second.state());
        assertTrue(second.activate(secondContext));
        first.closeContext();
        firstStore.restoreDefaults();

        assertTrue(second.runIfActive(secondContext, () -> assertEquals(RED_CONCRETE, secondStore.current().filter())));
        assertEquals(AutoDustFilter.defaults(), new ConfigurationStore(firstFile).current().filter());
        assertEquals(RED_CONCRETE, new ConfigurationStore(secondFile).current().filter());
    }

    @Test
    void incompatibleDocumentStaysReadOnlyAndNeverRestoresActivation() throws IOException {
        Path file = temporary.resolve("redstoneengineering.json");
        Path backup = temporary.resolve("redstoneengineering.json.bak");
        var store = new ConfigurationStore(file);
        store.save(BLUE_WOOL);
        store.save(RED_CONCRETE);
        byte[] backupBytes = Files.readAllBytes(backup);
        String future = "{\"schemaVersion\":2,\"autodust\":{\"differentFormat\":23}}";
        Files.writeString(file, future);

        var restartedStore = new ConfigurationStore(file);
        var restartedModule = new ModuleLifecycle("autodust", () -> fail("Aucune activation à libérer"));
        assertEquals(UNSUPPORTED_VERSION, restartedStore.current().primaryStatus());
        assertTrue(restartedStore.current().readOnly());
        assertEquals(AutoDustFilter.defaults(), restartedStore.current().filter());
        assertThrows(IOException.class, restartedStore::restoreDefaults);
        assertEquals(future, Files.readString(file));
        assertArrayEquals(backupBytes, Files.readAllBytes(backup));
        assertEquals(DISABLED, openDisabledContext(restartedModule));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"schemaVersion\":1,\"autodust\":",
            "{\"schemaVersion\":1,\"autodust\":{\"active\":true}}"
    })
    void damagedDocumentUsesBackupWithoutReactivating(String damaged) throws IOException {
        Path file = temporary.resolve("redstoneengineering.json");
        var store = new ConfigurationStore(file);
        store.save(BLUE_WOOL);
        store.save(RED_CONCRETE);
        Files.writeString(file, damaged);

        var recovered = new ConfigurationStore(file);
        var restartedModule = new ModuleLifecycle("autodust", () -> fail("Aucune activation à libérer"));
        assertEquals(INVALID, recovered.current().primaryStatus());
        assertTrue(recovered.current().recoveredFromBackup());
        assertEquals(BLUE_WOOL, recovered.current().filter());
        assertThrows(IOException.class, () -> recovered.save(RED_CONCRETE));
        assertEquals(damaged, Files.readString(file));
        assertEquals(DISABLED, openDisabledContext(restartedModule));

        Path archive = recovered.restoreBackup().orElseThrow();
        assertEquals(damaged, Files.readString(file.resolveSibling(archive)));
        assertEquals(BLUE_WOOL, new ConfigurationStore(file).current().filter());
        assertEquals(DISABLED, restartedModule.state());
    }

    @Test
    void normalProcessingUsesSnapshotDuringRepeatedTransitions() throws IOException {
        Path file = temporary.resolve("redstoneengineering.json");
        var store = new ConfigurationStore(file);
        store.save(BLUE_WOOL);
        var original = store.current();
        String changed = "{\"schemaVersion\":1,\"autodust\":{\"colors\":[\"red\"]}}";
        Files.writeString(file, changed);
        var actions = new AtomicInteger();
        var stops = new AtomicInteger();
        var lifecycle = new ModuleLifecycle("autodust", stops::incrementAndGet);
        ModuleLifecycle.Context old = null;
        for (int cycle = 0; cycle < 128; cycle++) {
            var context = lifecycle.openContext();
            assertFalse(lifecycle.activate(old));
            assertTrue(lifecycle.activate(context));
            assertFalse(lifecycle.activate(context));
            assertSame(original, store.current());
            assertTrue(process(lifecycle, context, store, Color.BLUE, actions));
            assertTrue(lifecycle.deactivate(context));
            assertFalse(lifecycle.deactivate(context));
            assertFalse(process(lifecycle, context, store, Color.BLUE, actions));
            assertTrue(lifecycle.activate(context));
            old = context;
        }
        lifecycle.closeContext();
        assertEquals(128, actions.get());
        assertEquals(256, stops.get());
        assertEquals(changed, Files.readString(file));
        assertTrue(store.reload().filter().allows(SupportFamily.WOOL, Color.RED));
        assertFalse(store.current().filter().allows(SupportFamily.WOOL, Color.BLUE));
    }

    @Test
    void seedBasedProfilesRoundTripAndPreserveLastValidBytes() throws IOException {
        Path file = temporary.resolve("redstoneengineering.json");
        Path backup = temporary.resolve("redstoneengineering.json.bak");
        var store = new ConfigurationStore(file);
        var random = new Random(0x101L);
        byte[] previous = null;
        for (int iteration = 0; iteration < 32; iteration++) {
            var filter = new AutoDustFilter(randomSelection(SupportFamily.class, random),
                    randomSelection(Color.class, random));
            store.save(filter);
            assertEquals(filter, store.reload().filter());
            assertEquals(filter, new ConfigurationStore(file).current().filter());
            if (previous != null) {
                assertArrayEquals(previous, Files.readAllBytes(backup));
            }
            previous = Files.readAllBytes(file);
        }
        Path damaged = temporary.resolve("mutation.json");
        for (int iteration = 0; iteration < 32; iteration++) {
            String invalid = "{\"schemaVersion\":1,\"autodust\":{\"colors\":[\""
                    + Integer.toUnsignedString(random.nextInt(), 36) + "!\"]}}";
            Files.writeString(damaged, invalid);
            var rejected = new ConfigurationStore(damaged);
            assertEquals(INVALID, rejected.current().primaryStatus());
            assertThrows(IOException.class, () -> rejected.save(BLUE_WOOL));
            assertEquals(invalid, Files.readString(damaged));
        }
        assertArrayEquals(previous, Files.readAllBytes(file));
    }

    @Test
    void failedInstallLeavesFilterAndActivationAvailableForRetry() throws IOException {
        Path file = temporary.resolve("redstoneengineering.json");
        Path backup = temporary.resolve("redstoneengineering.json.bak");
        new ConfigurationStore(file).save(BLUE_WOOL);
        byte[] before = Files.readAllBytes(file);
        var installs = new AtomicInteger();
        var store = new ConfigurationStore(file, (source, target) -> {
            if (target.equals(file) && installs.getAndIncrement() == 0) {
                throw new AtomicMoveNotSupportedException(source.toString(), target.toString(), "refus injecté");
            }
            Files.move(source, target, ATOMIC_MOVE);
        });
        var lifecycle = new ModuleLifecycle("autodust", () -> {});
        var context = lifecycle.openContext();
        assertTrue(lifecycle.activate(context));

        assertThrows(AtomicMoveNotSupportedException.class, () -> store.save(RED_CONCRETE));
        assertArrayEquals(before, Files.readAllBytes(file));
        assertArrayEquals(before, Files.readAllBytes(backup));
        assertTrue(lifecycle.runIfActive(context, () -> assertEquals(BLUE_WOOL, store.current().filter())));
        try (var files = Files.list(temporary)) {
            assertEquals(Set.of(file, backup), Set.copyOf(files.toList()));
        }

        store.save(RED_CONCRETE);
        assertEquals(RED_CONCRETE, new ConfigurationStore(file).current().filter());
        assertTrue(lifecycle.runIfActive(context, () -> assertEquals(RED_CONCRETE, store.current().filter())));
        assertArrayEquals(before, Files.readAllBytes(backup));
    }

    private static ModuleLifecycle.State openDisabledContext(ModuleLifecycle lifecycle) {
        var context = lifecycle.openContext();
        assertFalse(lifecycle.runIfActive(context, () -> fail("Action exécutée sans activation")));
        return lifecycle.state();
    }

    private static boolean process(ModuleLifecycle lifecycle, ModuleLifecycle.Context context,
                                   ConfigurationStore store, Color color, AtomicInteger actions) {
        return lifecycle.runIfActive(context, () -> {
            if (store.current().filter().allows(SupportFamily.WOOL, color)) {
                actions.incrementAndGet();
            }
        });
    }

    private static <E extends Enum<E>> Set<E> randomSelection(Class<E> type, Random random) {
        var selection = EnumSet.noneOf(type);
        for (E value : type.getEnumConstants()) {
            if (random.nextBoolean()) {
                selection.add(value);
            }
        }
        return selection;
    }
}
