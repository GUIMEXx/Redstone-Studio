package fr.guimex.redstoneengineering.builder;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest;
import java.util.*;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import org.jspecify.annotations.NonNull;

public final class VerticalJourney implements FabricClientGameTest {
    private static volatile ServerTickEvents.@org.jspecify.annotations.Nullable EndTick observer;
    static {
        ServerTickEvents.END_SERVER_TICK.register(s->{
            var active=observer;
            if (active!=null) active.onEndTick(s);
        });
    }

    private static int power(ServerLevel level,@NonNull BlockPos p) {
        return level.getBlockState(p).getValue(RedstoneWireBlock.POWER);
    }

    private static final class Rig {
        final @NonNull BlockPos a,b,neighbor;
        final boolean up;
        int delay,start,front;
        List<@NonNull Ghost> ghosts=List.of();
        Rig(boolean up) {
            this.up=up;
            a=new BlockPos(up?0:30,up?180:222,0);
            b=a.offset(9,up?42:-42,6);
            neighbor=b.atY(203);
        }
        final Slices slices=new Slices();
        long total,peak;
        int steps;
        boolean built;
        void build(MinecraftServer s) {
            if (built) return;
            var level=s.overworld();
            if (steps==0) {
                level.setBlockAndUpdate(a.below(),Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState());
                level.setBlockAndUpdate(b.below(),Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState());
                level.setBlockAndUpdate(b,Blocks.REDSTONE_WIRE.defaultBlockState());
                for (int dx=-3;dx<=3;dx++) for (int dz=-3;dz<=3;dz++)
                    level.setBlockAndUpdate(neighbor.offset(dx,-1,dz),Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(neighbor,Blocks.REDSTONE_WIRE.defaultBlockState());
            }
            var cfg=new Config(1,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.AUTO,true,true,true,
                    new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false).withMinOutput(3);
            var r=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),level.dimension(),a,b,Tool.BUS,
                    Direction.EAST,1,false,DyeColor.BLUE,1,true,null,null,"",new Options(0,0,null,null,cfg));
            long t=System.nanoTime();
            var preview=slices.advance(()->BuilderServer.run(s,r,0));
            long us=(System.nanoTime()-t)/1000;
            total+=us;
            peak=Math.max(peak,us);
            steps++;
            if (preview==null) return;
            built=true;
            System.out.println("R07C A="+a+" B="+b+" slices="+steps+" totalUs="+total+" peakUs="+peak+" "+preview.report());
            if (preview.token()==0 || !preview.contacts().isEmpty()) throw new AssertionError(preview.report()+preview.contacts());
            ghosts=preview.ghosts();
            for (var g:ghosts) if (!level.getBlockState(g.pos()).isAir()) throw new AssertionError(g);
            t=System.nanoTime();
            var reply=BuilderServer.run(s,r,preview.token());
            if (!reply.report().contains("appliqué")) throw new AssertionError(reply.report());
            System.out.println("R07C build us="+(System.nanoTime()-t)/1000+" edits="+ghosts.size());
            int glass=0;
            for (var g:ghosts) {
                var state=level.getBlockState(g.pos());
                if (g.output()!=null) {
                    delay+=state.getValue(RepeaterBlock.DELAY);
                    System.out.println("R07C relay "+g.pos());
                } else if (!g.low()) {
                    if (state.is(Blocks.STAINED_GLASS.pick(DyeColor.BLUE))) glass++;
                    else if (!state.is(Blocks.WOOL.pick(DyeColor.BLUE))) throw new AssertionError(g);
                }
            }
            System.out.println("R07C glass="+glass+" delay="+delay);
            if ((glass>0)!=up || delay==0 || power(level,b)!=0) throw new AssertionError(b);
        }
        void drive(MinecraftServer s,boolean on) {
            start=s.getTickCount();
            front=-1;
            s.overworld().setBlockAndUpdate(a.west(),(on?Blocks.REDSTONE_BLOCK:Blocks.AIR).defaultBlockState());
        }
        void tick(MinecraftServer s,boolean on) {
            if (front<0 && (power(s.overworld(),b)>0)==on) front=s.getTickCount()-start;
        }
        void verify(MinecraftServer s,boolean on) {
            var level=s.overworld();
            int output=power(level,b);
            System.out.println("R07C "+b+" on="+on+" output="+output+" frontGT="+front+" neighbor="+power(level,neighbor));
            if (power(level,neighbor)!=0 || (on?output<3:output!=0) || Math.abs(front-2*delay)>1)
                throw new AssertionError(b+" front="+front);
            for (var g:ghosts) if (g.low()) {
                var state=level.getBlockState(g.pos());
                boolean active=state.is(Blocks.REPEATER)?state.getValue(RepeaterBlock.POWERED):power(level,g.pos())>0;
                if (on!=active) throw new AssertionError(g);
            }
        }
    }

    private static void photo(ClientGameTestContext game,TestServerContext server,String camera,String name) {
        server.runCommand("tp @a "+camera);
        game.waitTicks(16);
        game.takeScreenshot("R07C-"+name);
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            int rights=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
                server.runCommand("setblock 0 244 0 glass");
                server.runCommand("tp @a 0.5 245 0.5 0 90");
                server.runCommand("time set noon");
                server.runCommand("weather clear");
                game.waitTicks(35);
                game.getInput().pressKey(InputConstants.KEY_F1);
                var stations=List.of(new Rig(true),new Rig(false));
                for (var rig:stations) {
                    for (int i=0;i<80 && !rig.built;i++) {
                        server.runOnServer(rig::build);
                        game.waitTicks(1);
                    }
                    if (!rig.built) throw new AssertionError("Construction inachevée");
                }
                server.runCommand("gamemode spectator @a");
                for (boolean on:new boolean[]{true,false}) {
                    server.runOnServer(s->{
                        stations.forEach(r->r.drive(s,on));
                        observer=current->{ if (current==s) stations.forEach(r->r.tick(s,on)); };
                    });
                    game.waitTicks(32);
                    server.runOnServer(s->stations.forEach(r->r.verify(s,on)));
                    photo(game,server,"-17 203 35 -146 6",on?"on":"off");
                    if (on) {
                        photo(game,server,"-6 202 11 -148 15","glass");
                        photo(game,server,"4 226 12 -138 27","arrival");
                    }
                }
            } finally {
                observer=null;
                game.getInput().pressKey(InputConstants.KEY_F1);
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
