package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.builder.BuilderTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.NonNull;
import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

public final class OutputSelectionJourney implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            var server=world.getServer();
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
            server.runCommand("fill -2 90 -2 20 90 12 stone");
            server.runCommand("fill -2 91 -2 20 96 12 air");
            server.runCommand("item replace entity @a weapon.mainhand with redstoneengineering:multicle");
            var a=new BlockPos(0,90,0);
            var b=a.east(14);
            WrenchClientGameTest.aim(game,server,a,28);
            game.runOnClient(_->BuilderTools.action("selection",false));
            WrenchClientGameTest.aim(game,server,b,28);
            game.runOnClient(_->{
                BuilderTools.action("selection",true);
                Workbench.wrenchSettings(true,0);
            });
            game.waitForScreen(Panel.class);
            click(game,"+");
            click(game,"Paramètres avancés");
            click(game,"Sorties · 1");
            click(game,"Pointer en jeu");
            for (var point:java.util.List.of(b.south(2),b.south(2),b.south(4))) {
                WrenchClientGameTest.aim(game,server,point,28);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
                game.waitTicks(4);
            }
            game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            game.waitForScreen(Panel.class);
            game.waitTicks(6);
            game.waitFor(mc->mc.gui.screen() instanceof Panel p && p.children().stream().anyMatch(x->x instanceof Button btn
                    && btn.getMessage().getString().equals("Sorties · 3")),40);
            game.takeScreenshot("outputs");
            click(game,"Voir le trajet");
            game.waitTicks(14);
            game.takeScreenshot("split");
            game.waitFor(mc->mc.gui.screen() instanceof Panel p && p.children().stream().anyMatch(x->x instanceof Button btn
                    && btn.getMessage().getString().equals("Construire")),40);
        }
    }
}
