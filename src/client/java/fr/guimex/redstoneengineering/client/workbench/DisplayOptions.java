package fr.guimex.redstoneengineering.client.workbench;

import fr.guimex.redstoneengineering.client.builder.Wrench;
import fr.guimex.redstoneengineering.client.ui.Industrial;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Métadonnées des commandes communes, utilisées depuis Réglages et la recherche rapide. */
enum DisplayOptions {
    SYMBOLS("symbols", false, () -> Industrial.symbols, b -> Industrial.symbols = b,
            "Distinguer les états par + et −", "Show switch states with + and −",
            "Le + indique un réglage actif et le − un réglage coupé. Utile en cas de daltonisme.", "A plus means on. A minus means off. Use these marks if colors are hard to tell apart."),
    BAR("shortcutsBar", false, () -> Industrial.shortcutsBar, b -> Industrial.shortcutsBar = b,
            "Barre rapide", "Shortcut bar",
            "Ajoute jusqu’à quatre favoris. La barre change de côté si elle manque de place.", "Add up to four favorites. The bar moves to another edge if it needs more room."),
    SIDE("sidebar", false, () -> Industrial.sidebar, b -> Industrial.sidebar = b,
            "Disposition latérale", "Vertical layout",
            "Affiche la barre rapide en colonne si la place le permet.", "Show shortcuts in a column when space allows."),
    MOTION("motion", true, () -> Industrial.motion, b -> Industrial.motion = b,
            "Animations", "Animations",
            "Les panneaux glissent à l’ouverture. Même sans mouvement, tu vois pourquoi une action est refusée.", "Panels slide into view. Refusals remain visible without motion."),
    SOUND("sound", true, () -> Industrial.sound, b -> Industrial.sound = b,
            "Sons des boutons", "Button sounds",
            "Ajoute un son au clic sur les boutons de l’atelier.", "Play a click when you press a workbench button."),
    BLUR("blur", false, () -> Industrial.blur, b -> Industrial.blur = b,
            "Flou en arrière-plan", "Background blur",
            "Le flou peut ralentir le jeu. Règle son intensité dans Minecraft.", "Blur can slow down the game. Adjust its strength in Minecraft."),
    HUD("wrench.hud", true, () -> Wrench.hud, b -> Wrench.hud = b,
            "Multiclé · affichage", "Wrench · HUD",
            "Affiche le mode et le composant choisis quand tu tiens la Multiclé.", "Show the selected mode and component while you hold the wrench."),
    COMPACT("wrench.compact", false, () -> Wrench.compact, b -> Wrench.compact = b,
            "Multiclé · bandeau compact", "Wrench · compact HUD",
            "Garde le bandeau de la Multiclé en version courte.", "Always use the short version of the wrench display."),
    GHOST("wrench.ghost", true, () -> Wrench.ghost, b -> Wrench.ghost = b,
            "Multiclé · aperçu", "Wrench · preview",
            "Montre où le composant sera posé. Désactive l’aperçu si le jeu ralentit.", "Preview where the component will go. Turn this off if the game slows down.");

    private final String key, fr, en, descriptionFr, descriptionEn;
    private final boolean initial;
    private final BooleanSupplier read;
    private final Consumer<Boolean> apply;

    DisplayOptions(String key, boolean initial, BooleanSupplier read, Consumer<Boolean> apply,
                   String fr, String en, String descriptionFr, String descriptionEn) {
        this.key = key;
        this.initial = initial;
        this.read = read;
        this.apply = apply;
        this.fr = fr;
        this.en = en;
        this.descriptionFr = descriptionFr;
        this.descriptionEn = descriptionEn;
    }

    static void initialize() {
        for (var entry : values()) {
            String name = Workbench.book.get(entry.key, "");
            entry.apply.accept(name.equals("on") || !name.equals("off") && entry.initial);
        }
    }

    private void save(Panel p, boolean on) {
        if (Workbench.save(p, key, on ? "on" : "off")) {
            apply.accept(on);
            p.refresh();
        }
    }

    private void showEntry(Panel p, boolean details) {
        String name = tr(fr, en);
        p.toggle(name, read.getAsBoolean(), () -> save(p, !read.getAsBoolean()));
        if (details || this == GHOST || this == BLUR) p.text(tr(descriptionFr, descriptionEn));
        if (details) {
            String shortName = switch (this) {
                case SYMBOLS -> tr("Symboles","Symbols");
                case BLUR -> tr("Flou","Blur");
                case HUD -> tr("Multiclé","Wrench");
                case COMPACT -> tr("Réduit","Compact");
                case GHOST -> tr("Aperçu","Preview");
                case SOUND -> tr("Sons","Sounds");
                case SIDE -> tr("Latérale","Side");
                case BAR -> tr("Barre","Bar");
                case MOTION -> tr("Animation","Motion");
            };
            p.button(tr("Rétablir ", "Reset ") + shortName + (initial ? tr(" · oui", " · on") : tr(" · non", " · off")),
                    () -> save(p, initial));
        }
    }

    static void show(Panel p) {
        SYMBOLS.showEntry(p,p.details);
        MOTION.showEntry(p,p.details);
        SOUND.showEntry(p,p.details);
        BAR.showEntry(p,p.details);
        if (Industrial.shortcutsBar) SIDE.showEntry(p,p.details);
        p.toggle(tr("Options avancées et aide", "Advanced options and help"), p.details, () -> {
            p.details = !p.details;
            p.refresh();
        });
        if (p.details) {
            BLUR.showEntry(p,true);
            p.heading(tr("Multiclé Redstone", "Redstone Wrench"));
            HUD.showEntry(p,true);
            COMPACT.showEntry(p,true);
            GHOST.showEntry(p,true);
        }
    }

    static int search(Panel p, String term) {
        int matches = 0;
        String needle = ToolSearch.normalize(term);
        for (var entry : values()) {
            String words = entry.key + " " + entry.fr + " " + entry.en + " " + entry.descriptionFr + " " + entry.descriptionEn;
            if (ToolSearch.matches(words,needle)) {
                if (matches++ == 0) p.heading(tr("Réglages", "Settings"));
                entry.showEntry(p,true);
            }
        }
        return matches;
    }
}
