package fr.guimex.redstoneengineering.gametest;

import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.builder.BusCopy;
import fr.guimex.redstoneengineering.builder.ProgressiveBus;
import net.minecraft.client.gui.components.EditBox;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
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

public final class BranchJourney implements FabricClientGameTest {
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

    private static Request request(MinecraftServer s,BlockPos a,BlockPos b,Config cfg) {
        return new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension(),
                a,b,Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,cfg.width(),true,null,null,"",
                new Options(0,0,null,null,cfg));
    }

    private static int power(ServerLevel level,@NonNull BlockPos pos) {
        return level.getBlockState(pos).getValue(RedstoneWireBlock.POWER);
    }

    private static void source(ServerLevel level,@NonNull BlockPos pos,boolean on) {
        level.setBlockAndUpdate(pos,(on?Blocks.REDSTONE_BLOCK:Blocks.AIR).defaultBlockState());
    }

    private static void safety(MinecraftServer server) {
        var a=new BlockPos(-24,180,0);
        var b=a.east(48);
        var c=a.east(18).north(14);
        var cfg=new Config(1,32,Layout.UP,Layout.UP,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),c,null,false);
        var r=request(server,a,b,cfg);
        var level=server.overworld();
        level.setBlockAndUpdate(c,Blocks.DIAMOND_BLOCK.defaultBlockState());
        var occupied=BuilderServer.run(server,r,0);
        check(occupied.token()==0 && level.getBlockState(c).is(Blocks.DIAMOND_BLOCK),occupied.report());
        source(level,c,false);
        for(var port:List.of(a.west(),b.east(),c.north(),c.east())) {
            level.setBlockAndUpdate(port.below(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(port,Blocks.REDSTONE_WIRE.defaultBlockState());
        }
        var risk=BuilderServer.run(server,r,0);
        check(risk.token()==0 && level.getBlockState(c).isAir() && level.getBlockState(c.east()).is(Blocks.REDSTONE_WIRE),risk.report());
        source(level,c.east(),false);
        source(level,c.east().below(),false);
        var intentional=BuilderServer.run(server,r,0);
        check(intentional.token()!=0 && intentional.contacts().isEmpty(),intentional.report());
        System.out.println("R05 SAFE occupied="+occupied.report()+" lateral="+risk.report()+" ports=OK");
        for(var port:List.of(a.west(),b.east(),c.north())) {
            source(level,port,false);
            source(level,port.below(),false);
        }
    }

    private static void weakFork(ClientGameTestContext game,TestServerContext server) {
        var a=new BlockPos(-24,180,0);
        var b=a.east(48);
        var c=a.north(20);
        server.runOnServer(s->{
            var level=s.overworld();
            for(int i=1;i<=12;i++) {
                level.setBlockAndUpdate(a.west(i).below(),Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(a.west(i),Blocks.REDSTONE_WIRE.defaultBlockState());
            }
            source(level,a.west(13),true);
        });
        game.waitTicks(5);
        server.runOnServer(s->{
            check(power(s.overworld(),a.west())==4,"Entrée faible");
            var cfg=new Config(1,32,Layout.UP,Layout.UP,2,2,Mode.SHORT,true,true,true,
                    new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),c,null,false);
            var r=request(s,a,b,cfg);
            var preview=BuilderServer.run(s,r,0);
            check(preview.token()!=0 && preview.contacts().isEmpty(),preview.report());
            var result=BuilderServer.run(s,r,preview.token());
            if (ProgressiveBus.status()==null) check(result.report().contains("appliqué"),result.report());
            else check(ProgressiveBus.status().phase()==ProgressiveBus.Phase.PLAN,result.report());
        });
        awaitBuild(game,server);
        game.waitTicks(18);
        server.runOnServer(s->{
            var level=s.overworld();
            System.out.println("R05 WEAK A="+power(level,a)+" B="+power(level,b)+" C="+power(level,c));
            check(power(level,a)==3 && power(level,b)>0 && power(level,c)>0,"Dérivation sur A");
        });
    }

    private static void awaitBuild(ClientGameTestContext game,TestServerContext server) {
        if (ProgressiveBus.status()==null) return;
        game.waitFor(_->!ProgressiveBus.status().active(),500);
        var status=ProgressiveBus.status();
        check(status.phase()==ProgressiveBus.Phase.DONE && status.writes()==status.totalWrites(),status.toString());
        server.runOnServer(s->ProgressiveBus.control(s,status.id(),ProgressiveBus.Action.CLOSE));
    }

    public static void scenario(ClientGameTestContext game,TestServerContext server,int width,String bits,boolean independent) {
        var a=new BlockPos(-24,180,0);
        var b=a.east(48);
        var c=a.east(18).north(width==8?14:34);
        var copy=BusCopy.parse(bits,independent);
        int count=bits.isEmpty()?width:copy.bits().size();
        var cfg=new Config(width,32,Layout.UP,Layout.UP,2,2,Mode.SHORT,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false).withCopy(c,copy).withMinOutput(2);
        var ghosts=new ArrayList<Ghost>();
        int[] delay=new int[2];
        boolean capture=independent && bits.equals("2,5");
        if (capture) {
            server.runCommand("setblock -20 205 -29 glass");
            server.runCommand("tp @a -19.5 206 -28.5 -32 31");
            game.waitTicks(24);
            game.getInput().pressKey(InputConstants.KEY_F1);
            game.waitTicks(3);
            game.takeScreenshot("route05-before");
        }
        server.runOnServer(s->{
            var r=request(s,a,b,cfg);
            long start=System.nanoTime();
            var preview=BuilderServer.run(s,r,0);
            System.out.println("R05 PLAN independent="+independent+" us="+(System.nanoTime()-start)/1000+" "+preview.report());
            check(preview.token()!=0 && preview.contacts().isEmpty() && preview.report().contains(copy.mapping(width)),preview.report());
            var match=java.util.regex.Pattern.compile("B ([0-9]+) RT · C ([0-9]+) RT").matcher(preview.report());
            check(match.find(),preview.report());
            for(int i=0;i<2;i++) delay[i]=2*Integer.parseInt(match.group(i+1));
            if(!independent || bits.isEmpty()) check((delay[0]!=delay[1])==independent,preview.report());
            ghosts.addAll(preview.ghosts());
            check(ghosts.size()==ghosts.stream().map(g->g.pos()).distinct().count(),"Double placement");
            var result=BuilderServer.run(s,r,preview.token());
            if (ProgressiveBus.status()==null) check(result.report().contains("appliqué"),result.report());
            else check(ProgressiveBus.status().phase()==ProgressiveBus.Phase.PLAN,result.report());
        });
        awaitBuild(game,server);
        int wait=Math.max(delay[0],delay[1])+5;
        game.waitTicks(wait);
        var ports=new ArrayList<BlockPos>();
        for(int i=0;i<width;i++) ports.add(b.above(2*i));
        for(int i=0;i<count;i++) ports.add(c.above(2*i));
        for(boolean on:new boolean[]{true,false}) {
            int[] edge=new int[ports.size()],power=new int[ports.size()];
            Arrays.fill(edge,-1);
            server.runOnServer(s->{
                int start=s.getTickCount();
                observer=current->{
                    if(current!=s) return;
                    for(int i=0;i<edge.length;i++) if(edge[i]<0 && (power(s.overworld(),Objects.requireNonNull(ports.get(i)))>0)==on)
                        edge[i]=current.getTickCount()-start;
                };
                for(int i=0;i<width;i++) source(s.overworld(),a.west().above(2*i),on);
            });
            game.waitTicks(wait);
            if (capture && on) {
                game.waitTicks(10);
                game.takeScreenshot("route05-after");
                game.getInput().pressKey(InputConstants.KEY_F1);
            }
            server.runOnServer(s->{
                observer=null;
                for(int i=0;i<edge.length;i++) power[i]=power(s.overworld(),Objects.requireNonNull(ports.get(i)));
                System.out.println("R05 on="+on+" ticks="+Arrays.toString(edge)+" power="+Arrays.toString(power));
                for(int i=0;i<edge.length;i++) {
                    check(edge[i]==delay[i<width?0:1],"Timing "+i+" "+Arrays.toString(delay));
                    check(on?power[i]>=2:power[i]==0,"Power "+i);
                }
            });
        }
        for(int bit=0;bit<width;bit++) {
            int active=bit;
            server.runOnServer(s->source(s.overworld(),a.west().above(2*active),true));
            game.waitTicks(wait);
            server.runOnServer(s->{
                for(int i=0;i<ports.size();i++) {
                    boolean expected=i<width?i==active:i-width==copy.slot(active);
                    int value=power(s.overworld(),Objects.requireNonNull(ports.get(i)));
                    check(expected?value>=2:value==0,"A"+active+" → "+i+" = "+value);
                }
                source(s.overworld(),a.west().above(2*active),false);
            });
        }
        game.waitTicks(wait);
        for(boolean reverse:new boolean[]{true,false}) {
            var injector=reverse?c.north():b.east().above(2*(bits.isEmpty()?0:copy.bits().getFirst()));
            server.runOnServer(s->source(s.overworld(),injector,true));
            game.waitTicks(wait);
            server.runOnServer(s->{
                var level=s.overworld();
                check(power(level,reverse?c:injector.west())>0,"Injection");
                for(int i=0;i<width;i++) check(power(level,a.above(i*2))==0,"Retour sur A");
                for(int i=0;i<(reverse?width:count);i++) check(power(level,(reverse?b:c).above(i*2))==0,"Retour B/C");
                source(level,injector,false);
            });
            game.waitTicks(wait);
        }
        server.runOnServer(s->{
            for(var ghost:ghosts.reversed()) source(s.overworld(),ghost.pos(),false);
            System.out.println("R05 OK one-hot="+width+" reverse=2 blocks="+ghosts.size());
        });
    }

    private static void menu(ClientGameTestContext game) {
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        for (var label:List.of("Routage et bus","Bus","Paramètres avancés","Bus vertical · 8 bits gris","Choisir la sortie C"))
            WorkbenchGameTest.click(game,label);
        game.runOnClient(c->Objects.requireNonNull(c.gui.screen()).children().stream().filter(EditBox.class::isInstance)
                .<EditBox>map(EditBox.class::cast).findFirst().orElseThrow().setValue("2,5"));
        WorkbenchGameTest.click(game,"Synchro · globale");
        WorkbenchGameTest.scrollTo(game,w->w.getMessage().getString().equals("Synchro · par sortie"));
        game.waitTicks(3);
        game.takeScreenshot("route05-copy-fr");
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"en_us");
        game.runOnClient(c->((Panel)Objects.requireNonNull(c.gui.screen())).refresh());
        WorkbenchGameTest.scrollTo(game,w->w.getMessage().getString().equals("Sync · per output"));
        game.waitTicks(3);
        game.takeScreenshot("route05-copy-en");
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
                server.runOnServer(BranchJourney::safety);
                for(boolean independent:new boolean[]{true,false}) {
                    scenario(game,server,8,"",independent);
                    scenario(game,server,8,"2,5",independent);
                }
                scenario(game,server,8,"5",false);
                scenario(game,server,16,"0,3,5,12",true);
                weakFork(game,server);
                server.runCommand("tp @a 0.5 230 0.5 0 90");
                game.waitTicks(24);
                menu(game);
            } finally {
                observer=null;
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
