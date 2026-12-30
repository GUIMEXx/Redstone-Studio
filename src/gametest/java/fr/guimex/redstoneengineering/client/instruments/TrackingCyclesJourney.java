package fr.guimex.redstoneengineering.client.instruments;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.NonNull;

/** Faire varier le groupe actif à chaque cycle, jusqu’à libération de tous les secteurs. */
public final class TrackingCyclesJourney implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            server.runCommand("setblock 0 229 0 glass");
            server.runCommand("tp @a 0.5 230 0.5");
            world.getConnection().waitForChunksRender();
            var session=java.util.Objects.requireNonNull(server.computeOnServer(s->{
                var active=new CircuitSession(s,s.getPlayerList().getPlayers().getFirst().getUUID(),Level.OVERWORLD);
                for(int i=0;i<16;i++){
                    var pos=new BlockPos((i%4-2)*16+8,220,(i/4-2)*16+8);
                    s.overworld().setBlockAndUpdate(pos,Blocks.REDSTONE_BLOCK.defaultBlockState());
                    active.pins.add(new CircuitSession.Pin(pos,Direction.UP));
                }
                return active;
            }));
            var times=new long[1200];
            try {
                for (int cycle=0;cycle<24;cycle++) {
                    int start=cycle*50;
                    server.runOnServer(s->{
                        var range=session.range;
                        range.setRequested(true);
                        for (int i=0;i<50;i++) {
                            int excluded=(start+i)%16;
                            java.util.Arrays.fill(session.disabled,false);
                            session.disabled[excluded]=true;
                            long time=System.nanoTime();
                            range.update(session,s.overworld());
                            times[start+i]=System.nanoTime()-time;
                            for (int j=0;j<16;j++)
                                if(range.follows(session.pins.get(j).pos())==(j==excluded)) throw new AssertionError(start+i);
                        }
                        range.setRequested(false);
                        range.update(session,s.overworld());
                        if(range.active()) throw new AssertionError("release");
                    });
                    game.waitTicks(2);
                }
                java.util.Arrays.sort(times);
                System.out.println("M20 cycles=24 changes=1200 p95us="+times[1139]/1000+" maxUs="+times[1199]/1000);
            } finally { server.runOnServer(_->session.close()); }
        }
    }
}
