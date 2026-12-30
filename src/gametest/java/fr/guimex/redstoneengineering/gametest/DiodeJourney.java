package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.HashMap;
import java.util.Map;

/** BLD-04/05. Deux sorties différentes, une source et un témoin hors sélection. */
final class DiodeJourney {
    private final ClientGameTestContext game;
    private final TestServerContext server;
    private final Map<BlockPos,BlockState> initial=new HashMap<>();
    private boolean returnToSurface;

    private DiodeJourney(ClientGameTestContext game,TestServerContext server) {
        this.game=game;
        this.server=server;
    }

    static void play(ClientGameTestContext game,TestServerContext server) {
        var player=new DiodeJourney(game,server);
        int rights=Permissions.selected();
        boolean bulk=Permissions.allowed(Right.BULK);
        try {
            player.setup();
            if (!bulk) player.toggleBulk();
            player.sample();
            player.dye();
            player.rollback();
        } finally {
            player.close();
            if (Permissions.allowed(Right.BULK)!=bulk) player.toggleBulk();
        }
        if (Permissions.selected()!=rights) throw new AssertionError("Droits non restaurés");
        LogUtils.getLogger().info("F7 · pipette 3 RT, deux cibles, teinte laine et béton, témoin et deux annulations vérifiés");
    }

    private void setup() {
        close();
        server.runCommand("tp @a 0.5 95 10.5 180 16");
        game.waitFor(c -> c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
        server.runCommand("fill -4 90 5 5 90 13 minecraft:smooth_stone");
        server.runCommand("fill -4 91 5 5 96 13 minecraft:air");
        server.runCommand("fill -1 91 8 2 91 8 minecraft:white_wool");
        server.runCommand("setblock 1 91 8 minecraft:red_concrete");
        server.runCommand("setblock -1 92 8 minecraft:repeater[facing=east,delay=3]");
        server.runCommand("setblock 0 92 8 minecraft:repeater[facing=north,delay=1]");
        server.runCommand("setblock 1 92 8 minecraft:repeater[facing=south,delay=2]");
        server.runCommand("setblock 2 92 8 minecraft:repeater[facing=west,delay=4]");
        game.waitTicks(12);
        server.runOnServer(s -> {
            var level=s.overworld();
            for (int x=-2;x<=3;x++) for (int y=90;y<=93;y++) for (int z=7;z<=9;z++) {
                var pos=new BlockPos(x,y,z);
                initial.put(pos,level.getBlockState(pos));
            }
            int[] delays={3,1,2,4};
            for (int i=0;i<4;i++) {
                var state=level.getBlockState(new BlockPos(i-1,92,8));
                if (!state.is(Blocks.REPEATER) || state.getValue(RepeaterBlock.DELAY)!=delays[i])
                    throw new AssertionError("Montage de départ incorrect "+state);
            }
        });
    }

    private void verify(boolean delayed,boolean blue) {
        server.runOnServer(s -> {
            for (var entry:initial.entrySet()) {
                var pos=entry.getKey();
                BlockState wanted=entry.getValue();
                if (pos.getZ()==8 && (pos.getX()==0 || pos.getX()==1)) {
                    if (delayed && pos.getY()==92) wanted=wanted.setValue(RepeaterBlock.DELAY,3);
                    if (blue && pos.getY()==91)
                        wanted=(pos.getX()==0 ? Blocks.WOOL.blue() : Blocks.CONCRETE.blue()).defaultBlockState();
                }
                var actual=s.overworld().getBlockState(pos);
                if (actual!=wanted)
                    throw new AssertionError("État inattendu "+pos+" attendu "+wanted+" reçu "+actual);
            }
        });
    }

    private void close() {
        if (Boolean.TRUE.equals(game.computeOnClient(c -> c.gui.screen()!=null))) {
            game.getInput().pressKey(InputConstants.KEY_ESCAPE);
            AutoDustScreenGameTest.assertClosed(game);
        }
        game.waitTicks(4);
    }

    private void home() {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        stable();
    }

    private void stable() { game.waitFor(c -> c.gui.screen() instanceof Panel p && !p.transitioning(),50); }

    private int[] locate(String label,boolean visible) {
        stable();
        return game.computeOnClient(c -> {
            if (!(c.gui.screen() instanceof Panel panel)) throw new AssertionError("Écran fermé");
            return panel.children().stream().filter(w -> w instanceof Button b && b.active
                            && (!visible || panel.reachable(b)) && (b.getMessage().getString().equals(label)
                            || b.getMessage().getString().equals("★  "+label)))
                    .map(w -> (Button)w).map(b -> new int[]{b.getX()+b.getWidth()/2,b.getY()+b.getHeight()/2})
                    .findFirst().orElse(new int[0]);
        });
    }

    private void click(String label) {
        for(int i=0;i<6;i++) {
            int[] point=locate(label,true);
            if (point.length!=0) {
                AutoDustScreenGameTest.moveGuiCursor(game,point[0],point[1]);
                game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
                game.waitTicks(6);
                return;
            }
            game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
            game.waitTicks(5);
        }
        game.takeScreenshot("diodes-commande-absente");
        throw new AssertionError("Bouton hors de vue "+label);
    }

    private void toggleBulk() {
        boolean state=Permissions.allowed(Right.BULK);
        home();
        click("Accès");
        click("Réglages");
        click("Droits");
        click("Édition de zone");
        game.waitFor(_ -> Permissions.allowed(Right.BULK)!=state,40);
        close();
    }

    private void buildAt(int x,int y) {
        close();
        int pitch=y==92 ? 16 : 30;
        server.runCommand("tp @a "+(x+.5)+" 91 10.5 180 "+pitch);
        game.waitFor(c -> {
            var player=c.player;
            return player!=null && Math.abs(player.getX()-x-.5)<.01 && player.onGround();
        },50);
        game.getInput().lookAt(180,pitch);
        game.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && hit.getBlockPos().equals(new BlockPos(x,y,8)),50);
        home();
        click("Bâtir");
        click("Construction");
        stable();
    }

