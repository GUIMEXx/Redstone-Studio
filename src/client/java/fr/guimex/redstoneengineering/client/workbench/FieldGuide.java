package fr.guimex.redstoneengineering.client.workbench;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.FieldGuideItem;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Manuel local en lecture seule. Les raccourcis sont résolus à l'ouverture. */
public final class FieldGuide extends Screen implements Navigation.Page {
    public static final int ROM=12;
    private static final int PAPER=0xFFFFF1D1,INK=0xFF362B21,RUST=0xFF883E1F;
    private record Chapter(@NonNull ItemStack icon,String title,String body) {}
    private record Line(int step,net.minecraft.util.FormattedCharSequence text) {}
    private final @Nullable Screen parent;
    private List<Chapter> chapters=List.of();
    private String language="";
    private final List<Integer> index=new ArrayList<>();
    private final List<Line> lines=new ArrayList<>();
    private int x,y,w,h,split,selected,first,slots,scroll,visible;
    private @NonNull String query="";
    private boolean filtering;

    static void register() {
        UseItemCallback.EVENT.register((player,_,hand)->use(player,hand));
        UseBlockCallback.EVENT.register((player,_,hand,_)->use(player,hand));
    }

    private static @NonNull InteractionResult use(Player player,@NonNull InteractionHand hand) {
        var client=Minecraft.getInstance();
        if (client.player!=player || !player.getItemInHand(hand).is(FieldGuideItem.ITEM)) return InteractionResult.PASS;
        if (client.gui.screen()==null) open(null,0);
        return InteractionResult.FAIL;
    }

    public static void open(@Nullable Screen parent,int chapter) {
        Minecraft.getInstance().gui.setScreen(new FieldGuide(parent,chapter));
    }

    private FieldGuide(@Nullable Screen parent,int chapter) {
        super(Component.literal(tr("Guide de Redstone Studio","Redstone Studio Guide")));
        this.parent=parent;
        selected=chapter;
    }

    private static Chapter page(@NonNull Item icon,String name,String text) {
        for(var key:Minecraft.getInstance().options.keyMappings) {
            if (key==null || !key.getName().startsWith("key.redstoneengineering.")) continue;
            var token="{"+key.getName().substring("key.redstoneengineering.".length())+"}";
            if (text.contains(token)) text=text.replace(token,key.getTranslatedKeyMessage().getString());
        }
        return new Chapter(new ItemStack(icon),name,text);
    }

