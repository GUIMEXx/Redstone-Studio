package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.builder.RomWriter.History;
import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Seul le serveur sélectionne une sauvegarde et décide si elle peut quitter l'historique. */
public final class RomHistoryScreen extends LabScreen {
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss",Locale.ROOT)
            .withZone(ZoneId.systemDefault());
    private final RomWriteScreen parent;
    private final int paper,ink,muted,accent;
    private final long revision;
    private @Nullable History displayed,confirmation;
    private boolean started,waiting;
    private String issue="",shelved="";

    RomHistoryScreen(RomWriteScreen parent,boolean light) {
        super(Component.literal(tr("Historique ROM","ROM history")));
        this.parent=parent;
        revision=RomGuide.revision();
        paper=light?0xFFF9F4EB:Industrial.SURFACE;
        ink=light?0xFF152A3B:Industrial.TEXT;
        muted=light?0xFF405161:Industrial.DIM;
        accent=light?0xFF884009:Industrial.COPPER;
    }

    private boolean allowed() {
        return RomGuide.revision()==revision && RomGuide.access()!=null && Permissions.allowed(Permissions.Right.BULK);
    }

    private void button(int x,int y,int w,String text,Runnable action,boolean primary) {
        addRenderableWidget(new Industrial.Control(font,x,y,w,18,Objects.requireNonNull(text),() -> {
            if (!allowed()) { onClose(); return; }
            action.run();
        },primary?Industrial.Style.PRIMARY:Industrial.Style.PLAIN,false,ItemStack.EMPTY));
    }

    private void request(boolean previous) {
        waiting=true;
        confirmation=null;
        issue=shelved="";
        if (previous) RomJobs.historyPrevious(this::received);
        else RomJobs.inspectHistory(this::received);
    }

    private void received(String error) {
        if (minecraft.gui.screen()!=this || !allowed()) return;
        waiting=false;
        confirmation=null;
        displayed=RomJobs.history();
        issue=error;
        if (displayed==null && issue.isEmpty()) issue="storage";
        rebuildWidgets();
    }

    private void review(History selected) {
        if (waiting || selected.token()==0 || !selected.equals(RomJobs.history())) {
            received("changed");
            return;
        }
        confirmation=selected;
        rebuildWidgets();
    }

    private void confirm(History selected) {
        if (waiting || confirmation!=selected || !selected.equals(RomJobs.history())) {
            received("changed");
            return;
        }
        waiting=true;
        confirmation=null;
        rebuildWidgets();
        RomJobs.shelve(selected.token(),error -> {
            if (error.isEmpty()) shelved=selected.name();
            received(error);
        });
    }

    @Override protected void init() {
        if (!started) { started=true; request(false); }
        navigation();
        if (waiting) return;
        var pending=confirmation;
        if (pending!=null) {
            button(8,height-27,88,tr("Annuler","Cancel"),() -> { confirmation=null; rebuildWidgets(); },false);
            button(width-140,height-27,132,tr("Confirmer le rangement","Confirm shelving"),() -> confirm(pending),true);
            return;
        }
        button(8,height-27,88,tr("Actualiser","Refresh"),() -> { request(false); rebuildWidgets(); },false);
        var selected=displayed;
        if (selected==null || !issue.isEmpty()) return;
        if (selected.entries()>0) button(78,7,104,tr("Précédente","Previous"),() -> { request(true); rebuildWidgets(); },false);
        if (!selected.name().isEmpty()) {
            if (selected.token()!=0)
                button(width-87,7,79,tr("Ranger…","Shelve…"),() -> review(selected),false);
            button(width-140,height-27,132,tr("Ouvrir le suivi","Open status"),this::onClose,true);
        }
    }

    @Override public void tick() {
        if (!allowed()) { onClose(); return; }
        if (!waiting && issue.isEmpty() && !Objects.equals(displayed,RomJobs.history())) received("changed");
    }

    @Override public void onClose() {
        confirmation=null;
        minecraft.gui.setScreen(Workbench.labAccess()?parent:null);
    }