    private void sample() {
        buildAt(-1,92);
        click("Diodes");
        click("Copier le réglage");
        if (locate("Délai · 3 RT",true).length==0) throw new AssertionError("Délai absent après prélèvement");
        game.takeScreenshot("diodes-pipette-3rt");
        buildAt(0,92);
        click("Fixer A");
        buildAt(1,92);
        click("Fixer B");
        click("Diodes");
        click("Régler les délais");
        verify(false,false);
        game.takeScreenshot("diodes-apercu");
        click("Abandonner");
        verify(false,false);
        click("Diodes");
        click("Régler les délais");
        click("Confirmer");
        game.waitTicks(8);
        verify(true,false);
        game.takeScreenshot("diodes-delais");
    }

    private static String colorName(DyeColor dye) {
        return net.minecraft.network.chat.Component.translatable("color.minecraft."+dye.getName()).getString();
    }

    private String currentDye() {
        for (var c:DyeColor.values()) if (locate(colorName(c),true).length!=0) return colorName(c);
        throw new AssertionError("Teinte courante invisible");
    }

    private void dye() {
        buildAt(0,91);
        returnToSurface=locate("Dessus / circuit",false).length!=0;
        if (returnToSurface) click("Dessus / circuit");
        click("Fixer A");
        buildAt(1,91);
        click("Fixer B");
        click("Teinte");
        String color=currentDye();
        for (int i=0;!color.equals(colorName(DyeColor.BLUE)) && i<16;i++) {
            click(color);
            color=currentDye();
        }
        if (!color.equals(colorName(DyeColor.BLUE))) throw new AssertionError("Bleu indisponible");
        click("Recolorer");
        verify(true,false);
        game.takeScreenshot("diodes-apercu-teinte");
        click("Confirmer");
        game.waitTicks(8);
        verify(true,true);
        game.takeScreenshot("diodes-supports-bleus");
    }

    private void rollback() {
        click("Annuler…");
        verify(true,true);
        click("Confirmer");
        game.waitTicks(8);
        verify(true,false);
        click("Annuler…");
        verify(true,false);
        click("Confirmer");
        game.waitTicks(12);
        verify(false,false);
        game.takeScreenshot("diodes-restaurees");
        if (returnToSurface) click("Bloc visé");
        else click("Effacer A et B");
    }
}
