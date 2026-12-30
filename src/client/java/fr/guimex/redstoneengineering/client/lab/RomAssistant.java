package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.builder.*;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Repérage dans un brouillon isolé. Seul Appliquer remplace la géométrie active. */
public final class RomAssistant extends LabScreen {
    private enum Page { HOME, SIMPLE, GUIDE, CORNERS, BANK }
    private final RomScreen parent;
    private RomGrid draft;
    private final BlockPos[] points=new BlockPos[3];
    private String bits,words,bitOffsets="",wordOffsets="",notice="";
    private Page page=Page.HOME;
    private Direction.Axis axis=Direction.Axis.Y;
    private boolean low,adding,adjacent;
    private int address,bank;
    private BlockPos anchor;
    private long request;
    private final int paper,ink,accent;

    public static void open(RomScreen parent) {
        Minecraft.getInstance().gui.setScreen(new RomAssistant(parent));
    }

    static void auto(RomScreen parent) {
        var assistant=new RomAssistant(parent);
        Minecraft.getInstance().gui.setScreen(assistant);
        assistant.aimCell();
    }

    private void aimCell() {
        RomGuide.select(this,tr("Une case de la ROM","Any ROM cell"),sample->detect(sample.pos()));
    }

    private RomAssistant(RomScreen parent) {
        super(Component.literal(tr("Assistant ROM","ROM assistant")));
        this.parent=parent;
        draft=RomGuide.grid();
        bits=""+RomGuide.width();
        words=""+RomGuide.capacity();
        paper=parent.lightTheme()?0xFFF9F4EB:Industrial.SURFACE;
        ink=parent.lightTheme()?0xFF152A3B:Industrial.TEXT;
        accent=parent.lightTheme()?0xFF884009:Industrial.COPPER;
    }

    private void button(int row,int column,int count,String label,boolean primary,Runnable action) {
        int step=(width-12)/count;
        addRenderableWidget(new Industrial.Control(font,8+column*step,30+row*22,step-4,18,
                Objects.requireNonNull(label),()->{
            if (RomGuide.access()==null) {minecraft.gui.setScreen(null);return;}
            request++;
            notice="";
            try {action.run();}
            catch(IllegalArgumentException ex){notice=explain(ex.getMessage());}
        },primary?Industrial.Style.PRIMARY:Industrial.Style.PLAIN,false,ItemStack.EMPTY));
    }

    private void field(int x,int y,int w,String value,@NonNull String label,int max,@NonNull Consumer<String> update) {
        var box=new EditBox(font,x,y,w,18,Component.literal(label));
        box.setMaxLength(max);
        box.setHint(Component.literal(label));
        box.setValue(Objects.requireNonNull(value));
        box.setResponder(update);
        addRenderableWidget(box);
    }

    private void go(Page next) {
        page=next;
        adjacent=false;
        java.util.Arrays.fill(points,null);
        bits=""+(draft==null?RomGuide.width():draft.width());
        words=""+(draft==null?RomGuide.capacity():draft.capacity());
        if (next==Page.BANK) loadBank(0);
        rebuildWidgets();
    }

