package fr.guimex.redstoneengineering.client.lab;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.lab.Assembler;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.components.Whence;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Objects;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Le profil et le programme sont deux documents à lignes numérotées. Aucun accès au monde. */
public final class AssemblerScreen extends LabScreen {
    private static final int LIMIT = 30_000, TOP = 69, STEP = 12, LEFT = 40;
    private final Screen parent;
    private final int address;
    private final long memoryRevision;
    private final String initialBits;
    private Assembler.Image single;
    private final int targetRom;
    private final boolean light;
    private final int text, accent, hint, surface, selected, ok, error;
    private final Draft profile, source;
    private boolean advanced, dragging, editing = true, restoring;
    private int slot = 1, pending, first, offset, messageTop;
    private long until;
    private String message = "";
    private String language = "";
    private Assembler.Problem problem;
    private List<String> choices = List.of();
    private boolean refresh;

    /** Utilise la sélection et les raccourcis natifs, sans retour à la ligne visuel. */
    private static final class Draft extends MultilineTextField {
        int first, scroll;

        Draft(Font font, String value) {
            super(font, LIMIT * 64);
            setCharacterLimit(LIMIT);
            reset(value);
        }

        void reset(String raw) {
            setValue(Objects.requireNonNull(raw.replace("\r\n","\n").replace('\r','\n')));
            jump(0,0,false);
            first = scroll = 0;
        }

        int start(int row) { return getLineView(row).beginIndex(); }
        int end(int row) { return getLineView(row).endIndex(); }
        int a() { return getSelected().beginIndex(); }
        int b() { return getSelected().endIndex(); }
        @NonNull String part(int from,int to) { return Objects.requireNonNull(value().substring(from,to)); }
        @NonNull String line(int row) { return part(start(row),end(row)); }

        void jump(int row, int column, boolean select) {
            row = Math.clamp(row,0,getLineCount()-1);
            setSelecting(select);
            seekCursor(Whence.ABSOLUTE, Math.clamp(start(row)+column,start(row),end(row)));
            setSelecting(false);
        }
    }

    private final java.util.function.Supplier<String> paste;
    private final java.util.function.Consumer<String> copy;

    public AssemblerScreen(Screen parent) {
        this(parent,-1,Programs.profile(),Programs.source(),"");
    }

    AssemblerScreen(Screen parent,int address,String definition,String instruction,String bits) {
        this(parent,address,definition,instruction,bits,
                () -> net.minecraft.client.Minecraft.getInstance().keyboardHandler.getClipboard(),
                value -> net.minecraft.client.Minecraft.getInstance().keyboardHandler.setClipboard(java.util.Objects.requireNonNull(value)));
    }

    AssemblerScreen(Screen parent,int address,String definition,String instruction,String bits,
                    java.util.function.Supplier<String> paste, java.util.function.Consumer<String> copy) {
        super(Component.literal(tr("Assembleur","Assembler")));
        this.paste=paste;
        this.copy=copy;
        this.parent = parent;
        this.address=address;
        this.initialBits=bits;
        this.memoryRevision=RomGuide.revision();
        int selectedRom=0;
        if (parent!=null) for (var child:parent.children()) if (child instanceof BoardCanvas canvas) {
            selectedRom=canvas.selectedRom();
            break;
        }
        targetRom=selectedRom;
        light = parent instanceof Panel panel && panel.lightTheme();
        text = light ? 0xFF152A3B : Industrial.TEXT;
        accent = light ? 0xFF884009 : Industrial.COPPER;
        hint = light ? 0xFF405161 : Industrial.DIM;
        surface = light ? 0xFFF9F4EB : Industrial.SURFACE;
        selected = light ? 0xFFDFE8ED : 0xFF273C47;
        ok = light ? 0xFF00614E : 0xFF6FE1C0;
        error = light ? 0xFF9A2016 : 0xFFFF9281;
        profile = new Draft(font, definition);
        source = new Draft(font, instruction);
        profile.setValueListener(_ -> changed());
        source.setValueListener(_ -> changed());
    }

    void useReading(String sourceText) {
        Programs.edit(profile.value(),sourceText);
        source.reset(sourceText);
        switchTo(false);
        message=tr("ROM importée · assemble puis enregistre dans une case libre","ROM imported. Assemble, then save to an empty slot.");
    }

    boolean lightTheme() { return light; }

    private Draft draft() { return advanced ? profile : source; }
    private int rows() { return Math.max(1,(height-45-TOP)/STEP); }
    private int middle() { return width/2; }
    private int right() { return middle()+5; }
    private int bottom() { return TOP + rows()*STEP; }
    private boolean french() { return minecraft.getLanguageManager().getSelected().startsWith("fr"); }

