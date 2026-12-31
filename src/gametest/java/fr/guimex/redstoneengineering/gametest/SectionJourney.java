package fr.guimex.redstoneengineering.gametest;

import fr.guimex.redstoneengineering.builder.*;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.ProgressiveBus.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.*;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import org.jspecify.annotations.NonNull;
import java.util.*;

public final class SectionJourney implements FabricClientGameTest {
    private static void check(boolean ok,String message) { if (!ok) throw new AssertionError(message); }
    private static Status stage() { return Objects.requireNonNull(ProgressiveBus.status()); }

    private static Config cfg(int width) {
        return new Config(width,32,Layout.UP,Layout.UP,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.<Integer,Finish>of(5,new Finish(Material.CONCRETE,DyeColor.YELLOW)),null,null,false);
    }

    private static void build(ClientGameTestContext game,TestServerContext server,BlockPos a,BlockPos b,
                              Config config,BlockPos via,Pins pins) {
        server.runOnServer(s->{
            var request=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension(),
                    a,b,Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,config.width(),true,null,null,"",
                    new Options(0,0,via,null,config,Set.of(),pins,true));
            var reply=BuilderServer.run(s,request,0);
            check(stage().phase()==Phase.PLAN,reply.report());
        });
        ProgressiveJourney.waitPhase(game,Phase.READY);
        server.runOnServer(s->{
            ProgressiveBus.control(s,stage().id(),Action.SPEED);
            ProgressiveBus.control(s,stage().id(),Action.CONFIRM);
        });
        ProgressiveJourney.waitPhase(game,Phase.DONE);
        check(stage().writes()==stage().cells()*2 && stage().maxWrites()<=128,stage().toString());
    }

    private static void pulse(ClientGameTestContext game,TestServerContext server,@NonNull BlockPos a,@NonNull BlockPos b) {
        server.runOnServer(s->s.overworld().setBlockAndUpdate(a.west(),Blocks.REDSTONE_BLOCK.defaultBlockState()));
        game.waitTicks(2*stage().delay()+6);
        server.runOnServer(s->{
            var level=s.overworld();
            int value=level.getBlockState(b).getValue(RedstoneWireBlock.POWER);
            System.out.println("R06D "+b+" power="+value+" expectedMin="+stage().power());
            check(value>=stage().power(),"Signal "+b);
            level.setBlockAndUpdate(a.west(),Blocks.AIR.defaultBlockState());
        });
        game.waitTicks(2*stage().delay()+4);
        server.runOnServer(s->check(s.overworld().getBlockState(b).getValue(RedstoneWireBlock.POWER)==0,"Retour à zéro"));
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        int rights=Permissions.selected();
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
            server.runCommand("forceload add -112 -64 111 63");
            server.runCommand("setblock 0 249 0 glass");
            server.runCommand("tp @a 0.5 250 0.5 0 90");
            game.waitTicks(35);
            for(int i=1;i<=4;i++) {
                var f=new StructureFixture(i,2,Direction.EAST,new BlockPos(0,150,-40+16*i));
                build(game,server,f.a(),f.b(),f.config(),null,Pins.EMPTY);
                pulse(game,server,f.port(false,1),f.port(true,1));
            }
            var p=new BlockPos(-65,160,20);
            var obstacle=p.east(12);
            server.runOnServer(s->s.overworld().setBlockAndUpdate(obstacle,Blocks.DIAMOND_BLOCK.defaultBlockState()));
            build(game,server,p,p.east(48),cfg(1),null,Pins.EMPTY);
            pulse(game,server,p,p.east(48));
            server.runOnServer(s->check(s.overworld().getBlockState(obstacle).is(Blocks.DIAMOND_BLOCK),"Obstacle"));
            var tap=p.north(12);
            var c=tap.east(18).north(14);
            build(game,server,tap,tap.east(48),cfg(8).withCopy(c,BusCopy.parse("2,5",false)),null,Pins.EMPTY);
            pulse(game,server,tap.above(10),c.above(2));
            var spaced=p.north(36);
            var end=spaced.east(50);
            build(game,server,spaced,end,cfg(3),null,new Pins(Map.of(),BusPlanner.spacedOutput(spaced,end,cfg(3),3),false));
            pulse(game,server,spaced.above(4),end.above(6));
            var a=new BlockPos(-100,190,-45);
            var b=a.east(200).south(90);
            build(game,server,a,b,cfg(32),a.east(200),Pins.EMPTY);
            check(stage().cells()==9312,"Taille du coude");
            ProgressiveJourney.power(game,server,a,b);
            server.runCommand("forceload remove -112 -64 111 63");
            game.waitTicks(5);
        } finally {
            ProgressiveJourney.clearObserver();
            if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
        }
    }
}
