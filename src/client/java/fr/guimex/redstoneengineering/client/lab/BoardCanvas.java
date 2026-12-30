package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.lab.Assembler;
import fr.guimex.redstoneengineering.lab.BoardSession;
import fr.guimex.redstoneengineering.lab.LogicBoard;
import fr.guimex.redstoneengineering.lab.LogicBoard.Kind;
import fr.guimex.redstoneengineering.lab.LogicBoard.Node;
import fr.guimex.redstoneengineering.lab.LogicBoard.Port;
import fr.guimex.redstoneengineering.workbench.Notebook;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;
import static fr.guimex.redstoneengineering.lab.LogicBoard.Kind.*;

/** Le document reste en mémoire quand on revient au jeu. Les gestes sont locaux au canevas. */
public final class BoardCanvas extends AbstractWidget {
    private static final Notebook library = new Notebook(FabricLoader.getInstance().getConfigDir().resolve("re-boards.json"));
    private static final BoardSession session = new BoardSession();
    private static final int SIDE=86, BOX=70;
    private static final int COPPER=0xffffba64, MINT=0xff77e4c4;
    private static final Kind[][] GROUPS = {
            {INPUT,OUTPUT,NOT,AND,OR,XOR,WIRE},
            {NAND,NOR,XNOR,SUM,CARRY},
            {CLOCK,D,T,JK,REGISTER},
            {MUX,DECODE,SPLIT,JOIN}
    };
    private static int slot=1;
    private static double zoom=1, panX=14, panY=18;
    private static boolean initialized;
    private static int focusRom;
    private static String notice = "";
    private static int previousWidth,previousHeight;
    private final Panel panel;
    private final List<Action> actions=new ArrayList<>();
    private int group, first, bits=1, moving;
    private final java.util.Set<Integer> selected=new java.util.HashSet<>();
    private boolean advanced, playing, panning, placing, categories;
    private long confirmUntil;
    private long nextTick;
    private int period=400;
    private double startX,startY;
    private int dragX,dragY;
    private Port wire;
    private Kind tool;
    private String overwrite="";
    private String help="";
    private int ink, muted, surface, tile, border, live, accent;

    private record Action(int x,int y,int w,int h,Runnable perform) {
        boolean hit(double px,double py) { return px>=x && px<x+w && py>=y && py<y+h; }
    }

    public BoardCanvas(Panel panel, int height) {
        super(0,0,panel.contentWidth(),height,Component.literal(tr("Circuit simulé · monde intact","Simulated circuit · world unchanged")));
        this.panel=panel;
        if (!initialized) {
            session.load(example());
            initialized=true;
        }
        if (previousWidth!=getWidth() || previousHeight!=height) {
            previousWidth=getWidth(); previousHeight=height;
            fit();
        }
        if (focusRom!=0) {
            var rom=board().node(focusRom);
            selected.add(rom.id());
            fit(rom.x()-116,rom.y(),302,Math.min(264,height(rom)));
            panel.message(notice);
            focusRom=0;
            notice="";
        }
        colors();
    }

    /** Le choix de remplacement est explicite et limité au canevas depuis lequel on vient. */
    int selectedRom() {
        if (selected.size()!=1) return 0;
        int id=selected.iterator().next();
        return board().chip(id)==null && board().node(id).kind()==ROM ? id : 0;
    }

    /** Construit la totalité du montage en mémoire avant de créer une seule entrée d’historique. */
    static void simulate(int id, String profile, Assembler.Image image) {
        LogicBoard before=board();
        LogicBoard after;
        String status;
        if (id!=0) {
            var old=Objects.requireNonNull(before.node(id).rom());
            if (old.image().width()!=image.width()) throw new IllegalArgumentException("width");
            if (image.words().size()>old.capacity()) throw new IllegalArgumentException("capacity");
            after=before.reloadRom(id,new LogicBoard.Rom(profile,image,old.capacity()));
            status=tr("Simulation · ROM mise à jour · Annuler pour revenir en arrière","Simulation · ROM updated. Click Undo to revert.");
        } else {
            var data=new LogicBoard.Rom(profile,image,image.words().size());
            int x=before.nodes().stream().mapToInt(node -> Objects.requireNonNull(node).x()).max().orElse(-116)+232;
            id=before.nextId();
            var mounted=before.addRom(x,0,data);
            Node memory=mounted.node(id);
            var nodes=new ArrayList<>(mounted.nodes());
            var links=new ArrayList<>(mounted.links());
            int next=mounted.nextId();
            for (int i=0;i<memory.inputs();i++) {
                nodes.add(new Node(next,INPUT,x-116,channelY(i,memory),memory.inputWidth(i),0));
                links.add(new LogicBoard.Link(new Port(next++,0),new Port(id,i)));
            }
            if (nodes.size()>=LogicBoard.LIMIT) throw new IllegalArgumentException("limit");
            int count=Math.min(memory.outputs(),LogicBoard.LIMIT-nodes.size());
            for (int i=0;i<count;i++) {
                nodes.add(new Node(next,OUTPUT,x+116,channelY(i,memory),memory.outputWidth(i),0));
                links.add(new LogicBoard.Link(new Port(id,i),new Port(next++,0)));
            }
            after=new LogicBoard(nodes,links,before.chips());
            status=count<memory.outputs()
                    ? tr("Simulation · 160 composants max · sorties câblées ","Simulation · 160 part limit · connected outputs ")+count+"/"+memory.outputs()
                    : tr("Simulation · Clique sur Adresse à gauche (poids fort en haut) · Cadrer pour tout voir",
                         "Simulation · Click Address on the left. High bit at the top. Fit shows the full circuit.");
        }
        session.edit(after);
        initialized=true;
        focusRom=id;
        notice=status;
    }

