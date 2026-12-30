package fr.guimex.redstoneengineering.client.shortcut;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.autodust.AutoDustProtocol.Request;
import fr.guimex.redstoneengineering.autodust.AutoDustProtocol.Status;
import fr.guimex.redstoneengineering.client.autodust.AutoDustHud;
import fr.guimex.redstoneengineering.client.autodust.AutoDustMode;
import fr.guimex.redstoneengineering.client.autodust.AutoDustScreen;
import fr.guimex.redstoneengineering.client.shortcut.ShortcutState.Shortcut;
import fr.guimex.redstoneengineering.client.shortcut.ShortcutState.Signal;
import fr.guimex.redstoneengineering.config.ConfigurationStore;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.GameType;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Objects;

/** Relie les commandes de jeu à l’éditeur local et au serveur intégré. */
public final class ClientShortcuts {
    private record Binding(@NonNull Shortcut shortcut, @NonNull ShortcutMapping mapping) {}

    private static ClientShortcuts instance;

    private final ShortcutState<InputConstants.@NonNull Key> state = new ShortcutState<>();
    private final AutoDustScreen.Preferences panelPreferences;
    private final List<@NonNull Binding> bindings;
    private final @NonNull ShortcutMapping menu;
    private final @NonNull ShortcutMapping toggle;
    private final @NonNull ShortcutMapping hold;
    private final AutoDustHud hud;
    private final ConfigurationStore configuration;
    private boolean openRequested;
    private fr.guimex.redstoneengineering.client.workbench.Panel dustParent;
    private boolean inventoryHint;
    private long sequence;
    private boolean confirmed;

