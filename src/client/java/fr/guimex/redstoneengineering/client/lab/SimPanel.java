package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.client.builder.BuilderTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.lab.CircuitStencil;
import fr.guimex.redstoneengineering.workbench.Notebook;
import net.fabricmc.loader.api.FabricLoader;
import fr.guimex.redstoneengineering.lab.Circuit.Cell;
import fr.guimex.redstoneengineering.lab.Circuit.Gate;
import fr.guimex.redstoneengineering.lab.Circuit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

import static fr.guimex.redstoneengineering.client.lab.LabTools.*;
import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;
import static fr.guimex.redstoneengineering.lab.Circuit.name;

/** Éditeur à deux voies. Les commandes manipulent un graphe local immuable. */
final class SimPanel {
    private static Circuit circuit = Circuit.halfAdder();
    private static String inputs = "00 01 10 11", measured = "", comparison = "";
    private static String applied = inputs;
    private static String stride = "2", offset = "0", provenance = "";
    private static int selected = 2, position, speed = 4;
    private static int fault = -1, stop = -1, healthyPosition;
    private static boolean timed = true, playing;
    private static long next;
    private static Circuit.Run run = circuit.simulate(inputs,true,-1);
    private static final Notebook blocks = new Notebook(FabricLoader.getInstance().getConfigDir().resolve("re-circuit-blocks.json"));
    private static int module = 1, slice = 1;
    private static boolean withInputs, overwrite;
    private static String label = "S/C";
    private static Circuit previous;

    private SimPanel() {}
    static void resetMeasurements() { measured=""; comparison=""; provenance=""; }
    static String outputs() { return String.join(" ",run.outputs()); }

    private static void set(Circuit value) {
        var nextRun = value.simulate(inputs,timed,-1);
        if (!circuit.equals(value)) previous = circuit;
        overwrite = false;
        circuit = value;
        applied = inputs;
        run = nextRun;
        position = 0;
        playing = false;
        comparison = "";
        fault = -1;
    }

    private static Cell current() {return circuit.cells().get(selected-2);}

    private static void move(int delta) {
        position = Math.clamp(position + delta, 0, run.frames().size()-1);
        if (position == run.frames().size()-1 || run.frames().get(position).event().node() == stop) playing = false;
    }

    private static String status() {
        if (playing && System.nanoTime() >= next) {
            move(1);
            next = System.nanoTime() + 1_000_000_000L/speed;
        }
        var f = run.frames().get(position);
        return (playing ? "▶ " : "Ⅱ ") + (position+1) + "/" + run.frames().size() + " t" + f.tick()
                + "  AB " + f.state().substring(0,2) + "  " + name(f.event().node()) + "←" + f.event().value()
                + "  SC " + f.output() + (fault < 0 ? "" : tr("   Défaut ", "   Fault ") + name(fault));
    }

    static void show(Panel p) {
        playing = false;
        switch (p.tabs(tr("Vue","View"),tr("Éditer","Edit"),tr("Essais","Tests"),tr("Mesure","Probes"),tr("Blocs","Blocks"))) {
            case 1 -> edit(p);
            case 2 -> trials(p);
            case 3 -> compare(p);
            case 4 -> modules(p);
            default -> playback(p);
        }
    }

    private static void playback(Panel p) {
        p.custom(new Grid(p,false));
        p.live(SimPanel::status);
        p.pair(tr("◀ Retour","◀ Back"),()->{playing=false;move(-1);},
                tr("Pas  ▶","Step  ▶"),()->{playing=false;move(1);});
        p.pair(tr("Lecture / pause","Play / pause"),()->{
            if (position==run.frames().size()-1) position=0;
            playing=!playing;
            next=System.nanoTime();
        },speed + tr(" év./s"," events/s"),()->{speed=speed==16?1:speed*2;p.refresh();});
        p.pair(tr("Entrées suivantes","Next inputs"),()->{
            playing=false;
            int row=run.frames().get(position).row();
            if(position==run.ends().get(row))row=(row+1)%run.ends().size();
            position=run.ends().get(row);
        },tr("Fin de séquence","End of sequence"),()->{
            playing=false;
            position=run.frames().size()-1;
        });
        p.heading(tr("Valeurs dans le circuit","Values inside the circuit"));
        p.live(()-> {
            var f = run.frames().get(position);
            return tr("Couple ", "Pair ") + (f.row()+1) + " · 2/3 " + f.state().substring(2,4)
                    + " · 4/5 " + f.state().substring(4,6) + " · 6/7 " + f.state().substring(6,8);
        });
        p.live(()-> {
            var event = run.frames().get(position).event();
            if (event.node() < 2) return tr("Entrée ", "Input ") + name(event.node());
            var c = circuit.cells().get(event.node() - 2);
            return name(event.node()) + " ← " + c.gate() + "(" + name(c.left())
                    + (c.gate().binary() ? ", " + name(c.right()) : "") + ") · " + (timed ? c.delay() : 0) + " RT";
        });
    }

