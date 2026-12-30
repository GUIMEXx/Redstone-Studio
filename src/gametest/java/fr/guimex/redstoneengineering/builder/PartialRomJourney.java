package fr.guimex.redstoneengineering.builder;

import static java.util.Objects.requireNonNull;

import fr.guimex.redstoneengineering.builder.RomWriter.Phase;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.lab.Assembler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.NonNull;


/** Test technique du serveur intégré, sur une écriture interrompue dans un monde jetable. */
public final class PartialRomJourney implements FabricClientGameTest {

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            int initial=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                play(game,world.getServer());
            } finally {
                if (Permissions.selected()!=initial) Permissions.privateWorld(initial);
            }
        }
    }

    private static void require(boolean ok,String message) {
        if (!ok) throw new AssertionError("Interruption · "+message);
    }

    private static RomWriter.View await(ClientGameTestContext game,RomAccess access,Phase phase) {
        for (int i=0;i<50;i++) {
            var view=RomWriter.view(access);
            if (view.phase()==phase) return view;
            if (view.phase()==Phase.STOPPED) break;
            game.waitTicks(2);
        }
        throw new AssertionError("Interruption · "+phase+" attendu, reçu "+RomWriter.view(access));
    }

    private static void play(ClientGameTestContext game,TestServerContext server) {
        server.runCommand("fill 0 120 0 35 120 6 smooth_stone");
        server.runCommand("fill 0 121 0 35 124 6 air");
        server.runCommand("tp @a 0.5 121 0.5");
        server.runCommand("fill 1 121 2 35 121 6 stone");
        server.runCommand("setblock 2 121 2 glass");
        game.waitTicks(6);
        var access=server.computeOnServer(s->new RomAccess(s,s.getPlayerList().getPlayers().getFirst().getUUID(),
                Level.OVERWORLD,Permissions.revision()));
        var writer=server.computeOnServer(_->RomWriter.session(access));
        var origin=new BlockPos(3,121,2);
        var grid=new RomGrid(origin,origin.south(),origin.east(),4,32,false,false);
        var rom=new RomMemory("Partielle",grid,origin.west(),origin.west(2),
                Blocks.GLASS.defaultBlockState(),Blocks.STONE.defaultBlockState());
        var image=Assembler.assemble("4\nX 1111","X\n".repeat(32));
        server.runOnServer(_->writer.prepareConnected(rom,image,0,false,()->writer.mutations().size()<17));
        var preview=await(game,access,Phase.PREVIEW);
        server.runOnServer(_->writer.confirm(preview.token()));
        var stopped=await(game,access,Phase.STOPPED);
        var placed=server.computeOnServer(_->java.util.Set.copyOf(writer.mutations()));
        require("changed".equals(stopped.issue()) && requireNonNull(placed).size()==17,"arrêt "+stopped.issue()+" / "+requireNonNull(placed).size());
        var fresh=server.computeOnServer(s->{
            Permissions.toggle(Permissions.Right.BULK);
            Permissions.toggle(Permissions.Right.BULK);
            return new RomAccess(s,access.owner(),Level.OVERWORLD,Permissions.revision());
        });
        game.waitFor(_->BuilderServer.grantsLab(fresh.server(),fresh.owner(),fresh.dimension()));
        var next=server.computeOnServer(_->RomWriter.session(fresh));
        var result=new java.util.concurrent.CompletableFuture<String>();
        server.runOnServer(_->next.browse(true,true,result::complete));
        for(int i=0;i<100 && !result.isDone();i++) game.waitTicks(1);
        require(result.isDone() && result.join().isEmpty(),"historique inaccessible");
        var recovered=RomWriter.view(fresh);
        require(requireNonNull(stopped.operation()).equals(recovered.operation()) && recovered.undoable(),"reprise");
        server.runOnServer(_->next.undo(recovered));
        var undo=await(game,fresh,Phase.RESTORE_PREVIEW);
        require(undo.rows().size()==17 && undo.rows().stream().allMatch(row->placed.contains(row.pos())),"portée");
        var witness=origin.east(31).south(3);
        require(!placed.contains(witness),"choix témoin");
        server.runOnServer(s->{
            s.overworld().setBlockAndUpdate(witness,Blocks.DIRT.defaultBlockState());
            next.confirm(undo.token());
        });
        await(game,fresh,Phase.RESTORED);
        server.runOnServer(s->{
            require(next.mutations().size()==17 && placed.equals(java.util.Set.copyOf(next.mutations())),"retrait");
            for(var p:BlockPos.betweenClosed(origin,witness))
                require(s.overworld().getBlockState(requireNonNull(p)).is(p.equals(witness)?Blocks.DIRT:Blocks.STONE),p.toString());
        });
    }
}
