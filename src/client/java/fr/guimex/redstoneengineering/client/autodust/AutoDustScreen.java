package fr.guimex.redstoneengineering.client.autodust;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.autodust.FilterEditor.Support;
import fr.guimex.redstoneengineering.client.autodust.IndustrialButton.Style;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.config.AutoDustFilter.Color;
import fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily;
import fr.guimex.redstoneengineering.config.ConfigurationStore.LoadStatus;
import fr.guimex.redstoneengineering.config.ConfigurationStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import fr.guimex.redstoneengineering.client.workbench.Navigation;

import static fr.guimex.redstoneengineering.client.autodust.IndustrialButton.COPPER;
import static fr.guimex.redstoneengineering.client.autodust.IndustrialButton.DIM;
import static fr.guimex.redstoneengineering.client.autodust.IndustrialButton.EDGE;
import static fr.guimex.redstoneengineering.client.autodust.IndustrialButton.TEXT;

/** Panneau AutoDust natif. Le monde continue de tourner pendant la configuration. */
public final class AutoDustScreen extends Screen implements Navigation.Page {
    private Screen workbenchParent;
    public void fromWorkbench(Screen parent) { workbenchParent=parent; }
    @Override public boolean inWorkbench() { return workbenchParent!=null && !closing; }
    private void hideOrClose() {
        if (inWorkbench()) Navigation.hide(this);
        else onClose();
    }
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MARGIN = 6;
    private static final int INSET = 10;
    private static final int HEADER = 31;
    private static final int FOOTER = 30;
    private static final int SAMPLE = 21;
    private static final int GRIP = 10;
    private static final int SLIDE_DISTANCE = PanelTransition.SLIDE_DISTANCE;
    private static final long OPEN_NS = PanelTransition.OPEN_NS;
    private static final long CLOSE_NS = PanelTransition.CLOSE_NS;
    private static final long SCROLL_NS = PanelTransition.SCROLL_NS;
    private static final int SURFACE = HudWidget.SURFACE;
    private static final int INNER_EDGE = Industrial.INNER;
    private static final Color[] COLORS = Color.values();
    private static final SupportFamily[] FAMILIES = SupportFamily.values();
    private static final Color[] CARD_COLORS = {Color.BLUE, Color.WHITE, null, Color.CYAN};
    private static final @NonNull Component MATERIALS_TITLE = label("materials");
    private static final @NonNull Component COLORS_TITLE = label("colors");
    private static final @NonNull Component PREVIEW_TITLE = label("preview");

    enum Section { HEADER, BODY, FOOTER }

    /** Préférences visuelles et brouillon conservés pendant la session du client. */
    public static final class Preferences {
        private final ConfigurationStore store;
        private final FilterEditor editor;
        private int opacity = 94;
        private boolean animations = true;
        private int x = -1;
        private int y = -1;
        private int width = PanelSize.DEFAULT_WIDTH;
        private int height = -1;
        private boolean saveFailed;
        private boolean activate;

        /** Invalide aussi la demande en attente dans un sous-écran de réglages. */
        public void cancelActivation() {
            activate = false;
        }

        /** Rattache le panneau au stockage déjà chargé au démarrage du client. */
        public Preferences(ConfigurationStore store) {
            this.store = store;
            editor = new FilterEditor(store);
        }

        public boolean canActivate() {
            return !saveFailed && editor.canEdit();
        }

        public boolean animations() {
            return animations;
        }
    }

    private final Preferences preferences;
    private final FilterEditor editor;
    private final @NonNull Component menuKey;
    private final Component toggleKey;
    private final InputConstants.Key hudToggleKey;
    private final BooleanSupplier allowed;
    private final Runnable activateOnReturn;
    private final Map<Support, ItemStack> icons = new HashMap<>();
    private final List<IndustrialButton> controls = new ArrayList<>();
    private final Map<IndustrialButton, @NonNull Color> swatches = new HashMap<>();
    private final List<IndustrialButton> filterControls = new ArrayList<>();
    private final PanelTransition visibility = new PanelTransition();
    private final PanelTransition slideMotion = new PanelTransition();
    private final PanelTransition scrollMotion = new PanelTransition();
    private List<FormattedCharSequence> notes = List.of();
    private List<FormattedCharSequence> statusLines = List.of();
    private @NonNull Component familyCount = Component.empty();
    private @NonNull Component colorCount = Component.empty();
    private @NonNull Component supportCount = Component.empty();
    private @Nullable Component status;
    private IndustrialButton undo;
    private IndustrialButton more;
    private IndustrialButton activationButton;
    private IndustrialButton opacity;
    private IndustrialButton motion;
    private IndustrialButton discard;
    private int panelWidth;
    private int panelHeight;
    private int panelLeft;
    private int panelX;
    private int panelY;
    private int bodyWidth;
    private int bodyHeight;
    private int contentHeight;
    private int materialsY;
    private int colorsY;
    private int previewY;
    private int noteY;
    private int sampleColumns;
    private int sampleCount;
    private int scroll;
    private int footerHeight;
    private int slide;
    private int dragOffsetX;
    private int dragOffsetY;
    private int resizeRight;
    private int resizeTop;
    private long frameTime;
    private float appear = 1;
    private boolean settings;
    private boolean expanded;
    private boolean draggingPanel;
    private boolean resizingPanel;
    private boolean painting;
    private boolean rebuild;
    private boolean closing;
    private boolean leavingForMenu;

