package fr.guimex.redstoneengineering.gametest;

import java.util.Objects;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import org.jspecify.annotations.NonNull;
import java.util.Map;
import fr.guimex.redstoneengineering.core.Permissions;

public final class PairedBusJourney implements FabricClientGameTest {
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            int rights=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                game.waitFor(_->Workbench.labAccess(),80);
                var a=game.computeOnClient(c->Objects.requireNonNull(c.player).blockPosition().offset(-16,35,-7));
                var b=a.east(26);
                var c=a.east(14).north(10).above(4);
                var d=c.south(22).above(3);
                var cfg=new Config(2,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.SYNC,true,true,true,
                        new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
                var request=server.computeOnServer(s->new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),
                        s.overworld().dimension(),a,b,Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,2,true,
                        null,new SecondBus(c,d),"",new Options(0,0,null,null,cfg)));
                server.runOnServer(s->{
                    var level=s.overworld();
                    var overlap=new Request(request.owner(),request.dimension(),a,b,Tool.BUS,Direction.EAST,1,false,
                            DyeColor.BLUE,2,true,null,new SecondBus(a,d),"",request.options());
                    var partial=BuilderServer.run(s,overlap,0);
                    check(partial.token()==0 && !partial.ghosts().isEmpty() && partial.report().contains("partiel"),partial.report());
                    for(var g:partial.ghosts()) check(level.getBlockState(g.pos()).isAir(),"pose partielle");
                    var draft=BuilderServer.run(s,request,0);
                    check(draft.token()!=0,draft.report());
                    level.setBlockAndUpdate(d,Blocks.DIRT.defaultBlockState());
                    var refused=BuilderServer.run(s,request,draft.token());
                    check(refused.token()==0 && level.getBlockState(d).is(Blocks.DIRT),refused.report());
                    for(var g:draft.ghosts()) if (!g.pos().equals(d)) check(level.getBlockState(g.pos()).isAir(),"conflit tardif");
                    level.setBlockAndUpdate(d,Blocks.AIR.defaultBlockState());
                    var preview=BuilderServer.run(s,request,0);
                    check(preview.token()!=0,preview.report());
                    var reply=BuilderServer.run(s,request,preview.token());
                    check(reply.report().contains("appliqué"),reply.report());
                    level.setBlockAndUpdate(a.west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
                    level.setBlockAndUpdate(c.west(2).north(),Blocks.REDSTONE_BLOCK.defaultBlockState());
                });
                game.waitTicks(16);
                server.runOnServer(s->{
                    var l=s.overworld();
                    for(var p:java.util.List.of(b,d.west(2)))
                        check(l.getBlockState(p).getValue(RedstoneWireBlock.POWER)>0,"sortie éteinte "+p);
                    for(var p:java.util.List.of(b.south(2),d))
                        check(l.getBlockState(p).getValue(RedstoneWireBlock.POWER)==0,"couplage "+p);
                    l.setBlockAndUpdate(a.west(),Blocks.AIR.defaultBlockState());
                    l.setBlockAndUpdate(c.west(2).north(),Blocks.AIR.defaultBlockState());
                });
                game.waitTicks(16);
                server.runOnServer(s->{
                    var undo=new Request(request.owner(),request.dimension(),a,b,Tool.UNDO,Direction.EAST,1,false,DyeColor.BLUE,2,true);
                    var preview=BuilderServer.run(s,undo,0);
                    check(preview.token()!=0,preview.report());
                    var reply=BuilderServer.run(s,undo,preview.token());
                    check(reply.report().contains("appliqué"),reply.report());
                    for(var g:preview.ghosts()) check(s.overworld().getBlockState(g.pos()).isAir(),"reste "+g.pos());
                });
            } finally {
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
