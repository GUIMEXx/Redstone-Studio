package fr.guimex.redstoneengineering.workbench;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

/** Répartit uniquement les cartes qui ont une mesure, sans modifier les préférences. */
public final class HudLayout {
    public record Box(int x, int y, int width, int height) {
        public boolean overlaps(Box b) {
            return x < b.x + b.width && x + width > b.x && y < b.y + b.height && y + height > b.y;
        }
    }

    /** La hauteur du graphe dépend du format et de la largeur réelle. */
    public record Card(String id, int corner, int format, IntBinaryOperator height) {}
    public record Placement(String id, Box box, int format) {}

    private HudLayout() {}

    /** Garde le guidage et deux mesures disponibles, sans réordonner les préférences. */
    public static List<Card> focus(List<Card> cards, String priority) {
        var visible = new ArrayList<Card>(4);
        for (var card : cards) if (card.id.equals("guide")) visible.add(card);
        int limit = visible.size()+2;
        for (var card : cards)
            if (card.id.equals(priority) && !card.id.equals("guide")) visible.add(card);
        for (var card : cards) {
            if (visible.size()==limit) break;
            if (!card.id.equals(priority) && !card.id.equals("guide")) visible.add(card);
        }
        return visible;
    }

    public static List<Placement> fit(int width, int height, boolean toast, List<Box> reserved,
                                      List<Card> cards, String priority) {
        if (cards.isEmpty() || width < 216 || height < 71) return List.of();
        var result = pack(width, height, toast, reserved, cards, 2);
        if (result.size() == cards.size()) return result;
        var ordered = new ArrayList<>(cards);
        for (int i = 1; i < ordered.size(); i++) {
            if (ordered.get(i).id.equals(priority)) {
                ordered.addFirst(ordered.remove(i));
                break;
            }
        }
        // Réduire les cartes seulement quand les deux côtés sont occupés.
        for (int cap = 1; cap >= 0; cap--) {
            result = pack(width, height, toast, reserved, ordered, cap);
            if (result.size() == cards.size()) break;
        }
        return result;
    }

    private static List<Placement> pack(int w, int h, boolean toast, List<Box> reserved,
                                        List<Card> cards, int cap) {
        var occupied = new ArrayList<>(reserved);
        var placed = new ArrayList<Placement>(cards.size());
        for (Card card : cards) {
            int mode = Math.min(cap, card.format);
            int width = Math.min(w/2-23, mode == 0 ? 103 : mode == 1 ? Math.clamp(w/3,115,154) : 198);
            int height = card.height.applyAsInt(mode, width);
            boolean fromTop = card.corner < 2;
            sides: for (int attempt = 0; attempt < 2; attempt++) {
                int side = (card.corner + attempt) & 1;
                int x = side == 0 ? 6 : w-6-width;
                int top = side == 1 && toast ? 55 : 6;
                int bottom = h-47-height;
                int y = fromTop ? top : bottom;
                while (y >= top && y <= bottom) {
                    var box = new Box(x, y, width, height);
                    Box obstacle = collision(box, occupied);
                    if (obstacle == null) {
                        placed.add(new Placement(card.id, box, mode));
                        occupied.add(new Box(x, y-4, width, height+8));
                        break sides;
                    }
                    y = fromTop ? obstacle.y + obstacle.height : obstacle.y - height;
                }
            }
        }
        return placed;
    }

    private static Box collision(Box box, List<Box> occupied) {
        for (Box other : occupied) if (box.overlaps(other)) return other;
        return null;
    }
}
