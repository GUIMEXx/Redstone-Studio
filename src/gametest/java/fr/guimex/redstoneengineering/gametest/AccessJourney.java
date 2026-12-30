package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Arrays;

/** Vérifie l’indépendance des deux droits depuis les commandes visibles du joueur. */
final class AccessJourney {
    private final ClientGameTestContext game;

    private AccessJourney(ClientGameTestContext game) { this.game=game; }

    static void play(ClientGameTestContext context,TestServerContext server) {
        var player=new AccessJourney(context);
        player.close();
        AutoDustScreenGameTest.setDisplay(context,1920,1080,3,"fr_fr");
        // Rétablir le répéteur du début du scénario après les essais de ponts entre fils.
        server.runCommand("setblock 1 91 0 minecraft:repeater[facing=west,delay=2]");
        server.runCommand("setblock -9 91 0 minecraft:redstone_block");
        server.runCommand("tp @a 1.5 91 2.5 180 37");
        context.waitTicks(16);
        int original=Permissions.selected();
        try {
            player.rights(true,false);
            player.target();
            context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
            context.getInput().pressKey(InputConstants.KEY_J);
            context.waitTicks(8);
            context.runOnClient(c -> {
                if (c.gui.screen()!=null || InstrumentTools.inspected()!=0 || InstrumentTools.scopeView()!=null
                        || !InstrumentTools.trace().isEmpty()) throw new AssertionError("J a lancé une acquisition interdite");
            });
            context.takeScreenshot("droits-sonde-refusee");
            player.home();
            player.click("Étude");
            player.click("Académie");
            if (!player.shows("Catalogue")) player.click("Reprendre");
            player.click("Quiz");
            player.click("Cours");
            player.requireVisible("Catalogue");
            context.takeScreenshot("droits-cours-sans-mesure");
            player.click("Catalogue");
            player.close();

            player.rights(false,true);
            player.target();
            context.runOnClient(_ -> {
                if (InstrumentTools.scopeView()!=null || !InstrumentTools.trace().isEmpty())
                    throw new AssertionError("Le retour du droit a créé une sonde sans appui");
            });
            context.getInput().pressKey(InputConstants.KEY_J);
            context.waitFor(_ -> InstrumentTools.scopeView()!=null && !InstrumentTools.trace().isEmpty(),60);
            player.home();
            player.click("Analyse");
            player.click("Inspecteur");
            player.requireVisible("Suivi");
            context.waitFor(_ -> Arrays.equals(InstrumentTools.measurement(),new int[]{8,15,2}),50);
            for (String label:new String[]{"Fiche du composant","Cours associé","Retour à la cible","Indice","Réponse"})
                if (player.shows(label)) throw new AssertionError("Commande d’étude encore présente · "+label);
            context.takeScreenshot("droits-inspecteur-sans-cours");
            player.click("Suivi");
            context.takeScreenshot("droits-suivi-sans-cours");
            player.click("Cible");
            context.waitFor(_ -> Arrays.equals(InstrumentTools.measurement(),new int[]{8,15,2}),50);
            player.compareClocks(server);
        } finally {
            player.close();
            if (Permissions.selected()!=original)
                player.rights((original&Permissions.bit(Right.STUDY))!=0,(original&Permissions.bit(Right.MEASURE))!=0);
        }
        if (Permissions.selected()!=original) throw new AssertionError("Droits non restaurés");
        LogUtils.getLogger().info("F7 · cours sans mesure, J refusé puis accepté, suivi et répéteur 8 → 15 sans cours, droits rétablis");
    }

    private void compareClocks(TestServerContext server) {
        close();
        server.runCommand("setblock 4 91 0 minecraft:redstone_wire");
        server.runCommand("setblock 5 91 0 minecraft:air");
        server.runCommand("tp @a 4.5 91 3.5 180 28");
        game.waitFor(c -> c.hitResult instanceof BlockHitResult h && h.getType()==HitResult.Type.BLOCK
                && h.getBlockPos().equals(new BlockPos(4,91,0)),50);
        game.getInput().pressKey(InputConstants.KEY_J);
        expectBus("10");
        home();
        click("Analyse");
        click("Diagnostic");
        click("Règles");
        requireVisible("CLK ·");
        click("END ·");
        game.takeScreenshot("diagnostic-meme-voie");
        click("END ·");
        // P1 est le répéteur de la ligne. P2 reste à 15 après la première validation.
        for(int i=0;i<3;i++) {
            server.runCommand("setblock -9 91 0 minecraft:air");
            expectBus(i==0?"00":"01");
            if (i==0) server.runCommand("setblock 5 91 0 minecraft:redstone_block");
            server.runCommand("setblock -9 91 0 minecraft:redstone_block");
            expectBus("11");
        }
        var stats=SignalTrace.cpuRates(InstrumentTools.trace(),0,1);
        if (stats.clocks()!=3 || stats.commits()!=1 || stats.intervals()==0)
            throw new AssertionError("CLK / END "+stats);
        game.takeScreenshot("diagnostic-clk-end");
        LogUtils.getLogger().info("Deux lignes indépendantes · {}",stats);
    }

