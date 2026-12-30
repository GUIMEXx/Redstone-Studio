package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.builder.RomMemory;
import fr.guimex.redstoneengineering.builder.RomReader;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.lab.RomListing;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Objects;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Relevé indépendant de l'éditeur et du journal de pose. */
public final class RomReadScreen extends LabScreen {
    private final RomScreen parent;
    private final int paper,ink,accent,highlight;
    private RomReader reader;
    private RomMemory memory;
    private RomReader.Result result;
    private RomListing listing;
    private long revision,confirmUntil;
    private int selected,bit,first,ticks;
    private boolean waiting,loaded;
    private String notice="",profile="";
    private static final int TOP=84, STEP=14;

    RomReadScreen(RomScreen parent) {
        super(Component.literal(tr("Lecture ROM","ROM reader")));
        this.parent=parent;
        revision=RomGuide.revision();
        boolean light=parent.lightTheme();
        paper=light?0xFFF9F4EB:Industrial.SURFACE;
        ink=light?0xFF152A3B:Industrial.TEXT;
        accent=light?0xFF884009:Industrial.COPPER;
        highlight=light?0xFFDFE8ED:0xFF273C47;
    }

    public List<String> words() { return result==null?List.of():result.words(); }
    public List<String> lines() { return listing==null?List.of():listing.lines(); }
    public int unread() { return result==null?0:result.unread(); }
    public int anomalies() { return result==null?0:result.anomalies(); }
    public int bitNumber() { return RomGuide.bitNumber(RomGuide.width(),bit); }

    char symbol(int row,int column) {
        if (result==null) return '?';
        char value=words().get(row).charAt(column);
        return value=='?' && !result.unread(row*memory.grid().width()+column)?'!':value;
    }

    String issue(int row,int column) {
        if (result==null) return "";
        int index=row*memory.grid().width()+column;
        if (result.unread(index)) return tr("Non lu","Unread");
        return switch (result.issue(index)) {
            case "" -> "";
            case "wire" -> tr("Vérifie les fils","Check wiring");
            case "minecraft:air" -> tr("Air · voir Modèle","Air · see Layout");
            default -> result.issue(index);
        };
    }
    private int differences=-1;
    private EditBox address;
    private int offset;

    private void select(int row,int column) {
        if (options) settings();
        if (row<0 || row>=words().size()) {
            notice=tr("Adresse absente · vérifie la zone lue.","Address missing. Check which area you scanned.");
            return;
        }
        selected=row;
        bit=column;
        first=Math.clamp(selected-rows()/2,0,Math.max(0,words().size()-rows()));
        int visible=visibleBits();
        if (bit<offset || bit>=offset+visible) offset=Math.clamp(bit-visible/2,0,Math.max(0,memory.grid().width()-visible));
        picked=true;
        notice="";
        confirmUntil=0;
        clearFocus();
        address.setValue(""+row);
    }

    private void jump() {
        try { select(Integer.parseInt(address.getValue()),0); }
        catch (NumberFormatException e) { notice=tr("Entre le numéro de ligne en base 10.","Enter the row number in decimal."); }
    }

    private void nextUnknown(boolean unseen) {
        if (result==null || (unseen?unread():anomalies())==0) {
            notice=result==null?tr("Lis d’abord la ROM.","Read the ROM first."):
                    unseen?tr("Toutes les cases sont lues.","All cells read."):tr("Aucune anomalie.","No anomalies.");
            return;
        }
        int w=memory.grid().width(),start=picked?selected*w+bit+1:0;
        for (int n=0;n<memory.grid().size();n++) {
            int i=(n+start)%memory.grid().size();
            if (symbol(i/w,i%w)==(unseen?'?':'!')) { select(i/w,i%w); return; }
        }
    }

    @Override public boolean keyPressed(@NonNull KeyEvent e) {
        if (address.isFocused() && (e.input()==InputConstants.KEY_RETURN || e.input()==InputConstants.KEY_NUMPADENTER)) {
            jump();
            return true;
        }
        if (!address.isFocused() && !options && result!=null) {
            switch (e.input()) {
                case InputConstants.KEY_UP -> select(Math.max(0,selected-1),bit);
                case InputConstants.KEY_DOWN -> select(Math.min(words().size()-1,selected+1),bit);
                case InputConstants.KEY_LEFT -> select(selected,Math.max(0,bit-1));
                case InputConstants.KEY_RIGHT -> select(selected,Math.min(memory.grid().width()-1,bit+1));
                default -> { return super.keyPressed(e); }
            }
            return true;
        }
        return super.keyPressed(e);
    }
    public int address() { return selected; }
    public int differences() { return differences; }

