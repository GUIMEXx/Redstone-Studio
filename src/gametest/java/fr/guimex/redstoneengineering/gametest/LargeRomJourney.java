package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.builder.RomWriter.Phase;
import fr.guimex.redstoneengineering.builder.RomWriter.View;
import fr.guimex.redstoneengineering.client.lab.AssemblerScreen;
import fr.guimex.redstoneengineering.client.lab.RomGuide;
import fr.guimex.redstoneengineering.client.lab.RomJobs;
import fr.guimex.redstoneengineering.client.lab.RomScreen;
import fr.guimex.redstoneengineering.client.lab.RomWriteScreen;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Un aller par phase avec la caméra sur les coordonnées du HUD, sans commande pour piloter le travail. */
final class LargeRomJourney {
    private static final int X=-38, Z=18, BITS=16, WORDS=32;
    private static final String ONE="minecraft:repeater[facing=north,delay=3]";
    private static final String ZERO="minecraft:repeater[facing=north,delay=1]";
    private final Map<BlockPos,BlockState> original=new HashMap<>();
    private final ClientGameTestContext game;
    private final TestServerContext server;
    private int changes;

    private LargeRomJourney(ClientGameTestContext game,TestServerContext server) {
        this.game=game;
        this.server=server;
    }

    static void run(ClientGameTestContext game,TestServerContext server) {
        new LargeRomJourney(game,server).play();
    }

    // L’opcode 1 est suivi d’un entier de 15 bits. L’oracle ne consulte ni l’assembleur ni RomGrid.
    private static int operand(int address) { return 123+address*991; }
    private static boolean one(int address,int bit) {
        return ((0x8000 | operand(address)) & (1 << (15-bit)))!=0;
    }

    private void terrain() {
        server.runCommand("tp @a -30.5 115 33.5 0 90");
        game.waitTicks(16);
        server.runCommand("fill -53 90 13 -17 90 55 minecraft:smooth_stone");
        server.runCommand("fill -53 91 13 -17 95 55 minecraft:air");
        server.runCommand("fill -38 91 18 -23 91 49 "+ZERO);
        server.runCommand("setblock -38 91 16 "+ONE);
        server.runCommand("setblock -37 91 16 "+ZERO);
        server.runCommand("setblock -39 91 35 minecraft:glass");
        server.runCommand("setblock -22 91 27 minecraft:stone");
        camera(X,Z);
        game.waitTicks(16);
        server.runOnServer(s -> {
            var world=s.overworld();
            for(int x=X-2;x<X+BITS+2;x++) for(int z=Z-2;z<Z+WORDS+2;z++) for(int y=90;y<=92;y++) {
                var p=new BlockPos(x,y,z);
                original.put(p,world.getBlockState(p));
            }
        });
        for(int a=0;a<WORDS;a++) for(int b=0;b<BITS;b++) if (one(a,b)) changes++;
        check(false);
    }

