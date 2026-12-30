package fr.guimex.redstoneengineering.client.autodust;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.Font;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.function.BooleanSupplier;

import static fr.guimex.redstoneengineering.client.autodust.AutoDustScreen.label;

/** Une commande native avec le cadre, le focus et la narration du panneau industriel. */
final class IndustrialButton extends AbstractWidget {
    static final int COPPER = Industrial.COPPER;
    static final int EDGE = Industrial.EDGE;
    static final int TEXT = Industrial.TEXT;
    static final int DIM = Industrial.DIM;
    static final int MATERIAL_LABEL_INSETS = 33;
    private static final long HOVER_NS = Industrial.HOVER_NS;
    private static final long SWITCH_NS = 160_000_000L;
    private static final long SELECTION_NS = 130_000_000L;

    enum Style { PLAIN, PRIMARY, ICON, MATERIAL, COLOR, SWITCH, OPACITY }

    final AutoDustScreen.Section section;
    final int left;
    final int top;
    private final AutoDustScreen screen;
    private final Style style;
    private final @Nullable String glyph;
    private final Runnable action;
    BooleanSupplier selected = () -> false;
    @NonNull ItemStack item = ItemStack.EMPTY;
    @Nullable Component keyBadge;
    int swatch;
    private final PanelTransition hoverMotion = new PanelTransition();
    private final PanelTransition selectionMotion = new PanelTransition();
    private boolean rendered;

    IndustrialButton(AutoDustScreen screen, AutoDustScreen.Section section, int left, int top,
                     int width, int height, @NonNull Component message, Style style, @Nullable String glyph,
                     Runnable action) {
        super(0, 0, width, height, message);
        this.screen = screen;
        this.section = section;
        this.left = left;
        this.top = top;
        this.style = style;
        this.glyph = glyph;
        this.action = action;
    }

    @Override
    public boolean isMouseOver(double x, double y) {
        return screen.canPointAt(this, y) && super.isMouseOver(x, y);
    }

    @Override
    public void onClick(@NonNull MouseButtonEvent event, boolean doubleClick) {
        if (style == Style.OPACITY) {
            moveOpacity(event.x());
        } else {
            action.run();
        }
    }

    @Override
    protected void onDrag(@NonNull MouseButtonEvent event, double deltaX, double deltaY) {
        if (style == Style.OPACITY) {
            moveOpacity(event.x());
        }
    }

    private void moveOpacity(double x) {
        screen.setOpacity(75 + (int) Math.round(25 * Mth.clamp((x - getX() - 3) / (width - 6), 0, 1)));
    }

    @Override
    public boolean keyPressed(@NonNull KeyEvent event) {
        if (!active) {
            return false;
        }
        if (style == Style.OPACITY) {
            if (event.isLeft() || event.isRight()) {
                screen.setOpacity(screen.opacity() + (event.isRight() ? 1 : -1));
                return true;
            }
        } else if (event.isSelection()) {
            playDownSound(screen.client().getSoundManager());
            action.run();
            return true;
        }
        return false;
    }