    private boolean examples;

    private void changed() {
        if (restoring) return;
        if (address<0) Programs.edit(profile.value(),source.value());
        else {
            RomJobs.invalidatePreview(single);
            single=null;
        }
        clear();
    }

    private Assembler.Image image() { return address<0 ? Programs.image() : single; }

    private void previewWord() {
        if (single==null) assemble();
        if (single==null) return;
        if (memoryRevision!=RomGuide.revision() || RomGuide.access()==null) {
            message=tr("ROM modifiée · vise à nouveau la case","ROM changed. Aim at the cell again.");
            return;
        }
        switch (RomJobs.view().phase()) {
            case IDLE,DONE,RESTORED -> {
                RomJobs.prepareAt(single,address);
                minecraft.gui.setScreen(new RomWriteScreen(this));
            }
            default -> message=tr("Opération en cours · termine-la dans ROM physique",
                    "Finish the current operation in Physical ROM.");
        }
    }

    private void clear() {
        if (examples) { examples=false; refresh=true; }
        choices = List.of();
        first = offset = pending = messageTop = 0;
        message = "";
        problem = null;
    }

    private void button(int x, int y, int w, String name, Runnable action, boolean primary) {
        addRenderableWidget(new Industrial.Control(font,x,y,w,18,Objects.requireNonNull(name),() -> {
            if (Workbench.labAccess()) action.run();
            else minecraft.gui.setScreen(null);
        }, primary ? Industrial.Style.PRIMARY : Industrial.Style.PLAIN,false,ItemStack.EMPTY));
    }

    // Le curseur dessiné par cet écran ne déclenche pas la saisie SDL d'un EditBox.
    private void setEditing(boolean enabled) {
        editing = enabled;
        if (minecraft.gui.screen() == this) minecraft.onTextInputFocusChange(this,enabled);
    }

    @Override public void added() {
        super.added();
        setEditing(true);
    }

    @Override public void removed() {
        if (pending!=0) { pending=0; message=""; }
        dragging = false;
        minecraft.onTextInputFocusChange(this,false);
        super.removed();
    }

    @Override protected void init() {
        setEditing(editing);
        String next = minecraft.getLanguageManager().getSelected();
        if (!language.equals(next)) {
            language = next;
            message = "";
            pending = 0;
        }
        navigation();
        if (address>=0) {
            button(8,32,72,advanced ? tr("Code","Source") : tr("Profil","Profile"),() -> switchTo(!advanced),false);
            button(83,32,72,tr("Compléter","Complete"),this::complete,false);
            button(158,32,72,tr("Assembler","Assemble"),this::assemble,false);
            button(233,32,Math.min(width-241,110),tr("Aperçu","Preview"),this::previewWord,true);
            reveal();
            return;
        }
        button(68,7,73,examples ? tr("Annuler","Cancel") : tr("Exemples","Examples"),() -> {
            boolean open=!examples;
            clear();
            examples=open;
            refresh=true;
            if (open) message=tr("Choisis la taille d’une instruction · 12 ou 16 bits.","Choose how many bits each instruction uses · 12 or 16.");
        },false);
        if (examples) {
            boolean linked=targetRom!=0 && !RomGuide.savedProfile().isEmpty();
            int step=linked && width<380 ? (width-152)/3 : 56;
            button(145,7,step-3,"LDI 12",() -> example(12),pending==12);
            button(145+step,7,step-3,"LDI 16",() -> example(16),pending==16);
            if (linked) profileButton(145+2*step,Math.min(89,width-153-2*step));
        } else {
            memoryButtons();
        }

        String[] names = { advanced ? "Code" : tr("Profil","Profile"),
                advanced ? tr("Aide","Help") : tr("Compléter","Complete"),
                tr("Assembler","Assemble"), tr("Case ","Slot ")+slot, tr("Sauver","Save"),tr("Ouvrir","Open") };
        if (width<400) {
            if (!advanced) names[1] = tr("Aide +","Suggest");
            names[2] = tr("Coder","Encode");
            names[3] = "#"+slot;
        }
        Runnable[] actions = {() -> switchTo(!advanced),this::complete,this::assemble,() -> {
            slot = slot%12+1;
            clear();
            message = Programs.occupied(slot) ? tr("Case occupée","Slot in use") : tr("Case libre","Empty slot");
            refresh = true;
        }, () -> file(true),() -> file(false)};
        for (int i=0;i<names.length;i++) {
            int x = i*(width-16)/names.length;
            button(8+x,32,(i+1)*(width-16)/names.length-x-2,names[i],actions[i],i==2);
        }
        reveal();
    }

