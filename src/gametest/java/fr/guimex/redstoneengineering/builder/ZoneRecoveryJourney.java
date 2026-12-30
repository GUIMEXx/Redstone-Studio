package fr.guimex.redstoneengineering.builder;

import static java.util.Objects.requireNonNull;

import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.NonNull;

import static fr.guimex.redstoneengineering.builder.BuilderServer.*;

public final class ZoneRecoveryJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos A=new BlockPos(0,151,0);
    private static final @NonNull BlockPos B=A.east();

    private static Request request(MinecraftServer s,Tool tool) {
        return new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),Level.OVERWORLD,
                A,tool==Tool.SURVIVAL?A:B,tool,Direction.EAST,1,false,DyeColor.BLUE,1,true);
    }
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }
    private static Result apply(MinecraftServer s,Tool tool) {
        var request=request(s,tool);
        var preview=BuilderServer.run(s,request,0);
        check(preview.token()>0,tool+" "+preview.report());
        return BuilderServer.run(s,request,preview.token());
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(
                v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            server.runCommand("fill -5 150 -3 5 150 6 stone");
            server.runCommand("fill -5 151 -3 5 155 6 air");
            server.runCommand("tp @a 0.5 151 3.5 180 28");
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Permissions.allowed(Permissions.Right.BULK),80);
            server.runOnServer(s->{
                var id=s.getPlayerList().getPlayers().getFirst().getUUID();
                var level=s.overworld();
                var saved=BuilderServer.run(s,request(s,Tool.BACKUP),0);
                check(saved.report().contains("sauvegardée"),saved.report());
                apply(s,Tool.PLANE);
                var undo=request(s,Tool.UNDO);
                check(BuilderServer.run(s,undo,0).token()>0,"undo");
                InterruptedEditJourney.interruptAfterFirst(s,undo);
                var restore=request(s,Tool.RESTORE);
                check(ZoneBackup.open(level,java.util.UUID.randomUUID())==null,"wrong owner");
                var reopened=requireNonNull(ZoneBackup.open(level,id));
                level.setBlockAndUpdate(B.above(),Blocks.AIR.defaultBlockState());
                var plan=reopened.restore(s.getPlayerList().getPlayers().getFirst(),restore);
                check(plan.edits().size()==1 && plan.edits().getFirst().pos().equals(B),plan.error());
                level.setBlockAndUpdate(B,Blocks.GLASS.defaultBlockState());
                check(!reopened.restore(s.getPlayerList().getPlayers().getFirst(),restore).error().isEmpty(),"conflict");
                System.out.println("M12 PERSISTED PREFIX + OWNER + CONFLICT OK");
            });
        }
    }
}