    @Override protected void init() {
        navigation();
        if(page==Page.HOME) {
            button(0,0,3,tr("Auto · viser","Auto · aim"),true,this::aimCell);
            button(0,1,3,tr("Poids guidés","Guided bits"),false,()->go(Page.GUIDE));
            button(0,2,3,tr("Pas à pas","Step by step"),false,()->go(Page.SIMPLE));
            var savedStart=RomGuide.point(0);
            if(savedStart!=null) button(-1,2,3,tr("Recalculer","Recheck"),false,()->detect(savedStart));
            if(draft!=null) {
                button(1,0,3,tr("Inverser bits","Reverse bits"),false,()->preview(new RomGrid(draft.origin(),draft.bit(),draft.word(),
                        draft.width(),draft.capacity(),!draft.reverseBits(),draft.reverseWords(),draft.layout(),draft.wiring(),draft.banks())));
                button(1,1,3,tr("Inverser mots","Reverse words"),false,()->preview(new RomGrid(draft.origin(),draft.bit(),draft.word(),
                        draft.width(),draft.capacity(),draft.reverseBits(),!draft.reverseWords(),draft.layout(),draft.wiring(),draft.banks())));
                button(1,2,3,tr("Viser la sortie","Aim at output"),false,()->RomGuide.select(this,
                        tr("Poudre côté sortie","Dust on the output side"),sample->attempt(()->{
                    if(!sample.state().is(Blocks.REDSTONE_WIRE))throw new IllegalArgumentException("output");
                    var start=anchor;
                    return RomSelection.output(draft,start==null?draft.origin():start,sample.pos());
                })));
                button(2,0,3,tr("Voir en jeu","Show in world"),false,()->RomOverlay.preview(this,draft,address));
                button(2,1,3,tr("Banques…","Banks…"),false,()->{
                    if(draft.mirror()) {notice=tr("Le modèle miroir répartit déjà les modules.","The mirror layout already groups the modules.");return;}
                    go(Page.BANK);
                });
                button(2,2,3,tr("Appliquer","Apply"),true,()->{
                    RomGuide.acceptGrid(draft);
                    parent.syncDimensions();
                    minecraft.gui.setScreen(parent);
                });
            }
            return;
        }
        button(-1,2,3,adjacent?tr("Case voisine","Adjacent cell"):tr("Bloc visé","Target block"),adjacent,()->{
            adjacent=!adjacent;
            notice=adjacent?tr("Vise la face du bloc qui touche la case vide.","Aim at the block face next to the empty cell."):"";
            rebuildWidgets();
        });
        int half=(width-16)/2;
        field(58,30,half-54,bits,"Bits",4,s->bits=s);
        field(half+58,30,half-52,words,tr("Mots","Words"),4,s->words=s);
        if (page==Page.SIMPLE) {
            button(1,0,1,tr("Choisir le prochain repère","Pick next marker"),true,this::pickNext);
            button(2,0,2,tr("Recommencer","Start over"),false,()->go(Page.SIMPLE));
            button(2,1,2,tr("Aperçu","Preview"),false,this::simplePreview);
            button(3,0,2,tr("Deux coins","Two corners"),false,()->go(Page.CORNERS));
            button(3,1,2,tr("Poids guidés","Guided bits"),false,()->go(Page.GUIDE));
            return;
        }
        boolean corners=page==Page.CORNERS;
        List<String> labels=page==Page.BANK?List.<String>of(tr("Départ","Start"),tr("Bit voisin","Next bit"),tr("Mot voisin","Next word")):
                corners?List.<String>of(tr("Coin A","Corner A"),tr("Coin B","Corner B")):
                List.<String>of(tr("Poids fort","High bit"),tr("Poids faible","Low bit"),tr("Bit fort du mot 1","High bit of word 1"));
        for(int i=0;i<labels.size();i++) {
            int k=i;
            String label=labels.get(i);
            button(1,i,labels.size(),(points[i]==null?"":"✓ ")+label,false,()->RomGuide.select(this,label,adjacent,s->{
                points[k]=s.pos();
                if (page==Page.GUIDE && draft==null && k<2 && !adjacent) suggestMirror(s.pos());
                notice=label+" · "+s.pos().toShortString();
                rebuildWidgets();
            }));
        }
        if(corners) {
            button(2,0,2,tr("Axe des bits · ","Bit axis · ")+axis.getName().toUpperCase(java.util.Locale.ROOT),false,()->{
                axis=Direction.Axis.values()[(axis.ordinal()+1)%3];rebuildWidgets();
            });
            button(2,1,2,low?tr("A = faible","A = low"):tr("A = fort","A = high"),false,()->{low=!low;rebuildWidgets();});
            button(3,0,1,tr("Aperçu","Preview"),true,()->preview(RomSelection.corners(point(0),point(1),number(bits),number(words),axis,low)));
        } else if(page==Page.GUIDE) {
            button(2,0,1,tr("Choisir l’ordre des bits","Set bit order"),false,()->{
                if(draft==null)throw new IllegalArgumentException("endpoints");
                anchor=point(0);
                preview(RomSelection.weights(draft,point(0),point(1)));
            });
            button(3,0,1,tr("Créer une grille régulière","Build regular grid"),true,()->{
                anchor=point(0);
                preview(RomSelection.guide(point(0),point(1),point(2),number(bits),number(words)));
            });
        } else {
            field(58,74,width-66,bitOffsets,"0,2,4,8",32767,s->bitOffsets=s);
            field(58,96,width-66,wordOffsets,"0,3,7,9",32767,s->wordOffsets=s);
            button(4,0,3,tr("Banque ","Bank ")+(adding?"+":bank+1+"/"+banks().size())+" ›",false,()->{
                loadBank((bank+1)%banks().size());rebuildWidgets();});
            button(4,1,3,tr("+ Banque","+ Bank"),false,()->{
                adding=true; java.util.Arrays.fill(points,null); bitOffsets=wordOffsets=""; rebuildWidgets();});
            button(4,2,3,tr("Aperçu","Preview"),true,this::saveBank);
        }
    }