    /**
     * Le bouton prépare l’activation au retour en jeu. Une fermeture imposée ne l’applique jamais.
     */
    public AutoDustScreen(Preferences preferences, @NonNull Component menuKey, Component toggleKey,
                          InputConstants.Key hudToggleKey, BooleanSupplier allowed,
                          Runnable activateOnReturn) {
        super(label("title"));
        this.preferences = preferences;
        this.editor = preferences.editor;
        this.menuKey = menuKey;
        this.toggleKey = toggleKey;
        this.hudToggleKey = hudToggleKey;
        this.allowed = allowed;
        this.activateOnReturn = activateOnReturn;
        preferences.cancelActivation();
        if (animations()) {
            long now = System.nanoTime();
            visibility.animateTo(1, now, OPEN_NS);
            slideMotion.snap(SLIDE_DISTANCE);
            slideMotion.animateTo(0, now, OPEN_NS);
            slide = SLIDE_DISTANCE;
            appear = 0;
        } else {
            visibility.snap(1);
        }
    }

    static @NonNull Component label(String key, Object @NonNull ... args) {
        return Component.translatable("screen.redstoneengineering.autodust." + key, args);
    }

    static int swatchColor(Color color) {
        DyeColor dye = DyeColor.byName(color.id(), null);
        return 0xFF000000 | (dye == null ? DyeColor.WHITE : dye).getTextureDiffuseColor();
    }

    @Override
    protected void init() {
        leavingForMenu = false;
        finishGesture();
        buildPanel();
    }

