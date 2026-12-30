package fr.guimex.redstoneengineering.client.builder;

import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;

import java.util.Objects;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Les réglages restent locaux, les deux modes automatiques exigent un accord du serveur. */
final class DiodeControls {
    static Direction output = Direction.NORTH;
    static int delay = 1;
    static boolean subtract, locked;
    private static boolean repeaters, comparators;
    private static long confirmed;
    private static long sequence;
    private static long revision;

    private DiodeControls() {}

    static boolean privateCreative(Minecraft client) {
        var server = client.getSingleplayerServer();
        var mode=client.gameMode;
        var player=client.player;
        return server != null && !server.isPublished() && player != null && player.isAlive()
                && client.level != null && mode != null && mode.getPlayerMode() == GameType.CREATIVE;
    }

    private static boolean creative(Minecraft client) {
        return privateCreative(client) && Permissions.allowed(Permissions.Right.PLACE);
    }

    static void reset() {
        sequence++;
        repeaters = comparators = false;
        confirmed = 0;
    }

    static void leave() {
        reset();
        delay = 1;
        output = Direction.NORTH;
        locked = subtract = false;
    }

    static void tick(Minecraft client) {
        if (!repeaters && !comparators) return;
        if (!creative(client) || revision != Permissions.revision() || !client.isWindowActive()) {
            repeaters = comparators = false;
            submit();
        } else if (confirmed != 0 && !BuilderServer.active(confirmed)) {
            reset();
            if (client.gui.screen() instanceof Panel current) current.refresh();
        }
    }

    static boolean enabled(boolean repeater) {
        return BuilderServer.active(confirmed) && (repeater ? repeaters : comparators);
    }

    static void toggle(boolean repeater) {
        if (!creative(Minecraft.getInstance())) {
            notice(tr("Créatif solo · active Pose assistée", "Creative singleplayer · enable assisted placement"));
            return;
        }
        if (repeater) repeaters = !repeaters;
        else comparators = !comparators;
        submit();
    }

    static void cycle(boolean repeater) {
        if (repeater) delay = delay % 4 + 1;
        else subtract = !subtract;
        changed();
        notice(repeater ? tr("Délai · ", "Delay · ") + delay + " RT" : mode());
    }

    static String mode() {
        return subtract ? tr("Soustraction", "Subtract") : tr("Comparaison", "Compare");
    }

    static void changed() {
        if (repeaters || comparators) submit();
    }

    static String status() {
        if (!BuilderServer.active(confirmed)) return "";
        String repeat = repeaters ? tr("Rép. ", "Rep. ") + delay + " RT" : "";
        String compare = comparators ? (subtract ? "Cmp −" : "Cmp ≥") : "";
        return repeat + (repeaters && comparators ? " · " : "") + compare
                + (locked ? " · " + BuilderServer.direction(output, tr("fr","en").equals("fr")) : "");
    }

    static void notice(String text) {
        var player = Minecraft.getInstance().player;
        if (player != null) Minecraft.getInstance().gui.hud.setOverlayMessage(Component.literal(Objects.requireNonNull(text)), false);
    }

    private static void submit() {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        var player = client.player;
        var level = client.level;
        if (server == null || player == null || level == null) { reset(); return; }
        confirmed = 0;
        long sent = ++sequence;
        revision = Permissions.revision();
        var next = new BuilderServer.Preset(player.getUUID(), level.dimension(), repeaters, delay,
                comparators, subtract, output, locked, revision);
        server.execute(() -> {
            long response = BuilderServer.configure(server, next);
            client.execute(() -> {
                if (sent != sequence) return;
                if (!BuilderServer.active(response)) {
                    notice(repeaters || comparators ? tr("Réglage refusé. Active la pose assistée dans Droits.", "Setting blocked. Enable assisted placement under Rights.")
                            : tr("Réglage auto désactivé", "Auto presets off"));
                    reset();
                } else {
                    confirmed = response;
                    notice(status());
                }
                if (client.gui.screen() instanceof Panel current) current.refresh();
            });
        });
    }
}