    private void memoryButtons() {
        boolean compact = width<460;
        int physicalWidth = compact ? Math.min(102, width-267) : 102;
        button(width-physicalWidth-8,7,physicalWidth,
                physicalWidth < 80 ? tr("ROM jeu","In-world") : tr("ROM physique","Physical ROM"),() -> {
            RomGuide.begin();
            minecraft.gui.setScreen(new RomScreen(this));
        },false);
        button(145,7,compact ? 53 : 94,compact ? tr("ROM sim.","Sim ROM") : tr("+ ROM simulée","+ Virtual ROM"),() -> simulate(0),false);
        if (targetRom!=0) button(compact ? 201 : 242,7,compact ? 55 : 104,
                compact ? tr("Recharger","Reload") : tr("Remplacer ROM","Replace ROM"),() -> simulate(targetRom),false);
        else profileButton(compact ? 201 : 242,compact ? 55 : 104);
    }

    private static final int APPLY_PROFILE=3, RESTORE_PROFILE=4, IMPORT_PROFILE=5;
    private String previousProfile="", appliedProfile="", requestedProfile="";

    private void profileButton(int x,int w) {
        String saved=RomGuide.savedProfile();
        if (saved.isEmpty()) return;
        boolean undo=saved.equals(appliedProfile) && !profile.value().equals(previousProfile);
        String label=undo ? tr("Rétablir","Restore") : tr("Profil ROM","ROM profile");
        if (font.width(Objects.requireNonNull(label))>w-5 && !undo) label=tr("P. ROM","ROM prof.");
        button(x,7,w,label,() -> applyProfile(saved,undo),false);
    }

    private void applyProfile(String saved,boolean undo) {
        if (!saved.equals(RomGuide.savedProfile())) {
            clear();
            refresh=true;
            message=tr("Mémoire modifiée · rouvre la ROM","Memory changed. Reopen the ROM.");
            return;
        }
        String next=undo ? previousProfile : saved;
        if (next.equals(profile.value())) {
            switchTo(true);
            message=tr("Ce profil est déjà actif.","This profile is already active.");
            return;
        }
        long now=System.nanoTime();
        int request=undo?RESTORE_PROFILE:APPLY_PROFILE;
        if (pending!=request || !requestedProfile.equals(next) || now>until) {
            clear();
            examples=targetRom!=0;
            refresh=true;
            requestedProfile=next;
            pending=request;
            until=now+5_000_000_000L;
            message=undo ? tr("Clique à nouveau pour rétablir le profil précédent. Ton code reste intact.",
                    "Click again to restore the previous profile. Your code stays intact.")
                    : tr("Clique à nouveau pour utiliser le profil de la ROM. Ton code reste intact.",
                    "Click again to use the ROM profile. Your code stays intact.");
            return;
        }
        previousProfile=undo?"":profile.value();
        appliedProfile=undo?"":saved;
        restoring=true;
        try { profile.reset(next); }
        finally { restoring=false; }
        Programs.edit(profile.value(),source.value());
        switchTo(true);
        message=tr("Profil chargé · vérifie ton code puis clique sur Assembler",
                "Profile loaded. Check the code, then click Assemble.");
    }

    private void example(int preset) {
        long now=System.nanoTime();
        if (pending!=preset || now>until) {
            pending=preset;
            until=now+5_000_000_000L;
            refresh=true;
            String name="LDI "+preset;
            message=tr("Reclique sur ","Click ")+name+tr(" pour remplacer le profil et le programme · sauvegardes intactes",
                    " to replace the profile and program. Saved slots stay intact.");
            return;
        }
        String definition=preset==12?Assembler.LDI_12:Assembler.LDI_16;
        String code=Assembler.LDI_SOURCE;
        restoring=true;
        try {
            previousProfile=appliedProfile=requestedProfile="";
            profile.reset(definition);
            source.reset(code);
        } finally { restoring=false; }
        Programs.edit(definition,code);
        switchTo(false);
        assemble();
        message=tr("LDI R0 5 place 5 dans R0. Lis les bits de gauche à droite · 0011 pour LDI, 0000 pour R0, puis la valeur 5. Pour changer le format, ouvre Profil.",
                "LDI R0 5 puts 5 in R0. Read from the left · 0011 for LDI, 0000 for R0, then the value 5. Open Profile to change the format.");
    }

