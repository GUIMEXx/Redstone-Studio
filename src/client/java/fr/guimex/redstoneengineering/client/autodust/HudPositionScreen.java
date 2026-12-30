package fr.guimex.redstoneengineering.client.autodust;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import fr.guimex.redstoneengineering.client.autodust.HudLayout.Area;
import fr.guimex.redstoneengineering.client.autodust.HudLayout.Bounds;
import fr.guimex.redstoneengineering.config.HudPreferences;
import fr.guimex.redstoneengineering.config.HudPreferences.Anchor;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.NonNull;

import static fr.guimex.redstoneengineering.client.autodust.HudWidget.label;
import static fr.guimex.redstoneengineering.client.autodust.IndustrialButton.COPPER;
import static fr.guimex.redstoneengineering.client.autodust.IndustrialButton.TEXT;

/** Seul cet écran interprète les gestes sur le HUD. */
final class HudPositionScreen extends Screen implements fr.guimex.redstoneengineering.client.workbench.Navigation.Page {
    @Override public boolean inWorkbench() { return parent.inWorkbench(); }
    private static final int GRIP = 9;
    private static final @NonNull Component HELP = label("position_help");
    private final HudSettingsScreen parent;
    private Bounds startBounds;
    private HudPreferences startPreferences;
    private double startX;
    private double startY;
    private boolean resizing;

    HudPositionScreen(HudSettingsScreen parent) {
        super(label("position"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        startBounds = null;
        addRenderableWidget(Button.builder(label("back"), _ -> onClose())
                .bounds((width - 100) / 2, height - 41, 100, 17).build());
    }

    @Override
    public void extractBackground(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, width, height, 0x30000000);
    }

    @Override
    public void extractRenderState(@NonNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        var draft = parent.draft();
        var card = parent.previewCard();
        Bounds box = bounds(draft, card);
        parent.widget().draw(graphics, font, card, box.x(), box.y(), box.scale(), draft.opacity(), 1, 0);
        Anchor anchor = draft.position().anchor();
        int x = gripX(box, anchor);
        int y = gripY(box, anchor);
        graphics.fill(x + 2, y + 2, x + GRIP - 2, y + GRIP - 2, COPPER);
        if ((resizing && startBounds != null) || onGrip(box, anchor, mouseX, mouseY)) {
            graphics.requestCursor(CursorTypes.RESIZE_EW);
        } else if (startBounds != null || box.contains(mouseX, mouseY)) {
            graphics.requestCursor(CursorTypes.RESIZE_ALL);
        }
        graphics.centeredText(font, HELP, width / 2, height - 51, TEXT);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(@NonNull MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            var draft = parent.draft();
            Bounds box = bounds(draft, parent.previewCard());
            if (box.contains(event.x(), event.y())) {
                startBounds = box;
                startPreferences = draft;
                resizing = onGrip(box, draft.position().anchor(), event.x(), event.y());
                startX = event.x();
                startY = event.y();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(@NonNull MouseButtonEvent event, double deltaX, double deltaY) {
        if (startBounds == null || event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseDragged(event, deltaX, deltaY);
        }
        int dx = (int) Math.round(event.x() - startX);
        int dy = (int) Math.round(event.y() - startY);
        var card = parent.previewCard();
        var anchor = startPreferences.position().anchor();
        if (resizing) {
            int scale = HudLayout.scaleAfterDrag(startPreferences.scale(), anchor.right() ? -dx : dx, card.width());
            var draft = startPreferences.withAppearance(startPreferences.format(), scale, startPreferences.opacity());
            Bounds next = bounds(draft, card);
            int x = anchor.right() ? startBounds.right() - next.width() : startBounds.x();
            int y = anchor.bottom() ? startBounds.bottom() - next.height() : startBounds.y();
            parent.setDraft(draft.withPosition(area(anchor)
                    .positionAt(anchor, x, y, next.width(), next.height())));
        } else {
            int x = startBounds.x() + dx;
            int y = startBounds.y() + dy;
            boolean right = x + startBounds.width() / 2 >= width / 2;
            boolean bottom = y + startBounds.height() / 2 >= height / 2;
            anchor = right ? (bottom ? Anchor.BOTTOM_RIGHT : Anchor.TOP_RIGHT)
                           : (bottom ? Anchor.BOTTOM_LEFT : Anchor.TOP_LEFT);
            var position = area(anchor)
                    .positionAt(anchor, x, y, startBounds.width(), startBounds.height());
            parent.setDraft(startPreferences.withPosition(position));
        }
        return true;
    }

    @Override
    public boolean mouseReleased(@NonNull MouseButtonEvent event) {
        if (startBounds != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            startBounds = null;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public void tick() {
        if (!minecraft.isWindowActive()) {
            startBounds = null;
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

    private Bounds bounds(HudPreferences draft, HudWidget.Card card) {
        return area(draft.position().anchor()).place(draft, card.width(), card.height());
    }

    private Area area(Anchor anchor) {
        var player=minecraft.player;
        return Area.forScreen(width, height, anchor, player != null && !player.getActiveEffects().isEmpty());
    }

    private static boolean onGrip(Bounds box, Anchor anchor, double x, double y) {
        int gripX = gripX(box, anchor);
        int gripY = gripY(box, anchor);
        return x >= gripX && x < gripX + GRIP && y >= gripY && y < gripY + GRIP;
    }

    private static int gripX(Bounds box, Anchor anchor) {
        return anchor.right() ? box.x() : box.right() - GRIP;
    }

    private static int gripY(Bounds box, Anchor anchor) {
        return anchor.bottom() ? box.y() : box.bottom() - GRIP;
    }
}
