package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.lab.AssemblerScreen;
import fr.guimex.redstoneengineering.client.lab.Programs;
import fr.guimex.redstoneengineering.client.builder.Wrench;
import fr.guimex.redstoneengineering.client.lab.RomJobs;
import fr.guimex.redstoneengineering.client.lab.RomAssistant;
import fr.guimex.redstoneengineering.client.lab.RomWrench;
import fr.guimex.redstoneengineering.client.lab.RomWriteScreen;
import fr.guimex.redstoneengineering.client.lab.RomHistoryScreen;
import fr.guimex.redstoneengineering.builder.RomWriter.Phase;
import fr.guimex.redstoneengineering.core.Permissions;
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

/** CPU-03/04. Lecture et retour vers le brouillon, en mode classique, sur un monde de test isolé. */
public final class MirrorReadJourney implements FabricClientGameTest {
    private static final String PROFILE="4\nPOSER 10 u2\nLIRE 0 u3\nFIN 1101";
    private static final String DRAFT="POSER 0\nLIRE 5\nFIN\nLIRE 7";
    private static final List<String> BEFORE=List.of("1000","0101","1101","0111");
    private static final List<String> PHYSICAL=List.of("1011","0101","1101","1111");
    private static final List<String> SOURCE=List.of("POSER 3","LIRE 5","FIN",".bits 1111");
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        String profile=Programs.profile(), source=Programs.source();
        boolean compiled=Programs.image()!=null;
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            game.waitTicks(10);
            play(game,world.getServer());
        } finally {
            game.runOnClient(_->{
                Programs.edit(profile,source);
                if (compiled) Programs.compile();
            });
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
            test.prepare();
            test.select();
            test.cornerJourney();
            test.incomplete();
            test.read(3,"lecture-rom-ecarts");
            test.overlay();
            test.confirmOnce();
            game.getInput().pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(RomScreen.class);
            test.original();
            test.read(3,"lecture-rom-retour");
            test.confirmOnce();
            test.tap(585,16);
            game.waitForScreen(AssemblerScreen.class);
            game.runOnClient(_ -> {
                if (!PROFILE.equals(Programs.profile()) || !String.join("\n",SOURCE).equals(Programs.source()))
                    throw new AssertionError("Programme lu différent du texte éditable "+Programs.source());
            });
            test.tap(268,41);
            test.words(PHYSICAL);
            game.takeScreenshot("lecture-rom-reassemblee");
            test.tap(580,15);
            game.waitForScreen(RomScreen.class);
            test.read(0,"lecture-rom-conforme");
            game.getInput().pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(RomScreen.class);
            test.tap(590,15);
            game.waitForScreen(AssemblerScreen.class);
            test.words(PHYSICAL);
            game.getInput().pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(Panel.class);
            test.visible("×");
            AutoDustScreenGameTest.assertClosed(game);
            test.unchanged();
            test.wrench();
            test.unchanged();
            LogUtils.getLogger().info("ROM classique · 4 × 4 · 3 écarts puis 0, instruction brute 1111 conservée, {} états inchangés",test.reference.size());
        }

        private void zonePermission() {
            game.getInput().pressKey(InputConstants.KEY_F7);
            game.waitForScreen(Panel.class);
            visible("Réglages");
            visible("Édition de zone");
            visible("<");
            visible("×");
            AutoDustScreenGameTest.assertClosed(game);
        }

        private void wrench() {
            boolean enable=!Permissions.allowed(Permissions.Right.BULK);
            if (enable) zonePermission();
            server.runCommand("item replace entity @a weapon.mainhand with redstoneengineering:multicle");
            game.waitFor(c -> Wrench.equipped(c) && c.mouseHandler.isMouseGrabbed(),50);
            var input=game.getInput();
            input.holdKey(InputConstants.KEY_LSHIFT);
            try {
                game.waitFor(c -> c.hasShiftDown(),20);
                input.scroll(1);
                game.waitFor(_ -> Wrench.romMode(),20);
            } finally { input.releaseKey(InputConstants.KEY_LSHIFT); }
            game.waitFor(c -> !c.hasShiftDown(),20);
            input.pressKey(InputConstants.KEY_K);
            game.waitForScreen(RomAssistant.class);
            input.pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(RomScreen.class);
            input.pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(AssemblerScreen.class);
            input.pressKey(InputConstants.KEY_ESCAPE);
            AutoDustScreenGameTest.assertClosed(game);
            input.pressMouse(InputConstants.MOUSE_BUTTON_MIDDLE);
            game.waitForScreen(AssemblerScreen.class);
            tap(580,15);
            game.waitForScreen(RomScreen.class);
            select();
            input.pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(AssemblerScreen.class);
            input.pressKey(InputConstants.KEY_ESCAPE);
            AutoDustScreenGameTest.assertClosed(game);
            server.runCommand("tp @a 7.5 92 2.5 0 90");
            game.waitFor(c -> c.hitResult instanceof BlockHitResult h && h.getBlockPos().equals(new BlockPos(7,91,2)),50);
            input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            game.waitTicks(6);
            AutoDustScreenGameTest.assertClosed(game);
            unchanged();
            server.runCommand("tp @a 9.5 92 1.5 0 90");
            game.waitFor(c -> c.hitResult instanceof BlockHitResult h && h.getBlockPos().equals(new BlockPos(9,91,1)),50);
            game.waitTicks(6);
            input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            game.waitFor(_ -> RomWrench.caption().equals("@1 b2=1 · LIRE 5"),60);
            game.takeScreenshot("multicle-rom-lecture");
            unchanged();
            input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            game.waitForScreen(AssemblerScreen.class);
            game.takeScreenshot("multicle-rom-instruction");
            enter("LIRE 7\nFIN");
            tap(270,41);
            game.waitForScreen(AssemblerScreen.class);
            game.runOnClient(_ -> {
                if (RomJobs.view().phase()==Phase.PREVIEW) throw new AssertionError("Deux mots acceptés");
            });
            enter("LIRE 7");
            tap(270,41);
            game.waitForScreen(RomWriteScreen.class);
            game.waitFor(_ -> RomJobs.view().phase()==Phase.PREVIEW,100);
            game.waitTicks(4);
            game.runOnClient(_ -> {
                var view=RomJobs.view();
                if (view.changes()!=1 || view.rows().stream().anyMatch(row -> row.address()!=1))
                    throw new AssertionError("Aperçu hors de l’adresse 1 "+view);
            });
            game.takeScreenshot("multicle-rom-apercu");
            unchanged();
            words(PHYSICAL);
            tap(520,41);
            game.waitFor(_ -> RomJobs.view().phase()==Phase.DONE,100);
            server.runOnServer(s -> reference.forEach((pos,state) -> {
                var expected=pos.equals(new BlockPos(10,91,1)) ? reference.get(new BlockPos(9,91,1)) : state;
                if (s.overworld().getBlockState(Objects.requireNonNull(pos))!=expected)
                    throw new AssertionError("Écriture ciblée incorrecte "+pos);
            }));
            game.waitTicks(4);
            tap(315,41);
            game.waitFor(_ -> RomJobs.view().phase()==Phase.RESTORE_PREVIEW,100);
            game.waitTicks(4);
            tap(520,41);
            game.waitFor(_ -> RomJobs.view().phase()==Phase.RESTORED,100);
            game.waitTicks(4);
            tap(432,16);
            game.waitForScreen(RomHistoryScreen.class);
            game.waitFor(_ -> RomJobs.history()!=null,60);
            game.waitTicks(4);
            var opened=Objects.requireNonNull(game.computeOnClient(_ -> RomJobs.history()));
            tap(128,16);
            game.waitFor(_ -> {
                var h=RomJobs.history();
                return h!=null && h.token()!=0 && h.token()!=opened.token()
                        && Objects.equals(opened.operation(),h.operation());
            },100);
            game.waitTicks(4);
            var prior=Objects.requireNonNull(game.computeOnClient(_ -> RomJobs.history()));
            if (!prior.state().equals("restored") || prior.token()==0) throw new AssertionError(prior);
            game.takeScreenshot("rom-historique");
            AutoDustScreenGameTest.setDisplay(game,960,720,3,"en_us");
            game.waitTicks(4);
            tap(273,16);
            game.takeScreenshot("rom-history-small");
            tap(50,222);
            game.runOnClient(_ -> {
                if (!prior.equals(RomJobs.history())) throw new AssertionError("Cancellation changed ROM history");
            });
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            game.waitTicks(4);
            tap(593,16);
            game.takeScreenshot("rom-rangement");
            input.pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(RomWriteScreen.class);
            game.waitTicks(4);
            tap(432,16);
            game.waitForScreen(RomHistoryScreen.class);
            game.waitFor(_ -> {
                var current=RomJobs.history();
                return current!=null && current.token()!=prior.token() && current.slotsLeft()==prior.slotsLeft();
            },60);
            game.waitTicks(4);
            tap(593,16);
            tap(566,342);
            game.waitFor(_ -> {
                var current=RomJobs.history();
                return current!=null && current.slotsLeft()==prior.slotsLeft()+1 && current.token()==0;
            },100);
            game.waitTicks(4);
            game.takeScreenshot("rom-rangee");
            tap(30,16);
            game.waitForScreen(RomWriteScreen.class);
            unchanged();
            words(PHYSICAL);
            game.runOnClient(_ -> {
                if (!PROFILE.equals(Programs.profile()) || !String.join("\n",SOURCE).equals(Programs.source()))
                    throw new AssertionError("Édition ciblée reportée dans le programme complet");
            });
            input.pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(AssemblerScreen.class);
            input.pressKey(InputConstants.KEY_ESCAPE);
            AutoDustScreenGameTest.assertClosed(game);
            tailChoice();
            server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
            game.waitFor(c -> !Wrench.equipped(c),50);
            if (enable) zonePermission();
        }

        private void tailChoice() {
            var input=game.getInput();
            input.pressMouse(InputConstants.MOUSE_BUTTON_MIDDLE);
            game.waitForScreen(AssemblerScreen.class);
            tap(60,41);
            enter(PROFILE+"\nNOP 1111");
            tap(60,41);
            enter("LIRE 5");
            tap(270,41);
            tap(580,15);
            game.waitForScreen(RomScreen.class);
            tap(192,15);
            game.waitForScreen(RomWriteScreen.class);
            for (int count:new int[]{4,16,4}) {
                if (count==16) tap(520,41);
                tap(100,41);
                game.waitFor(_ -> RomJobs.view().phase()==Phase.PREVIEW,100);
                game.waitTicks(4);
                game.runOnClient(_->{
                    var view=RomJobs.view();
                    if(view.total()!=count || view.rows().size()!=count)
                        throw new AssertionError("Longueur de la proposition "+view.total()+" attendue "+count);
                });
                game.takeScreenshot("rom-fin-"+count);
                tap(310,41);
                game.waitTicks(8);
                unchanged();
            }
            input.pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(RomScreen.class);
            input.pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(AssemblerScreen.class);
            tap(60,41);
            enter(PROFILE);
            tap(60,41);
            enter(String.join("\n",SOURCE));
            tap(270,41);
            words(PHYSICAL);
            input.pressKey(InputConstants.KEY_ESCAPE);
            AutoDustScreenGameTest.assertClosed(game);
        }

        private void prepare() {
            server.runCommand("tp @a 9.5 94 1.5 0 90");
            game.waitFor(c -> c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
            server.runCommand("fill 6 90 -4 14 90 6 minecraft:smooth_stone");
            server.runCommand("fill 6 91 -4 14 95 6 minecraft:air");
            server.runCommand("setblock 10 91 -1 minecraft:blue_wool");
            server.runCommand("setblock 7 91 2 minecraft:green_wool");
            for (int row=0;row<4;row++) for (int bit=0;bit<4;bit++) {
                if (PHYSICAL.get(row).charAt(bit)=='1')
                    server.runCommand("setblock "+(8+bit)+" 91 "+row+" minecraft:blue_wool");
            }
            game.waitTicks(16);
            server.runOnServer(s -> {
                for (int x=6;x<=14;x++) for (int y=90;y<=92;y++) for (int z=-2;z<=5;z++) {
                    var pos=new BlockPos(x,y,z);
                    reference.put(pos,s.overworld().getBlockState(pos));
                }
            });
            game.getInput().pressKey(InputConstants.KEY_F7);
            game.waitForScreen(Panel.class);
            visible("Étude");
            visible("Circuit");
            game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
            tap(420,15);
            game.waitForScreen(AssemblerScreen.class);
            for (int x:new int[]{171,226}) {
                tap(103,16);
                tap(x,16);
                tap(x,16);
                game.runOnClient(_->{
                    var image=Programs.image();
                    var expected=x==171?"001100000101":"0011000000000101";
                    if (!"LDI R0 5".equals(Programs.source()) || image==null
                            || !expected.equals(image.words().getFirst().bits()))
                        throw new AssertionError("Exemple LDI incomplet "+Programs.source()+" "+image);
                });
            }
            tap(103,16);
            tap(282,16);
            game.takeScreenshot("confirmer-episode5");
            tap(103,16);
            game.runOnClient(_->{
                var previous=Programs.image();
                if (!"LDI R0 5".equals(Programs.source())
                        || !fr.guimex.redstoneengineering.lab.Assembler.LDI_16.equals(Programs.profile())
                        || previous==null || !"0011000000000101".equals(previous.words().getFirst().bits()))
                    throw new AssertionError("Brouillon remplacé sans accord");
            });
            tap(103,16);
            tap(282,16);
            tap(282,16);
            game.runOnClient(_->{
                var image=Programs.image();
                if (image==null || !image.words().stream().map(w->w.bits()).toList()
                        .equals(List.of("1000000100001000","0010000100010010")))
                    throw new AssertionError("Programme du processeur Episode 5");
            });
            game.takeScreenshot("assembleur-episode5");
            tap(60,41);
            enter(PROFILE);
            tap(60,41);
            enter(DRAFT);
            tap(268,41);
            original();
            tap(580,15);
            game.waitForScreen(RomScreen.class);
        }

        private void cornerJourney() {
            var original=game.computeOnClient(_->RomGuide.grid());
            tap(105,16);
            game.waitForScreen(RomAssistant.class);
            tap(527,39);
            for (int i=0;i<2;i++) {
                int x=8+i*3,z=i*3;
                server.runCommand("tp @a "+(x+.5)+" 92 "+(z+.5)+" 0 90");
                game.waitTicks(9);
                tap(130+i*315,61);
                game.waitFor(c -> c.gui.screen()==null && c.hitResult instanceof BlockHitResult h
                        && h.getBlockPos().equals(new BlockPos(x,91,z)),50);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
                game.waitForScreen(RomAssistant.class);
                game.waitTicks(5);
            }
            tap(130,83);
            tap(130,83);
            game.takeScreenshot("rom-deux-coins");
            tap(320,105);
            tap(529,83);
            game.waitForScreen(RomScreen.class);
            game.runOnClient(_->{
                if (original==null || !original.equals(RomGuide.grid()))
                    throw new AssertionError("Grille des deux coins différente");
            });
            unchanged();
        }

        private void select() {
            aim(0,8,0,false);
            aim(1,9,0,true);
            aim(2,8,1,true);
            aim(3,10,-1,false);
            aim(4,9,-1,true);
            game.runOnClient(_ -> {
                var grid=RomGuide.grid();
                if (grid==null || grid.width()!=4 || grid.capacity()!=4 || grid.layout()!=null)
                    throw new AssertionError("Grille classique attendue "+grid);
            });
            server.runCommand("tp @a 9.5 92 1.5 180 60");
            game.waitTicks(9);
            game.takeScreenshot("lecture-rom-reperes");
            unchanged();
        }

        private void incomplete() {
            server.runCommand("tp @a 22.5 92 1.5 180 60");
            game.waitTicks(8);
            tap(514,16);
            game.waitForScreen(RomReadScreen.class);
            tap(46,41);
            game.waitFor(c -> c.gui.screen() instanceof RomReadScreen view && !view.words().isEmpty(),100);
            tap(518,15);
            tap(518,15);
            tap(585,16);
            tap(585,16);
            game.runOnClient(c -> {
                if (!(c.gui.screen() instanceof RomReadScreen view) || view.words().size()!=4
                        || !view.words().stream().allMatch("????"::equals))
                    throw new AssertionError("Une case hors portée a été importée ou inventée");
            });
            game.takeScreenshot("lecture-hors-portee");
            original();
            server.runCommand("tp @a 9.5 92 1.5 180 60");
            game.waitFor(c -> c.gui.screen() instanceof RomReadScreen view && view.words().equals(PHYSICAL),100);
            checkReading(3);
            game.getInput().pressKey(InputConstants.KEY_ESCAPE);
            game.waitForScreen(RomScreen.class);
            unchanged();
        }

        private void read(int difference,@NonNull String capture) {
            tap(514,16);
            game.waitForScreen(RomReadScreen.class);
            tap(46,41);
            game.waitFor(c -> c.gui.screen() instanceof RomReadScreen view && !view.words().isEmpty(),100);
            checkReading(difference);
            game.waitTicks(4);
            game.takeScreenshot(capture);
            unchanged();
        }

        private void overlay() {
            tap(428,16);
            game.getInput().typeChars("3");
            game.getInput().pressKey(InputConstants.KEY_RETURN);
            game.waitTicks(4);
            game.runOnClient(c -> {
                if (!(c.gui.screen() instanceof RomReadScreen view) || view.address()!=3)
                    throw new AssertionError("Adresse 3 inaccessible");
            });
            AutoDustScreenGameTest.setDisplay(game,960,720,3,"en_us");
            game.waitTicks(6);
            game.takeScreenshot("lecture-compacte-adresse");
            checkReading(3);
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            game.waitTicks(6);
            tap(50,90);
            tap(599,41);
            game.waitTicks(1);
            AutoDustScreenGameTest.assertClosed(game);
            game.takeScreenshot("lecture-rom-dans-le-monde");
            game.getInput().pressKey(InputConstants.KEY_F7);
            game.waitForScreen(RomReadScreen.class);
            checkReading(3);
            original();
            unchanged();
        }

        private void checkReading(int difference) {
            game.runOnClient(c -> {
                if (!(c.gui.screen() instanceof RomReadScreen view)) throw new AssertionError("Lecture fermée");
                if (!PHYSICAL.equals(view.words()) || !SOURCE.equals(view.lines()) || view.differences()!=difference)
                    throw new AssertionError("ROM lue "+view.words()+" / "+view.lines()+" / écarts "+view.differences());
            });
        }

        private void confirmOnce() {
            tap(585,16);
            game.waitForScreen(RomReadScreen.class);
            original();
            unchanged();
        }

        private void original() {
            game.runOnClient(_ -> {
                if (!PROFILE.equals(Programs.profile()) || !DRAFT.equals(Programs.source()))
                    throw new AssertionError("Brouillon initial perdu "+Programs.profile()+" / "+Programs.source());
            });
            words(BEFORE);
        }

        private void words(List<String> expected) {
            game.runOnClient(_ -> {
                var image=Programs.image();
                if (image==null || image.width()!=4 || !image.words().stream().map(word->word.bits()).toList().equals(expected))
                    throw new AssertionError("Assemblage inattendu "+image+" / "+Programs.source());
            });
        }

        private void unchanged() {
            server.runOnServer(s -> reference.forEach((pos,state) -> {
                var actual=s.overworld().getBlockState(Objects.requireNonNull(pos));
                if (actual!=state) throw new AssertionError("Écriture pendant la lecture "+pos+" "+actual);
            }));
        }

        private void aim(int step,int x,int z,boolean air) {
            server.runCommand("tp @a "+(x+.5)+" 92 "+(z+.5)+" 0 90");
            game.waitTicks(8);
            tap(air ? 275 : 60,77+step*20);
            game.waitFor(c -> c.gui.screen()==null && c.hitResult instanceof BlockHitResult hit
                    && hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(new BlockPos(x,air?90:91,z)),50);
            game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            game.waitTicks(8);
            game.runOnClient(c -> {
                var point=RomGuide.point(step);
                if (!(c.gui.screen() instanceof RomScreen) || point==null || !new BlockPos(x,91,z).equals(point))
                    throw new AssertionError("Repère "+step+" "+RomGuide.message()+" "+RomGuide.point(step));
            });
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
