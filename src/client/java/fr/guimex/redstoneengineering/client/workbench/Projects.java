package fr.guimex.redstoneengineering.client.workbench;

import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import fr.guimex.redstoneengineering.workbench.Project;
import fr.guimex.redstoneengineering.workbench.Recording;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;
import static fr.guimex.redstoneengineering.client.workbench.Workbench.book;

/** Un projet conserve ses points relevés manuellement avec le monde et la dimension. */
final class Projects {
    private static String name = "", task = "", dependency = "0", memo = "";
    private static Project current;
    private static int selected;
    private static boolean points, prerequisite, technical, align, diagram;
    private static String[] sheet = {};
    private static String setup = "", result = "", overwrite = "";
    private static List<String> differences = List.of();

    static void reset() {
        name = task = memo = setup = result = overwrite = "";
        dependency = "0";
        differences = List.of();
        current = null;
        points = prerequisite = technical = align = diagram = false;
        AreaPanel.reset();
        Guidance.clear();
    }

    private static void load(Panel p, String title) {
        if (title.isBlank() || title.length() > 48 || title.contains("\n")) {
            p.message(tr("Donne un nom au projet.", "Give the project a name."));
            return;
        }
        var index = book.list("projects");
        int slot = index.indexOf(title);
        if (slot < 0) {
            if (index.size() >= 32) { p.message(tr("Limite atteinte · 32 projets maximum", "You can save up to 32 projects.")); return; }
            slot = index.size();
            index.add(title);
            if (!Workbench.save(p, "projects", String.join("\n", index))) return;
        }
        try {
            current = Project.load(title, book.get("project." + slot, ""));
            selected = slot;
            AreaPanel.reset();
            diagram = false;
            memo = current.memo();
            var info = current.sheet();
            sheet=new String[]{info.dimensions(),info.inputs(),info.outputs(),info.latency(),info.origin()};
            differences = List.of();
            p.tab(0);
        } catch (RuntimeException error) {
            p.message(tr("Fiche illisible · données conservées", "Can't read this project. Its data is still saved."));
        }
    }

    private static boolean edit(Panel p, java.util.function.Consumer<Project> change) {
        try {
            if (Workbench.online() || current==null) return false;
            Project draft = Project.load(current.name(), current.encode()).withMemo(memo).withSheet(draftSheet());
            change.accept(draft);
            if (Workbench.save(p, "project." + selected, draft.encode())) {
                current = draft;
                p.message(tr("Enregistré", "Saved"));
                differences = List.of();
                p.refresh();
                return true;
            }
        } catch (RuntimeException error) {
            p.message(tr("Vérifie les champs, les prérequis et la place disponible.", "Check your entries, task dependencies and available space."));
        }
        return false;
    }

    /** Le chemin seul peut désigner une autre sauvegarde. Aucun marqueur n'est écrit dans le monde. */
    static String pointPrefix(Path root, String dimension) throws IOException {
        var path=root.toAbsolutePath().normalize();
        var id=WorldIdentity.id(path);
        return path.getFileName() + " / " + dimension + " / #" + id + " / ";
    }

