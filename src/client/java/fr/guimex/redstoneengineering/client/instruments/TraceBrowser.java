package fr.guimex.redstoneengineering.client.instruments;

import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import fr.guimex.redstoneengineering.instruments.TraceRecord;
import fr.guimex.redstoneengineering.workbench.Notebook;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.NonNull;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Relecture indépendante du monde et du curseur de l'oscilloscope en direct. */
final class TraceBrowser {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("re-traces.json");
    private TraceRecord recording;
    private int slot = 1, cursor, selected, zoom = 2;
    private boolean playing;
    private long next;
    private String confirm = "";

    private String key() { return "record." + slot; }

    void advance() {
        if (playing && recording != null && System.nanoTime() >= next) {
            cursor = Math.min(cursor + 1, recording.frames().size() - 1);
            next = System.nanoTime() + 250_000_000L;
            playing = cursor < recording.frames().size() - 1;
        }
    }

    private void show(Panel p, TraceRecord data) {
        recording = data;
        playing = false;
        confirm = "";
        cursor = data.frames().size() - 1;
        selected = 0;
        p.tab(2);
    }

    void controls(Panel p, CircuitSession session, long a, long b) {
        if (recording != null) {
            viewer(p);
            return;
        }
        p.heading(tr("Archives","Recordings"));
        if (!session.pins.isEmpty()) {
            p.primary(tr("Revoir la courbe en cours","Replay current graph"), () -> {
                var data = session.trace.snapshot();
                if (data.isEmpty()) { p.message(tr("Courbe vide. Attends les premières mesures.","Graph empty. Wait for readings.")); return; }
                show(p, new TraceRecord(Instant.now(),session.names,data,a,b));
            });
        }
        slots(p);
    }

    boolean open() { return recording != null; }

    private void slots(Panel p) {
        var book = new Notebook(FILE);
        p.button(tr("Emplacement ","Slot ") + slot + " / 4", () -> {
            slot = slot % 4 + 1;
            confirm = "";
            p.refresh();
        });
        String raw = book.get(key(), "");
        if (book.readOnly()) {
            p.text(tr("Archives en lecture seule. Vérifie leur fichier.","Saved graphs are read-only. Check the archive file."));
            return;
        }
        TraceRecord data;
        try {
            data = raw.isEmpty() ? null : TraceRecord.decode(raw);
        } catch (RuntimeException e) {
            p.text(tr("Tracé invalide · change d’emplacement","Invalid trace · switch slots"));
            return;
        }
        p.text(data == null ? tr("Vide","Empty") : data.saved()+" · "+String.join(" ",data.names()));
        if (recording != null) {
            p.button(confirm.equals("save") ? tr("Confirmer le remplacement","Confirm overwrite")
                    : tr("Enregistrer ici","Save here"), () -> {
                if (data != null && !confirm.equals("save")) {
                    confirm = "save";
                    p.refresh();
                } else store(p,book,recording.encode());
            });
        }
        if (data != null) {
            p.pair(tr("Ouvrir","Open"), () -> show(p,data),
                    confirm.equals("delete") ? tr("Confirmer","Confirm") : tr("Supprimer","Delete"), () -> {
                if (confirm.equals("delete")) store(p,book,"");
                else { confirm = "delete"; p.refresh(); }
            });
        }
        p.text(tr("Archive · noms, mesures, repères et date · sondes indépendantes de la relecture",
                "Saved names, readings, markers and date · replay without live probes"));
    }

    private void store(Panel p, Notebook book, String value) {
        boolean ok = book.put(key(),value);
        confirm = "";
        p.refresh();
        p.message(ok ? tr("Archive à jour","Recording updated") : tr("Courbe non enregistrée. Vérifie le fichier des archives.","Graph not saved. Check the archive file."));
    }

