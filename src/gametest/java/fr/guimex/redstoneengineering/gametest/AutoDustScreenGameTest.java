package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.autodust.AutoDustScreen;
import fr.guimex.redstoneengineering.config.AutoDustFilter;
import fr.guimex.redstoneengineering.config.AutoDustFilter.Color;
import fr.guimex.redstoneengineering.config.ConfigurationStore;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Set;

public final class AutoDustScreenGameTest implements FabricClientGameTest {
    private static final String PANEL = "screen.redstoneengineering.autodust.";
    private static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT;

    @Override
    public void runTest(@NonNull ClientGameTestContext context) {
        try (var world = context.worldBuilder().adjustSettings(
                settings -> settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            exercisePanel(context);
            exerciseResize(context);
            exerciseCloseInterruptions(context);
            exerciseProtectedFiles(context);
        } catch (IOException error) {
            throw new AssertionError("Fichiers de test indisponibles", error);
        }
    }

    private static void exercisePanel(ClientGameTestContext context) {
        var input = context.getInput();
        Path config = FabricLoader.getInstance().getConfigDir().resolve("redstoneengineering.json");
        setDisplay(context, 1280, 720, 2, "en_us");
        open(context);
        assertWorldContinues(context);
        check(Boolean.TRUE.equals(context.computeOnClient(client -> !client.mouseHandler.isMouseGrabbed())),
                "Souris libérée");
        check(widgetText(context, PANEL + "family.concrete").equals("Solid concrete"), "Anglais chargé");
        check(widgetText(context, "color.minecraft.white").equals("White"), "Teinte vanilla traduite");
        context.runOnClient(client -> client.gui.hud.setOverlayMessage(Component.empty(), false));
        check(bounds(context).width() == 238, "Largeur initiale de 238 unités GUI");
        context.takeScreenshot("mission-12-4-en-1280x720-gui2");

        input.pressKey(InputConstants.KEY_TAB);
        check(Boolean.TRUE.equals(context.computeOnClient(client -> {
            var screen = requireScreen(client);
            return screen.getFocused() == widget(screen.children(), PANEL + "settings");
        })), "Navigation clavier initiale");
        click(context, PANEL + "switch_off");
        check(widgetText(context, PANEL + "switch_on").equals("Start on close"), "Activation au retour en jeu");
        click(context, PANEL + "switch_on");
        click(context, PANEL + "more");
        check(widgetText(context, PANEL + "less").equals("−"), "Liste complète accessible");
        click(context, PANEL + "less");
        click(context, PANEL + "none");
        click(context, PANEL + "family.clear_glass");
        click(context, PANEL + "undo");

        point(context, "color.minecraft.white");
        input.holdMouse(LEFT);
        point(context, "color.minecraft.yellow");
        point(context, "color.minecraft.orange");
        input.releaseMouse(LEFT);
        check(!Files.exists(config), "Aucune écriture pendant les clics");
        click(context, PANEL + "done");
        assertClosed(context);
        check(new ConfigurationStore(config).current().filter().colors().equals(
                Set.of(Color.WHITE, Color.ORANGE, Color.MAGENTA, Color.LIGHT_BLUE, Color.YELLOW)),
                "Glissement rapide et retour sur des teintes déjà visitées");

        open(context);
        click(context, PANEL + "invert");
        click(context, PANEL + "undo");
        click(context, PANEL + "close");
        assertClosed(context);
        check(new ConfigurationStore(config).current().filter().colors().size() == 5, "Annulation conservée à la fermeture");

        open(context);
        click(context, PANEL + "reset");
        input.pressKey(InputConstants.KEY_ESCAPE);
        assertClosed(context);
        check(new ConfigurationStore(config).current().filter().equals(AutoDustFilter.defaults()),
                "Réinitialisation sauvée par Échap");

        setDisplay(context, 960, 720, 3, "fr_fr");
        open(context);
        check(widgetText(context, PANEL + "family.concrete").equals("Béton durci"), "Français chargé");
        check(widgetText(context, "color.minecraft.white").equals("Blanc"), "Teinte vanilla en français");
        context.takeScreenshot("mission-12-4-fr-960x720-gui3");
        context.runOnClient(client -> {
            var controls = requireScreen(client).children();
            int footer = widget(controls, PANEL + "undo").getY() - 6;
            for (String id : java.util.List.of("all", "none", "invert")) {
                var action = widget(controls, PANEL + id);
                check(action.getY() + action.getHeight() <= footer, "Action entièrement visible · " + id);
            }
        });
        exerciseClickDuringScroll(context);
        int paletteBefore = Objects.requireNonNull(context.computeOnClient(client ->
                widget(requireScreen(client).children(), "color.minecraft.white").getY()), "Position de la palette");
        var center = point(context, PANEL + "family.wool", true);
        input.scroll(-5);
        context.waitFor(client -> widget(requireScreen(client).children(), "color.minecraft.white").getY()
                <= paletteBefore - 18);
        moveCursor(context, 4, center.y());
        context.takeScreenshot("mission-12-4-fr-apercu-960x720-gui3");
        context.runOnClient(client -> {
            var screen = requireScreen(client);
            screen.setFocused(widget(screen.children(), PANEL + "close"));
        });
        input.pressKey(InputConstants.KEY_TAB);
        check(Boolean.TRUE.equals(context.computeOnClient(client -> {
            var screen = requireScreen(client);
            var activationButton = widget(screen.children(), PANEL + "switch_off");
            return screen.getFocused() == activationButton && activationButton.getY() >= screen.getRectangle().top() + 31
                    && activationButton.getBottom() <= screen.getRectangle().bottom() - 30;
        })), "Le focus clavier révèle l’interrupteur même pendant le défilement");
        input.pressKey(InputConstants.KEY_PAGEUP);

        var closeBefore = point(context, PANEL + "close", false);
        moveCursor(context, closeBefore.x() - 150, closeBefore.y());
        input.holdMouse(LEFT);
        moveCursor(context, 4, center.y());
        input.releaseMouse(LEFT);
        check(point(context, PANEL + "close", false).x() < closeBefore.x(), "Déplacement du panneau par le titre");

        setDisplay(context, 1280, 720, 2, "fr_fr");
        click(context, PANEL + "settings");
        context.waitTicks(2);
        click(context, PANEL + "motion_on");
        check(widgetText(context, PANEL + "motion_off").contains("coupées"), "Animations désactivables");
        point(context, PANEL + "opacity");
        input.pressMouse(LEFT);
        check(widgetText(context, PANEL + "opacity").equals("Opacité 88 %"), "Opacité modifiée et formatée");
        click(context, PANEL + "dock");
        context.waitFor(client -> requireScreen(client).getRectangle().right() == 634);
        context.takeScreenshot("mission-12-4-fr-reglages-1280x720-gui2");
        click(context, PANEL + "done");
        assertClosed(context);
    }

    private static void exerciseClickDuringScroll(ClientGameTestContext context) {
        context.runOnClient(client -> {
            var screen = requireScreen(client);
            var swatch = widget(screen.children(), "color.minecraft.white");
            int before = swatch.getY();
            int x = swatch.getX() + swatch.getWidth() / 2;
            int y = before + swatch.getHeight() / 2;
            check(screen.mouseScrolled(x, y, 0, -4), "Molette prise en compte sur la palette");
            check(swatch.getY() == before, "Défilement progressif au début du geste");
            client.setLastInputType(InputType.MOUSE);
            var event = new MouseButtonEvent(x, y, new MouseButtonInfo(LEFT, 0));
            check(screen.mouseClicked(event, false), "Clic sur la position rendue pendant le défilement");
            screen.mouseReleased(event);
            check(widget(screen.children(), PANEL + "undo").active, "La case affichée a bien reçu le clic");
        });
        click(context, PANEL + "undo");
    }

    private static void exerciseResize(ClientGameTestContext context) {
        open(context);
        var initial = bounds(context);
        dragGrip(context, initial.right() - 8, initial.top() + 32);
        var compact = bounds(context);
        check(compact.width() == 188 && compact.height() == 156, "Dimensions minimales à la souris");
        check(compact.right() == initial.right() && compact.top() == initial.top(), "Coin opposé stable");
        context.runOnClient(client -> {
            var screen = requireScreen(client);
            for (String action : new String[] {"undo", "reset", "done"}) {
                var button = widget(screen.children(), PANEL + action);
                check(client.font.width(button.getMessage()) + 6 <= button.getWidth(),
                        "Libellé entier à la largeur minimale " + button.getMessage().getString());
            }
        });
        context.takeScreenshot("mission-12-4-fr-minimum-1280x720-gui2");
        context.runOnClient(client -> {
            var screen = requireScreen(client);
            var wool = widget(screen.children(), PANEL + "family.wool");
            int y = wool.getY();
            screen.mouseScrolled(wool.getX() + 4, y + 4, 0, -2);
            check(wool.getY() < y, "Défilement immédiat avec animations coupées");
            screen.keyPressed(new KeyEvent(InputConstants.KEY_PAGEUP, 0, 0));
        });

        dragGrip(context, 1, 359);
        var maximum = bounds(context);
        check(maximum.width() == 634 && maximum.bottom() == 354, "Dimensions maximales dans la fenêtre");

        dragGrip(context, maximum.right() - 300 + 4, maximum.top() + 260 - 4);
        var custom = bounds(context);
        check(custom.width() == 300 && custom.height() == 260, "Redimensionnement sur les deux axes");
        context.takeScreenshot("mission-12-4-fr-redimensionne-1280x720-gui2");

        context.runOnClient(client -> {
            var screen = requireScreen(client);
            screen.keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0));
            check(client.gui.screen() == null, "Fermeture immédiate avec animations coupées");
        });
        assertClosed(context);
        open(context);
        check(bounds(context).equals(custom), "Dimensions et position mémorisées à la réouverture");

