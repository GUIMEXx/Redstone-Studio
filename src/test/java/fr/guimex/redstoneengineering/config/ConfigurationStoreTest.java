package fr.guimex.redstoneengineering.config;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static fr.guimex.redstoneengineering.config.AutoDustFilter.Color.BLUE;
import static fr.guimex.redstoneengineering.config.AutoDustFilter.Color.RED;
import static fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily.CLEAR_GLASS;
import static fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily.STAINED_GLASS;
import static fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily.WOOL;
import static fr.guimex.redstoneengineering.config.ConfigurationStore.LoadStatus.*;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static org.junit.jupiter.api.Assertions.*;

class ConfigurationStoreTest {
    private static final AutoDustFilter BLUE_WOOL = new AutoDustFilter(Set.of(WOOL), Set.of(BLUE));
    private static final AutoDustFilter RED_GLASS = new AutoDustFilter(Set.of(STAINED_GLASS), Set.of(RED));
    private static final String BLUE_JSON = """
            {"schemaVersion":1,"autodust":{"supportFamilies":["wool"],"colors":["blue"]}}
            """;

    @TempDir
    Path temporaryDirectory;

    private Path file;
    private Path backup;

    @Test
    void retriesTemporaryLocksOnBothFiles() throws IOException {
        new ConfigurationStore(file).save(BLUE_WOOL);
        var refused = new java.util.HashSet<Path>();
        var store = new ConfigurationStore(file, (source, target) -> {
            if (refused.add(target)) throw new AccessDeniedException(target.toString());
            Files.move(source, target, ATOMIC_MOVE);
        });
        store.save(RED_GLASS);
        assertEquals(Set.of(file, backup), refused);
        assertEquals(BLUE_WOOL, new ConfigurationStore(backup).current().filter());
        assertEquals(RED_GLASS, new ConfigurationStore(file).current().filter());
    }

    @Test
    void neverReplacesAnExternalEditAfterRefusal() {
        var store = new ConfigurationStore(file, (_, target) -> {
            Files.writeString(target, BLUE_JSON);
            throw new AccessDeniedException(target.toString());
        });
        var error = assertThrows(IOException.class, () -> store.save(RED_GLASS));
        assertTrue(error.getMessage().contains("a changé"));
        assertEquals(BLUE_WOOL, store.reload().filter());
    }

    @Test
    void permanentDenialIsReportedAndBounded() {
        var attempts = new java.util.concurrent.atomic.AtomicInteger();
        var store = new ConfigurationStore(file, (_, target) -> {
            attempts.incrementAndGet();
            throw new AccessDeniedException(target.toString());
        });
        assertThrows(AccessDeniedException.class, () -> store.save(RED_GLASS));
        assertEquals(3, attempts.get());
        assertFalse(Files.exists(file));
    }

    @BeforeEach
    void selectConfigPath() {
        file = temporaryDirectory.resolve("config").resolve("redstoneengineering.json");
        backup = file.resolveSibling("redstoneengineering.json.bak");
    }

    @Test
    void missingDirectoryUsesDefaultsUntilFirstSave() throws IOException {
        var store = new ConfigurationStore(file);

        assertEquals(MISSING, store.current().primaryStatus());
        assertEquals(MISSING, store.current().backupStatus());
        assertEquals(AutoDustFilter.defaults(), store.current().filter());
        assertFalse(Files.exists(file.getParent()));

        store.save(AutoDustFilter.defaults());

        assertEquals(LOADED, store.current().primaryStatus());
        assertEquals(AutoDustFilter.defaults(), new ConfigurationStore(file).current().filter());
        assertFalse(Files.exists(backup));
    }

    @Test
    void successiveSavesAndResetSurviveReloadAndPreserveLastValidVersion() throws IOException {
        var store = new ConfigurationStore(file);
        store.save(BLUE_WOOL);
        byte[] first = Files.readAllBytes(file);
        store.save(RED_GLASS);
        byte[] second = Files.readAllBytes(file);

        assertArrayEquals(first, Files.readAllBytes(backup));
        var restarted = new ConfigurationStore(file);
        assertEquals(RED_GLASS, restarted.current().filter());
        assertTrue(restarted.restoreDefaults().isEmpty());
        assertEquals(AutoDustFilter.defaults(), restarted.current().filter());
        assertEquals(AutoDustFilter.defaults(), new ConfigurationStore(file).current().filter());
        assertArrayEquals(second, Files.readAllBytes(backup));
    }

