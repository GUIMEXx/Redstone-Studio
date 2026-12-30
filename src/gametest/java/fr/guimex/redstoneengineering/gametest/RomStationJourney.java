package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.builder.RomAccess;
import fr.guimex.redstoneengineering.builder.RomGrid;
import fr.guimex.redstoneengineering.builder.RomMemory;
import fr.guimex.redstoneengineering.builder.RomReader;
import fr.guimex.redstoneengineering.builder.RomWriter;
import fr.guimex.redstoneengineering.client.lab.RomAssistant;
import fr.guimex.redstoneengineering.client.lab.RomGuide;
import fr.guimex.redstoneengineering.client.lab.RomScreen;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.lab.Assembler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.NonNull;

/** Limite exacte depuis les yeux du joueur, grille à cheval sur un secteur absent. */
public final class RomStationJourney implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            server.runCommand("tp @a 0.5 121 0.5");
            world.getConnection().waitForChunksRender();
            server.runCommand("fill -1 120 -1 1 120 1 stone");
            server.runCommand("tp @a 0.5 121 0.5");
            game.waitTicks(8);
            var first=new BlockPos(10,122,0);
            var far=first.east(8192);
            var grid=new RomGrid(first,first,far,1,2,false,false);
            var one=Blocks.GLASS.defaultBlockState();
            var zero=Blocks.STONE.defaultBlockState();
            var memory=new RomMemory("Limite",grid,first.south(4),first.south(5),one,zero);
            var access=server.computeOnServer(s->new RomAccess(s,s.getPlayerList().getPlayers().getFirst().getUUID(),
                    Level.OVERWORLD,Permissions.revision()));
            server.runOnServer(s->{
                var level=s.overworld();
                var player=access.authorize(true);
                var old=player.position();
                level.setBlockAndUpdate(first,zero);
                level.setBlockAndUpdate(requireNonNull(memory.onePos()),one);
                level.setBlockAndUpdate(requireNonNull(memory.zeroPos()),zero);
                var reader=new RomReader(access,memory,true);
                double y=122.5-player.getEyeHeight();
                try {
                    player.setPos(-5.5,y,.5);
                    var sample=reader.scan();
                    if (!sample.words().equals(java.util.List.of("0","?"))) throw new AssertionError("Limite 16");
                    player.setPos(-5.51,y,.5);
                    try {
                        reader.scan();
                        throw new AssertionError("Lecture au-delà de 16 blocs");
                    } catch (IllegalArgumentException ex) {
                        if (!"origin".equals(ex.getMessage())) throw ex;
                    }
                } finally { player.setPos(old.x,old.y,old.z); }
                if (level.getChunkSource().getChunkNow(far.getX()>>4,0)!=null) throw new AssertionError("Chargement");
                RomWriter.session(access).prepareConnected(memory,Assembler.assemble("1\nSET 1","SET\nSET"),0,false,()->true);
            });
            game.waitTicks(10);
            server.runOnServer(s->{
                var plan=RomWriter.view(access);
                if (plan.phase()!=RomWriter.Phase.STOPPED || !"unloaded".equals(plan.issue()) || plan.saved()
                        || s.overworld().getBlockState(first)!=zero || s.overworld().getChunkSource().getChunkNow(far.getX()>>4,0)!=null)
                    throw new AssertionError("Refus avant mutation "+plan);
            });
            AutoDustScreenGameTest.setDisplay(game,960,720,3,"fr_fr");
            game.runOnClient(_->{RomGuide.begin(); RomAssistant.open(new RomScreen(null));});
            game.waitForScreen(RomAssistant.class);
            AutoDustScreenGameTest.moveGuiCursor(game,262,39);
            game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
            game.waitTicks(4);
            game.takeScreenshot("rom-assistant-pas-a-pas");
        }
    }
}
