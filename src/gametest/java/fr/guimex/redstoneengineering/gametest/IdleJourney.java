package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.builder.WorldActivity;
import fr.guimex.redstoneengineering.client.builder.BuilderTools;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** PER-02. Le joueur continue à viser un fil alimenté pendant les deux périodes de repos. */
final class IdleJourney {
    private final ClientGameTestContext game;

    private IdleJourney(ClientGameTestContext game) { this.game = game; }

    static void play(ClientGameTestContext game, TestServerContext server) {
        var player = new IdleJourney(game);
        server.runCommand("tp @a 0.5 91 3.5 180 28");
        game.waitFor(c -> c.level != null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
        server.runCommand("fill -3 90 -3 4 90 6 minecraft:smooth_stone");
        server.runCommand("fill -3 91 -3 4 95 6 minecraft:air");
        server.runCommand("setblock 0 90 0 minecraft:redstone_block");
        server.runCommand("fill 0 91 0 1 91 0 minecraft:redstone_wire");
        server.runCommand("tp @a 0.5 91 3.5 180 28");
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
        game.waitTicks(12);
        player.aim(0);
        player.idle(server,"avant");

        player.open("Analyse","Instruments");
        player.click("Sondes");
        player.click("+ Sonde ici");
        game.waitFor(_ -> {
            var trace = InstrumentTools.trace();
            return !trace.isEmpty() && trace.getLast().level(0)==15;
        },60);
        player.close();
        var active = WorldActivity.snapshot();
        long[] end = {0};
        server.runOnServer(s -> end[0] = s.overworld().getGameTime()+8);
        server.waitFor(s -> s.overworld().getGameTime()>=end[0],60);
        var reading = WorldActivity.snapshot();
        if (reading.acquisitions()<=active.acquisitions() || reading.rays()<=active.rays()
                || reading.scans()!=active.scans() || reading.checks()!=active.checks())
            throw new AssertionError("Sonde seule hors menu · "+active+" → "+reading);
        player.open("Analyse","Instruments");
        player.click("Sondes");
        player.click("Retirer la sonde");
        player.close();
        game.waitFor(_ -> InstrumentTools.trace().isEmpty(),60);

        var before = WorldActivity.snapshot();
        player.aim(0);
        player.open("Bâtir","Construction");
        player.click("Fixer A");
        player.close();
        player.aim(1);
        player.open("Bâtir","Construction");
        player.click("Fixer B");
        game.waitFor(_ -> BuilderTools.status().contains("A → B"),40);
        var selected = WorldActivity.snapshot();
        if (selected.scans()!=before.scans())
            throw new AssertionError("La sélection seule a lancé un parcours · "+before+" → "+selected);
        player.click("Compter les matériaux");
        // Deux bornes validées, puis deux cases effectivement parcourues.
        server.waitFor(_ -> WorldActivity.snapshot().scans()>selected.scans()
                && WorldActivity.snapshot().checks()>=selected.checks()+4,60);
        game.waitTicks(5);
        game.takeScreenshot("repos-temoin-comptage");
        player.click("Effacer A et B");
        player.close();
        player.aim(0);
        player.idle(server,"après");
    }

    private void idle(TestServerContext server, String phase) {
        var before = WorldActivity.snapshot();
        game.runOnClient(_ -> {
            if (!InstrumentTools.trace().isEmpty()) throw new AssertionError("Trame avant repos");
        });
        long[] end = {0};
        server.runOnServer(s -> end[0] = s.overworld().getGameTime()+101);
        server.waitFor(s -> s.overworld().getGameTime()>=end[0],200);
        var after = WorldActivity.snapshot();
        if (!after.equals(before)) throw new AssertionError("Activité au repos "+phase+" · "+before+" → "+after);
        game.runOnClient(c -> {
            if (c.gui.screen()!=null || !InstrumentTools.trace().isEmpty()) throw new AssertionError("Repos interrompu");
        });
        LogUtils.getLogger().info("PER-02 · 100 GT au repos {} activité · compteurs inchangés {}",phase,after);
    }

    private void aim(int x) {
        game.getInput().lookAt(x==0 ? 180 : -162,28);
        var target = new BlockPos(x,91,0);
        game.waitFor(c -> c.gui.screen()==null && c.hitResult instanceof BlockHitResult hit
                && hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(target),60);
    }

    private void open(String group, String tool) {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click(group);
        click(tool);
    }

    private void close() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        game.waitTicks(3);
    }

    private void click(String label) {
        for (int page=0;page<8;page++) {
            game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
            int[] xy = game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var child : p.children()) {
                    if (child instanceof Button b && b.active && p.reachable(b)
                            && b.getMessage().getString().contains(label))
                        return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                }
                return new int[0];
            });
            if (xy!=null && xy.length!=0) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(5);
                return;
            }
            game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
            game.waitTicks(4);
        }
        throw new AssertionError("Commande inaccessible · "+label);
    }
}
