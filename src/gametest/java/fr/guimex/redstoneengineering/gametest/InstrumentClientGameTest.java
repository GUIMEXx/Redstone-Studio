package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.overlay.Overlay;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import fr.guimex.redstoneengineering.instruments.TraceRecord;
import fr.guimex.redstoneengineering.workbench.Notebook;
import fr.guimex.redstoneengineering.workbench.Recording;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

import java.util.Arrays;
import java.util.Objects;

import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

/** Les sondes sont ajoutées par F7 et le pointeur sur un circuit indépendant de l'interface. */
public final class InstrumentClientGameTest implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext context) {
        try (var world = context.worldBuilder().adjustSettings(
                s -> s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server = world.getServer();
            server.runCommand("tp @a 0.5 91 3.5 180 28");
            context.waitFor(c -> c.level != null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
            server.runCommand("fill -10 90 -3 7 90 6 minecraft:smooth_stone");
            server.runCommand("fill -10 91 -3 7 94 6 minecraft:air");
            server.runCommand("fill -7 91 0 0 91 0 minecraft:redstone_wire");
            server.runCommand("setblock 1 91 0 minecraft:repeater[facing=west,delay=2]");
            // Le premier répéteur transforme la commande entre ticks en une transition pendant le tick du bloc.
            server.runCommand("setblock -8 91 0 minecraft:repeater[facing=west]");
            server.runCommand("setblock -9 91 0 minecraft:redstone_block");
            server.runCommand("tp @a 0.5 91 3.5 180 28");
            AutoDustScreenGameTest.setDisplay(context,1920, 1080, 3, "fr_fr");
            context.waitTicks(12);
            require(InstrumentTools.inspected()==0 && InstrumentTools.trace().isEmpty(),"Acquisition au repos");
            LogUtils.getLogger().info("Instruments au repos · aucune lecture ciblée ni trame en 12 GT");
            inspect(context,0);
            click(context,"+ Sonde ici");
            context.waitFor(_ -> lastBus("1"));
            require(InstrumentTools.inspected()>0,"Acquisition sur demande");
            click(context,"Accueil");
            context.getInput().pressKey(InputConstants.KEY_F7);
            AutoDustScreenGameTest.assertClosed(context);
            server.runCommand("tp @a 1.5 91 3.5 180 28");
            inspect(context,1);
            context.waitTicks(4);
            require(Arrays.equals(InstrumentTools.measurement(),new int[]{8,15,2}),
                    "Entrée du répéteur, sortie et délai " + Arrays.toString(InstrumentTools.measurement()));
            context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
            context.waitTicks(2);
            context.takeScreenshot("instruments-repeteur");
            click(context,"Cours associé");
            context.takeScreenshot("instruments-cours");
            click(context,"Retour à la cible");
            require(Arrays.equals(InstrumentTools.measurement(),new int[]{8,15,2}),"Retour au répéteur après le cours");
            revokeStudyDuringLesson(context);
            click(context,"Suivi");
            context.takeScreenshot("instruments-historique");
            click(context,"Cible");
            long firstTick=InstrumentTools.trace().getFirst().tick;
            click(context,"+ Sonde ici");
            context.waitFor(_ -> lastBus("11"));
            var old=InstrumentTools.trace().getFirst();
            require(old.tick==firstTick && old.bus(2,false).equals("1?"),"Conserver P1 sans inventer le passé de P2");
            click(context,"<");
            click(context,"Instruments");
            // Ce parcours teste la rupture de visibilité en mode classique.
            click(context,"Suivi à distance");
            for (int i=0;i<2;i++) {
                server.runCommand("setblock -9 91 0 minecraft:air");
                context.waitFor(_ -> lastBus("00"));
                context.waitTicks(6);
                server.runCommand("setblock -9 91 0 minecraft:redstone_block");
                context.waitFor(_ -> lastBus("11"));
                context.waitTicks(4);
            }
            var trace=InstrumentTools.trace();
            LogUtils.getLogger().info("Bus par GT {}. Écart mesuré {} GT",
                    trace.stream().map(f -> f.tick+"="+f.bus(2,false)).toList(), SignalTrace.offset(trace,0,1));
            require(SignalTrace.offset(trace,0,1).orElse(-1L)==4L, "Délai du répéteur de 2 RT");
            require(SignalTrace.analyze(trace,1).period()>0,"Deux fronts de sortie");
            require(trace.stream().anyMatch(f -> f.bus(2,false).equals("10")),"Transition partielle du bus");
            context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
            context.waitTicks(2);
            context.takeScreenshot("instruments-chronogramme");
            recording(context);
            click(context,"<");
            compareTrials(context,server);
            click(context,"Diagnostic");
            context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
            context.waitTicks(2);
            context.takeScreenshot("instruments-diagnostic");
            click(context,"Schéma");
            context.takeScreenshot("instruments-chemin");
            click(context,"TPS");
            context.takeScreenshot("instruments-activite");
            click(context,"Signaux");
            server.runCommand("setblock 0 91 0 minecraft:air");
            context.waitFor(_ -> lastBus("?0"));
            require(SignalTrace.analyze(InstrumentTools.trace(),0).length()==0,"Rupture distincte du zéro");
            server.runCommand("setblock 0 91 0 minecraft:redstone_wire");
            context.waitFor(_ -> lastBus("11"));
            require(SignalTrace.analyze(InstrumentTools.trace(),0).rises()==0,"Retour sans front inventé");
            occludeFirstChannel(context, server);
            exerciseTime(context,server);
            exerciseLiveHud(context,server);
            diagnoseWires(context,server);
            AccessJourney.play(context,server);
            LogUtils.getLogger().info("Instruments F7, répéteur 8 → 15, délai 4 GT, bus 11/00 et lacune vérifiés");
        }
    }

    private static boolean offers(Panel panel, String label) {
        return panel.children().stream().anyMatch(widget -> widget instanceof Button button
                && button.getMessage().getString().startsWith(label));
    }

    private static void revokeStudyDuringLesson(ClientGameTestContext context) {
        require(Permissions.allowed(Right.STUDY), "Étude disponible avant révocation");
        click(context, "Cours associé");
        click(context, "Indice");
        click(context, "Réponse");
        context.runOnClient(c -> require(c.gui.screen() instanceof Panel p && offers(p, "Retour à la cible"),
                "La révocation doit intervenir pendant la leçon"));
        Permissions.toggle(Right.STUDY);
        try {
            context.waitFor(c -> c.gui.screen() instanceof Panel p && offers(p, "+ Sonde ici")
                    && !offers(p, "Cours associé") && !offers(p, "Fiche du composant")
                    && !offers(p, "Retour à la cible") && !offers(p, "Indice") && !offers(p, "Réponse"), 40);
            require(Arrays.equals(InstrumentTools.measurement(), new int[]{8,15,2}),
                    "Retirer Étude ne doit pas couper la mesure du répéteur");
            context.takeScreenshot("instruments-etude-revoquee");
        } finally {
            Permissions.toggle(Right.STUDY);
        }
        context.waitFor(c -> c.gui.screen() instanceof Panel p && offers(p, "Cours associé")
                && offers(p, "Fiche du composant"), 40);
        context.waitTicks(4);
        context.runOnClient(c -> require(c.gui.screen() instanceof Panel p && offers(p, "+ Sonde ici")
                && !offers(p, "Retour à la cible") && !offers(p, "Indice") && !offers(p, "Réponse"),
                "Rendre Étude ne doit pas rouvrir le cours ni afficher sa réponse"));
        context.takeScreenshot("instruments-etude-retablie");
        LogUtils.getLogger().info("Étude retirée pendant la leçon, mesure 8 → 15 conservée, aucun cours rouvert");
    }

    private static void occludeFirstChannel(ClientGameTestContext context, TestServerContext server) {
        require(!Permissions.allowed(Right.HIDDEN) && lastBus("11"), "Deux voies visibles avant le mur");
        long start = InstrumentTools.trace().getLast().tick;
        // Depuis x=1,5 et z=3,5, seul le rayon vers P1 traverse x=0 et z=1. P2 reste à x=1,5.
        server.runCommand("fill 0 91 1 0 92 1 minecraft:stone");
        try {
            context.waitFor(_ -> lastBus("?1"), 40);
            context.waitTicks(5);
            require(lastBus("?1"), "Le mur doit masquer la poudre sans masquer le répéteur");
            require(SignalTrace.analyze(InstrumentTools.trace(), 0).length() == 0,
                    "Une mesure occultée ne devient pas zéro");
            context.takeScreenshot("instruments-p1-occultee");
        } finally {
            server.runCommand("fill 0 91 1 0 92 1 minecraft:air");
        }
        context.waitFor(_ -> lastBus("11"), 40);
        var frames = InstrumentTools.trace();
        require(frames.stream().anyMatch(f -> f.tick > start && f.bus(2, false).equals("?1")),
                "La lacune de P1 doit rester dans la trace");
        require(frames.stream().filter(f -> f.tick >= start).allMatch(f -> f.level(1) == 15),
                "Le signal de P2 doit rester à 15 sur toute la séquence");
        var visible = SignalTrace.analyze(frames, 0);
        require(visible.rises() == 0 && visible.period() < 0, "Aucun front ni période à travers le mur");
        LogUtils.getLogger().info("Mur sélectif · 11 → ?1 → 11, P2 à 15 et aucun front inventé sur P1");
    }

    private static void diagnoseWires(ClientGameTestContext context, TestServerContext server) {
        server.runCommand("setblock 1 91 0 minecraft:redstone_wire");
        for (int x : new int[]{1,-1}) {
            server.runCommand("tp @a "+(x+.5)+" 91 3.5 180 28");
            inspect(context,x);
            click(context,"+ Sonde ici");
            click(context,"Accueil");
            click(context,"×");
        }
        context.waitFor(_ -> lastBus("111"),40);
        context.getInput().pressKey(InputConstants.KEY_F7);
        context.waitForScreen(Panel.class);
        click(context,"Diagnostic");
        click(context,"Schéma");
        click(context,"Indépendants");
        context.waitTicks(7);
        context.takeScreenshot("pont-detecte");
        click(context,"Reliés par fil");
        context.waitTicks(7);
        context.takeScreenshot("pont-voulu");
        click(context,"Règles");
        click(context,"P1 · écriture");
        server.runCommand("setblock 1 91 0 minecraft:repeater[facing=north]");
        context.waitFor(_ -> lastBus("101"),40);
        require(SignalTrace.violation(InstrumentTools.trace(),0,1)>=0,"DATA varie sous WRITE");
        server.runCommand("setblock 1 91 0 minecraft:redstone_wire");
        context.waitFor(_ -> lastBus("111"),40);
        require(SignalTrace.mismatch(InstrumentTools.trace(),"0110").isPresent(),"XOR de 11 devrait être nul");
        click(context,"Garder la courbe et recommencer");
        context.waitFor(_ -> lastBus("111"),40);
        server.runCommand("setblock -9 91 0 minecraft:air");
        context.waitFor(_ -> lastBus("000"),40);
        context.waitTicks(5);
        context.takeScreenshot("diagnostic-comparaison");
    }

    private static void compareTrials(ClientGameTestContext context, TestServerContext server) {
        click(context,"Projets");
        WorkbenchGameTest.setField(context, "Mesures du répéteur");
        click(context,"Créer ou ouvrir");
        click(context,"Essais");
        WorkbenchGameTest.setField(context, "Alimentation à gauche");
        context.waitTicks(70);
        click(context,"Capturer A");
        server.runCommand("setblock -9 91 0 minecraft:air");
        context.waitFor(_ -> lastBus("00"));
        context.waitTicks(70);
        click(context,"Capturer B");
        click(context,"Comparer A et B");
        var book = new Notebook(FabricLoader.getInstance().getConfigDir().resolve("re-notes.json"));
        int slot = book.list("projects").indexOf("Mesures du répéteur");
        var a = Recording.read(book.get("record."+slot+".A",""));
        var b = Recording.read(book.get("record."+slot+".B",""));
        require(a.samples().size()==64 && b.samples().size()==64 && a.firstDifference(b)==0,"Premier écart attendu à +0 GT");
        context.waitTicks(6);
        context.waitFor(c -> c.gui.screen() instanceof Panel p && p.scrollOffset()>0,20);
        context.takeScreenshot("essais-comparaison");
        click(context,"Exporter les mesures");
        server.runCommand("setblock -9 91 0 minecraft:redstone_block");
        context.waitFor(_ -> lastBus("11"));
        click(context,"<");
    }

    private static void recording(ClientGameTestContext context) {
        click(context,"Bus");
        click(context,"P1 → MSB");
        context.waitFor(_ -> InstrumentTools.trace().getLast().reversed);
        click(context,"Revoir la courbe en cours");
        var file=FabricLoader.getInstance().getConfigDir().resolve("re-traces.json");
        boolean occupied=!new Notebook(file).get("record.1","").isEmpty();
        click(context,"Enregistrer ici");
        if (occupied) click(context,"Confirmer le remplacement");
        var saved=TraceRecord.decode(new Notebook(file).get("record.1",""));
        require(saved.names().equals(java.util.List.of("P1","P2")) && saved.frames().getLast().reversed
                && !saved.frames().getFirst().reversed && saved.frames().getFirst().level(1)<0
                && SignalTrace.offset(saved.frames(),0,1).orElse(-1L)==4,
                "Sauvegarde des noms, ordre, lacune et fronts");
        click(context,"Retour au bus");
        click(context,"Ouvrir");
        click(context,"Allumage précédent");
        context.waitTicks(4);
        context.takeScreenshot("instruments-relecture");
        require(InstrumentTools.trace().getLast().tick>saved.frames().getLast().tick,
                "La relecture laisse l’acquisition en direct");
        click(context,"Retour au bus");
        click(context,"P1 → LSB");
        context.waitFor(_ -> !InstrumentTools.trace().getLast().reversed);
        LogUtils.getLogger().info("Bus rechargé avec ordre historique et lacune initiale de P2, décalage 4 GT conservé");
    }

    /** Clavier et clic réels simulés, sans transmettre de coordonnées à l'outil. */
    private static void exerciseLiveHud(ClientGameTestContext context,TestServerContext server) {
        var input=context.getInput();
        click(context,"Accueil");
        input.pressKey(InputConstants.KEY_F7);
        AutoDustScreenGameTest.assertClosed(context);
        AutoDustScreenGameTest.setDisplay(context,1920, 1080, 3, "fr_fr");
        var firstFive = java.util.List.of("meter","bus","frequency","analysis","diag");
        context.runOnClient(_ -> {
            Overlay.enable("scope",false);
            for (String id : firstFive) require(Overlay.enable(id,true),"Activer "+id);
        });
        for (int x=0;x<=1;x++) {
            server.runCommand("tp @a "+(x+.5)+" 91 3.5 180 28");
            var point=new BlockPos(x,91,0);
            input.lookAt(180,28);
            context.waitFor(c -> c.hitResult instanceof BlockHitResult h && h.getBlockPos().equals(point));
            context.waitTicks(2);
            input.pressKey(InputConstants.KEY_J);
            String word=x==0?"1":"11";
            context.waitFor(c -> c.gui.screen()==null && Overlay.drawnCount()==6 && lastBus(word));
        }
        context.runOnClient(_ -> {
            require(Overlay.active("scope") && firstFive.stream().allMatch(Overlay::active),
                    "J doit ajouter l’oscilloscope comme sixième outil sans éviction");
            for (String id : firstFive) Overlay.enable(id,false);
        });
        LogUtils.getLogger().info("J · sixième instrument ajouté, deux sondes et cinq cartes préservées");
        input.holdKey(InputConstants.KEY_U);
        try {
            context.waitFor(_ -> Overlay.hidden() && Overlay.drawnCount()==0);
            context.waitTicks(10);
            context.runOnClient(c -> c.keyboardHandler.keyPress(c.getWindow().handle(),InputConstants.REPEAT,
                    new net.minecraft.client.input.KeyEvent(InputConstants.KEY_U,0,0)));
            context.waitTicks(3);
            context.runOnClient(_ -> require(Overlay.hidden() && Overlay.drawnCount()==0,
                    "Un appui maintenu sur U avec répétition ne doit masquer qu'une fois"));
        } finally {
            input.releaseKey(InputConstants.KEY_U);
        }
        context.waitTicks(2);
        input.pressKey(InputConstants.KEY_J);
        context.waitFor(_ -> !Overlay.hidden() && Overlay.drawnCount()>0 && lastBus("11"));
        context.runOnClient(_ -> {
            Overlay.enable("meter",true);
            Overlay.enable("bus",true);
        });
        long start=InstrumentTools.trace().getLast().tick;
        input.holdKey(InputConstants.KEY_S);
        try {
            context.waitFor(c -> c.player!=null && requireNonNull(c.player).getZ()>4.05);
        } finally {
            input.releaseKey(InputConstants.KEY_S);
        }
        context.waitTicks(5);
        server.runCommand("item replace entity @a weapon.mainhand with minecraft:blue_wool");
        context.waitFor(c -> c.player!=null && requireNonNull(c.player).getMainHandItem().is(Blocks.WOOL.blue().asItem()));
        input.lookAt(180,54);
        context.waitTicks(4);
        var floor=Objects.requireNonNull(context.computeOnClient(c -> c.hitResult instanceof BlockHitResult hit
                && hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().getY()==90 ? hit.getBlockPos():null),
                "Sol sous le viseur");
        input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        server.waitFor(game -> game.overworld().getBlockState(floor.above()).is(Blocks.WOOL.blue()),40);
        input.lookAt(139,14);
        for (int i=0;i<2;i++) {
            server.runCommand("setblock -9 91 0 minecraft:air");
            context.waitFor(_ -> lastBus("00"));
            context.waitTicks(5);
            server.runCommand("setblock -9 91 0 minecraft:redstone_block");
            context.waitFor(_ -> lastBus("11"));
            context.waitTicks(5);
        }
        context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
        context.waitFor(c -> Overlay.drawnCount()==3 && c.gui.screen()==null);
        var frames=InstrumentTools.trace();
        require(frames.getLast().tick>start+20 && frames.stream().allMatch(f -> f.level(0)>=0 && (f.tick<start || f.level(1)>=0)),
                "Acquisition pendant déplacement et pose");
        context.takeScreenshot("oscillo-marche-et-pose");
        context.runOnClient(_ -> {
            Overlay.action("freeze",false);
            Overlay.action("zoom",false);
            Overlay.action("mark",false);
        });
        context.waitTicks(4);
        long held=Objects.requireNonNull(context.computeOnClient(_ ->
                Objects.requireNonNull(InstrumentTools.scopeView()).frames().getLast().tick));
        context.waitTicks(8);
        require(InstrumentTools.trace().getLast().tick>held,"Le circuit continue sous la trace figée");
        context.runOnClient(_ -> {
            var graph=Objects.requireNonNull(InstrumentTools.scopeView());
            require(graph.held() && graph.frames().getLast().tick==held && graph.zoom()==2
                    && graph.markA()==held,"Gel, zoom et repère du tracé");
        });
        AutoDustScreenGameTest.setDisplay(context,960,720,3,"fr_fr");
        context.waitTicks(4);
        context.takeScreenshot("oscillo-compact-fige");
        context.runOnClient(_ -> Overlay.action("freeze",false));
        input.pressKey(InputConstants.KEY_F7);
        context.waitForScreen(Panel.class);
        click(context,"Modifier le HUD");
        click(context,"Position");
        WorkbenchGameTest.scrollTo(context,w -> w.getClass().getSimpleName().equals("MapWidget"));
        int[] corner=Objects.requireNonNull(context.computeOnClient(c -> {
            var panel=(Panel) Objects.requireNonNull(c.gui.screen());
            for (var entry:panel.children()) {
                    if (entry instanceof net.minecraft.client.gui.components.AbstractWidget w
                            && w.getClass().getSimpleName().equals("MapWidget") && panel.reachable(w)) {
                        return new int[]{w.getRight()-22,w.getY()+14};
                    }
            }
            throw new AssertionError("Plan interactif du HUD inaccessible");
        }));
        AutoDustScreenGameTest.moveGuiCursor(context,corner[0],corner[1]);
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(4);
        var config=new fr.guimex.redstoneengineering.workbench.Notebook(
                net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("re-overlay.json"));
        require("1".equals(config.get("scope.corner","")),"Position en haut à droite enregistrée");
        context.takeScreenshot("oscillo-editeur");
        click(context,"Accueil");
        input.pressKey(InputConstants.KEY_F7);
        AutoDustScreenGameTest.assertClosed(context);
        // Les deux HUD demandent le même coin. Le tracé se range sous AutoDust.
        input.pressKey(InputConstants.KEY_F9);
        ShortcutClientGameTest.assertHud(context,fr.guimex.redstoneengineering.config.HudPreferences.Format.COMPACT);
        context.waitTicks(8);
        server.runCommand("setblock -9 91 0 minecraft:air");
        context.waitFor(_ -> lastBus("00"));
        context.waitTicks(6);
        server.runCommand("setblock -9 91 0 minecraft:redstone_block");
        context.waitFor(_ -> lastBus("11"));
        context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
        context.waitTicks(4);
        context.waitFor(_ -> Overlay.drawnCount()==3);
        context.takeScreenshot("oscillo-autodust-cohabitation");
        server.runCommand("tp @a 1.5 91 2.5 180 37");
        input.lookAt(180,37);
        context.waitFor(c -> c.hitResult instanceof BlockHitResult h && h.getBlockPos().equals(new BlockPos(1,91,0)));
        context.runOnClient(_ -> {
            require(Overlay.enable("frequency",true) && Overlay.enable("analysis",true),"Profil cinq instruments");
            require(InstrumentTools.quick("inspect",false).endsWith("ON"),"Sixième outil au viseur");
            require(Overlay.active("scope") && Overlay.active("meter") && Overlay.active("bus")
                    && Overlay.active("frequency") && Overlay.active("analysis") && Overlay.active("inspect"),
                    "Aucune éviction du profil");
            require(!Overlay.enable("missing", true),"Identifiant inconnu");
        });
        context.waitFor(_ -> Overlay.drawnCount()==6 && InstrumentTools.measurement()[1]==15);
        context.runOnClient(_ -> require(InstrumentTools.info("inspect").matches("(P2 · )?15/15  200 ms  O→E.*"),
                "Puissance, délai et direction complète sur le répéteur · "+InstrumentTools.info("inspect")));
        context.takeScreenshot("hud-sixieme-au-viseur");
        input.pressKey(InputConstants.KEY_F7);
        context.waitForScreen(Panel.class);
        click(context,"Modifier le HUD");
        click(context,"Diagnostic");
        click(context,"Performances");
        context.takeScreenshot("hud-reglages-huit");
        click(context,"Accueil");
        input.pressKey(InputConstants.KEY_F7);
        AutoDustScreenGameTest.assertClosed(context);
        context.runOnClient(_ -> {
            var reloaded = new fr.guimex.redstoneengineering.workbench.Notebook(
                    net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("re-overlay.json"));
            require(reloaded.list("widgets").containsAll(java.util.List.of("scope","meter","bus","frequency",
                    "analysis","inspect","diag","perf")), "Les huit outils restent enregistrés");
        });
        context.waitFor(_ -> Overlay.drawnCount()==8);
        // F7 interrompt la pose assistée. La relancer explicitement après la fermeture.
        ShortcutClientGameTest.assertHud(context,null);
        input.pressKey(InputConstants.KEY_F9);
        ShortcutClientGameTest.assertHud(context,fr.guimex.redstoneengineering.config.HudPreferences.Format.COMPACT);
        context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
        context.waitTicks(4);
        context.takeScreenshot("hud-huit-instruments");
        LogUtils.getLogger().info("HUD · profil cinq outils, sixième au viseur, septième et huitième par F7 avec AutoDust, choix relus");
        input.pressKey(InputConstants.KEY_U);
        context.waitFor(_ -> Overlay.hidden() && Overlay.drawnCount()==0);
        input.pressKey(InputConstants.KEY_U);
        context.waitFor(_ -> Overlay.drawnCount()==8);
        for (int count : new int[]{2,8}) {
            input.pressKey(InputConstants.KEY_F7);
            context.waitForScreen(Panel.class);
            click(context,"Modifier le HUD");
            click(context,"Garder deux mesures à l’écran");
            click(context,"Accueil");
            input.pressKey(InputConstants.KEY_F7);
            AutoDustScreenGameTest.assertClosed(context);
            context.waitFor(_ -> Overlay.drawnCount()==count,60);
            context.takeScreenshot("hud-priorite-"+count);
        }
        input.pressKey(InputConstants.KEY_F9);
        ShortcutClientGameTest.assertHud(context,fr.guimex.redstoneengineering.config.HudPreferences.Format.COMPACT);
        context.runOnClient(_ -> {
            for (String id : java.util.List.of("frequency","analysis","inspect","diag","perf")) Overlay.enable(id,false);
        });
        context.waitFor(_ -> Overlay.drawnCount()==3);
        input.pressKey(InputConstants.KEY_F9);
        ShortcutClientGameTest.assertHud(context,null);
        input.pressKey(InputConstants.KEY_J);
        context.waitFor(_ -> InstrumentTools.scopeView()!=null && InstrumentTools.scopeView().names().size()==1);
        context.runOnClient(_ -> {
            Overlay.enable("meter",false);
            Overlay.enable("bus",false);
            Overlay.enable("scope",false);
        });
        LogUtils.getLogger().info("Oscillo au viseur, deux voies, marche, clic droit, maintien U avec répétition, gel, zoom, position, AutoDust et retrait validés");
    }

    private static void exerciseTime(ClientGameTestContext context, TestServerContext server) {
        try {
            if (!Permissions.allowed(Right.TIME)) Permissions.toggle(Right.TIME);
            click(context,"<");
            click(context,"Instruments");
            click(context,"Temps");
            click(context,"10 TPS");
            server.waitFor(game -> game.tickRateManager().tickrate()==10,40);
            click(context,"Pause");
            server.waitFor(game -> game.tickRateManager().isFrozen(),40);
            context.waitTicks(4);
            long start = InstrumentTools.trace().getLast().tick;
            click(context,"+1 RT");
            context.waitFor(_ -> InstrumentTools.trace().getLast().tick >= start+2);
            context.waitTicks(4);
            require(InstrumentTools.trace().getLast().tick == start+2,"Pas exact de deux GT");
            Permissions.toggle(Right.TIME);
            server.waitFor(game -> !game.tickRateManager().isFrozen() && game.tickRateManager().tickrate()==20,40);
            long before = InstrumentTools.trace().getLast().tick;
            Permissions.toggle(Right.ADVANCED);
            server.waitFor(game -> game.overworld().getGameTime() >= before+6,40);
            require(InstrumentTools.trace().isEmpty(),"Trace retirée pendant la révocation");
            Permissions.toggle(Right.ADVANCED);
            context.waitFor(_ -> lastBus("11") && InstrumentTools.trace().getLast().tick > before+6);
            require(InstrumentTools.trace().stream().anyMatch(f -> f.tick>before && f.bus(2,false).equals("??")),
                    "Lacune de révocation des acquisitions");
            Permissions.toggle(Right.TIME);
            server.runOnServer(game -> game.tickRateManager().setFrozen(true));
            click(context,"Reprendre");
            context.waitTicks(3);
            server.runOnServer(game -> {
                require(game.tickRateManager().isFrozen(),"Un gel externe est conservé");
                game.tickRateManager().setFrozen(false);
            });
            click(context,"#1 P1");
            click(context,"10 TPS");
            server.waitFor(game -> game.tickRateManager().tickrate()==10,40);
            server.runOnServer(_ -> {
                Permissions.toggle(Right.TIME);
                Permissions.toggle(Right.TIME);
            });
            server.waitFor(game -> game.tickRateManager().tickrate()==20,40);
            server.runCommand("setblock -9 91 0 minecraft:air");
            context.waitFor(_ -> lastBus("00"));
            server.runCommand("setblock -9 91 0 minecraft:redstone_block");
            context.waitTicks(10);
            server.runOnServer(game -> require(!game.tickRateManager().isFrozen(),
                    "Un ancien déclencheur doit rester invalidé après restitution immédiate du droit"));
            context.waitFor(_ -> lastBus("11"));
            WorkbenchGameTest.type(context,2,"00");
            click(context,"#2 Bus");
            server.runCommand("setblock -9 91 0 minecraft:air");
            server.waitFor(game -> game.tickRateManager().isFrozen(),40);
            require(lastBus("00"),"Arrêt automatique au mot 00");
            context.takeScreenshot("pause-bus");
            click(context,"Reprendre");
            server.waitFor(game -> !game.tickRateManager().isFrozen(),40);
            click(context,"#1 P1");
            server.runCommand("setblock -9 91 0 minecraft:redstone_block");
            server.waitFor(game -> game.tickRateManager().isFrozen(),40);
            click(context,"Reprendre");
            server.waitFor(game -> !game.tickRateManager().isFrozen(),40);
            context.waitFor(_ -> lastBus("11"));
            click(context,"#3 P1");
            server.waitFor(game -> game.tickRateManager().isFrozen(),40);
            Permissions.toggle(Right.MEASURE);
            server.waitFor(game -> !game.tickRateManager().isFrozen(),40);
            context.waitTicks(3);
            LogUtils.getLogger().info("Temps +1 RT, restitution après révocation, gel externe et interruption vérifiés");
        } finally {
            Permissions.reset();
            server.runOnServer(game -> {
                game.tickRateManager().setFrozen(false);
                game.tickRateManager().setTickRate(20);
            });
        }
    }

    private static boolean lastBus(String expected) {
        var trace=InstrumentTools.trace();
        return !trace.isEmpty() && trace.getLast().bus(expected.length(),false).equals(expected);
    }

    private static void inspect(ClientGameTestContext context,int x) {
        context.waitFor(c -> {
            var player = c.player;
            return player!=null && Math.abs(player.getX()-x-0.5)<.01 && player.onGround();
        });
        context.getInput().lookAt(180,28);
        context.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(new BlockPos(x,91,0)));
        context.waitTicks(2);
        context.getInput().pressKey(InputConstants.KEY_F7);
        context.waitForScreen(Panel.class);
        click(context,"Inspecteur");
    }

    private static void require(boolean passed,String why) {
        if (!passed) throw new AssertionError(why);
    }
}
