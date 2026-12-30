package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.builder.RomGrid;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;

import java.util.Objects;
import java.util.StringJoiner;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Les changements restent locaux jusqu'à Appliquer. Les listes sont en ordre logique de lecture. */
public final class RomWiringScreen extends LabScreen {
    private static final int TOP=130, STEP=13;
    private final RomReadScreen parent;
    private final long revision=RomGuide.revision();
    private final int paper,ink,accent,highlight;
    private RomGrid draft;
    private boolean attach=RomGuide.attachProfile();
    private final boolean hasProfile=!RomGuide.savedProfile().isEmpty();
    private int tab,first;
    private String a="",b="",message="";

    RomWiringScreen(RomReadScreen parent,RomGrid grid,boolean light) {
        super(Component.literal(tr("Câblage","Wiring")));
        this.parent=parent;
        draft=grid;
        paper=light?0xFFF9F4EB:Industrial.SURFACE;
        ink=light?0xFF152A3B:Industrial.TEXT;
        accent=light?0xFF884009:Industrial.COPPER;
        highlight=light?0xFFDFE8ED:0xFF273C47;
    }

    private boolean available() {
        if (RomGuide.access()==null || revision!=RomGuide.revision()) return false;
        return switch (RomJobs.view().phase()) {
            case IDLE,DONE,RESTORED -> true;
            default -> false;
        };
    }

    @Override public void tick() {
        if (!available()) onClose();
    }

