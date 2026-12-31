package fr.guimex.redstoneengineering.gametest;

import fr.guimex.redstoneengineering.builder.*;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.client.builder.BuilderTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import org.jspecify.annotations.NonNull;
import java.util.*;

public final class ManageJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos A=new BlockPos(-24,178,0),B=A.east(48),C=A.east(18).north(14);

    private static void check(boolean ok,String message) { if (!ok) throw new AssertionError(message); }

    private static Config cfg(int width) {
        return new Config(width,32,Layout.UP,Layout.UP,2,2,Mode.SHORT,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
    }

    private static Request request(MinecraftServer s,Tool tool,BlockPos a,BlockPos b,Config config,long id) {
        return new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension(),a,b,tool,
                Direction.EAST,1,false,DyeColor.BLUE,config.width(),true,null,null,"",new Options(0,0,null,null,config).editing(id));
    }

    private static void apply(MinecraftServer s,Request r) {
        var preview=BuilderServer.run(s,r,0);
        check(preview.token()!=0 && !preview.ghosts().isEmpty(),preview.report());
        var reply=BuilderServer.run(s,r,preview.token());
        System.out.println("R06C "+r.tool()+" "+r.options().edit()+" "+reply.report());
        check(reply.report().contains("appliqué"),reply.report());
    }

    private static long select(MinecraftServer s,BlockPos a,BlockPos b,Config config) {
        var result=BuilderServer.run(s,request(s,Tool.BUS,a,b,config,1),0);
        System.out.println("R06C "+result.report());
        check(result.token()==0 && !result.ghosts().isEmpty() && BusLibrary.selection()!=null,result.report());
        return BusLibrary.selection().id();
    }

    private static void vanilla(MinecraftServer s) {
        var l=s.overworld();
        var a=A.south(15);
        for(int i=0;i<9;i++) {
            l.setBlockAndUpdate(a.east(i).below(),Blocks.STONE.defaultBlockState());
            l.setBlockAndUpdate(a.east(i),Blocks.REDSTONE_WIRE.defaultBlockState());
        }
        var side=a.east(4).south();
        l.setBlockAndUpdate(side.below(),Blocks.STONE.defaultBlockState());
        l.setBlockAndUpdate(side,Blocks.REDSTONE_WIRE.defaultBlockState());
        var scan=request(s,Tool.BUS,a,a.east(8),cfg(1),1);
        var ambiguous=BuilderServer.run(s,scan,0);
        check(!ambiguous.ghosts().isEmpty() && BusLibrary.selection()==null && l.getBlockState(side).is(Blocks.REDSTONE_WIRE),ambiguous.report());
        System.out.println("R06C T12 "+ambiguous.report());
        l.setBlockAndUpdate(side,Blocks.AIR.defaultBlockState());
        long id=select(s,a,a,cfg(1));
        check(Objects.equals(BusLibrary.selection().b(),a.east(8)),"Détection de B");
        apply(s,request(s,Tool.BUS,a,a.east(8),cfg(1),-id));
        check(l.getBlockState(a).isAir() && l.getBlockState(a.below()).is(Blocks.STONE),"Support vanilla");
        apply(s,request(s,Tool.UNDO,a,a.east(8),cfg(1),0));
        check(l.getBlockState(a).is(Blocks.REDSTONE_WIRE),"Restauration vanilla");
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        int rights=Permissions.selected();
        TestWorldSave save;
        try {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            save=world.getWorldSave();
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
            server.runCommand("setblock 0 249 0 glass");
            server.runCommand("tp @a 0.5 250 0.5 0 90");
            game.waitTicks(25);
            server.runOnServer(s->{
                vanilla(s);
                apply(s,request(s,Tool.BUS,A,B,cfg(8),0));
                var copy=cfg(8).withCopy(C,BusCopy.parse("2,5",false));
                apply(s,request(s,Tool.BUS,A,B,copy,select(s,A,B,cfg(1))));
                var l=s.overworld();
                check(l.getBlockState(C).is(Blocks.REDSTONE_WIRE),"Copie");
                var remove=request(s,Tool.BUS,A,B,cfg(8),select(s,A,B,cfg(8)));
                var preview=BuilderServer.run(s,remove,0);
                check(preview.token()!=0 && preview.ghosts().stream().noneMatch(g->g.remove() && g.pos().getZ()==0),"Tronc");
                apply(s,remove);
                check(l.getBlockState(C).isAir(),"Retrait C");
                apply(s,request(s,Tool.UNDO,A,B,cfg(8),0));
                check(l.getBlockState(C).is(Blocks.REDSTONE_WIRE),"Annuler C");
                apply(s,request(s,Tool.REDO,A,B,cfg(8),0));
                l.setBlockAndUpdate(A.above(4).west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            });
            game.waitTicks(18);
            server.runOnServer(s->{
                var l=s.overworld();
                for(int bit=0;bit<8;bit++) check((l.getBlockState(B.above(2*bit)).getValue(RedstoneWireBlock.POWER)>0)==(bit==2),"B"+bit);
                System.out.println("R06C T14 B2 OK");
                l.setBlockAndUpdate(A.above(4).west(),Blocks.AIR.defaultBlockState());
            });
            game.waitTicks(18);
            server.runOnServer(s->{
                var next=new Config(6,32,Layout.UP,Layout.UP,3,2,Mode.SYNC,true,true,true,
                        new Finish(Material.CONCRETE,DyeColor.YELLOW),Map.of(),null,null,false);
                var a=A.west(2).south(6);
                var b=B.east(1).south(6);
                apply(s,request(s,Tool.BUS,a,b,next,select(s,A,B,cfg(8))));
                var l=s.overworld();
                check(l.getBlockState(A).isAir() && l.getBlockState(b.above(15).below()).is(Blocks.CONCRETE.pick(DyeColor.YELLOW)),"Édition");
                var deletion=request(s,Tool.BUS,a,b,next,-select(s,a,b,next));
                var preview=BuilderServer.run(s,deletion,0);
                check(preview.token()!=0,preview.report());
                var pos=a.east(6);
                l.setBlockAndUpdate(pos,Blocks.DIAMOND_BLOCK.defaultBlockState());
                var rejected=BuilderServer.run(s,deletion,preview.token());
                check(l.getBlockState(pos).is(Blocks.DIAMOND_BLOCK) && l.getBlockState(b).is(Blocks.REDSTONE_WIRE),rejected.report());
                System.out.println("R06C T11 "+rejected.report());
            });
        }
        try(var world=save.open()) {
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            world.getServer().runCommand("tp @a -23.5 178 15.5 0 90");
            game.waitTicks(24);
            game.runOnClient(_->{
                BuilderTools.action("selection",false);
                Workbench.wrenchSettings(true,2);
            });
            game.waitForScreen(Panel.class);
            WorkbenchGameTest.click(game,"Retrouver un bus depuis A");
            game.waitFor(_->BusLibrary.selection()!=null,100);
            game.waitTicks(6);
            WorkbenchGameTest.click(game,"Bus");
            WorkbenchGameTest.scrollTo(game,w->w.getMessage().getString().equals("Voir les blocs à retirer"));
            game.waitTicks(3);
            game.takeScreenshot("route06c-edit");
            WorkbenchGameTest.click(game,"Voir les blocs à retirer");
            game.waitTicks(12);
            game.takeScreenshot("route06c-preview");
            WorkbenchGameTest.click(game,"Confirmer");
            game.waitTicks(12);
            world.getServer().runOnServer(s->check(s.overworld().getBlockState(A.south(15)).isAir(),"Retrait écran"));
            System.out.println("R06C UI OK");
        }
        } finally { if (Permissions.selected()!=rights) Permissions.privateWorld(rights); }
    }
}