        setDisplay(context, 960, 720, 3, "fr_fr");
        var fitted = bounds(context);
        check(fitted.left() >= 0 && fitted.top() >= 0 && fitted.right() <= 320 && fitted.bottom() <= 240
                && fitted.height() == 234, "Panneau intégralement visible après réduction de la fenêtre");
        setDisplay(context, 1280, 720, 2, "fr_fr");
        check(bounds(context).equals(custom), "Dimensions choisies retrouvées après restauration de la fenêtre");

        click(context, PANEL + "settings");
        context.waitFor(client -> hasWidget(requireScreen(client).children(), PANEL + "dock"));
        click(context, PANEL + "dock");
        context.waitFor(client -> requireScreen(client).getRectangle().width() == 238);
        check(bounds(context).right() == 634, "Réinitialisation de la position et de la taille");
        click(context, PANEL + "done");
        assertClosed(context);
    }

    private static void dragGrip(ClientGameTestContext context, int x, int y) {
        var panel = bounds(context);
        moveGuiCursor(context, panel.left() + 4, panel.bottom() - 4);
        context.getInput().holdMouse(LEFT);
        moveGuiCursor(context, x, y);
        context.getInput().releaseMouse(LEFT);
    }

    private static ScreenRectangle bounds(ClientGameTestContext context) {
        return Objects.requireNonNull(context.computeOnClient(client -> requireScreen(client).getRectangle()),
                "Dimensions de l'écran");
    }

    private static void exerciseCloseInterruptions(ClientGameTestContext context) throws IOException {
        Path config = Files.createTempDirectory(FabricLoader.getInstance().getConfigDir(), "autodust-motion-")
                .resolve("filter.json");
        context.runOnClient(client -> {
            var panel = createScreen(config);
            client.gui.setScreen(panel);
            check(panel.getRectangle().right() > client.getWindow().getGuiScaledWidth(),
                    "Le glissement initial dépasse réellement la position d’ancrage");
            panel.onClose();
            check(client.gui.screen() == null, "Fermeture avant la première image");
        });

        long opened = Objects.requireNonNull(context.computeOnClient(client -> {
            long start = System.nanoTime();
            client.gui.setScreen(createScreen(config));
            return start;
        }), "Horodatage d'ouverture");
        context.waitFor(client -> requireScreen(client).getRectangle().right() == client.getWindow().getGuiScaledWidth() - 6);
        long dockMs = (System.nanoTime() - opened) / 1_000_000;
        long closed = Objects.requireNonNull(context.computeOnClient(client -> {
            long start = System.nanoTime();
            requireScreen(client).onClose();
            return start;
        }), "Horodatage de fermeture");
        assertClosed(context);
        long closeMs = (System.nanoTime() - closed) / 1_000_000;
        LogUtils.getLogger().info("Mission 12.4, sondage client unique : ancrage visuel {} ms, retour au jeu {} ms",
                dockMs, closeMs);

        showWithFile(context, config);
        click(context, PANEL + "none");
        context.runOnClient(client -> {
            var screen = requireScreen(client);
            screen.onClose();
            screen.onClose();
            check(client.gui.screen() == screen, "Fermeture animée, appui répété ignoré");
            var color = widget(screen.children(), "color.minecraft.white");
            screen.mouseClicked(new MouseButtonEvent(color.getX() + 2, color.getY() + 2,
                    new MouseButtonInfo(LEFT, 0)), false);
            var chat = new ChatScreen("", false);
            client.gui.setScreen(chat);
            check(client.gui.screen() == chat, "Remplacement imposé immédiat pendant la fermeture");
            client.gui.setScreen(null);
        });
        assertClosed(context);
        check(new ConfigurationStore(config).current().filter().colors().isEmpty(),
                "Dernier filtre sauvegardé une seule fois malgré les entrées répétées");
        check(!Files.exists(config.resolveSibling("filter.json.bak")), "Aucune réécriture après la sauvegarde");
    }

    private static void exerciseProtectedFiles(ClientGameTestContext context) throws IOException {
        Path config = Files.createTempDirectory(FabricLoader.getInstance().getConfigDir(), "autodust-test-")
                .resolve("filter.json");
        String incompatible = "{\"schemaVersion\":87}";
        Files.writeString(config, incompatible);
        showWithFile(context, config);
        check(Boolean.TRUE.equals(context.computeOnClient(client ->
                        !widget(requireScreen(client).children(), PANEL + "all").active)),
                "Commandes du filtre désactivées en lecture seule");
        click(context, PANEL + "done");
        assertClosed(context);
        check(Files.readString(config).equals(incompatible), "Version inconnue préservée");

        Files.writeString(config, "{\"schemaVersion\":1}");
        showWithFile(context, config);
        click(context, PANEL + "none");
        Files.writeString(config, incompatible);
        click(context, PANEL + "done");
        check(Boolean.TRUE.equals(context.computeOnClient(client -> client.gui.screen() instanceof AutoDustScreen)),
                "Échec de sauvegarde visible dans le panneau");
        click(context, PANEL + "discard");
        assertClosed(context);
        check(Files.readString(config).equals(incompatible), "Modification externe préservée");
    }

    private static void showWithFile(ClientGameTestContext context, Path file) {
        context.setScreen(() -> createScreen(file));
        context.waitTicks(5);
    }

    private static AutoDustScreen createScreen(Path file) {
        return new AutoDustScreen(new AutoDustScreen.Preferences(new ConfigurationStore(file)),
                Component.literal("F8"), Component.literal("F9"),
                InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_F9), () -> true, () -> {});
    }

    public static void setDisplay(ClientGameTestContext context, int width, int height, int scale, @NonNull String language) {
        context.getInput().resizeWindow(width, height);
        var reload = context.computeOnClient(client -> {
            client.options.guiScale().set(scale);
            if (client.getLanguageManager().getSelected().equals(language)) {
                return java.util.concurrent.CompletableFuture.completedFuture(null);
            }
            client.getLanguageManager().setSelected(language);
            return client.reloadResourcePacks();
        });
        context.waitFor(_ -> reload.isDone());
        reload.join();
        context.waitFor(client -> client.gui.overlay() == null && client.isWindowActive());
        check(Boolean.TRUE.equals(context.computeOnClient(client -> client.getWindow().getGuiScaledWidth() == width / scale
                && client.getWindow().getGuiScaledHeight() == height / scale)), "Résolution GUI demandée");
    }

    static void open(ClientGameTestContext context) {
        context.getInput().pressKey(InputConstants.KEY_F8);
        context.waitForScreen(AutoDustScreen.class);
        context.waitTicks(5);
    }

    static void assertClosed(ClientGameTestContext context) {
        context.waitFor(client -> client.gui.screen() == null && client.mouseHandler.isMouseGrabbed());
    }

    private static void assertWorldContinues(ClientGameTestContext context) {
        long start = Objects.requireNonNull(context.computeOnClient(client ->
                Objects.requireNonNull(client.level, "Monde client attendu").getGameTime()), "Temps du monde");
        context.waitFor(client -> {
            var level = client.level;
            return !client.isPaused() && level != null && level.getGameTime() > start;
        });
    }

    static void click(ClientGameTestContext context, String key) {
        point(context, key);
        context.getInput().pressMouse(LEFT);
    }

    private static void point(ClientGameTestContext context, String key) {
        point(context, key, true);
    }

    private static Position point(ClientGameTestContext context, String key, boolean move) {
        Position position = context.computeOnClient(client -> {
            var window = client.getWindow();
            AbstractWidget widget = widget(requireScreen(client).children(), key);
            return new Position(
                    (widget.getX() + widget.getWidth() / 2.0) * window.getScreenWidth() / window.getGuiScaledWidth(),
                    (widget.getY() + widget.getHeight() / 2.0) * window.getScreenHeight() / window.getGuiScaledHeight());
        });
        if (move) {
            moveCursor(context, position.x(), position.y());
        }
        return position;
    }

    private static void moveCursor(ClientGameTestContext context, double x, double y) {
        context.getInput().setCursorPos(x, y);
        // En jeu, Minecraft applique la position accumulée au rendu suivant.
        // Le test déclenche ce traitement avant d'injecter le prochain bouton.
        context.runOnClient(client -> client.mouseHandler.handleAccumulatedMovement());
    }

    public static void moveGuiCursor(ClientGameTestContext context, int x, int y) {
        var target = context.computeOnClient(client -> {
            var window = client.getWindow();
            return new Position((double) x * window.getScreenWidth() / window.getGuiScaledWidth(),
                    (double) y * window.getScreenHeight() / window.getGuiScaledHeight());
        });
        moveCursor(context, target.x(), target.y());
    }

    private static String widgetText(ClientGameTestContext context, String key) {
        return context.computeOnClient(client -> widget(requireScreen(client).children(), key).getMessage().getString());
    }

    private static @NonNull Screen requireScreen(Minecraft client) {
        Screen screen = client.gui.screen();
        if (screen == null) {
            throw new AssertionError("Écran attendu pour poursuivre le scénario client");
        }
        return screen;
    }

    private static AbstractWidget widget(Iterable<?> children, String key) {
        var button = findWidget(children, key);
        if (button != null) {
            return button;
        }
        throw new AssertionError("Commande introuvable " + key);
    }

    private static boolean hasWidget(Iterable<?> children, String key) {
        return findWidget(children, key) != null;
    }

    private static @Nullable AbstractWidget findWidget(Iterable<?> children, String key) {
        for (Object child : children) {
            if (child instanceof AbstractWidget button && button.visible
                    && button.getMessage().getContents() instanceof TranslatableContents contents
                    && key.equals(contents.getKey())) {
                return button;
            }
        }
        return null;
    }

    private static void check(boolean passed, String reason) {
        if (!passed) {
            throw new AssertionError(reason);
        }
    }

    private record Position(double x, double y) {}
}
