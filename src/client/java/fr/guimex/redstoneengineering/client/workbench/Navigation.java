package fr.guimex.redstoneengineering.client.workbench;

import java.util.Objects;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;

/** La page masquée appartient uniquement au monde courant. Aucun rejeu des clics. */
public final class Navigation {
    public interface Page {
        default boolean canResume() { return true; }
        default boolean inWorkbench() { return true; }
    }

    private record Focus(int index, String label, String value, int cursor, int anchor) {
        static Focus capture(Screen screen) {
            if (!(screen.getFocused() instanceof EditBox box)) return null;
            int cursor = box.getCursorPosition();
            // EditBox n'expose que le texte sélectionné. Depuis zéro sa longueur donne l'ancre.
            box.setCursorPosition(0);
            int anchor = box.getHighlighted().length();
            box.setCursorPosition(cursor);
            return new Focus(screen.children().indexOf(box), box.getMessage().getString(),
                    box.getValue(), cursor, anchor);
        }
        void restore(Screen screen) {
            if (index >= 0 && index < screen.children().size()
                    && screen.children().get(index) instanceof EditBox box
                    && label.equals(box.getMessage().getString()) && value.equals(box.getValue())) {
                screen.setFocused(box);
                box.setCursorPosition(cursor);
                box.setHighlightPos(anchor);
            }
        }
    }

    private static Screen hidden;
    private static Focus focus;
    private static InputConstants.Key consumed;

    private Navigation() {}

    static void reset() {
        hidden = null;
        focus = null;
        consumed = null;
    }

    public static boolean intercept(long window, int action, InputConstants.Key key) {
        var client = Minecraft.getInstance();
        if (window != client.getWindow().handle()) return false;
        if (Objects.equals(key,consumed)) {
            if (action == InputConstants.RELEASE) consumed = null;
            if (action != InputConstants.PRESS) return action != InputConstants.RELEASE;
        }
        if (action != InputConstants.PRESS || client.gui.overlay()!=null || !Workbench.menuMatches(key)) return false;
        var current = client.gui.screen();
        if (current instanceof Panel panel && panel.capturing()) return false;
        if (current instanceof QuickMenu) current.onClose();
        else if (current instanceof Page page && page.inWorkbench()) hide(current);
        else return false;
        consumed = key;
        return true;
    }

    public static boolean hidden(Screen screen) { return hidden==screen; }

    public static void hide(Screen current) {
        var gui = Minecraft.getInstance().gui;
        if (gui.screen()!=current) return;
        hidden = current;
        focus = Focus.capture(current);
        gui.setScreen(null);
    }

    static boolean resume(Minecraft client) {
        var target = hidden;
        var saved = focus;
        reset();
        if (!(target instanceof Page page) || !page.canResume()) return false;
        client.gui.setScreen(target);
        if (saved != null && client.gui.screen()==target) saved.restore(target);
        return true;
    }

    public static void home() {
        reset();
        Workbench.homeScreen();
    }
}
