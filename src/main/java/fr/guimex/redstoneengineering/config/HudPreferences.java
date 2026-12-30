package fr.guimex.redstoneengineering.config;

import org.jspecify.annotations.NonNull;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Préférences locales du HUD. Les dimensions sont en pourcentage.
 *
 * @param format format affiché lors de la bascule
 * @param enabled visibilité autorisée
 * @param scale échelle limitée à l'intervalle de réglage
 * @param opacity opacité limitée à l'intervalle de réglage
 * @param position ancrage et retraits relatifs
 * @param information champs affichés, copiés dans un ensemble immuable
 * @param notifications affichage de la notification d'arrêt
 */
public record HudPreferences(Format format, boolean enabled, int scale, int opacity, Position position,
                             Set<@NonNull Information> information, boolean notifications) {
    public static final int MIN_SCALE = 75;
    public static final int MAX_SCALE = 175;
    public static final int MIN_OPACITY = 75;
    public static final int MAX_OPACITY = 100;
    public static final int POSITION_RANGE = 1000;

    private static final HudPreferences DEFAULTS = new HudPreferences(Format.COMPACT, true, 100, 94,
            new Position(Anchor.TOP_RIGHT, 0, 0), EnumSet.allOf(Information.class), true);

    /** Valide les références requises et borne les pourcentages. */
    public HudPreferences {
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(position, "position");
        scale = Math.clamp(scale, MIN_SCALE, MAX_SCALE);
        opacity = Math.clamp(opacity, MIN_OPACITY, MAX_OPACITY);
        information = Set.copyOf(information);
    }

    /** Renvoie les préférences initiales. */
    public static HudPreferences defaults() {
        return DEFAULTS;
    }

    /** Renvoie une copie avec le format, l'échelle et l'opacité donnés. */
    public HudPreferences withAppearance(Format format, int scale, int opacity) {
        return new HudPreferences(format, enabled, scale, opacity, position, information, notifications);
    }

    /** Renvoie une copie avec les réglages de visibilité et de notification donnés. */
    public HudPreferences withVisibility(boolean enabled, boolean notifications) {
        return new HudPreferences(format, enabled, scale, opacity, position, information, notifications);
    }

    /** Renvoie une copie avec la position donnée. */
    public HudPreferences withPosition(Position position) {
        return new HudPreferences(format, enabled, scale, opacity, position, information, notifications);
    }

    /** Renvoie une copie où le champ donné est ajouté ou retiré. */
    public HudPreferences toggle(@NonNull Information field) {
        var selected = EnumSet.noneOf(Information.class);
        selected.addAll(information);
        if (!selected.remove(field)) {
            selected.add(field);
        }
        return new HudPreferences(format, enabled, scale, opacity, position, selected, notifications);
    }

    public enum Format { MINIMAL, COMPACT, DETAILED }

    public enum Information { MODE, KEY, MATERIALS, COLORS }

    public enum Anchor {
        TOP_LEFT, TOP_RIGHT, BOTTOM_RIGHT, BOTTOM_LEFT;

        public boolean right() {
            return this == TOP_RIGHT || this == BOTTOM_RIGHT;
        }

        public boolean bottom() {
            return this == BOTTOM_LEFT || this == BOTTOM_RIGHT;
        }
    }

    /** Retraits relatifs à la place disponible depuis le coin choisi, en millièmes. */
    public record Position(Anchor anchor, int horizontal, int vertical) {
        public Position {
            Objects.requireNonNull(anchor, "anchor");
            horizontal = Math.clamp(horizontal, 0, POSITION_RANGE);
            vertical = Math.clamp(vertical, 0, POSITION_RANGE);
        }
    }
}