    @Override public void onClose() { minecraft.gui.setScreen(RomGuide.access()==null?null:parent); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {}

    private void button(int x,int y,int w,String text,Industrial.Style style,boolean selected,Runnable action) {
        addRenderableWidget(new Industrial.Control(font,x,y,w,18,Objects.requireNonNull(text),() -> {
            if (!available()) { onClose(); return; }
            message="";
            action.run();
        },style,selected,ItemStack.EMPTY));
    }

    private void field(int x,boolean left) {
        String label=left?"A":"B";
        var box=new EditBox(font,x,69,48,18,Component.literal(label));
        box.setMaxLength(9);
        box.setHint(Component.literal(label));
        box.setValue(Objects.requireNonNull(left?a:b));
        box.setResponder(text -> {
            if (left) a=text; else b=text;
            message="";
        });
        addRenderableWidget(box);
    }

    @Override protected void init() {
        var plain=Industrial.Style.PLAIN;
        navigation();
        button(width-96,7,88,tr("Appliquer","Apply"),Industrial.Style.PRIMARY,false,this::apply);
        int w=(width-12)/3;
        String[] tabs={"Bits",tr("Adresses","Addresses"),tr("Profil","Profile")};
        for (int i=0;i<tabs.length;i++) {
            int index=i;
            button(8+i*w,31,w-4,tabs[i],Industrial.Style.TAB,i==tab,() -> {
                tab=index;
                first=0;
                clearPair();
            });
        }
        if (tab==2) {
            button(8,70,width-16,tr("Inclure les instructions du profil dans la prochaine sauvegarde",
                    "Include profile instructions in the next save"),Industrial.Style.SWITCH,attach,() -> {
                attach=!attach;
                rebuildWidgets();
            });
            return;
        }
        field(8,true);
        field(61,false);
        button(114,69,92,tr("Échanger","Swap"),plain,false,this::swap);
        button(width-106,69,98,tr("Aller à A","Go to A"),plain,false,this::jump);
        button(8,93,w-4,tr("Copier la liste","Copy list"),plain,false,this::copy);
        button(8+w,93,w-4,tr("Coller","Paste"),plain,false,this::paste);
        button(8+2*w,93,w-4,tr("Rétablir","Reset"),plain,false,this::reset);
        first=Math.clamp(first,0,Math.max(0,count()-rows()));
    }

    private void clearPair() {
        a=b="";
        clearFocus();
        rebuildWidgets();
    }

    private int count() { return tab==0 ? draft.width() : draft.capacity(); }
    private int logical(int i) { return tab==0 ? RomGuide.bitNumber(draft.width(),i) : i; }
    private int physical(int i) { return tab==0 ? draft.physicalBit(i) : draft.physicalWord(i); }
    private int rows() { return Math.max(1,(height-42-TOP)/STEP); }

    private int parse(String value) {
        try {
            int n=Integer.parseInt(value);
            if (n>=0 && n<count()) return logical(n);
        } catch (NumberFormatException invalid) {
            // Le même intervalle s'applique à un champ vide ou invalide.
        }
        message=tr("Numéro logique attendu de 0 à ","Expected logical number from 0 to ")+(count()-1)+".";
        return -1;
    }

    private void jump() {
        int i=parse(a);
        if (i>=0) first=Math.clamp(i-rows()/2,0,Math.max(0,count()-rows()));
    }

    private int[] mapping(boolean bits) {
        int[] values=new int[bits?draft.width():draft.capacity()];
        for (int i=0;i<values.length;i++) values[i]=bits?draft.physicalBit(i):draft.physicalWord(i);
        return values;
    }

    private void change(int[] values,int focus) {
        try {
            draft=tab==0 ? draft.remap(values,mapping(false)) : draft.remap(mapping(true),values);
            first=Math.clamp(focus-rows()/2,0,Math.max(0,count()-rows()));
            message=tr("Aperçu mis à jour. Vérifie la position des cases avant d’appliquer.",
                    "Preview updated. Check cell positions before applying.");
            clearPair();
        } catch (IllegalArgumentException ex) {
            message=tr("Câblage incompatible · vérifie les dimensions de la grille.","The wiring doesn't fit. Check the grid dimensions.");
        }
    }

    private void swap() {
        if(a.contains("-")||b.contains("-")) {
            try {
                var swapped=fr.guimex.redstoneengineering.builder.RomSelection.exchange(mapping(tab==0),a,b,tab==0);
                change(swapped,parse(a.split("-")[0]));
            } catch(IllegalArgumentException ex) {
                message=tr("Choisis deux groupes distincts de même taille, par exemple 7-4 et 3-0.","Choose two separate groups of the same size, such as 7-4 and 3-0.");
            }
            return;
        }
        int i=parse(a),j=parse(b);
        if (i<0 || j<0) return;
        if (i==j) { message=tr("Choisis deux numéros différents.","Choose two different numbers."); return; }
        int[] values=mapping(tab==0);
        values[i]=physical(j);
        values[j]=physical(i);
        change(values,i);
    }

    private void copy() {
        var list=new StringJoiner(", ");
        for (int i=0;i<count();i++) list.add(Integer.toString(physical(i)));
        minecraft.keyboardHandler.setClipboard(Objects.requireNonNull(list.toString()));
        message=tr("Liste copiée dans l’ordre des cases du monde.","List copied in the order the cells appear in the world.");
    }

    private void paste() {
        String input=minecraft.keyboardHandler.getClipboard();
        if (input.length()>65536) {
            message=tr("Liste trop longue.","List too long.");
            return;
        }
        String[] fields=input.strip().split("\\s*[,;]\\s*|\\s+",-1);
        if (fields.length!=count()) {
            message=tr("Nombre de valeurs attendu ","Expected value count ")+count()+tr(", reçu ",", received ")+fields.length+".";
            return;
        }
        int[] values=new int[count()];
        boolean[] used=new boolean[count()];
        for (int i=0;i<count();i++) {
            int n;
            try { n=Integer.parseInt(fields[i]); }
            catch (NumberFormatException invalid) { n=-1; }
            if (n<0 || n>=count()) {
                message=tr("Position ","Position ")+(i+1)+tr(" · entier de 0 à "," · integer from 0 to ")+(count()-1)+".";
                return;
            }
            if (used[n]) {
                message=tr("Position ","Position ")+(i+1)+tr(" · valeur en double "," · duplicate value ")+n+".";
                return;
            }
            used[n]=true;
            values[i]=n;
        }
        change(values,0);
    }

    private void reset() {
        int[] values=new int[count()];
        boolean reversed=tab==0 ? draft.reverseBits() : draft.reverseWords();
        for (int i=0;i<count();i++) values[i]=reversed?count()-1-i:i;
        change(values,0);
    }

    private void apply() {
        if (!a.isEmpty() || !b.isEmpty()) {
            message=tr("Clique sur Échanger ou vide les champs A et B avant d’appliquer.",
                    "Click Swap or clear A and B before applying.");
            return;
        }
        try {
            RomGuide.applyWiring(draft,attach);
            onClose();
        } catch (IllegalArgumentException ex) {
            message=RomGuide.error(String.valueOf(ex.getMessage()));
        }
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if (tab==2 || vertical==0) return false;
        first=Math.clamp(first+(vertical<0?3:-3),0,Math.max(0,count()-rows()));
        return true;
    }

    @Override public boolean mouseClicked(@NonNull MouseButtonEvent event,boolean twice) {
        int i=first+(int)(event.y()-TOP)/STEP;
        if (tab!=2 && event.button()==0 && event.x()>=8 && event.x()<width-8
                && event.y()>=TOP && event.y()<TOP+rows()*STEP && i<count()) {
            if (a.isEmpty() || !b.isEmpty()) { a=""+logical(i); b=""; }
            else b=""+logical(i);
            message="";
            clearFocus();
            rebuildWidgets();
            return true;
        }
        return super.mouseClicked(event,twice);
    }

    private void text(GuiGraphicsExtractor g,String value,int x,int y,int max,int color) {
        caption(g,value,x,y,max,color);
    }

    private void paragraph(GuiGraphicsExtractor g,String value,int y,int limit) {
        instructions(g,value,12,y,width-24,(limit-y+2)/11,11,ink);
    }

    @Override public void extractRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
        pointer(mx,my);
        Industrial.frame(g,0,0,width,height,paper,Industrial.EDGE,Industrial.INNER);
        text(g,tr("Câblage","Wiring")+" · "+RomGuide.name(),87,12,width-188,ink);
        if (tab==2) {
            text(g,!hasProfile?tr("Aucun profil enregistré","No saved profile"):
                    tr("Profil enregistré · Assembleur → Profil ROM","Saved profile · Assembler → ROM profile"),9,55,width-18,accent);
            paragraph(g,(attach?tr("Le prochain enregistrement inclura le profil.","The next save will include the profile."):
                    tr("Le prochain enregistrement exclura le profil.","The next save won't include a profile."))+" "+
                    tr("Appliquer règle les repères sans modifier le programme. Pour les garder, clique sur Sauver dans ROM physique. Dans l’assembleur, Profil ROM charge les instructions enregistrées.",
                    "Apply sets markers without changing the program. Click Save in Physical ROM to keep them. In the assembler, ROM profile loads the saved instructions."),98,height-42);
        } else {
            text(g,tr("Saisis deux lignes ou groupes, par exemple 7-4 et 3-0, puis clique sur Échanger.","Enter two lines or groups, such as 7-4 and 3-0, then click Swap."),9,55,width-18,ink);
            String prefix=tab==0?"Bit":"@";
            text(g,prefix+tr(" → Physique"," → Physical"),10,117,108,accent);
            text(g,(tab==0?"@0":"b"+(draft.width()-1))+" · X, Y, Z",123,117,width-132,accent);
            for (int row=0;row<rows() && row+first<count();row++) {
                int i=row+first,y=TOP+row*STEP;
                String label=""+logical(i);
                boolean picked=label.equals(a) || label.equals(b);
                if (picked || my>=y && my<y+STEP) g.fill(8,y,width-8,y+STEP,highlight);
                int address=tab==0?0:i,bit=tab==0?i:0;
                text(g,label+" → "+physical(i),10,y+2,108,picked?accent:ink);
                text(g,draft.at(address,bit).toShortString(),123,y+2,width-132,ink);
                if (draft.mirror() && width>=520)
                    text(g,"↔ @"+draft.partner(address)+" · "+draft.at(draft.partner(address),bit).toShortString(),width/2,y+2,width/2-9,accent);
            }
        }
        g.fill(8,height-40,width-8,height-39,Industrial.EDGE);
        String help=tab==0 ? tr("Liste physique de b","Physical list from b")+(draft.width()-1)+tr(" à b0."," to b0.")
                :tr("Liste physique de @0 à @","Physical list from @0 to @")+(draft.capacity()-1)+".";
        if (tab!=2) help+=tr(" Le départ vaut 0. Sépare les valeurs par des virgules. Rétablir garde le sens du modèle.",
                " Start at 0 and separate values with commas. Reset keeps the layout direction.");
        else help=tr("Aucun bloc modifié.","No blocks changed.");
        paragraph(g,message.isEmpty()?help:message,height-34,height-2);
        super.extractRenderState(g,mx,my,delta);
    }
}