    private void compare() {
        differences=-1;
        var program=Programs.image();
        if (program==null || program.width()!=memory.grid().width()
                || program.words().size()>words().size()) return;
        differences=0;
        for (var w:program.words()) {
            String actual=words().get(w.address());
            for (int i=0;i<actual.length();i++)
                if (actual.charAt(i)!='?' && actual.charAt(i)!=w.bits().charAt(i)) differences++;
        }
    }

    private void button(int x,int y,int w,String label,Runnable task,boolean primary) {
        addRenderableWidget(new Industrial.Control(font,x,y,w,18,Objects.requireNonNull(label),() -> {
            if (RomGuide.access()==null) { minecraft.gui.setScreen(null); return; }
            notice="";
            task.run();
        },primary?Industrial.Style.PRIMARY:Industrial.Style.PLAIN,false,ItemStack.EMPTY));
    }

    @Override protected void init() {
        navigation();
        button(width-103,7,95,tr("Vers Code","To Code"),this::use,false);
        String addressDraft=address==null?null:address.getValue();
        address=new EditBox(font,width-222,7,48,18,Component.literal(tr("Adresse","Address")));
        address.setMaxLength(4);
        address.setHint(Component.literal("@"));
        if (addressDraft!=null) address.setValue(addressDraft);
        else if (picked) address.setValue(""+selected);
        addRenderableWidget(address);
        button(width-171,7,31,"@ →",this::jump,false);
        button(width-137,7,30,"? ›",() -> nextUnknown(true),false);
        button(width-255,7,30,"! ›",() -> nextUnknown(false),false);
        int w=(width-12)/4;
        button(8,32,w-4,tr("Lire la zone","Read area"),() -> read(true),true);
        button(8+w,32,w-4,tr("Modèle","Layout"),this::settings,false);
        button(8+2*w,32,w-4,tr("Copier","Copy"),this::copy,false);
        button(8+3*w,32,w-4,tr("Voir","Locate"),this::locate,false);
        first=Math.clamp(first,0,Math.max(0,words().size()-rows()));
        if (options) layoutButtons();
        else if(width>=460)
            button(width-381,7,122,tr("Lire ici","Read here"),()->read(false),true);
    }

    private boolean options;

    private void settings() {
        confirmUntil=0;
        options=!options;
        rebuildWidgets();
    }

    private void layoutButtons() {
        button(width-211,66,98,tr("Assistant","Assistant"),()->RomAssistant.open(parent),false);
        button(width-110,66,102,tr("Câblage","Wiring"),() -> {
            var grid=RomGuide.grid();
            if (grid==null) {
                notice=tr("Choisis les trois repères, puis vérifie les dimensions.",
                        "Set all three markers, then check the dimensions.");
                return;
            }
            minecraft.gui.setScreen(new RomWiringScreen(this,grid,parent.lightTheme()));
        },false);
        int w=(width-20)/2;
        button(8,85,w,tr("Détecter miroir","Detect mirror"),() -> {
            if (RomGuide.point(0)==null) notice=tr("Reviens en arrière et place Départ sur une case de la ROM.",
                    "Go back and set Start on a ROM cell.");
            else { RomGuide.detect(); notice=tr("Analyse…","Inspecting…"); }
        },false);
        button(12+w,85,w,tr("Changer de sens","Cycle layout"),() -> {
            RomGuide.cycle();
            reset();
        },false);
        if (RomGuide.layout()==null) return;
        int cell=(width-12)/3;
        for (int i=0;i<3;i++) {
            char value="?01".charAt(i);
            boolean chosen=RomGuide.air()==value;
            button(8+i*cell,108,cell-4,(chosen?"✓ ":"")+"Air = "+value,() -> {
                if (RomGuide.air()!=value) {
                    RomGuide.air(value);
                    reset();
                    notice=tr("Valeur de l’air modifiée · relis la ROM.","You changed how air is interpreted. Read the ROM again.");
                }
            },chosen);
        }
        var layout=RomGuide.layout();
        if (layout!=null && layout.decoder())
            button(8,130,width-16,tr("Lire la zone chargée","Read loaded area"),() -> read(true),true);
    }

