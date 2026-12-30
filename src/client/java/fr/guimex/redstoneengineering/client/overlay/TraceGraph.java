package fr.guimex.redstoneengineering.client.overlay;

import fr.guimex.redstoneengineering.client.instruments.InstrumentTools.ScopeView;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Objects;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Tracé en escalier, même fenêtre temporelle pour toutes les voies. */
public final class TraceGraph {
    private static final int[] INK={0xFFFFBD78,0xFF75E2CA,0xFF91BEFF,0xFFFF95BB};
    private TraceGraph() {}

    public static int colorCount() { return INK.length; }

    public static String colorName(int color) {
        return switch (color) {
            case 0 -> tr("Cuivre","Copper");
            case 1 -> tr("Turquoise","Teal");
            case 2 -> tr("Bleu","Blue");
            case 3 -> tr("Rose","Pink");
            default -> throw new IllegalArgumentException("color");
        };
    }

    private static int first(ScopeView s,int mode) {
        return mode==0?s.selected():s.selected()/4*4;
    }

    private static int count(ScopeView s,int mode) {
        return mode==0?1:Math.min(4,s.names().size()-first(s,mode));
    }

    private static int spacing(int width,int mode) { return mode==2?30:width<124?17:21; }

    public static int height(ScopeView s,int mode,int width) {
        return 15+count(s,mode)*spacing(width,mode);
    }

    public static void draw(GuiGraphicsExtractor g,ScopeView s,int x,int y,int width,int mode) {
        var font=Minecraft.getInstance().font;
        var d=s.timeline();
        int cursor=s.frames().size()-1;
        String header=(s.held()?tr("Figé","Paused"):tr("Oscillo","Scope"))+"  ×"+s.zoom();
        if (!s.held() && fr.guimex.redstoneengineering.client.instruments.InstrumentTools.limited())
            header += tr(" · réduit"," · reduced");
        g.text(font,font.plainSubstrByWidth(header,width),x+1,y+2,Industrial.COPPER,false);
        if (cursor<0) return;
        int gutter=Math.min(width/3,mode==2?68:46);
        int capacity=Math.max(1,(width-gutter)/s.zoom());
        boolean centered=s.held() && cursor<d.size()-1;
        int offset=centered ? cursor-capacity/2 : d.size()-capacity;
        int start=Math.max(0,offset);
        int end=Math.min(d.size(),offset+capacity);
        int step=spacing(width,mode);
        int amplitude=step-(mode==2?7:6);
        int origin=x+width-(offset+capacity-start)*s.zoom();
        for (int row=0;row<count(s,mode);row++) {
            int i=first(s,mode)+row, color=INK[s.colors().get(i)], bottom=y+12+(row+1)*step-3;
            int current=s.disabled(i) ? -1 : d.get(cursor).level(i);
            String label=Objects.requireNonNull(s.names().get(i));
            if (!label.equals("P"+(i+1))) label=(i+1)+" "+label;
            String name=font.plainSubstrByWidth(label,gutter-15);
            g.text(font,name,x+1,bottom-amplitude/2-3,color,false);
            g.text(font,current<0?"?":""+current,x+gutter-14,bottom-amplitude/2-3,Industrial.TEXT,false);
            g.fill(x+gutter,bottom-amplitude,x+width,bottom+1,0x8B101213);
            g.fill(x+gutter,bottom,x+width,bottom+1,0xFF454A4C);
            for (int j=start;j<end;j++) {
                int left=origin+(j-start)*s.zoom();
                var f=d.get(j);
                int v=f.level(i);
                if (f.tick%10==0) g.fill(left,bottom-amplitude,left+1,bottom+1,0x764F585D);
                if (j>0 && f.skippedAfter(d.get(j-1))) g.fill(left,bottom-amplitude,left+1,bottom+1,0xFFFF705D);
                if (v<0) g.fill(left,bottom-amplitude,left+s.zoom(),bottom+1,0xB2623432);
                else {
                    int prev=j>start && f.follows(d.get(j-1),i)?d.get(j-1).level(i):v;
                    int a=bottom-prev*amplitude/15,b=bottom-v*amplitude/15;
                    if (a!=b) g.fill(left,Math.min(a,b),left+1,Math.max(a,b)+1,color);
                    g.fill(left,b,left+s.zoom(),b+1,color);
                }
                if (centered && j==cursor) g.fill(left,bottom-amplitude-2,left+1,bottom+2,0xCCFFFFFF);
                if (f.tick==s.markA() || f.tick==s.markB()) g.fill(left,bottom-amplitude-2,left+1,bottom+2,
                        f.tick==s.markA()?0xFFFFDF65:0xFFF29CEA);
            }
        }
    }
}
