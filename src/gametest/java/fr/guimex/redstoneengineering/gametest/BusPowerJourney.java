package fr.guimex.redstoneengineering.gametest;

import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.builder.ProgressiveBus;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import org.jspecify.annotations.NonNull;
import java.util.*;

public final class BusPowerJourney implements FabricClientGameTest {
    private static volatile ServerTickEvents.@org.jspecify.annotations.Nullable EndTick observer;
    static {
        ServerTickEvents.END_SERVER_TICK.register(s->{
            var active=observer;
            if (active!=null) active.onEndTick(s);
        });
    }

    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static Config config(int width) {
        return new Config(width,32,Layout.SOUTH,Layout.SOUTH,2,2,Mode.SHORT,true,false,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
    }

    private static Request request(MinecraftServer s,BlockPos a,BlockPos b,Config cfg) {
        return new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension(),
                a,b,Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,cfg.width(),true,null,null,"",
                new Options(0,0,null,null,cfg));
    }

    private static Result build(MinecraftServer s,Request request,String output) {
        var preview=BuilderServer.run(s,request,0);
        System.out.println("R04 PREVIEW "+preview.report()+" contacts="+preview.contacts());
        check(preview.token()!=0 && preview.contacts().isEmpty() && preview.report().contains(output),preview.report());
        var result=BuilderServer.run(s,request,preview.token());
        if (ProgressiveBus.status()==null) check(result.report().contains("appliqué"),result.report());
        else check(ProgressiveBus.status().phase()==ProgressiveBus.Phase.PLAN,result.report());
        return preview;
    }

    private static void dust(ServerLevel level,@NonNull BlockPos p) {
        level.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(p,Blocks.REDSTONE_WIRE.defaultBlockState());
    }

