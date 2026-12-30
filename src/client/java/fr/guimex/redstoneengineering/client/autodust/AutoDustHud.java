package fr.guimex.redstoneengineering.client.autodust;

import fr.guimex.redstoneengineering.client.autodust.HudLayout.Area;
import fr.guimex.redstoneengineering.client.autodust.HudLayout.Bounds;
import fr.guimex.redstoneengineering.client.autodust.HudWidget.Card;
import fr.guimex.redstoneengineering.config.ConfigurationStore;
import fr.guimex.redstoneengineering.config.HudPreferences;
import fr.guimex.redstoneengineering.config.HudPreferences.Format;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.NonNull;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Une couche Fabric autonome, dessinée à partir des préférences en mémoire et du mode courant. */
public final class AutoDustHud {
    private static final long NOTICE_NS = 1_500_000_000L;
    private static final long NOTICE_FADE_NS = 150_000_000L;

    private final ConfigurationStore store;
    private final @NonNull KeyMapping toggle;
    private final Supplier<AutoDustMode> mode;
    private final BooleanSupplier animation;
    private final Predicate<Minecraft> gameplay;
    private final HudPresentation presentation = new HudPresentation();
    private final HudWidget widget = new HudWidget();
    private long noticeUntil;
    private Card hint;
    private Card layoutCard;
    private HudPreferences layoutPreferences;
    private int layoutWidth;
    private int layoutHeight;
    private boolean layoutTopReserved;
    private Bounds bounds;

    /** Enregistre la couche du HUD avec les commandes et le contexte fournis par le client. */
    public AutoDustHud(ConfigurationStore store, @NonNull KeyMapping toggle, Supplier<AutoDustMode> mode,
                       BooleanSupplier animation, Predicate<Minecraft> gameplay) {
        this.store = store;
        this.toggle = toggle;
        this.mode = mode;
        this.animation = animation;
        this.gameplay = gameplay;
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("redstoneengineering", "autodust"),
                (graphics, _) -> draw(Minecraft.getInstance(), graphics));
    }

    /** Suit le contexte du HUD et disparaît dès l’ouverture d’un écran ou la reprise de la pose. */
    public void showHint(Minecraft client, @NonNull Component message) {
        HudPreferences preferences = store.current().hud();
        if (preferences.enabled() && preferences.notifications() && isVisibleContext(client)) {
            hint = HudWidget.noticeCard(client.font, message);
            noticeUntil = System.nanoTime() + NOTICE_NS;
        }
    }

    public void activated() {
        hint = null;
        noticeUntil = 0;
    }

    public void toggleStopped(Minecraft client) {
        HudPreferences preferences = store.current().hud();
        if (!preferences.enabled() || !isVisibleContext(client)) {
            clear();
            return;
        }
        long now = System.nanoTime();
        presentation.beginExit(now);
        if (preferences.notifications()) {
            noticeUntil = now + NOTICE_NS;
        }
    }

    public void clear() {
        presentation.reset();
        hint = null;
        noticeUntil = 0;
    }

    public void clearOutsideGameplay(Minecraft client) {
        if ((presentation.format() != null || noticeUntil != 0) && !isVisibleContext(client)) {
            clear();
        }
    }

    private boolean isVisibleContext(Minecraft client) {
        return !client.gui.hud.isHidden() && gameplay.test(client);
    }

    private void draw(Minecraft client, GuiGraphicsExtractor graphics) {
        AutoDustMode active = mode.get();
        if (active == AutoDustMode.OFF && presentation.format() == null && noticeUntil == 0) {
            return;
        }
        var saved = store.current();
        HudPreferences preferences = saved.hud();
        if (!preferences.enabled() || !isVisibleContext(client)) {
            clear();
            return;
        }
        long now = System.nanoTime();
        boolean animate = animation.getAsBoolean();
        presentation.update(preferences, active, true, animate, now);
        Format format = presentation.format();
        if (format != null) {
            Card card = widget.content(client.font, format, presentation.drawnMode(),
                    preferences.information(), saved.filter(), KeyMappingHelper.getBoundKeyOf(toggle));
            Bounds box = bounds(client, graphics, preferences, card);
            float entrance = presentation.entrance();
            // Garder le glissement dans la zone latérale, même sur une petite fenêtre.
            float slide = (1 - entrance) * 7 * (preferences.position().anchor().right() ? 1 : -1);
            widget.draw(graphics, client.font, card, box.x() + slide, box.y(), box.scale(),
                    preferences.opacity(), presentation.alpha(), presentation.glow());
        } else if (active == AutoDustMode.OFF && preferences.notifications() && noticeUntil != 0) {
            long remaining = noticeUntil - now;
            if (remaining <= 0) {
                clear();
                return;
            }
            Card card = hint == null ? widget.notice(client.font) : hint;
            Bounds box = bounds(client, graphics, preferences, card);
            float alpha = animate ? Math.min(1, remaining / (float) NOTICE_FADE_NS) : 1;
            widget.draw(graphics, client.font, card, box.x(), box.y(), box.scale(), preferences.opacity(), alpha, 0);
        }
    }

    private Bounds bounds(Minecraft client, GuiGraphicsExtractor graphics, HudPreferences preferences, Card card) {
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        var player = client.player;
        boolean reserveTop = preferences.position().anchor().right() && ((player != null && !player.getActiveEffects().isEmpty())
                || client.gui.toastManager().getToast(RecipeToast.class, Toast.NO_TOKEN) != null);
        if (bounds == null || layoutCard != card || layoutPreferences != preferences
                || layoutWidth != width || layoutHeight != height || layoutTopReserved != reserveTop) {
            bounds = Area.forScreen(width, height, preferences.position().anchor(), reserveTop)
                    .place(preferences, card.width(), card.height());
            layoutCard = card;
            layoutPreferences = preferences;
            layoutWidth = width;
            layoutHeight = height;
            layoutTopReserved = reserveTop;
        }
        fr.guimex.redstoneengineering.client.overlay.Overlay.reserve(bounds.x(), bounds.y(), bounds.width(), bounds.height());
        return bounds;
    }
}
