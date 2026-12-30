package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import fr.guimex.redstoneengineering.builder.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.Layout;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.client.instruments.SamplingMeter;
import fr.guimex.redstoneengineering.client.workbench.AreaMeter;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.NonNull;
import java.util.*;

public final class CapacityJourney implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            server.runCommand("setblock 0 229 0 glass");
            server.runCommand("tp @a 0.5 230 0.5 0 0");
            game.waitFor(mc->mc.player!=null && requireNonNull(mc.player).onGround() && requireNonNull(mc.player).getY()==230,100);
            world.getConnection().waitForChunksRender();
            int original=Permissions.selected();
            try {
                for (var right:List.of(Permissions.Right.MEASURE,Permissions.Right.BULK,Permissions.Right.ADVANCED))
                    if (!Permissions.allowed(right)) Permissions.toggle(requireNonNull(right));
                game.waitTicks(12);
                AreaMeter.measure(game);
                SamplingMeter.measure(game,server);
                rom(server);
                unload(game,server);
            } finally { Permissions.privateWorld(original); }
        }
    }

    private static void rom(TestServerContext server) {
        var reader=server.computeOnServer(s->{
            var l=s.overworld();
            var origin=new BlockPos(0,225,0);
            var banks=new ArrayList<RomGrid.Bank>();
            for(int z=-16;z<16;z++) {
                var start=origin.north(z);
                banks.add(new RomGrid.Bank(start,start.below(),start.east(),32,List.of(),List.of()));
            }
            var grid=new RomGrid(origin,origin.below(),origin.east(),16,32,false,false).withBanks(banks);
            var one=origin.west(2);
            var zero=one.north();
            l.setBlockAndUpdate(one,Blocks.STONE.defaultBlockState());
            l.setBlockAndUpdate(zero,Blocks.GLASS.defaultBlockState());
            for(int i=0;i<1024;i++) for(int j=0;j<16;j++)
                l.setBlock(grid.at(i,j),((i>>j&1)==0?Blocks.GLASS:Blocks.STONE).defaultBlockState(),2);
            var mem=new RomMemory("Charge",grid,one,zero,l.getBlockState(one),l.getBlockState(zero));
            return new RomReader(new RomAccess(s,s.getPlayerList().getPlayers().getFirst().getUUID(),Level.OVERWORLD,Permissions.revision()),mem,true);
        });
        double total=0,max=0;
        var last=new RomReader.Result[1];
        for(int i=0;i<16;i++) {
            double ms=requireNonNull(server.computeOnServer(_->{
                long start=System.nanoTime();
                var result=last[0]=reader.scan();
                double elapsed=(System.nanoTime()-start)/1e6;
                if(result.observed()==16384 && result.unknown()!=0) throw new AssertionError(result.unknown());
                return elapsed;
            }));
            total+=ms;max=Math.max(max,ms);
        }
        var result=last[0];
        System.out.println("M10 ROM observed="+result.observed()+" unknown="+result.unknown()+" totalMs="+total+" maxMs="+max);
        if (result.unknown()!=0 || result.observed()!=16384) throw new AssertionError("ROM");
    }

    private static void unload(ClientGameTestContext game,TestServerContext server) {
        server.runCommand("tp @a 1024 175 1030");
        var a=new BlockPos(1000,180,1024);
        var b=a.east(48);
        game.waitFor(mc->mc.player!=null && requireNonNull(mc.player).getX()>1000,80);
        game.waitTicks(30);
        var req=server.computeOnServer(s->RouteContactJourney.request(s,BuilderServer.Tool.BUS,a,b,Layout.DOWN,Layout.DOWN,32));
        var slices=new BusPlanner.Slices();
        BuilderServer.Result result=null;
        double total=0,max=0;
        int n=0;
        while(result==null && n++<140) {
            var elapsed=new long[1];
            result=server.computeOnServer(s->{
                long start=System.nanoTime();
                var r=slices.advance(()->BuilderServer.run(s,req,0));
                elapsed[0]=System.nanoTime()-start;
                return r;
            });
            total+=elapsed[0]/1e6;max=Math.max(max,elapsed[0]/1e6);
        }
        if(result==null || result.token()==0) throw new AssertionError(result==null?"budget":result.report());
        if (n<11 || result.ghosts().size()!=3136) throw new AssertionError("direct bus budget");
        long token=result.token();
        System.out.println("M10 BUS32 totalMs="+total+" maxMs="+max+" steps="+n+" nodes="+slices.expanded()+" blocks="+result.ghosts().size());
        server.runCommand("tp @a 0.5 230 0.5");
        for(int i=0;i<80 && requireNonNull(server.computeOnServer(s->s.overworld().getChunkSource().getChunkNow(62,64)!=null));i++)game.waitTicks(4);
        server.runOnServer(s->{
            var cache=s.overworld().getChunkSource();
            if(cache.getChunkNow(62,64)!=null) throw new AssertionError("chunk still loaded");
            var denied=BuilderServer.run(s,req,token);
            System.out.println("M10 UNLOAD "+denied.report());
            if(cache.getChunkNow(62,64)!=null || denied.report().contains("expir") || denied.report().contains("appliqué"))
                throw new AssertionError(denied.report());
        });
        server.runCommand("tp @a 1024 175 1030");
        game.waitTicks(35);
        var expected=result.ghosts();
        server.runOnServer(s->{
            for(var ghost:expected) {
                var p=ghost.pos();
                if (s.overworld().getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)==null
                    || !s.overworld().getBlockState(p).isAir()) throw new AssertionError(p);
            }
            System.out.println("M10 RELOAD intact="+expected.size());
        });
    }
}