    private static List<Chapter> contents() {
        return List.of(
        page(Items.BOOK,tr("Premiers pas","Getting started"),
                tr("{workbench} masque ou rouvre la page. Échap revient en arrière.|En créatif solo, ouvre Accès > Réglages > Droits pour choisir les outils autorisés.|Pose une sonde sur un fil relié à un levier. À vitesse normale, 1 tick de jeu (GT) dure 0,05 s. Un tick de redstone (RT) dure 2 GT.",
                   "Press {workbench} to hide or reopen a page. Esc goes back.|In single-player Creative, open Quick > Settings > Rights to choose which tools can run.|Place a probe on a wire connected to a lever. At normal speed, one game tick (GT) lasts 0.05 s. One redstone tick (RT) lasts 2 GT.")),
        page(Items.REDSTONE,tr("AutoDust","AutoDust"),
                tr("Ouvre AutoDust avec {menu}. Choisis les matériaux et les couleurs qui recevront la poudre.|Active la pose. Place un bloc accepté puis un bloc exclu. Seul le premier doit recevoir de la poudre.|Rien ne se pose ? Vérifie les droits de pose, le filtre et l’espace au-dessus du bloc.",
                   "Open AutoDust with {menu}. Choose which materials and colors should get dust.|Turn placement on. Place an allowed block, then an excluded block. Only the first should get dust.|No dust? Check placement rights, the filter and the space above the block.")),
        page(Items.REPEATER,tr("Multiclé","Wrench"),
                tr("Prends la Multiclé dans Redstone en créatif. Maj + molette change de mode. Dans la palette, ouvre Ma molette. Choisis tes pièces et enregistre.|En Construction, tourne la molette pour choisir. Clic gauche pour orienter, droit pour poser, milieu pour copier. Maj + clic gauche rétablit le sens automatique.|En Réglage, vise un répéteur. Choisis le délai avec {tool_settings}, puis clique droit pour l’appliquer.",
                   "In Creative, take the wrench from Redstone. Shift + scroll changes mode. Open My wheel in the palette, choose parts and save.|In Build mode, scroll to choose a part. Left-click to rotate, right-click to place, middle-click to pick. Shift + left-click restores automatic direction.|In Tune mode, aim at a repeater. Press {tool_settings} to choose a delay, then right-click to apply it.")),
        page(Items.BRICKS,tr("Zone et copie","Area and copy"),
                tr("En mode Sélection, marque deux coins opposés avec la Multiclé. Clic gauche pour A et droit pour B.|Ouvre Bâtir > Construction. Vérifie la taille de la zone avant de remplacer des blocs ou de retirer la poudre.|En mode Copie, clique gauche pour tourner puis droit pour voir l’aperçu. Vérifie la zone avant de confirmer.",
                   "Use Select on the wrench. Mark opposite corners with a left-click for A and a right-click for B.|Open Build > Builder. Check the area size before replacing blocks or removing dust.|In Copy mode, left-click to rotate and right-click for a preview. Check the area before confirming.")),
        page(Items.REDSTONE_TORCH,tr("Routage et bus","Routing and buses"),
                tr("Bâtir > Routage et bus > Zone. Marque le départ A sur le premier fil ou son support. Masque l’atelier avec {workbench}, puis marque l’arrivée B. Garde le trajet chargé.|Un bus regroupe plusieurs fils. Dans Bus, essaie Auto puis Détecter la largeur ou saisis le nombre de bits. Clique sur Tracer le bus. Vérifie les axes. Découpe au-delà de 32 bits ou 8 192 cases.|Vert · prévu. Orange · à vérifier. Rouge · risque de relier deux bits. Autoriser accepte un contact. Éviter cherche un autre trajet. Confirme pour construire.",
                   "Open Build > Routing and buses > Area. Set A on the first wire or its support. Hide the workbench with {workbench}, then mark the end B. Keep the route loaded.|A bus groups wires. Under Bus, try Auto and Detect width, or set the bit count. Select Plan bus. Check direction. Split routes over 32 bits or 8,192 cells.|Green · planned. Orange · check contact. Red · bits may connect. Allow accepts a contact. Avoid finds another path. Confirm to build.")),
        page(Items.SPYGLASS,tr("Oscilloscope","Oscilloscope"),
                tr("Vise de la poudre ou un répéteur. Appuie sur {scope} pour poser une sonde. Cherche la courbe dans un coin de l’écran.|Actionne un levier relié au fil. La courbe monte à l’allumage et descend à l’extinction.|Maj + {scope} retire la sonde visée. {overlay} masque ou affiche les instruments. Un ? signale une mesure manquante.",
                   "Aim at dust or a repeater. Press {scope} to place a probe. Look for its graph in a corner.|Flip a connected lever. The graph rises when the signal starts and falls when it stops.|Shift + {scope} removes the targeted probe. Press {overlay} to hide or show instruments. A ? marks a missing reading.")),
        page(Items.COMPARATOR,tr("Mesures en jeu","Readings in game"),
                tr("Vise une pièce. Ouvre Analyse > Inspecteur pour lire son orientation et ses réglages.|Le voltmètre indique une puissance de 0 à 15. En créatif solo, Instruments > Suivi à distance garde actifs les secteurs des sondes visibles. Coupe le suivi après l’essai.|Le HUD regroupe les mesures visibles en jeu. Déplace-les dans Accès > Modifier le HUD.",
                   "Aim at a part. Open Analyse > Inspector to see its direction and settings.|The meter reads strength from 0 to 15. In single-player Creative, remote tracking under Instruments keeps visible probe chunks active. Turn it off after the test.|The HUD shows readings while you play. Move them in Quick > Edit HUD.")),
        page(Items.CLOCK,tr("Diagnostic","Diagnostics"),
                tr("Relie un levier à une lampe en passant par un répéteur. Note le délai choisi.|Ouvre Analyse > Diagnostic et compare l’entrée du répéteur à sa sortie. Actionne le levier une fois.|Lampe éteinte ? Vérifie la flèche du répéteur, son verrouillage et la longueur du fil.",
                   "Connect a lever to a lamp through a repeater. Note the delay.|Open Analyse > Diagnostics and compare the repeater input and output. Flip the lever once.|Lamp still off? Check the repeater arrow, side lock and wire length.")),
        page(Items.LECTERN,tr("Académie","Academy"),
                tr("Ouvre Étude > Académie. Choisis un cours, puis lis l’expérience.|Avant de toucher au circuit, prédis le résultat. Essaie et compare.|Dans Projets, note le montage, le réglage et le prochain essai. Utilise l’étoile pour retrouver tes outils préférés.",
                   "Open Learn > Academy. Pick a lesson and read the experiment.|Predict what the circuit will do. Test it and compare.|In Projects, note the build, settings and next test. Use the star to find favorite tools again.")),
        page(Items.REDSTONE_LAMP,tr("Portes logiques","Logic gates"),
                tr("Ouvre Étude > Circuit. La simulation laisse ton monde intact. Dans Portes, place deux entrées, une porte ET et une sortie.|Branche les entrées à gauche de la porte. Relie son côté droit à la sortie.|Clique sur Lire. La sortie s’allume si les deux entrées sont actives. Coupe une entrée et observe. Sauve dans Fichier.",
                   "Open Learn > Circuit. Simulation leaves your world intact. In Gates, place two inputs, an AND gate and an output.|Connect both inputs on the left of the gate. Connect its right side to the output.|Click Play. Both inputs must be on to light the output. Turn one off and watch. Save under File.")),
        page(Items.LEVER,tr("Mémoire et bus","Memory and buses"),
                tr("Dans Portes > Mémoire, une bascule garde un bit (0 ou 1). Un registre en garde plusieurs. L’horloge donne le rythme.|Dans Bus, Fusion regroupe les bits et Séparer les extrait. Un multiplexeur choisit une entrée. Un décodeur choisit une sortie.|Clique sur Pas pour avancer une fois. Fichier > Insérer ajoute une copie indépendante du circuit sauvegardé.",
                   "Under Gates > Memory, a flip-flop stores one bit (0 or 1). A register holds several. The clock sets the pace.|Under Bus, merge bits to group them or split them apart. A multiplexer chooses an input. A decoder chooses an output.|Click Step to advance once. File > Insert adds an independent copy of the saved circuit.")),
        page(Items.WRITABLE_BOOK,tr("Assembleur","Assembler"),
                tr("Dans Étude > Circuit > Assembleur, sauve ton brouillon. Un exemple remplace le profil et le code en cours.|Dans Exemples, clique deux fois en 5 s sur LDI 12 ou LDI 16. L’assembleur convertit LDI R0 5 en bits. Cette instruction place 5 dans le registre R0 à l’exécution.|En hexadécimal (base 16), tu lis 305 ou 3005. Modifie Programme et clique sur Assembler. Pour partager le profil seul, ouvre Profil et utilise Ctrl + Maj + C. Colle deux fois en 5 s pour importer.",
                   "Open Learn > Circuit > Assembler. Save your draft first. An example replaces both profile and code.|In Examples, click LDI 12 or LDI 16 twice within 5 s. The assembler turns LDI R0 5 into bits. Running it puts 5 in register R0.|In hexadecimal (base 16) you get 305 or 3005. Edit Program and click Assemble. To share the profile alone, open Profile and press Ctrl + Shift + C. Paste twice within 5 s to import.")),
        page(Objects.requireNonNull(Items.WOOL.pick(net.minecraft.world.item.DyeColor.PURPLE)),tr("Repérage ROM","Detect ROM"),
                tr("Sur une copie en créatif solo, repère une ligne de la mémoire (ROM). Elle contient un mot, une suite de 0 et de 1. Son numéro est son adresse.|ROM physique > Détecter. Clic droit sur une case. Dans Voir en jeu, vérifie la première ligne et le sens des bits.|Applique le modèle. Hors de la ROM, reproduis une case à 1 et une à 0. Vérifie le sens et le délai des répéteurs.",
                   "Work on a copy in single-player Creative. Each row in program memory (ROM) stores a word, a string of zeros and ones. Its number is its address.|Open Physical ROM > Detect. Right-click a cell. In Show in world, check the first row and bit order.|Apply the layout. Outside the ROM, copy one 1 cell and one 0 cell. Check repeater direction and delay.")),
        page(Items.MAP,tr("Lire une ROM","Read a ROM"),
                tr("Garde une case compatible en vue et à portée. Ouvre Lire > Lire la zone pour examiner les secteurs chargés.|Un ! signale une anomalie. Un ? signale un bit inconnu. Vérifie les fils et les exemples avant de décider si une case vide vaut 0 ou 1.|Le profil traduit les bits en instructions. Sauve ton brouillon avant de confirmer Vers Code.",
                   "Keep a supported cell in sight and in reach. Use Read > Read area to scan loaded chunks.|An ! flags a problem. A ? marks an unknown bit. Check wiring and samples before deciding whether empty space means 0 or 1.|The profile turns bits into instructions. Save your draft before confirming To Code.")),
        page(Items.CHEST,tr("Écrire la ROM","Write ROM"),
                tr("Coupe l’horloge pour éviter de lancer un programme incomplet. Ouvre Écriture > Préparer. Fin · garder protège les lignes après le programme. Dans Vue globale, clique sur un mot pour voir ses bits.|Voir en 3D montre les blocs et leur sens. Reviens avec {workbench}. Écrire confirme tous les lots. Reste à portée d’une case visible. Certaines lignes de répéteurs reconnues peuvent rester alimentées.|Annuler ouvre un aperçu. Restaurer remet les cases modifiées dans leur état initial. Les leviers et registres ne sont pas remis à zéro.",
                   "Stop the clock to avoid running a partial program. Open Write ROM > Prepare. Tail · keep protects later rows. In Overview, click a word to inspect its bits.|Use 3D preview to check blocks and directions. Return with {workbench}. Write confirms all batches. Stay near a visible cell. Some recognized repeater lines can stay powered.|Undo opens a preview. Restore returns changed cells to their initial state. Levers and registers keep their values.")),
        page(Items.REPEATER,tr("Diagnostic 3D","3D diagnostics"),
                tr("Dans Analyse > Diagnostic > 3D, marque le premier fil avec A. Masque l’atelier et marque le dernier avec B.|Clique sur Analyser la zone. Envoie une impulsion. Compare les délais prévus et mesurés. Vérifie les écarts orange.|Après 32 ticks de jeu (1,6 s), clique sur Garder l’essai. Relance l’analyse et envoie la même impulsion.",
                   "Under Analyse > Diagnostics > 3D, set A on the first wire. Hide the workbench and set B on the last.|Scan the area. Send one pulse. Compare the predicted and measured delays. Check orange differences.|After 32 game ticks (1.6 s), click Save trial. Scan again and send the same pulse.")),
        page(Items.REDSTONE_TORCH,tr("Suivre le processeur (CPU)","Monitor the processor (CPU)"),
                tr("Ouvre Analyse > Diagnostic > CPU > Configurer. Le profil de l’assembleur traduit le signal IR en instruction.|Choisis les signaux. Vise le bit qui vaut 1, puis son voisin. Sauve le profil et clique sur Suivre.|CLK indique les coups d’horloge. END doit s’allumer une fois par instruction terminée. ? indique une mesure absente.",
                   "Open Analyse > Diagnostics > CPU > Configure. The assembler profile turns the IR signal into an instruction.|Choose signals. Aim at the lowest bit, then its neighbor. Save the profile and click Monitor.|CLK tracks clock pulses. END should rise once for each completed instruction. A ? marks a missing reading.")),
        page(Items.TRIPWIRE_HOOK,tr("Commandes","Controls"),
                tr("Ouvre l’atelier avec {workbench}. Utilise l’outil avec {action}. Règle-le avec {tool_settings}.|Dans Accès > Réglages > Droits, active Labo et Mesures simples pour lire la ROM. Ajoute Édition de zone pour écrire.|Accès refusé ? Passe en créatif solo. Le labo se désactive si tu ouvres le monde au réseau local.",
                   "Press {workbench} to open the workbench. Use {action} for the current tool and {tool_settings} for its settings.|In Quick > Settings > Rights, enable Lab and Simple measurements to read ROM. Add Area editing to write.|Access denied? Switch to single-player Creative. Sharing the world on LAN disables the lab."))
        );
    }