    private static void edit(Panel p) {
        p.custom(new Grid(p,true));
        var cell = current();
        p.heading(name(selected)+"  ·  "+cell.gate()+"  ←  "+name(cell.left())+(cell.gate().binary()?" / "+name(cell.right()):""));
        p.pair(tr("Changer de porte","Change gate"),safe(p,()->{
            Gate[] gates=Gate.values();
            set(circuit.with(selected,new Cell(gates[(cell.gate().ordinal()+1)%gates.length],cell.left(),cell.right(),cell.delay())));
            p.refresh();
        }),tr("Délai ","Delay ")+cell.delay()+" RT",safe(p,()->{
            set(circuit.with(selected,new Cell(cell.gate(),cell.left(),cell.right(),(cell.delay()+1)%16)));
            p.refresh();
        }));
        p.pair(tr("Insérer S/C ici","Insert S/C here"),safe(p,()->{
            int column=selected/2;
            set(circuit.insertAdder(column,column*2-2,column*2-1));p.refresh();
        }),tr("Démo S/C","S/C demo"),safe(p,()->{set(Circuit.halfAdder());p.refresh();}));
        p.pair(tr("Fils seuls","Wires only"),safe(p,()->{set(Circuit.empty());p.refresh();}),
                timed?tr("Avec délais","With delays"):tr("Instantané","Instant"),()->{
                    timed=!timed;run=circuit.simulate(applied,timed,fault);position=0;comparison="";p.refresh();
                });
        p.pair(stop<0?tr("Arrêt ici","Break here"):tr("Retirer point d’arrêt ","Clear stop ")+name(stop),
                ()->{stop=stop<0?selected:-1;p.refresh();},
                fault<0?tr("Forcer à 0","Force to 0"):tr("Sans panne","No fault"),()->{
                    if(fault<0){healthyPosition=position;fault=selected;}
                    else{fault=-1;position=healthyPosition;}
                    run=circuit.simulate(applied,timed,fault);comparison="";p.refresh();
                });
        if (previous != null) p.button(tr("Revenir au montage précédent", "Restore previous circuit"),
                safe(p, () -> { set(previous); p.refresh(); }));
        p.text(tr("Glisse une porte sur la grille. Relie sa sortie à une entrée à droite. S indique la somme et C la retenue.",
                "Drag a gate onto the grid. Connect its output to an input on the right. S shows the sum and C the carry."));
        if (fault >= 0) {
            var healthy = circuit.simulate(applied, timed, -1);
            int row = healthy.firstDifference(outputs());
            p.text(row < 0 ? tr("Aucun effet sur S/C", "No effect on SC") :
                    tr("Premier effet · ligne ", "First effect · row ") + (row + 1) + " · "
                            + healthy.outputs().get(row) + " → " + run.outputs().get(row));
        }
    }

