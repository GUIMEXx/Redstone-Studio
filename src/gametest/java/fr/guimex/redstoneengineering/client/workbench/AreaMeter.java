package fr.guimex.redstoneengineering.client.workbench;

import static java.util.Objects.requireNonNull;
import fr.guimex.redstoneengineering.workbench.ProjectArea;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

public final class AreaMeter {
    public static void measure(ClientGameTestContext game) {
        for(int x:new int[]{2,45}) {
            var eye=game.computeOnClient(mc->requireNonNull(mc.player).getEyePosition());
            var box=new ProjectArea.Box("test",x,224,-8,16,16,16);
            var scan=game.computeOnClient(mc->new AreaPanel.Scan(mc.level,requireNonNull(eye),box));
            double[] times=new double[16];
            for(int i=0;i<times.length;i++) {
                boolean last=i==15;
                times[i]=requireNonNull(game.computeOnClient(mc->{
                    long start=System.nanoTime();
                    if(scan.advance(mc.level,requireNonNull(eye))!=last) throw new AssertionError("budget");
                    if(last && scan.finish().cells().length()!=4096) throw new AssertionError("size");
                    return (System.nanoTime()-start)/1e6;
                }));
                game.waitTicks(1);
            }
            System.out.println("M10 SLICED x="+x+" ms="+java.util.Arrays.toString(times));
            game.runOnClient(mc->{
                var cancelled=new AreaPanel.Scan(mc.level,requireNonNull(eye),box);
                cancelled.advance(mc.level,requireNonNull(eye));
                try { cancelled.advance(mc.level,eye.add(1,0,0)); throw new AssertionError("movement"); }
                catch(IllegalArgumentException ex) { if(!"moved".equals(ex.getMessage())) throw ex; }
                try { cancelled.finish(); throw new AssertionError("partial"); }
                catch(IllegalStateException expected) { }
            });
        }
    }
}
