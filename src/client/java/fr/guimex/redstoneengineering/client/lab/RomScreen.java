package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.builder.RomGrid;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.client.workbench.FieldGuide;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;

import java.util.Objects;
import java.util.function.Consumer;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Repérage dans le monde uniquement. Les cases du diagramme suivent les deux pas physiques. */
public final class RomScreen extends LabScreen {
    private final Screen parent;
    private final int paper, ink, accent, subdued, cell, active;
    private String bits, words;
    private String local = "";
    private int scroll;
    private boolean refresh, loading;
    private String previousMessage = "";
    private int observed;
    private boolean supervising,advanced;

    private boolean detected() {
        var grid=RomGuide.grid();
        return grid!=null && (grid.mirror() || !grid.wiring().inputs().isEmpty());
    }

    private boolean showStep(int i) {
        if (advanced) return true;
        if (detected()) return i>=3;
        return RomGuide.point(i)!=null || nextPoint()==i;
    }

    boolean lightTheme() { return paper!=Industrial.SURFACE; }

    private boolean busy() {
        return switch (RomJobs.view().phase()) {
            case IDLE,DONE,RESTORED -> false;
            default -> true;
        };
    }

    public RomScreen(Screen parent) {
        super(Component.literal(tr("ROM physique","Physical ROM")));
        this.parent = parent;
        boolean light = parent instanceof AssemblerScreen editor && editor.lightTheme();
        paper = light ? 0xFFF9F4EB : Industrial.SURFACE;
        ink = light ? 0xFF152A3B : Industrial.TEXT;
        accent = light ? 0xFF884009 : Industrial.COPPER;
        subdued = light ? 0xFF405161 : Industrial.DIM;
        cell = light ? 0xFFD8E1E3 : 0xFF2C3439;
        active = light ? 0xFF00614E : 0xFF6FE1C0;
        readDimensions();
    }

    void syncDimensions() { readDimensions(); refresh=true; }

    void importReading(String code) {
        if (parent instanceof AssemblerScreen editor) {
            editor.useReading(code);
            minecraft.gui.setScreen(editor);
        }
    }

    private void readDimensions() {
        bits = String.valueOf(RomGuide.width());
        words = String.valueOf(RomGuide.capacity());
    }

    private int right() { return width/2+4; }
    private int half() { return (width-8-right())/2; }
    private int face() { return width/2-(width<460 ? 49 : 79); }

    private void button(int x,int y,int w,String name,Runnable action,boolean primary) {
        addRenderableWidget(new Industrial.Control(font,x,y,w,18,Objects.requireNonNull(name),() -> {
            if (!Workbench.labAccess()) { minecraft.gui.setScreen(null); return; }
            local = "";
            scroll = 0;
            action.run();
        },primary ? Industrial.Style.PRIMARY : Industrial.Style.PLAIN,false,ItemStack.EMPTY));
    }

    private void field(int x,int y,int w,String name,String value,int limit,Consumer<String> change) {
        var label = Component.literal(Objects.requireNonNull(name));
        var input = new EditBox(font,x,y,w,18,label);
        input.setMaxLength(limit);
        input.setHint(label);
        input.setValue(Objects.requireNonNull(value));
        input.setResponder(s -> {
            if (!Workbench.labAccess()) return;
            local = "";
            scroll = 0;
            change.accept(s);
            observed = geometry();
        });
        addRenderableWidget(input);
    }

    private int geometry() {
        return Objects.hash(RomGuide.width(),RomGuide.capacity(),RomGuide.reverseBits(),RomGuide.reverseWords(),
                RomGuide.point(0),RomGuide.point(1),RomGuide.point(2),RomGuide.point(3),RomGuide.point(4),RomGuide.name());
    }

