package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.autodust.AutoDustScreen;
import fr.guimex.redstoneengineering.client.shortcut.ClientShortcuts;
import fr.guimex.redstoneengineering.config.HudPreferences.Format;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jspecify.annotations.NonNull;

import java.lang.reflect.Field;
import java.util.Arrays;

public final class ShortcutClientGameTest implements FabricClientGameTest {
    private static final String MENU = "key.redstoneengineering.menu";
    private static final String TOGGLE = "key.redstoneengineering.autodust_toggle";
    private static final String HOLD = "key.redstoneengineering.autodust_hold";
    private static final String MARKER = "shortcut-test-marker";

    @Override
    public void runTest(@NonNull ClientGameTestContext context) {
        context.runOnClient(client -> {
            if (!mapping(client, MENU).getCategory().id().toString().equals("redstoneengineering:shortcuts")
                    || !mapping(client, HOLD).isUnbound()) {
                throw new AssertionError("Catégorie ou association par défaut incorrecte");
            }
        });

        marker(context);
        var title = context.computeOnClient(client -> client.gui.screen());
        context.getInput().pressKey(InputConstants.KEY_F8);
        assertOverlay(context, MARKER);
        assertScreen(context, title);

        try (var world = context.worldBuilder().adjustSettings(
                settings -> settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            exercisePressAndChat(context);
            exerciseRebinding(context);
            exerciseHold(context);
            context.getInput().pressKey(InputConstants.KEY_F9);
            assertHud(context, Format.COMPACT);
        }

        try (var world = context.worldBuilder().adjustSettings(
                settings -> settings.setGameMode(WorldCreationUiState.SelectedGameMode.SURVIVAL)).create()) {
            world.getConnection().waitForChunksRender();
            marker(context);
            context.getInput().pressKey(InputConstants.KEY_F9);
            assertOverlay(context, MARKER);
            assertHud(context, null);
            context.getInput().pressKey(InputConstants.KEY_F8);
            context.waitForScreen(AutoDustScreen.class);
            context.getInput().pressKey(InputConstants.KEY_ESCAPE);
            waitForGame(context);
            assertScreen(context, null);
        }

        try (var world = context.worldBuilder().adjustSettings(
                settings -> settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            context.getInput().pressKey(InputConstants.KEY_F9);
            assertHud(context, Format.COMPACT);
        }
    }

    private static void exercisePressAndChat(ClientGameTestContext context) {
        var input = context.getInput();
        input.holdKey(InputConstants.KEY_F8);
        context.waitForScreen(AutoDustScreen.class);
        var panel = context.computeOnClient(client -> client.gui.screen());
        marker(context);
        input.pressKey(InputConstants.KEY_F9);
        assertOverlay(context, MARKER);
        assertScreen(context, panel);
        input.pressKey(InputConstants.KEY_ESCAPE);
        waitForGame(context);
        assertScreen(context, null);
        context.runOnClient(client -> {
            var event = new KeyEvent(InputConstants.KEY_F8, 0, 0);
            client.keyboardHandler.keyPress(client.getWindow().handle(), InputConstants.PRESS, event);
            client.keyboardHandler.keyPress(client.getWindow().handle(), InputConstants.REPEAT, event);
        });
        context.waitTicks(4);
        assertOverlay(context, MARKER);
        assertScreen(context, null);
        input.releaseKey(InputConstants.KEY_F8);
        input.pressKey(InputConstants.KEY_F8);
        context.waitForScreen(AutoDustScreen.class);
        input.pressKey(InputConstants.KEY_ESCAPE);
        waitForGame(context);

        context.setScreen(() -> new ChatScreen("", false));
        var chat = context.computeOnClient(client -> client.gui.screen());
        marker(context);
        input.holdKey(InputConstants.KEY_F8);
        assertOverlay(context, MARKER);
        assertScreen(context, chat);
        context.setScreen(() -> null);
        context.waitTicks(4);
        assertOverlay(context, MARKER);
        assertScreen(context, null);
        input.releaseKey(InputConstants.KEY_F8);
        input.pressKey(InputConstants.KEY_F8);
        context.waitForScreen(AutoDustScreen.class);
        input.pressKey(InputConstants.KEY_ESCAPE);
        waitForGame(context);
    }

    private static void exerciseRebinding(ClientGameTestContext context) {
        var input = context.getInput();
        bind(context, MENU, InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_Y));
        marker(context);
        input.pressKey(InputConstants.KEY_F8);
        assertOverlay(context, MARKER);
        assertScreen(context, null);
        input.pressKey(InputConstants.KEY_Y);
        context.waitForScreen(AutoDustScreen.class);
        input.pressKey(InputConstants.KEY_ESCAPE);
        waitForGame(context);

        bind(context, TOGGLE, InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_Y));
        marker(context);
        input.pressKey(InputConstants.KEY_Y);
        assertOverlay(context, MARKER);
        assertScreen(context, null);
        bind(context, TOGGLE, InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_F9));

