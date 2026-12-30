package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

import static fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest.*;

public final class PlayerQualificationGameTest implements FabricClientGameTest {
    private static final String PANEL="screen.redstoneengineering.autodust.";

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            setDisplay(game,1920,1080,3,"fr_fr");
            game.waitTicks(10);
            KeyOptionsJourney.play(game);
            playLine(game,world.getServer());
        }
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            setDisplay(game,1920,1080,3,"fr_fr");
            game.waitTicks(10);
            LoadJourney.play(game,world.getServer());
        }
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            IdleJourney.play(game,world.getServer());
        }
    }

    private static void playLine(ClientGameTestContext game,TestServerContext server) {
        server.runCommand("fill -2 90 -2 10 90 5 minecraft:smooth_stone");
        server.runCommand("fill -2 91 2 10 91 3 minecraft:smooth_stone");
        server.runCommand("tp @a 0.5 92 2.5 180 53");
        server.runCommand("item replace entity @a weapon.mainhand with minecraft:blue_wool");
        game.waitTicks(10);
        new BeginnerJourney(game).quickAndPin();
        click(game,PANEL+"reset");
        game.waitTicks(4);
        click(game,"color.minecraft.red");
        game.waitTicks(4);
        click(game,PANEL+"switch_off");
        game.waitTicks(4);
        moveGuiCursor(game,3,3);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        game.waitTicks(4);
        game.takeScreenshot("joueur-filtre");
        click(game,PANEL+"done");
        assertClosed(game);
        server.runOnServer(s -> {
            if (!s.overworld().getBlockState(new BlockPos(0,91,0)).isAir())
                throw new AssertionError("Clic hors du panneau transmis au monde");
        });
        for(int x=0;x<8;x++) {
            var floor=new BlockPos(x,90,0);
            server.runCommand("tp @a "+(x+.5)+" 92 2.5 180 53");
            game.waitFor(c -> c.hitResult instanceof BlockHitResult h && h.getType()==HitResult.Type.BLOCK
                    && h.getBlockPos().equals(floor),60);
            game.waitTicks(6);
            if (x==0) game.takeScreenshot("joueur-avant-pose");
            game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
            game.waitTicks(4);
            server.runOnServer(s -> LogUtils.getLogger().info("Clic {} · {} · {}", floor,
                    s.overworld().getBlockState(floor.above()),s.overworld().getBlockState(floor.above(2))));
            server.waitFor(s->s.overworld().getBlockState(floor.above(2)).is(Blocks.REDSTONE_WIRE),40);
            game.waitTicks(5);
        }
        game.getInput().pressKey(InputConstants.KEY_F9);
        server.runCommand("setblock -1 92 0 minecraft:redstone_block");
        checkLine(game,server,true);
        server.runCommand("setblock -1 92 0 minecraft:air");
        checkLine(game,server,false);
        server.runCommand("tp @a 3.5 92 3.5 180 19");
        game.waitTicks(6);
        game.runOnClient(c->c.gui.hud.getChat().clearMessages(false));
        game.takeScreenshot("joueur-ligne-huit-clics");
        LogUtils.getLogger().info("Huit clics droits · huit poudres, niveaux 15 à 8 puis zéro");
        // Isoler la fermeture de F8 des mouvements de caméra et du délai entre deux poses.
        server.runCommand("tp @a 10.5 92 2.5 180 53");
        var target=new BlockPos(10,90,0);
        game.waitFor(c -> c.hitResult instanceof BlockHitResult h && h.getType()==HitResult.Type.BLOCK
                && h.getBlockPos().equals(target),60);
        game.waitTicks(6);
        game.getInput().pressKey(InputConstants.KEY_F8);
        game.waitForScreen(fr.guimex.redstoneengineering.client.autodust.AutoDustScreen.class);
        game.waitTicks(6);
        click(game,PANEL+"switch_off");
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        assertClosed(game);
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        server.waitFor(s -> s.overworld().getBlockState(target.above(2)).is(Blocks.REDSTONE_WIRE),40);
        server.runOnServer(s -> {
            if (!s.overworld().getBlockState(target.above()).is(Blocks.WOOL.blue())
                    || !s.overworld().getBlockState(target.above(3)).isAir())
                throw new AssertionError("Clic après Échap · nombre de blocs incorrect");
        });
        game.takeScreenshot("joueur-echap-premier-clic");
        game.getInput().pressKey(InputConstants.KEY_F9);
        LogUtils.getLogger().info("AD-02 · pose au premier clic après Échap, visée stabilisée avant F8");

    }

    private static void checkLine(ClientGameTestContext game,TestServerContext server,boolean powered) {
        game.waitTicks(8);
        server.runOnServer(s -> {
            var level=s.overworld();
            for(int x=0;x<8;x++) {
                var base=new BlockPos(x,91,0);
                var state=level.getBlockState(base.above());
                if (!level.getBlockState(base).is(Blocks.WOOL.blue()) || !state.is(Blocks.REDSTONE_WIRE)
                        || state.getValue(RedstoneWireBlock.POWER)!=(powered ? 15-x : 0))
                    throw new AssertionError("Ligne à "+x+" · "+state);
            }
        });
    }
}
