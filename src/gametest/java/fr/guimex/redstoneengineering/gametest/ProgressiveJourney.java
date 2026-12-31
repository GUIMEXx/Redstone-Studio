package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.ProgressiveBus;
import fr.guimex.redstoneengineering.builder.ProgressiveBus.*;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import org.jspecify.annotations.NonNull;
import java.util.*;

public final class ProgressiveJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos A=new BlockPos(-150,180,0);
    private static final @NonNull BlockPos B=A.east(300);
    private static volatile ServerTickEvents.@org.jspecify.annotations.Nullable EndTick observer;
    static {
        ServerTickEvents.END_SERVER_TICK.register(s->{
            var active=observer;
            if (active!=null) active.onEndTick(s);
        });
    }

    private static void check(boolean value,String reason) {
        if (!value) throw new AssertionError(reason);
    }

    private static Request request(MinecraftServer server,Tool tool) {
        var config=new Config(32,32,Layout.UP,Layout.UP,2,2,Mode.AUTO,true,true,true,
                new Finish(Material.WOOL,DyeColor.BLUE),Map.<Integer,Finish>of(5,new Finish(Material.CONCRETE,DyeColor.YELLOW)),null,null,false)
                .withMinOutput(2);
        return new Request(server.getPlayerList().getPlayers().getFirst().getUUID(),server.overworld().dimension(),
                A,B,tool,Direction.EAST,1,false,DyeColor.BLUE,tool==Tool.BUS?32:1,true,null,null,"",new Options(0,0,null,null,config));
    }

    private static Status stage() { return Objects.requireNonNull(ProgressiveBus.status()); }

    static void waitPhase(ClientGameTestContext game,Phase target) {
        game.waitFor(_->stage().phase()==target || !stage().active(),1100);
        System.out.println("R06 "+stage());
        check(stage().phase()==target,stage().toString());
    }

    static void prepare(ClientGameTestContext game,TestServerContext server) {
        server.runOnServer(s->{
            var result=BuilderServer.run(s,request(s,Tool.BUS),0);
            check(stage().phase()==Phase.PLAN,result.report());
        });
        waitPhase(game,Phase.READY);
        server.runOnServer(s->{
            check(s.overworld().getBlockState(A.below()).isAir(),"Écriture anticipée");
            ProgressiveBus.control(s,stage().id(),Action.CONFIRM);
        });
        game.waitFor(_->stage().writes()>=64 || !stage().active(),100);
        check(stage().active(),stage().toString());
    }

    private static void undo(MinecraftServer s) { history(s,Tool.UNDO); }

    private static void history(MinecraftServer s,Tool tool) {
        var request=request(s,tool);
        var preview=BuilderServer.run(s,request,0);
        check(preview.token()!=0,preview.report());
        var reply=BuilderServer.run(s,request,preview.token());
        check(reply.report().contains("appliqué"),reply.report());
        System.out.println("R06 "+tool+" "+reply.report());
    }

    private static void controls(ClientGameTestContext game,TestServerContext server) {
        prepare(game,server);
        server.runOnServer(s->ProgressiveBus.control(s,stage().id(),Action.PAUSE));
        int written=stage().writes();
        game.waitTicks(6);
        check(stage().paused() && written==stage().writes(),"Pause");
        System.out.println("R06 PAUSE "+stage());
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        WorkbenchGameTest.click(game,"Routage et bus");
        game.waitTicks(4);
        game.takeScreenshot("route06a-pause");
        WorkbenchGameTest.click(game,"Vitesse · Normale");
        game.waitFor(_->stage().speed()==128,30);
        WorkbenchGameTest.click(game,"Reprendre");
        game.waitFor(_->stage().writes()>written,40);
        WorkbenchGameTest.click(game,"Arrêter et garder les blocs");
        WorkbenchGameTest.click(game,"Confirmer");
        waitPhase(game,Phase.STOPPED);
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitFor(c->c.gui.screen()==null,30);
        int stopped=stage().writes();
        game.waitTicks(4);
        check(stopped==stage().writes(),"Annulation");
        server.runOnServer(s->{
            for(int i=0;i<(stopped+2047)/2048;i++) undo(s);
            check(s.overworld().getBlockState(A.below()).isAir(),"Restauration");
        });
        prepare(game,server);
        // Interrompre au milieu d'une rangée, entre deux sauvegardes.
        var obstacle=A.east(12).above(18);
        server.runOnServer(s->s.overworld().setBlockAndUpdate(obstacle,Blocks.DIAMOND_BLOCK.defaultBlockState()));
        waitPhase(game,Phase.STOPPED);
        server.runOnServer(s->{
            check(stage().message().contains(obstacle.toShortString()) && s.overworld().getBlockState(obstacle).is(Blocks.DIAMOND_BLOCK),
                    "Obstacle "+stage());
            var root=s.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
            try (var files=java.nio.file.Files.newDirectoryStream(root,"re-bus-work-*.json")) {
                var data=java.nio.file.Files.readString(files.iterator().next());
                int saved=com.google.gson.JsonParser.parseString(data.substring(data.indexOf('\n')+1))
                        .getAsJsonObject().get("writes").getAsInt();
                System.out.println("R07J interrupted saved="+saved+" actual="+stage().writes());
                check(saved==stage().writes(),"Journal "+saved+" / "+stage().writes());
            } catch (java.io.IOException error) { throw new AssertionError(error); }
            s.overworld().setBlockAndUpdate(obstacle,Blocks.AIR.defaultBlockState());
            undo(s);
        });
    }

    static void clearObserver() { observer=null; }

    static void power(ClientGameTestContext game,TestServerContext server) {
        power(game,server,A,B);
    }

    static void power(ClientGameTestContext game,TestServerContext server,@NonNull BlockPos a,@NonNull BlockPos b) {
        int[] rise=new int[32];
        server.runOnServer(s->{
            var level=s.overworld();
            int start=s.getTickCount();
            observer=current->{
                if (current!=s) return;
                for(int bit=0;bit<32;bit++) if (rise[bit]==0 &&
                        level.getBlockState(b.above(bit*2)).getValue(RedstoneWireBlock.POWER)>0)
                    rise[bit]=s.getTickCount()-start;
            };
            for(int bit=0;bit<32;bit++) {
                check(level.getBlockState(a.above(bit*2).east(32).below()).is(bit==5?Blocks.CONCRETE.pick(DyeColor.YELLOW):Blocks.WOOL.pick(DyeColor.BLUE)),"Matériau");
                level.setBlockAndUpdate(a.above(bit*2).west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            }
        });
        game.waitTicks(2*stage().delay()+8);
        server.runOnServer(s->{
            observer=null;
            var level=s.overworld();
            System.out.println("R06 RISE "+Arrays.toString(rise)+" power="+level.getBlockState(b).getValue(RedstoneWireBlock.POWER));
            for(int bit=0;bit<32;bit++) {
                check(rise[bit]==2*stage().delay(),"Délai "+bit);
                check(level.getBlockState(b.above(bit*2)).getValue(RedstoneWireBlock.POWER)==stage().power(),"Puissance "+bit);
                if (bit!=5) level.setBlockAndUpdate(a.above(bit*2).west(),Blocks.AIR.defaultBlockState());
            }
        });
        game.waitTicks(2*stage().delay()+8);
        server.runOnServer(s->{
            for(int bit=0;bit<32;bit++) check((s.overworld().getBlockState(b.above(bit*2))
                    .getValue(RedstoneWireBlock.POWER)>0)==(bit==5),"Mélange "+bit);
            System.out.println("R06 BIT 5 OK");
        });
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            int rights=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
                server.runCommand("forceload add -160 -16 159 15");
                server.runCommand("setblock 0 250 0 glass");
                server.runCommand("tp @a 0.5 251 0.5 0 90");
                server.waitFor(s->s.overworld().getChunkSource().getChunkNow(-10,-1)!=null
                        && s.overworld().getChunkSource().getChunkNow(9,0)!=null,400);
                game.waitTicks(20);
                controls(game,server);
                server.runCommand("setblock -45 224 -47 glass");
                server.runCommand("tp @a -44.5 225 -46.5 -49 12");
                game.waitTicks(22);
                game.getInput().pressKey(InputConstants.KEY_F1);
                game.waitTicks(3);
                game.takeScreenshot("route06a-before");
                game.getInput().pressKey(InputConstants.KEY_F1);
                server.runOnServer(s->{
                    var next=BuilderServer.run(s,request(s,Tool.BUS),0);
                    check(stage().phase()==Phase.PLAN,next.report());
                });
                waitPhase(game,Phase.READY);
                game.getInput().pressKey(InputConstants.KEY_F7);
                game.waitForScreen(Panel.class);
                // L’atelier rouvre la dernière page visitée.
                game.waitFor(c->Objects.requireNonNull(c.gui.screen()).children().stream().anyMatch(w->
                        w instanceof net.minecraft.client.gui.components.AbstractWidget button
                                && button.getMessage().getString().equals("Confirmer la construction")),40);
                WorkbenchGameTest.click(game,"Vitesse · Normale");
                game.waitFor(_->stage().speed()==128,30);
                game.takeScreenshot("route06a-ready");
                var base=stage();
                int[] over={0};
                long[] last={base.nanos(),0};
                observer=_ -> {
                    var current=stage();
                    last[1]=Math.max(last[1],current.nanos()-last[0]);
                    if (current.nanos()-last[0]>3_000_000L) over[0]++;
                    last[0]=current.nanos();
                };
                WorkbenchGameTest.click(game,"Confirmer la construction");
                game.getInput().pressKey(InputConstants.KEY_F7);
                game.waitFor(c->c.gui.screen()==null,30);
                waitPhase(game,Phase.DONE);
                observer=null;
                System.out.println("R07G large ticks="+(stage().ticks()-base.ticks())+" ns="+(stage().nanos()-base.nanos())
                        +" peak="+last[1]+" over="+over[0]+" writes="+stage().writes()+" maxWrites="+stage().maxWrites());
                check(stage().writes()==19264 && stage().maxWrites()<=128 && stage().completed()==10,stage().toString());
                game.getInput().pressKey(InputConstants.KEY_F1);
                game.waitTicks(10);
                game.takeScreenshot("route06a-after");
                game.getInput().pressKey(InputConstants.KEY_F1);
                server.runOnServer(s->{
                    undo(s);
                    check(s.overworld().getBlockState(B).isAir(),"Fin conservée");
                    undo(s);
                    check(s.overworld().getBlockState(A.east(256)).isAir(),"Section conservée");
                    history(s,Tool.REDO);
                    history(s,Tool.REDO);
                });
                game.waitTicks(4);
                power(game,server);
            } finally {
                observer=null;
                server.runCommand("forceload remove -160 -16 159 15");
                game.waitTicks(4);
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