    private List<RomGrid.Bank> banks() {
        return draft.banks().isEmpty()?List.<RomGrid.Bank>of(new RomGrid.Bank(draft.origin(),draft.bit(),draft.word(),
                draft.capacity(),List.of(),List.of())):draft.banks();
    }

    private void loadBank(int i) {
        bank=i;
        adding=false;
        var item=banks().get(i);
        points[0]=item.origin(); points[1]=item.bit(); points[2]=item.word();
        words=""+item.count();
        bitOffsets=String.join(",",item.bitOffsets().stream().map(String::valueOf).toList());
        wordOffsets=String.join(",",item.wordOffsets().stream().map(String::valueOf).toList());
    }

    private void saveBank() {
        if(number(bits)!=draft.width())throw new IllegalArgumentException("width");
        var list=new ArrayList<>(banks());
        var item=new RomGrid.Bank(point(0),point(1),point(2),number(words),
                RomSelection.offsets(bitOffsets),RomSelection.offsets(wordOffsets));
        if(adding)list.add(item);else list.set(bank,item);
        anchor=point(0);
        preview(draft.withBanks(list));
    }

    private @NonNull BlockPos point(int n) {
        var point=points[n];
        if(point==null)throw new IllegalArgumentException("markers");
        return point;
    }

    private static int number(String value) {
        try {
            int n=Integer.parseInt(value);
            if(n>=1&&n<=4096)return n;
        }catch(NumberFormatException ignored){}
        throw new IllegalArgumentException("width");
    }

    /** Un seul des deux poids est encore à portée. Le second sera confronté à la proposition. */
    private void suggestMirror(@NonNull BlockPos aimed) {
        long ticket=++request;
        RomGuide.send(a->{
            try { return RomDetector.detect(a,aimed); }
            catch (IllegalArgumentException ex) { return null; }
        },candidate->{
            if (ticket==request && page==Page.GUIDE && minecraft.gui.screen()==this && candidate!=null) {
                draft=candidate;
                bits=""+candidate.width();
                words=""+candidate.capacity();
                notice=tr("Miroir détecté · vise le bit fort et le bit faible, puis vérifie le modèle.",
                        "Mirror layout detected. Mark the high and low bits, then check the layout.");
                rebuildWidgets();
            }
        });
    }

    private int nextMarker() {
        int width=number(bits),count=number(words);
        if (points[0]==null) return 0;
        if (width>1 && points[1]==null) return 1;
        return count>1 && points[2]==null?2:3;
    }

    private String instruction(int marker) {
        return switch (marker) {
            case 0 -> tr("Première ligne (mot 0) · vise le bit qui compte le plus.","First row (word 0) · aim at the highest-value bit.");
            case 1 -> tr("Même ligne · vise le bit juste à côté.","Same row · aim at the next bit.");
            case 2 -> tr("Ligne suivante (mot 1) · vise le premier bit.","Next row (word 1) · aim at its first bit.");
            default -> tr("Vérifie les dimensions puis ouvre l’aperçu.","Check the dimensions, then open the preview.");
        };
    }