    private void buildPanel() {
        rebuild = false;
        Component focusedLabel = getFocused() instanceof IndustrialButton button ? button.getMessage() : null;
        clearFocus();
        clearWidgets();
        controls.clear();
        swatches.clear();
        filterControls.clear();
        panelWidth = PanelSize.width(preferences.width, width - MARGIN);
        bodyWidth = Math.max(1, panelWidth - INSET * 2);

        control(Section.HEADER, panelWidth - 47, 8, 17, 16, label("settings"), Style.ICON, "…", () -> {
            settings = !settings;
            scrollTo(0, false);
            rebuild = true;
        });
        control(Section.HEADER, panelWidth - 25, 8, 17, 16, label("close"), Style.ICON, "×", this::hideOrClose)
                .setTooltip(Tooltip.create(label("close_help")));
        activationButton = control(Section.BODY, INSET, 8, bodyWidth, 22, switchLabel(), Style.SWITCH, null, () -> {
            preferences.activate = !preferences.activate;
            activationButton.setMessage(switchLabel());
        });
        activationButton.active = allowed.getAsBoolean() && preferences.canActivate() && editor.filter().hasSupports();
        activationButton.selected = () -> preferences.activate;
        activationButton.keyBadge = toggleKey;
        activationButton.setTooltip(Tooltip.create(label("switch_help", toggleKey)));

        int nextY = 34;
        opacity = null;
        if (settings) {
            opacity = control(Section.BODY, INSET, nextY, bodyWidth, 22, label("opacity", opacity()),
                    Style.OPACITY, null, () -> {});
            motion = control(Section.BODY, INSET, nextY + 27, bodyWidth, 17, motionLabel(), Style.SWITCH, null, () -> {
                preferences.animations = !preferences.animations;
                motion.setMessage(motionLabel());
                if (!animations()) {
                    visibility.snap(1);
                    appear = 1;
                    settleSlide();
                    scrollTo(Math.round(scrollMotion.target()), false);
                }
            });
            motion.selected = this::animations;
            action(Section.BODY, INSET, nextY + 49, bodyWidth, label("dock"), () -> {
                preferences.x = -1;
                preferences.y = -1;
                preferences.width = PanelSize.DEFAULT_WIDTH;
                preferences.height = -1;
                rebuild = true;
            });
            action(Section.BODY, INSET, nextY + 72, bodyWidth, HudWidget.label("settings"), this::openHudSettings);
            nextY += 98;
        }

        materialsY = nextY;
        int longestMaterial = 0;
        for (SupportFamily family : FAMILIES) {
            longestMaterial = Math.max(longestMaterial, font.width(label("family." + family.id())));
        }
        int familyColumns = (bodyWidth - 5) / 2 >= longestMaterial + IndustrialButton.MATERIAL_LABEL_INSETS ? 2 : 1;
        boolean compact = height <= 260;
        int familyStep = compact ? 23 : 26;
        int cardWidth = (bodyWidth - (familyColumns - 1) * 5) / familyColumns;
        for (int i = 0; i < FAMILIES.length; i++) {
            SupportFamily family = FAMILIES[i];
            Component name = label("family." + family.id());
            IndustrialButton card = control(Section.BODY, INSET + i % familyColumns * (cardWidth + 5),
                    materialsY + 14 + i / familyColumns * familyStep, cardWidth, familyStep - 3, name, Style.MATERIAL, null,
                    () -> edit(() -> editor.toggle(family)));
            card.item = icon(new Support(family, CARD_COLORS[i]));
            card.selected = () -> editor.filter().supportFamilies().contains(family);
            card.setTooltip(Tooltip.create(switch (family) {
                case CLEAR_GLASS -> label("clear_help");
                case CONCRETE -> label("concrete_help");
                default -> name;
            }));
            filterControls.add(card);
        }

        colorsY = materialsY + 15 + FAMILIES.length / familyColumns * familyStep;
        int colorColumns = bodyWidth >= 148 ? 8 : 4;
        int cell = (bodyWidth - (colorColumns - 1) * 4) / colorColumns;
        int cellHeight = Math.min(compact ? 16 : height < 320 ? 20 : 24, cell);
        for (int i = 0; i < COLORS.length; i++) {
            Color color = COLORS[i];
            Component name = Component.translatable("color.minecraft." + color.id());
            int column = i % colorColumns;
            int left = column * (bodyWidth + 4) / colorColumns;
            int right = (column + 1) * (bodyWidth + 4) / colorColumns - 4;
            IndustrialButton swatch = control(Section.BODY, INSET + left,
                    colorsY + 14 + i / colorColumns * (cellHeight + 4), right - left, cellHeight, name,
                    Style.COLOR, null, () -> {
                        editor.startPaint(color);
                        editor.endPaint();
                        refreshContent();
                    });
            swatch.swatch = swatchColor(color);
            swatch.selected = () -> editor.filter().colors().contains(color);
            swatch.setTooltip(Tooltip.create(name));
            filterControls.add(swatch);
            swatches.put(swatch, color);
        }
        int quickY = colorsY + 16 + COLORS.length / colorColumns * (cellHeight + 4);
        int actionWidth = (bodyWidth - 8) / 3;
        filterControls.add(action(Section.BODY, INSET, quickY, actionWidth, label("all"),
                () -> edit(() -> editor.setColors(EnumSet.allOf(Color.class)))));
        filterControls.add(action(Section.BODY, INSET + actionWidth + 4, quickY, actionWidth, label("none"),
                () -> edit(() -> editor.setColors(Set.of()))));
        filterControls.add(action(Section.BODY, INSET + 2 * (actionWidth + 4), quickY, actionWidth, label("invert"),
                () -> edit(editor::invertColors)));
        previewY = quickY + 24;
        sampleColumns = Math.max(1, (bodyWidth - 32) / SAMPLE);
        more = action(Section.BODY, INSET + bodyWidth - 32, previewY + 15, 32, label("more", 0), () -> {
            expanded = !expanded;
            refreshContent();
        });

        Component undoLabel = label("undo");
        Component resetLabel = label("reset");
        Component doneLabel = label("done");
        int footerWidth = bodyWidth - 8;
        int undoWidth = actionWidth;
        int resetWidth = actionWidth;
        int undoMin = font.width(undoLabel) + 6;
        int resetMin = font.width(resetLabel) + 6;
        int doneMin = font.width(doneLabel) + 6;
        int extra = footerWidth - undoMin - resetMin - doneMin;
        if (extra >= 0 && Math.max(Math.max(undoMin, resetMin), doneMin) > actionWidth) {
            undoWidth = undoMin + extra / 3;
            resetWidth = resetMin + extra / 3;
        }
        undo = action(Section.FOOTER, INSET, 6, undoWidth, undoLabel, () -> edit(editor::undo));
        undo.setTooltip(Tooltip.create(label("undo_help")));
        IndustrialButton reset = action(Section.FOOTER, INSET + undoWidth + 4, 6, resetWidth, resetLabel,
                () -> edit(editor::reset));
        filterControls.add(reset);
        reset.setTooltip(Tooltip.create(label("reset_help")));
        control(Section.FOOTER, INSET + undoWidth + resetWidth + 8, 6, footerWidth - undoWidth - resetWidth, 17,
                doneLabel, Style.PRIMARY, null, this::onClose);
        discard = action(Section.FOOTER, INSET, 28, bodyWidth, label("discard"), () -> {
            preferences.cancelActivation();
            editor.discard();
            preferences.saveFailed = false;
            beginClose();
        });

        refreshContent();
        if (focusedLabel != null) {
            for (IndustrialButton control : controls) {
                if (control.visible && control.active && control.getMessage().equals(focusedLabel)) {
                    if (resizingPanel) {
                        super.setFocused(control);
                    } else {
                        setFocused(control);
                    }
                    break;
                }
            }
        }
    }

