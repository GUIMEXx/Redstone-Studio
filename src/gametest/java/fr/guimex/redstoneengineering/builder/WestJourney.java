package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import java.util.*;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import org.jspecify.annotations.NonNull;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import fr.guimex.redstoneengineering.builder.ProgressiveBus.*;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest;
import fr.guimex.redstoneengineering.gametest.BranchJourney;
import fr.guimex.redstoneengineering.gametest.WorkbenchGameTest;

public final class WestJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos A=new BlockPos(-12,57,12),B=new BlockPos(-7,104,13);
    private static final @NonNull BlockPos NEAR=new BlockPos(-5,104,16);
    private static void setup(MinecraftServer s,int stage) {
        var world=s.overworld();
        if (stage==1 || stage==2) for (int i=0;i<8;i++) for (var port:List.of(A.west(i*2),B.west(i*2)))
            world.setBlockAndUpdate(stage==1?port.below():port,(stage==1?Blocks.WOOL.pick(DyeColor.BLUE):Blocks.REDSTONE_WIRE).defaultBlockState());
        if (stage==4) {
            world.setBlockAndUpdate(A.west(14).south(4),Blocks.STONE.defaultBlockState());
            for (int i=0;i<8;i++) {
                var out=B.west(2*i).south();
                world.setBlockAndUpdate(out.below(),Blocks.STONE.defaultBlockState());
                world.setBlockAndUpdate(out,Blocks.REDSTONE_WIRE.defaultBlockState());
            }
        }
        if (stage==3) {
            world.setBlockAndUpdate(NEAR.below(),Blocks.STONE.defaultBlockState());
            world.setBlockAndUpdate(NEAR.east(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            world.setBlockAndUpdate(NEAR,Blocks.REDSTONE_WIRE.defaultBlockState());
        }
    }

    private static final class Bench {
        final Slices slices=new Slices();
        Result result;
        Request request;
        void step(MinecraftServer s) {
            if (request==null) {
                var cfg=new Config(8,32,Layout.WEST,Layout.WEST,2,2,Mode.AUTO,true,true,true,
                        new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
                request=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension(),A,B,
                        Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,8,true,null,null,"",new Options(0,0,null,null,cfg));
            }
            result=slices.advance(()->BuilderServer.run(s,request,0));
            if (result!=null) System.out.println("R07F steps="+slices.steps()+" expanded="+slices.expanded()+
                    " searchUs="+slices.searchNanos()/1000+" previewUs="+slices.previewNanos()/1000+
                    " peakUs="+slices.peakNanos()/1000+" over="+slices.overruns()+" "+result.report());
        }
    }

    private static volatile ServerTickEvents.@org.jspecify.annotations.Nullable EndTick observer;
    static {
        ServerTickEvents.END_SERVER_TICK.register(s->{
            var active=observer;
            if (active!=null) active.onEndTick(s);
        });
    }

    private static int power(MinecraftServer s,@NonNull BlockPos p) {
        return s.overworld().getBlockState(p).getValue(RedstoneWireBlock.POWER);
    }

    private static final class Meter {
        int start,mask;
        final int[] front=new int[8];
        void drive(MinecraftServer s,int value) {
            start=s.getTickCount();
            mask=value;
            Arrays.fill(front,-1);
            observer=current->{if (current==s) tick(s);};
            for (int i=0;i<8;i++) s.overworld().setBlockAndUpdate(A.west(i*2).south(),
                    ((mask&(1<<i))!=0?Blocks.REDSTONE_BLOCK:Blocks.AIR).defaultBlockState());
        }
        void tick(MinecraftServer s) {
            for (int i=0;i<8;i++) {
                boolean on=(mask&(1<<i))!=0;
                if ((power(s,B.west(i*2))>0)==on) {
                    if (front[i]<0) front[i]=s.getTickCount()-start;
                } else if (front[i]>=0) throw new AssertionError("transient "+i);
            }
        }
        void verify(MinecraftServer s) {
            observer=null;
            int[] outputs=new int[8];
            for (int i=0;i<8;i++) outputs[i]=power(s,B.west(i*2));
            System.out.println("R07F mask="+mask+" outputs="+Arrays.toString(outputs)+" GT="+Arrays.toString(front));
            if (power(s,NEAR)!=15 || !s.overworld().getBlockState(A.west(14).south(4)).is(Blocks.STONE)) throw new AssertionError("neighbor");
            for (int i=0;i<8;i++) {
                boolean on=(mask&(1<<i))!=0;
                if (power(s,B.west(i*2).south())!=Math.max(0,outputs[i]-1) || (outputs[i]>0)!=on || front[i]<0 || (mask==85 || mask==0) && (front[i]!=front[0] || front[i]==0))
                    throw new AssertionError("bit "+i);
            }
        }
    }

    private static void photo(ClientGameTestContext game,TestServerContext server,String camera,String name) {
        server.runCommand("tp @a "+camera);
        game.waitTicks(24);
        game.takeScreenshot("R07G-"+name);
    }

    private static Status stage() { return Objects.requireNonNull(ProgressiveBus.status()); }

    private static void waitPhase(ClientGameTestContext game,Phase phase) {
        game.waitFor(_->stage().phase()==phase || !stage().active(),400);
        if (stage().phase()!=phase) throw new AssertionError(stage());
    }

    private static void control(TestServerContext server,Action action) {
        server.runOnServer(s->ProgressiveBus.control(s,stage().id(),action));
    }

    private static void start(TestServerContext server,Bench bench) {
        server.runOnServer(s->{
            long t=System.nanoTime();
            var done=BuilderServer.run(s,bench.request,bench.result.token());
            System.out.println("R07G confirmUs="+(System.nanoTime()-t)/1000+" "+done.report());
            if (stage().phase()!=Phase.PLAN || stage().writes()!=0) throw new AssertionError(done.report());
        });
    }

    private static void protect(ClientGameTestContext game,TestServerContext server,Bench bench) {
        start(server,bench);
        game.waitFor(_->stage().writes()>=64 || !stage().active(),200);
        control(server,Action.PAUSE);
        var changed=A.south().below();
        server.runOnServer(s->{
            if (!s.overworld().getBlockState(changed).is(Blocks.WOOL.pick(DyeColor.BLUE))) throw new AssertionError(changed);
            s.overworld().setBlockAndUpdate(changed,Blocks.DIAMOND_BLOCK.defaultBlockState());
        });
        control(server,Action.REVIEW_RESTORE);
        waitPhase(game,Phase.STOPPED);
        server.runOnServer(s->{
            var r=bench.request;
            var undo=new Request(r.owner(),r.dimension(),A,B,Tool.UNDO,Direction.EAST,1,false,DyeColor.BLUE,1,true,null,null,"",r.options());
            if (!s.overworld().getBlockState(changed).is(Blocks.DIAMOND_BLOCK)
                    || BuilderServer.run(s,undo,0).token()!=0) throw new AssertionError("manual change");
            s.overworld().setBlockAndUpdate(changed,Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState());
            var preview=BuilderServer.run(s,undo,0);
            if (preview.token()==0 || !BuilderServer.run(s,undo,preview.token()).report().contains("appliqué"))
                throw new AssertionError(preview.report());
            System.out.println("R07G manual change protected, undo OK");
        });
        control(server,Action.CLOSE);
    }

    private static int suspend(ClientGameTestContext game,TestServerContext server,Bench bench) {
        start(server,bench);
        game.waitFor(_->stage().writes()>=950 || !stage().active(),250);
        control(server,Action.PAUSE);
        int n=stage().writes();
        game.waitTicks(4);
        if (n!=stage().writes() || !stage().paused()) throw new AssertionError(stage());
        control(server,Action.RESUME);
        game.waitFor(_->stage().writes()>n,20);
        control(server,Action.PAUSE);
        return stage().writes();
    }

    private static void restore(ClientGameTestContext game,TestServerContext server,int saved) {
        game.waitFor(_->ProgressiveBus.status()!=null,120);
        if (stage().phase()!=Phase.RECOVER || stage().writes()!=saved) throw new AssertionError(stage());
        control(server,Action.CHECK);
        waitPhase(game,Phase.READY);
        control(server,Action.CONFIRM);
        game.waitFor(_->stage().writes()>saved || !stage().active(),40);
        control(server,Action.PAUSE);
        control(server,Action.REVIEW_RESTORE);
        waitPhase(game,Phase.RESTORE_READY);
        control(server,Action.RESTORE);
        waitPhase(game,Phase.DONE);
        server.runOnServer(s->{
            if (stage().writes()!=0 || !s.overworld().getBlockState(A.south()).isAir()
                    || !s.overworld().getBlockState(A.south().below()).isAir() || power(s,NEAR)!=15)
                throw new AssertionError(stage());
            System.out.println("R07G pause resume reload="+saved+" restore OK");
        });
        control(server,Action.CLOSE);
    }

    private static void build(ClientGameTestContext game,TestServerContext server,Bench bench) {
        start(server,bench);
        waitPhase(game,Phase.BUILD);
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        WorkbenchGameTest.click(game,"Routage et bus");
        game.waitFor(_->stage().writes()>600 || !stage().active(),150);
        game.takeScreenshot("R07G-progression");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitFor(c->c.gui.screen()==null,30);
        waitPhase(game,Phase.DONE);
        System.out.println("R07G built "+stage());
        if (stage().writes()!=1584 || stage().maxWrites()>64 || stage().ticks()<25) throw new AssertionError(stage());
        var meter=new Meter();
        for (int mask:new int[]{170,85,255,0}) {
            server.runOnServer(s->meter.drive(s,mask));
            game.waitTicks(42);
            server.runOnServer(meter::verify);
            if (mask==255) {
                game.getInput().pressKey(InputConstants.KEY_F1);
                server.runCommand("gamemode spectator @a");
                server.runCommand("setblock -12 115 12 air");
                server.runCommand("time set noon");
                server.runCommand("weather clear");
                photo(game,server,"22 81 33 130 1","ensemble");
                photo(game,server,"-6 71 24 141 36","A");
                photo(game,server,"-3 116 21 142 30","B");
                game.getInput().pressKey(InputConstants.KEY_F1);
            }
        }
    }

    private static Bench preview(ClientGameTestContext game,TestServerContext server,int stage) {
        server.runOnServer(s->setup(s,stage));
        var bench=new Bench();
        for (int i=0;i<650 && bench.result==null;i++) {
            server.runOnServer(bench::step);
            game.waitTicks(1);
        }
        if (bench.result==null) throw new AssertionError("budget");
        if (bench.result.token()==0 || !bench.result.contacts().isEmpty() || bench.slices.expanded()!=0)
            throw new AssertionError(bench.result.report());
        server.runOnServer(s->{
            if (bench.result.ghosts().isEmpty() || !s.overworld().getBlockState(A.south()).isAir()
                    || !s.overworld().getBlockState(A.north()).isAir()) throw new AssertionError("preview");
        });
        return bench;
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        int rights=Permissions.selected();
        try {
            TestWorldSave save;
            int count;
            try (var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
                save=world.getWorldSave();
                var server=world.getServer();
                world.getConnection().waitForChunksRender();
                game.waitFor(_->Workbench.labAccess(),80);
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
                server.runCommand("tp @a -12 119 12");
                game.waitTicks(25);
                for (int y=54;y<=114;y+=10) server.runCommand("fill -34 "+y+" -24 -2 "+(y+9)+" 48 air");
                server.runCommand("setblock -12 115 12 glass");
                server.runCommand("tp @a -11.5 116 12.5");
                game.waitTicks(15);
                preview(game,server,0);
                protect(game,server,preview(game,server,1));
                preview(game,server,2);
                count=suspend(game,server,preview(game,server,3));
            }
            try (var world=save.open()) {
                var server=world.getServer();
                world.getConnection().waitForChunksRender();
                game.waitFor(_->Workbench.labAccess(),80);
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                restore(game,server,count);
                build(game,server,preview(game,server,4));
                control(server,Action.CLOSE);
                server.runCommand("gamemode creative @a");
                server.runCommand("tp @a -11.5 116 12.5");
                game.waitTicks(6);
                BranchJourney.scenario(game,server,8,"2,5",false);
            }
        } finally {
            observer=null;
            if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
        }
    }
}
