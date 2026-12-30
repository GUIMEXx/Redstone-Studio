package fr.guimex.redstoneengineering.client.builder;

import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.wrench.WrenchItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;

import static fr.guimex.redstoneengineering.client.builder.Wrench.Mode;
import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Un choix revient au jeu. La pose et la confirmation restent des gestes distincts. */
final class WrenchPalette extends Screen {
    private final Runnable inspect, instruments, diagnostics;
    private int x,y;
    private final java.util.List<Integer> draft=new java.util.ArrayList<>(Wrench.wheel);
    private boolean editing,failed;

    private void pick(int slot) {
        if (!editing) { Wrench.select(Mode.BUILD,slot); return; }
        if (!draft.remove(Integer.valueOf(slot))) draft.add(slot);
        failed=false;
        rebuildWidgets();
    }

    WrenchPalette(Runnable inspect,Runnable instruments,Runnable diagnostics) {
        super(Component.literal(tr("Multiclé","Wrench")));
        this.inspect=inspect;
        this.instruments=instruments;
        this.diagnostics=diagnostics;
    }

    private void choice(int left,int top,int span,@NonNull String name,boolean selected,Runnable action) {
        addRenderableWidget(new Industrial.Control(font,x+left,y+top,span,18,name,action,
                Industrial.Style.TAB,selected,ItemStack.EMPTY));
    }

    @Override protected void init() {
        x=(width-278)/2;
        y=(height-212)/2;
        choice(251,3,19,"×",false,this::onClose);
        if (editing) {
            choice(8,28,128,tr("Tout retirer","Clear all"),false,()->{draft.clear();failed=false;rebuildWidgets();});
            choice(142,28,128,tr("Tout choisir","Select all"),false,()->{draft.clear();draft.addAll(Wrench.catalogue);failed=false;rebuildWidgets();});
        } else {
            choice(142,3,103,tr("Ma molette","My wheel"),false,()->{editing=true;rebuildWidgets();});
        }
        if (!editing) for (var mode:Mode.values()) {
            int i=mode.ordinal();
            choice(8+i%3*88,24+i/3*20,86,mode.title(),Wrench.mode==mode,()->Wrench.select(mode,-1));
        }
        for (int i=0;i<WrenchItem.PARTS.size();i++) {
            int slot=i;
            var stack=WrenchItem.PARTS.get(i).getDefaultInstance();
            var button=addRenderableWidget(new Industrial.Control(font,x+9+i%9*29,y+79+i/9*24,27,22,"",
                    ()->pick(slot),Industrial.Style.TAB,
                    editing?draft.contains(i):Wrench.mode==Mode.BUILD && Wrench.index==i,stack));
            button.setMessage(stack.getHoverName());
            button.setTooltip(Tooltip.create(stack.getHoverName()));
        }
        if (editing) {
            choice(8,185,128,tr("Annuler","Cancel"),false,this::onClose);
            if (!draft.isEmpty()) choice(142,185,128,tr("Enregistrer","Save"),true,()->failed=!Wrench.saveWheel(draft));
            return;
        }
        for(int i=0;i<8;i++) {
            int slot=i;
            choice(8+i*33,142,31,i==0?tr("Fil","Wire"):""+(i+1),
                    Wrench.mode==Mode.ROUTE && Wrench.bus==i,()->Wrench.select(Mode.ROUTE,slot));
        }
        choice(8,185,86,tr("Inspecteur","Inspector"),false,inspect);
        choice(96,185,86,tr("Instruments","Instruments"),false,instruments);
        choice(184,185,86,tr("Diagnostic","Diagnostics"),false,diagnostics);
    }

    @Override public void tick() {
        if (!Wrench.equipped(Minecraft.getInstance())) onClose();
    }

    @Override public void extractBackground(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
        if (Industrial.blur) extractBlurredBackground(g);
        Industrial.frame(g,x,y,278,212,96);
        g.text(font,title.getString(),x+9,y+8,Industrial.COPPER,false);
        if (editing) {
            g.text(font,tr("Ma molette · ordre de sélection","My wheel · selection order"),x+9,y+54,Industrial.COPPER,false);
            g.text(font,tr("Clique sur une pièce pour l’ajouter ou la retirer.","Click a part to add or remove it."),x+9,y+66,Industrial.TEXT,false);
            for (int i=0;i<draft.size();i++)
                g.item(WrenchItem.PARTS.get(draft.get(i)).getDefaultInstance(),x+10+i%13*20,y+130+i/13*18);
            String msg=failed?tr("Enregistrement impossible.","Could not save your list."):draft.isEmpty()
                    ?tr("Choisis au moins une pièce.","Select at least one part.")
                    :draft.size()+" / "+Wrench.catalogue.size()+tr(" · Maj + molette pour le mode"," · Shift + scroll for modes");
            g.text(font,msg,x+9,y+170,Industrial.COPPER,false);
            return;
        }
        g.text(font,tr("Composants","Parts"),x+9,y+67,Industrial.COPPER,false);
        g.text(font,tr("Routage · fils du bus","Routing · bus lines"),x+9,y+130,Industrial.COPPER,false);
        g.text(font,tr("Clic gauche · départ A   Clic droit · arrivée B et aperçu","Left-click · start A   Right-click · end B and preview"),x+9,y+167,Industrial.DIM,false);
    }

    @Override public boolean isPauseScreen() { return false; }
}
