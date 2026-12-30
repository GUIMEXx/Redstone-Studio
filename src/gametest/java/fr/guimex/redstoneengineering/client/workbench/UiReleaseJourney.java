package fr.guimex.redstoneengineering.client.workbench;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.lab.BoardCanvas;
import fr.guimex.redstoneengineering.client.lab.ProfileKeys;
import fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest;
import fr.guimex.redstoneengineering.gametest.InspectorJourney;
import fr.guimex.redstoneengineering.workbench.Course;
import fr.guimex.redstoneengineering.workbench.ProjectArea;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;
import java.util.List;

/** Gestes nouveaux de la 0.9.13. Monde et carnet jetables, presse-papiers en mémoire. */
public final class UiReleaseJourney implements FabricClientGameTest {
    private ClientGameTestContext game;

    @Override public void runTest(@NonNull ClientGameTestContext context) {
        game=context;
        try (var world=game.worldBuilder().adjustSettings(v ->
                v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            AutoDustScreenGameTest.setDisplay(game,960,720,3,"fr_fr");
            area();
            quiz();
            game.runOnClient(mc->mc.gui.setScreen(null));
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"en_us");
            profile();
            board();
            replay();
            confirmations();
            game.runOnClient(mc->mc.gui.setScreen(null));
        }
    }

    private void open(Workbench.Page page,int tab) {
        game.runOnClient(mc->mc.gui.setScreen(new Panel(page,tab)));
        game.waitTicks(7);
    }

    private void press(int x,int y) {
        AutoDustScreenGameTest.moveGuiCursor(game,x,y);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitTicks(6);
    }

