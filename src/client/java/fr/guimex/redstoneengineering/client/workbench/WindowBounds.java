package fr.guimex.redstoneengineering.client.workbench;

/** Limites en unités d’interface, indépendantes de la résolution physique. */
record WindowBounds(int x, int y, int width, int height) {
    static WindowBounds fit(int screenWidth, int screenHeight, int x, int y, int width, int height) {
        int initialWidth = Math.clamp(screenWidth / 2 - 18, 202, 238);
        int initialHeight = Math.clamp(screenHeight * 3 / 4, 168, 240);
        int w = Math.min(screenWidth - 6, width < 0 ? initialWidth : Math.clamp(width, 202, 520));
        int h = Math.min(screenHeight - 6, height < 0 ? initialHeight : Math.clamp(height, 156, 520));
        int left = x < 0 ? screenWidth - w - 6 : Math.clamp(x, 2, screenWidth - w - 2);
        int top = y < 0 ? (screenHeight - h) / 2 : Math.clamp(y, 2, screenHeight - h - 2);
        return new WindowBounds(left, top, w, h);
    }

    /** Le point saisi reste sous le curseur. Les limites s'appliquent au cadre entier. */
    WindowBounds move(int sw, int sh, int deltaX, int deltaY) {
        return new WindowBounds(Math.clamp((long)x + deltaX, 2, sw - width - 2),
                Math.clamp((long)y + deltaY, 2, sh - height - 2), width, height);
    }

    /** Le coin supérieur droit reste fixe, même après un aller-retour hors de l'écran. */
    WindowBounds resize(int sh, int deltaX, int deltaY) {
        int right = x + width;
        int maxW = Math.min(520, right - 2);
        int maxH = Math.min(520, sh - y - 2);
        int nextW = Math.clamp((long)width - deltaX, Math.min(202, maxW), maxW);
        int nextH = Math.clamp((long)height + deltaY, Math.min(156, maxH), maxH);
        return new WindowBounds(right - nextW, y, nextW, nextH);
    }
}
