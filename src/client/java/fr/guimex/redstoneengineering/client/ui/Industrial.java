package fr.guimex.redstoneengineering.client.ui;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import fr.guimex.redstoneengineering.client.autodust.PanelTransition;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;

/** Palette, cadre et interactions partagés avec le panneau AutoDust. */
public final class Industrial {
    public static final int COPPER = 0xFFFFBA64, EDGE = 0xFF897762, TEXT = 0xFFF4EDE3, DIM = 0xFFCEC5B8;
    public static final int SURFACE = 0xFF191C1E, INNER = 0xFF635545;
    public static final long HOVER_NS = 120_000_000L;
    public static boolean motion = true, sound = true, symbols, blur, shortcutsBar, sidebar;

    private Industrial() {}

    public static int alpha(int color, int opacity) {
        return color & 0xFFFFFF | Math.clamp(opacity, 0, 100) * 255 / 100 << 24;
    }

    public static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h, int opacity) {
        frame(g, x, y, w, h, alpha(SURFACE, opacity), EDGE, INNER);
    }

    public static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h, int surface, int edge, int inner) {
        g.fill(x, y, x + w, y + h, surface);
        g.outline(x, y, w, h, edge);
        g.outline(x + 1, y + 1, w - 2, h - 2, inner);
    }

    public static void stripes(GuiGraphicsExtractor g, int left, int top, int width, int color) {
        for (int x = left + 4; x < left + width - 5; x += 8) {
            for (int i = 0; i < 3; i++) g.fill(x + 2 - i, top + 2 + i, x + 5 - i, top + 3 + i, color);
        }
    }

    public static int blend(int first, int last, float amount) {
        return Mth.lerpDiscrete(amount, first >>> 16 & 255, last >>> 16 & 255) << 16
                | Mth.lerpDiscrete(amount, first >>> 8 & 255, last >>> 8 & 255) << 8
                | Mth.lerpDiscrete(amount, first & 255, last & 255) | 0xFF000000;
    }

    public static int border(boolean focus, float selection, float hover) {
        return focus ? 0xFFFFFFFF : blend(blend(EDGE, COPPER, selection), 0xFFFFCF96, hover * .7f);
    }

    public static int base(boolean primary, float selection, float hover) {
        int base = blend(0xFF242628, 0xFF483627, selection * .7f);
        return primary ? blend(COPPER, 0xFFFFDBAC, hover) : blend(base, 0xFF574231, hover * .8f);
    }

    public static void grip(GuiGraphicsExtractor g, int left, int bottom, int color) {
        for (int line = 0; line < 3; line++) {
            int y = bottom - line * 2;
            g.fill(left + 3, y, left + 9 - line * 2, y + 1, color);
        }
    }

    public enum Style { PLAIN, PRIMARY, TAB, SWITCH, CARD, HOME }

    /** Commande Minecraft standard avec libellé complet pour la narration et les tests. */
    public static final class Control extends Button {
        private final PanelTransition highlight = new PanelTransition();
        private final @NonNull Font font;
        private final Style style;
        private final boolean selected;
        private final @NonNull ItemStack original;
        private final @NonNull String text;
        private @NonNull ItemStack icon = ItemStack.EMPTY;
        private @NonNull String label = "";

        public Control(@NonNull Font font, int x, int y, int w, int h, @NonNull String text, Runnable action,
                       Style style, boolean selected, @NonNull ItemStack icon) {
            super(x, y, w, h, Component.literal(text), _ -> action.run(), DEFAULT_NARRATION);
            this.font = font;
            this.style = style;
            this.selected = selected;
            this.original = icon;
            this.text = text;
            fit(w);
        }

        /** La barre garde son libellé court si le nom complet dépasse la place disponible. */
        public void fitShortcut(int width, String fullName) {
            setWidth(width);
            var name = java.util.Objects.requireNonNull(fullName);
            label = font.width(name) <= width - 6 ? name : text;
        }

        /** Le redimensionnement préserve les objets, le focus et la transition de survol. */
        public void fit(int w) {
            setWidth(w);
            this.icon = !text.isEmpty() && font.width(text) > w - 24 && font.width(text) <= w - 6 ? ItemStack.EMPTY : original;
            int available = w - 6 - (style == Style.SWITCH ? 28 : this.icon.isEmpty() ? 0 : 17);
            if (font.width(text) > available) {
                setTooltip(Tooltip.create(getMessage()));
                label = font.plainSubstrByWidth(text, Math.max(0, available - font.width("…"))) + "…";
            } else {
                if (!label.equals(text)) setTooltip(null);
                label = text;
            }
        }

        private int fade(int color) {
            return getAlpha() == 1 ? color : Industrial.alpha(color, Math.round(100 * getAlpha()));
        }

        @Override public void playDownSound(@NonNull SoundManager manager) {
            if (sound) super.playDownSound(manager);
        }

        @Override protected void extractContents(@NonNull GuiGraphicsExtractor g, int mx, int my, float delta) {
            boolean primary = style == Style.PRIMARY;
            boolean over = active && isMouseOver(mx, my);
            long now = System.nanoTime();
            if (motion) highlight.animateTo(over ? 1 : 0, now, HOVER_NS);
            else highlight.snap(over ? 1 : 0);
            float hover = highlight.valueAt(now);
            int x = getX(), y = getY(), h = getHeight(), w = getWidth();
            int color = primary ? 0xFF251A12 : selected && style == Style.TAB ? COPPER : TEXT;
            g.fill(x, y, x+w, y+h, fade(base(primary, selected ? 1 : 0, hover)));
            g.outline(x, y, w, h, fade(border(isFocused(), selected ? 1 : 0, hover)));
            int left = x + (w - font.width(label)) / 2;
            if (style == Style.SWITCH) {
                int top = y + (h - 10) / 2;
                g.fill(x + 5, top, x + 29, top + 10, fade(selected ? 0xFFAC6C32 : 0xFF61594F));
                int start = x + (selected ? 21 : 7);
                g.fill(start, top + 2, start + 6, top + 8, fade(selected ? 0xFFFFDFB2 : DIM));
                if (symbols) {
                    int cx = x + (selected ? 12 : 21);
                    g.fill(cx - 3, top + 4, cx + 4, top + 6, fade(0xFFFFFFFF));
                    if (selected) g.fill(cx, top + 2, cx + 2, top + 8, fade(0xFFFFFFFF));
                }
                left = x + 33;
            } else if (!icon.isEmpty()) {
                if (getAlpha() >= .35f) g.item(icon, x + (text.isEmpty()?(w-16)/2:3), y + (h - 16) / 2);
                left = x + 21;
            }
            if (selected && style == Style.TAB) g.fill(x + 2, y+h-3, x+w-2, y+h-2, fade(COPPER));
            if (style == Style.HOME) {
                int cx=x+w/2, cy=y+h/2;
                for (int i=0;i<5;i++) g.fill(cx-i,cy-5+i,cx+i+1,cy-4+i,fade(color));
                g.fill(cx-3,cy,cx+4,cy+4,fade(color));
                g.fill(cx-1,cy+1,cx+1,cy+4,fade(base(primary,0,hover)));
            } else g.text(font, label, left, y + (h - font.lineHeight) / 2 + 1, fade(color), false);
            if (over) g.requestCursor(CursorTypes.POINTING_HAND);
        }
    }
}
