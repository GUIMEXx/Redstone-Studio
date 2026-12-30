package fr.guimex.redstoneengineering.client.autodust;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.config.AutoDustFilter;
import fr.guimex.redstoneengineering.config.HudPreferences.Format;
import fr.guimex.redstoneengineering.config.HudPreferences.Information;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static fr.guimex.redstoneengineering.client.autodust.IndustrialButton.COPPER;
import static fr.guimex.redstoneengineering.client.autodust.IndustrialButton.EDGE;
import static fr.guimex.redstoneengineering.client.autodust.IndustrialButton.TEXT;

/** Présentation industrielle partagée par le jeu, les réglages et l’éditeur de position. */
final class HudWidget {
    static final int SURFACE = fr.guimex.redstoneengineering.client.ui.Industrial.SURFACE;
    private static final int INSET = 6;
    private static final int LINE = 11;
    private static final int SWATCH = 6;
    private static final int STEP = 8;
    private static final int HEADER_TEXT = 27;

    private @Nullable ItemStack redstone;
    private Card card;
    private Card notice;
    private Format lastFormat;
    private AutoDustMode lastMode;
    private Set<@NonNull Information> lastInformation;
    private AutoDustFilter lastFilter;
    private InputConstants.Key lastKey;
    private Font lastFont;
    private Language lastLanguage;

    static @NonNull Component label(String key, Object @NonNull ... args) {
        return Component.translatable("hud.redstoneengineering.autodust." + key, args);
    }

    Card content(Font font, Format format, AutoDustMode mode, Set<@NonNull Information> information,
                 AutoDustFilter filter, InputConstants.Key key) {
        updateLanguage(font);
        if (card == null || format != lastFormat || mode != lastMode || !information.equals(lastInformation)
                || filter != lastFilter || key != lastKey) {
            card = build(font, format, mode, information, filter, key);
            lastFormat = format;
            lastMode = mode;
            lastInformation = information;
            lastFilter = filter;
            lastKey = key;
        }
        return card;
    }

    static Card noticeCard(Font font, @NonNull Component message) {
        return new Card(HEADER_TEXT + font.width(message) + INSET, 24, false,
                List.of(new Text(message, HEADER_TEXT, 8, TEXT)), 0, new int[0]);
    }

    Card notice(Font font) {
        updateLanguage(font);
        if (notice == null) {
            notice = noticeCard(font, label("stopped"));
        }
        return notice;
    }

    private void updateLanguage(Font font) {
        Language language = Language.getInstance();
        if (font != lastFont || language != lastLanguage) {
            card = null;
            notice = null;
            lastFont = font;
            lastLanguage = language;
        }
    }