    @Override public void removed() { confirmation=null; super.removed(); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {}

    private String space(long bytes) {
        if (bytes<1024) return bytes+tr(" octets"," bytes");
        if (bytes<1048576) return (bytes/1024)+tr(" Kio"," KiB");
        long tenths=bytes*10/1048576;
        return tenths/10+tr(",",".")+tenths%10+tr(" Mio"," MiB");
    }

    private String state(String value) {
        return switch (value) {
            case "done" -> tr("Écriture terminée","Write complete");
            case "restored" -> tr("Déjà restaurée","Already restored");
            case "interrupted" -> tr("Interrompue","Interrupted");
            case "ambiguous" -> tr("À vérifier","Check status");
            default -> tr("Aucune sélection","No selection");
        };
    }

    private String advice(History h) {
        if (confirmation!=null)
            return tr("Cette sauvegarde quittera l’historique, mais restera sur le disque. "
                            +"Tu ne pourras plus la restaurer depuis le suivi. Aucun bloc ne changera.",
                    "This removes the backup from history but keeps the file on disk. "
                            +"You won't be able to restore it from ROM status. No blocks will change.");
        if (!shelved.isEmpty()) return tr("Sauvegarde rangée hors historique · ","Backup moved out of history · ")+shelved;
        if (h.entries()==0) return tr("Aucune sauvegarde disponible.","No backups available.");
        if (h.name().isEmpty())
            return tr("Choisis une sauvegarde avec Précédente. Clique sur Ouvrir le suivi pour la consulter sans modifier le monde.",
                    "Use Previous to select a backup. Click Open status to inspect it without changing your world.");
        if (h.token()==0)
            return tr("Sauvegarde protégée · ouvre le suivi pour vérifier les cases et les actions disponibles.",
                    "This backup is protected. Open ROM status to check the cells and available actions.");
        return tr("Précédente sélectionne une autre sauvegarde. Ouvrir le suivi montre les détails. Ranger la retire de la liste et garde le fichier.",
                "Previous selects another backup. Open status shows the details. Shelve removes the item from the list and keeps the file.");
    }

    private String error() {
        return switch(issue) {
            case "quota" -> tr("Historique plein. Clique sur Actualiser, puis sur Ranger pour une opération terminée.",
                    "History full. Click Refresh, then Shelve on a completed task.");
            case "changed" -> tr("La sélection a changé. Actualise la liste et vérifie le nom et la date.",
                    "Selection changed. Refresh the list and check the name and date.");
            case "empty" -> tr("Aucune sauvegarde disponible.","No backups available.");
            case "rights" -> RomGuide.error("rights");
            default -> tr("Impossible de lire l’historique. Vérifie le disque et les sauvegardes. Clique sur Actualiser.",
                    "Can’t read history. Check the drive and backups, then click Refresh.");
        };
    }

    private int paragraph(GuiGraphicsExtractor g,String value,int y,int color) {
        return instructions(g,value,12,y,width-24,(height-33-y)/11,11,color)+3;
    }

    @Override public void extractRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
        pointer(mx,my);
        Industrial.frame(g,0,0,width,height,paper,Industrial.EDGE,Industrial.INNER);
        Industrial.stripes(g,6,0,width-12,Industrial.EDGE);
        int y=paragraph(g,confirmation==null?tr("Historique ROM","ROM history")
                :tr("Ranger cette sauvegarde ?","Shelve this backup?"),35,accent);
        var h=displayed;
        if (waiting) paragraph(g,tr("Lecture en cours…","Loading…"),y,ink);
        else if (!issue.isEmpty()) paragraph(g,error(),y,ink);
        else if (h!=null) {
            y=paragraph(g,tr("Places libres · ","Free slots · ")+h.slotsLeft()
                    +tr("    Espace restant · ","    Space left · ")+space(h.bytesLeft()),y,ink);
            y=paragraph(g,tr("Dossiers temporaires · ","Temporary folders · ")+h.pending(),y,muted);
            g.fill(10,y,width-10,y+1,Industrial.EDGE);
            y+=8;
            if (!h.name().isEmpty()) {
                var operation=h.operation();
            String reference=operation==null ? "" : " · #"+operation.toString().substring(0,8);
                y=paragraph(g,h.name()+reference,y,accent);
                String date=h.timestamp()>0 ? DATE.format(Instant.ofEpochMilli(h.timestamp()))+" · " : "";
                y=paragraph(g,date+state(h.state()),y,ink);
            } else y=paragraph(g,state("empty"),y,ink);
            paragraph(g,advice(h),y+7,confirmation==null?muted:ink);
        }
        super.extractRenderState(g,mx,my,delta);
    }
}