    private void click(String name) { click(name,null); }
    private void click(String name,BlockPos pos) {
        for (int i=0;i<14;i++) {
            var xy=game.computeOnClient(mc->{
                var screen=mc.gui.screen();
                for (var item:requireNonNull(screen).children()) if (item instanceof Button b && b.active
                        && b.getMessage().getString().equals(name)) {
                    if (screen instanceof Panel p && !p.reachable(b))
                        return new int[]{b.getY()<45 ? -1 : 1};
                    return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                }
                throw new AssertionError(name+" absent "+screen.children().stream().filter(Button.class::isInstance)
                        .map(v->((Button)requireNonNull(v)).getMessage().getString()).toList());
            });
            if (requireNonNull(xy).length==2) {
                if (pos==null) press(xy[0],xy[1]);
                else {
                    game.runOnClient(mc->{
                        mc.hitResult=new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false);
                        var b=requireNonNull(mc.gui.screen()).children().stream().filter(v->v instanceof Button button
                                && button.getMessage().getString().equals(name)).findFirst().orElseThrow();
                        ((Button)requireNonNull(b)).onPress(new net.minecraft.client.input.KeyEvent(InputConstants.KEY_RETURN,0,0));
                    });
                    game.waitTicks(6);
                }
                return;
            }
            game.getInput().pressKey(xy[0]<0?InputConstants.KEY_PAGEUP:InputConstants.KEY_PAGEDOWN);
            game.waitTicks(5);
        }
        throw new AssertionError("Hors écran "+name);
    }

    private void field(String value) {
        game.runOnClient(mc->((EditBox)requireNonNull(requireNonNull(mc.gui.screen()).children().stream()
                .filter(EditBox.class::isInstance).findFirst().orElseThrow())).setValue(requireNonNull(value)));
    }

    private void area() {
        open(Workbench.Page.PROJECT,0);
        field("A B");
        click("Créer ou ouvrir");
        click("Relevés");
        click("Coin 1",new BlockPos(0,100,0));
        click("Coin 2",new BlockPos(8,100,0));
        InspectorJourney.checkLabels(game,"9×1×1");
        game.runOnClient(mc->{
            try {
                var box=new ProjectArea.Box(AreaPanel.context(),0,100,0,9,1,1);
                var a=ProjectArea.capture(box,(_,_,_)->"Block{minecraft:repeater}[delay=1]");
                var b=ProjectArea.capture(box,(_,_,_)->"Block{minecraft:repeater}[delay=3]");
                if (!Workbench.book.putPair("area.0.a",a.encode(),"area.0.b",b.encode())) throw new AssertionError();
                ((Panel)requireNonNull(mc.gui.screen())).refresh();
            } catch (java.io.IOException ex) { throw new AssertionError(ex); }
        });
        game.waitTicks(5);
        click("Comparer A → B");
        message("les blocs cachés");
        click("Suivante ›");
        InspectorJourney.checkLabels(game,"Page 2 / 2","8, 100, 0","délai (RT) 1 → 3");
        game.getInput().pressKey(InputConstants.KEY_END);
        game.waitTicks(6);
        game.takeScreenshot("09-zone-fr");
        click("‹ Précédente");
        InspectorJourney.checkLabels(game,"Page 1 / 2");
        System.out.println("UI09 AREA OK");
    }

    private void quiz() {
        game.runOnClient(mc->{
            var l=new Course.Lesson("Durée","Signal","Levier","Délai","Trois RT en GT ?","Double","6",
                    new Course.Rules(false,List.of("six")));
            if (!Workbench.book.put("course",new Course(2,List.<Course.Lesson>of(l)).encode())) throw new AssertionError();
            var p=new Panel(Workbench.Page.STUDY,0);
            mc.gui.setScreen(p);
            Academy.select(p,16);
        });
        game.waitTicks(7);
        click("Quiz");
        field("six");
        click("Vérifier");
        message("Bonne réponse ! Progression enregistrée");
        game.takeScreenshot("09-quiz-fr");
        System.out.println("UI09 QUIZ OK");
    }

    private void profile() {
        game.runOnClient(ProfileKeys::open);
        game.waitTicks(5);
        click("Profile");
        game.takeScreenshot("09-profile-en");
        game.runOnClient(ProfileKeys::transfer);
        System.out.println("UI09 PROFILE OK");
    }

    private void board() {
        open(Workbench.Page.SIM,0);
        var bounds=game.computeOnClient(mc->{
            var b=(BoardCanvas)requireNonNull(mc.gui.screen()).children().stream().filter(BoardCanvas.class::isInstance).findFirst().orElseThrow();
            return new int[]{requireNonNull(b).getX(),b.getY(),b.getWidth()};
        });
        int x=requireNonNull(bounds)[0], y=bounds[1];
        press(x+bounds[2]-16,y+7);
        press(x+30,y+70);
        press(x+15,y+7);
        press(x+30,y+90);
        message("Circuit paused");
        game.runOnClient(mc->{
            try {
                var state=BoardCanvas.class.getDeclaredField("playing");
                state.setAccessible(true);
                var board=requireNonNull(mc.gui.screen()).children().stream().filter(BoardCanvas.class::isInstance).findFirst().orElseThrow();
                if (state.getBoolean(board)) throw new AssertionError("lecture active");
            } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
        });
        game.takeScreenshot("09-paused-en");
        System.out.println("UI09 BOARD OK");
    }

    private void confirmations() {
        open(Workbench.Page.CPU,1);
        field("LOAD R2 255; ADD R2 R2; MOV R0 R2; HALT");
        click("Preview changed bits");
        click("Approve write");
        message("Program written and verified in simulated ROM.");
        click("Run");
        click("Pause, input and working memory (RAM)");
        game.runOnClient(mc->requireNonNull(mc.gui.screen()).children().stream().filter(EditBox.class::isInstance)
                .map(v->(EditBox)requireNonNull(v)).filter(b->b.getMessage().getString().startsWith("Value to write"))
                .findFirst().orElseThrow().setValue("7"));
        click("Preview RAM");
        click("Write to RAM");
        message("Value written and verified in simulated RAM.");
        System.out.println("UI09 CONFIRMATIONS OK");
    }

    private void replay() {
        open(Workbench.Page.CPU,2);
        click("Reset and test");
        click("Replay on a copy");
        message("Same result and steps");
        game.takeScreenshot("09-replay-en");
        System.out.println("UI09 REPLAY OK");
    }

    private void message(String expected) {
        game.runOnClient(mc->{
            try {
                var f=Panel.class.getDeclaredField("message");
                f.setAccessible(true);
                if (!f.get(mc.gui.screen()).toString().contains(expected)) throw new AssertionError(f.get(mc.gui.screen()));
            } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
        });
    }
}