    private void simulate(int target) {
        var image = Programs.image();
        if (image==null) {
            if (problem==null) message = tr("Assemble le programme avant de lancer la simulation.","Assemble the program before simulating.");
            return;
        }
        try {
            BoardCanvas.simulate(target,Programs.profile(),image);
            Workbench.openCircuit();
        } catch (IllegalArgumentException issue) {
            clear();
            message = switch (String.valueOf(issue.getMessage())) {
                case "width" -> tr("Choisis un profil avec autant de bits par instruction que la ROM.","Match the number of bits per instruction to the ROM.");
                case "capacity" -> tr("La ROM est trop petite. Raccourcis le programme.","The program won’t fit in this ROM. Shorten it.");
                case "limit" -> tr("Limite de 160 composants · libère de la place pour la ROM et les fils",
                        "The circuit can hold 160 components. Make room for the ROM and wires.");
                default -> tr("Montage impossible · vérifie le circuit","Cannot place ROM. Check the circuit.");
            };
        }
    }

    private void switchTo(boolean next) {
        advanced = next;
        setEditing(true);
        clear();
        reveal();
        refresh = true;
    }

    private void file(boolean save) {
        boolean exists = Programs.occupied(slot);
        int request = save ? 1 : 2;
        long now = System.nanoTime();
        if (exists && (save || Programs.dirty()) && (pending!=request || now>until)) {
            clear();
            pending = request;
            until = now + 5_000_000_000L;
            message = save ? tr("Clique encore sur Sauver pour remplacer cette case","Click Save again to replace this slot.")
                    : tr("Clique encore sur Ouvrir pour remplacer le brouillon actuel","Click Open again to replace this draft.");
            return;
        }
        clear();
        if (save && Programs.save(slot)) {
            message = tr("Profil et programme enregistrés · ","Profile and program saved · ")+slot;
        } else if (!save && exists && Programs.load(slot)) {
            String p = Programs.profile(), s = Programs.source();
            restoring = true;
            try {
                previousProfile=appliedProfile=requestedProfile="";
                profile.reset(p);
                source.reset(s);
            } finally { restoring = false; }
            switchTo(false);
            message = tr("Programme ouvert · ","Opened program · ")+slot;
        } else message = !save && !exists ? tr("Case vide","Empty slot")
                : tr("Fichier inaccessible ou invalide · essaie une autre case","File unavailable or invalid. Try another slot.");
    }

    private void complete() {
        clear();
        if (advanced) {
            message = tr("Écris le nombre de bits sur la première ligne, puis une instruction par ligne. Exemple sur 12 bits · LIRE 1111 u8",
                    "Start with the bit count, then write one instruction per line. Example for 12 bits · LIRE 1111 u8");
            return;
        }
        try {
            choices = Assembler.complete(profile.value(),source.line(source.getLineAtCursor()));
            if (choices.size()==1) choose(0);
            else message = choices.isEmpty() ? tr("Aucune suggestion · vérifie le profil actif","No suggestions. Check the active profile.")
                    : tr("Choisis une suggestion dans la liste","Choose a suggestion.");
        } catch (Assembler.Problem issue) { problem = issue; }
    }

    private void choose(int index) {
        String line = choices.get(index);
        int row = source.getLineAtCursor();
        if (source.value().length()+line.length()-source.line(row).length()>LIMIT) { tooLong(); return; }
        source.jump(row,0,false);
        source.jump(row,source.line(row).length(),true);
        source.insertText(line);
        clear();
        setEditing(true);
        reveal();
    }

    private void assemble() {
        clear();
        try {
            var image = address<0 ? Programs.compile() : Assembler.assemble(profile.value(),source.value());
            if (address>=0) {
                single=null;
                if (image.words().size()!=1 || image.width()!=RomGuide.width()) {
                    message=tr("Écris une seule instruction de ","Enter exactly one instruction of ")+RomGuide.width()+" bits.";
                    return;
                }
                single=image;
                if (advanced) switchTo(false);
                message=tr("Vérifie le mot puis clique sur Aperçu · seule l’adresse @","Check the word, then click Preview. Only address @")
                        +address+tr(" sera proposée pour écriture"," will be proposed for writing.");
                return;
            }
            if (advanced) switchTo(false);
            message = image.words().size()+tr(" mots de "," words of ")+image.width()+tr(" bits · clique sur un mot pour retrouver sa ligne",
                    " bits · Click a word to find its source line");
        } catch (Assembler.Problem issue) { problem = issue; }
    }

    private void locate(boolean inProfile,int row,int column) {
        advanced = inProfile;
        setEditing(true);
        refresh = true;
        draft().jump(row-1,column-1,false);
        reveal();
    }