    private void reset() {
        revision=RomGuide.revision();
        reader=null;
        memory=null;
        result=null;
        listing=null;
        differences=-1;
        selected=bit=first=0;
        picked=false;
        offset=0;
        address.setValue("");
        waiting=false;
        confirmUntil=0;
        notice="";
        parent.syncDimensions();
        if (options) rebuildWidgets();
    }

    private void read(boolean loadedArea) {
        if (options) settings();
        reset();
        loaded=loadedArea;
        var access=RomGuide.access();
        if (access==null) return;
        try {
            memory=RomGuide.memory();
            reader=new RomReader(access,memory,loaded);
            profile=Programs.profile();
            scan();
        } catch (IllegalArgumentException ex) { notice=RomGuide.error(ex.getMessage()); }
    }

    private void scan() {
        var access=RomGuide.access();
        var current=reader;
        if (access==null || current==null || waiting) return;
        waiting=true;
        access.server().execute(() -> {
            try {
                var response=current.scan();
                minecraft.execute(() -> {
                    if (current!=reader || RomGuide.access()!=access || revision!=RomGuide.revision()) return;
                    waiting=false;
                    if (response.equals(result)) return;
                    result=response;
                    listing=RomListing.decode(profile,response.words());
                    confirmUntil=0;
                    compare();
                });
            } catch (IllegalArgumentException ex) {
                minecraft.execute(() -> {
                    if (reader==current) { reset(); notice=RomGuide.error(ex.getMessage()); }
                });
            }
        });
    }

    void updateScan() {
        if (reader!=null && result!=null && result.observed()<memory.grid().size() && ++ticks%4==0) scan();
    }

    @Override public void tick() {
        if (RomGuide.access()==null) { minecraft.gui.setScreen(null); return; }
        if (revision!=RomGuide.revision()) reset();
        if (confirmUntil!=0 && System.nanoTime()>confirmUntil) { confirmUntil=0; notice=""; }
        updateScan();
    }

    private void copy() {
        confirmUntil=0;
        if (listing==null) { notice=tr("Lis d’abord la ROM.","Read the ROM first."); return; }
        minecraft.keyboardHandler.setClipboard(Objects.requireNonNull(listing.export()));
        notice=tr("Adresses, bits, valeurs hexadécimales et code copiés.","Copied addresses, bits, hex values and code.");
    }

    private void locate() {
        confirmUntil=0;
        if (result==null) { notice=tr("Lis d’abord la ROM.","Read the ROM first."); return; }
        if (!picked && anomalies()>0) nextUnknown(false);
        else if (result.next()>=0 && words().get(selected).indexOf('?')<0 && !picked) {
            selected=result.next()/memory.grid().width();
            bit=result.next()%memory.grid().width();
        } else if (!picked && words().get(selected).indexOf('?')>=0) bit=words().get(selected).indexOf('?');
        RomOverlay.show(this,memory,selected,words().get(selected),bit);
    }

    private void use() {
        if (listing==null || !listing.importable() || !profile.equals(Programs.profile())
                || revision!=RomGuide.revision()) {
            if (listing==null) notice=tr("Lis la ROM avant de l’importer.","Read the ROM before importing it.");
            else if (anomalies()>0) notice=tr("Import bloqué. Clique sur ! › pour vérifier le câblage.",
                    "Import blocked. Click ! › to check the wiring.");
            else if (unread()>0) notice=tr("Import bloqué. Clique sur ? › pour trouver les cases à relire.",
                    "Import blocked. Click ? › to find unread cells.");
            else notice=tr("Vérifie le profil, les bits par mot et la taille du programme, puis relis la ROM.",
                    "Check the profile, word width and program size, then read the ROM again.");
            return;
        }
        long now=System.nanoTime();
        if (confirmUntil==0 || now>confirmUntil) {
            confirmUntil=now+5_000_000_000L;
            notice=tr("Reclique sur Vers Code pour remplacer le brouillon. Aucun bloc ne change.",
                    "Click To Code again to replace your draft. No blocks will change.");
        } else {
            confirmUntil=0;
            parent.importReading(listing.source());
        }
    }

    @Override public void removed() {
        if (confirmUntil!=0) { confirmUntil=0; notice=""; }
        super.removed();
    }

