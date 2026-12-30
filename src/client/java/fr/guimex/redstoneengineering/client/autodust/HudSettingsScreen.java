package fr.guimex.redstoneengineering.client.autodust;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.config.ConfigurationStore;
import fr.guimex.redstoneengineering.config.HudPreferences.Anchor;
import fr.guimex.redstoneengineering.config.HudPreferences.Format;
import fr.guimex.redstoneengineering.config.HudPreferences.Information;
import fr.guimex.redstoneengineering.config.HudPreferences.Position;
import fr.guimex.redstoneengineering.config.HudPreferences;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

import static fr.guimex.redstoneengineering.client.autodust.HudWidget.label;
import static fr.guimex.redstoneengineering.client.autodust.IndustrialButton.COPPER;
import static fr.guimex.redstoneengineering.client.autodust.IndustrialButton.DIM;
import static fr.guimex.redstoneengineering.client.autodust.IndustrialButton.EDGE;
import static fr.guimex.redstoneengineering.client.autodust.IndustrialButton.TEXT;

/** Gère un brouillon unique pour les réglages et l’éditeur de disposition. */
final class HudSettingsScreen extends Screen implements fr.guimex.redstoneengineering.client.workbench.Navigation.Page {
    @Override public boolean inWorkbench() { return parent instanceof AutoDustScreen dust && dust.inWorkbench(); }
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int PANEL_HEIGHT = 234;
    private static final int ROW = 19;
    private static final Format[] FORMATS = Format.values();
    private static final Anchor[] ANCHORS = Anchor.values();
    private static final @NonNull Component HIDDEN = label("preview_hidden");

    private final Screen parent;
    private final ConfigurationStore store;
    private final InputConstants.Key toggleKey;
    private final BooleanSupplier animation;
    private final HudWidget widget = new HudWidget();
    private final HudPresentation preview = new HudPresentation();
    private HudPreferences draft;
    private @Nullable Component status;
    private boolean editable;
    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;
    private int column;
    private boolean sidePreview;

    HudSettingsScreen(Screen parent, ConfigurationStore store, InputConstants.Key toggleKey,
                      BooleanSupplier animation) {
        super(label("settings"));
        this.parent = parent;
        this.store = store;
        this.toggleKey = toggleKey;
        this.animation = animation;
        draft = store.current().hud();
    }

    @Override
    protected void init() {
        var saved = store.current();
        editable = !saved.readOnly() && saved.primaryStatus() != ConfigurationStore.LoadStatus.INVALID;
        if (!editable) {
            status = label("protected");
        }
        sidePreview = width >= 520;
        panelWidth = Math.min(sidePreview ? 560 : 336, width - 8);
        panelHeight = sidePreview ? 192 : PANEL_HEIGHT;
        panelX = (width - panelWidth) / 2;
        panelY = Math.max(0, (height - panelHeight) / 2);
        column = (Math.min(panelWidth, 336) - 18) / 2;

        choice(0, 0, () -> label("format", label(id(draft.format()))),
                () -> draft = draft.withAppearance(next(draft.format(), FORMATS), draft.scale(), draft.opacity()));
        choice(1, 0, () -> label("enabled", checked(draft.enabled())),
                () -> draft = draft.withVisibility(!draft.enabled(), draft.notifications()));
        slider(0, "scale", draft.scale(), HudPreferences.MIN_SCALE, HudPreferences.MAX_SCALE,
                value -> draft = draft.withAppearance(draft.format(), value, draft.opacity()));
        slider(1, "opacity", draft.opacity(), HudPreferences.MIN_OPACITY, HudPreferences.MAX_OPACITY,
                value -> draft = draft.withAppearance(draft.format(), draft.scale(), value));
        command(0, 2, label("position"), () -> minecraft.gui.setScreen(new HudPositionScreen(this)), editable);
        choice(1, 2, () -> label("anchor", label(id(draft.position().anchor()))),
                () -> draft = draft.withPosition(new Position(next(draft.position().anchor(), ANCHORS), 0, 0)));
        information(0, 3, Information.MODE);
        information(1, 3, Information.KEY);
        information(0, 4, Information.MATERIALS);
        information(1, 4, Information.COLORS);
        choice(0, 5, () -> label("notifications", checked(draft.notifications())),
                () -> draft = draft.withVisibility(draft.enabled(), !draft.notifications()));
        command(1, 5, label("reset"), () -> {
            draft = HudPreferences.defaults();
            rebuildWidgets();
        }, editable);

        int footer = panelY + panelHeight - 21;
        addRenderableWidget(new SettingsButton(x(0), footer, label("cancel"), false, _ -> onClose()));
        var apply = addRenderableWidget(new SettingsButton(x(1), footer, label("apply"), true, _ -> apply()));
        apply.active = editable;
    }

    private void information(int side, int row, @NonNull Information field) {
        String key = field == Information.COLORS ? "palette" : id(field);
        choice(side, row, () -> label(key, checked(draft.information().contains(field))),
                () -> draft = draft.toggle(field));
    }