    private static int channelY(int pin,Node n) {
        return Math.max(n.inputs(),n.outputs())==1 ? 0 : pin*44+5;
    }

    private static LogicBoard example() {
        var b=LogicBoard.empty().add(INPUT,0,0,1).add(INPUT,0,70,1)
                .add(XOR,116,0,1).add(AND,116,70,1).add(OUTPUT,232,0,1).add(OUTPUT,232,70,1);
        for (int i=0;i<2;i++) {
            for (int j=0;j<2;j++) b=b.connect(new Port(i+1,0),new Port(j+3,i));
            b=b.connect(new Port(i+3,0),new Port(i+5,0));
        }
        return b;
    }

    private void colors() {
        boolean light=panel.lightTheme();
        ink=light?0xff172832:0xfff1ece4;
        muted=light?0xff49575f:0xffb3bec2;
        surface=light?0xffece6df:0xff14191c;
        tile=light?0xfffffaf3:0xff242b2f;
        border=light?0xffad9e8d:0xff535c61;
        live=light?0xff046554:MINT;
        accent=light?0xff914300:COPPER;
    }

    private int left() { return getX()+SIDE+5; }
    private int top() { return getY()+24; }
    private int available() { return getRight()-left(); }
    private int height(Node n) {
        var chip=board().chip(n.id());
        if (chip!=null) return 22+14*Math.max(chip.inputs().size(),chip.outputs().size());
        int count=Math.max(n.inputs(),n.outputs());
        return n.kind()==ROM && count>1 ? count*44 : Math.max(34,count*12+6);
    }
    public LogicBoard document() { return session.board(); }
    public int signal(int id) { return session.read(id,0); }
    private static LogicBoard board() { return session.board(); }

    private void fit() {
        var list=board().nodes().stream().filter(board()::visible).toList();
        int x=list.stream().mapToInt(n -> n.x()).min().orElse(0);
        int y=list.stream().mapToInt(n -> n.y()).min().orElse(0);
        int w=list.stream().mapToInt(n->n.x()+BOX).max().orElse(BOX)-x;
        int h=list.stream().mapToInt(n->n.y()+height(n)).max().orElse(34)-y;
        fit(x,y,w,h);
    }

    private void fit(int x,int y,int w,int h) {
        zoom=Math.clamp(Math.min((available()-24.0)/w,(getHeight()-50.0)/h),0.35,1.35);
        panX=(available()-w*zoom)/2-x*zoom;
        panY=(getHeight()-24-h*zoom)/2-y*zoom;
    }

    /** Conserver la vue et la sélection, sans reprendre un glisser ou une confirmation. */
    public void restoreView(BoardCanvas previous) {
        group=previous.group;
        first=previous.first;
        bits=previous.bits;
        advanced=previous.advanced;
        categories=previous.categories;
        period=previous.period;
        if (selected.isEmpty()) selected.addAll(previous.selected);
    }

    private void clearGesture() {
        moving=0; wire=null; tool=null; panning=false; placing=false; selected.clear();
        overwrite=""; playing=false;
    }

    private void edit(LogicBoard next) {
        session.edit(next);
        overwrite="";
        panel.message("");
    }

    private void history(boolean redo) {
        clearGesture();
        boolean ok=redo ? session.redo() : session.undo();
        panel.message(ok ? tr("Modification appliquée","Edit applied") : tr("Historique vide","History is empty"));
    }

    private void remove() {
        if (selected.isEmpty()) { panel.message(tr("Choisis un composant à placer","Select a component")); return; }
        edit(board().remove(selected));
        clearGesture();
    }

    private String key() { return "board."+slot; }