        var jumpKey = context.<InputConstants.@NonNull Key, RuntimeException>computeOnClient(
                client -> KeyMappingHelper.getBoundKeyOf(client.options.keyJump));
        bind(context, MENU, jumpKey);
        input.pressKey(jumpKey);
        assertOverlay(context, MARKER);
        assertScreen(context, null);

        bind(context, MENU, InputConstants.Type.MOUSE.getOrCreate(InputConstants.MOUSE_BUTTON_4));
        input.pressMouse(InputConstants.MOUSE_BUTTON_4);
        context.waitForScreen(AutoDustScreen.class);
        input.pressKey(InputConstants.KEY_ESCAPE);
        waitForGame(context);
        bind(context, MENU, InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_F8));
    }

    private static void exerciseHold(ClientGameTestContext context) {
        var input = context.getInput();
        bind(context, HOLD, InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_Y));
        marker(context);
        input.holdKey(InputConstants.KEY_Y);
        assertHud(context, Format.MINIMAL);
        input.releaseKey(InputConstants.KEY_Y);
        assertHud(context, null);
        assertOverlay(context, MARKER);
        if (context.computeOnClient(_ -> (long) field(hud(), "noticeUntil")) != 0) {
            throw new AssertionError("Le relâchement du maintien a lancé une notification");
        }

        input.holdKey(InputConstants.KEY_Y);
        context.setScreen(() -> new ChatScreen("", false));
        context.setScreen(() -> null);
        marker(context);
        input.releaseKey(InputConstants.KEY_Y);
        assertOverlay(context, MARKER);
        bind(context, HOLD, InputConstants.UNKNOWN);
    }

    private static void assertScreen(ClientGameTestContext context, Screen expected) {
        context.waitTick();
        var screen = context.computeOnClient(client -> client.gui.screen());
        if (screen != expected) {
            throw new AssertionError("Écran attendu " + expected + ", observé " + screen);
        }
    }

    private static void waitForGame(ClientGameTestContext context) {
        context.waitFor(client -> client.gui.screen() == null && client.mouseHandler.isMouseGrabbed());
    }

    static void bind(ClientGameTestContext context, String name, InputConstants.@NonNull Key key) {
        context.runOnClient(client -> {
            mapping(client, name).setKey(key);
            KeyMapping.resetMapping();
        });
    }

    private static KeyMapping mapping(Minecraft client, String name) {
        return Arrays.stream(client.options.keyMappings).filter(mapping -> mapping.getName().equals(name))
                .findFirst().orElseThrow(() -> new AssertionError("Association absente " + name));
    }

    private static void marker(ClientGameTestContext context) {
        context.runOnClient(client -> client.gui.hud.setOverlayMessage(Component.literal(MARKER), false));
    }

    private static void assertOverlay(ClientGameTestContext context, String expected) {
        String actual = context.computeOnClient(client -> {
            try {
                Field field = Hud.class.getDeclaredField("overlayMessageString");
                field.setAccessible(true);
                var message = (Component) field.get(client.gui.hud);
                return message.getContents() instanceof TranslatableContents translated
                        ? translated.getKey() : message.getString();
            } catch (ReflectiveOperationException exception) {
                throw new AssertionError("Message du HUD inaccessible", exception);
            }
        });
        if (!expected.equals(actual)) {
            throw new AssertionError("Message attendu " + expected + ", observé " + actual);
        }
    }

    static void assertHud(ClientGameTestContext context, Format expected) {
        context.waitFor(_ -> field(field(hud(), "presentation"), "format") == expected);
    }

    static Object hud() {
        return field(field(ClientShortcuts.class, "instance"), "hud");
    }

    static Object field(Object owner, String name) {
        try {
            Class<?> type = owner instanceof Class<?> clazz ? clazz : owner.getClass();
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner instanceof Class<?> ? null : owner);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Champ de test inaccessible " + name, error);
        }
    }
}