    private static Card build(Font font, Format format, AutoDustMode mode, Set<@NonNull Information> information,
                              AutoDustFilter filter, InputConstants.Key key) {
        if (format == Format.MINIMAL) {
            return new Card(32, 23, true, List.of(), 0, new int[0]);
        }
        List<@NonNull Text> text = new ArrayList<>();
        text.add(new Text(label("title"), HEADER_TEXT, 5, COPPER));
        text.add(new Text(information.contains(Information.MODE)
                ? label(mode == AutoDustMode.HOLD ? "active_hold" : "active_toggle") : label("active"),
                HEADER_TEXT, 5 + LINE, TEXT));

        int y = 31;
        if (information.contains(Information.KEY)) {
            text.add(new Text(label("stop_key", key == InputConstants.UNKNOWN ? label("unbound") : key.getDisplayName()),
                    INSET, y, TEXT));
            y += LINE;
        }
        if (format == Format.DETAILED && information.contains(Information.MATERIALS)) {
            text.add(new Text(label("families", filter.supportFamilies().size()), INSET, y, COPPER));
            y += LINE;
            int column = INSET;
            var families = filter.supportFamilies().stream()
                    .<Component>map(family -> AutoDustScreen.label("family." + family.id())).toList();
            for (int i = 0; i < families.size(); i += 2) {
                column = Math.max(column, INSET + font.width(Objects.requireNonNull(families.get(i))) + 8);
            }
            for (int i = 0; i < families.size(); i++) {
                text.add(new Text(Objects.requireNonNull(families.get(i)), i % 2 == 0 ? INSET : column, y + i / 2 * LINE, TEXT));
            }
            y += (families.size() + 1) / 2 * LINE;
        }
        int[] swatches = new int[0];
        int paletteY = 0;
        if (format == Format.DETAILED && information.contains(Information.COLORS)) {
            swatches = filter.colors().stream()
                    .mapToInt(AutoDustScreen::swatchColor)
                    .toArray();
            text.add(new Text(label("colors", swatches.length), INSET, y, COPPER));
            y += LINE;
            if (swatches.length == 15) {
                for (AutoDustFilter.Color color : AutoDustFilter.Color.values()) {
                    if (!filter.colors().contains(color)) {
                        Component excluded = Component.translatable("color.minecraft." + color.id());
                        text.add(new Text(label("excluded", excluded), INSET, y, TEXT));
                        y += LINE;
                        break;
                    }
                }
            }
            paletteY = y;
            if (swatches.length != 0) {
                y += SWATCH + 2;
            }
        }
        int width = Math.max(100, 2 * INSET + swatches.length * STEP - (STEP - SWATCH));
        for (Text row : text) {
            int rightInset = row.y() == 5 ? 13 : INSET;
            width = Math.max(width, row.x() + font.width(row.value()) + rightInset);
        }
        return new Card(width, y + 3, true, List.copyOf(text), paletteY, swatches);
    }

    void draw(GuiGraphicsExtractor graphics, @NonNull Font font, Card card, float x, float y, float scale,
              int opacity, float alpha, float illumination) {
        if (alpha <= 0.03f) {
            return;
        }
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale);
        graphics.fill(0, 0, card.width(), card.height(), fade(SURFACE, alpha * opacity / 100));
        graphics.outline(0, 0, card.width(), card.height(), fade(EDGE, alpha));
        int accent = fade(IndustrialButton.blend(COPPER, 0xFFFFD89A, illumination), alpha);
        graphics.fill(1, 1, 3, card.height() - 1, accent);
        if (alpha >= 0.30f) {
            // Comme le panneau, l’extracteur d’objets natifs dessine l’icône sans canal de fondu.
            var icon = redstone;
            if (icon == null) {
                icon = Items.REDSTONE.getDefaultInstance();
                redstone = icon;
            }
            graphics.fakeItem(icon, 5, card.text().isEmpty() ? 3 : 6);
        }
        if (card.active()) {
            int checkX = card.width() - 10;
            int checkY = card.text().isEmpty() ? 9 : 7;
            int check = fade(COPPER, alpha);
            graphics.fill(checkX, checkY + 2, checkX + 2, checkY + 4, check);
            graphics.fill(checkX + 2, checkY + 3, checkX + 4, checkY + 5, check);
            graphics.fill(checkX + 4, checkY + 1, checkX + 5, checkY + 4, check);
            graphics.fill(checkX + 5, checkY, checkX + 6, checkY + 3, check);
        }
        for (Text row : card.text()) {
            graphics.text(font, row.value(), row.x(), row.y(), fade(row.color(), alpha), false);
        }
        for (int i = 0; i < card.swatches().length; i++) {
            int left = INSET + i * STEP;
            int top = card.paletteY();
            graphics.fill(left, top, left + SWATCH, top + SWATCH, fade(EDGE, alpha));
            graphics.fill(left + 1, top + 1, left + SWATCH - 1, top + SWATCH - 1,
                    fade(card.swatches()[i], alpha));
        }
        pose.popMatrix();
    }

    private static int fade(int color, float alpha) {
        return Math.round((color >>> 24) * alpha) << 24 | color & 0xFFFFFF;
    }

    record Card(int width, int height, boolean active, List<@NonNull Text> text, int paletteY, int[] swatches) {}

    private record Text(@NonNull Component value, int x, int y, int color) {}
}
