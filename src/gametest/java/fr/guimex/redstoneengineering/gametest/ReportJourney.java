package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.lab.Cpu;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** LAB-04. Saisie et export par l'interface, assertions sur le fichier réellement créé. */
final class ReportJourney {
    private static final String LOOP="IN R2; JMP 0";
    private final ClientGameTestContext game;

    private ReportJourney(ClientGameTestContext game) { this.game=game; }

    static void play(ClientGameTestContext game,TestServerContext server) {
        try {
            new ReportJourney(game).check();
        } catch (IOException error) {
            throw new AssertionError("Relecture des rapports CPU",error);
        }
    }

    private void check() throws IOException {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click("Étude");
        click("CPU");
        click("ROM");
        click("Démo 10 + 5");
        write();
        type("Programme en édition",LOOP);
        click("Essais");
        click("Test CPU");
        run("1","7","24");
        InspectorJourney.checkLabels(game,"Dernier test · Écart","Attendu 7 · obtenu 5 · 15 micro-pas");
        var first=export(Cpu.DEMO,"IN=24 R1 expected=7 observed=5 tick=15 HALT=true pass=false",
                "result=VALUE divergenceTick=15 PC=4 OUT=15","traceRows=15 omitted=0","15 @4 EXECUTE HALT");
        var original=Files.readString(first);
        game.takeScreenshot("rapport-cpu-ecart");
        run("1","5","24");
        export(Cpu.DEMO,"IN=24 R1 expected=5 observed=5 tick=15 HALT=true pass=true",
                "result=OK divergenceTick=- PC=4 OUT=15","traceRows=15 omitted=0","15 @4 EXECUTE HALT");
        click("ROM");
        write();
        click("Essais");
        InspectorJourney.checkLabels(game,"La ROM a changé depuis ce test.");
        run("2","37","37");
        InspectorJourney.checkLabels(game,"Sans HALT","Attendu 37 · obtenu 37 · 3072 micro-pas");
        export(LOOP+"; HALT","IN=37 R2 expected=37 observed=37 tick=3072 HALT=false pass=false",
                "result=NO_HALT divergenceTick=3072 PC=0 OUT=0","traceRows=128 omitted=2944","3072 @1 EXECUTE PC ← 0");
        game.takeScreenshot("rapport-cpu-sans-halt");
        if (!original.equals(Files.readString(first))) throw new AssertionError("Rapport initial écrasé");
        click("ROM");
        click("Démo 10 + 5");
        write();
        click("Essais");
        run("0","15","0");
        InspectorJourney.checkLabels(game,"Dernier test · Conforme","Attendu 15 · obtenu 15");
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(game);
        LogUtils.getLogger().info("LAB-04 · trois fichiers relus, brouillon ignoré, divergence à t15, correction, arrêt absent à t3072");
    }

    private void write() {
        click("Prévisualiser les bits modifiés");
        click("Autoriser l’écriture");
    }

    private void run(String register,String expected,String input) {
        game.getInput().pressKey(InputConstants.KEY_PAGEUP);
        game.waitTicks(5);
        type("Registre cible",register);
        type("Résultat attendu",expected);
        type("Entrée IN ·",input);
        click("Repartir de zéro et tester");
        game.waitTicks(5);
    }

    private static Set<Path> files() throws IOException {
        var dir=FabricLoader.getInstance().getConfigDir().resolve("redstoneengineering-exports");
        var paths=new HashSet<Path>();
        if (Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)) {
            try (var stream=Files.newDirectoryStream(dir,"RE-*.md")) {
                for (var file:stream) if (Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)) paths.add(file);
            }
        }
        return paths;
    }

    private Path export(String source,String summary,String result,String trace,String last) throws IOException {
        var old=files();
        click("Exporter le dernier rapport");
        var created=files();
        created.removeAll(old);
        if (created.size()!=1) throw new AssertionError("Un seul nouveau rapport attendu "+created);
        var path=created.iterator().next();
        var rows=Files.readAllLines(path);
        String image="RE-CPU-1|"+Cpu.ISA+"|"+Cpu.ISA+"|"+source;
        int count=trace.contains("omitted=0") ? 15 : 128;
        if (rows.size()!=10+count || !rows.get(0).equals("# Redstone Studio · CPU")
                || !rows.get(2).equals("```text") || !rows.get(3).equals("RE-CPU-TEST-1 · virtual")
                || !rows.get(4).equals(image) || !rows.get(5).equals(summary)
                || !rows.get(6).equals("ROM=loaded reset=zero breakpoint=off instructionLimit=1024 tickUnit=microstep checkpoint=final")
                || !rows.get(7).equals(result) || !rows.get(8).equals(trace)
                || !rows.get(8+count).equals(last) || !rows.getLast().equals("```"))
            throw new AssertionError("Rapport CPU incomplet "+path+" "+rows);
        for (int i=0;i<count;i++) {
            int tick=(count==15 ? 1 : 2945)+i;
            if (!rows.get(9+i).startsWith(tick+" @")) throw new AssertionError("Trace décalée au tick "+tick);
        }
        LogUtils.getLogger().info("LAB-04 · export {} · {}",path,summary);
        return path;
    }

    private void type(String label,String value) {
        click(label);
        var input=game.getInput();
        int length=Objects.requireNonNull(game.computeOnClient(c -> {
            if (c.gui.screen() instanceof Panel p) {
                for (var child : p.children()) {
                    if (child instanceof EditBox e && e.isFocused() && e.getMessage().getString().contains(label))
                        return e.getValue().length();
                }
            }
            throw new AssertionError("Champ CPU inaccessible "+label);
        }));
        input.pressKey(InputConstants.KEY_END);
        for (int i=0;i<length;i++) input.pressKey(InputConstants.KEY_BACKSPACE);
        input.typeChars(Objects.requireNonNull(value));
        game.waitFor(c -> c.gui.screen() instanceof Panel p && p.children().stream().anyMatch(w ->
                w instanceof EditBox e && e.getMessage().getString().contains(label) && e.getValue().equals(value)),30);
    }

    private void click(String label) {
        for (int i=0;i<8;i++) {
            game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
            int[] xy=game.computeOnClient(c -> {
                if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                for (var child:p.children()) {
                    if (child instanceof AbstractWidget b && (b instanceof Button || b instanceof EditBox)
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
            boolean up=i==0 && Boolean.TRUE.equals(game.computeOnClient(c ->
                    c.gui.screen() instanceof Panel p && p.scrollOffset()>0));
            game.getInput().pressKey(up ? InputConstants.KEY_PAGEUP : InputConstants.KEY_PAGEDOWN);
            game.waitTicks(5);
        }
        game.takeScreenshot("rapport-cpu-commande-absente");
        throw new AssertionError("Commande CPU introuvable "+label);
    }
}