    private String chipName="";
    private void chipLibrary() {
        panel.heading(tr("Mes blocs","My blocks"));
        panel.text(tr("Ajoute les entrées et les sorties. Leur ordre va du haut vers le bas.",
                "Add inputs and outputs. Their order runs from top to bottom."));
        panel.field(tr("Nom du bloc","Block name"),chipName,24,v->{chipName=v;overwrite="";});
        panel.pair(tr("Enregistrer le bloc","Save block"),this::saveChip,
                tr("Revenir au circuit","Back to circuit"),()->panel.circuitForm(null));
        panel.button(tr("Ouvrir l’exemple T","Open T example"),()->{
            var toggle=LogicBoard.empty().add(INPUT,0,0,1).add(INPUT,0,70,1)
                    .add(T,116,35,1).add(OUTPUT,232,35,1)
                    .connect(new Port(1,0),new Port(3,0)).connect(new Port(2,0),new Port(3,1))
                    .connect(new Port(3,0),new Port(4,0));
            clearGesture();session.load(toggle);fit();panel.circuitForm(null);
        });
        panel.text(tr("Active l’entrée du haut. Chaque allumage de l’entrée du bas inverse la sortie.",
                "Turn on the top input. Each time the bottom input turns on, the output flips."));
        for (int i=1;i<=12;i++) {
            int index=i;
            String name=library.get("chip.name."+i,"");
            if (name.isEmpty()) continue;
            panel.pair(tr("Insérer ","Insert ")+name,()->useChip(index,name,true),
                    tr("Ouvrir ","Open ")+name,()->useChip(index,name,false));
        }
    }

    private void saveChip() {
        String name=chipName.strip();
        if (name.isEmpty()) {panel.message(tr("Donne un nom à ton bloc.","Name your block."));return;}
        int index=0;
        for (int i=1;i<=12;i++) {
            String existing=library.get("chip.name."+i,"");
            if (existing.equalsIgnoreCase(name)) {
                if (!overwrite.equals(name) || System.nanoTime()>confirmUntil) {
                    overwrite=name;confirmUntil=System.nanoTime()+5_000_000_000L;
                    panel.message(tr("Reclique pour remplacer le bloc ","Click again to replace the saved block ")+name);return;
                }
                index=i;break;
            }
            if (existing.isEmpty() && index==0) index=i;
        }
        if (index==0) {panel.message(tr("12 blocs max · réutilise un nom pour remplacer","You can save 12 blocks. Reuse a name to replace one."));return;}
        try {
            LogicBoard.empty().insertChip(board(),name,0,0);
            if (!library.putPair("chip.name."+index,name,"chip.data."+index,board().encode())) {
                panel.message(tr("Sauvegarde impossible · vérifie le carnet local","Couldn't save. Check your local notebook."));return;
            }
            overwrite="";panel.refresh();
        } catch (IllegalArgumentException ex) {failure(ex);}
    }

    private void useChip(int index,String name,boolean insert) {
        try {
            var saved=LogicBoard.decode(library.get("chip.data."+index,""));
            if (insert) {
                int x=board().nodes().stream().filter(board()::visible).mapToInt(n->n.x()).max().orElse(-110)+110;
                edit(board().insertChip(saved,name,x,0));
            } else session.load(saved);
            clearGesture();fit();panel.circuitForm(null);
        } catch (IllegalArgumentException ex) {failure(ex);}
    }

    private void save() {
        playing=false;
        String data=session.save();
        if (!library.get(key(),"").isEmpty() && (!overwrite.equals(slot+data) || System.nanoTime()>confirmUntil)) {
            overwrite=slot+data;
            confirmUntil=System.nanoTime()+5_000_000_000L;
            panel.message(tr("Reclique pour remplacer le circuit ","Click again to replace saved circuit ")+slot);
            return;
        }
        overwrite="";
        panel.message(library.put(key(),data) ? tr("Circuit enregistré · ","Circuit saved · ")+slot
                : tr("Sauvegarde impossible · vérifie le fichier de sauvegarde","Cannot save. Check the file."));
    }

    private void load(boolean insert) {
        String data=library.get(key(),"");
        if (data.isEmpty()) { panel.message(tr("Emplacement vide","Empty slot")); return; }
        if (insert) {
            int x=board().nodes().stream().mapToInt(n -> n.x()).max().orElse(-110)+110;
            session.insert(data,x,0);
        } else session.open(data);
        clearGesture(); fit();
        panel.message(insert ? tr("Copie modifiable ajoutée au circuit","Added an independent copy you can edit.")
                : tr("Circuit en pause · case ","Circuit paused · slot ")+slot);
    }