    private static void modules(Panel p) {
        p.heading(tr("Mes circuits réutilisables", "My reusable circuits"));
        String key = "pair." + module;
        String saved = blocks.get(key, "");
        p.pair(tr("Bloc ", "Block ") + module + " / 8", () -> {
            module = module % 8 + 1;
            overwrite = false;
            p.refresh();
        }, tr("Colonne ", "Column ") + (selected / 2), () -> {
            selected = (selected / 2 % 4 + 1) * 2;
            overwrite = false;
            p.refresh();
        });
        if (saved.isEmpty()) p.text(tr("Emplacement libre", "Empty slot"));
        else {
            int delimiter = saved.indexOf('\n');
            try {
                if (delimiter < 1 || delimiter > 24) throw new IllegalArgumentException();
                Circuit block = Circuit.read(saved.substring(delimiter + 1));
                p.text(saved.substring(0, delimiter) + " · " + block.span() + " col. · SC "
                        + String.join(" ", block.simulate("00 01 10 11", true, -1).outputs()));
                p.pair(tr("Insérer", "Insert"), safe(p, () -> {
                    set(circuit.insert(selected / 2, block));
                    p.tab(1);
                }), tr("Ouvrir", "Open"), safe(p, () -> { set(block); p.tab(1); }));
            } catch (IllegalArgumentException ex) {
                p.text(tr("Bloc illisible · choisis une autre case", "Unreadable block. Choose another slot."));
                return;
            }
        }
        p.field(tr("Nom du bloc", "Block name"), label, 24, s -> { label = s; overwrite = false; });
        p.button(overwrite ? tr("Confirmer le remplacement", "Confirm overwrite") : tr("Enregistrer ce circuit", "Save this circuit"), safe(p, () -> {
            if (!Permissions.allowed(Permissions.Right.LAB)) throw new IllegalArgumentException("LAB");
            if (label.isBlank() || label.chars().anyMatch(Character::isISOControl)) throw new IllegalArgumentException("1…24");
            if (!saved.isEmpty() && !overwrite) { overwrite = true; p.refresh(); return; }
            if (!blocks.put(key, label.strip() + "\n" + circuit.export()))
                throw new LabTools.PlayerHint(tr("Écriture refusée · vérifie le fichier de sauvegarde", "Write failed. Check the file."));
            overwrite = false;
            p.refresh();
        }));
        p.text(tr("Les entrées viennent de la colonne précédente · le bloc remplace les colonnes qu’il occupe",
                "Inputs come from the previous column. The block replaces the columns it occupies."));
        p.heading(tr("Vers Construction", "Builder exchange"));
        p.button(tr("Tranche ", "Slice ") + slice + " / 12", () -> { slice = slice % 12 + 1; p.refresh(); });
        p.pair(tr("Vers tranche", "To slice"), safe(p, () -> {
            var stencil = CircuitStencil.encode(circuit);
            if (!BuilderTools.saveNewSlice(slice, stencil)) throw new LabTools.PlayerHint(tr("Place libre requise · change de tranche", "Empty slot required. Choose another slice."));
            p.message(tr("Copie vérifiée pour les 4 paires d’entrées A et B", "Copy verified for all 4 input pairs A and B"));
        }), tr("Lire tranche", "Read slice"), safe(p, () -> {
            var loaded = CircuitStencil.decode(BuilderTools.readSlice(slice));
            CircuitStencil.encode(loaded);
            set(loaded);
            p.tab(1);
        }));
        p.text(tr("Grille de 4 × 3. Deux lignes vers l’est, avec fils et répéteurs de 1 à 4 RT (0,1 à 0,4 s). Aucun bloc posé.",
                "4 × 3 grid. Two eastbound lines of wires and repeaters set to 1–4 RT (0.1–0.4 s). No blocks placed."));
    }

    private static void trials(Panel p) {
        p.field(tr("Entrées A et B · 64 paires maximum","Inputs A and B · up to 64 pairs"),inputs,191,s->inputs=s);
        p.primary(tr("Recalculer la séquence","Apply sequence"),safe(p,()->{set(circuit);p.refresh();}));
        p.text("AB  " + applied + "\nSC  " + String.join(" ",run.outputs()));
        p.button(tr("Voir la dernière sortie","Show final output"), () -> {
            position=run.frames().size()-1;
            p.tab(0);
        });
        exchange(p);
    }