    @Override protected void init() {
        local = "";
        observed = geometry();
        supervising = busy();
        navigation();
        button(width<402?66:144,7,Math.min(width<402?width-230:width-308,118),supervising ? tr("Suivi ROM","ROM status") : tr("Écriture","Write ROM"),() -> {
            if (busy() || dimensions()) minecraft.gui.setScreen(new RomWriteScreen(this));
        },supervising || nextPoint()<0);
        if (supervising) {
            button(width-87,7,79,tr("Marcher","Walk"),RomJobs::walk,false);
            return;
        }
        button(width>=402?66:width-87,7,width>=402?74:79,tr("Assistant","Assistant"),() -> RomAssistant.open(this),false);
        button(width-161,7,70,tr("Lire","Read"),() -> {
            if (dimensions()) minecraft.gui.setScreen(new RomReadScreen(this));
        },false);
        if (width>=402) button(width-87,7,79,tr("Abandonner","Discard"),() -> { RomGuide.abandon(); onClose(); },false);
        field(8,32,width-214,tr("Nom de la mémoire","Memory name"),RomGuide.name(),32,RomGuide::name);
        button(width-203,32,21,"›",this::nextName,false);
        button(width-179,32,55,tr("Sauver","Save"),() -> {
            if (dimensions()) RomGuide.save();
        },false);
        button(width-121,32,54,tr("Ouvrir","Open"),() -> {
            previousMessage = RomGuide.message();
            loading = true;
            RomGuide.load();
        },false);
        button(width-64,32,56,tr("Dupliquer","Duplicate"),() -> {
            if (dimensions()) {
                RomGuide.duplicate();
                readDimensions();
                refresh = true;
            }
        },false);

        int next = nextPoint();
        if (detected() && !advanced) {
            button(8,68,width/2-13,tr("Vérifier les repères","Check markers"),()->RomAssistant.open(this),false);
        }
        for (int i=0;i<5;i++) {
            if (!showStep(i)) continue;
            int index = i;
            int y = 68+i*20;
            String name = step(i);
            var position = RomGuide.point(i);
            if (position!=null && width>=520) name += "   "+coords(position);
            button(8,y,face()-11,name,() -> aim(index,false),next==i && (advanced || i!=0));
            button(face(),y,width/2-5-face(),width<460 ? "+ Air" : tr("Viser l’air","Pick air"),
                    () -> aim(index,true),false);
        }
        field(right(),68,half()-3,tr("Bits","Bits"),bits,6,s -> { bits = s; dimensions(); });
        field(right()+half(),68,half(),tr("Mots","Words"),words,6,s -> { words = s; dimensions(); });
        if (width>=500) button(width-232,7,67,tr("Livre","Guide"),()->FieldGuide.open(this,FieldGuide.ROM),false);
        if (!advanced && (detected() || RomGuide.point(0)==null)) {
            button(right(),89,half()-3,tr("Détecter","Detect"),()->{ if(dimensions()) RomAssistant.auto(this); },!detected());
            button(right()+half(),89,half(),tr("Avancé","Advanced"),()->{advanced=true;rebuildWidgets();},false);
            return;
        }
        if (advanced) button(8,170,width/2-13,tr("Vue simple","Simple view"),()->{advanced=false;rebuildWidgets();},false);
        button(right(),89,half()-3,RomGuide.reverseBits() ? "Bits ←" : "Bits →",() -> reverse(true),false);
        button(right()+half(),89,half(),tr("Mots ","Words ")+(RomGuide.reverseWords() ? "↑" : "↓"),
                () -> reverse(false),false);
    }

    private String step(int i) {
        String name = switch (i) {
            case 0 -> tr("Départ","Start");
            case 1 -> tr("Bit suivant","Next bit");
            case 2 -> RomGuide.layout()==null?tr("Mot suivant","Next word"):tr("Paire suivante","Next pair");
            case 3 -> tr("Exemple 1","Sample 1");
            default -> tr("Exemple 0","Sample 0");
        };
        if (!advanced && i>=3 && detected() && RomGuide.point(i)==null) return name;
        return (RomGuide.point(i)==null ? (i+1)+"  " : "✓  ")+name;
    }

    private int nextPoint() {
        for (int i=0;i<5;i++) if (RomGuide.point(i)==null) return i;
        return -1;
    }

    private void aim(int index,boolean adjacent) {
        if (dimensions()) RomGuide.aim(this,index,adjacent);
    }

