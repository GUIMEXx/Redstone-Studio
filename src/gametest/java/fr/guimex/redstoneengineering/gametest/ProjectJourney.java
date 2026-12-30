package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.overlay.Overlay;
import fr.guimex.redstoneengineering.client.workbench.Academy;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.workbench.Notebook;
import fr.guimex.redstoneengineering.workbench.Project;
import fr.guimex.redstoneengineering.workbench.Recording;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** PRJ-01 à 04. Les commandes préparent le banc et le point de vue. Les fichiers ne servent qu'à vérifier. */
final class ProjectJourney {
    private static final Path CONFIG=FabricLoader.getInstance().getConfigDir();
    private static final String MEMO="Comparer les voies de sortie de l'ALU";
    private static final String SETUP="Levier 0 vers 15 maintenu, meme ligne";
    private final ClientGameTestContext game;
    private final TestServerContext server;
    private final String name;
    private final int slot;

    private ProjectJourney(ClientGameTestContext game,TestServerContext server) {
        this.game=game;
        this.server=server;
        var names=book().list("projects");
        slot=names.size();
        String title="ALU 4 bits";
        for (int i=2;names.contains(title);i++) title="ALU 4 bits "+i;
        name=title;
    }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var journey=new ProjectJourney(game,server);
        try {
            journey.prepare();
            journey.notes();
            journey.tasks();
            journey.versions();
            journey.reopen();
            journey.navigate();
            journey.trials();
        } catch (IOException error) {
            throw new AssertionError("Relecture des exports PRJ",error);
        }
        LogUtils.getLogger().info("PRJ · {} · tâches, relevés, versions, guidage, comparaison et fichiers relus",journey.name);
    }

    /** Relance dédiée sur la copie du carnet du parcours précédent, dans un autre monde. */
    static void restored(ClientGameTestContext game,TestServerContext server) {
        var test=new ProjectJourney(game,server);
        test.open();
        test.click("ALU 4 bits");
        InspectorJourney.checkLabels(game,"3/3 tâches","1 point","2 versions");
        test.click("Relevés");
        test.click("Guider");
        test.message("Aucun repère vérifié ici");
        game.takeScreenshot("reprise-repere-etranger");
        test.click("Essais");
        test.click("Comparer A et B");
        InspectorJourney.checkLabels(game,"Premier écart à +10 GT","A / B 2 / 6 GT");
        game.takeScreenshot("reprise-deux-mesures");
        test.close();
        LogUtils.getLogger().info("DAT-01 · nouvelle JVM, 2 versions et 2 mesures relues, repère étranger refusé");
    }

    private static Notebook book() { return new Notebook(CONFIG.resolve("re-notes.json")); }

    private Project saved() {
        var data=book();
        require(data.list("projects").get(slot).equals(name),"Projet non retrouvé");
        return Project.load(name,data.get("project."+slot,""));
    }

    private static void require(boolean ok,String message) {
        if (!ok) throw new AssertionError("PRJ · "+message);
    }

    private void prepare() {
        server.runCommand("tp @a 3.5 94 3.5 180 28");
        game.waitFor(c -> c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
        server.runCommand("fill -2 90 -2 7 90 12 minecraft:smooth_stone");
        server.runCommand("fill -2 91 -2 7 95 12 minecraft:air");
        server.runCommand("setblock 0 91 0 minecraft:lever[face=floor,facing=east]");
        server.runCommand("setblock 1 91 0 minecraft:repeater[facing=west]");
        server.runCommand("setblock 2 91 0 minecraft:redstone_wire");
        server.runCommand("setblock 3 91 0 minecraft:repeater[facing=west]");
        server.runCommand("setblock 4 91 0 minecraft:redstone_wire");
        game.waitTicks(16);
        aim(3);
    }

    private void aim(int x) {
        server.runCommand("tp @a "+(x+.5)+" 91 3.5 180 28");
        game.waitFor(c -> {
            var player=c.player;
            return player!=null && player.onGround() && Math.abs(player.getX()-x-.5)<.01;
        },60);
        game.getInput().lookAt(180,28);
        game.waitFor(c -> c.gui.screen()==null && c.hitResult instanceof BlockHitResult hit
                && hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(new BlockPos(x,91,0)),50);
        game.waitTicks(4);
    }

    private void open() {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Bâtir");
        click("Projets");
    }

    private void close() {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        game.waitTicks(5);
    }

    private void notes() {
        open();
        click("Créer ou ouvrir");
        message("Donne un nom au projet.");
        type("Nom du projet",name);
        click("Créer ou ouvrir");
        type("Note le but",MEMO);
        click("Mes projets");
        message("Enregistre le carnet");
        require(saved().memo().isEmpty(),"Brouillon enregistré malgré le refus");
        click("Fiche technique");
        type("Dimensions","5 x 1 x 1");
        type("Entrées","A B 4 bits");
        type("Sorties","S 4 bits");
        type("Délai · unité","2 ou 6 GT");
        type("Provenance","Banc local");
        top();
        click("Enregistrer");
        var p=saved();
        require(p.memo().equals(MEMO) && p.sheet().equals(new Project.Sheet("5 x 1 x 1",
                "A B 4 bits","S 4 bits","2 ou 6 GT","Banc local")),"Fiche incorrecte");
        click("Fiche technique");
    }

    private void tasks() {
        click("Tâches");
        type("Nouvelle tâche","Somme");
        click("Ajouter");
        type("Nouvelle tâche","XOR");
        click("Ajouter");
        type("Nouvelle tâche","Selection de sortie");
        click("Prérequis ");
        type("Prérequis ·","1,3");
        click("Ajouter");
        require(saved().tasks().size()==2,"Dépendance circulaire acceptée");
        type("Prérequis ·","1,2");
        click("Ajouter");
        require(saved().tasks().get(2).requires().equals(List.of(1,2)),"Prérequis perdus");
        click("[ ] 1");
        click("[ ] 3");
        require(!saved().tasks().get(2).done(),"Tâche validée avant XOR");
        message("Termine d’abord la tâche 2");
        game.takeScreenshot("projet-prerequis-en-attente");
        click("Schéma des dépendances");
        InspectorJourney.checkLabels(game,"#1 · Somme","Validé","#2 · XOR","À tester","[1, 2] → #3","Bloqué");
        game.takeScreenshot("projet-schema-alu");
        click("Retour aux tâches");
        click("[ ] 2");
        click("[ ] 3");
        click("[x] 1");
        require(saved().tasks().stream().allMatch(task -> Objects.requireNonNull(task).done()),"Prérequis déjà utilisé retiré");
        message("Décoche d’abord la tâche 3");
        game.takeScreenshot("projet-prerequis-valides");
    }

    private void versions() {
        click("Relevés");
        click("Relever la cible");
        click("Garder cette version");
        require(saved().versions().getFirst().blocks().values().iterator().next().contains("delay=1"),"Version 1");
        close();
        delay(3);
        open();
        click("Relevés");
        click("Relever la cible");
        click("Garder cette version");
        click("Comparer à v1");
        message("1 point commun · 1 écart");
        InspectorJourney.checkLabels(game,"delay=1","delay=3");
        var saved=saved();
        require(saved.blocks().size()==1 && saved.versions().size()==2
                && saved.compare(saved.versions().getFirst()).size()==1,"Relevés incompatibles");
        game.takeScreenshot("projet-versions");
    }

    private void delay(int value) {
        aim(3);
        for (int i=0;i<2;i++) {
            game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            game.waitTicks(7);
        }
        server.runOnServer(s -> require(s.overworld().getBlockState(new BlockPos(3,91,0))
                .getValue(RepeaterBlock.DELAY)==value,"Réglage réel du répéteur"));
    }

    private void reopen() throws IOException {
        click("Carnet");
        click("Mes projets");
        close();
        AutoDustScreenGameTest.setDisplay(game,960,720,3,"fr_fr");
        open();
        type("Nom du projet",name);
        click("Créer ou ouvrir");
        InspectorJourney.checkLabels(game,"3/3 tâches","1 point","2 versions");
        game.takeScreenshot("projet-reprise-petite-fenetre");
        String text=export("Exporter en Markdown");
        for (String line:List.of("# "+name,MEMO,"Dimensions · 5 x 1 x 1","Entrées · A B 4 bits",
                "Sorties · S 4 bits","Délai · 2 ou 6 GT","Provenance · Banc local",
                "[x] #3 Selection de sortie ← [1, 2]","minecraft:overworld","3, 91, 0","## v1","## v2","delay=1","delay=3"))
            require(text.contains(line),"Export incomplet "+line);
        close();
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
    }

    private void navigate() {
        server.runCommand("tp @a 3.5 91 9.5 180 8");
        game.waitFor(c -> c.player!=null && Math.abs(requireNonNull(c.player).getZ()-9.5)<.01,40);
        boolean hidden=Objects.requireNonNull(game.computeOnClient(_ -> Overlay.hidden()));
        if (hidden) game.getInput().pressKey(InputConstants.KEY_U);
        open();
        click("Relevés");
        click("Guider");
        AutoDustScreenGameTest.assertClosed(game);
        game.waitFor(_ -> Academy.guidance().startsWith("3, 91, 0 · 9 m"),50);
        game.waitTicks(6);
        game.takeScreenshot("projet-retour-repere");
        game.getInput().holdKey(InputConstants.KEY_W);
        try {
            game.waitFor(c -> c.player!=null && requireNonNull(c.player).getZ()<5,50);
        } finally {
            game.getInput().releaseKey(InputConstants.KEY_W);
        }
        game.waitFor(_ -> !Academy.guidance().isEmpty() && !Academy.guidance().endsWith("9 m"),30);
        open();
        click("Relevés");
        click("Arrêter");
        require(Objects.requireNonNull(game.computeOnClient(_ -> Academy.guidance().isEmpty())),"Repère résiduel");
        close();
        if (hidden) game.getInput().pressKey(InputConstants.KEY_U);
    }

    private void trials() throws IOException {
        delay(1);
        for (int x:new int[]{4,2}) {
            aim(x);
            game.getInput().pressKey(InputConstants.KEY_J);
            int count=x==4 ? 1 : 2;
            game.waitFor(_ -> {
                var trace=InstrumentTools.trace();
                return !trace.isEmpty() && trace.getLast().width()==count && trace.getLast().level(count-1)==0;
            },60);
        }
        game.waitTicks(66);
        open();
        click("Essais");
        type("Entrées et conditions",SETUP);
        click("Aligner sur P2");
        click("Capturer A");
        message("Montée P2 introuvable");
        require(book().get("record."+slot+".A","").isEmpty(),"Capture sans front");
        close();
        capture("A",2);
        click("Capturer B");
        message("Même montée P2");
        require(book().get("record."+slot+".B","").isEmpty(),"Même acquisition utilisée deux fois");
        click("Capturer A");
        message("Clique encore");
        close();
        aim(0);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        game.waitTicks(14);
        delay(3);
        capture("B",6);
        click("Comparer A et B");
        InspectorJourney.checkLabels(game,"Premier écart à +10 GT","A / B 2 / 6 GT");
        game.takeScreenshot("projet-comparaison-2-6gt");
        String text=export("Exporter les mesures");
        for (String line:List.of("Premier écart à +10 GT","A / B 2 / 6 GT","8 GT avant","Entrées P2 identiques",
                book().get("record."+slot+".A",""),book().get("record."+slot+".B","")))
            require(text.contains(line),"Mesure absente du rapport");
        close();
    }

    private void capture(String label,int lag) {
        aim(0);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        game.waitTicks(70);
        open();
        click("Essais");
        click("Capturer "+label);
        var capture=Recording.read(book().get("record."+slot+"."+label,""));
        require(capture.aligned() && capture.samples().size()==64,"Longueur de "+label);
        for (int i=0;i<64;i++) {
            var f=capture.samples().get(i);
            require(f.tick==capture.samples().getFirst().tick+i && f.level(1)==(i<8?0:15)
                    && f.level(0)==(i<8+lag?0:15),"Échantillon "+label+" à +"+i+" GT");
        }
    }

    private static Set<Path> files() throws IOException {
        var dir=CONFIG.resolve("redstoneengineering-exports");
        var paths=new HashSet<Path>();
        if (Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)) {
            try (var stream=Files.newDirectoryStream(dir,"RE-*.md")) {
                for (var file:stream) if (Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)) paths.add(file);
            }
        }
        return paths;
    }

    private String export(String label) throws IOException {
        var old=files();
        click(label);
        var created=files();
        created.removeAll(old);
        require(created.size()==1,"Un seul nouveau fichier attendu "+created);
        var file=created.iterator().next();
        LogUtils.getLogger().info("PRJ · {}",file);
        return Files.readString(file);
    }

    private void message(String expected) {
        game.runOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
            try {
                var field=Panel.class.getDeclaredField("message");
                field.setAccessible(true);
                String actual=(String)field.get(p);
                require(actual.contains(expected),"Message attendu "+expected+", obtenu "+actual);
            } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
        });
    }

    private void type(String label,String value) {
        select(label,true);
        var input=game.getInput();
        int length=Objects.requireNonNull(game.computeOnClient(c -> c.gui.screen() instanceof Panel p ? p.children().stream()
                .filter(w -> w instanceof EditBox e && e.isFocused() && e.getMessage().getString().contains(label))
                .mapToInt(w -> Objects.requireNonNull((EditBox)w).getValue().length()).findFirst().orElseThrow() : -1));
        input.pressKey(InputConstants.KEY_END);
        for (int i=0;i<length;i++) input.pressKey(InputConstants.KEY_BACKSPACE);
        input.typeChars(Objects.requireNonNull(value));
        game.waitFor(c -> c.gui.screen() instanceof Panel p && p.children().stream().anyMatch(w ->
                w instanceof EditBox e && e.getMessage().getString().contains(label) && e.getValue().equals(value)),30);
    }

    private void top() {
        for (int i=0;i<10 && Boolean.TRUE.equals(game.computeOnClient(c ->
                c.gui.screen() instanceof Panel p && p.scrollOffset()>0));i++) {
            game.getInput().pressKey(InputConstants.KEY_PAGEUP);
            game.waitTicks(5);
        }
    }

    private void click(String label) { select(label,false); }

    private void select(String label,boolean field) {
        for (int i=0;i<24;i++) {
            game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var child:p.children()) {
                    if (child instanceof AbstractWidget b && (field ? b instanceof EditBox : b instanceof Button)
                            && b.active && p.reachable(b) && b.getMessage().getString().contains(label))
                        return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                }
                return new int[0];
            });
            if (xy!=null && xy.length==2) {
                AutoDustScreenGameTest.moveGuiCursor(game,xy[0],xy[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(6);
                return;
            }
            if (i==0) top();
            else {
                game.getInput().pressKey(i<=6 ? InputConstants.KEY_PAGEDOWN : InputConstants.KEY_TAB);
                game.waitTicks(4);
            }
        }
        game.takeScreenshot("projet-commande-absente");
        throw new AssertionError("Commande projet introuvable "+label);
    }
}