    private static void contacts(MinecraftServer s) {
        var level=s.overworld();
        var a=new BlockPos(-8,200,16);
        var b=a.east(8);
        var r=request(s,a,b,config(1));
        dust(level,a.west());
        dust(level,b.east());
        var clean=BuilderServer.run(s,r,0);
        check(clean.token()!=0 && clean.contacts().isEmpty(),clean.report());
        for (int kind=0;kind<3;kind++) {
            var n=a.north();
            if (kind==0) dust(level,n);
            else {
                if (kind==2) {
                    level.setBlockAndUpdate(n,Blocks.STONE.defaultBlockState());
                    n=n.north();
                }
                level.setBlockAndUpdate(n.below(),Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(n,Objects.requireNonNull(Blocks.REPEATER.defaultBlockState().setValue(DiodeBlock.FACING,Direction.NORTH)));
            }
            var risk=BuilderServer.run(s,r,0);
            System.out.println("R04 CONTACT "+kind+" "+risk.contacts());
            var neighbor=n;
            check(risk.token()!=0 && risk.contacts().stream().anyMatch(c->c.neighbor().equals(neighbor)),risk.report());
            check(risk.contacts().stream().noneMatch(c->c.neighbor().equals(a.west()) || c.neighbor().equals(b.east())),"Port");
            var denied=BuilderServer.run(s,r,risk.token());
            check(denied.report().contains("Des fils risquent") && level.getBlockState(a).isAir(),denied.report());
            level.setBlockAndUpdate(n,Blocks.AIR.defaultBlockState());
        }
    }

    private static void minimumAndLock(MinecraftServer s,@NonNull BlockPos a) {
        var level=s.overworld();
        var b=a.east(8);
        for(int i=0;i<=8;i++) level.setBlockAndUpdate(a.east(i).below(),Blocks.STONE.defaultBlockState());
        var basic=new Config(1,32,Layout.SOUTH,Layout.SOUTH,2,2,Mode.SHORT,true,false,false,
                config(1).base(),Map.of(),null,null,false);
        var automatic=BuilderServer.run(s,request(s,a,b,basic),0);
        check(automatic.token()!=0 && automatic.report().contains("sortie prévue 7")
                && automatic.ghosts().stream().noneMatch(g->g.output()!=null),automatic.report());
        var r=request(s,a,b,basic.withMinOutput(15));
        var lock=b.west().north();
        level.setBlockAndUpdate(lock.below(),Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(lock,Objects.requireNonNull(Blocks.REPEATER.defaultBlockState().setValue(DiodeBlock.FACING,Direction.NORTH)));
        var risk=BuilderServer.run(s,r,0);
        System.out.println("R04 LOCK "+risk.contacts()+" "+risk.report());
        check(risk.token()!=0 && risk.contacts().stream().anyMatch(c->c.wire().equals(b.west()) && c.neighbor().equals(lock)),risk.report());
        var denied=BuilderServer.run(s,r,risk.token());
        check(denied.report().contains("Des fils risquent") && level.getBlockState(b.west()).isAir(),denied.report());
        level.setBlockAndUpdate(lock,Blocks.AIR.defaultBlockState());
        var preview=build(s,r,"sortie prévue 15");
        check(preview.ghosts().stream().anyMatch(g->g.output()!=null && g.pos().equals(b.west())),"Relais de sortie");
        level.setBlockAndUpdate(a.west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
    }

    private static int power(ServerLevel level,@NonNull BlockPos pos) {
        return level.getBlockState(pos).getValue(RedstoneWireBlock.POWER);
    }

    private static void menu(ClientGameTestContext game) {
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        for (var label:List.of("Routage et bus","8","Paramètres avancés","Sortie min. · Auto"))
            WorkbenchGameTest.click(game,label);
        WorkbenchGameTest.scrollTo(game,w->w.getMessage().getString().equals("Sortie min. · 2"));
        game.waitTicks(3);
        game.takeScreenshot("route04-minimum-fr");
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"en_us");
        game.runOnClient(c->((Panel)Objects.requireNonNull(c.gui.screen())).refresh());
        WorkbenchGameTest.scrollTo(game,w->w.getMessage().getString().equals("Min output · 2"));
        game.waitTicks(3);
        game.takeScreenshot("route04-minimum-en");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitFor(c->c.gui.screen()==null,30);
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            int rights=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                server.runCommand("setblock 0 229 0 glass");
                server.runCommand("tp @a 0.5 230 0.5 0 90");
                game.waitTicks(30);
                var a=new BlockPos(-40,200,-4);
                var weak=new BlockPos(0,200,10);
                var forced=new BlockPos(0,200,24);
                var end=List.of(a.east(48),a.south(2).east(80),a.south(4).east(64),a.south(6).east(32));
                int[] rise=new int[4],fall=new int[4];
                server.runOnServer(s->{
                    contacts(s);
                    minimumAndLock(s,forced);
                    var level=s.overworld();
                    for(int i=0;i<12;i++) dust(level,weak.west(i));
                    level.setBlockAndUpdate(weak.west(12),Blocks.REDSTONE_BLOCK.defaultBlockState());
                });
                game.waitTicks(8);
                server.runOnServer(s->{
                    int actual=power(s.overworld(),forced.east(8));
                    System.out.println("R04 MIN auto=7 demandé=15 mesuré="+actual);
                    check(actual==15,"Puissance minimale");
                    check(power(s.overworld(),weak)==4,"Entrée faible");
                    var next=request(s,weak.east(),weak.east(8),config(1));
                    var incoming=BuilderServer.run(s,next,0);
                    check(incoming.token()!=0 && incoming.report().contains("entrée min. 3"),incoming.report());
                    build(s,request(s,weak,weak.east(8),config(1).withMinOutput(12)),"sortie prévue 12");
                    var cfg=new Config(4,32,Layout.SOUTH,Layout.SOUTH,2,2,Mode.SYNC,true,false,true,
                            config(4).base(),Map.of(),null,null,false,end.subList(1,4),false,List.of(1,1,1,1));
                    var preview=build(s,request(s,a,end.getFirst(),cfg),"sortie prévue 15");
                    for(int i=0;i<4;i++) {
                        int z=a.getZ()+2*i;
                        var relays=preview.ghosts().stream().filter(g->g.output()!=null && g.pos().getZ()==z).toList();
                        check(relays.size()==List.of(3,5,4,2).get(i) && relays.stream().mapToInt(g->g.delay()).sum()==5,relays.toString());
                    }
                });
                BranchJourney.awaitBuild(game,server);
                server.runOnServer(s->{
                    int start=s.getTickCount();
                    observer=current->{
                        if(current!=s) return;
                        for(int i=0;i<4;i++) {
                            int value=power(current.overworld(),Objects.requireNonNull(end.get(i)));
                            if (value>0 && rise[i]==0) rise[i]=current.getTickCount()-start;
                        }
                    };
                    for(int i=0;i<4;i++) s.overworld().setBlockAndUpdate(a.west().south(i*2),Blocks.REDSTONE_BLOCK.defaultBlockState());
                });
                game.waitTicks(16);
                server.runOnServer(s->{
                    System.out.println("R04 RISE "+Arrays.toString(rise)+" weak="+power(s.overworld(),weak.east(8)));
                    check(power(s.overworld(),weak.east(8))==12,"Sortie faible");
                    for (int i=0;i<4;i++) check(rise[i]==10 && power(s.overworld(),Objects.requireNonNull(end.get(i)))==15,"Montée "+i);
                    int start=s.getTickCount();
                    observer=current->{
                        if(current!=s) return;
                        for(int i=0;i<4;i++) if (power(current.overworld(),Objects.requireNonNull(end.get(i)))==0 && fall[i]==0)
                            fall[i]=current.getTickCount()-start;
                    };
                    for(int i=0;i<4;i++) s.overworld().setBlockAndUpdate(a.west().south(i*2),Blocks.AIR.defaultBlockState());
                });
                game.waitTicks(16);
                server.runOnServer(_->{
                    System.out.println("R04 FALL "+Arrays.toString(fall));
                    for(int t:fall) check(t==10,Arrays.toString(fall));
                });
                observer=null;
                menu(game);
            } finally {
                observer=null;
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