    @Test
    void jsonContainsOnlyVersionAndFilterWithStableOrder() throws IOException {
        var store = new ConfigurationStore(file);
        store.save(new AutoDustFilter(Set.of(CLEAR_GLASS, WOOL), Set.of(BLUE, RED)));

        var json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertEquals(Set.of("schemaVersion", "autodust"), json.keySet());
        assertEquals(1, json.get("schemaVersion").getAsInt());
        var filter = json.getAsJsonObject("autodust");
        assertEquals(Set.of("supportFamilies", "colors"), filter.keySet());
        assertEquals("[\"wool\",\"clear_glass\"]", filter.getAsJsonArray("supportFamilies").toString());
        assertEquals("[\"blue\",\"red\"]", filter.getAsJsonArray("colors").toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"schemaVersion\":1}", "{\"autodust\":{},\"schemaVersion\":1}"})
    void omittedOptionalPropertiesUseDefaults(String json) throws IOException {
        writePrimary(json);
        var loaded = new ConfigurationStore(file).current();

        assertEquals(LOADED, loaded.primaryStatus());
        assertEquals(AutoDustFilter.defaults(), loaded.filter());
    }

    @Test
    void missingListsDefaultIndependentlyAndEmptyListsStayEmpty() throws IOException {
        writePrimary("{\"schemaVersion\":1,\"autodust\":{\"colors\":[]}}");
        var store = new ConfigurationStore(file);
        assertEquals(AutoDustFilter.defaults().supportFamilies(), store.current().filter().supportFamilies());
        assertTrue(store.current().filter().colors().isEmpty());
        assertTrue(store.current().filter().allows(CLEAR_GLASS, null));
        store.save(store.current().filter());
        assertTrue(new ConfigurationStore(file).current().filter().colors().isEmpty());

        writePrimary("{\"schemaVersion\":1,\"autodust\":{\"supportFamilies\":[]}}");
        var reloaded = store.reload().filter();
        assertTrue(reloaded.supportFamilies().isEmpty());
        assertEquals(AutoDustFilter.defaults().colors(), reloaded.colors());
        assertFalse(reloaded.allows(CLEAR_GLASS, null));
        store.save(reloaded);
        assertTrue(new ConfigurationStore(file).current().filter().supportFamilies().isEmpty());
    }