    private void choose(Kind k) {
        clearGesture(); tool=k; placing=true;
        panel.message(name(k)+tr(" · Clique dans la grille pour placer"," · Click the grid to place"));
    }

    private @NonNull String name(Kind k) {
        return switch (k) {
            case INPUT -> tr("Entrée","Input"); case OUTPUT -> tr("Sortie","Output");
            case WIRE -> tr("Fil","Wire"); case CLOCK -> tr("Horloge","Clock");
            case REGISTER -> tr("Registre","Register"); case D,T,JK -> tr("Bascule ","Flip-flop ")+k;
            case MUX -> "MUX"; case DECODE -> tr("Décodeur","Decoder");
            case JOIN -> tr("Fusion","Join"); case SPLIT -> tr("Séparer","Split");
            case SUM -> tr("Somme","Sum"); case CARRY -> tr("Retenue","Carry");
            case AND -> tr("ET","AND"); case OR -> tr("OU","OR"); case NOT -> tr("NON","NOT");
            default -> Objects.requireNonNull(k.name());
        };
    }

    private void button(GuiGraphicsExtractor g,int mx,int my,int x,int y,int w,String text,boolean active,
                        String hint,Runnable run) {
        var action=new Action(x,y,w,17,run);
        var caption=Objects.requireNonNull(text);
        actions.add(action);
        boolean hover=action.hit(mx,my);
        if (hover) help=hint;
        g.fill(x,y,x+w,y+17,active?COPPER:tile);
        g.outline(x,y,w,17,hover?live:active?accent:border);
        var font=Minecraft.getInstance().font;
        var label=font.width(caption)>w-4?font.plainSubstrByWidth(caption,w-10)+"…":caption;
        g.text(font,label,x+(w-font.width(label))/2,y+5,active?0xff251a12:ink,false);
    }

    private void controls(GuiGraphicsExtractor g,int mx,int my) {
        int x=getX(),y=getY();
        String[] bar={playing?tr("Pause","Pause"):tr("Lire","Play"),tr("Pas","Step"),
                tr("Annuler","Undo"),tr("Refaire","Redo"),tr("Retirer","Delete"),tr("Cadrer","Fit"),tr("Fichier","File")};
        Runnable[] run={()->playing=!playing,()->{playing=false;session.manualStep();},()->history(false),()->history(true),
                this::remove,this::fit,()->{group=group==4?0:4; first=0; categories=false; clearGesture(); panel.message("");}};
        for (int i=0;i<bar.length;i++) {
            int a=getWidth()*i/bar.length, b=getWidth()*(i+1)/bar.length;
            button(g,mx,my,x+a,y,b-a-2,bar[i],i==0&&playing||i==6&&group==4,
                    i==4?tr("Maj + clic pour étendre la sélection","Shift + click to extend selection"):bar[i],run[i]);
        }
        y=top();
        String[] sections={tr("Portes","Gates"),tr("Logique","Logic"),tr("Mémoire","Memory"),
                tr("Bus","Bus"),tr("Fichier","File")};
        button(g,mx,my,x,y,SIDE,sections[group],true,
                tr("Choisir la famille de composants","Choose a group of components"),()->{
            categories=!categories; first=0; clearGesture(); panel.message("");
        });
        // Même chevron avec la police vanilla, Unicode ou un pack de ressources.
        for(int i=0;i<4;i++) {
            int cy=y+(categories?10-i:7+i);
            g.fill(x+SIDE-14+i,cy,x+SIDE-7-i,cy+1,0xff251a12);
        }
        y+=20;
        if (categories) {
            for(int i=0;i<sections.length;i++) {
                int target=i;
                button(g,mx,my,x,y+i*19,SIDE,sections[i],group==i,sections[i],()->{
                    group=target; categories=false;
                    if(group==3 && bits==1) bits=2;
                });
            }
            return;
        }
        if (group==4) {
            String[] labels={tr("Case ","Slot ")+slot+" ›",tr("Enregistrer","Save"),tr("Ouvrir","Open"),
                    tr("Insérer","Insert"),tr("Nouveau","New"),tr("Exemple","Example"),tr("Mes blocs","My blocks")};
            Runnable[] act={()->{slot=slot%12+1;overwrite="";},this::save,()->load(false),()->load(true),
                    ()->{clearGesture();session.load(LogicBoard.empty());fit();},
                    ()->{clearGesture();session.load(example());fit();},()->{clearGesture();panel.circuitForm(this::chipLibrary);}};
            for(int i=0;i<labels.length;i++) {
                String hint=i==3?tr("Insérer une copie modifiable (indépendante de l’original)","Insert a copy you can edit independently"):labels[i];
                button(g,mx,my,x,y+i*19,SIDE,labels[i],false,hint,act[i]);
            }
            return;
        }
        var entries=GROUPS[group];
        int free=(getBottom()-y-(advanced?80:40))/19;
        int count=entries.length<=free?entries.length:Math.max(1,free-1);
        if (first>=entries.length || count==entries.length) first=0;
        for(int i=first;i<Math.min(first+count,entries.length);i++) {
            Kind k=entries[i];
            button(g,mx,my,x,y,SIDE,name(k),tool==k,name(k)+tr(" · Choisis une case"," · Pick a cell"),()->choose(k));
            y+=19;
        }
        if (count<entries.length)
            button(g,mx,my,x,y,SIDE,tr("Suite","More")+" ›",false,tr("Autres portes","More gates"),
                    ()->first=first+count>=entries.length?0:first+count);
        if (advanced) {
            button(g,mx,my,x,getBottom()-78,SIDE,tr("Réinitialiser","Reset"),false,
                    tr("Remettre le temps et les mémoires à zéro","Reset time and memory"),()->{
                playing=false; session.reset(); panel.message("");
            });
            button(g,mx,my,x,getBottom()-58,SIDE,period+" ms ›",false,
                    tr("Durée d’un pas en temps réel","Real time per step"),()->period=period==800?100:period*2);
        }
        if (advanced || group==3 || bits>1) button(g,mx,my,x,getBottom()-38,SIDE,bits+(bits==1?" bit ›":" bits ›"),false,
                tr("Nombre de bits du bus, du registre et du sélecteur (MUX)","Bit count for bus, register and selector (MUX)"),()->bits=bits==8?(group==3?2:1):bits+1);
        button(g,mx,my,x,getBottom()-18,SIDE,tr("Avancé","Advanced"),advanced,tr("Options avancées","Advanced options"),
                ()->{advanced=!advanced; if (!advanced) bits=group==3?2:1;});
    }
    private int wx(double screen) { return (int)Math.round((screen-left()-panX)/zoom); }
    private int wy(double screen) { return (int)Math.round((screen-top()-panY)/zoom); }
    private int nx(Node n) { return n.id()==moving?dragX:n.x(); }
    private int ny(Node n) { return n.id()==moving?dragY:n.y(); }
    private int pinY(Node n,int index,int count) {
        if (n.kind()==ROM) return ny(n)+channelY(index,n)+17;
        return ny(n)+height(n)*(2*index+1)/(2*count);
    }
    private boolean canvas(double x,double y) {
        return x>=left() && y>=top() && x<getRight() && y<getBottom();
    }

