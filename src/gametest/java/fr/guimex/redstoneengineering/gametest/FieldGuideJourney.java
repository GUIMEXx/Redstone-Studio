package fr.guimex.redstoneengineering.gametest;

import java.util.Objects;
import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.workbench.*;
import fr.guimex.redstoneengineering.client.lab.*;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import org.jspecify.annotations.NonNull;
import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

public final class FieldGuideJourney implements FabricClientGameTest {
    private static void tap(ClientGameTestContext game,int x,int y) {
        AutoDustScreenGameTest.moveGuiCursor(game,x,y);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitTicks(4);
    }
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            var input=game.getInput();
            input.pressKey(InputConstants.KEY_F7);
            game.waitForScreen(Panel.class);game.waitTicks(10);game.takeScreenshot("accueil");
            click(game,"Livre");
            game.waitForScreen(FieldGuide.class);game.waitTicks(5);game.takeScreenshot("livre");
            tap(game,90,65);
            for(char c:"rom".toCharArray()){input.typeChars(Objects.requireNonNull(String.valueOf(c)));game.waitTicks(3);}
            game.runOnClient(client -> {
                var screen = (FieldGuide) Objects.requireNonNull(client.gui.screen());
                long results = screen.children().stream()
                        .filter(child -> child instanceof net.minecraft.client.gui.components.AbstractWidget widget
                                && widget.getMessage().getString().contains("ROM")).count();
                if (results != 3) throw new AssertionError("Recherche ROM : " + results + " fiches au lieu de 3");
            });
            game.takeScreenshot("recherche");
            input.pressKey(InputConstants.KEY_ESCAPE);game.waitForScreen(Panel.class);
            click(game,"Circuit");game.waitTicks(10);game.takeScreenshot("labo");
            tap(game,44,66);game.takeScreenshot("portes");
            tap(game,420,15);game.waitForScreen(AssemblerScreen.class);
            tap(game,580,15);game.waitForScreen(RomScreen.class);game.takeScreenshot("rom");
            tap(game,439,15);game.waitForScreen(FieldGuide.class);game.takeScreenshot("guide-rom");
            input.pressKey(InputConstants.KEY_ESCAPE);game.waitForScreen(RomScreen.class);
            tap(game,531,97);game.takeScreenshot("avance");tap(game,55,178);
            tap(game,380,97);game.waitFor(c->c.gui.screen()==null,30);
            input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);game.waitForScreen(RomAssistant.class);game.waitTicks(5);game.takeScreenshot("annulation");
            game.runOnClient(c->c.gui.setScreen(null));
            world.getServer().runCommand("item replace entity @a weapon.mainhand with redstoneengineering:guide");
            game.waitTicks(8);input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);game.waitForScreen(FieldGuide.class);
            game.waitTicks(4);game.takeScreenshot("objet");
            AutoDustScreenGameTest.setDisplay(game,960,720,3,"fr_fr");
            game.waitTicks(4);game.takeScreenshot("petit");
            for(int i=0;i<16;i++){input.pressKey(InputConstants.KEY_PAGEDOWN);game.waitTicks(1);}
            AutoDustScreenGameTest.setDisplay(game,1280,720,2,"en_us");
            game.waitTicks(4);game.takeScreenshot("english");
        }
    }
}
