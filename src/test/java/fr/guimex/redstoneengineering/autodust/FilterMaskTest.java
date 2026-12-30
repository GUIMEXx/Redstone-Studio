package fr.guimex.redstoneengineering.autodust;

import fr.guimex.redstoneengineering.config.AutoDustFilter;
import fr.guimex.redstoneengineering.config.AutoDustFilter.Color;
import fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FilterMaskTest {
    @Test
    void allAndNoneRemainDistinct() {
        assertEquals(0xfffff, FilterMask.encode(AutoDustFilter.defaults()));
        assertEquals(new AutoDustFilter(Set.of(), Set.of()), FilterMask.decode(0));
        assertEquals(AutoDustFilter.defaults(), FilterMask.decode(0xfffff));
    }

    @Test
    void everyFamilyAndColorRoundTrips() {
        for (var family : SupportFamily.values()) {
            for (var color : Color.values()) {
                var filter = new AutoDustFilter(Set.of(family), Set.of(color));
                assertEquals(filter, FilterMask.decode(FilterMask.encode(filter)));
            }
        }
        assertEquals(4, FilterMask.encode(new AutoDustFilter(Set.of(SupportFamily.CLEAR_GLASS), Set.of())));
    }

    @Test
    void unknownBitsCannotExpandTheFilter() {
        assertThrows(IllegalArgumentException.class, () -> FilterMask.decode(1 << 20));
        assertThrows(IllegalArgumentException.class, () -> FilterMask.decode(-1));
    }
}
