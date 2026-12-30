package fr.guimex.redstoneengineering.client.workbench;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.NonNull;
import java.util.Set;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Brouillon local à l'écran. Ne réattribue aucune touche avant confirmation. */
final class ShortcutSettings {
    private static final String PREFIX = "key.redstoneengineering.";
    private ShortcutProfile draft;
    private String listening, transfer = "";
    private int slot = 1;
    private boolean exchange, replace;

    static String label(String id) { return Component.translatable(PREFIX + id).getString(); }

    private static Map<String,KeyMapping> own() {
        var result = new LinkedHashMap<String,KeyMapping>();
        for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
            if (mapping == null || !mapping.getName().startsWith(PREFIX)) continue;
            String id = mapping.getName().substring(PREFIX.length());
            if (ShortcutProfile.IDS.contains(id)) result.put(id, mapping);
        }
        return result;
    }

    static boolean searchKeys(Panel panel, String term) {
        if (term.isEmpty()) return false;
        boolean found = false;
        for (var entry : own().entrySet()) {
            var key = entry.getValue();
            if (key.isUnbound()) continue;
            String name = key.getTranslatedKeyMessage().getString();
            if (!ToolSearch.normalize(name).equals(term)) continue;
            found = true;
            var page = switch (entry.getKey()) {
                case "menu", "autodust_toggle", "autodust_hold" -> Workbench.Page.DUST;
                case "scope", "freeze", "zoom" -> Workbench.Page.SCOPE;
                case "action", "tool_settings" -> Workbench.Page.QUICK;
                case "overlay" -> Workbench.Page.HUD;
                default -> Workbench.Page.SETTINGS;
            };
            panel.primary(name + " · " + page.title(), () -> Workbench.open(page));
            panel.text(label(entry.getKey()));
        }
        return found;
    }

    private static Set<String> occupied(boolean includeOwn) {
        var result = new HashSet<String>();
        for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
            if (mapping == null || mapping.isUnbound()) continue;
            if (includeOwn || !ownKey(mapping)) result.add(mapping.saveString());
        }
        return result;
    }

    private static boolean ownKey(KeyMapping mapping) {
        String name = mapping.getName();
        return name.startsWith(PREFIX) && ShortcutProfile.IDS.contains(name.substring(PREFIX.length()));
    }

    private static ShortcutProfile current(boolean defaults) {
        var result = new LinkedHashMap<String,String>();
        own().forEach((id, binding) -> result.put(id, defaults ? binding.getDefaultKey().getName() : binding.saveString()));
        return new ShortcutProfile(result);
    }

    private static InputConstants.@NonNull Key key(String name) {
        var value = InputConstants.getKey(Objects.requireNonNull(name));
        if (!value.getName().equals(name) || value.getValue() > 511 || value.getValue() < -1)
            throw new IllegalArgumentException(name);
        return value;
    }

    static String suggestion() {
        String id = ShortcutProfile.suggest(occupied(true));
        return id.equals(ShortcutProfile.NONE) ? "" : tr(" · Essaie ", " · Try ") + display(id);
    }

    private static String display(String name) {
        return name.equals(ShortcutProfile.NONE) ? "—" : key(name).getDisplayName().getString();
    }

    boolean capturing() { return listening != null; }
    void stopListening() { listening = null; }

    boolean capture(Panel p, KeyEvent event) {
        if (listening == null) return false;
        String id = listening;
        stopListening();
        if (event.input() == InputConstants.KEY_ESCAPE) {
            p.message(tr("Saisie annulée","Capture cancelled"));
            p.refresh();
            return true;
        }
        try {
            String name = event.input() == InputConstants.KEY_DELETE
                    ? ShortcutProfile.NONE : InputConstants.getKey(event).getName();
            key(name);
            draft = (draft == null ? current(false) : draft).replace(id,name);
            p.top();
            p.message(tr("Brouillon · vérifie puis applique","Draft · review before applying"));
        } catch (RuntimeException error) { invalid(p); }
        return true;
    }

    private static void invalid(Panel p) {
        p.message(tr("Profil de touches illisible. Tes raccourcis sont conservés.", "Can’t read this key profile. Your shortcuts are unchanged."));
    }

    private void load(Panel p, String data) {
        try {
            var next = ShortcutProfile.parse(data);
            next.values().values().forEach(ShortcutSettings::key);
            draft = next;
            exchange = false;
            p.top();
            p.message(tr("Aperçu chargé","Preview loaded"));
        } catch (RuntimeException error) { invalid(p); }
    }

    private void apply(Panel p, ShortcutProfile base, ShortcutProfile checked) {
        try {
            if (draft != checked || !current(false).equals(base) || !checked.conflicts(occupied(false)).isEmpty()) {
                p.message(tr("Conflit ou aperçu expiré. Vérifie les touches.","Conflict or expired preview. Check your key bindings."));
                p.refresh();
                return;
            }
            var mappings = own();
            var updates = new LinkedHashMap<KeyMapping,InputConstants.Key>();
            for (String id : ShortcutProfile.IDS) updates.put(mappings.get(id), key(checked.values().get(id)));
            try {
                updates.forEach((binding, value) -> {
                    binding.setDown(false);
                    while (binding.consumeClick()) { /* aucun geste différé */ }
                    binding.setKey(Objects.requireNonNull(value));
                });
                KeyMapping.resetMapping();
                Minecraft.getInstance().options.save();
            } catch (RuntimeException ex) {
                mappings.forEach((id,b) -> b.setKey(key(base.values().get(id))));
                KeyMapping.resetMapping();
                throw ex;
            }
            draft = null;
            p.message(tr("Touches appliquées","Bindings applied"));
            p.top();
        } catch (RuntimeException error) { invalid(p); }
    }

    void show(Panel p) {
        ShortcutProfile base;
        try { base = current(false); }
        catch (RuntimeException ex) {
            p.text(tr("Vérifie les dix commandes dans Options → Contrôles.","Check the ten bindings in Options → Controls."));
            return;
        }
        var preview = draft == null ? base : draft;
        var reserved = occupied(false);
        var conflicts = preview.conflicts(reserved);
        if (listening != null) {
            p.heading(label(listening));
            p.text(tr("Appuie sur la touche voulue. Suppr retire le raccourci. Échap annule.",
                    "Press the new key. Delete clears the shortcut. Esc cancels."));
            p.button(tr("Annuler la saisie", "Cancel capture"), () -> { stopListening(); p.top(); });
            return;
        }
        if (!conflicts.isEmpty()) {
            String id = conflicts.getFirst();
            p.heading(tr("Conflit · ", "Conflict · ") + label(id) + " · " + display(preview.values().get(id)));
            reserved.addAll(preview.values().values());
            String free = ShortcutProfile.suggest(reserved);
            if (!free.equals(ShortcutProfile.NONE)) {
                p.button(tr("Proposer ", "Suggest ") + display(free), () -> { draft = preview.replace(id,free); p.top(); });
            }
        }
        if (draft != null) {
            var lines = new ArrayList<String>();
            for (String id : ShortcutProfile.IDS) {
                if (!base.values().get(id).equals(preview.values().get(id)))
                    lines.add(label(id)+"   "+display(base.values().get(id))+" → "+display(preview.values().get(id)));
            }
            p.text(lines.isEmpty() ? tr("Profil identique", "Unchanged profile") : String.join("\n",lines));
            if (!lines.isEmpty() && conflicts.isEmpty())
                p.primary(tr("Appliquer les touches","Apply bindings"), () -> apply(p,base,preview));
            p.button(tr("Annuler l’aperçu","Cancel preview"), () -> { draft = null; p.top(); });
        }
        p.toggle(tr("Profils et échange","Profiles and sharing"),exchange,()->{exchange=!exchange;replace=false;p.refresh();});
        if (exchange) {
            p.text(tr("Les copies contiennent uniquement les dix raccourcis du mod.", "Copies only include the ten mod shortcuts."));
            p.field(tr("Raccourcis · Ctrl + C pour copier, Ctrl + V pour coller","Keys · Ctrl + C to copy, Ctrl + V to paste"), transfer, ShortcutProfile.LIMIT + 1, value -> transfer=value);
            p.pair(tr("Exporter","Export"), () -> { transfer = preview.encode(); p.refresh(); },
                    tr("Importer","Import"), () -> load(p,transfer));
            p.button(tr("Emplacement ", "Slot ") + slot + " / 4", () -> {replace=false; slot = slot % 4 + 1; p.refresh();});
            String name = "keys." + slot;
            boolean used = !Workbench.book.get(name,"").isEmpty();
            if (used) {
                String original = Workbench.book.get(name,"");
                p.button(tr("Lire le profil", "Read profile"), () -> load(p,original));
                if (!replace) p.button(tr("Remplacer…","Replace…"), () -> { replace=true; p.refresh(); });
                else {
                    p.text(tr("Remplacer la copie de cet emplacement ?", "Overwrite this slot?"));
                    p.pair(tr("Remplacer","Replace"), () -> {
                        if (original.equals(Workbench.book.get(name,""))) Workbench.save(p,name,preview.encode());
                        replace=false;
                        p.refresh();
                    }, tr("Annuler","Cancel"), () -> { replace=false; p.refresh(); });
                }
            } else p.button(tr("Enregistrer ici", "Save here"), () -> {
                if (Workbench.book.get(name,"").isEmpty() && Workbench.save(p,name,preview.encode())) p.refresh();
            });
            return;
        }
        p.text(tr("Clique sur une commande pour la changer. Seuls les conflits déclarés sont détectables.",
                "Select a key binding to change it. Only conflicts with registered shortcuts are shown."));
        for (String id : ShortcutProfile.IDS) {
            String name = switch (id) {
                case "scope" -> tr("Sonde · Maj pour retirer", "Probe · Shift to remove");
                case "action" -> tr("Outil · Maj pour 2e geste", "Tool · Shift for other action");
                case "overlay" -> tr("Voir ou cacher les mesures", "Show or hide readings");
                case "freeze" -> tr("Pause des courbes", "Pause or resume graphs");
                case "zoom" -> tr("Zoom de la courbe", "Graph zoom");
                case "menu" -> tr("Régler AutoDust", "AutoDust settings");
                case "autodust_toggle" -> tr("AutoDust · marche/arrêt", "Start or stop AutoDust");
                case "autodust_hold" -> tr("AutoDust · maintenir", "Hold for AutoDust");
                default -> label(id);
            };
            p.button(display(preview.values().get(id)) + " · " + name, () -> { listening = id; p.top(); });
        }
        p.button(tr("Voir les touches par défaut","Preview default keys"), () -> { draft = current(true); p.top(); });
    }
}
