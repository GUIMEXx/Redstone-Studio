package fr.guimex.redstoneengineering.gametest;

import java.util.Objects;
import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.client.workbench.*;
import fr.guimex.redstoneengineering.client.lab.*;
import fr.guimex.redstoneengineering.client.autodust.AutoDustScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import org.jspecify.annotations.NonNull;
import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

public final class NavigationJourney implements FabricClientGameTest {
    private static boolean creativeRights() {
        for (var right:Right.values()) {
            boolean expected=switch(right) {
                case STUDY, MEASURE, ADVANCED, PLACE, BULK, TIME, LAB -> true;
                default -> false;
            };
            if (Permissions.allowed(right)!=expected) return false;
        }
        return Workbench.labAccess();
    }

    private static void tap(ClientGameTestContext game,int x,int y) {
        AutoDustScreenGameTest.moveGuiCursor(game,x,y);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitTicks(4);
    }

    private static void toggle(ClientGameTestContext game) {
        var before=game.computeOnClient(c->c.gui.screen());
        if (before==null) throw new AssertionError("Page absente");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitFor(c->c.gui.screen()==null,30);
        game.waitTicks(3);
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitFor(c->c.gui.screen()==before,30);
        game.waitTicks(4);
    }

    private static void back(ClientGameTestContext game) {
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        game.waitTicks(5);
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        var input=game.getInput();
        try(var world=game.worldBuilder().adjustSettings(s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            game.waitFor(_->creativeRights(),60);
            world.getServer().runCommand("gamemode survival @a");
            game.waitFor(_->!Permissions.allowed(Right.BULK) && !Permissions.allowed(Right.TIME)
                    && !Workbench.labAccess(),60);
            world.getServer().runCommand("gamemode creative @a");
            game.waitFor(_->creativeRights(),60);
            input.pressKey(InputConstants.KEY_F7);
            game.waitForScreen(Panel.class);
            game.waitTicks(8);
            for (var group: new String[]{"Bâtir","Analyse","Étude","Accès"}) {
                click(game,group);
                toggle(game);
            }
            var home=game.computeOnClient(c->c.gui.screen());
            for (var tool:new String[]{"Guide rapide","Outil actif","Modifier le HUD","Construction",
                    "Routage et bus","Projets","Inspecteur","Instruments","Diagnostic","Académie","Laboratoire","CPU"}) {
                click(game,tool);
                game.waitFor(c->c.gui.screen() instanceof Panel && c.gui.screen()!=home,30);
                toggle(game);
                back(game);
                game.waitFor(c->c.gui.screen()==home,30);
            }
            click(game,"Accès");
            click(game,"Livre");
            game.waitForScreen(FieldGuide.class);
            tap(game,90,65);
            input.typeChars("ro");
            game.waitTicks(4);
            toggle(game);
            input.typeChars("m");
            game.waitTicks(4);
            game.waitFor(c->c.gui.screen() instanceof Panel current && current.children().stream()
                    .anyMatch(x->x instanceof EditBox e && e.getValue().equals("rom")),20);
            back(game);
            game.waitForScreen(Panel.class);
            click(game,"AutoDust");
            game.waitForScreen(AutoDustScreen.class);
            game.waitTicks(8);
            toggle(game);
            back(game);
            game.waitForScreen(Panel.class);
            click(game,"Circuit");
            game.waitTicks(8);
            tap(game,44,66);
            toggle(game);
            game.takeScreenshot("familles");
            tap(game,420,15);
            game.waitForScreen(AssemblerScreen.class);
            toggle(game);
            tap(game,580,15);
            game.waitForScreen(RomScreen.class);
            tap(game,531,97);
            tap(game,90,40);
            input.typeChars("xyz");
            game.waitTicks(3);
            toggle(game);
            game.takeScreenshot("reprise-rom");
            input.holdKey(InputConstants.KEY_LSHIFT);
            try { input.pressKey(InputConstants.KEY_LEFT); }
            finally { input.releaseKey(InputConstants.KEY_LSHIFT); }
            toggle(game);
            input.typeChars("t");
            game.waitTicks(4);
            game.waitFor(c->c.gui.screen() instanceof Panel current && current.children().stream()
                    .anyMatch(x->x instanceof EditBox e && e.getValue().contains("xyt")),20);
            tap(game,100,14);
            game.waitForScreen(RomAssistant.class);
            toggle(game);
            back(game);
            game.waitForScreen(RomScreen.class);
            tap(game,484,15);
            game.waitForScreen(RomReadScreen.class);
            toggle(game);
            back(game);
            game.waitForScreen(RomScreen.class);
            tap(game,178,15);
            game.waitForScreen(RomWriteScreen.class);
            toggle(game);
            tap(game,56,15);
            game.waitFor(c->c.gui.screen()==null,30);
            input.pressKey(InputConstants.KEY_F7);
            game.waitForScreen(RomWriteScreen.class);
            tap(game,40,15);
            game.waitForScreen(Panel.class);
            game.waitTicks(6);
            click(game,"Réglages");
            game.waitTicks(6);
            game.takeScreenshot("droits");
            click(game,"Édition de zone");
            game.waitTicks(6);
            if (Permissions.allowed(Right.BULK)) throw new AssertionError("Retrait non conservé");
            click(game,"Rétablir les droits initiaux");
            game.waitFor(_->creativeRights(),30);
            input.pressKey(InputConstants.KEY_PAGEDOWN);
            game.waitTicks(8);
            int scroll=Objects.requireNonNull(game.computeOnClient(c->((Panel)Objects.requireNonNull(c.gui.screen())).scrollOffset()));
            if (scroll<=0) throw new AssertionError("Pas de défilement");
            toggle(game);
            game.waitFor(c->c.gui.screen() instanceof Panel current && current.scrollOffset()==scroll,25);
            click(game,"×");
            input.pressKey(InputConstants.KEY_F7);
            game.waitForScreen(Panel.class);
            game.takeScreenshot("reglages");
            back(game);
            game.waitFor(c->c.gui.screen() instanceof Panel p && p.getTitle().getString().equals("Atelier"),30);
            AutoDustScreenGameTest.setDisplay(game,960,720,3,"fr_fr");
            click(game,"Circuit");
            toggle(game);
            game.takeScreenshot("compact");
            back(game);
            game.waitForScreen(Panel.class);
            click(game,"Livre");
            game.waitForScreen(FieldGuide.class);
            input.pressKey(InputConstants.KEY_F7);
            game.waitFor(c->c.gui.screen()==null,30);
        }
        try(var world=game.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            input.pressKey(InputConstants.KEY_F7);
            game.waitForScreen(Panel.class);
            back(game);
            game.waitFor(c->c.gui.screen()==null,30);
            input.holdKey(InputConstants.KEY_F7);
            try { game.waitTicks(10); } finally { input.releaseKey(InputConstants.KEY_F7); }
            input.pressKey(InputConstants.KEY_1);
            game.waitForScreen(Panel.class);
        }
    }
}
