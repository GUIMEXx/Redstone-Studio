package fr.guimex.redstoneengineering.client.workbench;

import java.util.Objects;
import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.builder.BuilderTools;
import fr.guimex.redstoneengineering.client.builder.Wrench;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.instruments.RemoteMeasurements;
import fr.guimex.redstoneengineering.client.lab.AssemblerScreen;
import fr.guimex.redstoneengineering.client.lab.LabTools;
import fr.guimex.redstoneengineering.client.lab.RomAssistant;
import fr.guimex.redstoneengineering.client.lab.RomGuide;
import fr.guimex.redstoneengineering.client.lab.RomScreen;
import fr.guimex.redstoneengineering.client.overlay.Overlay;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.workbench.Notebook;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.NonNull;

import java.util.List;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Point d'entrée du poste local. Les raccourcis affichés suivent les touches attribuées. */
public final class Workbench {
    enum Page {
        HOME("Atelier", "Workbench"), HELP("Guide rapide", "Quick guide"),
        DUST("AutoDust", "AutoDust"), BUILD("Construction", "Builder"), ROUTE("Routage et bus", "Routing and buses"),
        INSPECT("Inspecteur", "Inspector"), SCOPE("Instruments", "Instruments"), DIAG("Diagnostic", "Diagnostics"),
        STUDY("Académie", "Academy"), LAB("Labo · Virtuel", "Lab · Virtual"),
        SIM("Circuit · Virtuel", "Circuit · Virtual"), CPU("CPU · Virtuel", "CPU · Virtual"),
        PROJECT("Projets", "Projects"), SETTINGS("Réglages", "Settings"),
        HUD("Modifier le HUD", "Edit HUD"), QUICK("Outil actif", "Active tool");

        private final String fr, en;
        Page(String fr, String en) { this.fr = fr; this.en = en; }
        @NonNull String title() { return tr(fr, en); }
        boolean matches(String term) {
            String aliases = switch (this) {
                case HELP -> "aide guide retour back debuter débutant apprendre tutoriel help start";
                case DUST -> "poudre redstone automatique pose auto fil poussière dust wire";
                case BUILD -> "bloc construire poser poudre retirer remplacer tourner copie copier effacer sauvegarder copy erase save sauvegarde restaurer annuler diodes laine béton couleur backup restore build";
                case ROUTE -> "relier ligne trajet connecter câbler router fils route";
                case INSPECT -> "observer composant viser entrée sortie puissance valeur lire bloc inspect";
                case DIAG -> "panne erreur vérifier problème délai retard conflit diagnostic mesurer décalage delay 3d débogueur cpu debugger horloge registre";
                case PROJECT -> "carnet sauvegarde notes tâches dépendances repères version exporter project";
                case STUDY -> "cours apprendre leçon construire guidé exercice quiz école débutant formation lessons";
                case LAB -> "laboratoire laboratory simulation table vérité logique scénario test XOR OU ET";
                case CPU -> "simulation programme processeur ordinateur addition calcul registre mémoire ram rom assembleur assembler asm computer processor";
                case HUD -> "affichage écran carte déplacer position taille masquer widgets overlay";
                case SIM -> "simulation simulateur circuit schéma demi additionneur portes logiques logic gates";
                case SETTINGS -> "options clavier keyboard raccourcis touches shortcuts keys theme thème contraste contrast langue language daltonisme menu droits rights extensions";
                case SCOPE -> "oscilloscope sonde probe voltmètre multimètre signal courbe horloge fréquence période chronogramme temps vitesse speed zoom pause mesurer clock meter";
                default -> "";
            };
            return ToolSearch.matches(fr + " " + en + " " + name() + " " + aliases,term);
        }
    }

    static final Notebook book = new Notebook(FabricLoader.getInstance().getConfigDir().resolve("re-notes.json"));
    private static java.util.function.Consumer<Panel> autoDust;
    private static KeyMapping scope, action, settings, visibility, menu, freeze, zoom, wrenchMenu;
    private static int selected;
    private static int group;
    static int workspace() { return group; }

    static void remember(Page page, int tab) {
        if (page == Page.HOME || page == Page.HELP || !TOOLS.contains(page)) return;
        last = page;
        lastTab = tab;
        String value = page.name() + "." + tab;
        if (!book.get("recent","").equals(value)) book.put("recent",value);
    }
    private static final String[] IDS = {"scope", "meter", "inspect", "bus", "selection", "repeater", "comparator"};

    private static String tool(int i) {
        return switch (i) {
            case 0 -> tr("Oscilloscope", "Scope");
            case 1 -> tr("Voltmètre", "Meter");
            case 2 -> Page.INSPECT.title();
            case 3 -> tr("Lecteur de bus", "Bus reader");
            case 4 -> tr("Sélection A/B", "Selection A/B");
            case 5 -> tr("Répéteur", "Repeater");
            default -> tr("Comparateur", "Comparator");
        };
    }

