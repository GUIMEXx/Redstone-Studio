package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.lab.Bench;
import fr.guimex.redstoneengineering.lab.Logic;
import fr.guimex.redstoneengineering.lab.Scenario;
import fr.guimex.redstoneengineering.workbench.Notebook;
import net.fabricmc.loader.api.FabricLoader;
import fr.guimex.redstoneengineering.lab.TraceAlignment;
import net.minecraft.client.Minecraft;

import java.util.Objects;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Point d'entrée de l'atelier virtuel. Aucune commande ne vise un monde. */
public final class LabTools {
    private static String bits = "1", settle = "2", delay = "2", seed = "42", samples = "0", cycles = "1";
    private static Bench.Operation expected = Bench.Operation.XOR, device = Bench.Operation.XOR;
    private static Bench.Report report;
    private static Bench.Reading retested;
    private static boolean running;
    private static java.lang.ref.WeakReference<Panel> lastLab = new java.lang.ref.WeakReference<>(null);
    private static String expression = "(!A & B & C) | (A & B & C)", alternative = "B & C", rows = "00010001";
    private static String analysis = "", sequence = "", replay = "", confirmation = "";
    private static int slot = 1;
    private static boolean expandedXor;
    private static final String XOR_SEQUENCE="0 0 0 2; 0 1 1 2; 1 0 1 2; 1 1 0 2";

    private LabTools() {}
    /** Invalide les captures physiques au changement de monde sans effacer le travail virtuel. */
    public static void resetMeasurements() {
        SimPanel.resetMeasurements();
        CpuPanel.resetMeasurements();
    }

    public static String status() { return CpuPanel.status(); }
    public static int tested() { return report == null ? 0 : report.tested(); }
    public static java.util.Optional<Bench.Report> lastReport() { return java.util.Optional.ofNullable(report); }
    public static java.util.Optional<Bench.Reading> retested() { return java.util.Optional.ofNullable(retested); }
    public static String outputs() { return SimPanel.outputs(); }
    public static int register(int index) { return CpuPanel.register(index); }

    public static void simulator(Panel p) { SimPanel.show(p); }
    public static void cpu(Panel p) { CpuPanel.show(p); }

