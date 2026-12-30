package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.autodust.AutoDustScreen;
import fr.guimex.redstoneengineering.config.AutoDustFilter.Color;
import fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily;
import fr.guimex.redstoneengineering.config.ConfigurationStore;
import fr.guimex.redstoneengineering.config.HudPreferences;
import fr.guimex.redstoneengineering.config.HudPreferences.Anchor;
import fr.guimex.redstoneengineering.config.HudPreferences.Format;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

import static fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest.*;
import static fr.guimex.redstoneengineering.gametest.ShortcutClientGameTest.*;

public final class HudClientGameTest implements FabricClientGameTest {
    private static final String PANEL = "screen.redstoneengineering.autodust.";
    private static final String HUD = "hud.redstoneengineering.autodust.";
    private static final String TOGGLE = "key.redstoneengineering.autodust_toggle";
    private static final String HOLD = "key.redstoneengineering.autodust_hold";
    private static final int F9 = InputConstants.KEY_F9;
    private static final int REBOUND = InputConstants.KEY_F10;
    private static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT;

    @Override
    public void runTest(@NonNull ClientGameTestContext context) {
        try (var world = context.worldBuilder().adjustSettings(
                settings -> settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand("gamerule minecraft:advance_time false");
            world.getServer().runCommand("time set noon");
            setDisplay(context, 1280, 720, 2, "en_us");
            context.getInput().lookAt(0, -16);
            clearChat(context);
            exerciseCompact(context);
            selectFilterAndFormat(context);
            world.getServer().runCommand("time set midnight");
            setDisplay(context, 960, 720, 3, "fr_fr");
            clearChat(context);
            exerciseDetailedAndHold(context);
            setDisplay(context, 1280, 720, 2, "fr_fr");
            exercisePositionAndSettings(context);
        }
        assertHud(context, null);
    }

    private static void exerciseCompact(ClientGameTestContext context) {
        var input = context.getInput();
        input.pressKey(F9);
        assertHud(context, Format.COMPACT);
        context.waitTicks(5);
        context.takeScreenshot("mission-13-3-compact-clair-en-gui2");
        input.pressKey(InputConstants.KEY_F1);
        context.waitFor(client -> client.gui.hud.isHidden());
        assertHud(context, null);
        input.pressKey(InputConstants.KEY_F1);
        assertHud(context, Format.COMPACT);
        input.pressKey(F9);
        assertHud(context, null);
        check(Boolean.TRUE.equals(context.computeOnClient(_ -> noticePending())), "Notification de bascule attendue");
        context.takeScreenshot("mission-13-3-notification-en-gui2");
    }

    private static void selectFilterAndFormat(ClientGameTestContext context) {
        open(context);
        click(context, PANEL + "family.wool");
        click(context, "color.minecraft.white");
        openHudSettings(context);
        click(context, HUD + "format");
        check(saved().hud().equals(HudPreferences.defaults()), "Le brouillon HUD ne doit pas écrire");
        applyAndReturnToGame(context);
        check(saved().hud().format() == Format.DETAILED, "Format détaillé sauvegardé");
        check(!saved().filter().supportFamilies().contains(SupportFamily.WOOL)
                && !saved().filter().colors().contains(Color.WHITE), "Filtre réduit sauvegardé");
    }

    private static void exerciseDetailedAndHold(ClientGameTestContext context) {
        var input = context.getInput();
        bind(context, TOGGLE, keyboard(REBOUND));
        bind(context, HOLD, keyboard(InputConstants.KEY_Y));
        input.holdKey(InputConstants.KEY_Y);
        assertHud(context, Format.MINIMAL);
        context.waitTicks(5);
        context.takeScreenshot("mission-13-3-maintien-minimal-sombre-fr-gui3");
        input.releaseKey(InputConstants.KEY_Y);
        assertHud(context, null);
        check(saved().hud().format() == Format.DETAILED, "Le maintien conserve le format choisi");
        check(Boolean.FALSE.equals(context.computeOnClient(_ -> noticePending())), "Le maintien ne notifie pas l’arrêt");

        input.pressKey(REBOUND);
        assertHud(context, Format.DETAILED);
        input.holdKey(InputConstants.KEY_Y);
        assertHud(context, Format.DETAILED);
        input.releaseKey(InputConstants.KEY_Y);
        assertHud(context, Format.DETAILED);
        context.waitTicks(5);
        context.takeScreenshot("mission-13-3-detaille-sombre-fr-gui3-touche-f10");

        context.runOnClient(client -> {
            try {
                var window = client.getWindow();
                var focused = window.getClass().getDeclaredField("focused");
                focused.setAccessible(true);
                boolean pause = client.options.pauseOnLostFocus;
                client.options.pauseOnLostFocus = false;
                try {
                    focused.setBoolean(window, false);
                    client.tick();
                } finally {
                    focused.setBoolean(window, true);
                    client.options.pauseOnLostFocus = pause;
                }
            } catch (ReflectiveOperationException error) {
                throw new AssertionError("Perte de focus simulée inaccessible", error);
            }
        });
        context.waitTicks(4);
        assertHud(context, null);
        open(context);
        openHudSettings(context);
        context.waitTicks(5);
        context.takeScreenshot("mission-13-3-reglages-fr-gui3");
        click(context, HUD + "cancel");
        context.waitForScreen(AutoDustScreen.class);
        input.pressKey(InputConstants.KEY_ESCAPE);
        assertClosed(context);
        bind(context, TOGGLE, keyboard(F9));
        bind(context, HOLD, InputConstants.UNKNOWN);
    }

    private static void exercisePositionAndSettings(ClientGameTestContext context) {
        var input = context.getInput();
        input.pressKey(F9);
        assertHud(context, Format.DETAILED);
        int[] box = Objects.requireNonNull(context.computeOnClient(_ -> {
            var bounds = field(hud(), "bounds");
            return new int[]{(int) field(bounds, "x"), (int) field(bounds, "y"),
                    (int) field(bounds, "width"), (int) field(bounds, "height")};
        }), "Dimensions du HUD attendues");
        open(context);
        assertHud(context, null);
        openHudSettings(context);
        context.waitTicks(5);
        context.takeScreenshot("mission-13-3-reglages-fr-gui2");
        click(context, HUD + "position");
        context.waitFor(client -> {
            var screen = client.gui.screen();
            return screen != null && screen.getTitle().getString().equals("Déplacer l’affichage");
        });
        drag(context, box[0] + 4, box[1] + box[3] - 4, box[0] - 19, box[1] + box[3] + 16);
        drag(context, box[0] + box[2] - 16, box[1] + 12, 118, 209);
        context.takeScreenshot("mission-13-3-editeur-fr-gui2");
        click(context, HUD + "back");
        click(context, HUD + "notifications");
        click(context, HUD + "opacity");
        applyAndReturnToGame(context);
        var hud = saved().hud();
        check(hud.scale() > 100 && hud.position().anchor() == Anchor.BOTTOM_LEFT, "Taille et position persistées");
        check(!hud.notifications(), "Notification réglable");
        check(hud.opacity() < HudPreferences.defaults().opacity(), "Opacité réglable");
        input.pressKey(F9);
        assertHud(context, Format.DETAILED);
        input.pressKey(F9);
        assertHud(context, null);
        check(Boolean.FALSE.equals(context.computeOnClient(_ -> noticePending())), "Notification désactivée");

        open(context);
        openHudSettings(context);
        click(context, HUD + "format");
        applyAndReturnToGame(context);
        input.pressKey(F9);
        assertHud(context, Format.MINIMAL);
        context.waitTicks(5);
        context.takeScreenshot("mission-13-3-minimal-bascule-fr-gui2");
        open(context);
        openHudSettings(context);
        click(context, HUD + "enabled");
        applyAndReturnToGame(context);
        check(!saved().hud().enabled(), "Préférence HUD coupé sauvegardée");
        input.pressKey(F9);
        context.waitTicks(5);
        assertHud(context, null);

        open(context);
        openHudSettings(context);
        var filter = saved().filter();
        click(context, HUD + "reset");
        applyAndReturnToGame(context);
        check(saved().hud().equals(HudPreferences.defaults()) && saved().filter().equals(filter),
                "Réinitialisation du HUD indépendante du filtre");
    }

    private static void drag(ClientGameTestContext context, int x, int y, int endX, int endY) {
        moveGuiCursor(context, x, y);
        context.getInput().holdMouse(LEFT);
        moveGuiCursor(context, endX, endY);
        context.getInput().releaseMouse(LEFT);
        context.waitTick();
    }

    private static void openHudSettings(ClientGameTestContext context) {
        click(context, PANEL + "settings");
        context.waitTick();
        click(context, HUD + "settings");
        context.waitFor(client -> {
            var screen = client.gui.screen();
            return screen != null && screen.getTitle().getString().equals("AutoDust en jeu");
        });
    }

    private static void applyAndReturnToGame(ClientGameTestContext context) {
        click(context, HUD + "apply");
        context.waitForScreen(AutoDustScreen.class);
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        assertClosed(context);
    }

    private static ConfigurationStore.LoadResult saved() {
        return new ConfigurationStore(FabricLoader.getInstance().getConfigDir().resolve("redstoneengineering.json"))
                .current();
    }

    private static void clearChat(ClientGameTestContext context) {
        context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
    }

    private static boolean noticePending() {
        return (long) field(hud(), "noticeUntil") != 0;
    }

    private static InputConstants.@NonNull Key keyboard(int key) {
        return InputConstants.Type.KEYBOARD.getOrCreate(key);
    }

    private static void check(boolean valid, String message) {
        if (!valid) {
            throw new AssertionError(message);
        }
    }
}