    private static void compare(Panel p) {
        p.heading(tr("Comparer au circuit","Compare with circuit"));
        p.text(tr("Saisis les sorties S/C après stabilisation (ordre AB) · ? si mesure absente",
                "Wait for the outputs to settle, then enter SC in AB order. Use ? for a missing reading."));
        p.toggle(tr("Inclure A et B · ABSC", "Include A and B · ABSC"), withInputs, () -> {
            withInputs = !withInputs;
            resetMeasurements();
            p.refresh();
        });
        p.field(withInputs ? "ABSC" : tr("Relevé S/C","SC trace"),measured,320,s->{measured=s;provenance="";comparison="";});
        p.field(tr("Temps entre deux mesures en ticks de jeu (GT)","Time between readings in game ticks (GT)"),stride,3,s->stride=s);
        p.field(tr("Nombre de ticks à remonter depuis la dernière mesure","Ticks to go back from the latest reading"),offset,3,s->offset=s);
        p.button(withInputs ? tr("Lire quatre sondes ABSC", "Read four ABSC probes") : tr("Lire P1/P2","Read P1/P2"),safe(p,()->{
            var capture=capture(withInputs ? 4 : 2,run.ends().size(),integer(stride,1,511),integer(offset,0,511));
            measured=capture.observation();
            String interval=measured.contains("?")
                    ? tr("Incomplète · vérifie le pas et les sondes","Incomplete · check spacing and probes")
                    : "GT "+capture.start()+"…"+capture.end();
            provenance=tr("Capture réelle  ·  ","Physical snapshot  ·  ")
                    +interval+"  Δ "+capture.stride()+"  ·  "+measured;
            comparison="";
            p.refresh();
        }));
        p.live(()->provenance);
        p.primary(tr("Chercher le premier écart","Find first mismatch"),safe(p,()->{
            var result=Circuit.compare(run, measured, withInputs);
            int index=result.row();
            if(index<0) comparison=result.firstUnknown()<0 ? tr("Toutes les lignes concordent","All rows match")
                    : tr("Relevé incomplet · lignes vérifiées ", "Incomplete data · checked rows ") + result.checked();
            else if(index>=run.ends().size()) comparison=tr("Relevé trop long · retire les valeurs en trop","Trace too long. Remove extra readings.");
            else{
                position=run.ends().get(index);
                playing=false;
                var msg=new StringBuilder(tr("Ligne ","Row ")+(index+1)+" · " + (withInputs ? "ABSC " : "SC ")
                        + result.expected()+" / "+result.measured()+"\n");
                if (result.inputMismatch()) msg.append(tr("Entrées différentes · vérifie le pas et l’ordre des sondes",
                        "Inputs differ. Check sample spacing and probe order."));
                else {
                    msg.append(tr("Dépendances simulées", "Simulated dependencies"));
                    for (int n = 8; n <= 9; n++) {
                        int pin = result.expected().length() - 10 + n;
                        if (result.expected().charAt(pin) == result.measured().charAt(pin)) continue;
                        msg.append("\n").append(name(n)).append(" ← ");
                        for (var e : circuit.causes(run, index, n))
                            msg.append("t").append(e.tick()).append(" ").append(name(e.node())).append("=").append(e.value()).append("   ");
                    }
                }
                comparison=msg.toString();
            }
            if (result.firstUnknown() >= 0)
                comparison += tr("\nPremière mesure absente · ", "\nFirst missing reading · ") + (result.firstUnknown()+1);
            p.refresh();
        }));
        p.live(()->comparison);
    }

    private static void exchange(Panel p) {
        p.heading(tr("Échanger un circuit par copier-coller","Share a circuit by copying and pasting"));
        p.pair(tr("Copier le circuit","Copy circuit"),()->copy(p,circuit.export()),
                tr("Importer un circuit","Import circuit"),safe(p,()->{set(Circuit.read(paste()));p.refresh();}));
        p.text(tr("Schéma expérimental sans pose. Fil · 0 RT. Répéteur · 1 à 4 RT (0,1 à 0,4 s). Inverseur · 1 RT (0,1 s).",
                "Experimental diagram only. Wire · 0 RT. Repeater · 1 to 4 RT (0.1 to 0.4 s). Inverter · 1 RT (0.1 s)."));
        p.pair(tr("Copier le schéma","Copy diagram"),safe(p,()->copy(p,circuit.schematic())),
                tr("Importer un schéma","Import diagram"),safe(p,()->{set(Circuit.fromSchematic(paste()));p.refresh();}));
    }

    private static final class Grid extends AbstractWidget {
        private static final @NonNull String[] PALETTE = { "FIL", "NOT", "XOR", "AND", "OR", "S/C" };
        private final Panel panel;
        private final boolean editable;
        int from=-1;

        Grid(Panel panel, boolean editable) {
            super(0,0,Math.min(278,panel.contentWidth()),editable ? 94 : 70, Component.literal(tr("Circuit virtuel","Virtual circuit")));
            this.panel=panel;
            this.editable=editable;
        }

        int pitch(){return getWidth()/5;}
        int box(){return pitch()-8;}
        int x(int n){return getX()+4+n/2*pitch();}
        int y(int n){return getY()+4+n%2*34;}

        int hit(MouseButtonEvent e){
            for(int i=0;i<10;i++){
                if(e.x()>=x(i)&&e.x()<x(i)+box()&&e.y()>=y(i)&&e.y()<y(i)+28)return i;
            }
            return -1;
        }

        @Override public void onClick(@NonNull MouseButtonEvent e, boolean twice) {
            from = hit(e);
            if (editable && e.y() >= getY() + 72 && e.y() < getBottom())
                from = 10 + Math.clamp((int)(e.x()-getX()) * PALETTE.length / getWidth(), 0, PALETTE.length-1);
            playing = false;
        }