    private boolean dimensions() {
        try {
            int w = Integer.parseInt(bits), n = Integer.parseInt(words);
            if (w>=1 && n>=1 && w<=4096 && n<=4096 && (long)w*n<=65536) {
                if (w!=RomGuide.width() || n!=RomGuide.capacity())
                    RomGuide.configure(w,n,RomGuide.reverseBits(),RomGuide.reverseWords());
                return true;
            }
        } catch (NumberFormatException ignored) {
            // Le champ peut rester vide pendant la saisie.
        }
        local = tr("Choisis 1 à 4 096 bits par mot et 1 à 4 096 mots, sans dépasser 65 536 cases.",
                "Use 1 to 4,096 bits per word and 1 to 4,096 words, up to 65,536 cells in total.");
        return false;
    }

    private void reverse(boolean bitAxis) {
        if (!dimensions()) return;
        RomGuide.configure(RomGuide.width(),RomGuide.capacity(),RomGuide.reverseBits()^bitAxis,
                RomGuide.reverseWords()^!bitAxis);
        refresh = true;
    }

    private void nextName() {
        var names = RomGuide.names();
        if (names.isEmpty()) local = tr("Aucune mémoire enregistrée.","No saved memories.");
        else {
            RomGuide.name(names.get((names.indexOf(RomGuide.name())+1)%names.size()));
            local = tr("Clique sur Ouvrir pour reprendre cette mémoire.","Click Open to load this memory.");
            refresh = true;
        }
    }