    private void control(int left,int top,int width,String label,Runnable run,boolean active,ItemStack icon) {
        addRenderableWidget(new Industrial.Control(font,left,top,width,18,Objects.requireNonNull(label),run,
                active?Industrial.Style.PRIMARY:Industrial.Style.PLAIN,false,Objects.requireNonNull(icon)));
    }

    private void button(int left,int top,int width,String label,Runnable run) {
        control(left,top,width,label,run,false,ItemStack.EMPTY);
    }

    private void turn(int next) {
        selected=Math.floorMod(next,chapters.size());
        query="";
        scroll=0;
        rebuildWidgets();
    }

    @Override protected void init() {
        var chosen=minecraft.getLanguageManager().getSelected();
        if (!chosen.equals(language)) {
            language=chosen;
            chapters=contents();
        }
        w=Math.min(506,width-12);
        h=Math.min(298,height-12);
        x=(width-w)/2;
        y=(height-h)/2;
        split=Math.min(165,w*2/5);
        slots=Math.max(1,(h-76)/19);
        visible=Math.max(1,(h-73)/12);
        index.clear();
        var term=ToolSearch.normalize(query);
        for(int i=0;i<chapters.size();i++) {
            var c=chapters.get(i);
            if(term.isEmpty() || ToolSearch.matches(c.title()+" "+c.body(),term)) index.add(i);
        }
        if(!index.isEmpty() && !index.contains(selected)) { selected=index.getFirst();scroll=0; }
        if(!filtering) first=Math.max(0,index.indexOf(selected))/slots*slots;
        first=Math.clamp(first,0,Math.max(0,index.size()-1));
        var hint=Component.literal(tr("Rechercher","Search"));
        var search=new EditBox(font,x+8,y+26,split-14,17,hint);
        search.setHint(hint);
        search.setValue(query);
        search.setResponder(value->{query=Objects.requireNonNull(value);first=0;filtering=true;});
        addRenderableWidget(search);
        if(filtering) setInitialFocus(search);
        filtering=false;
        for(int i=0;i<slots && first+i<index.size();i++) {
            int id=index.get(first+i);
            var chapter=chapters.get(id);
            control(x+8,y+47+i*19,split-14,chapter.title(),()->{
                selected=id;scroll=0;rebuildWidgets();
            },selected==id,chapter.icon());
        }
        int bottom=y+h-24;
        if (first>0) button(x+8,bottom,24,"<",()->browse(-slots));
        if (first+slots<index.size()) button(x+split-30,bottom,24,">",()->browse(slots));
        button(x+w-30,y+7,22,"×",()->{ if (parent!=null) Navigation.hide(this); else onClose(); });
        if (parent!=null) button(x+w-54,y+7,22,"‹",this::onClose);
        int start=x+split+10;
        button(start,bottom,30,"<",()->turn(selected-1));
        button(x+w-38,bottom,30,">",()->turn(selected+1));
        lines.clear();
        int n=0;
        for(var step:chapters.get(selected).body().split("[|]")) {
            int number=++n;
            for(var line:font.split(Component.literal(Objects.requireNonNull(step)),w-split-46)) {
                lines.add(new Line(number,line));
                number=0;
            }
        }
        scroll=Math.clamp(scroll,0,Math.max(0,lines.size()-visible));
        if (lines.size()>visible) {
            button(x+w-22,y+47,16,"↑",()->move(-visible));
            button(x+w-22,bottom-21,16,"↓",()->move(visible));
        }
    }

