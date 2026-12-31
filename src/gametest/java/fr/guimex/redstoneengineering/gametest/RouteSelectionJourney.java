package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.RouteFixture;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import org.jspecify.annotations.NonNull;
import java.util.*;
import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

public final class RouteSelectionJourney implements FabricClientGameTest {
    // Fabric conserve les inscriptions pendant toute la session de test.
    private static volatile ServerTickEvents.@org.jspecify.annotations.Nullable EndTick observer;
    static {
        ServerTickEvents.END_SERVER_TICK.register(server->{
            var current=observer;
            if (current!=null) {
                countTick(server.getTickCount());
                current.onEndTick(server);
            }
        });
    }

    // Compter les appels du banc sur le thread serveur, avant la lecture du signal.
    private static int lastTick=-1, calls;
    private static void countTick(int tick) {
        if (tick!=lastTick) {
            lastTick=tick;
            calls=0;
        }
        calls++;
    }

    private static void menu(ClientGameTestContext game) {
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitForScreen(Panel.class);
        click(game,"Routage et bus");
        click(game,"Bus");
        click(game,"Paramètres avancés");
        cycle(game,"fr",List.of("Auto","Compact","Rapide","Économe","Sync","Passage imposé",
                "Côté imposé","Court","Ordonné","Équilibré"));
        AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"en_us");
        game.runOnClient(c->((Panel)Objects.requireNonNull(c.gui.screen())).refresh());
        cycle(game,"en",List.of("Auto","Compact","Fast","Economy","Sync","Manual waypoint",
                "Fixed side","Short","Ordered","Balanced"));
        game.getInput().pressKey(InputConstants.KEY_F7);
        game.waitFor(c->c.gui.screen()==null,30);
    }

    private static void cycle(ClientGameTestContext game,String language,List<String> labels) {
        for (var mode:Mode.values()) {
            String name="Mode · "+labels.get(mode.ordinal());
            WorkbenchGameTest.scrollTo(game,w->w.getMessage().getString().equals(name));
            game.waitTicks(2);
            game.takeScreenshot("route-mode-"+language+"-"+mode);
            click(game,name);
        }
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            int rights=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                menu(game);
                server.runCommand("tp @a 0.5 220 19.5 180 38");
                game.waitTicks(24);
                var peak=new java.util.concurrent.atomic.AtomicInteger();
                for (var mode:List.of(Mode.FAST,Mode.SHORT,Mode.COMPACT,Mode.ECONOMY,Mode.ORDERED,Mode.BALANCED)) {
                    var a=new BlockPos(-19,200,0);
                    var b=a.east(38);
                    server.runOnServer(s->{
                        var level=s.overworld();
                        for (var p:RouteFixture.corridors(a)) {
                            level.setBlockAndUpdate(Objects.requireNonNull(p),Blocks.AIR.defaultBlockState());
                            level.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());
                        }
                        level.setBlockAndUpdate(new BlockPos(0,214,19),Blocks.STONE.defaultBlockState());
                    });
                    server.runCommand("tp @a 0.5 215 19.5 180 39");
                    game.waitTicks(12);
                    if (mode==Mode.FAST) game.takeScreenshot("route-before");
                    boolean shorter=mode==Mode.SHORT || mode==Mode.COMPACT;
                    int expectedRT=shorter?3:2;
                    var observed=new java.util.concurrent.atomic.AtomicInteger(-1);
                    try {
                        server.runOnServer(s->{
                            var level=s.overworld();
                            var cfg=new Config(1,32,Layout.RIGHT,Layout.RIGHT,2,2,mode,true,false,false,
                                    new Finish(Material.WOOL,DyeColor.PURPLE),Map.of(),null,null,false);
                            var request=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),level.dimension(),
                                    a,b,Tool.BUS,Direction.EAST,1,false,DyeColor.PURPLE,1,true,null,null,"",
                                    new Options(0,0,null,null,cfg));
                            long start=System.nanoTime();
                            var preview=BuilderServer.run(s,request,0);
                            long nanos=System.nanoTime()-start;
                            int cells=preview.ghosts().size();
                            int delay=preview.ghosts().stream().mapToInt(g->g.delay()).sum();
                            long relays=preview.ghosts().stream().filter(g->g.output()!=null).count();
                            System.out.println("ROUTE02 "+mode+" ns="+nanos+" cells="+cells+" relays="+relays+" RT="+delay+" "+preview.report());
                            if (preview.token()==0 || !preview.contacts().isEmpty() || !level.getBlockState(a).isAir())
                                throw new AssertionError(preview.report());
                            if (cells!=(shorter?45:47) || delay!=expectedRT || relays!=expectedRT)
                                throw new AssertionError(mode+" "+preview.report());
                            var result=BuilderServer.run(s,request,preview.token());
                            if (!result.report().contains("appliqué")) throw new AssertionError(result.report());
                            int tick=s.getTickCount();
                            observer=current->{
                                if (current==s && current.overworld().getBlockState(b)
                                        .getValue(RedstoneWireBlock.POWER)>0)
                                    observed.compareAndSet(-1,current.getTickCount()-tick);
                            };
                            level.setBlockAndUpdate(a.west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
                        });
                        game.waitTicks(16);
                        System.out.println("ROUTE02 "+mode+" observedGT="+observed.get());
                        if (observed.get()!=2*expectedRT) throw new AssertionError("Propagation "+mode+" GT="+observed.get());
                        game.takeScreenshot("route-after-"+mode);
                    } finally {
                        observer=null;
                    }
                    server.runOnServer(s->{
                        System.out.println("ROUTE02B "+mode+" appels/tick="+calls);
                        peak.accumulateAndGet(calls,Math::max);
                        s.overworld().setBlockAndUpdate(a.west(),Blocks.AIR.defaultBlockState());
                    });
                    game.waitTicks(12);
                    server.runOnServer(s->{
                        if (s.overworld().getBlockState(b).getValue(RedstoneWireBlock.POWER)!=0)
                            throw new AssertionError("Extinction "+mode);
                    });
                }
                if (peak.get()!=1) throw new AssertionError("Appels END_SERVER_TICK par tick = "+peak.get());
            } finally {
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