    private static KeyMapping bind(KeyMapping.@NonNull Category category, String label, int key) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.redstoneengineering." + label, key, category), KeyMappingContext.IN_GAME);
    }

    private static final java.util.Set<KeyMapping> heldKeys = new java.util.HashSet<>();

    private static boolean pressed(KeyMapping key) {
        boolean pressed = key.consumeClick();
        while (key.consumeClick()) { /* un geste par tick */ }
        boolean repeat = heldKeys.contains(key);
        if (!key.isDown()) heldKeys.remove(key);
        else if (pressed) heldKeys.add(key);
        return pressed && !repeat;
    }

    private static boolean permitted(Minecraft mc, KeyMapping key) {
        for (var other : mc.options.keyMappings) {
            if (other != null && other != key && key.same(other)) {
                mc.gui.hud.setOverlayMessage(Component.literal(tr("Conflit de touches · ", "Key conflict · ") + keyName(key) + ShortcutSettings.suggestion()), true);
                return false;
            }
        }
        return true;
    }

    private static String keyName(KeyMapping key) { return key.getTranslatedKeyMessage().getString(); }

    public static boolean hidden() {
        // U masque les panneaux de mesure. Seul F1 masque aussi les repères en jeu.
        return Minecraft.getInstance().gui.hud.isHidden();
    }

    private static void useTool(Minecraft client) {
        if (selected < 4) Overlay.action(IDS[selected], client.hasShiftDown());
        else BuilderTools.action(IDS[selected], client.hasShiftDown());
    }

    public static void wrenchSettings(boolean route, int tab) {
        open(route ? Page.ROUTE : Page.BUILD, tab);
    }

    public static String wrenchKey() { return keyName(wrenchMenu); }

    public static void wrenchPalette() {
        if (Wrench.equipped(Minecraft.getInstance()))
            Wrench.openPalette(()->open(Page.INSPECT),()->open(Page.SCOPE),()->open(Page.DIAG));
    }

    public static void wrenchPreview(boolean route, int bits) {
        wrenchSettings(route, 0);
        if (Minecraft.getInstance().gui.screen() instanceof Panel panel)
            BuilderTools.wrenchPreview(panel, route, bits);
    }

    private static void configure() {
        if (Wrench.equipped(Minecraft.getInstance())) {
            Wrench.configure();
            return;
        }
        switch (selected) {
            case 0 -> open(Page.SCOPE);
            case 1, 3 -> open(Page.SCOPE, selected == 3 ? 2 : 1);
            case 2 -> open(Page.INSPECT);
            default -> open(Page.BUILD, selected == 4 ? 0 : 1);
        }
    }

    static String footer(Page page) {
        if (page == Page.HOME && Wrench.equipped(Minecraft.getInstance()))
            return tr("Maj + molette · Mode   ", "Shift + scroll · Mode   ") + keyName(settings) + tr(" · Régler"," · Setup");
        if (page == Page.HOME && selected == 0)
            return keyName(scope) + tr(" · Sonde   ", " · Probe   ") + keyName(settings) + tr(" · Régler"," · Setup");
        if (page == Page.HOME || page == Page.QUICK)
            return keyName(action) + " " + tool(selected) + "   " + keyName(settings) + tr(" Régler", " Setup");
        if (page == Page.CPU || page == Page.SIM || page == Page.LAB)
            return tr("Simulation · hors du monde", "Simulation · virtual");
        if (page == Page.INSPECT || page == Page.SCOPE || page == Page.HUD)
            return keyName(scope) + tr(" · Sonde   Maj + ", " · Probe   Shift + ") + keyName(scope) + tr(" · Retirer", " · Remove");
        return tr("Molette · Défilement", "Wheel · Scroll");
    }
    private static String search = "";
    private static Page last;
    private static int lastTab;
    private static int held;
    private static final List<Page> TOOLS = List.of(Page.DUST, Page.BUILD, Page.ROUTE, Page.PROJECT,
            Page.INSPECT, Page.SCOPE, Page.DIAG, Page.LAB, Page.STUDY, Page.SIM, Page.CPU, Page.SETTINGS, Page.HUD, Page.QUICK);

    private Workbench() {}

    public static void register(KeyMapping.@NonNull Category category, java.util.function.Consumer<Panel> request) {
        autoDust = request;
        menu = bind(category, "workbench", InputConstants.KEY_F7);
        scope = bind(category, "scope", InputConstants.KEY_J);
        action = bind(category, "action", InputConstants.KEY_R);
        settings = bind(category, "tool_settings", InputConstants.KEY_K);
        wrenchMenu = bind(category, "wrench_palette", InputConstants.KEY_M);
        visibility = bind(category, "overlay", InputConstants.KEY_U);
        freeze = bind(category, "freeze", InputConstants.UNKNOWN.getValue());
        zoom = bind(category, "zoom", InputConstants.UNKNOWN.getValue());
        selected = Math.max(0, List.of(IDS).indexOf(book.get("tool", "scope")));
        DisplayOptions.initialize();
        BuilderTools.register();
        Wrench.register();
        FieldGuide.register();
        Guidance.register();
        InstrumentTools.register();
        Overlay.register();
        Overlay.line("build", BuilderTools::status);
        Overlay.line("academy", () -> Permissions.allowed(Right.STUDY) ? Academy.status() : "");
        Overlay.line("cpu", () -> Permissions.allowed(Right.LAB) ? LabTools.status() : "");
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((mc, _) -> { reset(); LocalPolicy.enter(mc); });
        ClientPlayConnectionEvents.DISCONNECT.register((_, _) -> { reset(); LocalPolicy.leave(); });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean main = pressed(menu), direct = pressed(scope), use = pressed(action), config = pressed(settings);
            boolean hide = pressed(visibility), hold = pressed(freeze), magnify = pressed(zoom);
            boolean choose = pressed(wrenchMenu);
            var currentPlayer=client.player;
            if (!client.isWindowActive() || client.gui.screen() != null || client.gui.overlay() != null
                    || client.level == null || currentPlayer == null || !currentPlayer.isAlive()) {
                held = 0;
                return;
            }
            if (choose && Wrench.equipped(client) && permitted(client,wrenchMenu)) wrenchPalette();
            else if (direct && permitted(client, scope)) Overlay.action("scope", client.hasShiftDown());
            else if (use && permitted(client, action)) useTool(client);
            else if (config && permitted(client, settings)) configure();
            else if (hide && permitted(client, visibility)) Overlay.toggle();
            else if (hold && permitted(client, freeze)) Overlay.action("freeze", false);
            else if (magnify && permitted(client, zoom)) Overlay.action("zoom", false);
            if (client.gui.screen() != null || !main && held == 0) return;
            if (menu.isDown() && ++held < 7) return;
            boolean wheel = held >= 7;
            held = 0;
            if (!permitted(client, menu)) return;
            if (wheel) client.gui.setScreen(new QuickMenu());
            else if (!fr.guimex.redstoneengineering.client.lab.RomOverlay.back()
                    && !fr.guimex.redstoneengineering.client.lab.RomJobs.returnFromWalk()
                    && !Navigation.resume(client)) homeScreen();
        });
    }

    static boolean menuMatches(InputConstants.Key key) {
        return menu != null && !menu.isUnbound() && menu.matches(Objects.requireNonNull(key));
    }

    static void homeScreen() {
        search = "";
        group = 0;
        open(Page.HOME);
    }

    private static void reset() {
        Navigation.reset();
        search = "";
        group = 0;
        held = 0;
        heldKeys.clear();
        Permissions.reset();
        Projects.reset();
        LabTools.resetMeasurements();
        last = null;
        String[] parts = book.get("recent","").split("\\.");
        if (parts.length == 2 && parts[1].matches("[0-4]")) {
            for (Page page : TOOLS) if (page != Page.DUST && page.name().equals(parts[0])) {
                last = page;
                lastTab = Integer.parseInt(parts[1]);
            }
        }
        Extensions.reset();
    }

    static boolean laboratory(Page page) {
        return page == Page.LAB || page == Page.SIM || page == Page.CPU;
    }

    public static boolean online() { return LocalPolicy.online(); }
    public static boolean serverAllows(Right right) { return LocalPolicy.serverAllows(right); }
    public static boolean hintsAllowed() { return LocalPolicy.hintsAllowed(); }

    public static boolean labAccess() {
        if (online()) return false;
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        var player = client.player;
        return server != null && !server.isPublished() && player != null && player.isCreative()
                && fr.guimex.redstoneengineering.builder.BuilderServer.grantsLab(
                        server, player.getUUID(), player.level().dimension());
    }

    public static void openCircuit() { if (labAccess()) open(Page.SIM); }

    static void open(Page page) { open(page, page == Page.HOME ? group : 0); }

    private static void open(Page page, int tab) {
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() instanceof QuickMenu) {
            Navigation.reset();
            search = "";
            group = 0;
            if (page==Page.HOME) tab=0;
        }
        if (page == Page.DUST) {
            Panel parent = client.gui.screen() instanceof Panel current ? current : null;
            client.gui.setScreen(null);
            autoDust.accept(parent);
        } else {
            if (page != Page.HOME && page != Page.HELP) {
                last = page;
                lastTab = tab;
            }
            client.gui.setScreen(new Panel(page, tab));
        }
    }

    static List<Page> shortcuts() {
        var result = new java.util.LinkedHashSet<Page>();
        for (var tool : TOOLS) if (pinned(tool)) result.add(tool);
        result.addAll(List.of(Page.BUILD, Page.SCOPE, Page.STUDY, Page.PROJECT));
        return result.stream().limit(4).toList();
    }

    static boolean pinned(Page page) { return book.list("pins").contains(page.name()); }

    static boolean save(Panel p, String key, String value) {
        boolean ok = book.put(key, value);
        p.message(ok ? tr("Enregistré", "Saved") : tr("Carnet non enregistré. Vérifie le fichier du carnet.", "Notebook not saved. Check the notebook file."));
        return ok;
    }

    static void pin(Panel p, Page page) {
        var pins = book.list("pins");
        if (!pins.remove(page.name())) pins.add(page.name());
        save(p, "pins", String.join("\n", pins));
    }

    /** Un résultat de recherche ouvre la commande sans lancer son action. */
    private static boolean command(Panel p, String term) {
        switch (term.matches("cpu [0-9]+") ? "ldi" : term) {
            case "livre","guide","manuel","book","manual","handbook" -> {
                p.primary(tr("Guide de Redstone Studio","Redstone Studio Guide"),()->FieldGuide.open(p,0));
                return true;
            }
            case "rom physique", "physical rom", "bits par mot", "bits per word",
                    "poids guides", "guided weights", "mode rom", "rom mode" -> {
                boolean assistant = term.contains("guid") || term.contains("mode");
                if (!labAccess() || !Permissions.allowed(Right.MEASURE)) {
                    p.text(tr("Créatif solo privé · active Labo et Mesures simples.",
                            "Private creative world · enable Lab and Simple measurements."));
                    p.primary(tr("Réglages · Droits","Settings · Rights"), () -> open(Page.SETTINGS, 0));
                } else {
                    p.primary(assistant ? tr("Assistant ROM","ROM assistant") : tr("ROM physique","Physical ROM"), () -> {
                        if (!labAccess() || !Permissions.allowed(Right.MEASURE)) return;
                        RomGuide.begin();
                        // Vers Code doit retrouver un éditeur, même après un accès direct par F7.
                        var model = new RomScreen(new AssemblerScreen(p));
                        if (assistant) RomAssistant.open(model);
                        else Minecraft.getInstance().gui.setScreen(model);
                    });
                    if (term.contains("mode")) p.text(tr("Multiclé en main, Maj + molette jusqu’à ROM, puis ",
                            "Hold the wrench, Shift + scroll to ROM, then ")+keyName(settings));
                }
            }
            case "figer le trace", "hold display" ->
                p.primary(tr("Instruments · Oscillo","Instruments · Scope"), () -> open(Page.SCOPE, 0));
            case "controle du temps", "time control" -> {
                p.primary(tr("Instruments · Temps","Instruments · Time"), () -> open(Page.SCOPE, 3));
                p.button(tr("Réglages · Droits","Settings · Rights"), () -> open(Page.SETTINGS, 0));
            }
            case "edition de zone", "area editing" ->
                p.primary(tr("Réglages · Droits","Settings · Rights"), () -> open(Page.SETTINGS, 0));
            case "pack enseignant", "teacher pack" ->
                p.primary(tr("Académie · Packs","Academy · Packs"), () -> {
                    Academy.leaveLesson();
                    open(Page.STUDY, 2);
                });
            case "sauvegarde de session", "session backup" ->
                p.primary(tr("Construction · Zone","Builder · Area"), () -> open(Page.BUILD, 0));
            case "ldi", "ldi 12", "ldi 16" -> {
                if (labAccess()) p.primary(tr("Assembleur","Assembler"), () -> {
                    if (labAccess()) Minecraft.getInstance().gui.setScreen(
                            new AssemblerScreen(p));
                });
                else p.primary(tr("Réglages · Droits","Settings · Rights"), () -> open(Page.SETTINGS, 0));
                p.text(tr("Exemples → LDI 12 ou LDI 16. Enregistre ton brouillon avant de le remplacer.",
                        "Examples → LDI 12 or LDI 16. Save your draft before replacing it."));
            }
            case "banc de test", "test bench" ->
                p.primary(tr("Labo · Banc","Lab · Bench"), () -> open(Page.LAB, 0));
            case "recolorer", "recolor" ->
                p.primary(tr("Construction · Teinte","Builder · Dye"), () -> open(Page.BUILD, 2));
            case "mot binaire", "binary word" ->
                p.primary(tr("Construction · ROM","Builder · ROM"), () -> open(Page.BUILD, 4));
            default -> { return false; }
        }
        return true;
    }

    private static void home(Panel p) {
        if (book.readOnly()) p.text(tr("Carnet illisible. Tu peux le consulter sans le modifier.", "Can’t load the notebook normally. You can still read it."));
        p.search(tr("Rechercher un outil ou un réglage…", "Search tools and settings…"), search, value -> search = value,
                () -> { search = ""; p.top(); });
        if (!search.isBlank()) {
            String term = ToolSearch.normalize(search);
            if (ShortcutSettings.searchKeys(p, term)) {
                p.button(tr("Modifier les touches", "Change keys"), () -> open(Page.SETTINGS, 4));
                return;
            }
            if (command(p, term)) return;
            if (List.of("piston","lampe","lamp","levier","lever").contains(term)) {
                p.primary(tr("Multiclé · Construction","Wrench · Build"), () -> open(Page.HELP, 2));
                p.text(tr("En créatif, prends la Multiclé puis tourne la molette en mode Construction.",
                        "In Creative, hold the Wrench and scroll in Build mode."));
                return;
            }
            if (term.equals("assembleur") || term.equals("assembler") || term.equals("asm")) {
                if (labAccess()) p.primary(tr("Assembleur", "Assembler"), () -> {
                    if (labAccess()) Minecraft.getInstance().gui.setScreen(
                            new AssemblerScreen(p));
                });
            }
            if (term.equals("copier") || term.equals("copy"))
                p.primary(tr("Construction · Copies", "Builder · Copies"), () -> open(Page.BUILD, 3));
            if (term.equals("clavier") || term.equals("keyboard") || term.equals("raccourcis"))
                p.primary(tr("Réglages · Touches", "Settings · Keys"), () -> open(Page.SETTINGS, 4));
            boolean wrench = ToolSearch.wrench(term);
            boolean guide = wrench || Page.HELP.matches(term);
            if (guide) {
                p.primary(Page.HELP.title(), () -> open(Page.HELP, wrench ? 2 : 0));
                if (wrench) p.text(tr("Inventaire créatif → Redstone → Multiclé. Tiens-la en main et tourne la molette.",
                        "Creative inventory → Redstone → Wrench. Hold it and scroll to choose a part."));
            }
            var results = TOOLS.stream().filter(t -> t.matches(term)).toList();
            for (Page t : results) p.pair(t.title(), () -> open(t),
                    pinned(t) ? tr("Retirer des favoris", "Unpin") : tr("Épingler", "Pin"), () -> {
                        pin(p, t);
                        p.refresh();
                    });
            int count = 0;
            for (int i = 0; i < IDS.length; i++) {
                if (ToolSearch.matches(tool(i)+" "+IDS[i],term)) {
                    count++;
                    int index = i;
                    p.button(tr("Équiper · ", "Equip · ") + tool(i), () -> equip(index));
                }
            }
            count += DisplayOptions.search(p, term);
            if (!guide && results.isEmpty() && count == 0) {
                p.text(tr("Essaie poudre, sonde ou répéteur.", "Try dust, probe or repeater."));
                link(p, Page.HELP);
                p.button(tr("Revenir aux outils","Return to tools"), () -> { search = ""; p.top(); });
            }
            return;
        }
        group = p.tabs(tr("Accès", "Quick"), tr("Bâtir", "Build"), tr("Analyse", "Analyse"), tr("Étude", "Learn"));
        switch (group) {
            case 0 -> {
                p.cards("AutoDust", Items.REDSTONE, () -> open(Page.DUST), tool(0), Items.CLOCK, () -> open(Page.SCOPE));
                p.cards(Page.QUICK.title(), Items.COMPASS, () -> open(Page.QUICK),
                        Page.HUD.title(), Items.SPYGLASS, () -> open(Page.HUD));
                p.pair(Page.SETTINGS.title(), () -> open(Page.SETTINGS), Page.HELP.title(), () -> open(Page.HELP));
                for (Page page : TOOLS) if (pinned(page)) link(p, page);
                if (last != null) p.button(tr("Reprendre · ", "Resume · ") + last.title(), () -> open(last, lastTab));
            }
            case 1 -> {
                p.cards(Page.BUILD.title(), Items.REPEATER, () -> open(Page.BUILD), "AutoDust", Items.REDSTONE, () -> open(Page.DUST));
                link(p, Page.ROUTE);
                link(p, Page.PROJECT);
                link(p, Page.QUICK);
            }
            case 2 -> {
                p.cards(Page.INSPECT.title(), Items.SPYGLASS, () -> open(Page.INSPECT),
                        Page.SCOPE.title(), Items.CLOCK, () -> open(Page.SCOPE));
                link(p, Page.DIAG);
                link(p, Page.HUD);
                link(p, Page.QUICK);
            }
            case 3 -> {
                p.cards(Page.STUDY.title(), Items.BOOK, () -> open(Page.STUDY),
                        tr("Laboratoire", "Laboratory"), Items.COMPARATOR, () -> open(Page.LAB));
                p.pair("Circuit", () -> open(Page.SIM), "CPU", () -> open(Page.CPU));
                link(p, Page.PROJECT);
            }
        }
    }

    public static String menuKey() { return keyName(menu); }
    public static String probeKey() { return keyName(scope); }

    private static String selectionKeys() {
        return keyName(action) + tr(" pour fixer A · Maj + ", " for A · Shift + ") + keyName(action) + tr(" pour fixer B", " for B");
    }

    public static void selectionHint(Panel p) {
        if (Wrench.equipped(Minecraft.getInstance()))
            p.text(tr("Sélection · clic gauche pour A, droit pour B. Maj + clic droit pour C. Répète sur C pour la retirer.",
                    "Select · left-click for A, right-click for B. Shift + right-click for C. Repeat on C to clear it."));
        else if (selected == 4) p.text(selectionKeys());
        else p.button(tr("Équiper Sélection A/B", "Equip selection A/B") + " · " + keyName(action), () -> equip(4));
    }

    private static void equip(int index) {
        selected = index;
        boolean saved = book.put("tool", IDS[index]);
        var client = Minecraft.getInstance();
        client.gui.setScreen(null);
        client.gui.hud.setOverlayMessage(Component.literal(tool(index) + " · " + (index == 4 ? selectionKeys() : keyName(action))
                + (saved ? "" : tr(" · cette session uniquement", " · session only"))), false);
    }

    private static void quick(Panel p) {
        p.heading(tr("Équiper puis viser", "Equip and aim"));
        for (int i = 0; i < IDS.length; i++) {
            int k = i;
            p.toggle(tool(k), k == selected, () -> equip(k));
        }
        p.text(tr("Avec Maj, retire une sonde, fixe B ou ajuste la pose selon l’outil.",
                "Hold Shift to remove a probe, set B or adjust placement, depending on the tool."));
        p.button(tr("Configurer l’outil", "Configure tool"), Workbench::configure);
    }

    private static void link(Panel p, Page page) {
        p.button((pinned(page) ? "★  " : "") + page.title(), () -> open(page));
    }

    private static void settings(Panel p) {
        switch (p.tabs(tr("Droits", "Rights"), tr("Aspect", "Theme"), tr("Menu", "Menu"), tr("Modules", "Modules"), tr("Touches", "Keys"))) {
            case 1 -> {
                DisplayOptions.show(p);
                p.styleOptions();
                return;
            }
            case 2 -> { QuickMenu.options(p); return; }
            case 3 -> { Extensions.show(p); return; }
            case 4 -> { p.shortcuts.show(p); return; }
        }
        for (Right right : Right.values()) {
            String label = switch (right) {
                case STUDY -> Page.STUDY.title();
                case MEASURE -> tr("Mesures simples", "Simple measurements");
                case ADVANCED -> tr("Enregistrements", "Recording");
                case PLACE -> tr("Pose assistée et AutoDust", "Assisted placement and AutoDust");
                case BULK -> tr("Édition de zone", "Area editing");
                case TIME -> tr("Contrôle du temps", "Time control");
                case LAB -> Page.LAB.title();
                default -> null;
            };
            if (label != null && !serverAllows(right)) {
                p.text(label + tr(" · bloqué par le serveur", " · unavailable on server"));
                continue;
            }
            if (label != null) p.toggle(label, Permissions.allowed(right),
                    () -> { LocalPolicy.toggle(right); p.refresh(); });
        }
        p.button(tr("Rétablir les droits initiaux", "Restore defaults"), () -> { LocalPolicy.defaults(); p.refresh(); });
        LocalPolicy.settings(p);

    }

    static void populate(Page page, Panel p) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        boolean local = !online() && server != null && !server.isPublished();
        if (online() && (page==Page.INSPECT || page==Page.SCOPE)) {
            boolean scope=page==Page.SCOPE;
            if (Permissions.allowed(Right.MEASURE) && (!scope || Permissions.allowed(Right.ADVANCED))) {
                RemoteMeasurements.show(p,scope);
            } else {
                Right required=Permissions.allowed(Right.MEASURE)?Right.ADVANCED:Right.MEASURE;
                String name=required==Right.ADVANCED ? tr("Enregistrements","Recording") : tr("Mesures simples","Simple measurements");
                p.text(serverAllows(required) ? tr("Active dans Réglages → Droits · ","Enable in Settings → Rights · ")+name
                        : name+tr(" · indisponible sur ce serveur"," · unavailable on this server"));
                link(p,Page.SETTINGS);
            }
            return;
        }
        boolean allowed = switch (page) {
            case INSPECT -> local && Permissions.allowed(Right.MEASURE);
            case SCOPE, DIAG -> local && Permissions.allowed(Right.MEASURE) && Permissions.allowed(Right.ADVANCED);
            case STUDY -> Permissions.allowed(Right.STUDY);
            // En réseau, seuls le banc et la grille compacts fonctionnent hors du monde.
            case LAB, SIM -> LocalPolicy.online() ? Permissions.allowed(Right.LAB) : labAccess();
            case CPU -> labAccess();
            case BUILD, ROUTE -> local;
            default -> true;
        };
        if (!allowed) {
            if (LocalPolicy.online() && laboratory(page)) {
                if (page == Page.CPU) {
                    p.text(tr("Pour utiliser le processeur et l’assembleur, joue en créatif solo sans partage réseau.",
                            "To use the processor and assembler, play Creative solo with LAN sharing off."));
                    link(p, Page.LAB);
                } else {
                    p.text(tr("Vérifie Labo · Virtuel dans Réglages → Droits et les autorisations du serveur.",
                            "Check Lab · Virtual in Settings → Rights and the server permissions."));
                    link(p, Page.SETTINGS);
                }
                return;
            }
            if (laboratory(page)) {
                p.text(tr("Ouvre un monde solo privé en créatif et active Labo · Virtuel dans Réglages → Droits.",
                        "Open a private Creative world and enable Lab · Virtual under Settings → Rights."));
                link(p, Page.SETTINGS);
                return;
            }
            String required = switch (page) {
                case STUDY -> Page.STUDY.title();
                case LAB, SIM, CPU -> Page.LAB.title();
                case INSPECT -> tr("Mesures simples", "Simple measurements");
                case SCOPE, DIAG -> tr("Mesures simples et Enregistrements", "Simple measurements and Recording");
                default -> "";
            };
            if (!local && page != Page.STUDY && page != Page.LAB && page != Page.SIM && page != Page.CPU)
                p.text(tr("Ouvre un monde solo sans partage réseau pour utiliser cet outil.",
                        "Use this tool in a singleplayer world that isn't open to LAN."));
            else p.text(tr("Dans Réglages → Droits, vérifie ", "In Settings → Rights, check ") + required + ".");
            link(p, Page.SETTINGS);
            return;
        }
        switch (page) {
            case HOME -> home(p);
            case BUILD -> BuilderTools.build(p);
            case ROUTE -> BuilderTools.routes(p);
            case INSPECT -> InstrumentTools.inspect(p);
            case SCOPE -> InstrumentTools.instruments(p);
            case DIAG -> InstrumentTools.diagnostics(p);
            case STUDY -> Academy.show(p);
            case LAB -> LabTools.lab(p);
            case SIM -> LabTools.simulator(p);
            case CPU -> LabTools.cpu(p);
            case PROJECT -> { if (local) Projects.show(p); else LocalPolicy.board(p); }
            case SETTINGS -> settings(p);
            case HUD -> Overlay.settings(p);
            case QUICK -> quick(p);
            case HELP -> {
                int help = p.tabs("Guide", tr("Tutoriel", "Tutorial"), tr("Multiclé","Wrench"));
                if (help == 2) {
                    p.heading(tr("Une seule Multiclé pour 17 pièces","One wrench for 17 parts"));
                    p.text(tr("En créatif solo, ouvre l’onglet Redstone. Prends la Multiclé en main principale.",
                            "In single-player Creative, open Redstone. Hold the wrench in your main hand."));
                    p.text(tr("Maj + molette change de mode. La molette seule choisit une pièce ou une mémoire. Le clic milieu copie la pièce visée. En mode ROM, il ouvre l’assembleur.",
                            "Shift + scroll changes mode. Scroll to choose a part or memory. Middle-click picks a part. In ROM mode it opens the assembler."));
                    p.text(keyName(settings) + tr(" ouvre les réglages du mode. Une touche de 1 à 9 range la clé.",
                            " opens mode settings. Use a number key to switch slots."));
                    p.heading(tr("Clic gauche / clic droit","Left click / right click"));
                    p.text(tr("Construction · orienter / poser\nSélection · coin A / coin B\nRéglage · orienter / appliquer\nCopie · tourner / aperçu\nRoutage · départ / aperçu\nROM · lire / modifier",
                            "Build · rotate / place\nSelect · corner A / corner B\nTune · rotate / apply\nCopy · rotate / preview\nRoute · start / preview\nROM · read / edit"));
                    p.text(tr("Maj + clic gauche libère le sens en Construction et Réglage.",
                            "Shift + left-click to restore automatic direction in Build and Tune."));
                    p.heading(tr("ROM · modifier une instruction","ROM · edit one instruction"));
                    p.text(tr("Choisis la mémoire et clique pour l’ouvrir. Vise la case. Clic gauche pour lire, clic droit pour modifier, clic milieu pour ouvrir l’assembleur.",
                            "Choose a memory and click to open it. Aim at a cell. Left-click to read, right-click to edit, middle-click to open the assembler."));
                    p.text(keyName(settings)+tr(" ouvre l’assistant. Appliquer garde les repères. Vérifie l’aperçu avant de confirmer l’écriture.",
                            " opens the assistant. Apply sets the markers. Check the preview before confirming the write."));
                    p.text(tr("Travaille sur une copie. Coupe l’horloge avant d’écrire pour éviter de lancer un programme incomplet. ? indique un bit non lu.",
                            "Work on a copy. Stop the clock before writing to avoid running a partial program. A ? marks an unread bit."));
                    p.text(tr("L’écriture continue si tu fermes le menu. Annuler montre les cases à rétablir. Restaurer les remet en place. Ranger cache la sauvegarde et garde son fichier.",
                            "Writing continues after you close the menu. Undo previews the cells to restore. Restore puts them back. Shelve hides the backup and keeps its file."));
                    return;
                }
                if (help == 1) {
                    p.tutorial.show(p);
                    return;
                }
                p.heading(tr("Premiers gestes", "First steps"));
                if (online() && !serverAllows(Right.MEASURE))
                    p.text(tr("Mesures indisponibles sur ce serveur.","Measurements unavailable on this server."));
                else if (online() && !Permissions.allowed(Right.MEASURE))
                    p.text(tr("Active Mesures simples dans Réglages → Droits.","Enable Simple measurements in Settings → Rights."));
                else if (online()) {
                    p.text(keyName(scope)+tr(" sur une poudre ou un répéteur visible. Maj + "," on visible dust or a repeater. Shift + ")+keyName(scope)
                            +tr(" pour retirer la sonde. Hors de vue, ? remplace la valeur."," removes the probe. Out of sight, ? replaces the reading."));
                    p.text(Permissions.allowed(Right.ADVANCED)
                            ? tr("Courbe sur ton écran. Les signaux très courts peuvent manquer.","Local graph. Very short pulses can be missed.")
                            : tr("Lis la valeur actuelle sans enregistrer de courbe.","Read the current value without recording a graph."));
                } else p.text(keyName(scope) + tr(" sur un fil pour poser une sonde, Maj + ", " on a wire to probe, Shift + ") + keyName(scope)
                        + tr(" pour la retirer. ", " to remove. ") + keyName(visibility) + tr(" masque les instruments.", " hides instruments."));
                p.text(footer(Page.QUICK));
                p.heading(tr("Multiclé Redstone", "Redstone Wrench"));
                p.text(wrenchKey()+tr(" · Choisis un mode, un composant ou la largeur du bus.",
                        " · Choose a mode, a part or the bus width."));
                p.text(tr("En créatif solo, prends la Multiclé dans Redstone. Maj + molette change de mode. Le clic milieu copie une pièce ou ouvre l’assembleur en mode ROM.",
                        "In single-player Creative, take the wrench from Redstone. Shift + scroll changes mode. Middle-click picks a part or opens the assembler in ROM mode."));
                p.text(keyName(settings) + tr(" ouvre les réglages. En mode ROM, vise une case. Clique gauche pour lire, droit pour modifier.",
                        " opens settings. In ROM mode, aim at a cell. Left-click to read, right-click to edit."));
                p.text(tr("%s masque et reprend ta page. Échap revient en arrière. L’icône maison ouvre l’accueil.",
                        "Press %s to hide or reopen this page. Esc goes back. Click the house to go home.").formatted(keyName(menu)));
                p.text(tr("Maintiens %s pour ouvrir le menu en cercle. Choisis un outil avec la souris ou les touches 1 à 6. Défile avec la molette ou Page ↑ et Page ↓.",
                        "Hold %s to open the radial menu. Pick a tool with the mouse or keys 1 to 6. Scroll with the wheel or Page Up and Page Down.").formatted(keyName(menu)));
                p.text(tr("Vise un répéteur avant d’ouvrir l’atelier. L’inspecteur montre ses réglages. Clique sur < pour revenir, × pour jouer ou l’étoile pour garder l’outil en favori.",
                        "Aim at a repeater before opening the workbench. The inspector shows its settings. Use < to go back, × to play or the star to save a favorite."));
                p.text(tr("Le jeu continue dans l’atelier. AutoDust s’arrête à l’ouverture. Tire le coin inférieur gauche pour changer la taille. Double-clique sur le titre pour la rétablir.",
                        "Play continues while the workbench is open. AutoDust stops when you open it. Drag the bottom-left corner to resize. Double-click the title to restore its size."));
                p.text(tr("Version de test · utilise une copie de ton monde. Les simulations laissent tes blocs intacts.",
                        "Test version · use a copy of your world. Simulations leave your blocks untouched."));
                link(p, Page.STUDY);
                link(p, Page.SETTINGS);
            }
            case DUST -> throw new IllegalStateException();
        }
    }
}