    @Override public void onClose() {
        reader=null;
        confirmUntil=0;
        minecraft.gui.setScreen(RomGuide.access()==null?null:parent);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {}
    private int rows() { return Math.max(1,(height-67-TOP)/STEP); }
    private boolean picked;

    @Override public boolean mouseClicked(@NonNull MouseButtonEvent event,boolean twice) {
        if (!options && event.button()==0 && event.y()>=TOP && event.y()<TOP+rows()*STEP) {
            int row=first+(int)(event.y()-TOP)/STEP;
            if (row<words().size()) {
                var word=words().get(row);
                selected=row;
                picked=true;
                if (event.x()>=49 && event.x()<49+visibleBits()*font.width("0"))
                    bit=Math.clamp(offset+(int)(event.x()-49)/font.width("0"),0,word.length()-1);
                address.setValue(""+selected);
                clearFocus();
                confirmUntil=0;
                notice="";
                return true;
            }
        }
        return super.mouseClicked(event,twice);
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if (options) return false;
        if (memory!=null && (horizontal!=0 || minecraft.hasShiftDown())) {
            int visible=Math.max(1,(split()-53)/font.width("0"));
            offset=Math.clamp(offset+(horizontal!=0?(horizontal>0?-4:4):(vertical<0?4:-4)),0,
                    Math.max(0,memory.grid().width()-visible));
            return true;
        }
        first=Math.clamp(first+(vertical<0?3:-3),0,Math.max(0,words().size()-rows()));
        return true;
    }

    private int split() {
        return Math.min(width/2,Math.max(95,55+memory.grid().width()*font.width("0")));
    }

    private int visibleBits() { return Math.max(1,(split()-53)/font.width("0")); }

    private String direction() {
        var mode=RomGuide.layout();
        if (mode==null) return tr("Grille","Grid");
        String side=switch(mode.inward()) {
            case NORTH -> tr("Nord","North");
            case WEST -> tr("Ouest","West");
            case SOUTH -> tr("Sud","South");
            default -> tr("Est","East");
        };
        return (mode.decoder()?"CPU ":"")+tr("Miroir ","Mirror ")+side;
    }

    private void text(GuiGraphicsExtractor g,String s,int x,int y,int max,int color) {
        caption(g,s,x,y,max,color);
    }

    private void paragraph(GuiGraphicsExtractor g,String s,int y,int n) {
        instructions(g,s,12,y,width-24,n,11,ink);
    }

    @Override public void extractRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
        pointer(mx,my);
        Industrial.frame(g,0,0,width,height,paper,Industrial.EDGE,Industrial.INNER);
        if (width>=360) text(g,tr("Lecture ROM","ROM reader")+" · "+RomGuide.name(),69,12,width-328-(!options && width>=460?126:0),ink);
        text(g,direction()+" · "+RomGuide.width()+" × "+RomGuide.capacity()+
                (RomGuide.layout()==null?"":" · Air="+RomGuide.air())+" · "+
                (RomGuide.reverseBits()?tr("Bits inversés","Bits reversed"):tr("Bits directs","Bits forward"))
                +(RomGuide.reverseWords()?tr(" · Mots inversés"," · Words reversed"):""),10,56,width-20,accent);
        if (options) {
            text(g,tr("Départ → modèle","Start → layout"),10,71,width-223,ink);
            var mode=RomGuide.layout();
            if (mode!=null && !mode.decoder()) {
                paragraph(g,tr("Miroir manuel · reste près de la ROM et choisis Lire la zone.",
                        "For a manual mirror, stay near the ROM and choose Read area."),132,(height-171)/11);
            } else if (mode!=null) {
                paragraph(g,tr("Garde une case en vue. Seules les zones chargées sont lues. Aucun bloc ne change. Air = ? signale un doute. Choisis 0 ou 1 uniquement si tu connais la valeur d’une case vide.",
                        "Keep a cell in view. Only loaded areas are read. Blocks stay intact. Air = ? marks uncertainty. Choose 0 or 1 only if you know the value of an empty cell."),154,(height-193)/11);
            } else paragraph(g,tr("Pour ce modèle à 16 modules, place Départ en haut ou en bas. Vérifie le décalage des groupes de 8 bits. En miroir manuel, marque Départ, le bit au-dessus et la paire à deux blocs. Change de sens pour passer d’un miroir à l’autre puis à la grille.",
                    "For this 16-module layout, set Start at the top or bottom. Check the offset between the two 8-bit groups. For a manual mirror, mark Start, the bit above it and the pair two blocks away. Switch directions to cycle through both mirrors and the grid."),111,(height-153)/11);
        } else if (listing!=null) {
            int split=split();
            text(g,"@       "+tr("Binaire","Binary")+(offset==0?"":" +"+offset),11,71,split-12,accent);
            int asm=split;
            if (memory.grid().width()<=32 && width-split>=185) {
                text(g,"Hex",split,71,49,accent);
                asm+=55;
            }
            text(g,tr("Instructions décodées","Decoded instructions")+" · "+listing.rawCount()+tr(" en brut"," raw"),asm,71,width-asm-8,accent);
            for (int r=0;r<rows() && first+r<words().size();r++) {
                int i=first+r,y=TOP+r*STEP;
                if (selected==i) g.fill(8,y,width-8,y+STEP,highlight);
                text(g,""+i,11,y+3,36,ink);
                int digit=font.width("0");
                for (int b=offset;b<Math.min(memory.grid().width(),offset+visibleBits());b++) {
                    int x=49+(b-offset)*digit;
                    char value=symbol(i,b);
                    boolean focus=selected==i && b==bit;
                    if (focus) g.fill(x-1,y,x+digit,y+STEP,accent);
                    int color=value=='!'?(parent.lightTheme()?0xFFAB251A:0xFFFF9281):value=='?'?accent:ink;
                    text(g,""+value,x,y+3,digit,focus?paper:color);
                }
                if (asm>split) text(g,listing.hex(i),split,y+3,52,ink);
                text(g,lines().get(i),asm,y+3,width-asm-10,ink);
            }
            String progress=(width<450?"":(loaded?tr("Zone · ","Area · "):tr("Proximité · ","Nearby · ")))
                    +result.observed()+"/"+memory.grid().size()+" · ? "+tr("Non lus ","Unread ")+unread()
                    +" · ! "+tr("Anomalies ","Issues ")+anomalies();
            text(g,progress,10,height-62,width-20,ink);
            text(g,"@"+selected+" · bit "+bitNumber()+" · 2^"+bitNumber()+" · "+(bit+1)+"/"+memory.grid().width()
                    +" → "+memory.grid().at(selected,bit).toShortString(),10,height-49,width-20,accent);
        } else paragraph(g,tr("Choisis un 1 et un 0 hors de la ROM. Reste près d’elle et clique sur Lire la zone. Le programme reste intact.",
                "Choose a 1 and a 0 outside the ROM. Stay close and click Read area. Your program stays intact."),80,7);
        g.fill(8,height-38,width-8,height-37,Industrial.EDGE);
        String msg=notice;
        if (options && (msg.isEmpty() || msg.equals(tr("Analyse…","Inspecting…")))) msg=RomGuide.message();
        if (msg.isEmpty() && options) msg=tr("Clique sur Modèle pour revenir au tableau.","Click Layout to return to the table.");
        if (msg.isEmpty() && result!=null && result.unknown()>0)
            msg=tr("! › à vérifier · ? › non lu · Voir pour retrouver la case","! › check wiring · ? › unread · Locate finds the cell");
        if (msg.isEmpty() && listing!=null && !listing.importable())
            msg=tr("Copie le relevé si besoin. Avant l’import, vérifie les bits par mot du profil. Limite · 30 000 caractères.",
                    "Copy the reading if needed. Before import, check the profile’s bits per word. Limit · 30,000 characters.");
        if (msg.isEmpty()) msg=tr("@ · adresse   Flèches · changer de case   Voir · localiser   Maj + molette · bits",
                "@ · address   Arrows · change cell   Locate · show in world   Shift + scroll · bits");
        if (!options && result!=null && anomalies()>result.observed()/2) msg=tr("Décalage probable · ouvre Modèle → Assistant → Auto, puis vise le haut ou le bas.","The layout may be offset. Open Layout → Assistant → Auto and aim at a top or bottom cell.");
        if (listing!=null && !options) {
            String detail=issue(selected,bit);
            if (differences>=0) detail+=(detail.isEmpty()?"":" · ")+tr("Écarts sur bits connus ","Known bit differences ")+differences;
            if (!detail.isEmpty()) msg=detail+"\n"+msg;
        }
        paragraph(g,msg,height-32,3);
        super.extractRenderState(g,mx,my,delta);
    }
}