    private Node anchor(Node n) {
        var chip=board().chip(n.id());
        return chip==null?n:board().node(chip.anchor());
    }

    private int endpoint(Port pin,boolean output) {
        var n=board().node(pin.id());
        var chip=board().chip(n.id());
        if (chip==null) return pinY(n,pin.pin(),output?n.outputs():n.inputs());
        return ny(anchor(n))+24+14*(output?chip.outputs():chip.inputs()).indexOf(n.id());
    }

    private Port port(int x,int y,boolean output) {
        for (Node n:board().nodes().reversed()) {
            if (!board().visible(n)) continue;
            var chip=board().chip(n.id());
            if (chip!=null) {
                if (Math.abs(x-nx(n)-(output?BOX:0))>7) continue;
                for (int id:output?chip.outputs():chip.inputs()) {
                    var pin=new Port(id,0);
                    if (Math.abs(y-endpoint(pin,output))<=6) return pin;
                }
                continue;
            }
            int count=output?n.outputs():n.inputs();
            if (Math.abs(x-nx(n)-(output?BOX:0))>7) continue;
            for (int i=0;i<count;i++)
                if (Math.abs(y-pinY(n,i,count))<=6) return new Port(n.id(),i);
        }
        return null;
    }

    private Node hit(int x,int y) {
        for (Node n:board().nodes().reversed())
            if (board().visible(n) && x>=nx(n) && x<nx(n)+BOX && y>=ny(n) && y<ny(n)+height(n)) return n;
        return null;
    }

    private void failure(IllegalArgumentException ex) {
        panel.message(switch (String.valueOf(ex.getMessage())) {
            case "cycle" -> tr("Boucle sans mémoire · ajoute une bascule","Loop detected. Add a flip-flop to break the loop.");
            case "width" -> tr("Largeurs incompatibles · sépare ou fusionne les bits","Bit widths don't match. Use Split or Join.");
            case "name" -> tr("Vérifie le nom du bloc","Check the block name.");
            case "outputs" -> tr("Ajoute une sortie au circuit avant d’enregistrer","Add an output before saving the block.");
            case "empty" -> tr("Circuit vide · ajoute au moins un composant","Empty circuit. Add a component first.");
            case "sessionSize" -> tr("Circuit et état trop volumineux · sauvegarde annulée","Circuit and state too large. Save cancelled.");
            case "format", "value" -> tr("État du circuit invalide · circuit actuel conservé","Invalid circuit state. Current circuit preserved.");
            case "limit" -> tr("Limite de 160 composants atteinte · retire un composant","160-part limit. Remove a part.");
            default -> tr("Action refusée · vérifie les connexions","Action denied. Check the connections.");
        });
    }

