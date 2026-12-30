package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.builder.RomWriter;
import fr.guimex.redstoneengineering.builder.RomWriter.Phase;
import fr.guimex.redstoneengineering.builder.RomSafety.Diagnostic;
import fr.guimex.redstoneengineering.builder.RomMemory;
import fr.guimex.redstoneengineering.builder.RomWriter.View;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

import static com.mojang.blaze3d.platform.InputConstants.KEY_PAGEDOWN;
import static com.mojang.blaze3d.platform.InputConstants.KEY_PAGEUP;
import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Vue du travail serveur. Seul le bouton de confirmation transmet le jeton de l’aperçu affiché. */
public final class RomWriteScreen extends LabScreen {
    private static final int TOP = 124, ROW = 12;
    private final Screen parent;
    private final boolean light;
    private final int paper, ink, muted, accent, ok, highlight;
    private Phase phase = Phase.IDLE;
    private View displayed;
    private long token;
    private int first, offset;
    private boolean overview;
    private int paddingStart=-1;
    private int[] changes=new int[0];
    private String detail = "";

    public RomWriteScreen(Screen parent) {
        super(Component.literal(tr("Programmation ROM","ROM programming")));
        this.parent = parent;
        light = parent instanceof RomScreen rom && rom.lightTheme();
        paper = light ? 0xFFF9F4EB : Industrial.SURFACE;
        ink = light ? 0xFF152A3B : Industrial.TEXT;
        muted = light ? 0xFF405161 : Industrial.DIM;
        accent = light ? 0xFF884009 : Industrial.COPPER;
        ok = light ? 0xFF00614E : 0xFF6FE1C0;
        highlight = light ? 0xFFD8E1E3 : 0xFF2C3439;
    }

    private boolean matches(View current) {
        return displayed!=null && phase==current.phase() && token==current.token()
                && java.util.Objects.equals(displayed.operation(),current.operation());
    }

    private void button(int x,int y,int w,String name,Runnable action,boolean primary) {
        addRenderableWidget(new Industrial.Control(font,x,y,w,18,Objects.requireNonNull(name),() -> {
            if (!Workbench.labAccess()) { minecraft.gui.setScreen(null); return; }
            if (matches(RomJobs.view())) action.run();
        },primary ? Industrial.Style.PRIMARY : Industrial.Style.PLAIN,false,ItemStack.EMPTY));
    }

    private void command(int column,String label,Runnable action,boolean primary) {
        int start = (width-16)*column/3;
        button(8+start,32,(width-16)*(column+1)/3-start-2,label,action,primary);
    }