    private void check(boolean written) {
        server.runOnServer(s -> {
            var world=s.overworld();
            var zero=Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING,Direction.NORTH)
                    .setValue(RepeaterBlock.DELAY,1);
            var high=zero.setValue(RepeaterBlock.DELAY,3);
            if (original.get(new BlockPos(X,91,Z-2))!=high || original.get(new BlockPos(X+1,91,Z-2))!=zero)
                throw new AssertionError("Exemples incorrects");
            int checked=0;
            for(var entry:original.entrySet()) {
                var p=entry.getKey();
                int a=p.getZ()-Z,b=p.getX()-X;
                var expected=entry.getValue();
                if (p.getY()==91 && a>=0 && a<WORDS && b>=0 && b<BITS) {
                    if (expected!=zero) throw new AssertionError("État initial "+p);
                    if (written && one(a,b)) expected=high;
                    checked++;
                }
                var actual=world.getBlockState(p);
                if (actual!=expected) throw new AssertionError("ROM 32×16 "+p+" attendu "+expected+" obtenu "+actual);
            }
            if (checked!=512) throw new AssertionError("Nombre de cases "+checked);
        });
    }

    private void camera(int x,int z) {
        server.runCommand("tp @a "+(x+.5)+" 92 "+(z+.5)+" 0 90");
    }

    private void click(int x,int y) {
        AutoDustScreenGameTest.moveGuiCursor(game,x,y);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitTicks(4);
    }

    private void panel(String label) {
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
        int[] point=Objects.requireNonNull(game.computeOnClient(c -> Objects.requireNonNull(c.gui.screen()).children().stream()
                .filter(w -> w instanceof Button b && b.active && b.visible && b.getMessage().getString().contains(label))
                .map(w -> (Button)w).map(b -> new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2})
                .findFirst().orElseThrow(() -> new AssertionError("Commande absente "+label))));
        click(point[0],point[1]);
    }

    private void type(int x,int y,String value) {
        click(x,y);
        var input=game.getInput();
        input.holdKey(InputConstants.KEY_LCONTROL);
        try { input.pressKey(InputConstants.KEY_A); }
        finally { input.releaseKey(InputConstants.KEY_LCONTROL); }
        boolean first=true;
        for(String line:value.split("\n")) {
            if (!first) input.pressKey(InputConstants.KEY_RETURN);
            input.typeChars(Objects.requireNonNull(line));
            first=false;
        }
        game.waitTicks(3);
    }

    private void aim(int index,int x,int z) {
        camera(x,z);
        game.waitTicks(8);
        click(60,77+index*20);
        BlockPos target=new BlockPos(x,91,z);
        if (index==0) game.takeScreenshot("rom512-cible");
        game.waitFor(c -> c.gui.screen()==null && c.hitResult instanceof BlockHitResult hit
                && hit.getType()==HitResult.Type.BLOCK && target.equals(hit.getBlockPos()),60);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        game.waitForScreen(RomScreen.class);
        game.waitTicks(4);
        game.runOnClient(_ -> {
            if (!Objects.equals(target,RomGuide.point(index))) throw new AssertionError("Visée "+index+" "+RomGuide.message());
        });
    }

    private View view() { return game.computeOnClient(_ -> RomJobs.view()); }

    private void expect(Phase phase) {
        for(int i=0;i<30;i++) {
            var current=view();
            if (current.phase()==phase) { game.waitTicks(3); return; }
            if (current.phase()==Phase.STOPPED) break;
            game.waitTicks(2);
        }
        var actual=view();
        throw new AssertionError("Attendu "+phase+" obtenu "+actual.phase()+" "+actual.issue()+" "+actual.next());
    }

    private void configure() {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        panel("Étude");
        panel("Circuit");
        game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50);
        click(420,15);
        game.waitForScreen(AssemblerScreen.class);
        click(60,41);
        type(44,76,"16\nMOT 1 u15");
        click(60,41);
        var source=new StringBuilder();
        for(int a=0;a<WORDS;a++) source.append("MOT ").append(operand(a)).append('\n');
        type(44,76,source.toString());
        click(268,41);
        click(580,15);
        game.waitForScreen(RomScreen.class);
        if (view().phase()==Phase.STOPPED) {
            click(185,15);
            game.waitForScreen(RomWriteScreen.class);
            click(530,41);
            expect(Phase.IDLE);
            click(35,15);
            game.waitForScreen(RomScreen.class);
        }
        type(50,41,"Longue");
        type(350,77,"16");
        type(500,77,"32");
        game.takeScreenshot("rom512-dimensions");
        game.runOnClient(_ -> {
            if (RomGuide.width()!=16 || RomGuide.capacity()!=32 || !RomGuide.name().equals("Longue"))
                throw new AssertionError("Champs ROM "+RomGuide.name()+" "+RomGuide.width()+" × "+RomGuide.capacity());
        });
        aim(0,X,Z);
        aim(1,X+1,Z);
        aim(2,X,Z+1);
        aim(3,X,Z-2);
        aim(4,X+1,Z-2);
        game.takeScreenshot("rom512-reperes");
        click(185,15);
        game.waitForScreen(RomWriteScreen.class);
    }

    private void depart() {
        click(597,15);
        game.waitFor(c -> c.gui.screen()==null,30);
    }

    /** Aucun clic de confirmation pendant les déplacements. Le viseur suit le prochain repère. */
    private void approach(Phase action,Phase end) {
        for(int step=0;step<180;step++) {
            var v=view();
            if (v.phase()==end) {
                game.getInput().pressKey(InputConstants.KEY_F7);
                game.waitForScreen(RomWriteScreen.class);
                expect(end);
                return;
            }
            if (v.phase()!=action && !(action!=Phase.SCAN && v.phase()==Phase.VERIFY))
                throw new AssertionError("Interruption "+v.phase()+" "+v.issue()+" "+v.next()+" après "+v.done());
            var target=v.next();
            if (target!=null) {
                // Debout à côté de la case pour ne pas empêcher sa modification.
                camera(target.getX()+1,target.getZ()+1);
            }
            game.waitTicks(6);
        }
        var state=view();
        throw new AssertionError("ROM bloquée "+state.phase()+" "+state.done()+"/"+state.total()+" "+state.next()+" "+state.issue());
    }

    private void pause() {
        camera(-50,15);
        game.waitTicks(12);
        var idle=view();
        if (idle.phase()!=Phase.WRITE || idle.done()<=0 || idle.done()>=512 || !"range".equals(idle.issue()))
            throw new AssertionError("Pause attendue "+idle.phase()+" "+idle.done()+" "+idle.issue());
        game.takeScreenshot("rom512-attente");
        game.waitTicks(10);
        if (view().phase()!=Phase.WRITE || view().done()!=idle.done())
            throw new AssertionError("Travail poursuivi hors portée");
        server.runOnServer(s -> {
            int count=0;
            for(int a=0;a<WORDS;a++) for(int b=0;b<BITS;b++) {
                var state=s.overworld().getBlockState(new BlockPos(X+b,91,Z+a));
                if (state.getValue(RepeaterBlock.DELAY)==3) {
                    if (!one(a,b)) throw new AssertionError("Écriture parasite pendant la pause");
                    count++;
                }
            }
            if (count==0 || count>=changes) throw new AssertionError("Aucune écriture partielle "+count);
        });
    }

    private void play() {
        terrain();
        configure();
        click(110,41);
        expect(Phase.SCAN);
        depart();
        approach(Phase.SCAN,Phase.PREVIEW);
        var preview=view();
        if (preview.rows().size()!=512 || preview.unused()!=0 || preview.changes()!=changes)
            throw new AssertionError("Aperçu incomplet "+preview.rows().size()+" cases, "+preview.changes()+" modifications");
        for(int i=0;i<512;i++) {
            var row=preview.rows().get(i);
            if (row.address()!=i/16 || row.bit()!=i%16 || !Objects.equals(new BlockPos(X+i%16,91,Z+i/16),row.pos())
                    || one(i/16,i%16)==row.before().equals(row.after()))
                throw new AssertionError("Aperçu erroné "+row);
        }
        check(false);
        game.takeScreenshot("rom512-apercu");
        camera(X+1,Z+1);
        game.waitTicks(8);
        click(530,41);
        expect(Phase.WRITE);
        depart();
        pause();
        approach(Phase.WRITE,Phase.DONE);
        game.waitTicks(15);
        check(true);
        game.takeScreenshot("rom512-programmee");
        click(320,41);
        expect(Phase.RESTORE_PREVIEW);
        if (view().rows().size()!=changes) throw new AssertionError("Restauration incomplète");
        check(true);
        click(530,41);
        expect(Phase.RESTORE);
        depart();
        approach(Phase.RESTORE,Phase.RESTORED);
        game.waitTicks(15);
        check(false);
        game.takeScreenshot("rom512-restauree");
        LogUtils.getLogger().info("ROM 32 × 16 · 512 cases vérifiées, {} modifications, attente hors portée, reprise et restauration globale",changes);
        click(35,15);
        game.waitForScreen(RomScreen.class);
        click(590,15);
        game.waitForScreen(AssemblerScreen.class);
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        game.waitForScreen(Panel.class);
        panel("×");
    }
}
