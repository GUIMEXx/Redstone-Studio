package fr.guimex.redstoneengineering.gametest;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.NonNull;
import java.util.Map;

public final class RouteContactJourney implements FabricClientGameTest {
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    static Request request(MinecraftServer s,Tool tool,BlockPos a,BlockPos b,Layout start,Layout end,int width) {
        var config=new Config(width,64,start,end,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.<Integer,Finish>of(1,new Finish(Material.CONCRETE,DyeColor.RED)),null,null,false);
        var player=s.getPlayerList().getPlayers().getFirst();
        return new Request(player.getUUID(),s.overworld().dimension(),a,b,tool,Direction.EAST,1,false,
                DyeColor.BLUE,1,true,null,null,"",new Options(0,0,null,null,tool==Tool.BUS?config:null));
    }

    static Request withWaypoint(Request r,BlockPos via) {
        return new Request(r.owner(),r.dimension(),r.a(),r.b(),Tool.BUS,Direction.EAST,1,false,
                DyeColor.BLUE,1,true,null,null,"",new Options(0,0,via,null,r.options().bus()));
    }

    private static void apply(MinecraftServer s,Request r) {
        var preview=BuilderServer.run(s,r,0);
        check(preview.token()!=0,"Aperçu "+r.tool()+" "+preview.report());
        var result=BuilderServer.run(s,r,preview.token());
        check(result.report().contains("appliqué"),result.report());
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            server.runOnServer(s->{
                var l=s.overworld();
                var a=s.getPlayerList().getPlayers().getFirst().blockPosition().above(30);
                var b=a.north(14);
                var r=request(s,Tool.BUS,a,b,Layout.RIGHT,Layout.RIGHT,1);
                var undo=request(s,Tool.UNDO,a,b,Layout.RIGHT,Layout.RIGHT,1);
                var dust=Blocks.REDSTONE_WIRE.defaultBlockState();
                for (var point:java.util.List.of(a,b)) {
                    l.setBlockAndUpdate(point.below(),Blocks.STONE.defaultBlockState());
                    l.setBlockAndUpdate(point,dust);
                }
                var isolated=BuilderServer.run(s,r,0);
                check(isolated.token()!=0 && isolated.contacts().isEmpty(),isolated.report());
                check(isolated.ghosts().size()==26,"13 fils et 13 supports attendus");
                apply(s,r);
                apply(s,undo);
                var near=a.north(7).east();
                r=withWaypoint(r,a.north(7));
                l.setBlockAndUpdate(near.below(),Blocks.STONE.defaultBlockState());
                l.setBlockAndUpdate(near,dust);
                var risk=BuilderServer.run(s,r,0);
                check(risk.token()!=0 && risk.contacts().stream().anyMatch(c->c.bit()==0 && c.neighbor().equals(near)),risk.report());
                var refusal=BuilderServer.run(s,r,risk.token());
                check(refusal.report().contains("Des fils risquent de se toucher") && l.getBlockState(a.north()).isAir(),refusal.report());
                risk=BuilderServer.run(s,r,0);
                l.setBlockAndUpdate(near,Blocks.AIR.defaultBlockState());
                BuilderServer.run(s,r,risk.token(),true);
                check(l.getBlockState(a.north()).isAir(),"Accord périmé accepté");
                l.setBlockAndUpdate(near,dust);
                risk=BuilderServer.run(s,r,0);
                var result=BuilderServer.run(s,r,risk.token(),true);
                check(l.getBlockState(a.north()).is(Blocks.REDSTONE_WIRE),result.report());
                apply(s,undo);
                check(l.getBlockState(a.north()).isAir(),"Annulation incomplète");
                for (var point:java.util.List.of(a,b,near))
                    check(l.getBlockState(point).is(Blocks.REDSTONE_WIRE),"Poudre existante supprimée");
                l.setBlockAndUpdate(b,Blocks.STONE.defaultBlockState());
                var blocked=BuilderServer.run(s,r,0);
                check(blocked.token()==0 && blocked.report().contains(b.toShortString()),blocked.report());
                check(blocked.ghosts().stream().anyMatch(g->g.pos().equals(b)),"Obstacle sans repère");
                var start=a.above(8);
                var coupled=request(s,Tool.BUS,start,start.east(),Layout.EAST,Layout.EAST,2);
                var pair=BuilderServer.run(s,coupled,0);
                check(pair.token()!=0 && pair.contacts().stream().anyMatch(c->c.otherBit()==0 && c.bit()==1),pair.report());
                check(l.getBlockState(start).isAir(),"Pose avant confirmation");
                var placed=BuilderServer.run(s,coupled,pair.token(),true);
                check(l.getBlockState(start.east(3)).is(Blocks.REDSTONE_WIRE),placed.report());
                apply(s,undo);
                check(l.getBlockState(start.east(3)).isAir(),"Bus encore présent");
            });
        }
    }
}
