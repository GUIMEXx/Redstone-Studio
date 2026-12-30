package fr.guimex.redstoneengineering.client.autodust;

/** Bornes de taille avant mise en page, exprimées en unités d’interface Minecraft. */
final class PanelSize {
    static final int DEFAULT_WIDTH = 238;
    static final int MIN_WIDTH = 188;
    static final int MIN_HEIGHT = 156;

    private PanelSize() {}

    static int width(int requested, int available) {
        return fit(requested, MIN_WIDTH, available);
    }

    static int height(int requested, int available) {
        return fit(requested, MIN_HEIGHT, available);
    }

    private static int fit(int requested, int minimum, int available) {
        int maximum = Math.max(0, available);
        return Math.clamp(requested, Math.min(minimum, maximum), maximum);
    }
}
