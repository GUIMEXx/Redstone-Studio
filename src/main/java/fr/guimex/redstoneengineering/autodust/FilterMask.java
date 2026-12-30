package fr.guimex.redstoneengineering.autodust;

import fr.guimex.redstoneengineering.config.AutoDustFilter;
import fr.guimex.redstoneengineering.config.AutoDustFilter.Color;
import fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily;
import org.jspecify.annotations.NonNull;

import java.util.EnumSet;

/** Protocole v1 : quatre bits de familles puis seize teintes dans l'ordre des énumérations. */
final class FilterMask {
    private FilterMask() {}

    static int encode(AutoDustFilter filter) {
        int bits = 0;
        for (SupportFamily family : filter.supportFamilies()) {
            bits |= 1 << family.ordinal();
        }
        for (Color color : filter.colors()) {
            bits |= 1 << (4 + color.ordinal());
        }
        return bits;
    }

    static boolean valid(int bits) {
        return (bits >>> 20) == 0;
    }

    static @NonNull AutoDustFilter decode(int bits) {
        if (!valid(bits)) {
            throw new IllegalArgumentException("Unknown AutoDust filter bits");
        }
        var families = EnumSet.allOf(SupportFamily.class);
        families.removeIf(family -> (bits & (1 << family.ordinal())) == 0);
        var colors = EnumSet.allOf(Color.class);
        colors.removeIf(color -> (bits & (1 << (4 + color.ordinal()))) == 0);
        return new AutoDustFilter(families, colors);
    }
}