    @Override protected void init() {
        var current = RomJobs.view();
        if (!matches(current)) {
            first = offset = 0; detail = ""; overview=false;
            changes=new int[0];
            paddingStart=-1;
            if (current.phase()==Phase.PREVIEW && current.width()>0) {
                changes=new int[current.rows().size()/current.width()];
                paddingStart=RomFill.paddingStart(Programs.image(),current.rows().size(),current.width());
                for(int n=0;n<current.rows().size();n++) {
                    var row=current.rows().get(n);
                    if (!row.before().equals(row.after())) changes[n/current.width()]++;
                }
            }
        }
        displayed = current;
        phase = current.phase();
        token = current.token();
        navigation();
        if ("rights".equals(current.issue()) && phase==Phase.IDLE) return;
        if (phase==Phase.PREVIEW && changes.length>0)
            button(width-154,7,146,overview?tr("Liste des bits","Bit list"):tr("Vue globale","Overview"),
                    ()->{ overview=!overview; rebuildWidgets(); },false);
        else button(width-78,7,70,tr("Marcher","Walk"),RomJobs::walk,false);
        if (historyAvailable()) {
            button(width-251,7,84,tr("Historique","History"),
                    () -> minecraft.gui.setScreen(new RomHistoryScreen(this,light)),false);
            button(width-164,7,83,tr("Précédente","Previous"),RomJobs::previous,false);
        }
        switch (phase) {
            case IDLE,DONE,RESTORED -> {
                if (!(parent instanceof RomScreen)) break;
                command(0,tr("Préparer","Prepare"),RomJobs::prepare,true);
                var program=Programs.image();
                if (program!=null && program.words().size()<RomGuide.capacity())
                    command(2,RomFill.active()?tr("Fin · NOP","Tail · NOP"):tr("Fin · garder","Tail · keep"),
                            ()->{ RomFill.toggle(); rebuildWidgets(); },RomFill.active());
            }
            case SCAN,PREVIEW -> command(1,tr("Quitter l’aperçu","Discard preview"),RomJobs::cancel,false);
            case RESTORE_PREVIEW -> command(0,tr("Retour","Back"),RomJobs::cancel,false);
            case STOPPED -> {
                if (!current.saved() && parent instanceof RomScreen) command(0,tr("Réessayer","Retry"),RomJobs::prepare,true);
                else if (current.resumable()) command(0,tr("Reprendre","Resume"),() -> RomJobs.resume(current),false);
                command(2,tr("Quitter le suivi","Leave job"),RomJobs::cancel,false);
            }
            default -> { }
        }
        if (phase==Phase.WRITE || phase==Phase.VERIFY || phase==Phase.DONE || phase==Phase.STOPPED && current.undoable())
            command(1,tr("Annuler","Undo"),() -> RomJobs.undo(current),false);
        if (phase==Phase.PREVIEW || phase==Phase.RESTORE_PREVIEW) {
            command(phase==Phase.PREVIEW?0:1,tr("Voir en 3D","3D preview"),RomJobs::walk,false);
            long preview = token;
            String confirm = phase==Phase.PREVIEW ? tr("Écrire","Write") : tr("Restaurer","Restore");
            command(2,confirm+" · "+current.changes(),() -> RomJobs.confirm(preview),true);
        }
    }

    private boolean historyAvailable() {
        return phase==Phase.IDLE || phase==Phase.RESTORED || phase==Phase.DONE || phase==Phase.STOPPED;
    }

    @Override public void tick() {
        if (!Workbench.labAccess()) { minecraft.gui.setScreen(null); return; }
        if (!matches(RomJobs.view())) rebuildWidgets();
    }