    @Override
    protected void extractWidgetRenderState(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int x = getX();
        int y = getY();
        boolean on = selected.getAsBoolean();
        float targetHover = active && isMouseOver(mouseX, mouseY) ? 1 : 0;
        float targetSelection = on ? 1 : 0;
        long now = screen.frameTime();
        if (!rendered || !screen.animations()) {
            rendered = true;
            hoverMotion.snap(targetHover);
            selectionMotion.snap(targetSelection);
        } else {
            hoverMotion.animateTo(targetHover, now, HOVER_NS);
            selectionMotion.animateTo(targetSelection, now, style == Style.SWITCH ? SWITCH_NS : SELECTION_NS);
        }
        float hover = hoverMotion.valueAt(now);
        float selection = selectionMotion.valueAt(now);
        if (targetHover == 1) {
            graphics.requestCursor(style == Style.OPACITY ? CursorTypes.RESIZE_EW : CursorTypes.POINTING_HAND);
        }

        int border = Industrial.border(isFocused(), selection, hover);
        int background = Industrial.base(style == Style.PRIMARY, selection, hover);
        if (!active) {
            border = 0xFF635545;
        }
        graphics.fill(x, y, x + width, y + height, screen.surface(background));
        graphics.outline(x, y, width, height, screen.fade(border));

        Font font = screen.getFont();
        int textY = y + (height - font.lineHeight) / 2 + 1;
        int ink = screen.fade(active ? TEXT : 0xFFB8AD9F);
        switch (style) {
            case MATERIAL -> {
                screen.drawIcon(graphics, item, x + 3, y + (height - 16) / 2);
                screen.drawLabel(graphics, getMessage(), x + 21, textY, width - MATERIAL_LABEL_INSETS, ink, false);
                graphics.text(font, on ? "✓" : "+", x + width - 9, textY, screen.fade(on ? COPPER : DIM), true);
            }
            case COLOR -> {
                int inset = 3;
                graphics.fill(x + inset, y + inset, x + width - inset, y + height - inset, screen.fade(swatch));
                int checkInk = screen.fade(TEXT, selection);
                if (checkInk >>> 24 >= 8) {
                    int checkY = textY + Math.round(2 * (1 - selection));
                    graphics.outline(x + 1, y + 1, width - 2, height - 2, screen.fade(0x78FFBA64, selection));
                    graphics.fill(x + width / 2 - 4, checkY, x + width / 2 + 4, checkY + 8,
                            screen.fade(0xA6231F1A, selection));
                    graphics.centeredText(font, "✓", x + width / 2, checkY, checkInk);
                }
            }
            case SWITCH -> {
                int trackY = y + (height - 10) / 2;
                graphics.fill(x + 5, trackY, x + 29, trackY + 10, screen.fade(blend(0xFF746B61, 0xFFA66333, selection)));
                int thumb = x + 7 + Math.round(selection * 14);
                graphics.fill(thumb, trackY + 2, thumb + 6, trackY + 8, screen.fade(blend(TEXT, 0xFFFFDFB2, selection)));
                int badgeWidth = 0;
                var badge = keyBadge;
                if (badge != null && width >= 176) {
                    badgeWidth = Math.min(53, font.width(badge) + 10);
                    int badgeX = x + width - badgeWidth - 5;
                    graphics.outline(badgeX, y + 4, badgeWidth, height - 8, screen.fade(EDGE));
                    screen.drawLabel(graphics, badge, badgeX + badgeWidth / 2, textY,
                            badgeWidth - 4, screen.fade(DIM), true);
                }
                screen.drawLabel(graphics, getMessage(), x + 34, textY, width - badgeWidth - 42, ink, false);
            }
            case OPACITY -> {
                int railY = y + height - 4;
                int length = width - 6;
                graphics.fill(x + 3, railY, x + 3 + length, railY + 2, screen.fade(EDGE));
                graphics.fill(x + 3, railY, x + 3 + length * (screen.opacity() - 75) / 25, railY + 2, screen.fade(COPPER));
                screen.drawLabel(graphics, getMessage(), x + width / 2, textY - 2, width - 6, ink, true);
            }
            case ICON -> graphics.centeredText(font, Objects.requireNonNull(glyph, "Glyphe requis pour une icône"),
                    x + width / 2, textY, ink);
            case PLAIN, PRIMARY -> screen.drawLabel(graphics, getMessage(), x + width / 2, textY, width - 6,
                    style == Style.PRIMARY ? screen.fade(0xFF251A12) : ink, true);
        }
    }

    @Override
    protected void updateWidgetNarration(@NonNull NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, createNarrationMessage());
        if (style == Style.MATERIAL || style == Style.COLOR) {
            output.add(NarratedElementType.HINT, label(selected.getAsBoolean() ? "selected" : "unselected"));
        }
    }

    @Override
    public NarratableEntry.@NonNull NarrationPriority narrationPriority() {
        if (section == AutoDustScreen.Section.BODY && !screen.inBody(getY(), getBottom())) {
            return NarrationPriority.NONE;
        }
        return super.narrationPriority();
    }

    static int blend(int first, int last, float amount) {
        return Industrial.blend(first, last, amount);
    }
}
