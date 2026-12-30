package fr.guimex.redstoneengineering.workbench;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class LessonProgressTest {
    @Test void matchingTranslationsKeepArguments() throws Exception {
        var root=Path.of("src/client/resources/assets/redstoneengineering/lang");
        var fr=JsonParser.parseString(Files.readString(root.resolve("fr_fr.json"))).getAsJsonObject();
        var en=JsonParser.parseString(Files.readString(root.resolve("en_us.json"))).getAsJsonObject();
        assertEquals(fr.keySet(),en.keySet());
        var tokens=java.util.regex.Pattern.compile("%(?:[0-9]+[$])?[s%d]");
        for (String key:fr.keySet()) {
            String left=fr.get(key).getAsString(),right=en.get(key).getAsString();
            assertFalse(left.isBlank() || right.isBlank(),key);
            assertEquals(tokens.matcher(left).results().map(r->r.group()).toList(),
                    tokens.matcher(right).results().map(r->r.group()).toList(),key);
        }
    }

    @Test void previousQuestionsAndLanguageChangesKeepProgress() throws Exception {
        var root=Path.of("src/client/resources/assets/redstoneengineering/courses");
        var fr=Course.parse(Files.readString(root.resolve("fr.json"))).lessons();
        var en=Course.parse(Files.readString(root.resolve("en.json"))).lessons();
        assertEquals(16,fr.size());
        assertEquals(fr.size(),en.size());
        for (int i=0;i<fr.size();i++) {
            assertEquals(fr.get(i).answer(),en.get(i).answer());
            assertTrue(LessonProgress.completed(i,en.get(i),LessonProgress.key(i,fr.get(i))));
            assertFalse(LessonProgress.completed(i,en.get(i),""));
        }
        assertTrue(LessonProgress.completed(0,en.getFirst(),"6Combien de ticks de jeu (GT) durent 3 ticks redstone (RT) ?"));
        assertTrue(LessonProgress.completed(0,fr.getFirst(),"6How many game ticks (GT) are in 3 redstone ticks (RT)?"));
        assertFalse(LessonProgress.completed(1,fr.get(1),"6How many game ticks (GT) are in 3 redstone ticks (RT)?"));
        assertEquals("6"+fr.getFirst().question(),LessonProgress.key(16,fr.getFirst()));
    }
}