    private void browse(int step) {
        first=Math.clamp(first+step,0,Math.max(0,Math.floorDiv(index.size()-1,slots)*slots));
        filtering=true;
        rebuildWidgets();
    }
    private void move(int step) { scroll=Math.clamp(scroll+step,0,Math.max(0,lines.size()-visible)); }
    @Override public void tick() { if(filtering) rebuildWidgets(); }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy) {
        if (mx<x+split) browse(dy>0?-slots:slots);
        else move(dy>0?-2:2);
        return true;
    }
    @Override public boolean keyPressed(@NonNull KeyEvent key) {
        if (key.input()==InputConstants.KEY_PAGEUP || key.input()==InputConstants.KEY_PAGEDOWN) {
            turn(selected+(key.input()==InputConstants.KEY_PAGEUP?-1:1));
            return true;
        }
        return super.keyPressed(key);
    }
    @Override public boolean inWorkbench() { return parent!=null; }
    @Override public boolean canResume() { return parent instanceof Navigation.Page page && page.canResume(); }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {}

    private void draw(GuiGraphicsExtractor g,String text,int a,int b,int color,int room) {
        if (text==null) return;
        String shown=font.width(text)<=room ? text : font.plainSubstrByWidth(text,Math.max(0,room-font.width("…")))+"…";
        g.text(font,shown,a,b,color,false);
    }

    @Override public void extractRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
        g.fill(0,0,width,height,0x990B1013);
        Industrial.frame(g,x,y,w,h,100);
        Industrial.stripes(g,x+3,y,w-6,Industrial.EDGE);
        int spine=x+split,bottom=y+h-24;
        g.fill(spine,y+5,x+w-4,y+h-4,PAPER);
        g.fill(spine,y+5,spine+3,y+h-4,0xFFC99259);
        g.fill(spine+3,y+5,spine+5,y+h-4,0xFFEACDA5);
        draw(g,"Redstone Studio",x+9,y+12,Industrial.COPPER,split-14);
        if(index.isEmpty()) draw(g,tr("Aucun résultat","No results"),x+9,y+52,Industrial.DIM,split-12);
        var range=index.isEmpty()?"0":(first+1)+" - "+Math.min(first+slots,index.size());
        draw(g,range,x+(split-font.width(range))/2,bottom+5,Industrial.TEXT,split-58);
        var c=chapters.get(selected);
        g.item(c.icon(),spine+10,y+12);
        draw(g,tr("FICHE ","PAGE ")+(selected+1),spine+31,y+10,RUST,w-split-87);
        draw(g,c.title(),spine+31,y+22,INK,w-split-39);
        if (font.width(java.util.Objects.requireNonNull(c.title()))>w-split-39 && mx>=spine+31 && my>=y+21 && my<y+33)
            g.setTooltipForNextFrame(font,Component.literal(java.util.Objects.requireNonNull(c.title())),mx,my);
        g.fill(spine+10,y+37,x+w-10,y+38,0xFFCCA87D);
        for (int i=0;i<visible && scroll+i<lines.size();i++) {
            var line=lines.get(scroll+i);
            int top=y+46+i*12;
            if (line.step()>0) {
                g.fill(spine+10,top-1,spine+21,top+10,RUST);
                draw(g,""+line.step(),spine+13,top,PAPER,8);
            }
            g.text(font,Objects.requireNonNull(line.text()),spine+25,top,INK,false);
        }
        String count=(selected+1)+" / "+chapters.size();
        draw(g,count,spine+(w-split-font.width(count))/2,bottom+5,RUST,w-split-74);
        super.extractRenderState(g,mx,my,delta);
    }
}