    static final class PlayerHint extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        final String hint;
        PlayerHint(String hint) { super(hint); this.hint = hint; }
    }

    static Runnable safe(Panel p, Runnable work) {
        return () -> {
            try {
                work.run();
            } catch (IllegalArgumentException ex) {
                String reason = Objects.toString(ex.getMessage(), "");
                String hint = ex instanceof PlayerHint known ? known.hint : switch (reason) {
                    case "LAB" -> tr("Active le laboratoire dans Réglages → Droits.", "Enable the lab in Settings → Rights.");
                    case "Δ ROM" -> tr("Recrée l’aperçu pour voir les changements de la ROM.", "Refresh the preview to see ROM changes.");
                    case "A-Z 0-9 _ -" -> tr("Choisis un nom non réservé (A-Z, 0-9, _, -).",
                            "Choose an unreserved name (A-Z, 0-9, _, -).");
                    case "1500" -> tr("Réduis la taille des données à importer.", "Shorten the import.");
                    case "≤ 64" -> tr("Série trop longue · 64 lignes maximum", "The series can contain up to 64 rows.");
                    case "t · 0…255" -> tr("Choisis quand lire la sortie · t de 0 à 255.", "Choose when to read the output · t from 0 to 255.");
                    default -> reason.matches("[-−]?[0-9]+…[0-9]+")
                            ? tr("Plage admise · ", "Allowed range · ") + reason
                            : tr("Vérifie les champs et le format attendu.", "Check the fields and format.");
                };
                p.message(tr("Valeur refusée · ", "Invalid value · ") + hint);
            }
        };
    }

    static int integer(String value, int min, int max) {
        int n = Integer.parseInt(value.strip());
        if (n < min || n > max) throw new IllegalArgumentException(min + "…" + max);
        return n;
    }

    static TraceAlignment.Capture capture(int width, int count, int stride, int offset) {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        var samples = InstrumentTools.trace();
        if (client.level == null || server == null || server.isPublished() || samples.isEmpty()) {
            throw new PlayerHint(tr("Sondes absentes ou accès refusé · vérifie tes droits et les sondes posées", "Can't read probes. Check their positions and your permissions."));
        }
        return TraceAlignment.capture(samples, width, count, stride, offset);
    }

    static String paste() {
        return Minecraft.getInstance().keyboardHandler.getClipboard().strip();
    }

    static void copy(Panel p, String data) {
        Minecraft.getInstance().keyboardHandler.setClipboard(Objects.requireNonNull(data));
        p.message(tr("Copié dans le presse-papiers", "Copied to clipboard"));
    }

    private static Bench.Operation next(Bench.Operation op) {
        var ops = Bench.Operation.values();
        return ops[(op.ordinal() + 1) % ops.length];
    }

    private static Bench.Plan plan() {
        return new Bench.Plan(integer(bits,1,8), expected, device, integer(settle,0,255),
                integer(delay,0,255), Long.parseLong(seed.strip()),integer(samples,0,65536),integer(cycles,1,256));
    }

    private static void apply(Bench.Plan saved) {
        bits = Integer.toString(saved.bits());
        seed = Long.toString(saved.seed());
        samples = Integer.toString(saved.samples());
        cycles = Integer.toString(saved.cycles());
        settle = Integer.toString(saved.settle());
        delay = Integer.toString(saved.delay());
        expected = saved.expected();
        device = saved.implementation();
    }

    private static Scenario scenario() { return Scenario.parse(plan(), sequence); }

    private static void load(Scenario s) {
        sequence=s.sequence();
        apply(s.plan());
        confirmation="";
    }

    private static void run(Panel p) {
        if (running) {
            p.message(tr("Essai en cours", "Test in progress"));
            return;
        }
        var snapshot = scenario();
        replay="";
        retested=null;
        p.tab(0);
        if (snapshot.total() <= 65536) {
            finish(p, Bench.run(snapshot));
            return;
        }
        // Le calcul ne reçoit que des paramètres immuables. Toute modification d’écran reste côté client.
        running = true;
        report = null;
        p.message(tr("Calcul en cours…", "Calculating…"));
        p.refresh();
        var client = Minecraft.getInstance();
        java.util.concurrent.CompletableFuture.supplyAsync(() -> Bench.run(snapshot))
                .whenCompleteAsync((result, failure) -> {
                    running = false;
                    Panel screen = lastLab.get();
                    report = result;
                    if (screen == null || screen != client.gui.screen()) return;
                    if (failure == null) finish(screen, result);
                    else screen.message(tr("Calcul impossible · vérifie tes réglages", "Calculation failed. Check the settings."));
                }, client);
    }

    private static void finish(Panel p, Bench.Report result) {
        report = result;
        p.message(report.last().passed() ? tr("Toutes les sorties correspondent aux valeurs attendues.", "All outputs match the expected values.")
                : tr("Arrêt au premier écart", "Stopped at first mismatch"));
        p.refresh();
    }

    public static void lab(Panel p) {
        lastLab = new java.lang.ref.WeakReference<>(p);
        switch (p.tabs(tr("Banc", "Bench"), tr("Réglages", "Setup"), tr("Logique", "Logic"),tr("Séries","Series"))) {
            case 3 -> series(p);
            case 1 -> settings(p);
            case 2 -> logic(p);
            default -> bench(p);
        }
    }

    private static void bench(Panel p) {
        p.heading("A, B → S   ·   "+bits+" bit"+("1".equals(bits)?"":"s")+"   ·   "+(sequence.isBlank()?"t"+settle:tr("Série","Series")));
        if (running) p.text(tr("Calcul en cours…", "Calculating…"));
        p.pair(sequence.isBlank()?tr("Attendu  ", "Expected  ") + expected:tr("Voir série","See series"), () -> {
            if (!sequence.isBlank()) { p.tab(3); return; }
            expected = next(expected); p.refresh();
        },
                tr("Montage  ", "Device  ") + device, () -> { device = next(device); p.refresh(); });
        p.pair(tr("Lancer", "Run"), safe(p, () -> run(p)), tr("Démo OU / XOR", "OR / XOR demo"), () -> {
            bits = "1"; cycles = "1"; delay = settle = "2"; samples = "0"; seed = "42"; sequence="";
            expected = Bench.Operation.XOR;
            device = Bench.Operation.OR;
            run(p);
        });
        if (report != null) {
            var r = report;
            var saved = r.plan();
            p.heading((r.last().passed() ? "OK" : "Δ") + "   " + r.tested() + " / " + r.scenario().total()
                    + "   ·   " + (r.scenario().steps().isEmpty()?saved.expected():tr("Série","Series")) + " / " + saved.implementation());
            p.text(tr("t     A    B     attendu → lu", "t     A    B     expected → actual"));
            var out = new StringBuilder();
            for (var sample : r.first()) out.append(show(sample)).append('\n');
            if (!r.first().contains(r.last())) out.append("…\n").append(show(r.last()));
            p.text(out.toString().strip());
            if (!r.last().passed()) {
                p.text(tr("Cycle ","Cycle ")+(r.last().cycle()+1)+tr(" · étape "," · step ")+(r.last().index()+1)
                        +("TIME".equals(r.diagnostic()) ? tr("\nLecture trop tôt · augmente t ou réduis le délai du circuit",
                        "\nReading taken too early. Increase t or reduce the circuit delay.") : tr("\nÉcart après stabilisation · vérifie le montage et la sortie attendue",
                        "\nThe output settled at a different value. Check the circuit and expected output.")));
                p.button(tr("Rejouer cette étape","Retry this step"),safe(p,()->{
                    var probe=r.replay(device,integer(delay,0,255));
                    retested=probe;
                    p.message(probe.passed()?tr("Nouvel essai réussi · le rapport initial est conservé","Retest passed · original report kept"):
                            tr("Écart confirmé","Mismatch confirmed"));
                    replay=device+" · "+tr("délai ","delay ")+delay+"\n"+show(probe);
                    p.refresh();
                }));
                if (!replay.isEmpty()) p.text(replay);
                p.text(tr("Modifie le montage ou le délai puis reteste cette étape · série d’origine intacte",
                        "Adjust the circuit or delay, then retry this step. The original series stays intact."));
            }
            boolean repair=!r.last().passed() && r.scenario().steps().isEmpty();
            p.pair(repair?tr("Corriger et rejouer","Repair and retry"):tr("Rejouer","Replay"), () -> {
                load(r.scenario());
                if (repair) {
                    settle = Integer.toString(Math.max(saved.delay(), saved.settle()));
                    device = expected;
                }
                run(p);
            }, tr("Copier le rapport", "Copy report"), () -> copy(p, r.export()));
            p.button(tr("Exporter le rapport","Export report"),()->export(p,r));
        }
        if (report == null && !running) p.text(tr("Compare les sorties attendues et simulées · la démo diffère pour 11",
                "Compare the expected and simulated outputs. In this example they differ for input 11."));
    }

    private static void settings(Panel p) {
        if (!sequence.isBlank()) p.text(tr("Série active · chaque ligne fixe les entrées, la sortie attendue et l’instant t",
                "Each row sets the inputs, the expected output and the time t to check it."));
        p.heading(tr("Deux nombres positifs ou nuls · temps simulé", "Two nonnegative numbers · simulated time"));
        p.field(tr("Largeur en bits  ·  1 à 8", "Width in bits  ·  1 to 8"),bits,1,s->bits=s);
        p.field(tr("Moment de lecture (t)", "Read at time (t)"),settle,3,s->settle=s);
        p.field(tr("Délai du montage", "Device delay"),delay,3,s->delay=s);
        p.field(tr("Échantillons · 0 pour tout tester", "Samples · 0 to test all"),samples,5,s->samples=s);
        p.field(tr("Nombre de départ (graine)", "Starting number (seed)"),seed,20,s->seed=s);
        p.field(tr("Cycles", "Cycles"),cycles,3,s->cycles=s);
        p.pair("8 bits · 65 536", () -> {
            bits = "8"; sequence=""; samples = "0"; cycles = "1"; seed = "42"; expected = device = Bench.Operation.XOR;
            settle = delay = "2"; run(p);
        }, tr("Lancer", "Run"), safe(p, () -> run(p)));
        p.pair(tr("Copier le scénario", "Copy scenario"), safe(p, () -> copy(p, scenario().export())),
                tr("Importer et rejouer", "Import and replay"), safe(p, () -> {
                    load(Scenario.read(paste()));
                    run(p);
                }));
        p.text(tr("Avant stabilisation, tu lis la sortie précédente (0 au départ).",
                "Before settling, you read the previous output (initially 0)."));
    }

    private static Notebook book() {
        return new Notebook(FabricLoader.getInstance().getConfigDir().resolve("re-lab.json"));
    }

    private static void export(Panel p,Bench.Report r) {
        try {
            var file=book().export("# Redstone Studio · LAB\n\n```text\n"+r.export()+"\n```\n");
            p.message(file.getFileName().toString());
        } catch (java.io.IOException | RuntimeException e) {
            p.message(tr("Export refusé · vérifie le dossier de sauvegarde","Export failed. Check the folder."));
        }
    }

    private static void series(Panel p) {
        p.heading(tr("Entrées A et B · sortie attendue S · lecture à t","Inputs A and B · expected output S · read at t"));
        p.field("",sequence,1200,s->{sequence=s;confirmation="";});
        p.pair(tr("Exemple XOR","XOR example"),()->{
            bits="1"; settle=delay="2"; expected=device=Bench.Operation.XOR;
            cycles="1";samples="0"; sequence=XOR_SEQUENCE;confirmation="";p.refresh();
        },tr("Générateur","Generator"),()->{sequence="";confirmation="";p.refresh();});
        p.primary(tr("Lancer","Run"),safe(p,()->run(p)));
        p.live(()->{
            try {
                var s=scenario();
                return (s.steps().isEmpty()?tr("Généré","Generated"):tr("Manuel","Manual"))+" · "+s.size()+" × "
                        +s.plan().cycles()+" = "+s.total();
            } catch (IllegalArgumentException ex) { return tr("Vérifie les réglages et les lignes de la série","Check the settings and series rows."); }
        });
        p.text(tr("Sépare les essais par un point-virgule (64 max.). Avec 1 1 0 2, A et B valent 1 et la sortie attendue vaut 0 à t=2. Laisse vide pour générer la série.",
                "Separate up to 64 trials with semicolons. In 1 1 0 2, A and B are 1 and the expected output is 0 at t=2. Leave blank to generate trials."));
        var notebook=book();
        String key="series."+slot;
        p.button(tr("Emplacement ","Slot ")+slot+" / 6",()->{slot=slot%6+1;confirmation="";p.refresh();});
        String stored=notebook.get(key,"");
        if (notebook.readOnly()) {
            p.text(tr("Fichier protégé. Vérifie la sauvegarde du labo.","File protected. Check the lab save."));
            return;
        }
        if (!stored.isEmpty()) {
            Scenario old;
            try { old=Scenario.read(stored); }
            catch (IllegalArgumentException ex) { p.text(tr("Scénario illisible · choisis un autre emplacement","Can't read the scenario. Choose another slot.")); return; }
            p.text(old.plan().bits()+" b · "+old.plan().implementation()+" · "+old.size()+" × "+old.plan().cycles()
                    +(old.steps().isEmpty()?" · #"+old.plan().seed():tr(" · manuel"," · manual")));
            p.pair(tr("Charger","Load"),()->{load(old);p.refresh();},confirmation.equals("delete")?
                    tr("Confirmer","Confirm"):tr("Effacer","Clear slot"),()->save(p,notebook,key,"","delete"));
        } else p.text(tr("Vide","Empty"));
        p.button(confirmation.equals("replace")?tr("Confirmer le remplacement","Confirm overwrite"):
                tr("Enregistrer le scénario","Save scenario"),safe(p,()->save(p,notebook,key,scenario().export(),
                        stored.isEmpty()?"":"replace")));
    }

    private static void save(Panel p,Notebook notebook,String key,String value,String requested) {
        if (requested.isEmpty() || requested.equals(confirmation)) {
            boolean ok=notebook.put(key,value);
            confirmation="";
            p.message(ok?tr("Emplacement mis à jour","Slot updated"):tr("Écriture refusée · vérifie le fichier de sauvegarde","Write failed. Check the file."));
        } else confirmation=requested;
        p.refresh();
    }

    private static void compare(boolean simplify) {
        var f=Logic.parse(expression,expandedXor);
        if (simplify) alternative=Logic.simplify(f.table());
        var g=Logic.parse(alternative,expandedXor);
        rows=f.rows();
        var result=Logic.compare(f,g);
        if (result.mismatch()>=0) {
            analysis=tr("Premier écart · ABC = ","First mismatch · ABC = ")+Logic.abc(result.mismatch())
                    +tr("\nCoûts non comparés","\nCosts not compared.");
        } else {
            var delta=result.secondMinusFirst().orElseThrow();
            analysis=tr("8/8 · portes / profondeur  ","8/8 · gates / depth  ")+f.gates()+"/"+f.depth()
                    +" → "+g.gates()+"/"+g.depth()+"\nΔ II − I   "+delta.gates()+" / "+delta.depth();
            if (simplify) analysis+="\n"+Logic.groups(f.table())+tr(
                    "\nChaque groupe ne garde que les variables fixes",
                    "\nEach group keeps only fixed variables.");
        }
        analysis+="\n"+result.rows();
    }

    private static void logic(Panel p) {
        p.heading("ABC  ·  000 → 111");
        p.text(tr("Priorités   !   &   ^   |", "Precedence   !   &   ^   |"));
        p.field(tr("Expression", "Expression"),expression,200,s->{expression=s;analysis="";});
        p.field(tr("Autre formule", "Alternative formula"),alternative,200,s->{alternative=s;analysis="";});
        p.pair(tr("Comparer", "Compare"),safe(p,()->{compare(false);p.refresh();}),
                tr("Simplifier", "Simplify"),safe(p,()->{compare(true);p.refresh();}));
        p.field(tr("Table · sorties dans l’ordre ABC", "Table · outputs in ABC order"),rows,8,s->{rows=s;analysis="";});
        p.button(tr("Table → expression", "Table → expression"),safe(p,()->{
            expression=Logic.simplify(Logic.fromRows(rows)); compare(true); p.refresh();
        }));
        p.toggle(tr("XOR décomposé","Expanded XOR"),expandedXor,()->{expandedXor=!expandedXor;analysis="";p.refresh();});
        p.live(() -> analysis);
        p.text(expandedXor?tr("XOR = (A OU B) ET NON (A ET B) · 4 portes sur 3 niveaux",
                "XOR = (A OR B) AND NOT (A AND B), four gates on three levels."):
                tr("Chaque opérateur compte pour 1 porte et 1 niveau.",
                "Each operator counts as one gate and one level."));
        p.text(tr("Coûts théoriques · moins de portes = plus compact · moins de niveaux = moins de délai",
                "Estimates · fewer gates for compact circuits, fewer levels for shorter delay."));
    }

    private static String show(Bench.Reading r) {
        return "t" + r.tick() + "   " + r.a() + "   " + r.b() + "    " + r.expected() + " → "
                + r.actual() + (r.passed() ? "   ✓" : "   Δ");
    }
}
