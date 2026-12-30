package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.builder.RomWriter.Phase;
import fr.guimex.redstoneengineering.client.lab.RomJobs;
import fr.guimex.redstoneengineering.client.lab.RomWriteScreen;
import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import fr.guimex.redstoneengineering.client.lab.AssemblerScreen;
import fr.guimex.redstoneengineering.client.lab.Programs;
import fr.guimex.redstoneengineering.client.lab.RomGuide;
import fr.guimex.redstoneengineering.client.lab.RomReadScreen;
import fr.guimex.redstoneengineering.client.lab.RomScreen;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import org.jspecify.annotations.NonNull;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Parcours joueur de deux adresses partageant une seule sortie. Seuls le terrain et la caméra sont préparés. */
public final class MirrorPlayerJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos EAST=new BlockPos(1,91,0),WEST=new BlockPos(-1,91,0);
    private static final String PROFILE="1\nSET 1\nCLR 0",DRAFT="SET\nSET";

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            game.waitTicks(10);
            play(game,world.getServer());
        }
    }

    static void play(ClientGameTestContext game,TestServerContext server) { Run.play(game,server); }

    private static final class Run {
        private final Map<BlockPos,BlockState> reference=new LinkedHashMap<>();
        private final ClientGameTestContext game;
        private final TestServerContext server;

        private Run(ClientGameTestContext game,TestServerContext server) {
            this.game=game;
            this.server=server;
        }

        static void play(ClientGameTestContext game,TestServerContext server) {
            var test=new Run(game,server);
            boolean granted=Permissions.allowed(Permissions.Right.BULK);
            test.prepare();
            test.select();
            test.read(false,true);
            test.write();
            test.read(false,false);
            test.tap(590,15);
            game.waitForScreen(AssemblerScreen.class);
            game.getInput().pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(Panel.class);
            test.visible("×");
            AutoDustScreenGameTest.assertClosed(game);
            if (!granted) {
                game.getInput().pressKey(InputConstants.KEY_F7);
                game.waitForScreen(Panel.class);
                test.changeRights();
                if (Permissions.allowed(Permissions.Right.BULK)) throw new AssertionError("Droit temporaire conservé");
                test.visible("×");
                AutoDustScreenGameTest.assertClosed(game);
            }
            test.check(false);
        }

        private void changeRights() {
            visible("Réglages");
            visible("Édition de zone");
            visible("<");
        }

        private void prepare() {
            server.runCommand("tp @a 0.5 91 3.5 180 40");
            game.waitTicks(10);
            server.runCommand("fill -5 90 -4 5 90 6 smooth_stone");
            server.runCommand("fill -5 91 -4 5 95 6 air");
            server.runCommand("tp @a 0.5 91 3.5 180 40");
            server.runCommand("setblock 2 91 2 repeater[facing=east,delay=3]");
            server.runCommand("setblock -2 91 2 purple_wool");
            server.runCommand("setblock 1 91 0 purple_wool");
            server.runCommand("setblock -1 91 0 purple_wool");
            server.runCommand("setblock 1 93 0 purple_wool");
            server.runCommand("setblock 0 91 -1 repeater[facing=south]");
            server.runCommand("fill -2 91 -1 -2 91 0 redstone_wire");
            server.runCommand("fill 2 91 -1 2 91 0 redstone_wire");
            server.runCommand("setblock 0 91 0 redstone_wire[north=side,south=side]");
            game.waitTicks(12);
            server.runOnServer(s -> {
                for (int x=-3;x<=3;x++) for (int y=90;y<=94;y++) for (int z=-2;z<=3;z++) {
                    var p=new BlockPos(x,y,z);
                    reference.put(p,s.overworld().getBlockState(p));
                }
            });
            game.getInput().pressKey(InputConstants.KEY_F7);
            game.waitForScreen(Panel.class);
            if (!Permissions.allowed(Permissions.Right.BULK)) changeRights();
            if (!Permissions.allowed(Permissions.Right.BULK)) throw new AssertionError("Édition de zone refusée");
            visible("Étude");
            visible("Circuit");
            game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
            tap(420,15);
            game.waitForScreen(AssemblerScreen.class);
            tap(60,41);
            enter(PROFILE);
            tap(60,41);
            enter(DRAFT);
            tap(268,41);
            game.runOnClient(_ -> {
                var image=Programs.image();
                if (image==null || image.width()!=1 || !image.words().stream().map(w -> w.bits()).toList().equals(List.of("1","1")))
                    throw new AssertionError("Assemblage inattendu "+image+" / "+Programs.source());
            });
            tap(580,15);
            game.waitForScreen(RomScreen.class);
        }

        private void select() {
            // Le repère du bit suivant est deux blocs au-dessus du départ. Le viser de biais évite de le heurter.
            aim(0,EAST,"1.5 91 1.5 180 47",false);
            aim(1,EAST.above(2),"1.5 94 0.5 0 90",false);
            aim(2,EAST.south(2),"1.5 92 2.5 0 90",true);
            aim(3,new BlockPos(2,91,2),"2.5 92 2.5 0 90",false);
            aim(4,new BlockPos(-2,91,2),"-1.5 92 2.5 0 90",false);
            server.runCommand("tp @a 0.5 91 3.5 180 24");
            game.waitTicks(10);
        }

        private void aim(int step,@NonNull BlockPos pos,String camera,boolean air) {
            server.runCommand("tp @a "+camera);
            game.waitTicks(8);
            tap(air ? 275 : 60,77+step*20);
            game.waitFor(c -> c.gui.screen()==null && c.hitResult instanceof BlockHitResult hit
                    && hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(air?pos.below():pos),50);
            game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            game.waitTicks(8);
            game.runOnClient(c -> {
                if (!(c.gui.screen() instanceof RomScreen) || !Objects.equals(pos,RomGuide.point(step)))
                    throw new AssertionError("Repère "+step+" "+RomGuide.message()+" "+RomGuide.point(step));
            });
        }

        private void read(boolean written,boolean configure) {
            tap(514,16);
            game.waitForScreen(RomReadScreen.class);
            if (configure) {
                tap(240,41);
                tap(485,94);
                game.takeScreenshot("miroir-modele");
            }
            game.runOnClient(_ -> {
                var g=RomGuide.grid();
                if (g==null || !g.mirror() || g.capacity()!=2 || g.width()!=1 || !g.at(0,0).equals(EAST)
                        || !g.at(1,0).equals(WEST) || !g.output(0,0).equals(new BlockPos(0,91,0))
                        || !g.output(1,0).equals(g.output(0,0))) throw new AssertionError("Miroir ouest attendu "+g);
            });
            tap(46,41);
            game.waitFor(c -> c.gui.screen() instanceof RomReadScreen view && !view.words().isEmpty(),100);
            checkReading(written);
            if (configure || written) {
                game.takeScreenshot(written?"miroir-lecture-11":"miroir-lecture-00");
                tap(599,41);
                game.waitTicks(2);
                AutoDustScreenGameTest.assertClosed(game);
                game.takeScreenshot(written?"miroir-apres":"miroir-avant");
                game.getInput().pressKey(InputConstants.KEY_F7);
                game.waitForScreen(RomReadScreen.class);
                checkReading(written);
            }
            game.getInput().pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(RomScreen.class);
            check(written);
        }

        private void checkReading(boolean written) {
            game.runOnClient(c -> {
                if (!(c.gui.screen() instanceof RomReadScreen view)) throw new AssertionError("Lecture fermée");
                var bits=written?"1":"0";
                var code=written?"SET":"CLR";
                if (!List.of(bits,bits).equals(view.words()) || !List.of(code,code).equals(view.lines())
                        || view.differences()!=(written?0:2))
                    throw new AssertionError("Miroir "+view.words()+" / "+view.lines()+" / "+view.differences());
            });
        }

        private void write() {
            tap(185,15);
            game.waitForScreen(RomWriteScreen.class);
            tap(110,41);
            phase(Phase.PREVIEW);
            check(false);
            game.takeScreenshot("miroir-apercu");
            tap(530,41);
            phase(Phase.DONE);
            game.waitTicks(12);
            check(true);
            tap(35,15);
            game.waitForScreen(RomScreen.class);
            read(true,false);
            tap(185,15);
            game.waitForScreen(RomWriteScreen.class);
            tap(320,41);
            phase(Phase.RESTORE_PREVIEW);
            check(true);
            game.takeScreenshot("miroir-annulation");
            tap(530,41);
            phase(Phase.RESTORED);
            game.waitTicks(12);
            check(false);
            tap(35,15);
            game.waitForScreen(RomScreen.class);
        }

        private void phase(Phase expected) {
            game.waitFor(_ -> RomJobs.view().phase()==expected || RomJobs.view().phase()==Phase.STOPPED,100);
            game.waitTicks(4);
            game.runOnClient(_ -> {
                var view=RomJobs.view();
                if (view.phase()!=expected || (expected==Phase.PREVIEW || expected==Phase.RESTORE_PREVIEW) && view.changes()!=2)
                    throw new AssertionError("Miroir "+expected+" attendu, reçu "+view);
            });
        }

        private void check(boolean written) {
            server.runOnServer(s -> reference.forEach((p,state) -> {
                var actual=s.overworld().getBlockState(Objects.requireNonNull(p));
                if (EAST.equals(p) || WEST.equals(p)) {
                    var expected=written ? Blocks.REPEATER.defaultBlockState()
                            .setValue(RepeaterBlock.FACING,EAST.equals(p)?Direction.EAST:Direction.WEST)
                            .setValue(RepeaterBlock.DELAY,3) : Blocks.WOOL.pick(DyeColor.PURPLE).defaultBlockState();
                    if (actual!=expected) throw new AssertionError("Entrée "+p+" attendue "+expected+" obtenue "+actual);
                } else if (written && Objects.requireNonNull(state).is(Blocks.REDSTONE_WIRE)) {
                    // Les bras de la poudre se raccordent selon les mises à jour vanilla.
                    if (!actual.is(Blocks.REDSTONE_WIRE) || actual.getValue(BlockStateProperties.POWER)!=0)
                        throw new AssertionError("Poudre "+p+" "+actual);
                } else if (state!=actual) throw new AssertionError("Témoin "+p+" attendu "+state+" obtenu "+actual);
            }));
        }

        private void enter(String text) {
            tap(45,76);
            var input=game.getInput();
            input.holdKey(InputConstants.KEY_LCONTROL);
            try { input.pressKey(InputConstants.KEY_A); }
            finally { input.releaseKey(InputConstants.KEY_LCONTROL); }
            boolean first=true;
            for (String line:text.split("\n",-1)) {
                if (!first) input.pressKey(InputConstants.KEY_RETURN);
                input.typeChars(Objects.requireNonNull(line));
                first=false;
            }
            game.waitTicks(3);
        }

        private void visible(String label) {
            game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
            for (int page=0;page<8;page++) {
                int[] xy=game.computeOnClient(c -> {
                    if (!(c.gui.screen() instanceof Panel p)) throw new AssertionError("F7 fermé");
                    for (var widget:p.children()) if (widget instanceof Button b && b.active && p.reachable(b)
                            && b.getMessage().getString().contains(label))
                        return new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2};
                    return new int[0];
                });
                if (xy!=null && xy.length==2) { tap(xy[0],xy[1]); return; }
                game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
                game.waitTicks(4);
            }
            throw new AssertionError("Commande inaccessible "+label);
        }

        private void tap(int x,int y) {
            AutoDustScreenGameTest.moveGuiCursor(game,x,y);
            game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            game.waitTicks(5);
        }
    }
}
