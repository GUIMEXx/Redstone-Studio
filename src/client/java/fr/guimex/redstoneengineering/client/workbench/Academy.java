package fr.guimex.redstoneengineering.client.workbench;

import fr.guimex.redstoneengineering.workbench.Course.Lesson;
import fr.guimex.redstoneengineering.workbench.Course;
import fr.guimex.redstoneengineering.workbench.LessonProgress;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;
import static fr.guimex.redstoneengineering.client.workbench.Workbench.book;

/** Les cours sont embarqués. Les packs créés par le joueur sont uniquement des données textuelles. */
public final class Academy {
    private Academy() {}

    private static int preference(String key) {
        try { return Math.clamp(Integer.parseInt(book.get(key,"0")),0,3); }
        catch(NumberFormatException invalid) { return 0; }
    }

    private static int profile=preference("study.profile"), filterMode;
    private static int period=10;
    private static RepeaterDemo.Playback model;
    private static String progress = "";
    private static String packError(String data) {
        try {
            var json = com.google.gson.JsonParser.parseString(data);
            if (json.isJsonObject()) {
                var version = json.getAsJsonObject().get("schema");
                if (version != null && version.isJsonPrimitive() && version.getAsJsonPrimitive().isNumber()
                        && version.getAsDouble() != 1 && (version.getAsDouble()!=2 || !data.contains("\"rules\"")))
                    return tr("Format non reconnu. Utilise la version 1 ou 2. Tes cours sont conservés.",
                            "Unknown format. Use version 1 or 2. Your lessons are safe.");
            }
        } catch (com.google.gson.JsonParseException invalid) {
            return tr("Pack incomplet ou illisible. Copie tout le texte du pack et réessaie.", "Incomplete or unreadable pack. Copy the full pack text and try again.");
        }
        return tr("Pack conservé. Vérifie les champs de chaque cours.", "Pack kept. Check each lesson’s fields.");
    }

    public static String guidance() { return Guidance.status(); }
    public static String status() {
        return progress.isEmpty() ? tr("Cours libre", "Open study") : progress;
    }
    private static String search = "", response = "", transfer = "";
    private static int selected = -1, hints, depth=Math.min(2,preference("study.depth")), delay = 1;
    private static boolean lessonHints=true;
    private static String alternatives="", sum="A OR B", carry="A AND B";
    private static boolean questionStep, filtering, passed;
    private static boolean hintsVisible=true;
    private static final String[] fields = {"", "", "", "", "", "", ""};

    private static String restriction() {
        return tr("Ce serveur masque les indices et les solutions pour tous.",
                "This server hides hints and solutions for everyone.");
    }

    private static boolean allowHelp(Panel p) {
        if (Workbench.hintsAllowed()) return true;
        p.message(restriction());
        p.refresh();
        return false;
    }

    private static List<Lesson> library() throws IOException {
        String path = "/assets/redstoneengineering/courses/" + tr("fr", "en") + ".json";
        try (var stream = Academy.class.getResourceAsStream(path)) {
            if (stream == null) throw new IOException();
            var lessons = new ArrayList<>(Course.parse(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).lessons());
            String extra = book.get("course", "");
            if (!extra.isEmpty()) lessons.addAll(Course.parse(extra).lessons());
            return lessons;
        }
    }

    static void select(Panel p, int index) {
        model = null;
        selected = index;
        passed = false;
        response = "";
        hints = 0;
        if (index >= 0) {
            var key=Integer.toString(index);
            var history=book.list("study.recent");
            history.remove(key);
            history.addFirst(key);
            Workbench.save(p, "study.recent",String.join("\n",history.stream().limit(12).toList()));
            if (profile==0 || book.get("resume","").isEmpty()) Workbench.save(p,"resume",key);
            Workbench.save(p,"study.last",key);
        }
        p.tab(0);
    }

