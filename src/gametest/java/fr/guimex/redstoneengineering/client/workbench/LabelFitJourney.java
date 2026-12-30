package fr.guimex.redstoneengineering.client.workbench;

import static java.util.Objects.requireNonNull;

import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import org.jspecify.annotations.NonNull;

/** Mesure les libellés modifiés à largeur minimale, sans lancer les outils. */
public final class LabelFitJourney implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(v ->
                v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            for (var language:new String[]{"en_us","fr_fr"}) {
                AutoDustScreenGameTest.setDisplay(game,960,720,3,requireNonNull(language));
                game.runOnClient(mc->{
                    measure(gameScreen(Workbench.Page.BUILD,1),language+" build");
                    measure(gameScreen(Workbench.Page.ROUTE,1),language+" route");
                    measure(gameScreen(Workbench.Page.SCOPE,2),language+" bus");
                    measure(gameScreen(Workbench.Page.DIAG,1),language+" rules");
                    measure(gameScreen(Workbench.Page.SETTINGS,4),language+" keys");
                    measure(gameScreen(Workbench.Page.CPU,3),language+" cpu");
                    FieldGuide.open(null,12);
                    measure(mc.gui.screen(),language+" book");
                });
                game.waitTicks(5);
                game.takeScreenshot("09-manual-"+language);
                game.runOnClient(mc->mc.gui.setScreen(null));
            }
        }
    }

    private static Panel gameScreen(Workbench.Page page,int tab) {
        var p=new Panel(page,tab);
        net.minecraft.client.Minecraft.getInstance().gui.setScreen(p);
        return p;
    }

    private static void measure(net.minecraft.client.gui.screens.Screen screen,String context) {
        try {
            var label=Industrial.Control.class.getDeclaredField("label");
            var style=Industrial.Control.class.getDeclaredField("style");
            label.setAccessible(true);
            style.setAccessible(true);
            int count=0;
            for (var w:screen.children()) if (w instanceof Industrial.Control button
                    && style.get(button)!=Industrial.Style.HOME && button.getWidth()>17) {
                count++;
                String full=button.getMessage().getString();
                if (label.get(button).toString().endsWith("…") && !label.get(button).equals(full)) {
                    System.out.println("UI09 CUT "+context+" / "+full+" / "+label.get(button));
                    var tip=net.minecraft.client.gui.components.AbstractWidget.class.getDeclaredField("tooltip");
                    tip.setAccessible(true);
                    var holder=(net.minecraft.client.gui.components.WidgetTooltipHolder)tip.get(button);
                    if (holder.get()==null) throw new AssertionError(full);
                }
            }
            if (count==0) throw new AssertionError(context);
            System.out.println("UI09 LABELS "+context+" "+count);
        } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }
}