    private void pickNext() {
        int marker=nextMarker();
        if (marker==3) { simplePreview(); return; }
        RomGuide.select(this,instruction(marker),adjacent,sample->{
            points[marker]=sample.pos();
            try {
                if (nextMarker()==3) simplePreview();
                else notice=tr("Repère choisi · ","Marker set · ")+sample.pos().toShortString();
            } catch (IllegalArgumentException ex) {
                points[marker]=null;
                notice=explain(ex.getMessage());
            }
        });
    }

    private void simplePreview() {
        var grid=RomSelection.adjacent(point(0),points[1],points[2],number(bits),number(words));
        anchor=point(0);
        preview(grid);
    }

    private void detect(@NonNull BlockPos p) {
        notice="";
        long ticket=++request;
        int widthHint=RomGuide.width(),capacityHint=RomGuide.capacity();
        RomGuide.send(a->{
            try {return RomDetector.nearest(a,p);}
            catch(IllegalArgumentException ex){
                if(!"uncertain".equals(ex.getMessage()) && !"unloaded".equals(ex.getMessage())) throw ex;
                try { return RomDetector.classic(a,p,widthHint,capacityHint); }
                catch (IllegalArgumentException failure) {
                    if (!"uncertain".equals(failure.getMessage())) throw failure;
                    return null;
                }
            }
        },grid->{
            if(ticket!=request || minecraft.gui.screen()!=this)return;
            if (grid==null) {
                go(Page.SIMPLE);
                notice=tr("Forme incertaine. Vérifie Bits et Mots. Pour une case vide, choisis Case voisine.",
                        "Unknown layout. Check Bits and Words. For air, choose Adjacent cell.");
                return;
            }
            anchor=p;
            preview(grid);
        });
    }

    private void attempt(Supplier<RomGrid> task) {
        try {preview(task.get());}
        catch(IllegalArgumentException ex){notice=explain(ex.getMessage());}
    }

    private void preview(RomGrid next) {
        draft=next;
        address=0;
        var reference=anchor;
        if(reference!=null) {
            double distance=Double.POSITIVE_INFINITY;
            BlockPos match=null;
            outer:for(int a=0;a<draft.capacity();a++)for(int i=0;i<draft.width();i++) {
                var cell=draft.at(a,i);
                double delta=cell.distSqr(reference);
                if(delta<distance){address=a;match=cell;distance=delta;}
                if(delta==0)break outer;
            }
            anchor=match;
        }
        go(Page.HOME);
        var old=RomGuide.point(0);
        if (old!=null && !old.equals(draft.origin())) {
            notice=tr("Départ proposé · ","Suggested start · ")+old.toShortString()+" → "+draft.origin().toShortString()
                    +tr(". Vérifie en jeu puis reprends les exemples hors ROM.",". Check it in the world, then pick new samples outside the ROM.");
            return;
        }
        notice=tr("Dans Voir en jeu, vérifie la ligne 0 avant d’appliquer. Bleu · bit le plus fort. Jaune · bit le plus faible.",
                "Check row 0 in Show in world before applying. Blue · highest bit. Yellow · lowest bit.");
    }

    private String explain(String code) {
        return switch(code) {
            case "spacing" -> tr("Espacement irrégulier · vérifie les dimensions ou ouvre Banques.","Uneven spacing. Check the dimensions or open Banks.");
            case "markers" -> tr("Vise les repères manquants.","Pick the missing markers.");
            case "output" -> tr("Vise la poudre à côté du départ ou de la case détectée.","Aim at the dust next to the start or the detected cell.");
            case "endpoints" -> tr("Après Auto, vise les deux bouts de la même ligne.","After Auto, mark both ends of the same word.");
            default -> RomGuide.error(code);
        };
    }