    static void leaveLesson() {
        selected = -1;
        model = null;
        hints=0;
        response="";
        passed=false;
    }

    static void show(Panel p) {
        boolean allowed=Workbench.hintsAllowed();
        if (!allowed) {
            hints=0;
            model=null;
            if (hintsVisible) {
                response="";
                passed=false;
            }
        }
        hintsVisible=allowed;
        List<Lesson> lessons;
        try {
            lessons = library();
        } catch (IOException | RuntimeException error) {
            p.text(tr("Pack illisible. Vérifie les fichiers de cours.", "Can’t read the pack. Check the lesson files."));
            return;
        }
        int complete = 0;
        for (int i = 0; i < lessons.size(); i++) {
            Lesson l = lessons.get(i);
            if (LessonProgress.completed(i,l,book.get("done." + i, ""))) complete++;
        }
        progress = complete + "/" + lessons.size() + tr(" cours", " lessons");
        if (selected >= 0 && selected < lessons.size()) {
            lesson(p, lessons);
            return;
        }
        int tab=p.tabs(tr("Cours", "Lessons"), tr("Créer", "Create"), "Packs");
        if (tab!=0 && !allowed) {
            // Les formulaires et le JSON des deux versions contiennent les corrigés en clair.
            p.text(restriction());
            p.text(tr("Packs conservés. Passe en solo privé pour créer ou échanger des cours.",
                    "Packs kept. Switch to private singleplayer to create or share lessons."));
            p.button(tr("Revoir les cours","Back to lessons"),()->p.tab(0));
            return;
        }
        switch (tab) {
            case 1 -> editor(p);
            case 2 -> packs(p);
            default -> catalogue(p, lessons);
        }
    }

    private static void catalogue(Panel p, List<Lesson> lessons) {
        p.heading(progress + tr(" · cours locaux", " · local lessons"));
        if (!Workbench.hintsAllowed()) p.text(restriction());
        if (selected >= 0) p.button(tr("Créer un cours", "Create lesson"), () -> { select(p,-1); p.tab(1); });
        String[] profiles={tr("Débutant","Beginner"),tr("Intermédiaire","Intermediate"),"Expert",tr("Personnalisé","Custom")};
        p.button(tr("Profil · ","Profile · ")+profiles[profile],()->{
            profile=(profile+1)%profiles.length;
            if (profile<3) depth=profile;
            Workbench.save(p,"study.profile",""+profile);
            Workbench.save(p,"study.depth",""+depth);
            p.refresh();
        });
        String resume = book.get(profile==0?"resume":"study.last", "0");
        int index = resume.matches("[0-9]{1,2}") ? Integer.parseInt(resume) : 0;
        p.pair(tr("Reprendre", "Resume"), () -> select(p, Math.min(index, lessons.size() - 1)),
                tr("Recherche", "Search"), () -> { filtering = !filtering; p.refresh(); });
        if (filtering) {
            p.field(tr("Rechercher", "Search"), search, 45, s -> search = s);
            p.pair(tr("Filtrer", "Filter"), p::refresh, tr("Tout", "All"), () -> { search = ""; p.refresh(); });
        } else if (!search.isBlank()) {
            p.button("×  "+search, () -> { search = ""; p.refresh(); });
        }
        String[] filters={tr("Tous les cours","All lessons"),tr("Favoris","Favorites"),tr("Historique","History")};
        p.button(filters[filterMode]+"  ›",()->{filterMode=(filterMode+1)%3;p.refresh();});
        var favorites=book.list("study.favorites");
        if (filterMode==2) {
            for (String token:book.list("study.recent")) {
                if (!token.matches("[0-9]{1,2}")) continue;
                int item=Integer.parseInt(token);
                if (item<lessons.size()) p.button(lessons.get(item).title(),()->select(p,item));
            }
            return;
        }
        int shown = 0;
        for (int i = 0; i < lessons.size(); i++) {
            var l = lessons.get(i);
            if (filterMode==1 && !favorites.contains(l.title())) continue;
            // La recherche ne doit pas servir à deviner un champ masqué du pack.
            if (!search.isBlank()) {
                String visible=l.title()+" "+l.concept()+" "+l.question();
                if (l.hintsAllowed(Workbench.hintsAllowed())) visible+=" "+l.details()+" "+l.expert()+" "+l.hint();
                if (!ToolSearch.matches(visible,ToolSearch.normalize(search))) continue;
            }
            shown++;
            int item = i;
            String done = LessonProgress.completed(i,l,book.get("done." + i, "")) ? "[x] " : "";
            p.button(done + (i + 1) + " · " + l.title(), () -> select(p, item));
        }
        if (shown == 0) p.text(tr("Aucun cours trouvé. Enlève un filtre ou change de mot.", "No lessons found. Remove a filter or try another word."));
    }