    private void viewer(Panel p) {
        p.pair(tr("Retour au bus","Back to bus"), () -> {
            recording = null;
            playing = false;
            confirm = "";
            p.tab(2);
        }, tr("Exporter","Export"), () -> {
            try { p.message(new Notebook(FILE).export(recording.markdown()).getFileName().toString()); }
            catch (IOException | RuntimeException e) { p.message(tr("Échec de l’export · vérifie le dossier","Export failed · check folder")); }
        });
        p.live(() -> {
            if (recording == null) return "";
            var f = recording.frames().get(cursor);
            return tr("Relecture · ","Replay · ") + (cursor+1) + "/" + recording.frames().size() + " · " + (f.reversed ? "LSB" : "MSB")
                    + (cursor>0 && f.skippedAfter(recording.frames().get(cursor-1))?tr(" · mesures manquantes avant ce point"," · missing readings before this point"):"")
                    + "\n" + SignalTrace.decode(f.bus(recording.names().size(), f.reversed));
        });
        p.custom(new Window(p.contentWidth()));
        p.pair(tr("Précédent","Previous"), () -> jump(cursor-1), tr("Suivant","Next"), () -> jump(cursor+1));
        p.pair(tr("Lire / pause","Play / pause"), () -> {
            if (cursor == recording.frames().size() - 1) cursor = 0;
            playing = !playing;
            next = System.nanoTime() + 250_000_000L;
        }, "Zoom ×" + zoom, () -> { zoom = zoom == 8 ? 1 : zoom*2; p.refresh(); });
        p.pair(tr("Allumage précédent","Previous rise"), () -> edge(p,-1),
                tr("Allumage suivant","Next rise"), () -> edge(p,1));
        p.pair(tr("Début","Start"), () -> jump(0), tr("Fin","End"), () -> jump(recording.frames().size()-1));
        p.pair("A · "+label(recording.markA()), () -> locate(p,recording.markA()),
                "B · "+label(recording.markB()), () -> locate(p,recording.markB()));
        recording.markerDuration().ifPresent(nanos -> p.text("Δ A–B · " + InstrumentTools.duration(nanos)));
        p.button(tr("Voie · ","Channel · ")+recording.names().get(selected), () -> {
            selected = (selected+1) % recording.names().size();
            p.refresh();
        });
        p.text(tr("4 mesures par seconde. Trait cuivré · position. Rouge · coupure.",
                "4 readings per second. Copper line · position. Red · gaps."));
        slots(p);
    }

    private String label(long tick) {
        int index = recording.locate(tick);
        return index < 0 ? "—" : "#" + (index + 1);
    }

    private void jump(int k) {
        cursor = Math.clamp(k,0,recording.frames().size()-1);
        playing = false;
    }

    private void locate(Panel p,long tick) {
        int i = recording.locate(tick);
        if (i < 0) p.message(tr("Repère absent · vérifie le tracé","Marker missing · check recording"));
        else jump(i);
    }

    private void edge(Panel p,int step) {
        var data = recording.frames();
        for (int i = cursor+step; i>0 && i<data.size(); i+=step) {
            if (data.get(i).rising(data.get(i-1),selected)) { jump(i); return; }
        }
        p.message(tr("Aucun autre allumage. Essaie dans l’autre sens.","No more rising edges. Try the other direction."));
    }

    private final class Window extends AbstractWidget {
        Window(int width) { super(0,0,width,42,Component.literal("0–15")); }
        @Override protected void extractWidgetRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
            if (recording == null) return;
            int x = getX(), y = getY();
            var data = recording.frames();
            int span = (getWidth()-8)/zoom, first = recording.window(cursor,span);
            g.fill(x,y,x+getWidth(),y+42,0xFF141719);
            int now = data.get(cursor).level(selected);
            String label = recording.names().get(selected) + "  " + (now < 0 ? "?" : now+"/15")
                    + (playing ? "  ▶" : "  II");
            g.text(Minecraft.getInstance().font,label,x+4,y+3,Industrial.TEXT,false);
            int mark = x+4+(cursor-first)*zoom;
            g.fill(mark,y+13,mark+1,y+41,Industrial.COPPER);
            for (int k = first; k < Math.min(first+span,data.size()); k++) {
                int left = x+4+(k-first)*zoom;
                var frame = data.get(k);
                int v = frame.level(selected);
                if (k>0 && frame.skippedAfter(data.get(k-1)))
                    g.fill(left,y+14,left+1,y+40,0xFFFF705D);
                if (v < 0) { g.fill(left,y+14,left+zoom,y+40,0xAA962D32); continue; }
                int top = y+38-v*23/15;
                if (k>first && frame.follows(data.get(k-1),selected)) {
                    int prev = y+38-data.get(k-1).level(selected)*23/15;
                    g.fill(left,Math.min(top,prev),left+1,Math.max(top,prev)+1,0xFF64E2CB);
                }
                g.fill(left,top,left+zoom,top+1,0xFF64E2CB);
            }
        }
        @Override protected void updateWidgetNarration(@NonNull NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }
}
