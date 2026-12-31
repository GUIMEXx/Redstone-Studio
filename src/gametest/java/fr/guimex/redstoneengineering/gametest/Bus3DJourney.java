package fr.guimex.redstoneengineering.gametest;

import java.util.Objects;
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
import net.minecraft.world.level.block.RedstoneWireBlock;
import org.jspecify.annotations.NonNull;
import java.util.Map;
import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

public final class Bus3DJourney implements FabricClientGameTest {
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static Request request(MinecraftServer s,Tool tool,BlockPos a,BlockPos b,Layout start,Layout end,int width) {
        var config=new Config(width,64,start,end,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.<Integer,Finish>of(1,new Finish(Material.CONCRETE,DyeColor.RED)),null,null,false);
        var player=s.getPlayerList().getPlayers().getFirst();
        return new Request(player.getUUID(),s.overworld().dimension(),a,b,tool,Direction.EAST,1,false,
                DyeColor.BLUE,1,true,null,null,"",new Options(0,0,null,null,tool==Tool.BUS?config:null));
    }

    private static void apply(MinecraftServer s,Request r) {
        var preview=BuilderServer.run(s,r,0);
        check(preview.token()!=0,"Aperçu "+r.tool()+" "+preview.report());
        var result=BuilderServer.run(s,r,preview.token());
        check(result.report().contains("appliqué"),result.report());
    }