    private static void lesson(Panel p, List<Lesson> lessons) {
        Lesson l = lessons.get(selected);
        int tab = p.tabs(tr("Cours", "Lesson"), "Quiz", tr("Liste", "List"));
        if (tab == 2) { catalogue(p, lessons); return; }
        p.heading((selected + 1) + " · " + l.title());
        if (tab == 1) { quiz(p, lessons, l); return; }
        String[] levels = {tr("Essentiel", "Essential"), tr("Détaillé", "Detailed"), "Expert"};
        if (Workbench.hintsAllowed())
            p.pair(levels[depth]+"  ›", () -> { depth = (depth + 1) % 3; Workbench.save(p,"study.depth",""+depth); p.refresh(); },
                    tr("Catalogue", "Catalogue"), () -> select(p, -1));
        else p.button(tr("Catalogue","Catalogue"),()->select(p,-1));
        var favorites=book.list("study.favorites");
        p.toggle(tr("Favori","Favorite"),favorites.contains(l.title()),()->{
            if (!favorites.remove(l.title())) favorites.add(l.title());
            Workbench.save(p,"study.favorites",String.join("\n",favorites));
            p.refresh();
        });
        p.text(l.concept());
        if (!Workbench.hintsAllowed()) {
            // Les détails constituent le deuxième indice du quiz. Les démonstrations peuvent donner la réponse.
            p.text(restriction());
            return;
        }
        if (depth >= 1) p.text(l.details());
        if (depth == 2) p.text(l.expert());
        if (selected == 4) {
            p.text(tr("À vitesse normale, 20 ticks de jeu (GT) font 1 s. Pour un cycle de N ticks, la période vaut N / 20 secondes et la fréquence 20 / N hertz.",
                    "At normal speed, 20 game ticks (GT) take 1 s. For a cycle of N ticks, the period is N / 20 seconds and the frequency is 20 / N hertz."));
            p.heading(period+" GT · "+String.format(Locale.ROOT,"%.2f Hz",20.0/period));
            p.pair("− 1 GT",()->{period=Math.max(2,period-1);p.refresh();},"+ 1 GT",()->{period=Math.min(200,period+1);p.refresh();});
            p.button(tr("Repérer un changement de signal","Spot a signal change"),()->select(p,8));
        }
        if (selected==3 || selected==1) {
            p.text("A B     XOR   AND\n0 0       0        0\n0 1       1        0\n1 0       1        0\n1 1       0        1");
            p.button(tr("Demi-additionneur","Half adder"),()->select(p,9));
        }
        if (selected==9) {
            p.heading(tr("Réparer le demi-additionneur","Repair the half adder"));
            p.text(tr("Deux entrées A et B. Corrige les sorties pour additionner deux bits.",
                    "Two inputs A and B. Fix both outputs to add two bits."));
            p.field(tr("Somme","Sum"),sum,200,s->sum=s);
            p.field(tr("Retenue","Carry"),carry,200,s->carry=s);
            p.button(tr("Essayer les 4 paires d’entrées","Try all 4 input pairs"),()->{
                if (!allowHelp(p)) return;
                try {
                    int mismatch=Course.halfAdderMismatch(sum,carry);
                    if (mismatch<0) {
                        if (Workbench.save(p,"challenge.halfAdder","4"))
                            p.message(tr("Réussi · les deux sorties donnent les résultats attendus","Success · both outputs match the expected results"));
                    } else p.message(tr("Écart pour AB=","Mismatch for AB=")
                            +fr.guimex.redstoneengineering.lab.Logic.abc(mismatch).substring(0,2)
                            +tr(" · utilise uniquement A et B"," · use only A and B"));
                } catch (IllegalArgumentException invalid) {
                    p.message(tr("Utilise A, B, ET, OU, NON ou XOR.","Use A, B, AND, OR, NOT or XOR."));
                }
            });
        }
        if (selected == 0) {
            p.heading("Simulation · "+delay+" RT · "+(delay*2)+" GT");
            p.text(tr("1 tick redstone (RT) = 2 ticks de jeu (GT) = 0,1 s à 20 TPS.", "1 redstone tick (RT) = 2 game ticks (GT) = 0.1 s at 20 TPS."));
            p.primary(tr("Délai", "Delay") + " · " + delay + " RT", () -> { delay = delay % 4 + 1; p.refresh(); });
            p.text("IN   ┌───────┐\nOUT " + "─".repeat(delay * 2) + "┌───────┐   +" + delay * 2 + " GT");
            p.button(model==null ? tr("Modèle 3D", "3D model") : tr("Masquer le modèle","Hide model"), () -> {
                model=model==null ? new RepeaterDemo.Playback() : null;
                p.refresh();
            });
            var demo=model;
            if (demo!=null) {
                p.custom(new RepeaterDemo(p.contentWidth(),delay,demo));
                p.pair(demo.playing() ? "Pause" : tr("Animer","Play"), () -> { demo.toggle(); p.refresh(); },
                        "+1 GT", () -> { demo.step(); p.refresh(); });
                p.button(tr("Pivoter de 90°","Rotate 90°"),demo::rotate);
                p.text(tr("Au ralenti · IN = entrée, OUT = sortie. Un répéteur verrouillé garde sa sortie.",
                        "Slow motion · IN = input, OUT = output. A locked repeater holds its output."));
            }
            p.heading(tr("Défi · régler un répéteur sur 3 RT","Challenge · set a repeater to 3 RT"));
            p.button(tr("Vérifier la cible · 3 RT", "Check target · 3 RT"), () -> {
                var mc = Minecraft.getInstance();
                var level = mc.level;
                var server = mc.getSingleplayerServer();
                boolean ok = fr.guimex.redstoneengineering.core.Permissions.allowed(
                        fr.guimex.redstoneengineering.core.Permissions.Right.MEASURE) && level != null && server != null && !server.isPublished()
                        && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                        && level.getBlockState(hit.getBlockPos()).getOptionalValue(RepeaterBlock.DELAY).orElse(0) == 3;
                if (ok) Workbench.save(p, "challenge.repeater", "3");
                p.message(ok ? tr("Défi réussi", "Challenge passed") : tr("En solo, vise un répéteur réglé sur 3 RT (0,3 s).", "In singleplayer, aim at a repeater set to 3 RT (0.3 s)."));
            });
            Guidance.lesson(p);
            if (depth>0) {
                p.heading(tr("Défi libre · retard de 0,3 s (6 GT)","Challenge · 6 GT delay (0.3 s)"));
                p.text(tr("Pose P1 à l’entrée et P2 à la sortie. Allume puis éteins le levier. P2 doit suivre les deux changements avec 0,3 s de retard (6 GT).",
                        "Place P1 at the input and P2 at the output. Turn the lever on and off. P2 should follow both changes 0.3 s (6 GT) later."));
                p.button(tr("Tester la dernière impulsion","Check last pulse"), () -> {
                    var data=fr.guimex.redstoneengineering.client.instruments.InstrumentTools.trace();
                    switch (fr.guimex.redstoneengineering.instruments.PulseCheck.sixTicks(data)) {
                        case INCOMPLETE -> p.message(tr("Impulsion incomplète. Vérifie P1 et P2 puis actionne le levier.",
                                "Incomplete pulse. Check P1 and P2, then flip the lever."));
                        case DIFFERENT -> p.message(tr("Écart de délai. Vise 0,3 s (6 GT) sur les deux fronts.",
                                "Check both edges. Each should be delayed by 6 GT (0.3 s)."));
                        case MATCH -> {
                            if (book.put("challenge.pulse","6")) p.message(tr("Réussi · allumage et extinction retardés de 6 GT","Success · both on and off signals delayed by 6 GT"));
                            else p.message(tr("Défi réussi · sauvegarde impossible","Challenge passed · save failed"));
                        }
                    }
                });
            }
        }
    }

