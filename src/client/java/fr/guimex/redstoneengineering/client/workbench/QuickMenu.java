package fr.guimex.redstoneengineering.client.workbench;

import fr.guimex.redstoneengineering.client.ui.Industrial;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;

import java.util.List;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;
import static fr.guimex.redstoneengineering.client.workbench.Workbench.Page;

/** Six accès organisés autour du viseur, sans déclenchement au relâchement. */
final class QuickMenu extends Screen {
    private static final List<Page> DEFAULTS = List.of(Page.HOME, Page.BUILD, Page.INSPECT,
            Page.DUST, Page.SCOPE, Page.QUICK);

    QuickMenu() { super(Component.literal("Redstone Studio")); }

    private static Page entry(int slot) {
        try {
            return Page.valueOf(Workbench.book.get("wheel." + slot, DEFAULTS.get(slot).name()));
        } catch (IllegalArgumentException unknown) {
            return DEFAULTS.get(slot);
        }
    }

    static void options(Panel p) {
        p.heading(tr("Menu radial", "Radial menu"));
        p.text(tr("De haut en bas, dans le sens horaire. Clique pour changer d’outil.", "Start at the top and move clockwise. Click to switch tools."));
        for (int i = 0; i < DEFAULTS.size(); i++) {
            int slot = i;
            Page page = entry(i);
            p.pair((i + 1) + " · " + page.title(), () -> {
                Page next = Page.values()[(page.ordinal() + 1) % Page.values().length];
                Workbench.save(p, "wheel." + slot, next.name());
                p.refresh();
            }, tr("Rétablir ", "Reset ") + (i + 1), () -> {
                Workbench.save(p, "wheel." + slot, DEFAULTS.get(slot).name());
                p.refresh();
            });
        }
    }

    @Override public boolean keyPressed(@NonNull KeyEvent event) {
        int slot = event.input() - InputConstants.KEY_1;
        if (slot >= 0 && slot < DEFAULTS.size()) {
            Workbench.open(entry(slot));
            return true;
        }
        return super.keyPressed(event);
    }

    @Override protected void init() {
        for (int i = 0; i < DEFAULTS.size(); i++) {
            Page page = entry(i);
            double angle = i * Math.PI / 3;
            int x = width / 2 + (int) Math.round(99 * Math.sin(angle));
            int y = height / 2 - (int) Math.round(58 * Math.cos(angle));
            addRenderableWidget(new Industrial.Control(font, x-44, y-10, 88, 20, page.title(),
                    () -> Workbench.open(page), Industrial.Style.PLAIN, false, ItemStack.EMPTY));
        }
    }

    @Override public void extractBackground(@NonNull GuiGraphicsExtractor g, int mx, int my, float delta) {
        if (Industrial.blur) extractBlurredBackground(g);
        for (int i = 0; i < 72; i++) {
            double theta = Math.PI * i / 36;
            int x = width / 2 + (int) Math.round(99 * Math.sin(theta));
            int y = height / 2 - (int) Math.round(58 * Math.cos(theta));
            g.fill(x, y, x + 2, y + 2, Industrial.COPPER);
        }
    }

    @Override public boolean isPauseScreen() { return false; }
}