    @Override public void onClose() {
        RomFill.clear();
        // Un relevé refusé avant confirmation ne doit pas bloquer le retour aux repères.
        // Une opération déjà journalisée reste disponible pour la reprise ou la restauration.
        var view=RomJobs.view();
        if (parent instanceof AssemblerScreen && matches(view) && (phase==Phase.SCAN || phase==Phase.PREVIEW))
            RomJobs.cancel();
        if (phase==Phase.STOPPED && view.phase()==Phase.STOPPED && !view.saved()) RomJobs.cancel();
        minecraft.gui.setScreen(Workbench.labAccess() ? parent : null);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {}

    private String stage() {
        return switch (phase) {
            case IDLE -> "rom.state".equals(displayed.issue())?tr("Vérifier les exemples","Check samples"):
                    "rights".equals(displayed.issue())?tr("Active Édition de zone dans Droits","Enable area editing under Rights"):
                    tr("Prêt pour le relevé","Ready to scan");
            case SCAN -> tr("Relevé · lecture seule","Scan · read only");
            case PREVIEW -> tr("Aperçu · monde intact","Preview · world unchanged");
            case WRITE -> tr("Écriture","Writing");
            case VERIFY -> tr("Vérification","Checking");
            case DONE -> tr("Écriture vérifiée","Write verified");
            case RESTORE_PREVIEW -> tr("Aperçu de restauration","Restore preview");
            case RESTORE -> tr("Restauration","Restoring");
            case RESTORED -> tr("Restauration terminée","Restore complete");
            case STOPPED -> tr("Interrompu","Stopped");
        };
    }

    private String issue(String code) {
        if ("nop".equals(code) || "address".equals(code)) return RomGuide.error(code);
        return switch (code) {
            case "", "ready" -> "";
            case "origin" -> tr("Approche-toi d’une case visible de la ROM détectée, puis réessaie.","Move within sight and reach of a cell in the detected ROM, then retry.");
            case "unloaded" -> tr("Zone non chargée · vérifie la distance de simulation et les exemples.","Area not loaded. Check the simulation distance and the sample locations.");
            case "range" -> tr("Reste près de la ROM et libère les cases à écrire.","Stay near the ROM and keep the target cells clear.");
            case "blocked" -> tr("Case masquée · change d’angle pour la voir.","Cell out of sight. Move until you can see it.");
            case "conflict" -> tr("Case modifiée · vérifie le bloc à cet endroit.","Cell changed. Check the block at this position.");
            case "support" -> tr("Vérifie le bloc qui soutient la case.","Check the block supporting this cell.");
            case "unsafe" -> RomGuide.layout()==null?tr("Pose risquée · vérifie la case et les blocs voisins.","Unsafe placement. Check the cell and the surrounding blocks.")
                    : tr("Vérifie les deux entrées, la sortie commune et les délais de la ROM.","Check both inputs, the shared output and the repeater delays.");
            case "quota" -> tr("Sauvegardes pleines. Ouvre Historique pour faire de la place.","No backup space left. Open History to free a slot.");
            case "storage" -> tr("Sauvegarde inaccessible · vérifie l’espace libre et les fichiers.",
                    "Can't access the backup. Check free disk space and the backup files.");
            case "rights" -> Workbench.menuKey()+tr(" → Accès → Réglages → Droits → Édition de zone",
                    " → Quick → Settings → Rights → Area editing");
            case "expired" -> tr("Aperçu expiré · refais le relevé.","Preview expired. Scan the ROM again.");
            case "capacity" -> tr("Programme trop long · réduis le nombre de mots à écrire.","Program too long. Reduce the number of words to write.");
            case "width" -> tr("Vérifie le nombre de bits par mot.","Check the number of bits per word.");
            case "missing" -> tr("Vérifie le programme, les repères et les exemples.","Check the program, markers and samples.");
            case "changed" -> tr("Données modifiées · refais le relevé.","Data changed. Scan the ROM again.");
            case "ambiguous" -> tr("Écriture interrompue. Vérifie la case indiquée avant toute nouvelle écriture.","Write interrupted. Inspect the marked cell before writing again.");
            case "empty" -> tr("Aucune donnée disponible.","No data available.");
            case "rom.name","rom.examples","rom.state","axis","bounds","limit" -> RomGuide.error(code);
            default -> tr("Opération refusée. Vérifie le programme et la sélection de la ROM.",
                    "Operation refused. Check your program and ROM selection.");
        };
    }

    private String help() {
        if ("rom.state".equals(displayed.issue())) {
            var one=RomGuide.point(3);
            var zero=RomGuide.point(4);
            return tr("Exemple absent ou modifié · choisis à nouveau les exemples hors ROM.",
                    "Sample missing or changed. Pick the samples again outside the ROM.")
                    +(one==null?"":"  1 · "+one.toShortString())+(zero==null?"":"  0 · "+zero.toShortString());
        }
        if ("rights".equals(displayed.issue()))
            return tr("En créatif solo, ouvre Droits. Active Édition de zone, Labo et Mesures simples, puis reviens ici.",
                    "In single-player Creative, open Rights. Enable Area editing, Lab and Simple measurements, then come back.");
        if (overview) return tr("Lis de gauche à droite. Chaque case représente un mot. Le vert indique un changement. Clique pour voir les bits.",
                "Read left to right. Each cell represents one word. Green indicates a change. Click to see the bits.");
        if (phase==Phase.STOPPED) {
            if ("quota".equals(displayed.issue()) && !displayed.saved())
                return tr("Monde intact. Dans Historique, range une sauvegarde terminée, puis refais le relevé.",
                        "World unchanged. Shelve a completed backup in History, then scan again.");
            var d=displayed.diagnostic();
            if (d!=null && d.airUnknown()) {
                String signal=d.active()?tr("Signal détecté. ","Signal detected. "):"";
                String partner=d.airOpposite()?tr("Air en face @","Air opposite @")+d.partnerAddress()
                        +" ("+d.partnerCell().toShortString()+"). ":"";
                return signal+partner+tr("Case vide · Retour → Lire → Modèle. Choisis 0 ou 1 seulement si tu sais ce qu’une case vide représente ici.",
                        "Empty cell · Back → Read → Layout. Choose 0 or 1 only if you know what an empty cell means here.");
            }
            if ("ambiguous".equals(displayed.issue()))
                return tr("Compare cette case à ta sauvegarde. La reprise automatique est bloquée pour éviter de remplacer un changement inconnu.",
                        "Compare this cell with your backup. Automatic resume is blocked to protect unverified changes.");
            String advice="conflict".equals(displayed.issue()) && !displayed.saved()
                    ?tr("Vérifie les exemples 0 et 1 et le sens des lignes. ","Check the 0 and 1 samples and row direction. ")
                    :d==null?"":tr("Vérifie le câblage et les verrouillages. ",
                    "Check wiring and repeater locks. ");
            if (!displayed.saved()) return advice+(parent instanceof AssemblerScreen
                    ? tr("Aucune case modifiée. Clique sur Retour puis sur Aperçu pour relire le mot.",
                        "No cells changed. Click Back, then Preview to read the word again.")
                    : tr("Clique sur Réessayer pour refaire le relevé sans écrire. Aucune case modifiée.",
                        "Click Retry to scan again without writing. No cells changed."));
            if (displayed.resumable()) return advice+tr("Clique sur Reprendre pour poursuivre l’opération déjà confirmée.",
                    "Click Resume to continue the operation you already confirmed.");
            if (displayed.undoable()) return advice+tr("Clique sur Annuler pour voir les cases à restaurer.",
                    "Click Undo to preview which cells will be restored.");
            return issue(displayed.issue());
        }
        return switch (phase) {
            case IDLE -> tr("Reste près de la ROM. Préparer relève les cases chargées sans écrire.",
                    "Stay near the ROM. Prepare scans loaded cells without writing.");
            case SCAN -> tr("Reste sur place. Après le relevé, clique sur Voir en 3D pour vérifier les changements.",
                    "Stay here. After the scan, choose 3D preview to check the changes.");
            case PREVIEW -> tr("Vue globale affiche tous les mots. Clique sur Voir en 3D, puis sur %s pour revenir. Écrire sauvegarde les cases avant la pose automatique.",
                    "Open Overview to see every word. Choose 3D preview and press %s to return. Click Write to back up the cells and place blocks automatically.").formatted(Workbench.menuKey());
            case WRITE,VERIFY,RESTORE -> tr("Reste près de la mémoire. Les lots avancent automatiquement, même après Échap.",
                    "Stay near the memory. Batches continue automatically, even after pressing Esc.");
            case DONE -> tr("Annuler prépare le retour en arrière pour toute l’opération. Précédente en sélectionne une autre.",
                    "Undo prepares to reverse the entire task. Previous selects a different task.");
            case RESTORE_PREVIEW -> tr("Restaurer vérifie les cases avant de les rétablir. Retour ferme l’aperçu sans toucher au monde.",
                    "Restore checks the cells before putting them back. Back closes the preview and leaves the world unchanged.");
            case RESTORED -> tr("Clique sur Précédente pour retrouver une autre opération.","Click Previous to select another operation.");
            case STOPPED -> "";
        };
    }

    private int visible() { return Math.max(1,(height-44-TOP)/ROW); }

    private void scroll(int step) {
        first = Math.clamp(first+step,0,Math.max(0,RomJobs.view().rows().size()-visible()));
    }

    @Override public boolean keyPressed(@NonNull KeyEvent e) {
        if (e.input()==KEY_PAGEUP || e.input()==KEY_PAGEDOWN) {
            scroll(e.input()==KEY_PAGEUP ? -visible() : visible());
            return true;
        }
        return super.keyPressed(e);
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        int step = vertical>0 ? -1 : 1;
        if (minecraft.hasShiftDown() || y>=height-42) offset = Math.max(0,offset+step);
        else scroll(step*3);
        return true;
    }

    private void text(GuiGraphicsExtractor g,String value,int x,int y,int color,int room) {
        caption(g,value,x,y,room,color);
    }

    private static String power(int value) {
        return value<0 ? tr("absente","missing") : Integer.toString(value);
    }

    static String readings(Diagnostic d) {
        return tr("Entrée ","Input ")+power(d.input())+tr(" · Sortie "," · Output ")+power(d.output())
                +tr(" · Autre entrée "," · Other input ")+power(d.opposite())
                +(d.airHere()?tr(" · Air ici ?"," · Air here?"):"")
                +(d.airOpposite()?tr(" · Air en face ?"," · Air opposite?"):"");
    }

    private void summary(GuiGraphicsExtractor g,View current) {
        String name = phase==Phase.IDLE ? RomGuide.name() : current.name();
        String progress = current.done()+" / "+current.total();
        int right = width-10-font.width(progress);
        text(g,stage()+" · "+name,9,56,ink,right-13);
        text(g,progress,right,56,accent,width-right-8);
        g.fill(9,68,width-9,72,highlight);
        if (current.total()>0) {
            int amount = Math.clamp((long)(width-18)*current.done()/current.total(),0,width-18);
            g.fill(9,68,9+amount,72,ok);
        }
        var d=current.diagnostic();
        if (d!=null) {
            text(g,"@"+d.address()+" · bit "+d.bit()+" · "+d.cell().toShortString(),9,77,ink,width-18);
            if ("conflict".equals(current.issue()) && !current.saved() && !d.airHere()) {
                text(g,tr("Trouvé · ","Found · ")+shortState(RomMemory.describe(d.found())),9,89,accent,width-18);
                text(g,"0 · "+shortState(RomMemory.describe(d.low()))+"   1 · "+shortState(RomMemory.describe(d.high())),9,99,ink,width-18);
                return;
            }
            String cause=d.powered()?tr("Répéteur alimenté","Powered repeater")
                    :d.locked()?tr("Répéteur verrouillé","Locked repeater")
                    :d.active()?tr("Circuit actif","Active circuit")
                    :d.airHere()?tr("Case vide · valeur à définir","Empty cell · set its value")
                    :"conflict".equals(current.issue())?tr("Case en conflit","Cell conflict")
                    :d.airOpposite()?tr("Case en face vide · valeur à définir","Opposite cell empty · set its value")
                    :tr("Vérifie la case et les connexions","Check cell and connections");
            text(g,cause+(d.delay()>0?" · "+d.delay()+" RT":""),9,89,accent,width-18);
            text(g,readings(d),9,99,ink,width-18);
            return;
        }
        int same = Math.max(0,current.rows().size()-current.changes());
        String stats = tr("Changements ","Changes ")+current.changes()+"  ·  "+tr("Identiques ","Unchanged ")+same
                +"  ·  "+tr("Mots hors programme ","Unused words ")+current.unused();
        if (font.width(stats)>width-18)
            stats = tr("Modif. ","Change ")+current.changes()+"  ·  = "+same+"  ·  "+tr("Hors programme ","Unused ")+current.unused();
        if (parent instanceof AssemblerScreen && phase==Phase.PREVIEW && !current.rows().isEmpty())
            stats="@"+current.rows().getFirst().address()+" · "+current.unused()+tr(" mots préservés"," words preserved");
        text(g,stats,9,77,muted,width-18);
        String alert = issue(current.issue());
        String next = current.next()==null ? "" : " → "+Objects.requireNonNull(current.next()).toShortString();
        if (alert.isEmpty()) {
            if (phase==Phase.PREVIEW && paddingStart>=0)
                alert=tr("Attention · NOP de @","Warning · NOP from @")+paddingStart+tr(" à @"," to @")+(changes.length-1)
                        +tr(". Ces mots seront remplacés.",". These words will be overwritten.");
            else if (RomFill.active()) alert=tr("Les lignes restantes seront remplacées par NOP (aucune action). Vérifie combien de cases vont changer.",
                    "All remaining rows will be replaced by NOP (do nothing). Check how many cells will change.");
            else if (!next.isEmpty()) alert = tr("Prochaine case","Next cell");
            else if (phase==Phase.IDLE) {
                var image = Programs.image();
                alert = image==null ? tr("Assemble ton programme avant de continuer.","Assemble your program first.")
                        : image.words().size()+tr(" mots de "," words of ")+image.width()+tr(" bits · lecture seule"," bits · read only");
            } else if (phase==Phase.DONE || phase==Phase.RESTORED) {
                alert = tr("Prochain relevé · ","Next scan · ")+RomGuide.name();
            } else if (overview) alert=tr("Vert · mot modifié   Gris · mot identique   Clique pour voir les bits.","Green · changed word   Gray · unchanged word   Click to see the bits.");
            else if (phase==Phase.PREVIEW && !current.rows().isEmpty()) alert = tr("Survole un bit pour voir sa ligne ASM et ses blocs avant et après.",
                    "Hover over a bit to see its ASM line and the blocks before and after.");
        }
        instructions(g,alert+next,9,89,width-18,2,10,accent);
    }

    /** Garder le réglage et l’orientation visibles même dans les colonnes étroites. */
    static String shortState(String value) {
        String id=value.replace("minecraft:","");
        if (id.startsWith("redstone_torch[") || id.startsWith("redstone_wall_torch[")) {
            String state=id.endsWith("lit=true]") ? tr("Allumée","On") : tr("Éteinte","Off");
            if (!id.contains("facing=")) return tr("Torche · ","Torch · ")+state;
            String face=id.substring(id.indexOf('=')+1,id.indexOf(','));
            return tr("Torche · ","Torch · ")+state+" · "+directionName(face);
        }
        if (id.startsWith("repeater[") || id.startsWith("comparator[")) {
            int comma=id.indexOf(',');
            String face=id.substring(id.indexOf('=')+1,comma);
            String direction=tr("entrée ","input ")+directionName(face);
            String setting=id.substring(id.lastIndexOf('=')+1,id.length()-1);
            if (id.startsWith("repeater")) return setting+" RT · "+direction;
            return (setting.equals("subtract") ? "−" : "≥")+" · "+direction;
        }
        return Component.translatableWithFallback("block."+value.replace(':','.'),id.replace('_',' ')).getString();
    }

    private static String directionName(String face) {
        return switch(face) {
            case "north" -> tr("Nord","North");
            case "east" -> tr("Est","East");
            case "south" -> tr("Sud","South");
            case "west" -> tr("Ouest","West");
            default -> "?";
        };
    }

    private String source(RomWriter.Row row) {
        if (phase==Phase.PREVIEW && paddingStart>=0 && row.address()>=paddingStart)
            return tr("Remplissage NOP → @","NOP padding → @")+row.address();
        return (phase==Phase.PREVIEW ? tr("Ligne ASM ","ASM line ")+row.sourceLine()+" → " : "")+"@"+row.address();
    }

    private int columns() {
        return Math.min(changes.length,Math.max(1,(int)Math.ceil(Math.sqrt(changes.length*(double)(width-16)/Math.max(1,height-TOP-46)))));
    }

    private int tileWidth() { return Math.max(1,(width-16)/columns()); }
    private int tileHeight() { return Math.max(1,(height-TOP-46)/Math.ceilDiv(changes.length,columns())); }

    private int wordAt(int x,int y) {
        if (x<8 || y<TOP || y>=height-44) return -1;
        int col=(x-8)/tileWidth();
        int word=(y-TOP)/tileHeight()*columns()+col;
        return col>=columns() || word>=changes.length?-1:word;
    }

    @Override public boolean mouseClicked(@NonNull MouseButtonEvent event,boolean twice) {
        if (overview && event.button()==0 && matches(RomJobs.view())) {
            int word=wordAt((int)event.x(),(int)event.y());
            if (word>=0) {
                first=word*displayed.width();
                overview=false;
                rebuildWidgets();
                return true;
            }
        }
        return super.mouseClicked(event,twice);
    }

    private String overview(GuiGraphicsExtractor g,View view,int mx,int my) {
        int selected=wordAt(mx,my),cols=columns(),w=tileWidth(),h=tileHeight();
        var rows=view.rows();
        text(g,"@"+rows.getFirst().address()+" → @"+rows.getLast().address()+" · "+cols+
                tr(" mots par ligne"," words per row"),9,111,ink,width-18);
        for(int i=0;i<changes.length;i++) {
            int x=8+i%cols*w,y=TOP+i/cols*h;
            g.fill(x,y,x+Math.max(1,w-1),y+Math.max(1,h-1),selected==i?accent:changes[i]>0?ok:muted);
        }
        if (selected<0) return "";
        var row=rows.get(selected*view.width());
        var end=rows.get((selected+1)*view.width()-1);
        return source(row)+" · "+row.pos().toShortString()+" → "+end.pos().toShortString()
                +" · "+changes[selected]+tr(" bits modifiés"," changed bits");
    }

    private String table(GuiGraphicsExtractor g,View view,int mx,int my) {
        int pos = 72;
        int before = width<460 ? 148 : 215;
        int after = (width-8+before)/2;
        text(g,"@",9,112,accent,29);
        text(g,"Bit",40,112,accent,29);
        text(g,"X, Y, Z",pos,112,accent,before-pos-4);
        text(g,tr("Avant","Before"),before,112,accent,after-before-4);
        text(g,tr("Après","After"),after,112,accent,width-10-after);
        g.fill(8,122,width-8,123,Industrial.EDGE);
        var rows = view.rows();
        first = Math.clamp(first,0,Math.max(0,rows.size()-visible()));
        String hover = "";
        for (int i=0;i<visible() && i+first<rows.size();i++) {
            var row = rows.get(i+first);
            int bit=view.width()-1-row.bit();
            int y = TOP+i*ROW;
            boolean over = mx>=8 && mx<width-8 && my>=y && my<y+ROW;
            boolean changed = !row.before().equals(row.after());
            if (over) {
                g.fill(8,y,width-8,y+ROW,highlight);
                hover = source(row)+" · bit "+bit+" · "+row.pos().toShortString()
                        +" · "+shortState(row.before())+" → "+shortState(row.after());
            }
            text(g,""+row.address(),9,y+2,ink,29);
            text(g,""+bit,40,y+2,ink,29);
            text(g,row.pos().toShortString(),pos,y+2,muted,before-pos-4);
            text(g,shortState(row.before()),before,y+2,muted,after-before-4);
            text(g,(changed ? "→ " : "= ")+shortState(row.after()),after,y+2,changed ? ok : ink,width-11-after);
        }
        if (rows.size()>visible()) {
            int top = TOP+visible()*ROW*first/rows.size();
            g.fill(width-7,top,width-5,top+Math.max(2,visible()*ROW*visible()/rows.size()),accent);
        }
        return hover;
    }

    private void footer(GuiGraphicsExtractor g,String hover) {
        String value = hover.isEmpty() ? help() : hover;
        if (!detail.equals(value)) { detail = value; offset = 0; }
        var lines = font.split(Component.literal(Objects.requireNonNull(value)),width-28);
        offset = Math.clamp(offset,0,Math.max(0,lines.size()-3));
        g.fill(8,height-42,width-8,height-41,Industrial.EDGE);
        for (int i=0;i+offset<lines.size() && i<3;i++)
            g.text(font,Objects.requireNonNull(lines.get(i+offset)),9,height-37+i*10,ink,false);
        if (lines.size()>3) text(g,"↕",width-16,height-28,accent,12);
    }

    @Override public void extractRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
        pointer(mx,my);
        Industrial.frame(g,0,0,width,height,paper,Industrial.EDGE,Industrial.INNER);
        Industrial.stripes(g,6,0,width-12,Industrial.EDGE);
        int room=width-(historyAvailable()?325:238);
        if (room>50) text(g,tr("Suivi ROM","ROM status"),70,12,ink,room);
        View current = RomJobs.view();
        if (matches(current)) displayed = current;
        else current = displayed;
        summary(g,current);
        footer(g,overview?overview(g,current,mx,my):table(g,current,mx,my));
        super.extractRenderState(g,mx,my,delta);
    }
}