    private void playerRoute(ClientGameTestContext game,net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server,BlockPos a,BlockPos b) {
        var input=game.getInput();
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
        for(var point:new BlockPos[]{a,b}) {
            var pos=point.below();
            server.runOnServer(s->s.overworld().setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState()));
            server.runCommand(
                    "tp @a "+(point.getX()+0.5)+" "+(point.getY()+2)+" "+(point.getZ()+0.5)+" 0 90");
            game.waitFor(c->c.hitResult instanceof net.minecraft.world.phys.BlockHitResult h && h.getBlockPos().equals(pos),80);
            input.pressKey(InputConstants.KEY_F7);
            game.waitForScreen(Panel.class);
            if (point==a) click(game,"Routage et bus");
            click(game,"Zone");
            click(game,point==a?"Fixer A":"Fixer B");
            if (point==a) {input.pressKey(InputConstants.KEY_F7);game.waitFor(c->c.gui.screen()==null,30);}
        }
        // Sortir du volume de pose avant de créer le support du deuxième bit.
        var view=b.south(5).above(3);
        server.runOnServer(s->s.overworld().setBlockAndUpdate(view.below(),Blocks.STONE.defaultBlockState()));
        server.runCommand("tp @a "+(view.getX()+0.5)+" "+view.getY()+" "+(view.getZ()+0.5)+" 135 28");
        game.waitTicks(6);
        click(game,"Bus");
        click(game,"Court");
        click(game,"Rapide");
        click(game,"Compact");
        click(game,"Auto");
        click(game,"Paramètres avancés");
        click(game,"A · Horizontal");
        click(game,"B · Horizontal");
        game.takeScreenshot("choix-bus");
        click(game,"Voir le trajet");
        game.waitTicks(10);
        game.takeScreenshot("apercu-bus");
        click(game,"Construire");
        game.waitTicks(8);
        input.pressKey(InputConstants.KEY_F7);
        game.waitFor(c->c.gui.screen()==null,30);
        game.waitTicks(10);
        game.takeScreenshot("bus-construit");
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            var a=game.computeOnClient(c->Objects.requireNonNull(c.player).blockPosition().offset(-20,30,0));
            var b=a.offset(40,0,0);
            server.runOnServer(s->{
                var l=s.overworld();
                var r=request(s,Tool.BUS,a,b,Layout.UP,Layout.UP,4);
                var preview=BuilderServer.run(s,r,0);
                check(preview.token()!=0 && preview.ghosts().size()==328,preview.report());
                check(l.getBlockState(a.below()).isAir(),"Écriture anticipée");
                var near=a.offset(10,0,1);
                l.setBlockAndUpdate(near,Blocks.REDSTONE_BLOCK.defaultBlockState());
                BuilderServer.run(s,r,preview.token());
                check(l.getBlockState(a.below()).isAir(),"Aperçu périmé accepté");
                l.setBlockAndUpdate(near,Blocks.AIR.defaultBlockState());
                apply(s,r);
                check(l.getBlockState(a.above()).is(Blocks.CONCRETE.pick(DyeColor.RED)),"Couleur bit 1");
                l.setBlockAndUpdate(a.west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            });
            game.waitTicks(16);
            server.runOnServer(s->{
                var l=s.overworld();
                check(l.getBlockState(b).getValue(RedstoneWireBlock.POWER)>0,"Pas de signal");
                for(int bit=1;bit<4;bit++) for (int x=0;x<=40;x++) {
                    var state=l.getBlockState(a.offset(x,2*bit,0));
                    check(state.is(Blocks.REPEATER)?!state.getValue(net.minecraft.world.level.block.RepeaterBlock.POWERED)
                            :state.getValue(RedstoneWireBlock.POWER)==0,"Couplage");
                }
                l.setBlockAndUpdate(a.west(),Blocks.AIR.defaultBlockState());
            });
            game.waitTicks(16);
            server.runOnServer(s->{
                var l=s.overworld();
                var undo=request(s,Tool.UNDO,a,b,Layout.UP,Layout.UP,4);
                apply(s,undo);
                for(int y=-1;y<7;y++) for(int x=0;x<=40;x++)
                    check(l.getBlockState(a.offset(x,y,0)).isAir(),"Reste après annulation");
                apply(s,request(s,Tool.REDO,a,b,Layout.UP,Layout.UP,4));
                apply(s,undo);
                apply(s,request(s,Tool.BUS,a,b.above(4),Layout.UP,Layout.SOUTH,3));
                l.setBlockAndUpdate(a.west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            });
            game.waitTicks(20);
            server.runOnServer(s->{
                var l=s.overworld();
                check(l.getBlockState(b.above(4)).getValue(RedstoneWireBlock.POWER)>0,"Montée");
                check(l.getBlockState(b.above(4).south(2)).getValue(RedstoneWireBlock.POWER)==0,"Bit parasite");
            });
            var first=a.south(12);
            var last=b.south(12).below(4);
            playerRoute(game,server,first,last);
            server.runOnServer(s->{
                var l=s.overworld();
                check(l.getBlockState(last).is(Blocks.REDSTONE_WIRE),"Pose F7 à distance");
                l.setBlockAndUpdate(first.west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            });
            game.waitTicks(20);
            server.runOnServer(s->{
                var l=s.overworld();
                check(l.getBlockState(last).getValue(RedstoneWireBlock.POWER)>0,"Descente");
                check(l.getBlockState(last.above(2)).getValue(RedstoneWireBlock.POWER)==0,"Bit voisin");
                var audit=new Config(2,64,Layout.UP,Layout.UP,2,2,Mode.AUTO,true,true,true,
                        new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,true);
                var r=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),l.dimension(),first,last,
                        Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,2,true,null,null,"",new Options(0,0,null,null,audit));
                var report=BuilderServer.run(s,r,0);
                check(report.token()==0 && report.report().contains("pertes 0"),"Diagnostic "+report.report());
                var start=a.north(12);
                var branch=new Config(2,64,Layout.UP,Layout.UP,2,2,Mode.SYNC,true,true,true,
                        new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),start.north(20),null,false);
                apply(s,new Request(r.owner(),l.dimension(),start,start.east(40),Tool.BUS,Direction.EAST,1,false,
                        DyeColor.BLUE,2,true,null,null,"",new Options(0,0,null,null,branch)));
                l.setBlockAndUpdate(start.west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            });
            server.waitFor(s->{
                var l=s.overworld();
                var start=a.north(12);
                boolean main=l.getBlockState(start.east(40)).getValue(RedstoneWireBlock.POWER)>0;
                boolean branch=l.getBlockState(start.north(20)).getValue(RedstoneWireBlock.POWER)>0;
                check(main==branch,"Arrivées décalées");
                check(l.getBlockState(start.north(20).above(2)).getValue(RedstoneWireBlock.POWER)==0,"Couplage branche");
                return main;
            },40);
            server.runOnServer(s->{
                var p=a.north(6);
                var l=s.overworld();
                l.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
                l.setBlockAndUpdate(p.east(30).below(),Blocks.STONE.defaultBlockState());
                var repeater=Objects.requireNonNull(Blocks.REPEATER.defaultBlockState().setValue(net.minecraft.world.level.block.RepeaterBlock.FACING,Direction.WEST));
                l.setBlockAndUpdate(p,repeater);
                l.setBlockAndUpdate(p.east(30),repeater);
                apply(s,request(s,Tool.BUS,p,p.east(30),Layout.RIGHT,Layout.RIGHT,1));
                check(l.getBlockState(p).is(Blocks.REPEATER) && l.getBlockState(p.east()).is(Blocks.REDSTONE_WIRE),"Port altéré");
            });
        }
    }
}