    private static void quiz(Panel p, List<Lesson> lessons, Lesson l) {
        p.field(l.question(), response, 60, s -> { response = s; passed = false; p.message(""); });
        Runnable check=() -> {
            passed = l.accepts(response);
            if (passed) {
                if (Workbench.save(p, "done." + selected, LessonProgress.key(selected,l)))
                    p.message(tr("Bonne réponse ! Progression enregistrée.","Correct! Progress saved."));
            }
            else if (l.hintsAllowed(Workbench.hintsAllowed())) {
                hints = Math.max(1, hints);
                p.message(tr("Réessaie avec l’indice.", "Try the hint."));
            } else p.message(tr("Pas encore. Vérifie ta réponse et réessaie.", "Not quite. Check your answer and try again."));
            p.refresh();
        };
        if (l.hintsAllowed(Workbench.hintsAllowed())) {
            p.pair(tr("Vérifier", "Check"), check, tr("Indice", "Hint"), () -> {
                if (!allowHelp(p)) return;
                hints = Math.min(2, hints + 1);
                p.refresh();
            });
        } else {
            p.button(tr("Vérifier","Check"),check);
            p.text(Workbench.hintsAllowed()?tr("Indices désactivés pour ce quiz.","Hints disabled for this quiz."):restriction());
        }
        p.live(() -> passed ? tr("Bonne réponse !", "Correct!") : "");
        if (hints > 0) p.live(() -> l.hintsAllowed(Workbench.hintsAllowed())?l.hint():"");
        if (hints > 1) p.live(() -> l.hintsAllowed(Workbench.hintsAllowed())?l.details():"");
        if (l.hintsAllowed(Workbench.hintsAllowed()) && hints>0 && selected==3) p.button(tr("Revoir le demi-additionneur","Review half adder"),()->{
            if (allowHelp(p)) select(p,9);
        });
        if (selected + 1 < lessons.size()) p.primary(tr("Cours suivant", "Next lesson"), () -> select(p, selected + 1));
    }