    private void connect(Port end) {
        try {
            edit(board().connect(wire,end));
            panel.message(tr("Fil connecté","Wire connected"));
        } catch (IllegalArgumentException ex) { failure(ex); }
        wire=null;
    }

    @Override public void onClick(@NonNull MouseButtonEvent event, boolean twice) {
        double x=event.x(),y=event.y();
        for (var a:actions) if (a.hit(x,y)) {
            try { a.perform.run(); } catch (IllegalArgumentException ex) { failure(ex); }
            return;
        }
        if (!canvas(x,y)) return;
        panel.message("");
        if (tool!=null) { placing=true; return; }
        int cx=wx(x),cy=wy(y);
        Port pin=port(cx,cy,false);
        if (pin!=null) {
            if (wire!=null) connect(pin);
            else edit(board().unplug(pin));
            return;
        }
        wire=port(cx,cy,true);
        if (wire!=null) { panel.message(tr("Vise une entrée à gauche du composant","Aim at an input on the left side of the component.")); return; }
        startX=x; startY=y;
        var n=hit(cx,cy);
        if (n==null) { panning=true; selected.clear(); return; }
        if (Minecraft.getInstance().hasShiftDown()) {
            if (!selected.add(n.id())) selected.remove(n.id());
            panel.message(tr("Sélection · ","Selection · ")+selected.size());
            return;
        }
        selected.clear();
        selected.add(n.id());
        moving=n.id();
        dragX=n.x();dragY=n.y();
    }

    @Override protected void onDrag(@NonNull MouseButtonEvent e,double dx,double dy) {
        if (panning) { panX+=dx;panY+=dy; }
        if (moving!=0) {
            var n=board().node(moving);
            dragX=n.x()+(int)Math.round((e.x()-startX)/zoom);
            dragY=n.y()+(int)Math.round((e.y()-startY)/zoom);
        }
    }

    @Override public void onRelease(@NonNull MouseButtonEvent event) {
        double x=event.x(),y=event.y();
        try {
            if (!canvas(x,y)) return;
            int cx=wx(x),cy=wy(y);
            if (placing && tool!=null) {
                int width=tool==JOIN || tool==SPLIT ? Math.max(2,bits) : tool.bus()?bits:1;
                int id=board().nextId();
                edit(board().add(tool,cx-BOX/2,cy-17,width));
                selected.clear();
                selected.add(id);
                tool=null;
            } else if (wire!=null) {
                var end=port(cx,cy,false);
                if (end!=null) connect(end);
            } else if (moving!=0) {
                var n=board().node(moving);
                if (Math.hypot(x-startX,y-startY)>3) edit(board().replace(n.at(dragX,dragY)));
                else if (board().chip(n.id())==null && n.kind()==INPUT) {
                    if (board().links().stream().anyMatch(link -> link.to().id()==n.id()))
                        panel.message(tr("Retire le fil de cette entrée pour changer sa valeur.","Disconnect this input to change its value."));
                    else session.setInput(moving,(n.value()+1)%(1<<n.width()));
                }
            }
        } catch (IllegalArgumentException ex) { failure(ex); }
        finally { moving=0; panning=false; placing=false; }
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if (!canvas(x,y)) return false;
        int cx=wx(x),cy=wy(y);
        zoom=Math.clamp(zoom*Math.pow(1.15,vertical),0.35,2.4);
        panX=x-left()-cx*zoom;panY=y-top()-cy*zoom;
        return true;
    }

    @Override public boolean keyPressed(@NonNull KeyEvent e) {
        if (e.input()==com.mojang.blaze3d.platform.InputConstants.KEY_DELETE) { remove(); return true; }
        return super.keyPressed(e);
    }

    private @NonNull String value(int v,int width) {
        return v<0 ? "?" : Objects.requireNonNull(Integer.toBinaryString((1<<width)|v).substring(1));
    }

    private static String range(int pin,int count,int size) {
        int low=(count-pin-1)*8;
        return size==1 ? String.valueOf(low) : (low+size-1)+"–"+low;
    }