    private void tooLong() {
        clear();
        message = tr("Limite de 30 000 caractères · raccourcis le texte","30,000-character limit. Shorten the text.");
    }

    private void reveal() {
        var d = draft();
        int row = d.getLineAtCursor();
        d.first = Math.clamp(d.first,Math.max(0,row-rows()+1),row);
        int px = font.width(d.part(d.start(row),d.cursor()));
        d.scroll = Math.clamp(d.scroll,Math.max(0,px-middle()+LEFT+10),px);
    }

    private void clickText(double x, double y, boolean select) {
        var d = draft();
        int row = Math.clamp(d.first + (int)Math.floor((y-TOP)/STEP),0,d.getLineCount()-1);
        int xPos = Math.max(0,(int)x-LEFT+d.scroll);
        d.jump(row,font.plainSubstrByWidth(d.line(row),xPos+1).length(),select);
        reveal();
    }

    @Override public boolean mouseClicked(@NonNull MouseButtonEvent event, boolean twice) {
        if (!Workbench.labAccess()) return false;
        if (event.button()!=InputConstants.MOUSE_BUTTON_LEFT) return false;
        double x = event.x(), y = event.y();
        if (problem!=null && y>=height-42) {
            locate(problem.profile(),problem.line(),problem.column());
            return true;
        }
        if (y>=TOP && y<bottom()) {
            if (examples) clear();
            if (x<middle()) {
                clearFocus();
                setEditing(true);
                dragging = true;
                clickText(x,y,event.hasShiftDown());
                if (twice) draft().selectWordAtCursor();
                if (!choices.isEmpty()) clear();
            } else {
                int index = first + (int)(y-TOP)/STEP;
                if (!choices.isEmpty()) {
                    if (index<choices.size()) choose(index);
                } else {
                    var image = image();
                    if (image!=null && index<image.words().size()) {
                        var word = image.words().get(index);
                        locate(false,word.line(),1);
                        problem = null;
                        messageTop = 0;
                        message = "@"+(address<0?word.address():address)+" → "+fr.guimex.redstoneengineering.lab.RomListing.decode(profile.value(),List.of(word.bits())).lines().getFirst();
                    }
                }
            }
            return true;
        }
        if (super.mouseClicked(event,twice)) {
            clearFocus();
            setEditing(true);
            return true;
        }
        return false;
    }

    @Override public boolean mouseDragged(@NonNull MouseButtonEvent e,double dx,double dy) {
        if (!dragging) return super.mouseDragged(e,dx,dy);
        clickText(e.x(),e.y(),true);
        return true;
    }

    @Override public boolean mouseReleased(@NonNull MouseButtonEvent e) {
        dragging = false;
        return super.mouseReleased(e);
    }

    private int visibleBits() {
        return Math.max(1,(width-right()-70)/Math.max(font.width("1"),font.width("0")));
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        int step = vertical>0 ? -1 : 1;
        if (y>=height-42) {
            messageTop = Math.max(0,messageTop+step);
        } else if (x<middle()) {
            Draft d = draft();
            d.first = Math.clamp(d.first+step*3,0,Math.max(0,d.getLineCount()-rows()));
        } else {
            var image = image();
            if (choices.isEmpty() && image!=null && (minecraft.hasShiftDown() || horizontal!=0)) {
                if (horizontal!=0) step = horizontal>0 ? -1 : 1;
                offset = Math.clamp(offset+step*Math.max(1,visibleBits()-1),0,Math.max(0,image.width()-visibleBits()));
            } else {
                int size = !choices.isEmpty() || image==null ? choices.size() : image.words().size();
                first = Math.clamp(first+step*3,0,Math.max(0,size-rows()));
            }
        }
        return true;
    }

    void transferProfile(String data) {
        try {
            if (data==null) {
                clear();
                copy.accept(Assembler.exportProfile(profile.value()));
                message=tr("Profil copié. Ouvre Profil et colle deux fois pour l’importer.","Profile copied. Open Profile and paste twice to import.");
                return;
            }
            String next=Assembler.importProfile(data);
            long now=System.nanoTime();
            if (pending!=IMPORT_PROFILE || !requestedProfile.equals(next) || now>until) {
                clear();
                requestedProfile=next;
                pending=IMPORT_PROFILE;
                until=now+5_000_000_000L;
                message=tr("Colle encore dans les 5 s pour remplacer le profil. Le code reste intact.","Paste again within 5 s to replace only the profile. Your code stays intact.");
                return;
            }
            previousProfile=appliedProfile=requestedProfile="";
            restoring=true;
            try { profile.reset(next); }
            finally { restoring=false; }
            Programs.edit(profile.value(),source.value());
            switchTo(true);
            message=tr("Profil importé. Vérifie le code puis clique sur Assembler.","Profile imported. Check your code, then click Assemble.");
        } catch (IllegalArgumentException ex) {
            clear();
            message=tr("Profil illisible. Copie-le depuis Profil avec Ctrl + Maj + C.","Can’t read this profile. Open Profile and copy it with Ctrl + Shift + C.");
        }
    }