    private static void editor(Panel p) {
        p.heading(questionStep ? "2 / 2   ·   Quiz" : tr("1 / 2   ·   Cours", "1 / 2   ·   Lesson"));
        String[] labels = {tr("Titre", "Title"), "Introduction", tr("Expérience", "Experiment"), tr("Pour aller plus loin","Going further"),
                "Question", tr("Indice", "Hint"), tr("Réponse", "Answer")};
        for (int i = questionStep ? 4 : 0; i < (questionStep ? fields.length : 4); i++) {
            int k = i;
            p.field(labels[i], fields[i], i == 0 ? 48 : i == 6 ? 60 : 400, s -> { fields[k] = s; p.message(""); });
        }
        p.button(questionStep ? tr("‹ Revoir le cours", "‹ Edit lesson") : tr("Préparer le quiz ›", "Prepare quiz ›"),
                () -> { questionStep = !questionStep; p.top(); });
        if (!questionStep) return;
        p.toggle(tr("Indices du quiz","Quiz hints"),lessonHints,()->{lessonHints=!lessonHints;p.refresh();});
        p.field(tr("Autres réponses acceptées · sépare-les par un point-virgule","Other accepted answers · separate with semicolons"),alternatives,487,s->alternatives=s);
        p.primary(tr("Ajouter au pack personnel", "Add to personal pack"), () -> {
            if (!allowHelp(p)) return;
            try {
                var other=alternatives.isBlank()?List.<String>of():
                        java.util.Arrays.stream(alternatives.split(";",-1)).map(answer->answer.strip()).toList();
                var rules=lessonHints && other.isEmpty()?null:new Course.Rules(lessonHints,other);
                var lesson = new Lesson(fields[0], fields[1], fields[2], fields[3], fields[4], fields[5], fields[6],rules);
                String previous = book.get("course", "");
                var pack = new ArrayList<Lesson>();
                if (!previous.isEmpty()) pack.addAll(Course.parse(previous).lessons());
                pack.add(lesson);
                if (Workbench.save(p, "course", new Course(Course.format(pack), pack).encode())) {
                    java.util.Arrays.fill(fields, "");
                    lessonHints=true; alternatives="";
                    questionStep = false;
                    search = "";
                    select(p, -1);
                }
            } catch (RuntimeException error) { p.message(tr("Vérifie chaque champ. Limites · 24 cours et 8 autres réponses de 60 caractères chacune.", "Check each field. Limits · 24 lessons and 8 alternative answers of up to 60 characters each.")); }
        });
    }

