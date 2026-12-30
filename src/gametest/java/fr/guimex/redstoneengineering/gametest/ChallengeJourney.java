package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import java.util.Objects;
import org.jspecify.annotations.NonNull;

final class ChallengeJourney {
    private final ClientGameTestContext game;
    private final TestServerContext server;

    private ChallengeJourney(ClientGameTestContext game,TestServerContext server) {
        this.game=game;
        this.server=server;
    }

    private static @NonNull BlockPos at(int x) { return new BlockPos(x,91,0); }

    private void aim(int x) {
        server.runCommand("tp @a "+(x+.5)+" 91 3.5 180 28");
        game.waitFor(c -> {
            var player=c.player;
            return player!=null && player.onGround() && Math.abs(player.getX()-x-.5)<.01;
        },60);
        game.getInput().lookAt(180,28);
        game.waitFor(c -> c.gui.screen()==null && c.hitResult instanceof BlockHitResult hit
                && hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(at(x)),50);
        game.waitTicks(3);
    }

    private void prepare() {
        server.runCommand("tp @a 2.5 94 3.5 180 28");
        game.waitFor(c -> c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
        server.runCommand("fill -2 90 -2 7 90 5 minecraft:smooth_stone");
        server.runCommand("fill -2 91 -2 7 95 5 minecraft:air");
        server.runCommand("setblock 0 91 0 minecraft:lever[face=floor,facing=east]");
        // Une diode en amont synchronise le signal avec les ticks vanilla malgré l'arrivée réseau du clic.
        server.runCommand("setblock 1 91 0 minecraft:repeater[facing=west]");
        server.runCommand("setblock 2 91 0 minecraft:redstone_wire");
        server.runCommand("setblock 3 91 0 minecraft:repeater[facing=west]");
        server.runCommand("setblock 4 91 0 minecraft:repeater[facing=west]");
        server.runCommand("setblock 5 91 0 minecraft:redstone_wire");
        game.waitTicks(15);
        for (int x:new int[]{2,5}) {
            aim(x);
            game.getInput().pressKey(InputConstants.KEY_J);
            game.waitTicks(8);
        }
    }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var test=new ChallengeJourney(game,server);
        test.prepare();
        test.tryPulse("Écart","academie-4gt");
        test.aim(4);
        test.use();
        test.tryPulse("Réussi · allumage et extinction retardés de 6 GT","academie-6gt");
        LogUtils.getLogger().info("ACA-06 · deux répéteurs à 1+1 RT refusés, 1+2 RT acceptés");
    }

    private void tryPulse(String expected,String screenshot) {
        aim(0);
        use();
        use();
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Étude");
        click("Académie");
        if (!has("Catalogue")) click("1 · Le répéteur");
        if (has("Essentiel")) click("Essentiel");
        click("Tester la dernière impulsion");
        feedback(expected);
        game.takeScreenshot(requireNonNull(screenshot));
        click("Catalogue");
        close();
    }

    private void use() {
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        game.waitTicks(14);
    }

    private void close() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        game.waitTicks(5);
    }

    private void feedback(String fragment) {
        game.runOnClient(c -> {
            try {
                var footer=Panel.class.getDeclaredField("message");
                footer.setAccessible(true);
                String actual=(String)footer.get(c.gui.screen());
                if (!actual.contains(fragment)) throw new AssertionError("Message attendu "+fragment+", reçu "+actual);
            } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
        });
    }

    private boolean has(String name) {
        return Objects.requireNonNull(game.computeOnClient(c -> c.gui.screen() instanceof Panel p && p.children().stream()
                .anyMatch(w -> w instanceof Button b && b.getMessage().getString().contains(name))));
    }

    private void click(String name) {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
        for (int attempt=0;attempt<12;attempt++) {
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var item:p.children()) {
                    if (!(item instanceof Button w) || !w.active || !p.reachable(w)) continue;
                    if (w.getMessage().getString().contains(name))
                        return new int[]{w.getX()+w.getWidth()/2,w.getY()+w.getHeight()/2};
                }
                return new int[0];
            });
            if (Objects.requireNonNull(xy).length!=0) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(6);
                return;
            }
            game.getInput().pressKey(attempt<2 ? InputConstants.KEY_PAGEUP : InputConstants.KEY_PAGEDOWN);
            game.waitTicks(6);
        }
        throw new AssertionError("Commande de cours inaccessible "+name);
    }
}