    private IndustrialButton action(Section section, int x, int y, int w, @NonNull Component message, Runnable action) {
        return control(section, x, y, w, 17, message, Style.PLAIN, null, action);
    }

    private IndustrialButton control(Section section, int x, int y, int w, int h, @NonNull Component message,
                                     Style style, @Nullable String glyph, Runnable action) {
        IndustrialButton button = new IndustrialButton(this, section, x, y, w, h, message, style, glyph, action);
        controls.add(addWidget(button));
        if (style == Style.ICON || style == Style.PLAIN || style == Style.PRIMARY) {
            button.setTooltip(Tooltip.create(message));
        }
        return button;
    }

    private @NonNull Component switchLabel() {
        if (!preferences.canActivate()) {
            return label("switch_protected");
        }
        if (!allowed.getAsBoolean()) {
            return label("switch_unavailable");
        }
        if (!editor.filter().hasSupports()) {
            return label("switch_empty");
        }
        return label(preferences.activate ? "switch_on" : "switch_off");
    }

    private @NonNull Component motionLabel() {
        return label(animations() ? "motion_on" : "motion_off");
    }

    private void edit(Runnable action) {
        action.run();
        refreshContent();
    }

    private void refreshContent() {
        var filter = editor.filter();
        int supports = editor.supports().size();
        familyCount = label("ratio", filter.supportFamilies().size(), FAMILIES.length);
        colorCount = label("ratio", filter.colors().size(), COLORS.length);
        supportCount = label("supports", supports);
        sampleCount = expanded ? supports : Math.min(Math.min(sampleColumns, 7), supports);
        more.visible = supports > Math.min(sampleColumns, 7);
        more.setMessage(expanded ? label("less") : label("more", supports - sampleCount));
        more.setTooltip(Tooltip.create(label(expanded ? "less_help" : "more_help")));
        int rows = Mth.positiveCeilDiv(sampleCount, sampleColumns);
        noteY = previewY + 15 + Math.max(more.visible ? 1 : 0, rows) * SAMPLE;
        String note;
        if (filter.supportFamilies().isEmpty()) {
            note = "no_family";
        } else if (supports == 0) {
            note = "no_color";
        } else if (filter.supportFamilies().contains(SupportFamily.CLEAR_GLASS)) {
            note = supports == 1 ? "clear_only" : "clear_help";
        } else {
            note = "excluded";
        }
        notes = font.split(label(note), bodyWidth);
        contentHeight = noteY + notes.size() * font.lineHeight + 8;

        boolean canEdit = editor.canEdit();
        for (IndustrialButton control : filterControls) {
            control.active = canEdit;
        }
        undo.active = editor.canUndo();
        discard.visible = preferences.saveFailed;
        status = preferences.saveFailed ? label("save_error")
                : canEdit ? null : label(editor.loadStatus() == LoadStatus.INVALID ? "damaged" : "read_only");
        var message = status;
        statusLines = message == null ? List.of() : font.split(message, bodyWidth);
        footerHeight = (discard.visible ? 51 : FOOTER) + statusLines.size() * font.lineHeight;
        fitPanelHeight();
    }

    private void fitPanelHeight() {
        int desiredHeight = preferences.height < 0 ? HEADER + contentHeight + footerHeight : preferences.height;
        panelHeight = PanelSize.height(desiredHeight, height - MARGIN);
        bodyHeight = Math.max(0, panelHeight - HEADER - footerHeight);
        positionPanel();
    }