    private @NonNull String caption(Node n) {
        if (n.kind()==INPUT || n.kind()==OUTPUT) {
            for (var link:board().links()) {
                if (link.from().id()==n.id() && n.kind()==INPUT) {
                    var dest=board().node(link.to().id());
                    if (dest.kind()==ROM) return dest.inputs()==1 ? tr("Adresse","Address")
                            : "A"+range(link.to().pin(),dest.inputs(),n.width());
                } else if (link.to().id()==n.id() && n.kind()==OUTPUT) {
                    var src=board().node(link.from().id());
                    if (src.kind()==ROM) return src.outputs()==1 ? tr("Mot","Word")
                            : "D"+range(link.from().pin(),src.outputs(),n.width());
                }
            }
        }
        return name(n.kind());
    }

    private void drawChip(GuiGraphicsExtractor g,Node n,LogicBoard.Chip chip,int mx,int my) {
        int x=nx(n),y=ny(n);
        var font=Minecraft.getInstance().font;
        g.fill(x,y,x+BOX,y+height(n),tile);
        g.outline(x,y,BOX,height(n),selected.contains(n.id())?accent:border);
        g.centeredText(font,font.plainSubstrByWidth(Objects.requireNonNull(chip.name()),BOX-6),x+BOX/2,y+5,accent);
        g.horizontalLine(x+3,x+BOX-4,y+16,border);
        if (mx>=x && mx<x+BOX && my>=y && my<y+height(n)) help=chip.name();
        for (boolean out:new boolean[]{false,true}) {
            int index=0;
            for (int id:out?chip.outputs():chip.inputs()) {
                int px=x+(out?BOX:0),py=y+24+index*14;
                int signal=session.read(id,0),width=board().node(id).width();
                boolean hover=Math.abs(mx-px)<=7 && Math.abs(my-py)<=6;
                int color=hover?accent:signal>0?live:signal==0?muted:accent;
                g.fill(px-3,py-3,px+4,py+4,color);
                String label=(out?tr("S","O"):tr("E","I"))+(++index);
                g.centeredText(font,label,x+(out?BOX-16:16),py-4,color);
                if (hover) help=chip.name()+" · "+label+" · "+width+" bit"+(width>1?"s":"")+" · "+value(signal,width);
            }
        }
    }

    private void drawNode(GuiGraphicsExtractor g,Node n,int mx,int my) {
        if (!board().visible(n)) return;
        var chip=board().chip(n.id());
        if (chip!=null) {drawChip(g,n,chip,mx,my);return;}
        int x=nx(n),y=ny(n),h=height(n);
        var font=Minecraft.getInstance().font;
        int val=session.read(n.id(),0);
        int color=val<0?muted:val==0?ink:live;
        g.fill(x,y,x+BOX,y+h,tile);
        g.outline(x,y,BOX,h,selected.contains(n.id())?accent:border);
        int center=n.kind()==ROM ? y+channelY(0,n)+17 : y+h/2;
        g.centeredText(font,caption(n),x+BOX/2,center-10,ink);
        if (n.kind()==ROM) {
            var data=Objects.requireNonNull(n.rom());
            g.centeredText(font,data.capacity()+"×"+data.image().width(),x+BOX/2,center+2,accent);
        } else {
            StringBuilder word=new StringBuilder();
            for(int i=0;i<n.outputs();i++) word.append(value(session.read(n.id(),i),n.outputWidth(i)));
            g.centeredText(font,Objects.requireNonNull(word.toString()),x+BOX/2,center+2,color);
        }
        for (int side=0;side<2;side++) {
            boolean out=side==1;
            int px=x+(out?BOX:0),count=out?n.outputs():n.inputs();
            for(int i=0;i<count;i++) {
                int py=pinY(n,i,count);
                int signal=out?session.read(n.id(),i):session.input(n.id(),i);
                boolean hover=Math.abs(mx-px)<=7 && Math.abs(my-py)<=6;
                int c=hover?accent:signal>0?live:signal==0?muted:accent;
                g.fill(px-3,py-3,px+4,py+4,c);
                if (signal<0) g.fill(px-2,py-2,px+3,py+3,tile);
                if (hover) {
                    String label=(out?tr("Sortie ","Output "):tr("Entrée ","Input "))+(i+1);
                    if (!out && n.kind().storage() && i==count-1) label=tr("Horloge ↑","Clock ↑");
                    if (!out && n.kind()==MUX && i==2) label=tr("Sélection","Select");
                    if ((out && n.kind()==SPLIT)||(!out && n.kind()==JOIN)) label="Bit "+(count-i-1);
                    int size=out?n.outputWidth(i):n.inputWidth(i);
                    if (n.kind()==ROM) label=(out ? tr("Données ","Data ") : tr("Adresse ","Address "))+range(i,count,size);
                    help=label+" · "+size+" bit"+(size>1?"s":"")+" · "+value(signal,size);
                }
            }
        }
    }

