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
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest;
import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.world.phys.BlockHitResult;

public final class CalculationJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos A=new BlockPos(0,170,0),B=A.offset(9,64,6);

    private static void setup(MinecraftServer s,boolean wall) {
        var level=s.overworld();
        for (int i=0;i<8;i++) {
            var a=A.south(i*2);
            var b=B.south(i*2);
            level.setBlockAndUpdate(a.below(),Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState());
            level.setBlockAndUpdate(b.below(),Blocks.WOOL.pick(DyeColor.BLUE).defaultBlockState());
            if (wall) level.setBlockAndUpdate(b,Blocks.REDSTONE_WIRE.defaultBlockState());
        }
        if (wall) for (int x=-16;x<=58;x++) for (int z=-32;z<=48;z++)
            level.setBlockAndUpdate(new BlockPos(x,202,z),Blocks.STONE.defaultBlockState());
    }

    private static final class Bench {
        final Slices slices=new Slices();
        int n,over;
        long total,peak;
        boolean done;
        void step(MinecraftServer s) {
            var cfg=new Config(8,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.AUTO,true,true,true,
                    new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false);
            var r=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension(),A,B,
                    Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,8,true,null,null,"",new Options(0,0,null,null,cfg));
            long t=System.nanoTime();
            var result=slices.advance(()->BuilderServer.run(s,r,0));
            long us=(System.nanoTime()-t)/1000;
            total+=us;
            peak=Math.max(peak,us);
            n++;
            if (us>3000) over++;
            done=result!=null;
            if (done || n%25==0) System.out.println("R07E ticks="+n+" totalUs="+total+" peakUs="+peak+" over="+over+
                    " expanded="+slices.expanded()+" searchUs="+slices.searchNanos()/1000+" previewUs="+slices.previewNanos()/1000+
                    " "+(result==null?"pending":result.report()));
        }
    }

    private static volatile ServerTickEvents.@org.jspecify.annotations.Nullable EndTick observer;
    static {
        ServerTickEvents.END_SERVER_TICK.register(s->{
            var active=observer;
            if (active!=null) active.onEndTick(s);
        });
    }

    private static void target(ClientGameTestContext game,TestServerContext server,@NonNull BlockPos p,String name) {
        server.runCommand("tp @a "+(p.getX()+0.5)+" "+p.getY()+" "+(p.getZ()+0.5)+" 0 90");
        game.waitFor(c->c.hitResult instanceof BlockHitResult hit && (hit.getBlockPos().equals(p)
                || hit.getBlockPos().equals(p.below())),80);
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        if (name.equals("A")) click(game,"Routage et bus");
        click(game,"Zone");
        click(game,"Fixer "+name);
        game.waitTicks(4);
    }

    private static boolean shown(Minecraft c,String label) {
        return c.gui.screen() instanceof Panel p && p.children().stream().anyMatch(w->
                w instanceof AbstractWidget button && button.getMessage().getString().equals(label));
    }

    private static final class Meter {
        int start,mask;
        final int[] front=new int[8];
        final int[] mid=new int[8];
        void drive(MinecraftServer s,int value) {
            start=s.getTickCount();
            mask=value;
            Arrays.fill(front,-1);
            Arrays.fill(mid,-1);
            observer=current->{if (current==s) tick(s);};
            for (int i=0;i<8;i++) s.overworld().setBlockAndUpdate(A.south(i*2).east(),
                    ((mask&(1<<i))!=0?Blocks.REDSTONE_BLOCK:Blocks.AIR).defaultBlockState());
        }
        int power(MinecraftServer s,@NonNull BlockPos p) {
            var state=s.overworld().getBlockState(p);
            if (state.is(Blocks.REPEATER)) return state.getValue(RepeaterBlock.POWERED)?15:0;
            return state.getValue(RedstoneWireBlock.POWER);
        }
        void tick(MinecraftServer s) {
            for (int i=0;i<8;i++) {
                boolean on=(mask&(1<<i))!=0;
                if (front[i]<0 && (power(s,B.south(i*2))>0)==on) front[i]=s.getTickCount()-start;
                if (mid[i]<0 && (power(s,A.south(i*2).west(24))>0)==on) mid[i]=s.getTickCount()-start;
            }
        }
        void verify(MinecraftServer s) {
            observer=null;
            int[] outputs=new int[8],junctions=new int[8];
            for (int i=0;i<8;i++) {
                outputs[i]=power(s,B.south(i*2));
                junctions[i]=power(s,A.south(i*2).west(24));
            }
            System.out.println("R07E mask="+mask+" outputs="+Arrays.toString(outputs)+" GT="+Arrays.toString(front)
                    +" joints="+Arrays.toString(junctions)+" GT="+Arrays.toString(mid));
            for (int i=0;i<8;i++) {
                boolean on=(mask&(1<<i))!=0;
                if ((outputs[i]>0)!=on || (junctions[i]>0)!=on || front[i]<0 || mid[i]<0
                        || mask==170 && (front[i]!=front[0] || mid[i]!=mid[0])) throw new AssertionError("bit "+i);
            }
        }
    }

    private static void clicks(ClientGameTestContext game,TestServerContext server) {
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
        target(game,server,A,"A");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitFor(c->c.gui.screen()==null,30);
        target(game,server,B,"B");
        click(game,"Bus");
        click(game,"8");
        click(game,"Zone");
        click(game,"Bus · 8 bits");
        game.waitFor(c->shown(c,"Arrêter le calcul"),30);
        game.takeScreenshot("R07E-calcul");
        click(game,"Arrêter le calcul");
        game.waitTicks(4);
        click(game,"Bus · 8 bits");
        game.waitTicks(50);
        game.takeScreenshot("R07E-resultat");
        game.waitFor(c->shown(c,"Construire"),260);
        server.runOnServer(s->{
            for (int i=0;i<8;i++) {
                if (!s.overworld().getBlockState(A.south(i*2)).isAir()
                        || !s.overworld().getBlockState(A.south(i*2).west(24)).isAir()
                        || !s.overworld().getBlockState(B.south(i*2)).is(Blocks.REDSTONE_WIRE)) throw new AssertionError("preview");
            }
            System.out.println("R07E preview intact");
        });
        click(game,"Construire");
        game.waitFor(_->ProgressiveBus.status()!=null && !ProgressiveBus.status().active(),500);
        if (ProgressiveBus.status().phase()!=ProgressiveBus.Phase.DONE) throw new AssertionError(ProgressiveBus.status());
        game.takeScreenshot("R07E-confirmation");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitFor(c->c.gui.screen()==null,30);
        server.runOnServer(_->System.out.println("R07E UI "+BuilderServer.lastCalculation+" confirmNs="+BuilderServer.lastConfirmationNs));
        var meter=new Meter();
        for (int mask:new int[]{85,170,0}) {
            server.runOnServer(s->meter.drive(s,mask));
            game.waitTicks(38);
            server.runOnServer(meter::verify);
            if (mask==170) {
                game.getInput().pressKey(InputConstants.KEY_F1);
                server.runCommand("gamemode spectator @a");
                server.runCommand("tp @a -47 207 55 -146 6");
                game.waitTicks(20);
                game.takeScreenshot("R07E-alimente");
                game.getInput().pressKey(InputConstants.KEY_F1);
            }
        }
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            int rights=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                server.runCommand("setblock 0 244 0 glass");
                server.runCommand("tp @a 0.5 245 0.5 0 90");
                game.waitTicks(35);
                for (boolean wall:new boolean[]{false,true}) {
                    server.runOnServer(s->setup(s,wall));
                    var bench=new Bench();
                    for (int i=0;i<550 && !bench.done;i++) {
                        server.runOnServer(bench::step);
                        game.waitTicks(1);
                    }
                    if (!bench.done) throw new AssertionError("budget");
                }
                try { clicks(game,server); }
                catch (AssertionError | RuntimeException error) {
                    game.takeScreenshot("R07E-blocage");
                    throw error;
                }
            } finally {
                observer=null;
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
