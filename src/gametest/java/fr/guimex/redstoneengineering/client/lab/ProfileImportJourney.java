package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.client.workbench.ImportChecks;
import fr.guimex.redstoneengineering.lab.Assembler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import org.jspecify.annotations.NonNull;

/** Vérifie le transfert sans toucher au presse-papiers du joueur. */
public final class ProfileImportJourney implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        game.runOnClient(mc->{
            var screen=new AssemblerScreen(mc.gui.screen());
            screen.width=640;
            screen.height=360;
            String before=Programs.profile(),code=Programs.source();
            try {
                String first=Assembler.exportProfile(Assembler.LDI_12);
                String second=Assembler.exportProfile(Assembler.LDI_16);
                screen.transferProfile(first);
                screen.transferProfile(first.replace("RE-ASM-1","RE-ASM-9"));
                screen.transferProfile(first);
                screen.transferProfile(second);
                if (!Programs.profile().equals(before)) throw new AssertionError("confirmation réutilisée");
                screen.transferProfile(second);
                if (!Programs.profile().equals(Assembler.LDI_16) || !Programs.source().equals(code))
                    throw new AssertionError("transfert du profil");
            } finally { Programs.edit(before,code); }
            ImportChecks.incompatibleTheme();
        });
    }
}