    private void choice(int side, int row, Supplier<Component> message, Runnable change) {
        var button = addRenderableWidget(new SettingsButton(x(side), y(row), Objects.requireNonNull(message.get()), false, pressed -> {
            change.run();
            pressed.setMessage(Objects.requireNonNull(message.get()));
        }));
        button.active = editable;
    }

    private void command(int side, int row, @NonNull Component message, Runnable action, boolean active) {
        var button = addRenderableWidget(new SettingsButton(x(side), y(row), message, false, _ -> action.run()));
        button.active = active;
    }

    private void slider(int side, String name, int current, int min, int max, IntConsumer change) {
        var slider = new AbstractSliderButton(x(side), y(1), column, 17, label(name, current),
                (current - min) / (double) (max - min)) {
            private int percentage() {
                return min + (int) Math.round(value * (max - min));
            }

            @Override
            protected void updateMessage() {
                setMessage(label(name, percentage()));
            }

            @Override
            protected void applyValue() {
                change.accept(percentage());
            }

            @Override
            public void extractWidgetRenderState(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                                 float delta) {
                drawControl(graphics, this, false);
                int track = getRight() - getX() - 8;
                int filled = (int) Math.round(track * value);
                graphics.fill(getX() + 4, getBottom() - 4, getRight() - 4, getBottom() - 2, EDGE);
                graphics.fill(getX() + 4, getBottom() - 4, getX() + 4 + filled, getBottom() - 2, active ? COPPER : DIM);
            }
        };
        slider.active = editable;
        addRenderableWidget(slider);
    }

    @Override
    public void extractRenderState(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, HudWidget.SURFACE);
        graphics.outline(panelX, panelY, panelWidth, panelHeight, EDGE);
        graphics.text(font, title, x(0), panelY + 7, COPPER, false);
        drawPreview(graphics);
        var feedback = status;
        if (feedback != null) {
            graphics.centeredText(font, feedback, x(0) + column + 3, panelY + panelHeight - 32, COPPER);
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void drawPreview(GuiGraphicsExtractor graphics) {
        int top = sidePreview ? y(0) : y(6);
        int left = sidePreview ? x(1) + column + 6 : x(0);
        int availableWidth = panelX + panelWidth - 6 - left;
        int room = sidePreview ? panelHeight - 30 : status == null ? 78 : 66;
        graphics.fill(left, top, left + availableWidth, top + room, 0xFF41494F);
        if (!draft.enabled()) {
            preview.reset();
            graphics.centeredText(font, HIDDEN, left + availableWidth / 2, top + room / 2, TEXT);
            return;
        }
        preview.update(draft, AutoDustMode.TOGGLE, true, animation.getAsBoolean(), System.nanoTime());
        var card = previewCard();
        float scale = Math.min(draft.scale() / 100f,
                Math.min(availableWidth / (float) card.width(), room / (float) card.height()));
        widget.draw(graphics, font, card, left + (availableWidth - card.width() * scale) / 2,
                top + (room - card.height() * scale) / 2,
                scale, draft.opacity(), preview.alpha(), preview.glow());
    }

    private void apply() {
        try {
            store.saveHud(draft);
            onClose();
        } catch (IOException | SecurityException error) {
            LOGGER.warn("[Redstone Studio] Sauvegarde du HUD AutoDust refusée ({})",
                    error.getClass().getSimpleName());
            status = label("save_error");
        }
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    HudWidget.Card previewCard() {
        return widget.content(font, draft.format(), AutoDustMode.TOGGLE, draft.information(),
                store.current().filter(), toggleKey);
    }

    HudWidget widget() {
        return widget;
    }

    HudPreferences draft() {
        return draft;
    }

    void setDraft(HudPreferences draft) {
        this.draft = draft;
    }

    private int x(int side) {
        return panelX + 6 + side * (column + 6);
    }

    private int y(int row) {
        return panelY + 21 + row * ROW;
    }

    private static Component checked(boolean value) {
        return label(value ? "on" : "off");
    }

    private static String id(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static <E extends Enum<E>> E next(E value, E[] values) {
        int ordinal = Objects.requireNonNull(value, "Valeur actuelle requise").ordinal();
        return values[(ordinal + 1) % values.length];
    }

    private void drawControl(GuiGraphicsExtractor graphics, AbstractWidget control, boolean primary) {
        boolean highlight = control.active && control.isHoveredOrFocused();
        int background = primary && control.active ? COPPER : highlight ? 0xFF3B3530 : 0xFF27292A;
        graphics.fill(control.getX(), control.getY(), control.getRight(), control.getBottom(), background);
        graphics.outline(control.getX(), control.getY(), control.getWidth(), control.getHeight(), highlight ? COPPER : EDGE);
        int textColor = !control.active ? DIM : primary ? HudWidget.SURFACE : TEXT;
        graphics.text(font, control.getMessage(), control.getX() + (control.getWidth() - font.width(control.getMessage())) / 2,
                control.getY() + 3, textColor, false);
    }

    private final class SettingsButton extends Button {
        private final boolean primary;

        SettingsButton(int x, int y, @NonNull Component message, boolean primary, OnPress action) {
            super(x, y, column, 17, message, action, DEFAULT_NARRATION);
            this.primary = primary;
        }

        @Override
        protected void extractContents(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
            drawControl(graphics, this, primary);
        }
    }
}
