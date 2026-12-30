package fr.guimex.redstoneengineering.client.workbench;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ToolSearchTest {
    @Test void accentsAndPunctuation() {
        assertEquals("repeteur a b", ToolSearch.normalize(" RÉPÉTEUR · A/B "));
        assertTrue(ToolSearch.matches("Répéteur", "repeteur"));
        assertTrue(ToolSearch.matches("Demi-additionneur", ToolSearch.normalize("Addition demi")));
    }

    @Test void emptyAndUnknown() {
        assertFalse(ToolSearch.matches("Réglages", ToolSearch.normalize(" -- ")));
        assertFalse(ToolSearch.matches("Réglages", "reglages inconnu"));
    }

    @Test void wrenchGuide() {
        for (String term : new String[]{"Multiclé","MULTICLE","Multi-clé","Molette","Wrench","Mouse"})
            assertTrue(ToolSearch.wrench(ToolSearch.normalize(term)),term);
        assertFalse(ToolSearch.wrench("repeteur"));
    }
}
