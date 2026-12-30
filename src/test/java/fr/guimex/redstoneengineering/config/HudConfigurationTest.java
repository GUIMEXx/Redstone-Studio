package fr.guimex.redstoneengineering.config;

import fr.guimex.redstoneengineering.config.HudPreferences.Anchor;
import fr.guimex.redstoneengineering.config.HudPreferences.Format;
import fr.guimex.redstoneengineering.config.HudPreferences.Information;
import fr.guimex.redstoneengineering.config.HudPreferences.Position;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class HudConfigurationTest {
    private static final String OLD_CONFIG =
            "{\"schemaVersion\":1,\"autodust\":{\"supportFamilies\":[\"wool\"],\"colors\":[\"blue\"]}}";
    private static final HudPreferences CUSTOM = new HudPreferences(Format.DETAILED, false, 125, 85,
            new Position(Anchor.BOTTOM_LEFT, 400, 850), Set.of(Information.MATERIALS, Information.KEY), false);

    @TempDir
    Path directory;

    @Test
    void legacyFileAndAnUnchangedDraftAreNeverRewritten() throws IOException {
        Path file = write(OLD_CONFIG);
        var store = new ConfigurationStore(file);
        assertEquals(ConfigurationStore.LoadStatus.LOADED, store.current().primaryStatus());
        assertEquals(HudPreferences.defaults(), store.current().hud());
        assertEquals(Set.of(AutoDustFilter.Color.BLUE), store.current().filter().colors());
        store.saveHud(store.current().hud());
        assertEquals(OLD_CONFIG, Files.readString(file));
        assertFalse(Files.exists(directory.resolve("settings.json.bak")));
    }

    @Test
    void savesAndRestoresEachPreferenceWithoutReplacingTheFilter() throws IOException {
        Path file = write(OLD_CONFIG);
        var store = new ConfigurationStore(file);
        var filter = store.current().filter();
        store.saveHud(CUSTOM);
        assertEquals(OLD_CONFIG, Files.readString(directory.resolve("settings.json.bak")));
        var restarted = new ConfigurationStore(file);
        assertEquals(CUSTOM, restarted.current().hud());
        assertEquals(filter, restarted.current().filter());
        restarted.saveHud(HudPreferences.defaults());
        assertEquals(filter, new ConfigurationStore(file).current().filter());
        assertEquals(HudPreferences.defaults(), new ConfigurationStore(file).current().hud());
    }

    @Test
    void editingOrRestoringTheFilterPreservesTheHud() throws IOException {
        Path file = write(OLD_CONFIG);
        var store = new ConfigurationStore(file);
        store.saveHud(CUSTOM);
        store.restoreDefaults();
        assertEquals(CUSTOM, new ConfigurationStore(file).current().hud());
        store.save(new AutoDustFilter(Set.of(), Set.of()));
        assertEquals(CUSTOM, new ConfigurationStore(file).current().hud());
    }

    @Test
    void partialPreferencesUseDefaultsAndClampNumbers() throws IOException {
        Path file = write("{\"schemaVersion\":1,\"hud\":{\"scale\":900,\"vertical\":-30,\"opacity\":0}}");
        var hud = new ConfigurationStore(file).current().hud();
        assertEquals(Format.COMPACT, hud.format());
        assertEquals(175, hud.scale());
        assertEquals(0, hud.position().vertical());
        assertEquals(75, hud.opacity());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"schemaVersion\":2,\"hud\":{}}", "{\"schemaVersion\":1,\"hud\":{\"enabled\":\"false\"}}",
            "{\"schemaVersion\":1,\"hud\":{\"scale\":100.0}}", "{\"schemaVersion\":1,\"hud\":{\"format\":\"huge\"}}",
            "{\"schemaVersion\":1,\"hud\":{\"opacity\":90,\"opacity\":95}}"
    })
    void invalidOrUnknownFilesStayProtected(String json) throws IOException {
        Path file = write(json);
        var store = new ConfigurationStore(file);
        assertThrows(IOException.class, () -> store.saveHud(CUSTOM));
        assertEquals(json, Files.readString(file));
    }

    private Path write(String text) throws IOException {
        return Files.writeString(directory.resolve("settings.json"), text);
    }
}
