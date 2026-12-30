package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.lab.Assembler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import org.jspecify.annotations.NonNull;

/** Deux cases dédiées du carnet de test, sans ouverture de monde. */
public final class ProgramDraftJourney implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        game.runOnClient(_ -> {
            String profile="32\nLOAD 0001 r4 s24";
            String pending="# commentaire\n\nLOAD R3 -";
            int first=slot(profile,pending,0);
            int second=slot(Assembler.LDI_16,"LDI R9 23",first);
            Programs.edit(profile,pending);
            if (!Programs.save(first)) throw new AssertionError("brouillon incomplet");
            Programs.edit(Assembler.LDI_16,"LDI R9 23");
            if (!Programs.save(second)) throw new AssertionError("deuxième programme");
            var expected=Programs.compile();
            if (!Programs.load(first) || Programs.image()!=null || Programs.dirty()
                    || !Programs.profile().equals(profile) || !Programs.source().equals(pending))
                throw new AssertionError("mélange des programmes");
            try {
                Programs.compile();
                throw new AssertionError("brouillon incomplet accepté");
            } catch (Assembler.Problem issue) {
                if (issue.line()!=3 || Programs.image()!=null) throw new AssertionError("ligne du brouillon");
            }
            Programs.edit(profile,pending+"1");
            if (!Programs.dirty() || Programs.compile().width()!=32) throw new AssertionError("correction");
            if (!Programs.load(second) || !Programs.compile().equals(expected))
                throw new AssertionError("programme précédent modifié");
        });
    }

    // Réutiliser uniquement nos propres données dans les profils de test persistants.
    private static int slot(String profile,String source,int excluded) {
        int free=0;
        for (int i=1;i<=12;i++) {
            if (i==excluded) continue;
            if (!Programs.occupied(i)) free=i;
            else if (Programs.load(i) && Programs.profile().equals(profile) && Programs.source().equals(source))
                return i;
        }
        if (free==0) throw new AssertionError("Aucune case libre dans le carnet de test");
        return free;
    }
}
