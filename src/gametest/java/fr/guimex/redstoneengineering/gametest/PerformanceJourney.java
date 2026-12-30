package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** DIA-07. P1, P2 dans deux chunks. Même bouton de pierre, sortie libre puis verrouillée. */
final class PerformanceJourney {
    private final ClientGameTestContext game;
    private final TestServerContext server;

    private PerformanceJourney(ClientGameTestContext game,TestServerContext server) {
        this.game=game;
        this.server=server;
    }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var test=new PerformanceJourney(game,server);
        test.prepare();
        test.replay();
        test.gap();
    }

    private void prepare() {
        server.runCommand("tp @a 14.5 94 3.5 180 28");
        game.waitFor(c -> c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(1,0));
        server.runCommand("fill 10 90 -7 20 90 6 minecraft:smooth_stone");
        server.runCommand("fill 10 91 -7 20 95 6 minecraft:air");
        server.runCommand("setblock 12 91 0 minecraft:stone_button[face=floor,facing=north]");
        // Synchroniser le front du bouton avec une mise à jour vanilla avant P1.
        server.runCommand("setblock 13 91 0 minecraft:repeater[facing=west]");
        server.runCommand("setblock 14 91 0 minecraft:redstone_wire");
        server.runCommand("setblock 15 91 0 minecraft:repeater[facing=west,delay=2]");
        server.runCommand("setblock 16 91 0 minecraft:redstone_wire");
        server.runCommand("setblock 15 91 -1 minecraft:repeater[facing=north]");
        server.runCommand("setblock 15 91 -2 minecraft:lever[face=floor,facing=east]");
        game.waitTicks(16);
        for (int x:new int[]{14,16}) {
            aim(x,0);
            game.getInput().pressKey(InputConstants.KEY_J);
            int count=x==14 ? 1 : 2;
            game.waitFor(_ -> {
                var trace=InstrumentTools.trace();
                return !trace.isEmpty() && trace.getLast().width()==count && trace.getLast().level(count-1)==0;
            },50);
        }
        open();
        click("Effacer et recommencer");
        close();
    }

    private void aim(int x,int z) {
        int yaw=z==0 ? 180 : 0;
        double eyeZ=z==0 ? 3.5 : z-2.5;
        server.runCommand("tp @a "+(x+.5)+" 91 "+eyeZ+" "+yaw+" 28");
        game.waitFor(c -> {
            var player=c.player;
            return player!=null && player.onGround() && Math.abs(player.getX()-x-.5)<.01
                    && Math.abs(player.getZ()-eyeZ)<.01;
        },50);
        game.getInput().lookAt(yaw,28);
        game.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && hit.getBlockPos().equals(new BlockPos(x,91,z)),50);
        game.waitTicks(4);
    }

    private void pulse(boolean locked) {
        aim(12,0);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        game.waitTicks(10);
        server.runOnServer(s -> {
            var state=s.overworld().getBlockState(new BlockPos(15,91,0));
            if (state.getValue(RepeaterBlock.LOCKED)!=locked || state.getValue(RepeaterBlock.POWERED)==locked)
                throw new AssertionError("État réel du répéteur "+state);
        });
        game.waitTicks(23);
    }

    private void replay() {
        pulse(false);
        game.waitTicks(80);
        open();
        var reference=InstrumentTools.trace();
        int high=inspect(reference,false);
        labels("4 Δ · 0 ?","pic 1","Secteur actif","MSPT = temps moyen du serveur","La mémoire indique","TPS = GT");
        game.takeScreenshot("performance-temoin");
        click("Garder comme référence et relancer");
        labels("Référence · ","Rejoue le même signal");
        close();
        aim(15,-2);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        game.waitTicks(10);
        pulse(true);
        open();
        game.waitFor(_ -> InstrumentTools.trace().size()>=reference.size()+24,350);
        var replay=InstrumentTools.trace();
        if (inspect(replay,true)!=high) throw new AssertionError("Durées d'impulsion différentes");
        labels("Essai · ","Écart par rapport au premier essai","-2 Δ","2 Δ · 0 ?","4 Δ · 0 ?","Secteur actif 0, 0 · 2 Δ",
                "Δ/GT","TPS","MSPT","MiB");
        verifyWindow(replay,reference.size());
        game.takeScreenshot("performance-ecart");
        game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
        game.waitTicks(6);
        game.takeScreenshot("performance-sources");
        LogUtils.getLogger().info("DIA-07 · entrée haute {} GT, 4 puis 2 changements, sortie bloquée, même durée simulée, sources et écarts affichés",high);
    }

    /** Vérifier indépendamment la durée et les TPS des premiers GT du deuxième essai. */
    private void verifyWindow(List<SignalTrace.Frame> replay,int minimum) {
        String displayed=Objects.requireNonNull(game.computeOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("Diagnostic fermé");
            try {
                var field=Panel.class.getDeclaredField("rows");
                field.setAccessible(true);
                for (Object row:(List<?>)field.get(p)) {
                    var previous=Objects.requireNonNull(row).getClass().getDeclaredField("previous");
                    previous.setAccessible(true);
                    if (previous.get(row) instanceof String line && line.startsWith("Essai · ")) return line;
                }
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            throw new AssertionError("Aucune mesure de reprise");
        }));
        int n=Integer.parseInt(displayed.split(" s · ")[1].split(" GT")[0]);
        if (n<minimum-1 || n>=replay.size()) throw new AssertionError("Fenêtre incohérente "+displayed);
        double seconds=(replay.get(n).nanos-replay.getFirst().nanos)/1e9;
        labels(String.format(Locale.ROOT,"Essai · %.2f s · %d GT",seconds,n),
                String.format(Locale.ROOT,"%.2f TPS",n/seconds),String.format(Locale.ROOT,"%.3f Δ/GT",-2.0/n));
    }

    private static int inspect(List<SignalTrace.Frame> frames,boolean locked) {
        var input=new ArrayList<Long>();
        var output=new ArrayList<Long>();
        int high=0;
        for (int i=0;i<frames.size();i++) {
            var f=frames.get(i);
            if (f.tick!=frames.getFirst().tick+i || f.level(0)<0 || f.level(1)<0)
                throw new AssertionError("Lacune dans le scénario au GT "+f.tick);
            if (f.level(0)>0) high++;
            if (i==0) continue;
            var prior=frames.get(i-1);
            if (prior.level(0)!=f.level(0)) input.add(f.tick);
            if (prior.level(1)!=f.level(1)) output.add(f.tick);
        }
        if (input.size()!=2 || high<=0 || (locked ? !output.isEmpty() : output.size()!=2
                || output.get(0)-input.get(0)!=4 || output.get(1)-input.get(1)!=4))
            throw new AssertionError("Chronologie P1 "+input+" P2 "+output);
        return high;
    }

    private void gap() {
        click("Effacer et recommencer");
        server.runCommand("fill 12 91 1 17 93 1 minecraft:smooth_stone");
        game.waitTicks(10);
        click("Garder comme référence et relancer");
        game.runOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
            try {
                var field=Panel.class.getDeclaredField("message");
                field.setAccessible(true);
                if (!field.get(p).toString().contains("incomplète")) throw new AssertionError("Lacunes acceptées");
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        });
        game.takeScreenshot("performance-lacune");
        close();
    }

    private void open() {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Analyse");
        click("Diagnostic");
        click("TPS");
    }

    private void labels(String... required) { InspectorJourney.checkLabels(game,required); }

    private void close() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        game.waitTicks(4);
    }

    private void click(String label) {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
        for (int i=0;i<12;i++) {
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var entry:p.children()) if (entry instanceof Button b && b.active && p.reachable(b)
                        && b.getMessage().getString().contains(label))
                    return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                return new int[0];
            });
            if (xy!=null && xy.length>0) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(6);
                return;
            }
            game.getInput().pressKey(i==0 ? InputConstants.KEY_PAGEUP :
                    i<5 ? InputConstants.KEY_PAGEDOWN : InputConstants.KEY_TAB);
            game.waitTicks(5);
        }
        game.takeScreenshot("performance-commande-absente");
        throw new AssertionError("Commande inaccessible "+label);
    }
}
