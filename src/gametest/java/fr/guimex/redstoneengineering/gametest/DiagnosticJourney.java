package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import java.util.Objects;
import org.jspecify.annotations.NonNull;

/** DIA-05/06/09. Seuls le montage, la caméra, le mur et le retrait sont préparés par commandes. */
final class DiagnosticJourney {
    private static volatile Witness active;

    static {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            var witness=active;
            if (witness!=null && witness.server==server) witness.observe();
        });
    }

    /** Témoin indépendant de la trace et de son calcul de l'écart. */
    private static final class Witness {
        final MinecraftServer server;
        long first=-1, last=-1;

        Witness(MinecraftServer server) { this.server=server; }

        void observe() {
            var world=server.overworld();
            if (first<0 && world.getBlockState(at(2)).getValue(RedstoneWireBlock.POWER)>0)
                first=world.getGameTime();
            if (last<0 && world.getBlockState(at(4)).getValue(RedstoneWireBlock.POWER)>0)
                last=world.getGameTime();
        }
    }

    private final ClientGameTestContext game;
    private final TestServerContext server;

    private DiagnosticJourney(ClientGameTestContext game,TestServerContext server) {
        this.game=game;
        this.server=server;
    }

    private static @NonNull BlockPos at(int x) { return new BlockPos(x,91,0); }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var journey=new DiagnosticJourney(game,server);
        journey.prepare();
        journey.correct();
        journey.measure();
        journey.compare();
        LogUtils.getLogger().info("Diagnostic F7 · P1/P3 déduits puis corrigés · 6 puis 2 GT vérifiés dans le monde · mur puis air");
    }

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
        server.runCommand("setblock 3 91 0 minecraft:repeater[facing=west,delay=3]");
        server.runCommand("setblock 4 91 0 minecraft:redstone_wire");
        game.waitTicks(15);
        for (int x=2;x<=4;x++) {
            aim(x);
            game.getInput().pressKey(InputConstants.KEY_J);
            int count=x-1;
            game.waitFor(_ -> {
                var trace=InstrumentTools.trace();
                return !trace.isEmpty() && trace.getLast().width()==count && trace.getLast().level(count-1)==0;
            },50);
        }
    }

    private void click(String label) {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
        for (int page=0;page<10;page++) {
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var widget:p.children()) {
                    if (widget instanceof Button b && b.active && p.reachable(b)
                            && b.getMessage().getString().contains(label))
                        return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                }
                return new int[0];
            });
            if (Objects.requireNonNull(xy).length==2) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(6);
                return;
            }
            game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
            game.waitTicks(4);
        }
        throw new AssertionError("Commande Diagnostic introuvable "+label);
    }

    private void open() {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Analyse");
        click("Diagnostic");
        click("Schéma");
    }

    private void close() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        game.waitTicks(5);
    }

    private void labels(String... required) { InspectorJourney.checkLabels(game,required); }

    private void correct() {
        open();
        click("Sortie P2");
        click("Entrée P1");
        labels("P2 → P3","Estimation 0 GT");
        click("Trouver l’entrée probable");
        labels("P1 → P2 → P3","Estimation 6 GT");
        click("Entrée P1");
        labels("P2 → P3","Estimation 0 GT");
        click("Trouver le trajet le plus lent");
        labels("P1 → P2 → P3","Estimation 6 GT");
        game.takeScreenshot("diagnostic-entree-deduite");
        close();
    }

    private void use() {
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        game.waitTicks(14);
    }

    private void pulse(int expected) {
        aim(0);
        server.runOnServer(s -> {
            for (int x:new int[]{2,4})
                if (s.overworld().getBlockState(at(x)).getValue(RedstoneWireBlock.POWER)!=0)
                    throw new AssertionError("Poudre alimentée avant le clic "+x);
            active=new Witness(s);
        });
        try {
            use();
            server.runOnServer(_ -> {
                var w=active;
                if (w==null || w.first<0 || w.last-w.first!=expected)
                    throw new AssertionError("Retard vanilla attendu "+expected+" GT, fronts "+(w==null ? "?" : w.first+" / "+w.last));
            });
        } finally {
            active=null;
        }
        use();
    }

    private void measure() {
        pulse(6);
        open();
        labels("Estimation 6 GT · écart mesuré 6 GT");
        click("Garder les délais actuels");
        labels("Avant · Estimation 6 GT · écart mesuré 6 GT","Estimation 6 GT · écart mesuré ? GT");
        game.takeScreenshot("diagnostic-reference-6gt");
        close();
        aim(3);
        for (int delay:new int[]{4,1}) {
            use();
            server.runOnServer(s -> {
                var state=s.overworld().getBlockState(at(3));
                if (!state.is(Blocks.REPEATER) || state.getValue(RepeaterBlock.DELAY)!=delay)
                    throw new AssertionError("Réglage au clic droit attendu "+delay+" RT, obtenu "+state);
            });
        }
        pulse(2);
        open();
        labels("Estimation 2 GT · écart mesuré 2 GT","Avant · Estimation 6 GT · écart mesuré 6 GT");
        game.takeScreenshot("diagnostic-comparaison-6-2gt");
    }

    private void compare() {
        click("Mémoriser les composants");
        labels("P2 [3, 91, 0]","1 RT");
        server.runCommand("fill -1 91 1 5 93 1 minecraft:smooth_stone");
        game.waitTicks(12);
        labels("\nP2 [3, 91, 0] ? hors de vue","Chemin inconnu");
        game.takeScreenshot("diagnostic-occultation");
        server.runCommand("fill -1 91 1 5 93 1 minecraft:air");
        game.waitTicks(12);
        labels("P1 → P2 → P3","1 RT");
        server.runCommand("setblock 3 91 0 minecraft:air");
        game.waitTicks(12);
        labels("Δ P2 [3, 91, 0] Air","Chemin inconnu");
        game.takeScreenshot("diagnostic-retrait-visible");
        close();
    }
}
