package fr.guimex.redstoneengineering.gametest;

import fr.guimex.redstoneengineering.client.lab.LabTools;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

/** Depuis Suivi après la démo, teste la RAM et la restauration sans modifier le monde. */
public final class CpuClientJourney {
    private CpuClientJourney() {}

    private static void set(ClientGameTestContext context, int index, @NonNull String text) {
        WorkbenchGameTest.type(context,index,text);
    }

    private static void check(ClientGameTestContext context, int index, int expected) {
        context.runOnClient(_ -> {
            int value=LabTools.register(index);
            if (value!=expected) throw new AssertionError("R"+index+" = "+value+" au lieu de "+expected);
        });
    }

    public static void run(ClientGameTestContext context) {
        check(context,0,15);
        click(context,"ROM");
        set(context,0,"JMP 32");
        click(context,"Prévisualiser les bits modifiés");
        context.runOnClient(c -> {
            for (var entry : Objects.requireNonNull(c.gui.screen()).children())
                if (entry instanceof Button b && b.getMessage().getString().equals("Autoriser l’écriture"))
                    throw new AssertionError("Adresse ROM 32 acceptée");
        });
        check(context,0,15);
        set(context,0,"LOAD R2 255; ADD R2 R2; MOV R0 R2; HALT");
        click(context,"Prévisualiser les bits modifiés");
        check(context,0,15);
        context.takeScreenshot("cpu-apercu-rom");
        click(context,"Autoriser l’écriture");
        check(context,0,0);
        click(context,"Suivi");
        click(context,"Pause, entrée et mémoire de travail (RAM)");
        set(context,0,"1");
        set(context,2,"255");
        set(context,3,"7");
        click(context,"Aperçu RAM");
        click(context,"Écrire en RAM");
        click(context,"Exécuter");
        check(context,2,7);
        check(context,0,0);
        context.waitFor(_ -> LabTools.status().contains("PC 1"),20);
        context.takeScreenshot("cpu-arret-apres-lecture");
        click(context,"Micro-pas");
        check(context,2,7);
        click(context,"Micro-pas");
        check(context,2,7);
        click(context,"Micro-pas");
        check(context,2,14);
        set(context,0,"-1");
        click(context,"Exécuter");
        check(context,0,14);
        click(context,"Pause, entrée et mémoire de travail (RAM)");
        click(context,"ROM");
        click(context,"Sauvegardes");
        click(context,"Aperçu 1");
        check(context,0,14);
        click(context,"Autoriser l’écriture");
        check(context,0,0);
        click(context,"Suivi");
        click(context,"Exécuter");
        check(context,0,15);
        context.takeScreenshot("cpu-restauration-15");
        click(context,"Outils");
        click(context,"Fichiers");
        set(context,0,"joueur");
        click(context,"Créer une copie");
        var file = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("re-cpu-joueur.txt");
        if (!java.nio.file.Files.isRegularFile(file)) throw new AssertionError("Copie du programme absente");
        click(context,"Ouvrir");
        click(context,"Outils");
        click(context,"Microcode");
        set(context,2,"JMP 31");
        click(context,"Encoder puis décoder");
        context.waitTicks(7);
        context.takeScreenshot("cpu-encodage");
        set(context,2,"JMP 32");
        click(context,"Encoder puis décoder");
        context.takeScreenshot("cpu-hors-limites");
        set(context,2,"JMP 0");
        click(context,"Encoder puis décoder");
        context.waitTicks(7);
        context.takeScreenshot("cpu-reprise");
        check(context,0,15);
    }
}