        private void drop(int source, int to, boolean lower) {
            if (source < 10) set(circuit.connect(source, to, lower));
            else if (source == 15) {
                int upper = to / 2 * 2;
                set(circuit.insertAdder(to / 2, upper - 2, upper - 1));
            } else {
                Gate gate = Gate.values()[source - 10];
                int upper = to / 2 * 2;
                int left = gate.binary() ? upper - 2 : to - 2;
                set(circuit.with(to, new Cell(gate, left, gate.binary() ? upper - 1 : left,
                        gate == Gate.WIRE ? 0 : gate == Gate.XOR ? 2 : 1)));
            }
        }
        @Override public void onRelease(@NonNull MouseButtonEvent e){
            int to=hit(e);
            if(to>=2 && from>=0){
                selected=to;
                if(!editable) {
                    panel.tab(1);
                    from=-1;
                    return;
                }
                if(from!=to){
                    safe(panel,()->drop(from,to,e.y()>=y(to)+14)).run();
                }
                panel.refresh();
            }
            from=-1;
        }

        void wire(GuiGraphicsExtractor g,int src,int dst,int offset,int color){
            int x0=x(src)+box(),x1=x(dst),mid=x1-(offset==8?6:3);
            int y0=y(src)+14,y1=y(dst)+offset;
            int lane=getY()+(offset==8?2:67);
            if(dst/2-src/2>1){
                g.horizontalLine(x0,x0+4,y0,color);
                g.verticalLine(x0+4,Math.min(lane,y0),Math.max(lane,y0),color);
                x0+=4;y0=lane;
            }
            g.horizontalLine(x0,mid,y0,color);
            g.verticalLine(mid,Math.min(y0,y1),Math.max(y0,y1),color);
            g.horizontalLine(mid,x1,y1,color);
        }

        @Override protected void extractWidgetRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta){
            var font=Minecraft.getInstance().font;
            var state=run.frames().get(position).state();
            Industrial.frame(g,getX(),getY(),getWidth(),getHeight(),100);
            for(int n=2;n<10;n++){
                Cell c=circuit.cells().get(n-2);
                wire(g,c.left(),n,c.gate().binary()?8:15,n==selected?Industrial.COPPER:Industrial.EDGE);
                if(c.gate().binary())wire(g,c.right(),n,22,n==selected?Industrial.COPPER:Industrial.EDGE);
            }
            for(int n=0;n<10;n++){
                int x=x(n),y=y(n);
                g.fill(x,y,x+box(),y+28,state.charAt(n)=='1'?0xFF51432F:0xFF262627);
                int ink=fault==n?0xFFFF8484:n==selected?Industrial.COPPER:n==stop?0xFFDD91FF:Industrial.DIM;
                g.outline(x,y,box(),28,ink);
                g.centeredText(font,(stop==n?"*":"")+name(n)+" "+state.charAt(n),x+box()/2,y+3,ink);
                String label=n<2?"IN":Objects.requireNonNull(circuit.cells().get(n-2).gate().name());
                if(font.width(label)>box()-2 && label.equals("CARRY")) label="C+";
                g.centeredText(font,label,x+box()/2,y+16,Industrial.TEXT);
            }
            if (editable) for (int i = 0; i < PALETTE.length; i++) {
                int left = getX() + i * getWidth() / PALETTE.length;
                int right = getX() + (i + 1) * getWidth() / PALETTE.length;
                int color = from == 10 + i ? Industrial.COPPER : Industrial.DIM;
                g.outline(left+1, getY()+72, right-left-2, 20, color);
                g.centeredText(font, i==0 ? tr("FIL","WIRE") : PALETTE[i], (left+right)/2, getY()+78, color);
            }
            if (editable && from >= 10 && mx>=getX() && mx<getRight() && my>=getY() && my<getBottom()) {
                int px = Math.clamp(mx, getX()+15, getRight()-15), py = Math.clamp(my, getY()+7, getBottom()-7);
                g.fill(px-15,py-7,px+15,py+7,0xFF403322);
                g.centeredText(font,from==10 ? tr("FIL","WIRE") : PALETTE[from-10],px,py-4,Industrial.COPPER);
            }
            if(editable&&from>=0&&from<10&&mx>=getX()&&mx<getRight()&&my>=getY()&&my<getBottom()){
                g.horizontalLine(Math.min(x(from)+box()-2,mx),Math.max(x(from)+box()-2,mx),y(from)+14,Industrial.COPPER);
                g.verticalLine(mx,Math.min(y(from)+14,my),Math.max(y(from)+14,my),Industrial.COPPER);
            }
        }

        @Override protected void updateWidgetNarration(@NonNull NarrationElementOutput output){defaultButtonNarrationText(output);}
    }
}