    private void insert(String input) {
        Draft d = draft();
        if (d.value().length() - (d.b()-d.a()) + input.length()>LIMIT) { tooLong(); return; }
        d.insertText(input);
        reveal();
    }

    @Override public boolean keyPressed(@NonNull KeyEvent e) {
        if (!Workbench.labAccess()) { minecraft.gui.setScreen(null); return true; }
        if (e.isEscape()) {
            if (examples || pending==APPLY_PROFILE || pending==RESTORE_PROFILE || pending==IMPORT_PROFILE) clear(); else onClose();
            return true;
        }
        if (e.isCycleFocus()) {
            setEditing(false);
            return super.keyPressed(e);
        }
        // Les événements de certains claviers omettent les modificateurs maintenus.
        boolean control = e.hasControlDown() || minecraft.hasControlDown();
        if (editing && control && (e.shortcutKey()=='a' || e.shortcutKey()==0 && e.input()==InputConstants.KEY_A)) {
            var d = draft();
            d.jump(0,0,false);
            d.jump(d.getLineCount()-1,d.line(d.getLineCount()-1).length(),true);
            reveal();
            return true;
        }
        if (control && e.input()==InputConstants.KEY_RETURN) {
            assemble();
            return true;
        }
        if (!editing) return super.keyPressed(e);
        if (address<0 && advanced && control && (e.hasShiftDown() || minecraft.hasShiftDown()) && (e.shortcutKey()=='c' || e.shortcutKey()==0 && e.input()==InputConstants.KEY_C)) {
            transferProfile(null);
            return true;
        }
        if (e.isPaste() || e.shortcutKey()==0 && control && e.input()==InputConstants.KEY_V
                && !e.hasAltDown() && !e.hasShiftDown()) {
            String text=paste.get().replace("\r\n","\n").replace('\r','\n').replace('\t',' ');
            if (text.startsWith("RE-ASM-")) {
                if (address<0 && advanced) transferProfile(text);
                else message=tr("Ouvre Profil dans l’assembleur.","Open Profile in the assembler.");
            } else insert(text);
            return true;
        }
        if (e.input()==InputConstants.KEY_RETURN || e.input()==InputConstants.KEY_NUMPADENTER) {
            insert("\n");
            return true;
        }
        if (control && e.input()==InputConstants.KEY_SPACE) {
            complete();
            return true;
        }
        if (draft().keyPressed(e)) {
            if (!choices.isEmpty()) clear();
            reveal();
        }
        return true;
    }

    @Override public boolean charTyped(@NonNull CharacterEvent e) {
        if (!Workbench.labAccess() || !e.isAllowedChatCharacter()) return false;
        if (!editing) return super.charTyped(e);
        insert(e.codepointAsString());
        return true;
    }

    @Override public void tick() {
        if (!Workbench.labAccess()) { minecraft.gui.setScreen(null); return; }
        if (pending!=0 && System.nanoTime()>until) {
            if (examples) {
                boolean profileRequest=pending==APPLY_PROFILE || pending==RESTORE_PROFILE || pending==IMPORT_PROFILE;
                pending=0;
                message=profileRequest ? tr("Confirmation expirée · réessaie","Confirmation expired. Try again.")
                        : tr("Confirmation expirée · resélectionne l’exemple","Confirmation expired. Select the example again.");
                refresh=true;
            } else clear();
        }
        if (refresh) { refresh = false; rebuildWidgets(); }
    }

