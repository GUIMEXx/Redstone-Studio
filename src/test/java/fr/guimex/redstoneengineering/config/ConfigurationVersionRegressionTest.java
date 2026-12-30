package fr.guimex.redstoneengineering.config;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static fr.guimex.redstoneengineering.config.ConfigurationStore.LoadStatus.INVALID;
import static org.junit.jupiter.api.Assertions.*;

final class ConfigurationVersionRegressionTest {
    @TempDir
    Path temporary;

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"schemaVersion\":2,\"autodust\":",
            "{\"schemaVersion\":2} {}",
            "{\"schemaVersion\":2,\"schemaVersion\":1}",
            "{\"schemaVersion\":1,\"schemaVersion\":2}"
    })
    void malformedDocumentWithUnknownVersionStillOffersRecovery(String malformed) throws IOException {
        Path file = temporary.resolve("redstoneengineering.json");
        Path backup = temporary.resolve("redstoneengineering.json.bak");
        String valid = "{\"schemaVersion\":1,\"autodust\":{\"colors\":[\"blue\"]}}";
        Files.writeString(file, malformed);
        Files.writeString(backup, valid);
        var store = new ConfigurationStore(file);

        assertEquals(INVALID, store.current().primaryStatus());
        assertTrue(store.current().recoveredFromBackup());
        assertFalse(store.current().readOnly());
        assertEquals(malformed, Files.readString(file));

        Path archive = store.restoreBackup().orElseThrow();
        assertEquals(malformed, Files.readString(file.resolveSibling(archive)));
        assertEquals(valid, Files.readString(backup));
        assertEquals(store.current().filter(), new ConfigurationStore(file).current().filter());
    }
}
