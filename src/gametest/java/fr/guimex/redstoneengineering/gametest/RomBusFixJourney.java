package fr.guimex.redstoneengineering.gametest;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.NonNull;
import fr.guimex.redstoneengineering.builder.RomMemory;
import fr.guimex.redstoneengineering.builder.RomWriter;
import fr.guimex.redstoneengineering.builder.RomAccess;
import fr.guimex.redstoneengineering.builder.RomGrid;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.core.Permissions;

public final class RomBusFixJourney implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            int initial=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                AutoDustScreenGameTest.setDisplay(game,1920,1080,4,"fr_fr");
                game.runOnClient(_->Workbench.wrenchSettings(true,2));
                game.waitTicks(8);
                for (int i=1;i<=2;i++) {
                    game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
                    game.waitTicks(8);
                    game.takeScreenshot("palette"+i);
                }
                game.runOnClient(mc->mc.gui.setScreen(null));
                world.getServer().runOnServer(_->colors());
                PoweredRomJourney.mirror(game,world.getServer(),true);
                world.getServer().runOnServer(RomBusFixJourney::bus);
                conflict(game,world.getServer());
            } finally {
                if (Permissions.selected()!=initial) Permissions.privateWorld(initial);
            }
        }
    }

    private static void conflict(ClientGameTestContext game,
            net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server) {
        server.runCommand("tp @a 0.5 91 3.5 180 40");
        game.waitTicks(6);
        server.runCommand("fill 5 90 5 11 90 11 stone");
        server.runCommand("fill 5 91 5 11 94 11 air");
        server.runCommand("setblock 6 91 6 blue_wool");
        server.runCommand("setblock 6 91 10 white_wool");
        server.runCommand("setblock 8 91 10 black_wool");
        var access=server.computeOnServer(s->new RomAccess(s,s.getPlayerList().getPlayers().getFirst().getUUID(),
                net.minecraft.world.level.Level.OVERWORLD,Permissions.revision()));
        server.runOnServer(_->{
            var p=new BlockPos(6,91,6);
            var g=new RomGrid(p,p.south(2),p.east(2),2,2,false,false);
            var mem=new RomMemory("Test",g,p.south(4),p.south(4).east(2),
                    Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState(),Blocks.WOOL.pick(DyeColor.BLACK).defaultBlockState());
            RomWriter.session(access).prepareConnected(mem,fr.guimex.redstoneengineering.lab.Assembler.assemble("2\nSET 10","SET"),0,true,()->true);
        });
        game.waitTicks(6);
        var view=RomWriter.view(access);
        var info=view.diagnostic();
        if (!"conflict".equals(view.issue()) || view.saved() || info==null || !info.found().is(Blocks.WOOL.pick(DyeColor.BLUE))
                || !info.low().is(Blocks.WOOL.pick(DyeColor.BLACK)) || !info.high().is(Blocks.WOOL.pick(DyeColor.WHITE)))
            throw new AssertionError(view);
    }

    private static void colors() {
        var p=new BlockPos(0,100,0);
        var grid=new RomGrid(p,p.south(2),p.east(2),2,2,false,false);
        var white=Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState();
        var black=Blocks.WOOL.pick(DyeColor.BLACK).defaultBlockState();
        var pair=new RomMemory("Test",grid,p.north(),p.west(),white,black);
        var mixed=new RomMemory("Test",grid,p.north(),p.west(),
                Blocks.CONCRETE.pick(DyeColor.WHITE).defaultBlockState(),Blocks.STAINED_GLASS.pick(DyeColor.BLACK).defaultBlockState());
        for (var color:DyeColor.values()) {
            var wool=Blocks.WOOL.pick(color).defaultBlockState();
            if (pair.logical(0,0,wool)!=(wool==white?'1':wool==black?'0':'?')) throw new AssertionError(color);
            if (mixed.logical(0,0,Blocks.CONCRETE.pick(color).defaultBlockState())!='1'
                    || mixed.logical(0,0,Blocks.STAINED_GLASS.pick(color).defaultBlockState())!='0'
                    || mixed.logical(0,0,wool)!='?') throw new AssertionError("Matière "+color);
        }
    }

    private static void bus(MinecraftServer s) {
        var l=s.overworld();
        var a=s.getPlayerList().getPlayers().getFirst().blockPosition().above(30);
        var b=a.north(12);
        var r=RouteContactJourney.request(s,Tool.BUS,a,b,Layout.RIGHT,Layout.RIGHT,1);
        for (var point:java.util.List.of(a,a.east(),b.west())) {
            l.setBlockAndUpdate(point.below(),Blocks.STONE.defaultBlockState());
            l.setBlockAndUpdate(point,Blocks.REDSTONE_WIRE.defaultBlockState());
        }
        var ends=BuilderServer.run(s,r,0);
        if (ends.token()==0 || !ends.contacts().isEmpty() || !ends.connections().containsAll(java.util.List.of(a,b)))
            throw new AssertionError("Extrémités "+ends.report()+ends.contacts());
        var via=a.north(6);
        var side=via.east();
        l.setBlockAndUpdate(side.below(),Blocks.STONE.defaultBlockState());
        l.setBlockAndUpdate(side,Blocks.REDSTONE_WIRE.defaultBlockState());
        var detour=BuilderServer.run(s,r,0);
        if (detour.token()==0 || !detour.contacts().isEmpty()) throw new AssertionError("Détour "+detour.report());
        var forced=RouteContactJourney.withWaypoint(r,via);
        var warning=BuilderServer.run(s,forced,0);
        if (warning.token()==0 || warning.contacts().stream().noneMatch(c->c.neighbor().equals(side)))
            throw new AssertionError("Contact "+warning.report()+warning.contacts());
        BuilderServer.run(s,forced,warning.token());
        if (!l.getBlockState(via).isAir()) throw new AssertionError("Pose sans accord");
        var retry=BuilderServer.run(s,forced,0);
        var result=BuilderServer.run(s,forced,retry.token(),true);
        if (!l.getBlockState(via).is(Blocks.REDSTONE_WIRE)) throw new AssertionError(result.report());
    }
}
