package fr.guimex.redstoneengineering.client.instruments;

import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.NonNull;
import java.util.concurrent.atomic.AtomicReference;

public final class EdgePhaseJourney implements FabricClientGameTest {
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            server.runCommand("fill -6 160 -6 6 160 6 stone");
            server.runCommand("fill -6 161 -6 6 165 6 air");
            server.runCommand("tp @a 1.5 161 -3.5");
            for(int z:new int[]{0,3}) {
                server.runCommand("setblock 0 161 "+z+" redstone_wire");
                server.runCommand("setblock 1 161 "+z+" repeater[facing=west,delay=2]");
                server.runCommand("setblock 2 161 "+z+" redstone_wire");
            }
            server.runCommand("setblock -1 161 3 repeater[facing=west]");
            game.waitTicks(4);
            var active=new AtomicReference<CircuitSession[]>();
            ServerTickEvents.END_SERVER_TICK.register(s->{
                var sessions=active.get();
                if (sessions!=null && sessions[0].server==s)
                    for (var session:sessions) session.study.sample(session,s.overworld());
            });
            try {
                server.runOnServer(s->{
                    check(Permissions.allowed(Permissions.Right.ADVANCED),"mesure avancée");
                    var sessions=new CircuitSession[2];
                    for(int i=0;i<2;i++) {
                        var a=new BlockPos(0,161,3*i);
                        sessions[i]=new CircuitSession(s,s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension());
                        sessions[i].study.scan(a,a.east(2));
                    }
                    active.set(sessions);
                });
                game.waitTicks(5);
                server.runOnServer(s->{
                    for (var session:active.get()) {
                        var r=session.study.result;
                        check(r!=null && r.graph().delay==4,"trajet "+(r==null?"absent":r.graph().path));
                    }
                    s.overworld().setBlockAndUpdate(new BlockPos(-1,161,0),Blocks.REDSTONE_BLOCK.defaultBlockState());
                    s.overworld().setBlockAndUpdate(new BlockPos(-2,161,3),Blocks.REDSTONE_BLOCK.defaultBlockState());
                });
                game.waitTicks(13);
                server.runOnServer(_->{
                    var direct=active.get()[0].study.result;
                    var staged=active.get()[1].study.result;
                    System.out.println("EDGE PHASE direct="+direct+" staged="+staged);
                    check(!direct.ambiguous() && (direct.observed()==3 || direct.observed()==4),"entrée directe");
                    check(!staged.ambiguous() && staged.observed()==4,"entrée cadencée");
                });
            } finally { active.set(null); }
        }
    }
}
