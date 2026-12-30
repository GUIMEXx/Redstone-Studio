package fr.guimex.redstoneengineering.client.instruments;

import static java.util.Objects.requireNonNull;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import java.util.Arrays;

public final class SamplingMeter {
    private static volatile CircuitSession current;
    public static void measure(ClientGameTestContext game,TestServerContext server) {
        long[] times=new long[540];
        int[] index={0};
        ServerTickEvents.END_SERVER_TICK.register(s->{
            var active=current;
            if(active!=null && active.server==s && index[0]<times.length) {
                long t=System.nanoTime();
                active.sample();
                times[index[0]++]=System.nanoTime()-t;
            }
        });
        server.runOnServer(s->{
            var session=new CircuitSession(s,s.getPlayerList().getPlayers().getFirst().getUUID(),Level.OVERWORLD);
            for(int i=0;i<16;i++){
                var pos=new BlockPos((i%4-2)*16+8,220,(i/4-2)*16+8);
                s.overworld().setBlockAndUpdate(pos,Blocks.REDSTONE_BLOCK.defaultBlockState());
                session.pins.add(new CircuitSession.Pin(pos,Direction.UP));
            }
            current=session;
        });
        try {
            for(int k=0;k<120 && requireNonNull(server.computeOnServer(_->index[0]))<540;k++) game.waitTicks(8);
            server.runOnServer(s->{
                var session=current;
                var frames=session.trace.snapshot();
                long missed=frames.stream().filter(f->f.level(0)<0).count();
                long held=session.pins.stream().filter(pin->session.range.follows(pin.pos())).count();
                Arrays.sort(times);
                System.out.println("M10 PROBES samples="+index[0]+" history="+frames.size()+" unknownFirst="+missed+
                    " held="+held+" p50us="+times[270]/1000+" p95us="+times[513]/1000+" maxUs="+times[539]/1000+" mspt="+s.getAverageTickTimeNanos()/1e6);
                if(index[0]!=540 || held!=16 || frames.size()!=512) throw new AssertionError("probes");
            });
        } finally {
            server.runOnServer(s->{var session=current;current=null;session.range.release(s.overworld());});
        }
    }
}