    private void expectBus(String bits) {
        game.waitFor(_ -> {
            var trace=InstrumentTools.trace();
            return !trace.isEmpty() && trace.getLast().bus(2,false).equals(bits);
        },60);
        game.waitTicks(3);
    }

    static void worldProfile(ClientGameTestContext game,boolean first) {
        var player=new AccessJourney(game);
        if (!Permissions.allowed(Right.MEASURE) || !Permissions.allowed(Right.LAB)
                || Permissions.allowed(Right.TIME) || Permissions.allowed(Right.BULK))
            throw new AssertionError("Les droits initiaux du monde neuf ont changé");
        player.home();
        player.click("Accès");
        player.click("Réglages");
        player.click("Droits");
        if (first) {
            player.click("Contrôle du temps");
            player.click("Labo · Virtuel");
            game.waitFor(_ -> Permissions.allowed(Right.TIME) && !Permissions.allowed(Right.LAB)
                    && Permissions.allowed(Right.MEASURE),40);
            player.click("Mémoriser pour ce monde");
            var directory=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
            var file=directory.resolve("re-worlds.json");
            try {
                var values=java.nio.file.Files.readString(file);
                if (!values.contains("\""+Permissions.selected()+"\""))
                    throw new AssertionError("Droits absents du fichier");
            } catch(java.io.IOException ex) { throw new AssertionError(ex); }
        }
        game.takeScreenshot(first ? "droits-memorises" : "droits-monde-suivant");
        player.close();
        LogUtils.getLogger().info("Droits · mesures actives, temps {}, laboratoire {}",Permissions.allowed(Right.TIME),Permissions.allowed(Right.LAB));
    }

    private void close() {
        if (Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen()!=null))) {
            if (Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen() instanceof Panel))) {
                stable();
                if (shows("Accueil")) click("Accueil");
                game.getInput().pressKey(InputConstants.KEY_F7);
            } else game.getInput().pressKey(InputConstants.KEY_ESCAPE);
            game.waitFor(c -> c.gui.screen()==null,60);
        }
        game.waitTicks(3);
    }

    private void target() {
        game.getInput().lookAt(180,37);
        game.waitTicks(4);
        game.takeScreenshot("droits-visee");
        game.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && hit.getBlockPos().equals(new BlockPos(1,91,0)),50);
    }

    private void home() {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        stable();
    }

    private void stable() {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
    }

    private void rights(boolean study,boolean measure) {
        home();
        click("Accès");
        click("Réglages");
        click("Droits");
        if (Permissions.allowed(Right.MEASURE)!=measure) click("Mesures simples");
        if (Permissions.allowed(Right.STUDY)!=study) click("Académie");
        game.waitFor(_ -> Permissions.allowed(Right.STUDY)==study && Permissions.allowed(Right.MEASURE)==measure,40);
        game.takeScreenshot("droits-"+(study?"cours":"mesure")+"-"+(measure?"actif":"refus"));
        close();
    }

    private boolean shows(String label) {
        stable();
        return Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen() instanceof Panel p
                && p.children().stream().anyMatch(w -> w instanceof Button b && b.getMessage().getString().contains(label))));
    }

    private int[] locate(String label) {
        stable();
        return game.computeOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
            return p.children().stream().filter(w -> w instanceof Button b && b.active && p.reachable(b)
                            && b.getMessage().getString().contains(label))
                    .map(w -> (Button)w).map(b -> new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2})
                    .findFirst().orElse(new int[0]);
        });
    }

    private void requireVisible(String label) {
        if (locate(label).length==0) throw new AssertionError("Commande invisible · "+label);
    }

    private void click(String label) {
        for (int page=0;page<8;page++) {
            int[] xy=locate(label);
            if (xy.length!=0) {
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
