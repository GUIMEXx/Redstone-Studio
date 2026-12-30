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
import java.util.List;


/** Test technique du serveur intégré, sur deux ROM indépendantes dans un monde jetable. */
public final class DualRomJourney implements FabricClientGameTest {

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
        if (!ok) throw new AssertionError("Double ROM · "+message);
    }

    private static RomWriter.View await(ClientGameTestContext game,RomAccess access,Phase phase) {
        for (int i=0;i<50;i++) {
            var view=RomWriter.view(access);
            if (view.phase()==phase) return view;
            if (view.phase()==Phase.STOPPED) break;
            game.waitTicks(2);
        }
        throw new AssertionError("Double ROM · "+phase+" attendu, reçu "+RomWriter.view(access));
    }

    private static RomMemory memory(int z) {
        var o=new BlockPos(3,121,z);
        int[] words=new int[32];
        for(int i=0;i<32;i++) words[i]=(5*i+3)%32;
        var grid=new RomGrid(o,o.south(),o.east(),4,32,false,false)
                .withBanks(List.<RomGrid.Bank>of(new RomGrid.Bank(o,o.south(),o.east(),32,List.of(0,1,3,5),List.of())))
                .remap(new int[]{2,0,3,1},words);
        return new RomMemory("ROM "+z,grid,o.west(),o.west(2),
                Blocks.GLASS.defaultBlockState(),Blocks.STONE.defaultBlockState());
    }

    private static void play(ClientGameTestContext game,TestServerContext server) {
        server.runCommand("fill 0 120 -7 35 120 7 smooth_stone");
        server.runCommand("fill 0 121 -7 35 124 7 air");
        server.runCommand("tp @a 0.5 121 0.5");
        for(int z:new int[]{-7,2}) {
            server.runCommand("fill 1 121 "+z+" 35 121 "+(z+5)+" stone");
            server.runCommand("setblock 2 121 "+z+" glass");
        }
        game.waitTicks(6);
        server.runOnServer(s->{
            var player=s.getPlayerList().getPlayers().getFirst();
            var pos=new BlockPos(1,121,1);
            var zone=new ZoneBackup(s.overworld(),List.<BlockPos>of(pos.west(),pos));
            var request=new BuilderServer.Request(player.getUUID(),Level.OVERWORLD,pos.west(),pos,
                    BuilderServer.Tool.RESTORE,net.minecraft.core.Direction.NORTH,1,false,
                    net.minecraft.world.item.DyeColor.WHITE,1,true);
            s.overworld().setBlockAndUpdate(pos.below(),Blocks.DIRT.defaultBlockState());
            var plan=zone.restore(player,request);
            require(plan.edits().isEmpty() && plan.error().equals("Support modifié · "+pos.below().toShortString()),plan.error());
            s.overworld().setBlockAndUpdate(pos.below(),Blocks.SMOOTH_STONE.defaultBlockState());
            zone.record(List.<BuilderServer.Edit>of(new BuilderServer.Edit(pos,Blocks.GLASS.defaultBlockState(),
                    Blocks.AIR.defaultBlockState(),Blocks.SMOOTH_STONE.defaultBlockState(),false)),List.of());
            require(zone.restore(player,request).error().equals("Conflit enregistré · "+pos.toShortString()),"conflit oublié");
        });
        var access=server.computeOnServer(s->new RomAccess(s,s.getPlayerList().getPlayers().getFirst().getUUID(),
                Level.OVERWORLD,Permissions.revision()));
        var writer=server.computeOnServer(_->RomWriter.session(access));
        var expected=server.computeOnServer(s->{
            var map=new java.util.HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
            for(var p:BlockPos.betweenClosed(0,120,-7,35,122,7)) map.put(p.immutable(),s.overworld().getBlockState(p));
            return map;
        });
        var initial=java.util.Map.copyOf(expected);
        Runnable verify=()->server.runOnServer(s->expected.forEach((p,state)->
                require(s.overworld().getBlockState(requireNonNull(p))==state,"écart en "+p+" attendu "+state)));
        for(int z:new int[]{-7,2}) {
            var rom=memory(z);
            var image=Assembler.assemble("4\nX 1010\nY 0101",(z<0?"X\nY\n":"Y\nX\n").repeat(15));
            server.runOnServer(_->writer.prepareConnected(rom,image,0,false,()->true));
            var preview=await(game,access,Phase.PREVIEW);
            server.runOnServer(_->writer.confirm(preview.token()));
            require(await(game,access,Phase.DONE).saved(),"archive absente");
            for(int a=0;a<30;a++) {
                int x=3+(5*a+3)%32;
                for(int offset:(a%2==0)==(z<0)?new int[]{3,5}:new int[]{0,1})
                    expected.put(new BlockPos(x,121,z+offset),Blocks.GLASS.defaultBlockState());
            }
            verify.run();
        }
        server.runOnServer(_->writer.undo());
        var undo=await(game,access,Phase.RESTORE_PREVIEW);
        var last=undo.rows().getLast().pos();
        server.runOnServer(s->{
            s.overworld().setBlockAndUpdate(requireNonNull(last),Blocks.DIRT.defaultBlockState());
            writer.confirm(undo.token());
        });
        var blocked=await(game,access,Phase.STOPPED);
        require(java.util.Objects.equals(last,blocked.next()),"position du conflit "+blocked);
        expected.put(last,Blocks.DIRT.defaultBlockState());
        verify.run();
        server.runOnServer(s->s.overworld().setBlockAndUpdate(requireNonNull(last),Blocks.GLASS.defaultBlockState()));
        for(int z:new int[]{2,-7}) {
            server.runOnServer(_->{
                if(z<0) writer.historyPrevious();
                writer.undo();
            });
            var restore=await(game,access,Phase.RESTORE_PREVIEW);
            server.runOnServer(_->writer.confirm(restore.token()));
            await(game,access,Phase.RESTORED);
            expected.replaceAll((p,state)->p.getZ()>=z && p.getZ()<=z+5?initial.get(p):state);
            verify.run();
        }
    }
}
