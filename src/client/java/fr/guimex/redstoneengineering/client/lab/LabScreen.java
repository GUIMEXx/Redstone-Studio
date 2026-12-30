package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.client.workbench.Navigation;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;
import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Navigation sans déclencher les actions de validation des écrans ROM. */
abstract class LabScreen extends Screen implements Navigation.Page {
    LabScreen(@NonNull Component title) { super(title); }

    @Override public boolean canResume() { return Workbench.labAccess(); }

    private int mouseX, mouseY;

    protected final void pointer(int x,int y) { mouseX=x; mouseY=y; }

    private void reveal(GuiGraphicsExtractor g,String value,int x,int y,int room,int height) {
        if (value!=null && mouseX>=x && mouseX<x+room && mouseY>=y && mouseY<y+height)
            g.setTooltipForNextFrame(font,Component.literal(value),mouseX,mouseY);
    }

    protected final void caption(GuiGraphicsExtractor g,String value,int x,int y,int room,int color) {
        if (room<=0 || value==null) return;
        String shown=value;
        if (font.width(value)>room) {
            reveal(g,value,x,y,room,10);
            int spare=room-font.width("…");
            shown=spare<0 ? "" : font.plainSubstrByWidth(value,spare)+"…";
        }
        g.text(font,shown,x,y,color,false);
    }

    /** Marque la coupure de la dernière ligne et rend toute la consigne accessible. */
    protected final int instructions(GuiGraphicsExtractor g,String value,int x,int y,int room,int count,int step,int color) {
        if (count<=0 || room<=0 || value==null) return y;
        var lines=font.split(Component.literal(value),room);
        if (lines.size()>count) {
            reveal(g,value,x,y,room,count*step);
            int mark=font.width("…");
            if (room>mark) {
                lines=font.split(Component.literal(value),room-mark);
                g.text(font,"…",x+room-mark,y+(count-1)*step,color,false);
            }
        }
        for (int i=0;i<Math.min(lines.size(),count);i++,y+=step)
            g.text(font,java.util.Objects.requireNonNull(lines.get(i)),x,y,color,false);
        return y;
    }

    protected final void navigation() {
        nav(8,22,"‹",tr("Retour","Back"),Industrial.Style.PLAIN,this::onClose);
        nav(32,15,tr("Accueil","Home"),tr("Accueil","Home"),Industrial.Style.HOME,Navigation::home);
        nav(49,15,"×",tr("Masquer","Hide")+" · "+Workbench.menuKey(),Industrial.Style.PLAIN,
                () -> Navigation.hide(this));
    }

    private void nav(int x,int width,@NonNull String text,@NonNull String hint,Industrial.Style style,Runnable action) {
        var control=new Industrial.Control(font,x,7,width,18,text,action,style,false,ItemStack.EMPTY);
        control.setTooltip(Tooltip.create(Component.literal(hint)));
        addRenderableWidget(control);
    }
}
