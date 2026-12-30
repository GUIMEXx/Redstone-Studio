package fr.guimex.redstoneengineering.workbench;

import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

final class WorkbenchTest {
    @TempDir Path temp;

    @Test void refusesUnknownVersionAndExternalChanges() throws IOException {
        var path = temp.resolve("book.json");
        var book = new Notebook(path);
        assertTrue(book.put("pins", "CPU"));
        String unknown = "{\"schema\":2,\"values\":{}}";
        Files.writeString(path, unknown);
        assertFalse(book.put("pins", "BUILD"));
        assertTrue(new Notebook(path).readOnly());
        assertEquals(unknown, Files.readString(path));
        assertEquals("CPU", book.get("pins", ""));
    }

    @Test void keepsLastGoodCopyAndBoundsExports() throws IOException {
        var path = temp.resolve("book.json");
        var book = new Notebook(path);
        assertFalse(book.put("../file", "FAIL"));
        assertFalse(book.put("data", "x".repeat(65537)));
        assertTrue(book.put("pins", "CPU"));
        assertTrue(book.put("pins", "ROUTE\nBUILD"));
        assertEquals("CPU", new Notebook(temp.resolve("book.json.bak")).get("pins", ""));
        assertEquals(2, new Notebook(path).list("pins").size());
        Path report = book.export("../outside");
        assertEquals(temp.resolve("redstoneengineering-exports"), report.getParent());
        assertEquals("../outside", Files.readString(report));
    }

    @Test void refusesInvalidPrerequisitesAndCycles() {
        var p = Project.load("ALU", "");
        assertThrows(IllegalArgumentException.class, () -> p.add("Somme", 1));
        p.add("Somme", 0);
        p.add("ALU", 1);
        assertFalse(p.toggle(1));
        assertTrue(p.toggle(0));
        assertTrue(p.toggle(1));
        assertFalse(p.toggle(0));
        assertEquals(p, Project.load("ALU", p.encode()));
    }

    @Test void comparesOnlyCapturedPoints() {
        var p = Project.load("CPU", "");
        p.blocks().put("A", "stone");
        p.snapshot();
        p.blocks().put("B", "wire");
        p.blocks().put("A", "wool");
        var saved = Project.load("CPU", p.encode());
        assertEquals(2, saved.compare(saved.versions().getFirst()).size());
        assertTrue(saved.markdown().contains("A · stone"));
        assertTrue(saved.compare(saved.versions().getFirst()).getLast().contains("?"));
    }

    @Test void refusesToCompareGapsOrDifferentConditions() {
        var a = new Frame(1, 100, false, 0);
        var b = new Frame(2, 200, false, 15);
        var c = new Frame(2, 200, false, 0);
        var d = new Frame(3, 300, false, 0);
        var record = new Recording("CLK", java.util.List.<Frame>of(a, b));
        assertEquals(-1, record.firstDifference(Recording.read(record.encode())));
        assertEquals(1, record.firstDifference(new Recording("CLK", java.util.List.<Frame>of(a, c))));
        assertThrows(IllegalArgumentException.class, () -> record.firstDifference(new Recording("CLK", java.util.List.<Frame>of(a, d))));
        assertThrows(IllegalArgumentException.class, () -> record.firstDifference(new Recording("D", java.util.List.<Frame>of(a, b))));
    }

    @Test void restoresIndependentRights() {
        try {
            Permissions.toggle(Right.PLACE);
            Permissions.toggle(Right.BULK);
            Permissions.toggle(Right.ADMIN);
            assertFalse(Permissions.allowed(Right.ADMIN));
            assertTrue(Permissions.allowed(Right.BULK));
            assertFalse(Permissions.allowed(Right.PLACE));
            assertTrue(Permissions.allowed(Right.MEASURE));
            assertFalse(Permissions.allowed(Right.TIME));
        } finally { Permissions.reset(); }
        assertFalse(Permissions.allowed(Right.BULK));
        assertTrue(Permissions.allowed(Right.PLACE));
    }

    @Test void validatesBundledExercisesAndRoundTrip() throws IOException {
        for (String lang : new String[]{"fr","en"}) {
            Course c = Course.parse(Files.readString(Path.of("src/client/resources/assets/redstoneengineering/courses", lang + ".json")));
            assertEquals(16, c.lessons().size());
            assertEquals(c, Course.parse(c.encode()));
            assertTrue(c.lessons().getFirst().accepts(" 6 "));
            assertFalse(c.lessons().getFirst().accepts("3"));
            assertThrows(RuntimeException.class, () -> Course.parse(c.encode().replace("\"schema\":1", "\"schema\":4")));
        }
        assertThrows(RuntimeException.class, () -> Course.parse("null"));
        assertThrows(RuntimeException.class, () -> Course.parse("{\"schema\":1,\"lessons\":[{}]}"));
    }
}
