package fr.guimex.redstoneengineering.client.workbench;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.NonNull;

/** Répéteur isolé, sans verrou, soumis à une impulsion de huit ticks. */
final class RepeaterDemo extends AbstractWidget {
    static final class Playback {
        private long start;
        private int frame, angle;
        private boolean playing;

        int tick() {
            return playing ? (int)((System.nanoTime()-start)/300_000_000L%20) : frame;
        }
        void toggle() {
            if (playing) frame=tick();
            else start=System.nanoTime()-frame*300_000_000L;
            playing=!playing;
        }
        boolean playing() { return playing; }
        void step() { frame=(tick()+1)%20; playing=false; }
        void rotate() { angle=(angle+1)%4; }
    }

    private final Playback playback;
    private final int delay;

    RepeaterDemo(int width, int rt, Playback playback) {
        super(0,0,width,78,Component.literal("IN → OUT  +" + rt*2 + " GT"));
        this.playback=playback;
        delay=rt*2;
    }

    private static boolean high(int t) { return t>=0 && t<8; }

    @Override protected void extractWidgetRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
        int x=getX(), y=getY(), tick=playback.tick();
        g.fill(x,y,x+getWidth(),y+78,0xff141719);
        int a=playback.angle;
        int dx=switch(a) { case 0,3 -> 1; default -> -1; };
        int dy=a<2 ? 1 : -1;
        int cx=x+42, cy=y+42;
        // Projection isométrique. Les deux torches sont peintes du fond vers l'avant.
        box(g,cx,cy,34,6,0xffc7c3bb,0xff888580,0xff77746f);
        for (int i=-11;i<=11;i++)
            g.fill(cx+i*dx-2,cy+i*dy/2-1,cx+i*dx+3,cy+i*dy/2+2,0xff862d28);
        for (int k=0;k<2;k++) {
            boolean input=(k==0)==(dy>0);
            int pos=input ? 2-delay*2 : 11;
            int tx=cx+pos*dx, ty=cy+pos*dy/2;
            boolean on=high(tick-(input?0:delay));
            box(g,tx,ty-13,4,13,0xffd0ac83,0xffa27752,0xff654b36);
            box(g,tx,ty-19,7,6,on?0xffffe39b:0xff9c4440,on?0xffff6450:0xff692321,on?0xffdd3724:0xff491514);
        }
        var font=Minecraft.getInstance().font;
        int left=x+82, unit=Math.max(2,(getWidth()-88)/20);
        g.text(font,tick+" GT",x+5,y+4,0xffffbf72);
        for (int row=0;row<2;row++) {
            int offset=row*delay, base=y+32+row*32;
            int color=row==0 ? 0xff67e8c9 : 0xff95caff;
            g.text(font,(row==0?"IN ":"OUT ")+(high(tick-offset)?1:0),left,base-26,color);
            for (int i=0;i<20;i++) {
                int px=left+i*unit, py=base-(high(i-offset)?12:0);
                g.fill(px,py,px+unit,py+1,color);
                if (i==offset || i==offset+8) g.fill(px,base-12,px+1,base+1,color);
            }
            int mark=left+tick*unit+unit/2;
            g.fill(mark,base-14,mark+1,base+3,0xffffbf72);
        }
    }

    private static void box(GuiGraphicsExtractor g,int cx,int cy,int radius,int height,int top,int left,int right) {
        for (int i=1-radius;i<radius;i++) {
            int x=cx+i, half=(radius-Math.abs(i))/2;
            g.fill(x,cy-half,x+1,cy+half+1,top);
            g.fill(x,cy+half+1,x+1,cy+half+height+1,i<0?left:right);
        }
    }

    @Override protected void updateWidgetNarration(@NonNull NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }
}