    private ClientShortcuts(ConfigurationStore configuration) {
        this.configuration = configuration;
        panelPreferences = new AutoDustScreen.Preferences(configuration);
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("redstoneengineering", "shortcuts"));
        fr.guimex.redstoneengineering.client.workbench.Workbench.register(category, parent -> {
            dustParent = parent;
            openRequested = true;
        });
        menu = new ShortcutMapping("key.redstoneengineering.menu", InputConstants.KEY_F8, category);
        toggle = new ShortcutMapping("key.redstoneengineering.autodust_toggle", InputConstants.KEY_F9, category);
        hold = new ShortcutMapping("key.redstoneengineering.autodust_hold", InputConstants.UNKNOWN.getValue(), category);
        bindings = List.of(new Binding(Shortcut.MENU, menu), new Binding(Shortcut.TOGGLE, toggle), new Binding(Shortcut.HOLD, hold));
        hud = new AutoDustHud(configuration, toggle, () -> confirmed ? state.mode() : AutoDustMode.OFF, panelPreferences::animations,
                ClientShortcuts::isGameplayInput);
    }

    /** Enregistre les raccourcis et les événements qui délimitent leur contexte. */
    public static void register(ConfigurationStore configuration) {
        var shortcuts = new ClientShortcuts(configuration);
        instance = shortcuts;
        ClientPlayNetworking.registerGlobalReceiver(Status.TYPE, (status, _) -> shortcuts.receive(status));
        ClientTickEvents.END_CLIENT_TICK.register(shortcuts::tick);
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((_, _) -> {
            shortcuts.panelPreferences.cancelActivation();
            shortcuts.leaveGameplay();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((_, _) -> shortcuts.leaveGameplay());
        ScreenEvents.AFTER_INIT.register((_, screen, _, _) -> {
            boolean inventory = screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen;
            boolean hint = inventory && (shortcuts.inventoryHint
                    || (shortcuts.confirmed && shortcuts.state.mode() == AutoDustMode.TOGGLE));
            shortcuts.leaveGameplay();
            shortcuts.inventoryHint = hint;
        });
    }

    /** Transmet un événement clavier ou souris appartenant à la fenêtre Minecraft. */
    public static void observe(long window, int action, InputConstants.@NonNull Key key) {
        Minecraft client = Minecraft.getInstance();
        if (instance != null && window == client.getWindow().handle() && key != InputConstants.UNKNOWN) {
            instance.onInput(client, action, key);
        }
    }

    private void onInput(Minecraft client, int action, InputConstants.@NonNull Key key) {
        if (action == InputConstants.RELEASE) {
            if (state.release(key) == Signal.OFF) {
                send(client, false);
                hud.clear();
            }
            return;
        }
        if (action != InputConstants.PRESS) {
            return;
        }
        boolean inGame = isGameplayInput(client);
        for (Binding binding : bindings) {
            if (binding.mapping().matches(key)) {
                boolean allowed = inGame && !openRequested
                        && (binding.shortcut() == Shortcut.MENU || canActivate(client))
                        && !hasConflict(client, binding.mapping());
                AutoDustMode previous = state.mode();
                Signal signal = state.press(binding.shortcut(), key, allowed);
                if (signal == Signal.MENU) {
                    // L'événement vanilla se termine avant que le nouvel écran puisse recevoir des entrées.
                    leaveGameplay();
                    openRequested = true;
                } else if (signal == Signal.TOGGLE_ON || signal == Signal.HOLD_ON) {
                    send(client, true);
                } else if (signal == Signal.OFF || (previous != AutoDustMode.OFF && !state.active())) {
                    boolean notify = confirmed && previous == AutoDustMode.TOGGLE;
                    send(client, false);
                    if (notify) {
                        hud.toggleStopped(client);
                    } else {
                        hud.clear();
                    }
                }
            }
        }
    }

    private void tick(Minecraft client) {
        for (Binding binding : bindings) {
            binding.mapping().discardVanillaState();
        }
        var heldKey = state.holdingKey();
        var gameMode=client.gameMode;
        if (!client.isWindowActive() || gameMode == null || gameMode.getPlayerMode() != GameType.CREATIVE) {
            panelPreferences.cancelActivation();
        }
        if (!client.isWindowActive()) {
            leaveGameplay();
            state.reset();
        } else if (state.active() && (!isGameplayInput(client) || !canActivate(client)
                || (heldKey != null && !hold.matches(heldKey)))) {
            leaveGameplay();
        }
        if (inventoryHint && isGameplayInput(client)) {
            inventoryHint = false;
            if (!state.active() && canActivate(client)) {
                var key = toggle.isUnbound() ? menu : toggle;
                hud.showHint(client, Component.translatable("hud.redstoneengineering.autodust.resume",
                        key.getTranslatedKeyMessage()));
            }
        }
        hud.clearOutsideGameplay(client);
        if (openRequested) {
            openRequested = false;
            var parent = dustParent;
            dustParent = null;
            if (isGameplayInput(client) && !hasConflict(client, menu)) {
                var dust = new AutoDustScreen(panelPreferences, menu.getTranslatedKeyMessage(),
                        toggle.getTranslatedKeyMessage(), KeyMappingHelper.getBoundKeyOf(toggle),
                        () -> canActivate(client),
                        () -> {
                            if (isGameplayInput(client) && canActivate(client)) {
                                state.toggle();
                                send(client, true);
                            }
                        });
                dust.fromWorkbench(parent);
                client.gui.setScreen(dust);
            }
        }
    }

    private void leaveGameplay() {
        dustParent = null;
        openRequested = false;
        inventoryHint = false;
        if (state.active()) {
            state.stop();
            send(Minecraft.getInstance(), false);
        }
        hud.clear();
    }

    private void send(Minecraft client, boolean enable) {
        confirmed = false;
        sequence++;
        var level = client.level;
        if (level == null || client.getConnection() == null || client.getSingleplayerServer() == null
                || !ClientPlayNetworking.canSend(Request.TYPE)) {
            state.stop();
            hud.clear();
            return;
        }
        var filter = Objects.requireNonNull(configuration.current().filter());
        if (enable && !filter.hasSupports()) {
            state.stop();
            hud.clear();
            hud.showHint(client, Component.translatable("screen.redstoneengineering.autodust.empty_help",
                    menu.getTranslatedKeyMessage()));
            return;
        }
        ClientPlayNetworking.send(new Request(sequence, level.dimension().identifier(), enable, filter));
    }

    private void receive(Status status) {
        // Un relâchement ou un changement de monde invalide toute réponse antérieure.
        if (status.sequence() != sequence || !state.active()) {
            return;
        }
        confirmed = status.active();
        if (confirmed) {
            hud.activated();
        } else {
            state.stop();
            hud.clear();
        }
    }

    private static boolean isGameplayInput(Minecraft client) {
        return client.player != null && client.level != null && client.isWindowActive()
                && client.gui.screen() == null && client.gui.overlay() == null;
    }

    private boolean canActivate(Minecraft client) {
        var server = client.getSingleplayerServer();
        var player = client.player;
        var gameMode=client.gameMode;
        return fr.guimex.redstoneengineering.core.Permissions.allowed(fr.guimex.redstoneengineering.core.Permissions.Right.PLACE)
                && player != null && client.level != null && gameMode != null
                && gameMode.getPlayerMode() == GameType.CREATIVE
                && player.isAlive() && server != null && !server.isPublished()
                && client.getConnection() != null && ClientPlayNetworking.canSend(Request.TYPE)
                && panelPreferences.canActivate();
    }

    private static boolean hasConflict(Minecraft client, @NonNull KeyMapping mapping) {
        for (var other : client.options.keyMappings) {
            if (other != null && other != mapping && mapping.same(other)) {
                return true;
            }
        }
        return false;
    }

    /** Seules ces associations, possédées par le mod, sont purgées. */
    private static final class ShortcutMapping extends KeyMapping {
        ShortcutMapping(String name, int key, Category category) {
            super(name, key, category);
            KeyMappingHelper.registerKeyMapping(this, KeyMappingContext.IN_GAME);
        }

        void discardVanillaState() {
            release();
        }
    }
}