    @Override public boolean keyPressed(net.minecraft.client.input.@NonNull KeyEvent event) {
        if (getFocused() instanceof EditBox input && minecraft.hasControlDown()
                && event.input()==com.mojang.blaze3d.platform.InputConstants.KEY_A) {
            input.moveCursorToEnd(false);
            input.setHighlightPos(0);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void tick() {
        if (!Workbench.labAccess()) { minecraft.gui.setScreen(null); return; }
        if (RomGuide.width()==0) { onClose(); return; }
        boolean changed = observed!=geometry();
        if (loading && (changed || !previousMessage.equals(RomGuide.message()))) {
            loading = false;
            readDimensions();
            rowStart = columnStart = 0;
            refresh = true;
        }
        if (changed || refresh || supervising!=busy()) { refresh = false; rebuildWidgets(); }
    }

    @Override public void removed() {
        RomGuide.cancelOverwrite();
        super.removed();
    }

    @Override public void onClose() { minecraft.gui.setScreen(Workbench.labAccess() ? parent : null); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {}

    private String coords(BlockPos p) { return p.getX()+", "+p.getY()+", "+p.getZ(); }

    private void text(GuiGraphicsExtractor g,String label,int x,int y,int color) {
        g.text(font,Objects.requireNonNull(label),x,y,color,false);
    }

    private void paragraph(GuiGraphicsExtractor g,String label,int x,int y,int w,int h,int color) {
        instructions(g,label,x,y,w,(h-y+1)/10,10,color);
    }

    private String tip(int i) {
        return switch (i) {
            case 0 -> tr("Vise le premier bit de la première ligne.","Aim at the first bit of the first row.");
            case 1 -> tr("Sur cette ligne, vise le bit voisin.","Aim at the next bit in this row.");
            case 2 -> RomGuide.layout()==null?tr("Passe à la ligne suivante et vise son premier bit.","Move to the next row and aim at its first bit.")
                    : tr("Vise la paire suivante, deux blocs plus loin.","Aim at the next pair, two blocks away.");
            case 3 -> tr("Vise un exemple de 1 hors de la ROM.","Aim at a sample 1 outside the ROM.");
            case 4 -> tr("Vise un exemple de 0 hors de la ROM.","Aim at a sample 0 outside the ROM.");
            default -> tr("Clique sur Lire pour vérifier la ROM, puis sur Écriture pour préparer les changements.","Click Read to check the ROM, then Write ROM to prepare changes.");
        };
    }

    private int rowStart, columnStart;
    private int visibleColumns() { return Math.max(1,(width-right()-36)/17); }
    private int visibleRows() { return Math.max(1,(height-179)/13); }

    private String diagram(GuiGraphicsExtractor g,RomGrid grid,int mx,int my) {
        int columns = Math.min(visibleColumns(),grid.width());
        int rows = Math.min(visibleRows(),grid.capacity());
        int x = right()+28, y = 124;
        columnStart = Math.clamp(columnStart,0,grid.width()-columns);
        rowStart = Math.clamp(rowStart,0,grid.capacity()-rows);
        var image = Programs.image();
        boolean fits = image!=null && image.width()==grid.width() && image.words().size()<=grid.capacity();
        String hover = "";
        text(g,"@",right(),112,subdued);
        for (int c=0;c<columns;c++) {
            int index = grid.logicalIndex(columnStart+c);
            int bit = RomGuide.bitNumber(grid.width(),index);
            if (bit<100 || c%2==0 && c+1<columns) text(g,""+bit,x+17*c,112,subdued);
            for (int r=0;r<rows;r++) {
                int address = grid.logicalWord(rowStart+r);
                int left = x+c*17, top = y+r*13;
                if (c==0) text(g,""+address,right(),top+2,subdued);
                boolean focus = mx>=left && mx<left+17 && my>=top && my<top+13;
                boolean start = index==0 && address==0;
                g.fill(left,top,left+16,top+12,cell);
                if (focus || start) g.outline(left,top,16,12,focus ? active : accent);
                if (image!=null && fits && address<image.words().size()) {
                    char value = image.words().get(address).bits().charAt(index);
                    text(g,""+value,left+5,top+2,value=='1' ? active : ink);
                } else text(g,"·",left+5,top+2,subdued);
                if (focus) hover = "@"+address+" · bit "+bit+" · 2^"+bit+" → "+coords(grid.at(address,index));
            }
        }
        String zero = "@0 · bit "+(grid.width()-1)+" · "+coords(grid.at(0,0));
        paragraph(g,zero,right(),height-53,width-right()-9,height-43,accent);
        if (!hover.isEmpty()) return hover;
        if(fits && nextPoint()<0) return tr("Le programme remplacera les bits affichés. Un point garde la case intacte.",
                "The program replaces the bits shown. A dot leaves the cell untouched.");
        if (image!=null && !fits) return tr("Le programme ne tient pas dans cette grille. Vérifie les dimensions.",
                "The program doesn't fit. Check the grid dimensions.");
        if (rows<grid.capacity() || columns<grid.width()) return tr(
                "Molette · mots   Maj + molette · bits. Survole une case pour voir ses coordonnées.",
                "Scroll through words or hold Shift to scroll through bits. Hover over a cell for its coordinates.");
        return "";
    }

    private String detail(int i) {
        var p = RomGuide.point(i);
        if (p==null) return tip(i);
        return step(i)+" · "+coords(p)+(i>=3 ? " · "+RomWriteScreen.shortState(RomGuide.example(i)) : "");
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        int step = vertical>0 ? -1 : 1;
        if (x>=right() && y>=110 && y<height-43) {
            if (minecraft.hasShiftDown() || horizontal!=0)
                columnStart += horizontal==0 ? step : horizontal>0 ? -1 : 1;
            else rowStart += step;
        } else scroll = Math.max(0,scroll+step);
        return true;
    }

    private void footer(GuiGraphicsExtractor g,String hint) {
        String status = local.isEmpty() ? RomGuide.message() : local;
        if (status.isEmpty()) status = tr("Choisis une étape, vise la case et fais un clic droit. Aucun bloc ne change.",
                "Choose a step, aim at a cell and right-click. This only sets markers.");
        String body = hint.isEmpty() ? status : hint+"\n"+status;
        var lines = font.split(Component.literal(body),width-28);
        scroll = Math.clamp(scroll,0,Math.max(0,lines.size()-3));
        g.fill(8,height-42,width-8,height-41,Industrial.EDGE);
        for (int i=0;i<3 && i+scroll<lines.size();i++)
            g.text(font,Objects.requireNonNull(lines.get(i+scroll)),10,height-37+i*10,
                    i==0 && !hint.isEmpty() ? accent : ink,false);
        if (lines.size()>3) text(g,"↕",width-16,height-29,accent);
    }

    @Override public void extractRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
        pointer(mx,my);
        Industrial.frame(g,0,0,width,height,paper,Industrial.EDGE,Industrial.INNER);
        Industrial.stripes(g,6,0,width-12,Industrial.EDGE);
        if (width>=402 && supervising) text(g,RomGuide.layout()==null?tr("ROM physique","Physical ROM"):tr("Miroir","Mirror"),68,12,ink);
        if (supervising) {
            paragraph(g,tr("Pour arrêter ou contrôler le travail, ouvre Suivi ROM. Il continue si tu fais Retour ou Échap.",
                    "Open ROM status to check or interrupt the job. Back and Esc leave it running."),
                    12,45,width-24,height-10,ink);
            super.extractRenderState(g,mx,my,delta);
            return;
        }
        boolean automatic=detected() && !advanced;
        text(g,automatic?tr("Mémoire détectée","Detected memory"):tr("Repères · clic droit","Markers · right-click"),9,56,accent);
        if (automatic) {
            paragraph(g,RomGuide.width()+" × "+RomGuide.capacity()+tr(" · Exemples hors ROM"," · Samples outside ROM"),
                    9,92,width/2-16,106,active);
            paragraph(g,RomGuide.layout()!=null?tr("1 = répéteur · 0 = bloc","1 = repeater · 0 = block"):
                    tr("Choisis un 1 et un 0.","Pick a 1 and a 0."),9,109,width/2-16,127,ink);
        }
        text(g,tr("Bits par mot","Bits per word"),right(),56,accent);
        text(g,tr("Mots","Words"),right()+half(),56,accent);
        int next = nextPoint();
        String prompt = tip(next);
        if (RomGuide.layout()!=null)
            prompt="Air = "+RomGuide.air()+tr(" · Lire → Modèle"," · Read → Layout")+"\n"+prompt;
        if (height>=300 && advanced) {
            prompt += tr("\nCase voisine · vise la face du bloc qui touche la case vide.",
                    "\nAdjacent cell · aim at the block face next to the empty cell.");
            for (int i=3;i<5;i++) if (RomGuide.point(i)!=null) prompt += "\n"+detail(i);
        }
        int promptY=advanced?191:automatic || next<0?171:91+20*next;
        paragraph(g,prompt,9,promptY,width/2-16,height-43,ink);
        String hint = "";
        var grid = RomGuide.grid();
        if (grid!=null && bits.equals(""+grid.width()) && words.equals(""+grid.capacity())) {
            hint = diagram(g,grid,mx,my);
        } else {
            String help = next>=0 && (advanced || RomGuide.point(0)!=null)
                    ? tr("Suis les étapes à gauche. Utilise les flèches pour inverser les bits ou les mots.",
                         "Follow the steps on the left. Use the arrows to reverse the bit or word order.")
                    : next>=0 ? tr("Clique sur Détecter, puis fais un clic droit sur une case. Pour choisir les repères à la main, suis la liste à gauche.",
                    "Click Detect, then right-click a cell. To set the markers yourself, follow the list on the left.")
                    : tr("Vérifie les dimensions. Les bits et les mots doivent suivre deux directions différentes.",
                    "Check the dimensions. Bits and words need different directions.");
            paragraph(g,help,right(),114,width-right()-8,height-43,subdued);
        }
        if (mx>=8 && mx<width/2-4 && my>=68 && my<168) {
            int i = (my-68)/20;
            if (showStep(i)) hint = mx>=face() ? tr("Fais un clic droit sur la face qui touche la case à choisir, même si elle est vide.",
                    "Right-click the face next to the cell you want, even if the cell is empty.") : detail(i);
        }
        if (my>=32 && my<50 && mx>=width-203 && mx<width-182)
            hint = tr("Parcourir les noms enregistrés","Cycle through saved names");
        footer(g,hint);
        super.extractRenderState(g,mx,my,delta);
    }
}