    @Test
    void repeatedArrayValuesAreDeduplicatedAndOriginalBytesAreBackedUp() throws IOException {
        writePrimary("""
                {"schemaVersion":1,"autodust":{"supportFamilies":["wool","wool"],"colors":["blue","blue"]}}
                """);
        byte[] original = Files.readAllBytes(file);
        var store = new ConfigurationStore(file);
        assertEquals(BLUE_WOOL, store.current().filter());

        store.save(store.current().filter());

        assertArrayEquals(original, Files.readAllBytes(backup));
        assertFalse(Files.readString(file).contains("\"blue\","));
        assertFalse(Files.readString(file).contains("\"wool\","));
        assertEquals(BLUE_WOOL, new ConfigurationStore(file).current().filter());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "  \n", "{", "[]", "null", "{}",
            "{\"schemaVersion\":null}", "{\"schemaVersion\":\"1\"}", "{\"schemaVersion\":1.0}",
            "{\"schemaVersion\":1e0}", "{\"schemaVersion\":1,\"schemaVersion\":1}",
            "{schemaVersion:1}", "{\"schemaVersion\":1,}", "{\"schemaVersion\":1} {}",
            "{\"schemaVersion\":1/*comment*/}", "{\"schemaVersion\":1,\"extra\":false}",
            "{\"schemaVersion\":1,\"autodust\":null}", "{\"schemaVersion\":1,\"autodust\":[]}",
            "{\"schemaVersion\":1,\"autodust\":{},\"autodust\":{}}",
            "{\"schemaVersion\":1,\"autodust\":{\"colors\":null}}",
            "{\"schemaVersion\":1,\"autodust\":{\"colors\":false}}",
            "{\"schemaVersion\":1,\"autodust\":{\"supportFamilies\":\"wool\"}}",
            "{\"schemaVersion\":1,\"autodust\":{\"colors\":[null]}}",
            "{\"schemaVersion\":1,\"autodust\":{\"colors\":[12]}}",
            "{\"schemaVersion\":1,\"autodust\":{\"colors\":[\"Blue\"]}}",
            "{\"schemaVersion\":1,\"autodust\":{\"supportFamilies\":[\"concrete_powder\"]}}",
            "{\"schemaVersion\":1,\"autodust\":{\"colors\":[],\"colors\":[]}}",
            "{\"schemaVersion\":1,\"autodust\":{\"supportFamilies\":[],\"supportFamilies\":[]}}",
            "{\"schemaVersion\":1,\"autodust\":{\"colors\":[\"blue\"],\"active\":true}}"
    })
    void invalidDocumentsAreKeptAndOrdinarySaveIsRefused(String json) throws IOException {
        writePrimary(json);
        var store = new ConfigurationStore(file);
        assertEquals(INVALID, store.current().primaryStatus());
        assertEquals(MISSING, store.current().backupStatus());
        assertEquals(AutoDustFilter.defaults(), store.current().filter());

        assertThrows(IOException.class, () -> store.save(RED_GLASS));

        assertEquals(json, Files.readString(file));
        assertFalse(Files.exists(backup));
    }

    @Test
    void malformedUtf8IsInvalidAndCanBeArchivedByteForByte() throws IOException {
        Files.createDirectories(file.getParent());
        byte[] malformed = {(byte) 0xC3, 0x28};
        Files.write(file, malformed);
        var store = new ConfigurationStore(file);
        assertEquals(INVALID, store.current().primaryStatus());

        Path archive = store.restoreDefaults().orElseThrow();

        assertFalse(archive.isAbsolute());
        assertArrayEquals(malformed, Files.readAllBytes(file.resolveSibling(archive)));
        assertEquals(AutoDustFilter.defaults(), new ConfigurationStore(file).current().filter());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"schemaVersion\":0}", "{\"schemaVersion\":2}",
            "{\"autodust\":{\"differentFormat\":23},\"schemaVersion\":2}",
            "{\"schemaVersion\":99999999999999999999999999999999}"
    })
    void unsupportedVersionsStayReadOnlyEvenWithAValidBackup(String json) throws IOException {
        writePrimary(json);
        Files.writeString(backup, BLUE_JSON);
        var store = new ConfigurationStore(file);

        assertEquals(UNSUPPORTED_VERSION, store.current().primaryStatus());
        assertTrue(store.current().readOnly());
        assertFalse(store.current().recoveredFromBackup());
        assertEquals(AutoDustFilter.defaults(), store.current().filter());
        assertThrows(IOException.class, store::restoreDefaults);
        assertThrows(IOException.class, store::restoreBackup);
        assertThrows(IOException.class, () -> store.save(RED_GLASS));

        assertEquals(json, Files.readString(file));
        assertEquals(BLUE_JSON, Files.readString(backup));
    }

    @Test
    void byteLimitAcceptsBoundaryAndProtectsOversizedFiles() throws IOException {
        String boundary = BLUE_JSON + " ".repeat(16_384 - BLUE_JSON.length());
        writePrimary(boundary);
        var store = new ConfigurationStore(file);
        assertEquals(BLUE_WOOL, store.current().filter());

        writePrimary(boundary + " ");
        assertEquals(TOO_LARGE, store.reload().primaryStatus());
        assertTrue(store.current().readOnly());
        assertThrows(IOException.class, store::restoreDefaults);
        assertEquals(boundary + " ", Files.readString(file));
    }

    @Test
    void inaccessiblePrimaryRemainsReadOnly() throws IOException {
        Files.createDirectories(file);
        Path marker = Files.writeString(file.resolve("marker"), "preserve");
        Files.writeString(backup, BLUE_JSON);
        var store = new ConfigurationStore(file);

        assertEquals(UNREADABLE, store.current().primaryStatus());
        assertTrue(store.current().readOnly());
        assertFalse(store.current().recoveredFromBackup());
        assertThrows(IOException.class, store::restoreDefaults);
        assertThrows(IOException.class, () -> store.save(RED_GLASS));
        assertEquals("preserve", Files.readString(marker));
        assertEquals(BLUE_JSON, Files.readString(backup));
    }

    @Test
    void missingPrimaryOffersValidBackupWithoutCreatingAFile() throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(backup, BLUE_JSON);
        var store = new ConfigurationStore(file);

        assertEquals(MISSING, store.current().primaryStatus());
        assertTrue(store.current().recoveredFromBackup());
        assertEquals(BLUE_WOOL, store.current().filter());
        assertFalse(Files.exists(file));

        assertTrue(store.restoreBackup().isEmpty());
        assertEquals(BLUE_WOOL, new ConfigurationStore(file).current().filter());
        assertEquals(BLUE_JSON, Files.readString(backup));
    }

    @Test
    void corruptPrimaryLoadsBackupAndExplicitRestoreArchivesTheOriginal() throws IOException {
        String corrupt = "{\"schemaVersion\":1,\"autodust\":{\"colors\":[]";
        writePrimary(corrupt);
        Files.writeString(backup, BLUE_JSON);
        var store = new ConfigurationStore(file);

        assertEquals(INVALID, store.current().primaryStatus());
        assertTrue(store.current().recoveredFromBackup());
        assertEquals(BLUE_WOOL, store.current().filter());
        assertEquals(corrupt, Files.readString(file));

        Path archive = store.restoreBackup().orElseThrow();

        assertTrue(archive.toString().startsWith("redstoneengineering.json.corrupt-"));
        assertEquals(corrupt, Files.readString(file.resolveSibling(archive)));
        assertEquals(BLUE_JSON, Files.readString(backup));
        assertEquals(BLUE_WOOL, new ConfigurationStore(file).current().filter());
    }

    @Test
    void resetFromRecoveryKeepsValidBackup() throws IOException {
        writePrimary("{");
        Files.writeString(backup, BLUE_JSON);
        var store = new ConfigurationStore(file);

        Path archive = store.restoreDefaults().orElseThrow();

        assertEquals("{", Files.readString(file.resolveSibling(archive)));
        assertEquals(BLUE_JSON, Files.readString(backup));
        assertEquals(AutoDustFilter.defaults(), new ConfigurationStore(file).current().filter());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"schemaVersion\":2}", "{\"schemaVersion\":1,\"autodust\":null}"})
    void invalidOrUnknownBackupIsPreservedAndDoesNotSupplyPreferences(String backupJson) throws IOException {
        writePrimary("{");
        Files.writeString(backup, backupJson);
        var store = new ConfigurationStore(file);
        assertFalse(store.current().recoveredFromBackup());
        assertEquals(AutoDustFilter.defaults(), store.current().filter());
        assertThrows(IOException.class, store::restoreBackup);

        store.restoreDefaults();
        assertThrows(IOException.class, () -> store.save(RED_GLASS));
        assertEquals(backupJson, Files.readString(backup));
        assertEquals(AutoDustFilter.defaults(), new ConfigurationStore(file).current().filter());
        assertNoTemporaryFiles();
    }

    @Test
    void changedRecoveryBackupRefusesRestoration() throws IOException {
        writePrimary("{");
        Files.writeString(backup, BLUE_JSON);
        var store = new ConfigurationStore(file);
        Files.writeString(backup, BLUE_JSON.replace("blue", "pink"));

        assertThrows(IOException.class, store::restoreBackup);

        assertEquals("{", Files.readString(file));
        assertEquals(BLUE_WOOL, store.current().filter());
        try (var files = Files.list(file.getParent())) {
            assertEquals(Set.of(file, backup), Set.copyOf(files.toList()));
        }
    }

    @Test
    void abandonedTemporaryIsIgnoredAndAnExternallyCreatedConfigurationIsProtected() throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file.resolveSibling("redstoneengineering.json-abandoned.tmp"), BLUE_JSON);
        var store = new ConfigurationStore(file);
        assertEquals(MISSING, store.current().primaryStatus());
        assertEquals(AutoDustFilter.defaults(), store.current().filter());

        writePrimary(BLUE_JSON);
        assertThrows(IOException.class, () -> store.save(RED_GLASS));

        assertEquals(BLUE_JSON, Files.readString(file));
        assertEquals(MISSING, store.current().primaryStatus());
        assertFalse(Files.exists(backup));
    }

    @Test
    void byteComparisonDetectsExternalEditEvenWithSameSizeAndTimestamp() throws IOException {
        writePrimary(BLUE_JSON);
        var store = new ConfigurationStore(file);
        var timestamp = Files.getLastModifiedTime(file);
        String edited = BLUE_JSON.replace("blue", "pink");
        writePrimary(edited);
        Files.setLastModifiedTime(file, timestamp);

        assertEquals(BLUE_WOOL, store.current().filter());
        assertThrows(IOException.class, () -> store.save(RED_GLASS));
        assertEquals(edited, Files.readString(file));
        assertFalse(Files.exists(backup));
        assertEquals(Set.of(AutoDustFilter.Color.PINK), store.reload().filter().colors());
        store.save(RED_GLASS);
        assertEquals(RED_GLASS, new ConfigurationStore(file).current().filter());
    }

    @Test
    void detectsExternalEditBetweenBackupAndFinalMove() throws IOException {
        writePrimary(BLUE_JSON);
        String external = "{\"schemaVersion\":2}";
        var store = new ConfigurationStore(file, (source, target) -> {
            Files.move(source, target, ATOMIC_MOVE);
            if (target.equals(backup)) {
                Files.writeString(file, external);
            }
        });

        assertThrows(IOException.class, () -> store.save(RED_GLASS));

        assertEquals(external, Files.readString(file));
        assertEquals(BLUE_JSON, Files.readString(backup));
        assertEquals(BLUE_WOOL, store.current().filter());
        assertNoTemporaryFiles();
    }

    @Test
    void failedAtomicMovePreservesPrimaryAndInMemoryFilterWithoutFallback() throws IOException {
        writePrimary(BLUE_JSON);
        var store = new ConfigurationStore(file, (source, target) -> {
            if (target.equals(file)) {
                throw new AtomicMoveNotSupportedException(source.toString(), target.toString(), "test");
            }
            Files.move(source, target, ATOMIC_MOVE);
        });

        assertThrows(AtomicMoveNotSupportedException.class, () -> store.save(RED_GLASS));

        assertEquals(BLUE_JSON, Files.readString(file));
        assertEquals(BLUE_JSON, Files.readString(backup));
        assertEquals(BLUE_WOOL, store.current().filter());
        assertNoTemporaryFiles();
    }

    @Test
    void inaccessibleBackupBlocksSaveBeforeReplacingPrimary() throws IOException {
        writePrimary(BLUE_JSON);
        Files.createDirectory(backup);
        var store = new ConfigurationStore(file);

        assertThrows(IOException.class, () -> store.save(RED_GLASS));

        assertEquals(BLUE_JSON, Files.readString(file));
        assertTrue(Files.isDirectory(backup));
        assertEquals(BLUE_WOOL, store.current().filter());
        assertNoTemporaryFiles();
    }

    @Test
    void failedRecoveryInstallKeepsCorruptOriginalAndBackup() throws IOException {
        writePrimary("{");
        Files.writeString(backup, BLUE_JSON);
        var store = new ConfigurationStore(file, (_, _) -> {
            throw new IOException("Refus de déplacement simulé");
        });

        assertThrows(IOException.class, store::restoreDefaults);

        assertEquals("{", Files.readString(file));
        assertEquals(BLUE_JSON, Files.readString(backup));
        assertEquals(BLUE_WOOL, store.current().filter());
        assertTrue(store.current().recoveredFromBackup());
        assertNoTemporaryFiles();
    }

    @Test
    void instancesWithDifferentPathsStayIndependent() throws IOException {
        Path other = temporaryDirectory.resolve("other").resolve(file.getFileName());
        var first = new ConfigurationStore(file);
        var second = new ConfigurationStore(other);

        first.save(BLUE_WOOL);
        second.save(RED_GLASS);
        first.restoreDefaults();

        assertEquals(AutoDustFilter.defaults(), new ConfigurationStore(file).current().filter());
        assertEquals(RED_GLASS, second.current().filter());
        assertEquals(RED_GLASS, new ConfigurationStore(other).current().filter());
    }

    private void writePrimary(String json) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, json);
    }

    private void assertNoTemporaryFiles() throws IOException {
        try (var files = Files.list(file.getParent())) {
            assertFalse(files.anyMatch(path -> path.getFileName().toString().endsWith(".tmp")));
        }
    }
}
