package fr.guimex.redstoneengineering.config;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Préférences immuables d'AutoDust. Le code appelant fournit la famille et la teinte
 * d'un support déjà classé.
 *
 * @param supportFamilies familles admises, ensemble vide pour toutes les exclure
 * @param colors teintes admises, ensemble vide pour exclure les supports colorés
 */
public record AutoDustFilter(Set<@NonNull SupportFamily> supportFamilies, Set<@NonNull Color> colors) {
    private static final AutoDustFilter DEFAULTS = new AutoDustFilter(
            EnumSet.allOf(SupportFamily.class), EnumSet.allOf(Color.class));

    /** Valide et copie les deux ensembles. Les ensembles et leurs éléments sont obligatoires. */
    public AutoDustFilter(Set<@NonNull SupportFamily> supportFamilies, Set<@NonNull Color> colors) {
        this.supportFamilies = immutableCopy(SupportFamily.class, supportFamilies);
        this.colors = immutableCopy(Color.class, colors);
    }

    /** Renvoie le filtre initial qui admet les quatre familles et les seize teintes. */
    public static AutoDustFilter defaults() {
        return DEFAULTS;
    }

    /**
     * Indique si le filtre admet le support. La teinte est ignorée pour le verre
     * incolore. Une famille absente ou un support coloré de teinte absente est refusé.
     */
    public boolean allows(@Nullable SupportFamily family, @Nullable Color color) {
        return family != null && supportFamilies.contains(family)
                && (family == SupportFamily.CLEAR_GLASS || (color != null && colors.contains(color)));
    }

    /** Un verre incolore reste possible même sans aucune teinte sélectionnée. */
    public boolean hasSupports() {
        return supportFamilies.contains(SupportFamily.CLEAR_GLASS)
                || (!supportFamilies.isEmpty() && !colors.isEmpty());
    }

    private static <E extends Enum<E>> Set<@NonNull E> immutableCopy(Class<@NonNull E> type, Set<@NonNull E> values) {
        EnumSet<@NonNull E> copy = EnumSet.noneOf(type);
        copy.addAll(values);
        return Collections.unmodifiableSet(copy);
    }

    /** Familles de supports reconnues par le filtre. */
    public enum SupportFamily {
        WOOL("wool"),
        CONCRETE("concrete"),
        CLEAR_GLASS("clear_glass"),
        STAINED_GLASS("stained_glass");

        private final @NonNull String id;

        SupportFamily(@NonNull String id) {
            this.id = id;
        }

        /** Identifiant stable utilisé dans le JSON. */
        public @NonNull String id() {
            return id;
        }
    }

    /** Les seize teintes vanilla utilisées par le filtre. */
    public enum Color {
        WHITE("white"),
        ORANGE("orange"),
        MAGENTA("magenta"),
        LIGHT_BLUE("light_blue"),
        YELLOW("yellow"),
        LIME("lime"),
        PINK("pink"),
        GRAY("gray"),
        LIGHT_GRAY("light_gray"),
        CYAN("cyan"),
        PURPLE("purple"),
        BLUE("blue"),
        BROWN("brown"),
        GREEN("green"),
        RED("red"),
        BLACK("black");

        private final @NonNull String id;

        Color(@NonNull String id) {
            this.id = id;
        }

        /** Identifiant stable utilisé dans le JSON. */
        public @NonNull String id() {
            return id;
        }
    }
}
