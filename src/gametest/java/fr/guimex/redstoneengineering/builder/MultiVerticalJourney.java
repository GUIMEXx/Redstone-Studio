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

import fr.guimex.redstoneengineering.client.workbench.Panel;
import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

public final class MultiVerticalJourney implements FabricClientGameTest {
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
        final @NonNull BlockPos a,b;
        final int width,pitch;
        final Config cfg;
        final Slices slices=new Slices();
        final int[] front,delay;
        long total,peak;
        int steps,start,previous;
        boolean built;
        Rig(int x,int y,int z,int height,int width,int pitch) {
            a=new BlockPos(x,y,z);
            b=a.above(height);
            this.width=width;
            this.pitch=pitch;
            front=new int[width];
            delay=new int[width];
            cfg=new Config(width,32,Layout.RIGHT,Layout.RIGHT,pitch,2,Mode.AUTO,true,true,true,
                    new Finish(Material.WOOL,DyeColor.BLUE),
                    Map.of(0,new Finish(Material.CONCRETE,DyeColor.RED),1,new Finish(Material.WOOL,DyeColor.LIME)),
                    null,null,false).withMinOutput(2);
        }
        List<Ghost> confirmed;
        void build(MinecraftServer s) {
            if (confirmed!=null) {
                var status=Objects.requireNonNull(ProgressiveBus.status());
                if (status.active()) return;
                if (status.phase()!=ProgressiveBus.Phase.DONE || status.writes()!=confirmed.size())
                    throw new AssertionError(status);
                ProgressiveBus.control(s,status.id(),ProgressiveBus.Action.CLOSE);
                verifyBlocks(s,confirmed);
                return;
            }
            var level=s.overworld();
            var r=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),level.dimension(),a,b,Tool.BUS,
                    Direction.EAST,1,false,DyeColor.BLUE,width,true,null,null,"",new Options(0,0,null,null,cfg));
            long t=System.nanoTime();
            var preview=slices.advance(()->BuilderServer.run(s,r,0));
            long us=(System.nanoTime()-t)/1000;
            total+=us;
            peak=Math.max(peak,us);
            steps++;
            if (preview==null) return;
            System.out.println("R07D A="+a+" B="+b+" slices="+steps+" totalUs="+total+" peakUs="+peak+" "+preview.report());
            if (preview.token()==0 || !preview.contacts().isEmpty()) throw new AssertionError(preview.report()+preview.contacts());
            var ghosts=preview.ghosts();
            for (var g:ghosts) if (!level.getBlockState(g.pos()).isAir()) throw new AssertionError(g);
            t=System.nanoTime();
            var reply=BuilderServer.run(s,r,preview.token());
            if (ProgressiveBus.status()!=null) {
                if (ProgressiveBus.status().phase()!=ProgressiveBus.Phase.PLAN) throw new AssertionError(reply.report());
                confirmed=ghosts;
                return;
            }
            if (!reply.report().contains("appliqué")) throw new AssertionError(reply.report());
            verifyBlocks(s,ghosts);
        }
        void verifyBlocks(MinecraftServer s,List<Ghost> ghosts) {
            var level=s.overworld();
            int glass=0,repeaters=0;
            for (var g:ghosts) {
                var state=level.getBlockState(g.pos());
                int bit=Math.floorDiv(g.pos().getZ()-a.getZ()+1,pitch);
                if (g.output()!=null) {
                    delay[bit]+=state.getValue(RepeaterBlock.DELAY);
                    repeaters++;
                } else if (!g.low()) {
                    if (state.is(Blocks.STAINED_GLASS.pick(cfg.finish(bit).color()))) glass++;
                    else if (state!=BusWorld.block(cfg.finish(bit))) throw new AssertionError(g+" "+state);
                }
            }
            System.out.println("R07D glass="+glass+" repeaters="+repeaters+" delay="+Arrays.toString(delay));
            if ((glass>0)!=(a.getY()<b.getY()) || delay[0]==0 || Arrays.stream(delay).distinct().count()!=1)
                throw new AssertionError(b);
            built=true;
        }
        void progressive(ClientGameTestContext game,TestServerContext server) {
            server.runOnServer(s->{
                var r=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension(),a,b,
                        Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,width,true,null,null,"",
                        new Options(0,0,null,null,cfg,Set.of(),Pins.EMPTY,true));
                var reply=BuilderServer.run(s,r,0);
                if (ProgressiveBus.status()==null) throw new AssertionError(reply.report());
            });
            waitPhase(game,ProgressiveBus.Phase.READY);
            long id=Objects.requireNonNull(ProgressiveBus.status()).id();
            server.runOnServer(s->{
                ProgressiveBus.control(s,id,ProgressiveBus.Action.SPEED);
                ProgressiveBus.control(s,id,ProgressiveBus.Action.CONFIRM);
            });
            game.waitTicks(4);
            server.runOnServer(s->ProgressiveBus.control(s,id,ProgressiveBus.Action.PAUSE));
            int writes=Objects.requireNonNull(ProgressiveBus.status()).writes();
            game.waitTicks(4);
            if (writes==0 || writes!=Objects.requireNonNull(ProgressiveBus.status()).writes()) throw new AssertionError("pause");
            server.runOnServer(s->ProgressiveBus.control(s,id,ProgressiveBus.Action.RESUME));
            waitPhase(game,ProgressiveBus.Phase.DONE);
            var status=Objects.requireNonNull(ProgressiveBus.status());
            System.out.println("R07D progressive pause="+writes+" "+status);
            if (status.writes()!=2*status.cells() || status.maxWrites()>128) throw new AssertionError(status);
            server.runOnServer(s->{
                for (int i=0;i<width;i++) {
                    var from=a.south(i*pitch);
                    for (var p:BlockPos.betweenClosed(from.west(4).below(),b.south(i*pitch).east(4))) {
                        var state=s.overworld().getBlockState(Objects.requireNonNull(p));
                        if (state.is(Blocks.REPEATER)) delay[i]+=state.getValue(RepeaterBlock.DELAY);
                    }
                    if (delay[i]!=status.delay()) throw new AssertionError("retard "+i);
                }
                ProgressiveBus.control(s,id,ProgressiveBus.Action.CLOSE);
            });
            built=true;
        }

        private void waitPhase(ClientGameTestContext game,ProgressiveBus.Phase phase) {
            for (int i=0;i<500;i++) {
                var status=Objects.requireNonNull(ProgressiveBus.status());
                if (status.phase()==phase) return;
                if (status.phase()==ProgressiveBus.Phase.STOPPED) throw new AssertionError(status);
                game.waitTicks(1);
            }
            throw new AssertionError(ProgressiveBus.status());
        }

        void drive(MinecraftServer s,int mask) {
            start=s.getTickCount();
            Arrays.fill(front,-1);
            for (int i=0;i<width;i++)
                s.overworld().setBlockAndUpdate(a.south(i*pitch).west(),
                        ((mask&(1<<i))!=0?Blocks.REDSTONE_BLOCK:Blocks.AIR).defaultBlockState());
        }
        void tick(MinecraftServer s,int mask) {
            for (int i=0;i<width;i++) {
                boolean on=(mask&(1<<i))!=0;
                boolean active=power(s.overworld(),b.south(i*pitch))>0;
                if (on==active && front[i]==-1) front[i]=s.getTickCount()-start;
                if (active!=on && front[i]>=0) front[i]=-2;
            }
        }
        void verify(MinecraftServer s,int mask) {
            int[] outputs=new int[width];
            for (int i=0;i<width;i++) outputs[i]=power(s.overworld(),b.south(i*pitch));
            System.out.println("R07D "+b+" mask="+Integer.toHexString(mask)+" B="+Arrays.toString(outputs)+" GT="+Arrays.toString(front));
            int first=-1;
            for (int i=0;i<width;i++) {
                boolean on=(mask&(1<<i))!=0;
                if (on?outputs[i]<cfg.minOutput():outputs[i]!=0) throw new AssertionError("power "+i);
                if (((mask^previous)&(1<<i))!=0) {
                    if (first<0) first=front[i];
                    if (front[i]!=first || Math.abs(front[i]-2*delay[i])>1) throw new AssertionError("delay "+i);
                } else if (front[i]>1 || front[i]<0) throw new AssertionError("coupling "+i);
            }
            previous=mask;
        }
    }

    private static void settings(ClientGameTestContext game) {
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click(game,"Routage et bus");
        click(game,"Bus");
        click(game,"Paramètres avancés");
        for (String label:List.of("Automatique","Escalier","Escalier compact")) {
            click(game,"Montée · "+label);
            click(game,"Descente · "+label);
        }
        game.waitTicks(5);
        game.takeScreenshot("R07D-settings");
        click(game,"Montée · Escalier en verre");
        click(game,"Descente · Spirale");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitFor(c->c.gui.screen()==null,30);
    }

    private static void photo(ClientGameTestContext game,TestServerContext server,String camera,String name) {
        server.runCommand("tp @a "+camera);
        game.waitTicks(16);
        game.takeScreenshot("R07D-"+name);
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
                var stations=List.of(new Rig(-26,178,-10,42,8,2),new Rig(-6,220,-12,-42,8,3),new Rig(24,178,-31,42,32,2));
                for (var rig:stations) {
                    if (rig.width==32) rig.progressive(game,server);
                    for (int i=0;i<80 && !rig.built;i++) {
                        server.runOnServer(rig::build);
                        game.waitTicks(1);
                    }
                    if (!rig.built) throw new AssertionError("Construction inachevée");
                }
                server.runCommand("gamemode spectator @a");
                for (int on:new int[]{0,0x55555555,0xaaaaaaaa,-1,0,1,0}) {
                    server.runOnServer(s->{
                        stations.forEach(r->r.drive(s,on));
                        observer=current->{ if (current==s) stations.forEach(r->r.tick(s,on)); };
                    });
                    game.waitTicks(18);
                    server.runOnServer(s->stations.forEach(r->r.verify(s,on)));
                    if (on==-1) {
                        photo(game,server,"-45 205 35 -153 10","8-up");
                        photo(game,server,"-20 204 38 -160 9","8-down");
                        photo(game,server,"77 210 22 113 12","32");
                    }
                }
                game.getInput().pressKey(InputConstants.KEY_F1);
                server.runCommand("gamemode creative @a");
                server.runCommand("tp @a 0.5 245 0.5 0 90");
                game.waitTicks(5);
                settings(game);
            } finally {
                observer=null;
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