    private static void mark(Panel p) {
        Minecraft client = Minecraft.getInstance();
        var level = client.level;
        var server = client.getSingleplayerServer();
        if (!Permissions.allowed(Permissions.Right.MEASURE) || server == null || server.isPublished() || level == null ||
                !(client.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !level.getChunkSource().hasChunk(hit.getBlockPos().getX() >> 4, hit.getBlockPos().getZ() >> 4)) {
            p.message(tr("Vise un bloc dans un monde solo privé.", "Aim at a block in a private singleplayer world."));
            return;
        }
        var pos = hit.getBlockPos();
        String key;
        try {
            key = pointPrefix(server.getWorldPath(LevelResource.ROOT), level.dimension().identifier().toString())
                    + pos.toShortString();
        } catch (IOException | SecurityException error) {
            p.message(tr("Monde non reconnu · aucun relevé enregistré.", "World not recognized. No measurement was saved."));
            return;
        }
        String state = level.getBlockState(pos).toString();
        edit(p, project -> {
            if (project.blocks().size() >= 100 && !project.blocks().containsKey(key)) throw new IllegalStateException();
            project.blocks().put(key, state);
        });
    }

    static void show(Panel p) {
        if (current == null) {
            p.field(tr("Nom du projet", "Project name"), name, 48, s -> name = s);
            p.primary(tr("Créer ou ouvrir", "Create or open"), () -> load(p, name.strip()));
            for (String title : book.list("projects").stream().filter(t -> t.length() <= 48).limit(32).toList()) p.button(title, () -> load(p, title));
            return;
        }
        int tab = p.tabs(tr("Carnet", "Notes"), tr("Tâches", "Tasks"), tr("Relevés", "Points"), tr("Essais", "Trials"));
        p.heading(current.name());
        switch (tab) {
            case 1 -> tasks(p);
            case 2 -> observations(p);
            case 3 -> trials(p);
            default -> notes(p);
        }
    }

    private static String pointCount() {
        int count = current.blocks().size();
        return count == 1 ? "1 point" : count + " points";
    }

    private static Project.Sheet draftSheet() {
        return new Project.Sheet(sheet[0],sheet[1],sheet[2],sheet[3],sheet[4]);
    }

    private static void notes(Panel p) {
        p.field(tr("Note le but, les entrées, les sorties et les délais.", "Record the goal, inputs, outputs and delays."), memo, 1000, s -> memo = s);
        p.pair(tr("Enregistrer", "Save"), () -> edit(p, _ -> {}), tr("Mes projets", "Projects"), () -> {
            if (memo.equals(current.memo()) && draftSheet().equals(current.sheet())) { reset(); p.tab(0); }
            else p.message(tr("Enregistre tes notes avant de quitter.", "Save your notes before leaving."));
        });
        p.toggle(tr("Fiche technique","Technical sheet"),technical,()->{technical=!technical;p.refresh();});
        if (technical) {
            String[] labels={"Dimensions",tr("Entrées","Inputs"),tr("Sorties","Outputs"),tr("Délai · unité","Delay · units"),tr("Provenance","Source")};
            for (int i=0;i<sheet.length;i++) {
                int row=i;
                p.field(labels[i],sheet[i],120,s->sheet[row]=s);
            }
        }
        long done = current.tasks().stream().filter(task -> task.done()).count();
        p.text(done + "/" + current.tasks().size() + tr(" tâches · ", " tasks · ") +
                pointCount() + " · " + current.versions().size() + (current.versions().size() == 1 ? " version" : " versions"));
        p.button(tr("Exporter en Markdown", "Export Markdown"), () -> {
            try {
                var file = book.export(current.withMemo(memo).withSheet(draftSheet()).markdown(tr("fr","en").equals("fr")));
                p.message("config/redstoneengineering-exports/" + file.getFileName());
            } catch (IOException error) { p.message(tr("Export impossible", "Export failed")); }
        });
    }

    private static void tasks(Panel p) {
        var items=current.tasks();
        if (!items.isEmpty()) p.button(diagram ? tr("Retour aux tâches","Back to tasks") :
                tr("Schéma des dépendances","Dependency diagram"), () -> { diagram=!diagram; p.top(); });
        if (diagram && !items.isEmpty()) {
            for (int i=0;i<items.size();i++) {
                var item=items.get(i);
                boolean blocked=item.requires().stream().anyMatch(id -> !items.get(id-1).done());
                String status=item.done() ? tr("Validé","Verified") :
                        blocked ? tr("Bloqué","Blocked") : tr("À tester","To test");
                String inputs=item.requires().isEmpty() ? "" : item.requires()+" → ";
                p.text(inputs+"#"+(i+1)+" · "+item.name()+"\n"+status);
            }
            return;
        }
        p.field(tr("Nouvelle tâche", "New task"), task, 80, s -> task = s);
        if (prerequisite)
            p.field(tr("Prérequis · 1,2 ou 0 si aucun", "Required tasks · 1,2 or 0 for none"), dependency, 150, s -> dependency = s);
        p.pair(tr("Ajouter", "Add"), () -> {
            if (edit(p, d -> d.add(task.strip(), dependency))) {
                task = "";
                dependency = "0";
                prerequisite = false;
            }
        }, tr("Prérequis ", "Requires ") + ("0".equals(dependency) ? "—" : "#" + dependency), () -> {
            prerequisite = !prerequisite;
            p.refresh();
        });
        for (int i = 0; i < current.tasks().size(); i++) {
            var item = current.tasks().get(i);
            int index = i;
            p.button((item.done() ? "[x] " : "[ ] ") + (i + 1) + " · " + item.name() +
                    (item.prerequisite() > 0 ? " ← " + item.requires() : ""), () -> {
                var tasks=current.tasks();
                if (item.done()) {
                    for (int j=0;j<tasks.size();j++) {
                        var dependent=tasks.get(j);
                        if (dependent.done() && dependent.requires().contains(index+1)) {
                            p.message(tr("Décoche d’abord la tâche ","Uncheck task first · ")+(j+1));
                            return;
                        }
                    }
                } else for (int id:item.requires()) {
                    if (!tasks.get(id-1).done()) {
                        p.message(tr("Termine d’abord la tâche ","Complete task first · ")+id);
                        return;
                    }
                }
                edit(p,d -> {
                    if (!d.toggle(index)) throw new IllegalArgumentException();
                });
            });
        }
    }

    private static void observations(Panel p) {
        p.text(tr("Vise un bloc et clique sur Relever la cible. Clique sur Garder cette version. Relève les mêmes blocs pour comparer.",
                "Aim at a block and record it. Click Save this version. Record the same blocks again to compare."));
        p.pair(tr("Relever la cible", "Record target"), () -> mark(p),
                tr("Garder cette version", "Save this version"), () -> edit(p, project -> project.snapshot()));
        if (!current.blocks().isEmpty()) {
            p.toggle(pointCount(), points, () -> {
                points = !points;
                p.refresh();
            });
            p.pair(tr("Guider","Guide"),()->navigate(p,null),tr("Arrêter","Stop"),Guidance::clear);
            if (points) current.blocks().forEach((key, state) -> {
                p.text(key.replaceFirst(" / #[a-f0-9-]{36} / ", " / ") + " · " + AreaPanel.describeState(state));
                p.button(tr("Retrouver ce bloc","Find this block"),()->navigate(p,key));
            });
        }
        for (var v : current.versions()) p.button(tr("Comparer à ", "Compare with ") + v.name(), () -> {
            differences = new ArrayList<>(current.compare(v,AreaPanel::describeChange));
            long common = current.blocks().keySet().stream().filter(v.blocks()::containsKey).count();
            p.message(common == 0 ? tr("Aucun point commun · relève le même bloc dans les deux versions.",
                    "No shared points. Record the same block in both versions.")
                    : common + (common == 1 ? tr(" point commun · ", " shared point · ") :
                    tr(" points communs · ", " shared points · ")) + (differences.isEmpty() ? tr("aucun écart", "no changes") : differences.size()
                    + (differences.size() == 1 ? tr(" écart", " change") : tr(" écarts", " changes"))));
            p.refresh();
        });
        differences.forEach(p::text);
        AreaPanel.show(p,selected);
    }

    private static void navigate(Panel p,String target) {
        Minecraft client=Minecraft.getInstance();
        var level=client.level;
        var server=client.getSingleplayerServer();
        if (level==null || server==null || server.isPublished()) return;
        String prefix;
        try {
            prefix = pointPrefix(server.getWorldPath(LevelResource.ROOT), level.dimension().identifier().toString());
        } catch (IOException | SecurityException error) {
            Guidance.clear();
            p.message(tr("Monde non reconnu · guidage arrêté.", "World not recognized. Guidance stopped."));
            return;
        }
        var pointsHere=new ArrayList<net.minecraft.core.BlockPos>();
        for (String key:current.blocks().keySet()) {
            if (!key.startsWith(prefix) || target!=null && !key.equals(target)) continue;
            String[] xyz=key.substring(prefix.length()).split(", *");
            if (xyz.length!=3) continue;
            try {
                pointsHere.add(new net.minecraft.core.BlockPos(Integer.parseInt(xyz[0]),Integer.parseInt(xyz[1]),Integer.parseInt(xyz[2])));
            } catch (NumberFormatException ignored) { /* Conserver les anciens relevés non localisables. */ }
        }
        if (pointsHere.isEmpty()) {
            Guidance.clear();
            p.message(tr("Aucun repère vérifié ici · relève à nouveau les blocs enregistrés.",
                    "No verified markers here. Record the saved locations again."));
            return;
        }
        Guidance.navigate(p,pointsHere);
    }

    private static void trials(Panel p) {
        // Une demande d'écrasement expire en quittant l'onglet ou le panneau.
        overwrite="";
        p.heading(tr("Comparer deux courbes", "Compare two graphs"));
        p.toggle(tr("Aligner sur P2","Align to P2"),align,()->{
            align=!align;
            result=overwrite="";
            p.message("");
            p.refresh();
        });
        if (align) p.text(tr("Pose P1 à la sortie et P2 à l’entrée. Attends 8 GT (0,4 s). Active l’entrée, puis attends 56 GT (2,8 s). Répète le même signal pour B.",
                "Place P1 at the output and P2 at the input. Wait 8 GT (0.4 s). Turn on the input and wait 56 GT (2.8 s). Repeat the same signal for B."));
        else p.text(tr("La sonde P1 garde les 64 derniers ticks de jeu (3,2 s). Aligne les essais et indique les mêmes conditions. Une seule mesure absente empêche la comparaison.",
                "P1 stores the last 64 game ticks (3.2 s). Align both runs and enter matching conditions. Even one missing reading blocks comparison."));
        p.field(tr("Entrées et conditions d’essai", "Test inputs and conditions"), setup, 80, s -> { setup = s; overwrite = ""; result = ""; p.message(""); });
        p.heading("A  " + stored("A") + "    ·    B  " + stored("B"));
        p.pair(tr("Capturer A", "Capture A"), () -> capture(p, "A"), tr("Capturer B", "Capture B"), () -> capture(p, "B"));
        p.pair(tr("Comparer A et B", "Compare A and B"), () -> compare(p, false),
                tr("Exporter les mesures", "Export readings"), () -> compare(p, true));
        if (!result.isBlank()) p.live(() -> result);
    }

    private static String stored(String label) {
        return book.get(slot(label), "").isEmpty() ? "—" : "✓";
    }

    private static String slot(String label) { return "record." + selected + "." + label; }

    private static void capture(Panel p, String label) {
        var trace = InstrumentTools.trace();
        if (setup.isBlank() || trace.size() < Recording.LENGTH) {
            p.message(tr("Indique les conditions et enregistre au moins 64 GT (3,2 s).", "Enter the test conditions and record at least 64 GT (3.2 s)."));
            return;
        }
        if (!book.get(slot(label), "").isEmpty() && !overwrite.equals(label)) {
            overwrite = label;
            p.message(tr("Clique encore pour remplacer ", "Click again to replace ") + label);
            return;
        }
        Recording recording;
        try {
            recording=align ? Recording.triggered(setup,trace)
                    : new Recording(setup,trace.subList(trace.size()-Recording.LENGTH,trace.size()));
        } catch (IllegalArgumentException ex) {
            p.message(tr("Montée de P2 absente ou incomplète · vérifie les sondes et les 64 GT du relevé.",
                    "Missing or incomplete rising edge on P2. Check both probes and the 64 GT recording."));
            return;
        }
        String encoded=recording.encode();
        if (align && encoded.equals(book.get(slot(label.equals("A") ? "B" : "A"),""))) {
            overwrite="";
            p.message(tr("Même montée sur P2 · déclenche à nouveau l’entrée pour le second essai.",
                    "Both trials use the same rising edge on P2. Trigger the input again for the second trial."));
            return;
        }
        if (Workbench.save(p, slot(label), encoded)) {
            result = "";
            overwrite = "";
            p.refresh();
        }
    }

    private static void compare(Panel p, boolean export) {
        overwrite = "";
        result = "";
        try {
            var a = Recording.read(book.get(slot("A"), ""));
            var b = Recording.read(book.get(slot("B"), ""));
            int first=a.firstDifference(b);
            String summary=a.setup()+" · "+(first==-1 ? tr("Signaux identiques","Matching signals")
                    : tr("Premier écart à +","First difference at +")+first+" GT");
            if (a.aligned()) summary+=tr("\nMontée P1 après P2 · A / B ","\nP1 rise after P2 · A / B ")
                    +offset(a)+" / "+offset(b)+" GT";
            summary+=tr("\nPériode A / B ","\nPeriod A / B ")+period(a)+" / "+period(b)+" GT";
            if (export) {
                String method=a.aligned() ? tr("Chaque essai commence 8 GT avant l’allumage de P2. P2 doit être identique à chaque tick. Si P1 s’allume ensuite, le lien reste à vérifier.",
                        "Each run starts 8 GT before P2 turns on. P2 must match at every tick. If P1 comes on next, check whether P2 really caused it.")
                        : tr("Chaque essai commence au premier échantillon. Les entrées indiquées ne sont pas vérifiées.",
                        "Each trial starts at its first sample. The inputs you entered are not checked.");
                var out=book.export("# P1 · GT, ns, P1"+(a.aligned() ? ", P2" : "")+"\n\n"+summary
                        +"\n\n"+method+"\n\n"+tr("Le premier écart de P1 se compte en ticks depuis le départ. La période va d’un allumage au suivant. ? indique une mesure absente.",
                        "Count game ticks from the start to the first difference on P1. The period is the time between the last two rises. A ? means a reading is missing.")
                        +"\n\n## A\n\n"+a.encode()+"\n\n## B\n\n"+b.encode());
                p.message("config/redstoneengineering-exports/"+out.getFileName());
            } else {
                result=summary;
                p.revealResult();
            }
        } catch (IOException error) {
            p.message(tr("Export refusé · vérifie le dossier et l’espace réservé aux exports.",
                    "Export failed. Check the export folder and remaining quota."));
        } catch (IllegalArgumentException error) {
            p.message(tr("Vérifie les sondes, les conditions, les entrées P2 et les mesures manquantes.",
                    "Check both probes and the test conditions. Look for differences on P2 or missing samples."));
        }
        p.refresh();
    }

    private static String offset(Recording r) {
        int value=r.riseOffset();
        return value<0 ? "?" : Integer.toString(value);
    }

    private static String period(Recording r) {
        long ticks = SignalTrace.analyze(r.samples(), 0).period();
        return ticks > 0 ? Long.toString(ticks) : "?";
    }
}