    private void positionPanel() {
        int right = Math.max(0, width - panelWidth - MARGIN);
        int bottom = Math.max(0, height - panelHeight - MARGIN);
        int dockY = Math.max(MARGIN, (height - 310) / 2);
        panelLeft = preferences.x < 0 ? right : Mth.clamp(preferences.x, 0, right);
        // La position au repos est bornée. Le décalage d'entrée peut franchir le bord droit.
        panelX = panelLeft + slide;
        panelY = Math.min(preferences.y < 0 ? dockY : Math.max(0, preferences.y), bottom);
        scroll = Mth.clamp(scroll, 0, maxScroll());
        if (scrollMotion.target() > maxScroll()) {
            scrollMotion.snap(scroll);
        }
        positionControls();
    }

    private void settleSlide() {
        slideMotion.snap(0);
        slide = 0;
        positionPanel();
    }

    @Override
    public @NonNull ScreenRectangle getRectangle() {
        return new ScreenRectangle(panelX, panelY, panelWidth, panelHeight);
    }

    private void positionControls() {
        for (IndustrialButton control : controls) {
            int top = switch (control.section) {
                case HEADER -> panelY;
                case BODY -> bodyTop() - scroll;
                case FOOTER -> bodyBottom();
            };
            control.setX(panelX + control.left);
            control.setY(top + control.top);
        }
    }

    private int bodyTop() {
        return panelY + HEADER;
    }

    private int bodyBottom() {
        return bodyTop() + bodyHeight;
    }

    private int maxScroll() {
        return Math.max(0, contentHeight - bodyHeight);
    }

    private void scrollTo(int value, boolean animate) {
        int target = Mth.clamp(value, 0, maxScroll());
        if (animations() && animate) {
            scrollMotion.animateTo(target, System.nanoTime(), SCROLL_NS);
        } else {
            scrollMotion.snap(target);
            scroll = target;
            positionControls();
        }
    }

    boolean canPointAt(IndustrialButton button, double y) {
        return !closing && (button.section != Section.BODY || y >= bodyTop() && y < bodyBottom());
    }

    boolean inBody(int top, int bottom) {
        return bottom > bodyTop() && top < bodyBottom();
    }

    @Override
    public void setFocused(@Nullable GuiEventListener listener) {
        super.setFocused(listener);
        if (listener instanceof IndustrialButton button && button.section == Section.BODY
                && !minecraft.getLastInputType().isMouse()) {
            if (button.getY() < bodyTop()) {
                scrollTo(button.top, false);
            } else if (button.getBottom() > bodyBottom()) {
                scrollTo(button.top + button.getHeight() - bodyHeight, false);
            } else if (scrollMotion.target() > button.top
                    || scrollMotion.target() + bodyHeight < button.top + button.getHeight()) {
                scrollTo(scroll, false);
            }
        }
    }

    @Override
    public void extractRenderState(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (rebuild) {
            buildPanel();
        }
        frameTime = System.nanoTime();
        appear = visibility.valueAt(frameTime);
        int nextSlide = Math.round(slideMotion.valueAt(frameTime));
        int nextScroll = Mth.clamp(Math.round(scrollMotion.valueAt(frameTime)), 0, maxScroll());
        if (nextSlide != slide || nextScroll != scroll) {
            slide = nextSlide;
            scroll = nextScroll;
            positionPanel();
        }
        if (appear < .02f) {
            return;
        }

        Industrial.frame(graphics, panelX, panelY, panelWidth, panelHeight,
                surface(SURFACE), fade(EDGE), fade(INNER_EDGE));
        drawHeader(graphics, mouseX, mouseY);
        graphics.enableScissor(panelX + 2, bodyTop(), panelX + panelWidth - 2, bodyBottom());
        if (bodyHeight > 0) {
            drawBody(graphics, mouseX, mouseY);
            drawControls(graphics, mouseX, mouseY, delta, Section.BODY);
        }
        graphics.disableScissor();
        graphics.horizontalLine(panelX + 2, panelX + panelWidth - 3, bodyBottom(), fade(INNER_EDGE));
        drawControls(graphics, mouseX, mouseY, delta, Section.HEADER);
        drawControls(graphics, mouseX, mouseY, delta, Section.FOOTER);
        drawLines(graphics, statusLines, bodyBottom() + (discard.visible ? 47 : 24), COPPER);
        drawResizeGrip(graphics, mouseX, mouseY);
    }

