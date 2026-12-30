package fr.guimex.redstoneengineering.client.autodust;

import fr.guimex.redstoneengineering.config.AutoDustFilter;
import fr.guimex.redstoneengineering.config.AutoDustFilter.Color;
import fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily;
import fr.guimex.redstoneengineering.config.ConfigurationStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FilterEditorTest {
    @TempDir
    Path directory;

    @Test
    void showsExactlyTheSupportsAllowedByTheFilter() {
        var editor = new FilterEditor(new ConfigurationStore(directory.resolve("autodust.json")));
        assertEquals(49, editor.supports().size());
        assertEquals(49, Set.copyOf(editor.supports()).size());
        assertTrue(editor.supports().stream().allMatch(support -> editor.filter().allows(support.family(), support.color())));

        editor.setColors(Set.of(Color.BLUE));
        assertEquals(4, editor.supports().size());
        editor.setColors(Set.of());
        assertEquals(Set.of(new FilterEditor.Support(SupportFamily.CLEAR_GLASS, null)), Set.copyOf(editor.supports()));
        editor.toggle(SupportFamily.CLEAR_GLASS);
        assertTrue(editor.supports().isEmpty());
        editor.undo();
        assertEquals(1, editor.supports().size());
        editor.reset();
        assertEquals(AutoDustFilter.defaults(), editor.filter());
        editor.undo();
        assertEquals(1, editor.supports().size());
    }

    @Test
    void dragPaintsEachVisitedColorOnceAndUndoRestoresTheWholeGesture() {
        var editor = new FilterEditor(new ConfigurationStore(directory.resolve("autodust.json")));
        editor.setColors(Set.of(Color.BLUE));
        editor.startPaint(Color.WHITE);
        editor.paint(Color.BLUE);
        editor.paint(Color.BLACK);
        editor.paint(Color.WHITE);
        editor.endPaint();
        editor.paint(Color.RED);
        assertEquals(Set.of(Color.WHITE, Color.BLUE, Color.BLACK), editor.filter().colors());
        editor.undo();
        assertEquals(Set.of(Color.BLUE), editor.filter().colors());
        assertFalse(editor.canUndo());

        editor.invertColors();
        editor.startPaint(Color.WHITE);
        editor.paint(Color.BLACK);
        editor.paint(Color.WHITE);
        editor.endPaint();
        assertFalse(editor.filter().colors().contains(Color.WHITE));
        assertFalse(editor.filter().colors().contains(Color.BLACK));
        assertEquals(13, editor.filter().colors().size());
    }

    @Test
    void editsAreWrittenOnlyWhenDirtyAndLoadedByTheNextStore() throws IOException {
        Path file = directory.resolve("autodust.json");
        var editor = new FilterEditor(new ConfigurationStore(file));
        editor.save();
        assertFalse(Files.exists(file));
        editor.setColors(Set.of(Color.ORANGE));
        assertFalse(Files.exists(file));
        editor.save();
        assertEquals(editor.filter(), new ConfigurationStore(file).current().filter());
        assertFalse(editor.canUndo());
        editor.save();
        assertFalse(Files.exists(directory.resolve("autodust.json.bak")));
    }

    @Test
    void rejectedNullPaintKeepsTheUndoHistoryAndDoesNotStartAGesture() {
        var editor = new FilterEditor(new ConfigurationStore(directory.resolve("autodust.json")));
        editor.setColors(Set.of(Color.BLUE));

        // Cet appel viole volontairement le contrat pour vérifier le rejet à l'exécution.
        @SuppressWarnings("null")
        Executable invalidPaint = () -> editor.startPaint(null);
        assertThrows(NullPointerException.class, invalidPaint);
        assertFalse(editor.paint(Color.WHITE));
        assertEquals(Set.of(Color.BLUE), editor.filter().colors());
        editor.undo();
        assertEquals(AutoDustFilter.defaults(), editor.filter());
    }

    @Test
    void unsupportedAndDamagedConfigurationsRemainIntact() throws IOException {
        Path file = directory.resolve("autodust.json");
        for (String original : new String[] {"{\"schemaVersion\":99}", "{\"schemaVersion\":"}) {
            Files.writeString(file, original);
            var editor = new FilterEditor(new ConfigurationStore(file));
            assertFalse(editor.canEdit());
            editor.toggle(SupportFamily.WOOL);
            editor.startPaint(Color.WHITE);
            editor.invertColors();
            editor.reset();
            assertEquals(AutoDustFilter.defaults(), editor.filter());
            editor.save();
            assertEquals(original, Files.readString(file));
            assertFalse(Files.exists(directory.resolve("autodust.json.bak")));
        }
    }

    @Test
    void conflictedSaveKeepsTheDraftUntilExplicitDiscard() throws IOException {
        Path file = directory.resolve("autodust.json");
        var store = new ConfigurationStore(file);
        var editor = new FilterEditor(store);
        editor.setColors(Set.of(Color.RED));
        var external = new AutoDustFilter(Set.of(SupportFamily.WOOL), Set.of(Color.BLUE));
        new ConfigurationStore(file).save(external);

        assertThrows(IOException.class, editor::save);
        assertEquals(Set.of(Color.RED), editor.filter().colors());
        assertEquals(external, new ConfigurationStore(file).current().filter());
        editor.discard();
        assertEquals(external, editor.filter());
        assertFalse(editor.canUndo());
    }

}