    private void drawWire(GuiGraphicsExtractor g,Port src,int ex,int ey) {
        var n=anchor(board().node(src.id()));
        int sx=nx(n)+BOX, sy=endpoint(src,true);
        int mid=(sx+ex)/2+Math.floorMod(src.id()*5+src.pin()*3,13)-6;
        int v=session.read(src.id(),src.pin());
        int color=v<0?accent:v==0?muted:live;
        if (ex>=sx+18) {
            g.horizontalLine(sx,mid,sy,color);
            g.verticalLine(mid,Math.min(sy,ey),Math.max(sy,ey),color);
            g.horizontalLine(mid,ex,ey,color);
        } else {
            int lane=Math.min(sy,ey)-height(n)/2-12;
            g.horizontalLine(sx,sx+8,sy,color);
            g.verticalLine(sx+8,lane,sy,color);
            g.horizontalLine(ex-8,sx+8,lane,color);
            g.verticalLine(ex-8,lane,ey,color);
            g.horizontalLine(ex-8,ex,ey,color);
        }
    }
    @Override protected void extractWidgetRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
        long now=System.nanoTime();
        if (playing && now>=nextTick) {
            session.step();
            nextTick=now+period*1_000_000L;
        }
        help="";
        actions.clear();
        controls(g,mx,my);
        g.fill(left(),top(),getRight(),getBottom(),surface);
        g.enableScissor(left(),top(),getRight(),getBottom());
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate((float)(left()+panX),(float)(top()+panY));
        pose.scale((float)zoom);
        int px=wx(mx),py=wy(my);
        int spacing=zoom<0.7?32:16;
        for(int x=Math.floorDiv(wx(left()),spacing)*spacing;x<wx(getRight());x+=spacing)
            for(int y=Math.floorDiv(wy(top()),spacing)*spacing;y<wy(getBottom());y+=spacing)
                g.fill(x,y,x+1,y+1,border);
        for (var link:board().links()) {
            var owner=board().chip(link.from().id());
            if (owner!=null && owner==board().chip(link.to().id()) && !owner.outputs().contains(link.from().id())) continue;
            var n=anchor(board().node(link.to().id()));
            drawWire(g,link.from(),nx(n),endpoint(link.to(),false));
        }
        if (wire!=null) drawWire(g,wire,px,py);
        for (var n:board().nodes()) drawNode(g,n,px,py);
        if (tool!=null && canvas(mx,my)) {
            g.outline(px-BOX/2,py-17,BOX,34,accent);
            g.centeredText(Minecraft.getInstance().font,name(tool),px,py-4,accent);
        }
        pose.popMatrix();
        g.disableScissor();
        if (canvas(mx,my) && help.isEmpty()) {
            var n=hit(px,py);
            if (n!=null) help=switch(n.kind()) {
                case ROM -> tr("Sélectionne la ROM puis Assembleur → Remplacer ROM · poids fort en haut",
                        "Select the ROM, then choose Assembler → Replace ROM. The high bit is at the top.");
                case INPUT -> tr("Clic pour changer la valeur · Glisser pour déplacer le composant","Click to toggle · Drag to move the component");
                case JK -> tr("De haut en bas · J, K, horloge","Top to bottom · J, K, clock");
                case D,T,REGISTER -> tr("Donnée en haut · Horloge en bas","Data above · Clock below");
                case CLOCK -> tr("Pas inverse le signal une fois. Lire lance l’horloge.","Step flips the signal once. Play starts the clock.");
                case DECODE -> tr("Deux bits en entrée · Sorties 0 à 3","Two input bits · Outputs 0 to 3");
                case MUX -> tr("Entrées 0 et 1 · sélection en bas","Inputs 0 and 1 · select at the bottom");
                case JOIN,SPLIT -> tr("Le bit du haut compte le plus.","The top bit has the highest value.");
                case OUTPUT -> tr("Sortie · ? = signal manquant ou non calculé","Output · ? means the signal is missing or hasn't been calculated yet.");
                default -> tr("Glisser pour déplacer · Clic sur une entrée pour débrancher","Drag to move · Click an input to disconnect");
            };
        }
        if (help.isEmpty() && group==4) help=tr("Insérer ajoute une copie indépendante à droite","Insert adds an independent copy on the right");
        if (help.isEmpty()) help=tr("Clique sur une entrée · Relie droite → gauche · Molette pour zoomer",
                "Click an input · Connect right → left · Scroll to zoom");
        panel.hint("Simulation · t"+session.tick()+"   "+help);
    }

    @Override protected void updateWidgetNarration(@NonNull NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }
}
