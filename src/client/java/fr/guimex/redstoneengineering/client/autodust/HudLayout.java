package fr.guimex.redstoneengineering.client.autodust;

import fr.guimex.redstoneengineering.config.HudPreferences;
import fr.guimex.redstoneengineering.config.HudPreferences.Anchor;
import fr.guimex.redstoneengineering.config.HudPreferences.Position;

import static fr.guimex.redstoneengineering.config.HudPreferences.POSITION_RANGE;

/** Place le HUD dans une moitié latérale et réserve le bas de l’écran aux commandes vanilla. */
final class HudLayout {
    record Bounds(int x, int y, int width, int height, float scale) {
        int right() {
            return x + width;
        }

        int bottom() {
            return y + height;
        }

        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < right() && mouseY >= y && mouseY < bottom();
        }
    }

    record Area(int left, int top, int right, int bottom) {
        static Area forScreen(int width, int height, Anchor anchor) {
            return forScreen(width, height, anchor, false);
        }

        static Area forScreen(int width, int height, Anchor anchor, boolean reserveTop) {
            int margin = Math.min(7, width / 8);
            int middleGap = Math.min(12, width / 8);
            int start = anchor.right() ? width / 2 + middleGap : margin;
            int end = anchor.right() ? width - margin : width / 2 - middleGap;
            // En haut à droite, conserver l’espace des effets et des notifications de recette.
            int top = Math.min(anchor.right() && reserveTop ? 55 : 9, height / 4);
            int bottom = height - Math.min(52, height / 4);
            return new Area(start, top, Math.max(start + 1, end), Math.max(top + 1, bottom));
        }

        Bounds place(HudPreferences hud, int width, int height) {
            float scale = Math.min(hud.scale() / 100f,
                    Math.min((right - left) / (float) width, (bottom - top) / (float) height));
            int drawnWidth = Math.round(width * scale);
            int drawnHeight = Math.round(height * scale);
            Position position = hud.position();
            int x = Math.round((right - left - drawnWidth) * position.horizontal() / (float) POSITION_RANGE);
            int y = Math.round((bottom - top - drawnHeight) * position.vertical() / (float) POSITION_RANGE);
            return new Bounds(position.anchor().right() ? right - drawnWidth - x : left + x,
                    position.anchor().bottom() ? bottom - drawnHeight - y : top + y, drawnWidth, drawnHeight, scale);
        }

        Position positionAt(Anchor anchor, int x, int y, int width, int height) {
            int dx = anchor.right() ? right - x - width : x - left;
            int dy = anchor.bottom() ? bottom - y - height : y - top;
            return new Position(anchor, relative(dx, right - left - width), relative(dy, bottom - top - height));
        }
    }

    static int scaleAfterDrag(int startScale, int horizontalMovement, int contentWidth) {
        return Math.clamp(startScale + Math.round(horizontalMovement * 100f / contentWidth),
                HudPreferences.MIN_SCALE, HudPreferences.MAX_SCALE);
    }

    private static int relative(int distance, int available) {
        return available <= 0 ? 0 : Math.round(distance * (float) POSITION_RANGE / available);
    }
}