    @Override public void tick() {if (RomGuide.access()==null) minecraft.gui.setScreen(null);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){
        request++;
        if(page==Page.HOME)minecraft.gui.setScreen(parent);
        else {notice="";go(Page.HOME);}
    }
    @Override public void extractBackground(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta){}
    private void label(GuiGraphicsExtractor g,String s,int x,int y,int color){
        caption(g,s,x,y,width-x-8,color);
    }
    @Override public void extractRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
        pointer(mx,my);
        Industrial.frame(g,0,0,width,height,paper,Industrial.EDGE,Industrial.INNER);
        label(g,title.getString(),width/3+14,13,accent);
        int y=124;
        if(page==Page.HOME) {
            if(draft==null) {
                instructions(g,tr("1 · Auto cherche les lignes. Vise une case et clique droit.",
                        "1 · Auto looks for rows. Aim at a cell and right-click."),9,58,width-18,2,10,ink);
                instructions(g,tr("2 · Ordre incertain ? Dans Poids guidés, vise les deux bouts d’une ligne. Sinon, choisis Pas à pas.",
                        "2 · Unsure of the order? Use Guided bits to mark both ends of a row, or choose Step by step."),9,80,width-18,2,10,ink);
                if (height>=221) {
                    label(g,tr("4 bits par mot · poids 8, 4, 2, 1","4 bits per word · weights 8, 4, 2, 1"),9,108,accent);
                    for (int row=0;row<2;row++) {
                        int top=124+row*18;
                        label(g,"@"+row,10,top+3,ink);
                        for (int bit=0;bit<4;bit++) {
                            int left=31+bit*19;
                            g.outline(left,top,17,15,bit==0 || bit==3 ? accent : ink);
                            label(g,(row==0 ? "1010" : "0011").substring(bit,bit+1),left+6,top+3,ink);
                        }
                        label(g,row==0 ? tr("Valeur · 8 + 2 = 10","Value · 8 + 2 = 10")
                                : tr("@ = adresse de la ligne","@ = row address"),115,top+3,ink);
                    }
                }
                if (height>=233) instructions(g,tr("3 · Avec Voir en jeu, vérifie les adresses. Clique sur Appliquer pour garder les repères sans écrire.",
                        "3 · Check row addresses in Show in world. Apply sets the markers without writing."),9,164,width-18,3,10,ink);
            } else {
                y=103;
                label(g,(draft.mirror()?tr("Miroir","Mirror"):draft.wiring().inputs().isEmpty()?tr("Grille","Grid"):tr("Sens auto","Auto flow"))+" · "+draft.width()+" × "+draft.capacity()
                        +" · @0 → @"+(draft.capacity()-1),9,y,accent);
                label(g,tr("Bit fort ","High bit ")+(draft.width()-1)+" @0 · "+draft.at(0,0).toShortString(),9,y+13,ink);
                label(g,tr("Bit faible 0","Low bit 0")+" @0 · "+draft.at(0,draft.width()-1).toShortString(),9,y+26,ink);
                if (draft.capacity()>1) label(g,"@1 · "+draft.at(1,0).toShortString(),9,y+39,ink);
            }
        } else {
            label(g,"Bits",9,35,ink);
            label(g,tr("Mots","Words"),(width-16)/2+10,35,ink);
            if(page==Page.SIMPLE) {
                try { label(g,instruction(nextMarker()),9,y,accent); }
                catch (IllegalArgumentException ex) { label(g,tr("Bits et mots · 1 à 4096","Bits and words · 1 to 4096"),9,y,accent); }
            } else if(page==Page.BANK){
                label(g,"Bits",9,79,ink);label(g,tr("Mots","Words"),9,101,ink);
                instructions(g,tr("Écarts depuis le départ · 0,2,4,8. Pour un espacement régulier, laisse le champ vide.","Offsets from the start · 0,2,4,8. Leave blank if spacing is regular."),9,146,width-18,Math.min(3,(height-182)/10),10,ink);
            } else label(g,page==Page.GUIDE?tr("Vise les deux extrémités du mot 0 dans l’ordre que tu veux.","Mark both ends of word 0 in either order."):
                    tr("Choisis deux coins opposés de la grille pour A et B.","Set A and B at opposite corners of the grid."),9,y,ink);
        }
        String info=notice.isBlank()?RomGuide.message():notice;
        instructions(g,info,9,height-36,width-18,3,10,accent);
        super.extractRenderState(g,mx,my,delta);
    }
}