    private static void packs(Panel p) {
        // La confirmation expire dès que ces boutons quittent l’écran.
        String[] pending = {""};
        p.field(tr("Texte du pack · copie ou colle tout le contenu (JSON)", "Lesson pack · copy or paste the full text (JSON)"), transfer, 65536, s -> { transfer = s; pending[0] = ""; p.message(""); });
        p.pair(tr("Charger pour copier", "Load for copy"), () -> {
                    if (!allowHelp(p)) return;
                    transfer = book.get("course", "");
                    pending[0] = "";
                    p.refresh();
                    p.message(transfer.isEmpty() ? tr("Aucun pack enregistré.", "No saved pack.")
                            : tr("Pack actuel chargé. Copie le texte du champ.", "Current pack loaded. Copy the text from the field."));
                },
                tr("Remplacer le pack", "Replace pack"), () -> {
                    if (!allowHelp(p)) return;
                    try {
                        String checked = Course.parse(transfer).encode();
                        String original = book.get("course", "");
                        String replacement = original + "\0" + checked;
                        if (!original.isEmpty() && !replacement.equals(pending[0])) {
                            pending[0] = replacement;
                            p.message(tr("Clique encore pour remplacer. Le mod sauvegardera le pack actuel.",
                                    "Click again to replace. The current pack will be backed up."));
                            return;
                        }
                        pending[0] = "";
                        if (book.putWithPrevious("course", "course.previous", checked)) select(p, -1);
                        else p.message(tr("Échec de sauvegarde. Vérifie le dossier du jeu et réessaie.",
                                "Save failed. Check the game folder and try again."));
                    } catch (RuntimeException error) {
                        pending[0] = "";
                        p.message(packError(transfer));
                    }
                });
        if (!book.get("course.previous", "").isEmpty()) {
            p.button(tr("Afficher le pack précédent", "Show previous pack"), () -> {
                if (!allowHelp(p)) return;
                transfer = book.get("course.previous", "");
                pending[0] = "";
                p.refresh();
                p.message(tr("Pack précédent chargé dans le champ. Pack actif inchangé.",
                        "Previous pack loaded into the field. Active pack unchanged."));
            });
        }
    }
}