    @Override public void onClose() { minecraft.gui.setScreen(Workbench.labAccess() ? parent : null); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean isInputCaptured() { return editing || super.isInputCaptured(); }
    @Override public void extractBackground(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {}

    private void label(GuiGraphicsExtractor g,String value,int x,int y,int color) {
        g.text(font,Objects.requireNonNull(value),x,y,color,false);
    }

    private void editor(GuiGraphicsExtractor g) {
        Draft d = draft();
        int cursorRow = d.getLineAtCursor();
        String title = advanced ? tr("Profil","Profile") : tr("Programme","Program");
        label(g,title+"  "+(cursorRow+1)+" · "+(1+d.cursor()-d.start(cursorRow)),10,56,accent);
        g.outline(8,TOP-1,middle()-11,rows()*STEP+2,editing ? accent : Industrial.EDGE);
        for (int i=0;i<rows() && i+d.first<d.getLineCount();i++) {
            int row = d.first+i, y = TOP+i*STEP;
            boolean wrong = problem!=null && problem.profile()==advanced && row+1==problem.line();
            if (row==cursorRow) g.fill(9,y,middle()-4,y+STEP,selected);
            label(g,String.valueOf(row+1),10,y+2,wrong ? error : hint);
            int start = d.start(row), end = d.end(row);
            int x = LEFT-d.scroll;
            g.enableScissor(LEFT-1,y,middle()-5,y+STEP);
            if (d.a()<end && d.b()>start) {
                int from = x+font.width(d.part(start,Math.max(d.a(),start)));
                int to = x+font.width(d.part(start,Math.min(d.b(),end)));
                g.fill(from,y,to,y+STEP,light ? 0xFFA8CBDC : 0xFF3B607B);
            }
            String line = d.line(row);
            int hash = line.indexOf('#');
            int codeEnd = hash==-1 ? line.length() : hash;
            int split = 0;
            while (split<codeEnd && Character.isWhitespace(line.charAt(split))) split++;
            while (split<codeEnd && !Character.isWhitespace(line.charAt(split)) && line.charAt(split)!=',') split++;
            var name = Objects.requireNonNull(line.substring(0,split));
            var arguments = Objects.requireNonNull(line.substring(split,codeEnd));
            label(g,name,x,y+2,wrong ? error : ok);
            label(g,arguments,x+font.width(name),y+2,wrong ? error : text);
            if (hash!=-1) label(g,line.substring(hash),x+font.width(name)+font.width(arguments),y+2,hint);
            if (editing && row==cursorRow) {
                int caret = x+font.width(d.part(start,d.cursor()));
                minecraft.textInputManager().setTextInputArea(caret,y,caret+1,y+STEP);
                if (System.nanoTime()/500_000_000L%2==0) g.fill(caret,y+1,caret+1,y+STEP-1,accent);
            }
            g.disableScissor();
        }
    }

    private void output(GuiGraphicsExtractor g,int mx,int my) {
        var image = image();
        int x = right();
        if (image==null && choices.isEmpty()) {
            boolean blank=source.value().isBlank();
            label(g,advanced ? tr("Format","Format") : address>=0 ? tr("Modifier un mot","Edit one word")
                    : blank ? tr("Premiers pas","Getting started") : tr("Vérifier le programme","Check your program"),x,56,accent);
            String help = advanced
                    ? tr("Ligne 1 · nombre de bits\nPuis un ordre par ligne\nNom, code, valeurs\nExemple sur 12 bits\nLDI 0011 r4 u4\nr4 · registre sur 4 bits\nu4 · nombre de 0 à 15\ns · nombre avec signe\nz · bits forcés à 0",
                         "Line 1 · bit count\nOne instruction per line\nName, code, values\n12-bit example\nLDI 0011 r4 u4\nr4 · 4-bit register ID\nu4 · number from 0 to 15\ns · signed number\nz · bits set to 0")
                    : tr("1. Écris un ordre par ligne.\n2. Clique sur Assembler.\n3. Clique sur le résultat pour retrouver la ligne.\nAprès #, écris tes notes.",
                         "1. Write one instruction per line.\n2. Click Assemble.\n3. Click a result to find its line.\nWrite notes after #.");
            if (!blank && !advanced) help=tr("1. Clique sur Assembler.\n2. Vérifie les bits de chaque ligne.\n3. Choisis une case libre et clique sur Sauver.",
                    "1. Click Assemble.\n2. Check the bits for each line.\n3. Pick an empty slot and click Save.");
            if (address>=0 && !advanced) help=tr("Mot relevé","Observed word")+"\n"+initialBits+"\n\n"
                    +tr("Une instruction · profil temporaire · aperçu avant écriture",
                    "One instruction. Temporary profile. Preview before writing.");
            if (address<0 && width<400) help = help.replace("Assembler.","Coder.").replace("Assemble.","Encode.");
            instructions(g,help,x,TOP+2,width-x-10,(bottom()-TOP-1)/10,10,hint);
            return;
        }
        boolean suggestions = !choices.isEmpty();
        int count = suggestions ? choices.size() : Objects.requireNonNull(image).words().size();
        first = Math.clamp(first,0,Math.max(0,count-rows()));
        if (image!=null) offset = Math.min(offset,Math.max(0,image.width()-visibleBits()));
        if (suggestions) label(g,tr("Suggestions","Suggestions"),x,56,accent);
        else {
            label(g,"@",x,56,accent);
            label(g,"L.",x+30,56,accent);
            int end = Math.min(offset+visibleBits(),Objects.requireNonNull(image).width());
            String heading = "b"+(image.width()-1-offset)+" → b"+(image.width()-end);
            if (font.width("Bits "+heading)<=width-x-68) heading = "Bits "+heading;
            label(g,heading,x+60,56,accent);
        }
        g.enableScissor(x,TOP,width-8,bottom());
        for (int i=0;i<rows() && i+first<count;i++) {
            int index = i+first, y = TOP+i*STEP;
            boolean hover = mx>=x && my>=y && my<y+STEP;
            if (suggestions) {
                if (hover) g.fill(x,y,width-8,y+STEP,selected);
                label(g,choices.get(index),x,y+2,ok);
            } else {
                var word = Objects.requireNonNull(image).words().get(index);
                if (hover || !advanced && word.line()==source.getLineAtCursor()+1) g.fill(x,y,width-8,y+STEP,selected);
                label(g,""+(address<0 ? word.address() : address),x,y+2,text);
                label(g,""+word.line(),x+30,y+2,hint);
                label(g,word.bits().substring(offset,Math.min(offset+visibleBits(),word.bits().length())),x+60,y+2,ok);
            }
        }
        g.disableScissor();
        if (count>rows()) {
            int start = TOP+rows()*STEP*first/count;
            g.fill(width-7,start,width-5,start+Math.max(2,rows()*STEP*rows()/count),accent);
        }
    }

    private void status(GuiGraphicsExtractor g) {
        String value = message;
        if (problem!=null) value = tr("Clique pour corriger · ","Click to correct · ")+problem.message(french());
        if (problem!=null && problem.profile() && profile.value().isBlank())
            value = tr("Profil vide. Écris 4 en première ligne pour un mot de 4 bits. Ajoute une instruction par ligne, par exemple POSER 10 u2.",
                    "Empty profile. Write 4 on the first line for a 4-bit word. Add one instruction per line, such as POSER 10 u2.");
        if (value.isEmpty() && address>=0)
            value=initialBits.contains("?") ? tr("Lecture incomplète · rapproche-toi et relis les bits manquants",
                    "Incomplete read. Move closer and read the missing bits again.")
                    : tr("Une seule adresse ciblée · programme intact","One address selected. Program unchanged.");
        if (value.isEmpty() && advanced && address < 0)
            value = tr("Ctrl + Maj + C copie le profil. Colle deux fois en 5 s pour le remplacer. Ton programme reste intact.",
                    "Ctrl + Shift + C copies the profile. Paste twice within 5 s to replace it. Your program stays intact.");
        if (value.isEmpty() && image()!=null)
            value = tr("La ROM simulée ne pose aucun bloc dans ton monde.",
                    "Simulating a ROM leaves the blocks in your world untouched.");
        if (value.isEmpty()) value = tr("Ctrl + Entrée convertit le code en bits. Définis tes instructions dans Profil.",
                "Ctrl + Enter turns code into bits. Define your instructions in Profile.");
        var image = image();
        if (image!=null && image.width()>visibleBits())
            value += tr("  Maj + molette pour parcourir les bits","  Shift + scroll to browse bits.");
        var lines = font.split(Component.literal(value),width-28);
        messageTop = Math.clamp(messageTop,0,Math.max(0,lines.size()-3));
        g.fill(8,height-42,width-8,height-41,problem==null ? Industrial.EDGE : error);
        for (int i=0;i<3 && i+messageTop<lines.size();i++)
            g.text(font,Objects.requireNonNull(lines.get(i+messageTop)),10,height-37+i*10,
                    problem==null ? text : error,false);
        if (lines.size()>3) label(g,"↕",width-16,height-29,accent);
    }

    @Override public void extractRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
        pointer(mx,my);
        Industrial.frame(g,0,0,width,height,surface,Industrial.EDGE,Industrial.INNER);
        Industrial.stripes(g,6,0,width-12,Industrial.EDGE);
        if (address>=0) caption(g,"@"+address+" · "+RomGuide.name()+" · "+tr("Une instruction","One instruction"),70,12,width-80,accent);
        else if (width>=540 && !examples) label(g,tr("Assembleur","Assembler"),352,12,text);
        editor(g);
        output(g,mx,my);
        status(g);
        super.extractRenderState(g,mx,my,delta);
    }
}
