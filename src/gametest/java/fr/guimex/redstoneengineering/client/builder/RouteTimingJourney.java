package fr.guimex.redstoneengineering.client.builder;

import java.util.Objects;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import org.jspecify.annotations.NonNull;
import java.util.Map;
import java.util.List;
import fr.guimex.redstoneengineering.workbench.Notebook;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import fr.guimex.redstoneengineering.core.Permissions;

public final class RouteTimingJourney implements FabricClientGameTest {
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            int rights=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                game.waitFor(_->Workbench.labAccess(),80);
                try {
                    var path=java.nio.file.Files.createTempDirectory("studio-wheel-").resolve("favorites.json");
                    var selection=List.of(3,0,1);
                    check(Wrench.writeWheel(new Notebook(path),selection),"enregistrement des favoris");
                    check(!Wrench.writeWheel(new Notebook(path),List.of(3,3)),"doublon");
                    check(Wrench.loadWheel(new Notebook(path)).equals(selection),"ordre après réouverture");
                    java.nio.file.Files.deleteIfExists(path);
                    java.nio.file.Files.deleteIfExists(path.getParent());
                } catch(java.io.IOException e) { throw new AssertionError(e); }
                var a=game.computeOnClient(c->Objects.requireNonNull(c.player).blockPosition().offset(-24,35,0));
                var b=a.east(24);
                var d=a.east(51).south(2);
                var cfg=new Config(2,32,Layout.SOUTH,Layout.SOUTH,2,2,Mode.SYNC,true,false,true,
                        new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false,List.<net.minecraft.core.BlockPos>of(d),false,List.of(1,1));
                var ticks=new int[4];
                var active=new java.util.concurrent.atomic.AtomicBoolean(true);
                try {
                    server.runOnServer(s->{
                        var level=s.overworld();
                        var r=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),level.dimension(),a,b,Tool.BUS,
                                Direction.EAST,1,false,DyeColor.BLUE,2,true,null,null,"",new Options(0,0,null,null,cfg));
                        var preview=BuilderServer.run(s,r,0);
                        check(preview.token()!=0,preview.report());
                        var relays=preview.ghosts().stream().filter(g->g.output()!=null).toList();
                        check(relays.size()==4 && relays.stream().filter(g->g.delay()==3).count()==1,"réglage "+relays);
                        var reply=BuilderServer.run(s,r,preview.token());
                        check(reply.report().contains("appliqué"),reply.report());
                        var selected=new java.lang.ref.WeakReference<>(s);
                        ServerTickEvents.END_SERVER_TICK.register(serverTick->{
                            if(!active.get() || serverTick!=selected.get()) return;
                            for(int i=0;i<2;i++) {
                                boolean on=serverTick.overworld().getBlockState(i==0?b:d).getValue(RedstoneWireBlock.POWER)>0;
                                if(on && ticks[i]==0) ticks[i]=serverTick.getTickCount();
                                if(!on && ticks[i]!=0 && ticks[i+2]==0) ticks[i+2]=serverTick.getTickCount();
                            }
                        });
                        for(int i:new int[]{0,2}) level.setBlockAndUpdate(a.west().south(i),Blocks.REDSTONE_BLOCK.defaultBlockState());
                    });
                    game.waitTicks(16);
                    server.runOnServer(s->{
                        for(int i:new int[]{0,2}) s.overworld().setBlockAndUpdate(a.west().south(i),Blocks.AIR.defaultBlockState());
                    });
                    game.waitTicks(16);
                    server.runOnServer(_->{
                        var measured=java.util.Arrays.toString(ticks);
                        System.out.println("Transitions serveur "+measured);
                        check(ticks[0]>0 && ticks[0]==ticks[1] && ticks[2]>ticks[0] && ticks[2]==ticks[3],measured);
                    });
                } finally { active.set(false); }
            } finally {
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
