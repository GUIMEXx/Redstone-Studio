package fr.guimex.redstoneengineering.client.workbench;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class ShortcutProfileTest {
    private static final String MENU = "key.keyboard.f7", PROBE = "key.keyboard.j";

    private static ShortcutProfile fixture() {
        var map = new LinkedHashMap<String,String>();
        for (String id : ShortcutProfile.IDS) map.put(id, ShortcutProfile.NONE);
        return new ShortcutProfile(map).replace("workbench", MENU).replace("scope", PROBE);
    }

    @Test void roundTripUsesOnlyOurTenKeys() {
        var profile = fixture().replace("zoom","key.mouse.5");
        assertEquals(10, profile.values().size());
        assertEquals(profile,ShortcutProfile.parse(profile.encode()));
        assertEquals(profile.encode(),ShortcutProfile.parse("  " + profile.encode()).encode());
        assertThrows(UnsupportedOperationException.class, () -> profile.values().clear());
    }

    @Test void rejectMalformedOrForeignKeys() {
        String text = fixture().encode();
        for (String broken : List.of(text + "|scope=x", text.replace("scope=", "action="),
                text.replace("scope=", "sprint="), text.replace("KEYS-1", "KEYS-2"),
                text.replace(PROBE, "key.keyboard.j\nfoo"), text.replace(PROBE,"key.keyboard."),
                text.replace(PROBE,"key.mouse.999"), text.replace("|scope="+PROBE, ""),
                text.replace(PROBE,"key.keyboard.1000"), " ".repeat(ShortcutProfile.LIMIT) + text))
            assertThrows(IllegalArgumentException.class, () -> ShortcutProfile.parse(broken));
    }

    @Test void detectRegisteredConflictsButAllowSeveralUnassignedActions() {
        var base = fixture();
        assertTrue(base.conflicts(Set.of()).isEmpty());
        assertEquals(List.of("scope"),base.conflicts(Set.of(PROBE)));
        assertEquals(List.of("scope"),base.replace("scope",MENU).conflicts(Set.of()));
        assertEquals(List.of("workbench"),base.replace("workbench", ShortcutProfile.NONE).conflicts(Set.of()));
        assertEquals(PROBE, base.values().get("scope"));
    }

    @Test void suggestionsNeverOverwriteAnExistingBinding() {
        var taken = new HashSet<>(fixture().values().values());
        taken.add("key.keyboard.f6");
        int count = 0;
        while (count < 40) {
            String free = ShortcutProfile.suggest(Set.copyOf(taken));
            if (free.equals(ShortcutProfile.NONE)) break;
            assertTrue(taken.add(free));
            count++;
        }
        assertTrue(count > 0 && count < 40);
    }
}
