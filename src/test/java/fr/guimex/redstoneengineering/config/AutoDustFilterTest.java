package fr.guimex.redstoneengineering.config;

import fr.guimex.redstoneengineering.config.AutoDustFilter.Color;
import fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static fr.guimex.redstoneengineering.config.AutoDustFilter.Color.BLUE;
import static fr.guimex.redstoneengineering.config.AutoDustFilter.Color.RED;
import static fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily.CLEAR_GLASS;
import static fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily.CONCRETE;
import static fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily.STAINED_GLASS;
import static fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily.WOOL;
import static org.junit.jupiter.api.Assertions.*;

class AutoDustFilterTest {
    @Test
    void emptySelectionRequiresAtLeastOneUsableBlock() {
        assertFalse(new AutoDustFilter(Set.of(), Set.of(BLUE)).hasSupports());
        assertFalse(new AutoDustFilter(Set.of(WOOL, CONCRETE, STAINED_GLASS), Set.of()).hasSupports());
        assertTrue(new AutoDustFilter(Set.of(CLEAR_GLASS), Set.of()).hasSupports());
        assertTrue(new AutoDustFilter(Set.of(WOOL), Set.of(BLUE)).hasSupports());
    }

    @Test
    void defaultsAllowAllFourFamiliesAndAllSixteenVanillaColors() {
        AutoDustFilter filter = AutoDustFilter.defaults();

        assertEquals(List.of("wool", "concrete", "clear_glass", "stained_glass"),
                Arrays.stream(SupportFamily.values()).map(SupportFamily::id).toList());
        assertEquals(List.of("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink",
                        "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"),
                Arrays.stream(Color.values()).map(Color::id).toList());
        assertTrue(filter.allows(CLEAR_GLASS, null));
        for (SupportFamily family : Set.of(WOOL, CONCRETE, STAINED_GLASS)) {
            for (Color color : Color.values()) {
                assertTrue(filter.allows(family, color), family + "/" + color);
            }
            assertFalse(filter.allows(family, null));
        }
        assertFalse(filter.allows(null, BLUE));
    }

    @Test
    void coloredSupportsNeedBothSelections() {
        AutoDustFilter filter = new AutoDustFilter(Set.of(WOOL, CONCRETE), Set.of(BLUE));

        assertTrue(filter.allows(WOOL, BLUE));
        assertTrue(filter.allows(CONCRETE, BLUE));
        assertFalse(filter.allows(WOOL, RED));
        assertFalse(filter.allows(STAINED_GLASS, BLUE));
        assertFalse(filter.allows(CLEAR_GLASS, null));
    }

    @Test
    void emptyColorsKeepClearGlassIfSelectedAndEmptyFamiliesExcludeEverything() {
        AutoDustFilter noColors = new AutoDustFilter(EnumSet.allOf(SupportFamily.class), Set.of());
        AutoDustFilter noFamilies = new AutoDustFilter(Set.of(), EnumSet.allOf(Color.class));

        assertTrue(noColors.allows(CLEAR_GLASS, null));
        for (SupportFamily family : Set.of(WOOL, CONCRETE, STAINED_GLASS)) {
            assertFalse(noColors.allows(family, BLUE));
        }
        for (SupportFamily family : SupportFamily.values()) {
            assertFalse(noFamilies.allows(family, BLUE));
        }
        assertFalse(noFamilies.allows(CLEAR_GLASS, null));
    }

    @Test
    void filterCopiesMutableInputsAndExposesReadOnlySets() {
        EnumSet<@NonNull SupportFamily> families = EnumSet.of(WOOL);
        EnumSet<@NonNull Color> colors = EnumSet.of(BLUE);
        AutoDustFilter filter = new AutoDustFilter(families, colors);
        families.add(CONCRETE);
        colors.clear();

        assertTrue(filter.allows(WOOL, BLUE));
        assertFalse(filter.allows(CONCRETE, BLUE));
        assertThrows(UnsupportedOperationException.class, () -> filter.colors().add(RED));
        assertThrows(UnsupportedOperationException.class, () -> filter.supportFamilies().clear());
        assertThrows(NullPointerException.class, () -> new AutoDustFilter(null, Set.of()));
        Set<@Nullable Color> invalidColors = new HashSet<>();
        invalidColors.add(null);
        // Le constructeur doit rejeter un élément nul même si l'appelant enfreint le contrat.
        @SuppressWarnings("null")
        Executable invalidFilter = () -> new AutoDustFilter(Set.of(WOOL), invalidColors);
        assertThrows(NullPointerException.class, invalidFilter);
    }
}
