package fr.guimex.redstoneengineering.client.workbench;

import static java.util.Objects.requireNonNull;

import fr.guimex.redstoneengineering.client.lab.RomAssistant;
import fr.guimex.redstoneengineering.client.lab.RomGuide;
import fr.guimex.redstoneengineering.client.lab.RomScreen;
import fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest;
import fr.guimex.redstoneengineering.gametest.InspectorJourney;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import org.jspecify.annotations.NonNull;

/** Contrôle uniquement les nouvelles fiches, consignes et titres. */
public final class CopyLayoutJourney implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(v ->
                v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            for (var language:new String[]{"en_us","fr_fr"}) {
                boolean fr=language.equals("fr_fr");
                AutoDustScreenGameTest.setDisplay(game,960,720,3,language);
                game.runOnClient(_->{
                    RomGuide.begin();
                    RomAssistant.open(new RomScreen(null));
                });
                game.waitForScreen(RomAssistant.class);
                capture(game,"rom-"+language);
                game.runOnClient(mc->{
                    var panel=new Panel(Workbench.Page.STUDY,0);
                    mc.gui.setScreen(panel);
                    panel.applyStyle(fr?"RE1-L-150-00575F":"RE1-D-125-FFBA64");
                    Academy.select(panel,2);
                });
                capture(game,"bus-"+language);
                InspectorJourney.checkLabels(game,fr?"Un bus est un groupe de fils":"A bus is a group of wires");
                game.runOnClient(mc->mc.gui.setScreen(null));
            }
            AutoDustScreenGameTest.setDisplay(game,1920,1080,4,"fr_fr");
            game.runOnClient(_->FieldGuide.open(null,0));
            capture(game,"guide-fr");
            game.runOnClient(mc->mc.gui.setScreen(null));
        }
    }

    private void capture(ClientGameTestContext game,String name) {
        game.waitTicks(8);
        game.runOnClient(mc->{
            for (var item:requireNonNull(mc.gui.screen()).children()) if (item instanceof Button b && b.visible) {
                if (b.getX()<0 || b.getRight()>requireNonNull(mc.gui.screen()).width || b.getY()<0 || b.getBottom()>requireNonNull(mc.gui.screen()).height)
                    throw new AssertionError(name+" "+b.getMessage().getString());
                int need=mc.font.width(b.getMessage())+6;
                if (need>b.getWidth()) System.out.println("UI09 WIDTH "+name+" "+need+"/"+b.getWidth()+" "+b.getMessage().getString());
            }
        });
        game.takeScreenshot("09-"+name);
    }
}