    private void drawResizeGrip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        boolean hover = !closing && (resizingPanel || isResizeGrip(mouseX, mouseY));
        int bottom = panelY + panelHeight - 3;
        int ink = fade(hover ? COPPER : EDGE);
        Industrial.grip(graphics, panelX, bottom, ink);
        if (hover) {
            graphics.requestCursor(CursorTypes.RESIZE_ALL);
        }
    }

    private boolean isResizeGrip(double x, double y) {
        return x >= panelX && x < panelX + GRIP
                && y >= panelY + panelHeight - GRIP && y < panelY + panelHeight;
    }

    private void drawHeader(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        Industrial.stripes(graphics, panelX, panelY, panelWidth, fade(INNER_EDGE));
        int badgeWidth = Math.min(55, font.width(menuKey) + 10);
        int badgeX = panelX + panelWidth - 52 - badgeWidth;
        if (badgeX >= panelX + 80) {
            graphics.outline(badgeX, panelY + 9, badgeWidth, 14, fade(INNER_EDGE));
            drawLabel(graphics, menuKey, badgeX + badgeWidth / 2, panelY + 12, badgeWidth - 4, fade(DIM), true);
        }
        int titleWidth = (badgeX >= panelX + 80 ? badgeX - panelX - 4 : panelWidth - 49) - INSET;
        drawLabel(graphics, getTitle(), panelX + INSET, panelY + 12, titleWidth, fade(TEXT), false);
        graphics.horizontalLine(panelX + 2, panelX + panelWidth - 3, bodyTop() - 1, fade(INNER_EDGE));
        if (!closing && mouseX >= panelX && mouseX < panelX + panelWidth - 48 && mouseY >= panelY && mouseY < bodyTop()) {
            graphics.requestCursor(CursorTypes.RESIZE_ALL);
        }
    }

    private void drawBody(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int origin = bodyTop() - scroll;
        drawSection(graphics, MATERIALS_TITLE, familyCount, origin + materialsY);
        drawSection(graphics, COLORS_TITLE, colorCount, origin + colorsY);
        drawSection(graphics, PREVIEW_TITLE, supportCount, origin + previewY);
        for (int i = 0; i < sampleCount; i++) {
            int x = panelX + INSET + i % sampleColumns * SAMPLE;
            int y = origin + previewY + 15 + i / sampleColumns * SAMPLE;
            if (inBody(y, y + SAMPLE)) {
                var stack = icon(editor.supports().get(i));
                drawIcon(graphics, stack, x + 2, y + 2);
                if (mouseX >= x && mouseX < x + SAMPLE && mouseY >= Math.max(y, bodyTop())
                        && mouseY < Math.min(y + SAMPLE, bodyBottom())) {
                    graphics.setTooltipForNextFrame(font, stack.getHoverName(), mouseX, mouseY);
                }
            }
        }
        drawLines(graphics, notes, origin + noteY, DIM);
        if (maxScroll() > 0) {
            int barX = panelX + panelWidth - 6;
            int barLength = Math.max(4, bodyHeight * bodyHeight / contentHeight);
            int barY = bodyTop() + (bodyHeight - barLength) * scroll / maxScroll();
            graphics.fill(barX, bodyTop(), barX + 2, bodyBottom(), fade(INNER_EDGE));
            graphics.fill(barX, barY, barX + 2, barY + barLength, fade(COPPER));
            if (scroll < maxScroll()) {
                int bottom = bodyBottom() - 3;
                for (int i = 0; i < 3; i++) {
                    graphics.horizontalLine(barX - i, barX + 1 + i, bottom - i, fade(COPPER));
                }
            }
        }
    }

    void drawIcon(GuiGraphicsExtractor graphics, @NonNull ItemStack stack, int x, int y) {
        if (appear >= .3f) {
            graphics.fakeItem(stack, x, y);
        }
    }

    private void drawControls(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, Section section) {
        for (IndustrialButton control : controls) {
            if (control.section == section && (section != Section.BODY || inBody(control.getY(), control.getBottom()))) {
                control.extractRenderState(graphics, mouseX, mouseY, delta);
            }
        }
    }

    private void drawSection(GuiGraphicsExtractor graphics, @NonNull Component title, @NonNull Component count, int y) {
        if (inBody(y, y + font.lineHeight)) {
            int countWidth = font.width(count);
            drawLabel(graphics, title, panelX + INSET, y, bodyWidth - countWidth - 5, fade(COPPER), false);
            graphics.text(font, count, panelX + INSET + bodyWidth - countWidth, y, fade(DIM), true);
        }
    }

    private void drawLines(GuiGraphicsExtractor graphics, List<FormattedCharSequence> lines, int y, int color) {
        for (var line : lines) {
            graphics.text(font, Objects.requireNonNull(line), panelX + INSET, y, fade(color), true);
            y += font.lineHeight;
        }
    }

    void drawLabel(GuiGraphicsExtractor graphics, @NonNull Component text, int x, int y, int maxWidth, int color,
                   boolean center) {
        if (maxWidth <= 0) {
            return;
        }
        if (font.width(text) > maxWidth) {
            var shortened = font.plainSubstrByWidth(text.getString(), Math.max(0, maxWidth - font.width("…"))) + "…";
            if (center) {
                x -= font.width(shortened) / 2;
            }
            graphics.text(font, shortened, x, y, color, false);
        } else {
            graphics.text(font, text, center ? x - font.width(text) / 2 : x, y, color, false);
        }
    }

    private @NonNull ItemStack icon(Support support) {
        return Objects.requireNonNull(icons.computeIfAbsent(support, key -> {
            String id = key.family() == SupportFamily.CLEAR_GLASS ? "glass"
                    : Objects.requireNonNull(key.color(), "Teinte requise pour un support coloré").id()
                            + "_" + key.family().id();
            return new ItemStack(BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id)));
        }));
    }

    @Override
    public boolean mouseClicked(@NonNull MouseButtonEvent event, boolean doubleClick) {
        if (closing || appear < .02f) {
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (isResizeGrip(event.x(), event.y())) {
                settleSlide();
                resizingPanel = true;
                resizeRight = panelLeft + panelWidth;
                resizeTop = panelY;
                dragOffsetX = (int) event.x() + panelWidth;
                dragOffsetY = (int) event.y() - panelHeight;
                scrollTo(scroll, false);
                return true;
            }
            IndustrialButton swatch = swatchAt(event.x(), event.y());
            if (swatch != null && editor.canEdit()) {
                var color = Objects.requireNonNull(swatches.get(swatch), "Teinte associée à la commande");
                scrollTo(scroll, false);
                setFocused(swatch);
                swatch.playDownSound(minecraft.getSoundManager());
                painting = true;
                editor.startPaint(color);
                refreshContent();
                return true;
            }
            if (event.x() >= panelX && event.x() < panelX + panelWidth - 48
                    && event.y() >= panelY && event.y() < bodyTop()) {
                settleSlide();
                draggingPanel = true;
                dragOffsetX = (int) event.x() - panelX;
                dragOffsetY = (int) event.y() - panelY;
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(@NonNull MouseButtonEvent event, double deltaX, double deltaY) {
        if (closing) {
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && resizingPanel) {
            resizePanel((int) event.x(), (int) event.y());
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && draggingPanel) {
            preferences.x = Mth.clamp((int) event.x() - dragOffsetX, 0, Math.max(0, width - panelWidth - MARGIN));
            preferences.y = Mth.clamp((int) event.y() - dragOffsetY, 0, Math.max(0, height - panelHeight - MARGIN));
            positionPanel();
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && painting) {
            // Échantillonne le trajet pour inclure une case franchie entre deux événements souris.
            int steps = Mth.clamp((int) Math.ceil(Math.max(Math.abs(deltaX), Math.abs(deltaY)) / 4), 1, 200);
            boolean changed = false;
            for (int i = 1; i <= steps; i++) {
                double remaining = 1 - (double) i / steps;
                IndustrialButton swatch = swatchAt(event.x() - deltaX * remaining, event.y() - deltaY * remaining);
                if (swatch != null) {
                    var color = Objects.requireNonNull(swatches.get(swatch), "Teinte associée à la commande");
                    changed |= editor.paint(color);
                }
            }
            if (changed) {
                refreshContent();
            }
            return true;
        }
        return super.mouseDragged(event, deltaX, deltaY);
    }

    private void resizePanel(int mouseX, int mouseY) {
        int desiredWidth = PanelSize.width(dragOffsetX - mouseX, Math.min(resizeRight, width - MARGIN));
        int desiredHeight = PanelSize.height(mouseY - dragOffsetY, height - MARGIN - resizeTop);
        if (desiredWidth == panelWidth && desiredHeight == panelHeight) {
            return;
        }
        preferences.width = desiredWidth;
        preferences.height = desiredHeight;
        preferences.x = resizeRight - desiredWidth;
        preferences.y = resizeTop;
        if (desiredWidth != panelWidth) {
            buildPanel();
        } else {
            fitPanelHeight();
        }
    }

    private IndustrialButton swatchAt(double x, double y) {
        for (IndustrialButton swatch : swatches.keySet()) {
            if (swatch.isMouseOver(x, y)) {
                return swatch;
            }
        }
        return null;
    }

    @Override
    public boolean mouseReleased(@NonNull MouseButtonEvent event) {
        if (closing) {
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && (draggingPanel || resizingPanel || painting)) {
            finishGesture();
            return true;
        }
        return super.mouseReleased(event);
    }

    private void finishGesture() {
        draggingPanel = false;
        resizingPanel = false;
        painting = false;
        editor.endPaint();
        setDragging(false);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (closing || painting || draggingPanel || resizingPanel) {
            return true;
        }
        if (x >= panelX && x < panelX + panelWidth && y >= bodyTop() && y < bodyBottom() && maxScroll() > 0) {
            scrollTo(Math.round(scrollMotion.target()) - (int) Math.round(vertical * 24), true);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(@NonNull KeyEvent event) {
        if (closing) {
            return true;
        }
        if (event.input() == InputConstants.KEY_ESCAPE && workbenchParent!=null) {
            finishGesture();
            if (save()) {
                leavingForMenu=true;
                minecraft.gui.setScreen(workbenchParent);
            }
            else refreshContent();
            return true;
        }
        if (event.input() == InputConstants.KEY_PAGEUP || event.input() == InputConstants.KEY_PAGEDOWN) {
            if (!painting && !resizingPanel) {
                scrollTo(Math.round(scrollMotion.target()) + (event.input() == InputConstants.KEY_PAGEUP
                        ? -bodyHeight : bodyHeight), true);
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void tick() {
        if (closing) {
            if (visibility.valueAt(System.nanoTime()) == 0) {
                returnToGame();
            }
            return;
        }
        if (!minecraft.isWindowActive() && (draggingPanel || resizingPanel || painting || isDragging())) {
            finishGesture();
        }
        activationButton.active = allowed.getAsBoolean() && preferences.canActivate() && editor.filter().hasSupports();
        if (!activationButton.active || !minecraft.isWindowActive()) {
            preferences.cancelActivation();
        }
        Component message = switchLabel();
        if (!message.equals(activationButton.getMessage())) {
            activationButton.setMessage(message);
        }
    }

    @Override
    public void extractBackground(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        // Le fond est le monde, visible autour du panneau et à travers son fond anthracite.
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public @NonNull Component getNarrationMessage() {
        var message = label("narration", editor.filter().supportFamilies().size(),
                editor.filter().colors().size(), editor.supports().size());
        var detail = status;
        return detail == null ? message : Component.empty().append(message).append(" ").append(detail);
    }

    @Override
    public void onClose() {
        if (closing) {
            return;
        }
        finishGesture();
        if (save()) {
            beginClose();
        } else {
            refreshContent();
            setFocused(discard);
            scheduleNarration();
        }
    }

    private void returnToGame() {
        super.onClose();
        if (preferences.activate && allowed.getAsBoolean() && editor.filter().hasSupports() && minecraft.gui.screen() == null) {
            preferences.cancelActivation();
            activateOnReturn.run();
        }
    }

    private void beginClose() {
        closing = true;
        if (!animations() || appear == 0) {
            returnToGame();
            return;
        }
        long now = System.nanoTime();
        // Repart du dernier état dessiné si la fermeture interrompt l'ouverture.
        visibility.snap(appear);
        slideMotion.snap(slide);
        visibility.animateTo(0, now, CLOSE_NS, PanelTransition.Curve.EASE_IN);
        slideMotion.animateTo(SLIDE_DISTANCE, now, CLOSE_NS, PanelTransition.Curve.EASE_IN);
        scrollTo(scroll, false);
    }

    private void openHudSettings() {
        finishGesture();
        if (save()) {
            leavingForMenu = true;
            minecraft.gui.setScreen(new HudSettingsScreen(this, preferences.store, hudToggleKey, this::animations));
        } else {
            refreshContent();
            setFocused(discard);
            scheduleNarration();
        }
    }

    @Override
    public void removed() {
        finishGesture();
        if (!closing && !leavingForMenu && !Navigation.hidden(this)) {
            closing = true;
            save();
        }
    }

    private boolean save() {
        try {
            editor.save();
            preferences.saveFailed = false;
            return true;
        } catch (IOException | SecurityException error) {
            LOGGER.warn("[Redstone Studio] Sauvegarde du filtre AutoDust refusée ({})",
                    error.getClass().getSimpleName());
            preferences.cancelActivation();
            preferences.saveFailed = true;
            return false;
        }
    }

    Minecraft client() {
        return minecraft;
    }

    int opacity() {
        return preferences.opacity;
    }

    void setOpacity(int opacity) {
        preferences.opacity = Mth.clamp(opacity, 75, 100);
        this.opacity.setMessage(label("opacity", opacity()));
    }

    boolean animations() {
        return preferences.animations();
    }

    long frameTime() {
        return frameTime;
    }

    int fade(int color) {
        return fade(color, 1);
    }

    int fade(int color, float strength) {
        return ((int) ((color >>> 24) * appear * strength) << 24) | (color & 0xFFFFFF);
    }

    int surface(int color) {
        return fade((255 * opacity() / 100 << 24) | (color & 0xFFFFFF));
    }
}
