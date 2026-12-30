package fr.guimex.redstoneengineering.gametest;

import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.lab.LabTools;
import fr.guimex.redstoneengineering.lab.Bench;
import fr.guimex.redstoneengineering.lab.Scenario;
import fr.guimex.redstoneengineering.workbench.Notebook;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.EditBox;

import java.util.Objects;

import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

/** L'essai commence et se termine sur le banc. Aucune saisie injectée dans l'éditeur. */
public final class LabSeriesClientJourney {
    private LabSeriesClientJourney() {}

    public static void run(ClientGameTestContext context) {
        var path=FabricLoader.getInstance().getConfigDir().resolve("re-lab.json");
        boolean occupied=!new Notebook(path).get("series.1","").isEmpty();
        click(context,"Séries");
        click(context,"Exemple XOR");
        click(context,"Enregistrer le scénario");
        if (occupied) click(context,"Confirmer le remplacement");
        var saved=Scenario.read(new Notebook(path).get("series.1",""));
        if (saved.steps().size()!=4 || saved.plan().implementation()!=Bench.Operation.XOR)
            throw new AssertionError("Série XOR incomplète");
        click(context,"Générateur");
        context.waitFor(c -> Objects.requireNonNull(c.gui.screen()).children().stream()
                .anyMatch(w->w instanceof EditBox e && e.getValue().isBlank()),20);
        click(context,"Charger");
        context.waitFor(c -> Objects.requireNonNull(c.gui.screen()).children().stream()
                .anyMatch(w->w instanceof EditBox e && e.getValue().equals(saved.sequence())),20);
        context.takeScreenshot("lab-serie-xor");
        click(context,"Banc");
        click(context,"Montage");
        click(context,"Lancer");
        context.waitFor(_->LabTools.lastReport().filter(r -> r.tested()==4 && r.scenario().steps().equals(saved.steps())
                && r.plan().implementation()==Bench.Operation.OR && r.last().actual()==1
                && r.last().expected()==0 && r.last().tick()==11 && r.diagnostic().equals("VALUE")).isPresent(),20);
        context.takeScreenshot("lab-serie-divergence");
        for (int i=0;i<4;i++) click(context,"Montage");
        click(context,"Rejouer cette étape");
        context.waitFor(_->LabTools.retested().filter(r -> r.passed() && r.a()==1 && r.b()==1 && r.tick()==11)
                .isPresent() && LabTools.lastReport().filter(r->!r.last().passed()).isPresent(),20);
        context.takeScreenshot("lab-serie-retest");
        click(context,"Lancer");
        context.waitFor(_->LabTools.lastReport().filter(r->r.scenario().equals(saved) && r.last().passed()
                && r.tested()==4).isPresent(),20);
        LogUtils.getLogger().info("Série XOR sauvegardée puis rechargée, divergence OU sur 11 au tick 11, retest et relance 4/4");
    }
}
