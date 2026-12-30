package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.overlay.Overlay;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

/** PER-03. Les sondes et le HUD s'utilisent par les touches et les menus du jeu. */
final class LoadJourney {
    private static volatile MinecraftServer loaded;
    private static int remaining;

    static {
        // Le temps passé ici appartient au tick serveur réellement mesuré par Minecraft.
        // Le rappel ne retient aucun monde entre tests. Aucun autre serveur ne peut être ralenti.
        ServerTickEvents.START_SERVER_TICK.register(server -> {
            if (server != loaded || remaining == 0) return;
            remaining--;
            try {
                Thread.sleep(12);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                remaining = 0;
            }
        });
    }

    private LoadJourney() {}

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError("PER-03 · " + reason);
    }

    private static void aim(ClientGameTestContext game, TestServerContext server, int x) {
        var wire = new BlockPos(x,91,0);
        server.runCommand("tp @a " + (x + .5) + " 91 3.5 180 28");
        game.waitFor(c -> c.gui.screen() == null && c.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(wire),60);
        game.waitTicks(2);
    }

    private static boolean width(int count) {
        var frames = InstrumentTools.trace();
        return count == 0 ? frames.isEmpty() : !frames.isEmpty() && frames.getLast().width() == count;
    }

    private static void checkTail(boolean reduced) {
        var samples = InstrumentTools.trace();
        int count = 12;
        require(samples.size() >= count,"trace trop courte");
        var tail = samples.subList(samples.size() - count,samples.size());
        for (int i = 0; i < count; i++) {
            var frame = tail.get(i);
            require(frame.width() == 8 && frame.tick == tail.getFirst().tick + i,"grille GT discontinue");
            for (int pin = 0; pin < 8; pin++) {
                int expected = reduced && (frame.tick & 1) != 0 ? SignalTrace.UNKNOWN : 15 - pin;
                require(frame.level(pin) == expected,"P" + (pin+1) + " GT " + frame.tick
                        + " attendu " + expected + " lu " + frame.level(pin));
            }
        }
        for (int pin = 0; pin < 8; pin++) {
            var stats = SignalTrace.analyze(samples,pin);
            require(stats.rises() == 0 && stats.period() < 0,"front inventé après une lacune");
            require(reduced ? stats.length() <= 1 : stats.length() >= count,"segment incorrect");
        }
    }

    private static void capture(ClientGameTestContext game, @NonNull String name, boolean reduced) {
        game.runOnClient(c -> {
            c.gui.hud.getChat().clearMessages(false);
            var view = InstrumentTools.scopeView();
            require(c.gui.screen() == null && Overlay.active("scope") && Overlay.drawnCount() > 0
                    && view != null && !view.held() && view.names().size() == 8,"oscilloscope huit voies absent");
        });
        game.waitTicks(2);
        require(InstrumentTools.limited() == reduced,"état de l'avertissement de charge");
        checkTail(reduced);
        game.takeScreenshot(name);
    }

    private static void stress(ClientGameTestContext game, TestServerContext server) {
        float original = Objects.requireNonNull(server.computeOnServer(s -> s.tickRateManager().tickrate()));
        try {
            server.runOnServer(s -> {
                require(!s.tickRateManager().isFrozen() && loaded == null,"serveur déjà occupé");
                remaining = 160;
                loaded = s;
                s.tickRateManager().setTickRate(100);
            });
            game.waitFor(_ -> InstrumentTools.limited(),160);
            game.waitTicks(15);
            server.runOnServer(s -> {
                double ms = s.getAverageTickTimeNanos() / 1e6;
                require(ms * s.tickRateManager().tickrate() > 950,"charge serveur insuffisante " + ms);
                LogUtils.getLogger().info("PER-03 · huit sondes sous charge · {} ms à {} TPS, {} attentes",
                        ms,s.tickRateManager().tickrate(),160 - remaining);
            });
            capture(game,"charge-huit-sondes-2gt",true);
        } finally {
            loaded = null;
            server.runOnServer(s -> {
                remaining = 0;
                s.tickRateManager().setTickRate(original);
            });
        }
        game.waitFor(_ -> !InstrumentTools.limited(),200);
        game.waitTicks(15);
        server.runOnServer(s -> {
            double ms = s.getAverageTickTimeNanos() / 1e6;
            require(s.tickRateManager().tickrate() == original && ms * original < 700,"cadence non rétablie");
            LogUtils.getLogger().info("PER-03 · huit sondes reprises · {} ms à {} TPS",ms,original);
        });
        capture(game,"charge-huit-sondes-reprise-1gt",false);
    }

    /** Retrouver la commande à l'écran par défilement, sans déplacer directement le panneau. */
    private static void click(ClientGameTestContext game, String label) {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),40);
        for (int page = 0; page < 8; page++) {
            int[] xy = Objects.requireNonNull(game.computeOnClient(c -> {
                if (c.gui.screen() instanceof Panel panel) {
                    for (var entry : panel.children()) {
                        if (entry instanceof Button b && b.active && b.visible && b.getMessage().getString().contains(label))
                            return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                    }
                }
                return new int[0];
            }));
            if (xy.length == 2) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(4);
                return;
            }
            game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
            game.waitTicks(3);
        }
        throw new AssertionError("PER-03 · bouton introuvable " + label);
    }

    static void play(ClientGameTestContext game, TestServerContext server) {
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
        server.runCommand("tp @a 0.5 91 3.5 180 28");
        game.waitFor(c -> c.level != null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
        server.runCommand("fill -2 90 -2 9 90 5 minecraft:smooth_stone");
        server.runCommand("fill -2 91 -2 9 95 5 minecraft:air");
        server.runCommand("fill 0 91 0 7 91 0 minecraft:redstone_wire");
        server.runCommand("setblock -1 91 0 minecraft:redstone_block");
        var input = game.getInput();
        boolean hidden = Objects.requireNonNull(game.computeOnClient(_ -> Overlay.hidden()));
        if (hidden) {
            input.pressKey(InputConstants.KEY_U);
            game.waitFor(_ -> !Overlay.hidden(),30);
        }
        boolean enabled = Objects.requireNonNull(game.computeOnClient(_ -> Overlay.active("scope")));
        require(width(0),"monde sans sondes requis");
        for (int x = 0; x < 8; x++) {
            aim(game,server,x);
            input.pressKey(InputConstants.KEY_J);
            int count = x + 1;
            game.waitFor(_ -> width(count),40);
        }
        input.lookAt(45,5);
        game.waitTicks(16);
        capture(game,"charge-huit-sondes-initial-1gt",false);
        stress(game,server);
        for (int x = 7; x >= 0; x--) {
            aim(game,server,x);
            input.holdKey(InputConstants.KEY_LSHIFT);
            try {
                input.pressKey(InputConstants.KEY_J);
            } finally {
                input.releaseKey(InputConstants.KEY_LSHIFT);
            }
            int count = x;
            game.waitFor(_ -> width(count),40);
        }
        if (!enabled) {
            input.pressKey(InputConstants.KEY_F7);
            click(game,"Analyse");
            click(game,"Instruments");
            click(game,"HUD · Oscilloscope");
            game.waitFor(_ -> !Overlay.active("scope"),30);
            click(game,"×");
            AutoDustScreenGameTest.assertClosed(game);
        }
        if (hidden) {
            input.pressKey(InputConstants.KEY_U);
            game.waitFor(_ -> Overlay.hidden(),30);
        }
        require(width(0) && !InstrumentTools.limited(),"sondes ou réduction persistantes");
    }
}
