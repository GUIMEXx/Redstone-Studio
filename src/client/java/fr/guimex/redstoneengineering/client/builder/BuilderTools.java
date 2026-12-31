package fr.guimex.redstoneengineering.client.builder;

import java.util.Objects;
import fr.guimex.redstoneengineering.builder.BuilderServer.Request;
import fr.guimex.redstoneengineering.builder.BuilderServer.Tool;
import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.builder.BusLibrary;
import fr.guimex.redstoneengineering.builder.ProgressiveBus;
import fr.guimex.redstoneengineering.builder.ProgressiveBus.Action;
import fr.guimex.redstoneengineering.builder.Stencil;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.workbench.Notebook;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

import java.util.List;

import static fr.guimex.redstoneengineering.client.builder.DiodeControls.*;
import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Repères et éditions de zone avec confirmation. Les automatismes règlent les poses vanilla suivantes. */
public final class BuilderTools {
    private static BlockPos a, b;
    private static List<BuilderServer.@NonNull Ghost> ghosts = List.of();
    private static DyeColor dye = DyeColor.BLUE, favorite = DyeColor.BLUE;
    private static BusSettings busSettings=new BusSettings();
    private static int width = 2;
    private static boolean exact;
    private static String report = "", bits = "";
    private static Request pending;
    private static List<BuilderServer.Contact> contacts=List.of();
    private static int contactIndex;
    private static boolean acknowledged;
    private static final java.util.Set<BuilderServer.Contact> approved=new java.util.HashSet<>();
    private static java.util.Set<BlockPos> blocked=java.util.Set.of();
    private static long token, rights;
    private static volatile long revision;
    private static Runnable resume;
    private static boolean searching,retryAuto;
    private static String details="";
    private static int previewTick;
    private static final Notebook library = new Notebook(FabricLoader.getInstance().getConfigDir().resolve("re-templates.json"));
    private static int slot = 1, turns, columns = 1, rows = 1;
    private static String name = "1", input = "A", outputLabel = "B";
    private static boolean mirror, overwrite;
    private static View view;
    private static BlockPos via;
    private static BuilderServer.Exclusion avoid;
    private static int lane, priority;

    private record View(BlockPos first, BlockPos second, boolean target, float yaw, float pitch) {}

    private BuilderTools() {}

    public static void register() {
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((_, _) -> leave());
        ClientPlayConnectionEvents.DISCONNECT.register((_, _) -> leave());
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            DiodeControls.tick(client);
            var stage=ProgressiveBus.status();
            if (stage!=lastStage) {
                var oldStage=lastStage;
                lastStage=stage;
                if ((stage==null || oldStage==null || stage.phase()!=oldStage.phase() || stage.paused()!=oldStage.paused()
                        || stage.speed()!=oldStage.speed()) && client.gui.screen() instanceof Panel current) current.refresh();
            }
            if (searching && rights!=Permissions.revision()) {
                clear();
                report=tr("Tes droits ont changé. Relance le calcul.","Your permissions changed. Calculate again.");
                if (client.gui.screen() instanceof Panel current) current.refresh();
            }
            if (resume!=null) {
                var next=resume;
                resume=null;
                next.run();
            }
            var player = client.player;
            if (pending==null && !ghosts.isEmpty() && (rights!=Permissions.revision()
                    || player==null || !privateCreative(client) || player.tickCount-previewTick>600)) clear();
            if (pending != null && (rights != Permissions.revision()
                    || !(pending.tool() == Tool.SURVIVAL ? survival(client) : privateCreative(client))
                    || player == null || player.tickCount - previewTick > 600)) {
                clear();
                report = tr("Aperçu expiré. Crée un nouvel aperçu.", "Preview expired. Create a new one.");
                if (client.gui.screen() instanceof Panel current) current.refresh();
            }
            BuilderPreview.draw(client, a, b, ghosts);
        });
    }

    private static long editing;
    private static void leave() {
        editing=0;
        a = b = null;
        via = null;
        avoid = null;
        lane = priority = 0;
        busSettings=new BusSettings();
        view = null;
        exact = false;
        DiodeControls.leave();
        clear();
    }

    private static boolean survival(Minecraft client) {
        var server = client.getSingleplayerServer();
        var mode=client.gameMode;
        return server != null && !server.isPublished() && mode != null
                && mode.getPlayerMode() == net.minecraft.world.level.GameType.SURVIVAL;
    }

    public static void action(String tool, boolean secondary) {
        var client = Minecraft.getInstance();
        var currentPlayer=client.player;
        if (client.gui.screen() != null || client.gui.overlay() != null || !client.isWindowActive()
                || currentPlayer == null || !currentPlayer.isAlive() || client.level == null) return;
        switch (tool) {
            case "selection" -> mark(null, !secondary);
            case "repeater", "comparator" -> {
                if (secondary) {
                    clear();
                    cycle(tool.equals("repeater"));
                }
                else toggle(tool.equals("repeater"));
            }
        }
    }

    public static String status() {
        var preset = DiodeControls.status();
        if (a == null) return preset;
        return (b == null ? "A" : routeLabel()) + (preset.isEmpty() ? "" : " · " + preset);
    }

    private static String initialMode="";
    private static int activeBits;
    static int routeBits() { return activeBits==0?busSettings.bits():activeBits; }

    static String routeLabel() { return busSettings.outputC()==null?"A → B":"A → B + C"; }

    static String selectionSummary() {
        if (a == null) return b == null ? tr("Fixer A", "Set A") : "B ✓ · A ?";
        if (b == null) return "A ✓ · B ?";
        return (busSettings.outputC()==null?"A ✓ B ✓ · ":"A ✓ B ✓ C ✓ · ") + (1 + Math.abs(a.getX()-b.getX())) + "×"
                + (1 + Math.abs(a.getY()-b.getY())) + "×" + (1 + Math.abs(a.getZ()-b.getZ()));
    }

    static boolean blockSelection() { return exact; }
    static int templateSlot() { return slot; }
    static int rotation() { return turns * 90; }
    static boolean mirrored() { return mirror; }
    static String templateName() {
        var data = library.get(key(), "");
        if (data.isBlank()) return tr("vide", "empty");
        try { return Stencil.decode(data).name(); }
        catch (RuntimeException invalid) { return tr("illisible", "unreadable"); }
    }

    static void changeSelection() {
        exact = !exact;
        a = b = null;
        busSettings.clearCopy();
        clear();
    }

    static void changeSlot(int steps) {
        slot = 1 + Math.floorMod(slot - 1 + steps, 12);
        clear();
    }

    static void rotateTemplate() {
        turns = (turns + 1) % 4;
        clear();
    }

    static void stopOutputs() { busSettings.pickingOutputs=false; }

    static boolean outputClick(boolean add) {
        if (!busSettings.pickingOutputs) return false;
        if (add) notice(busSettings.addOutput(a,b)+tr(" · Gauche pour finir"," · Left to finish"));
        else {
            stopOutputs();
            notice("");
            Workbench.wrenchSettings(true,0);
        }
        return true;
    }

    static void wrenchOutput(int bits) {
        if (a==null || b==null || exact) {
            notice(tr("Fixe A et B en mode Dessus avant C.","Set A and B in Top mode before C."));
            return;
        }
        if (!Permissions.allowed(Permissions.Right.MEASURE)) {
            notice(tr("Active les mesures pour choisir C.","Enable measurements to choose C."));
            return;
        }
        String error=busSettings.chooseC(a,b,true);
        if (!error.isEmpty()) { notice(error);return; }
        clear();
        var c=busSettings.outputC();
        notice(c==null?tr("Sortie C retirée.","Output C cleared."):"C · "+label(c));
        if (c!=null && bits>0) {
            width=bits;
            lane=0;
            busSettings.width(bits);
            Workbench.wrenchSettings(true,0);
            if (Minecraft.getInstance().gui.screen() instanceof Panel panel) planBus(panel,bits,false);
        }
    }

    static void routeStart() {
        if (exact) changeSelection();
        mark(null, true);
    }

    /** Le clic de départ ne peut pas confirmer le lot qu’il vient de préparer. */
    public static void wrenchPreview(Panel panel, boolean route, int bits) {
        if (exact) changeSelection();
        long before = revision;
        mark(panel, !route);
        if (before == revision) return;
        if (route && bits > 0) { width = bits; lane = 0; }
        if (route) {
            busSettings.width(Math.max(1,bits));
            planBus(panel,bits==0?1:bits,false);
        } else send(panel,Tool.COPY,false);
    }

    static void clear() {
        resume=null;
        activeBits=0;
        initialMode="";
        stats=null;
        expandedReport=false;
        retryAuto=false;
        details="";
        searching=false;
        ghosts = List.of();
        contacts=List.of();
        contactIndex=0;
        acknowledged=false;
        approved.clear();
        blocked=java.util.Set.of();
        report = "";
        overwrite = false;
        pending = null;
        token = 0;
        revision++;
    }

    public static void build(Panel p) {
        if (survival(Minecraft.getInstance())) {
            p.heading(tr("Survie · poser 1 poudre", "Survival · place 1 dust"));
            if (!report.isEmpty()) p.text(report);
            if (pending != null && pending.tool() == Tool.SURVIVAL) {
                p.pair(tr("Confirmer", "Confirm"), () -> send(p, Tool.SURVIVAL, true),
                        tr("Abandonner", "Discard"), () -> refresh(p));
            } else {
                p.text(tr("Tiens la poudre en main principale. Vise le dessus du bloc. Coût si la pose réussit · 1 poudre.",
                        "Hold dust in your main hand. Aim at the top of a block. Cost on success · 1 dust."));
                p.primary(tr("Voir avant de poser", "Preview placement"), () -> {
                    var support = target();
                    if (support == null) { p.message(tr("Vise le bloc qui portera la poudre.", "Aim at the block that will hold the dust.")); return; }
                    a = support.above();
                    b = null;
                    send(p, Tool.SURVIVAL, false);
                });
            }
            return;
        }
        switch (p.tabs(tr("Zone", "Area"), "Diodes", tr("Teinte", "Dye"), "Copies", "ROM")) {
            case 0 -> selection(p, true);
            case 1 -> diodes(p);
            case 2 -> palette(p);
            case 3 -> library(p);
            case 4 -> levers(p);
        }
    }

    private static void diodes(Panel p) {
        p.live(() -> DiodeControls.status().isEmpty() ? tr("Auto · arrêt", "Auto · off") : DiodeControls.status());
        p.toggle(tr("Répéteur", "Repeater"), enabled(true), () -> toggle(true));
        p.toggle(tr("Comparateur", "Comparator"), enabled(false), () -> toggle(false));
        p.pair(tr("Délai", "Delay") + " · " + delay + " RT", () -> { cycle(true); refresh(p); },
                mode(), () -> { cycle(false); refresh(p); });
        p.toggle(tr("Verrouiller la sortie", "Lock output"), locked, () -> { locked = !locked; changed(); refresh(p); });
        p.pair(tr("Copier le réglage", "Copy setting"), () -> sample(p),
                tr("Sortie", "Output") + " · " + BuilderServer.direction(output, tr("fr", "en").equals("fr")),
                () -> { output = output.getClockWise(); changed(); refresh(p); });
        p.text(delay+" RT = "+(delay*2)+tr(" ticks de jeu (GT).", " game ticks."));
        p.text(tr("Auto règle les prochaines poses. Si le sens est libre, vise dans la direction voulue.",
                "Auto sets up your next placements. If direction is unlocked, aim where you want the output to point."));
        p.heading(tr("Sur la zone A → B", "Across A → B"));
        pair(p, tr("Poser des répéteurs", "Place repeaters"), Tool.REPEATER, tr("Orienter", "Orient"), Tool.ROTATE);
        pair(p, tr("Régler les délais", "Set delays"), Tool.TUNE, tr("Choisir les modes", "Set modes"), Tool.MODE);
        p.text(tr("Vise une case vide ou de la poudre. Vérifie le sens de la sortie avant la pose.", "Aim at an empty cell or dust. Check the output direction before placing."));
    }

    private static final java.util.regex.Pattern BLOCK_NAME=java.util.regex.Pattern.compile("block[.][a-z0-9_-]+[.][a-z0-9_/-]+");

    static String dyeName(DyeColor color) {
        return net.minecraft.network.chat.Component.translatable("color.minecraft."+color.getName()).getString();
    }

    private static void palette(Panel p) {
        p.heading(tr("Couleur des supports", "Support color"));
        p.text(tr("Choisis « Bloc visé » pour la laine, le béton ou le verre coloré.",
                "Use “Target block” for wool, concrete or stained glass."));
        p.pair(dyeName(dye), () -> { dye = DyeColor.values()[(dye.ordinal() + 1) % 16]; refresh(p); },
                tr("Recolorer", "Recolor"), () -> send(p, Tool.COLOR, false));
        p.pair(tr("Ajouter aux favoris", "Add to favorites"), () -> { favorite = dye; refresh(p); },
                "★ " + dyeName(favorite), () -> { dye = favorite; refresh(p); });
        p.heading(tr("Supports de laine", "Wool supports"));
        p.text(tr("Marque deux cases vides A et B. Pour une surface plane, garde la même hauteur. Pour des marches, aligne X ou Z.",
                "Mark empty cells A and B. Keep them level for a flat surface. Match X or Z for stairs."));
        pair(p, tr("Plan", "Plane"), Tool.PLANE, tr("Ligne / escalier", "Line / steps"), Tool.STEPS);
    }

    private static void levers(Panel p) {
        p.heading(tr("ROM physique · leviers", "Physical ROM · levers"));
        p.text(tr("Coupe l’horloge avant de confirmer. Chaque levier peut activer le circuit. Choisis Bloc visé puis deux coins A et B du rectangle de leviers au sol. Commence en A par le bit le plus fort. Avance vers B sur X puis sur Z.",
                "Stop the clock before confirming. Any lever can power the circuit. Pick Target block, then mark opposite corners A and B of the floor levers. Start with the highest bit at A. Move toward B along X, then Z."));
        p.field(tr("Suite de 0 et de 1 · 16 max.", "Enter up to 16 zeros and ones"), bits, 16, value -> {
            bits = value;
            clear();
        });
        p.button(tr("Prévisualiser les leviers", "Preview levers"), () -> send(p, Tool.WORD, false));
    }

    private static String key() { return "slice." + slot; }

    /** Lecture des tranches locales par le laboratoire. Une tranche absente ou corrompue est refusée. */
    public static Stencil readSlice(int number) {
        if (number < 1 || number > 12 || !Permissions.allowed(Permissions.Right.LAB))
            throw new IllegalArgumentException("LAB · 1…12");
        try {
            return Stencil.decode(library.get("slice." + number, ""));
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException(tr("Aucune copie lisible ici.", "No readable copy in this slot."));
        }
    }

    /** Écriture locale sans remplacement. Toute pose demandera encore une confirmation du serveur. */
    public static boolean saveNewSlice(int number, Stencil part) {
        if (number < 1 || number > 12 || !Permissions.allowed(Permissions.Right.LAB)) return false;
        var target = "slice." + number;
        if (!library.get(target, "").isEmpty()) return false;
        String encoded = part.encode();
        return Stencil.decode(encoded).equals(part) && library.put(target, encoded);
    }

    private static void library(Panel p) {
        p.heading(tr("Mes copies · fils et relais", "My copies · wires and relays"));
        p.button(tr("Emplacement ", "Slot ") + slot + " / 12", () -> {
            slot = slot % 12 + 1;
            refresh(p);
        });
        var saved = library.get(key(), "");
        if (saved.isBlank()) p.text(tr("Vide · choisis une couche de A à B.", "Empty · select one layer from A to B."));
        else {
            try {
                var s = Stencil.decode(saved);
                p.text(s.name() + " · v" + s.version() + " · " + s.width() + " × " + s.depth() + " · "
                        + s.input() + " → " + s.output() + tr(" · cumul ", " · total ") + s.delaySum() + " RT");
            } catch (RuntimeException invalid) {
                p.text(tr("Copie illisible. Cette case reste protégée.", "Can’t read this copy. Slot locked to protect it."));
                return;
            }
        }
        p.field(tr("Nom de la copie", "Copy name"), name, 32, text -> { name = text; clear(); });
        p.field(tr("Entrée", "Input"), input, 32, text -> { input = text; clear(); });
        p.field(tr("Sortie", "Output"), outputLabel, 32, text -> { outputLabel = text; clear(); });
        p.button(overwrite ? tr("Confirmer le remplacement", "Confirm overwrite") : tr("Enregistrer A → B", "Save A → B"), () -> {
            if (!saved.isBlank() && !overwrite) {
                clear();
                overwrite = true;
                p.refresh();
            } else send(p, Tool.SAVE, false);
        });
        if (saved.isBlank()) return;
        p.text(tr("La copie part de A vers +X et +Z. Laisse un bloc entre les copies.", "Copies start at A toward +X and +Z, one block apart."));
        p.pair("↻ " + turns * 90 + "°", () -> { turns = (turns + 1) % 4; refresh(p); },
                tr("Miroir X ", "Mirror X ") + (mirror ? "✓" : "—"), () -> { mirror = !mirror; refresh(p); });
        p.pair("X × " + columns, () -> { columns = columns % 4 + 1; refresh(p); },
                "Z × " + rows, () -> { rows = rows % 4 + 1; refresh(p); });
        p.button(tr("Prévisualiser la copie", "Preview copy"), () -> send(p, Tool.COPY, false));
    }

    private static boolean save(String data) {
        try {
            var slice = Stencil.decode(data);
            return library.put(key(), new Stencil(slice.version(), slice.width(), slice.depth(), name, input, outputLabel,
                    slice.cells()).encode());
        } catch (RuntimeException invalid) {
            return false;
        }
    }

    private static ProgressiveBus.Status lastStage;

    private static void command(long id,Action action) {
        var server=Minecraft.getInstance().getSingleplayerServer();
        if (server!=null) server.execute(()->ProgressiveBus.control(server,id,action));
    }

    private static boolean showBuildDetails;

    private static String progress() {
        var job=ProgressiveBus.status();
        if (job==null) return "";
        String phase=switch(job.phase()) {
            case RECOVER -> tr("Construction sauvegardée","Saved build");
            case RESTORE_READY -> tr("Vérifié","Checked");
            case RESTORE -> tr("Retrait des blocs","Removing blocks");
            case PLAN -> job.totalWrites()==job.cells()?tr("Vérification","Checking"):tr("Calcul","Planning");
            case READY -> tr("Prêt","Ready");
            case BUILD -> tr("Construction en cours","Building");
            case VERIFY -> tr("Contrôle","Checking");
            case DONE -> tr("Terminé","Finished");
            case STOPPED -> tr("Arrêté","Stopped");
        };
        String state=job.paused()?tr("En pause","Paused"):phase;
        String placed=job.writes()+tr(" blocs posés"," blocks placed");
        return switch(job.phase()) {
            case BUILD -> state+" · "+(100L*job.writes()/Math.max(1,job.totalWrites()))+" % · "
                    +job.writes()+" / "+job.totalWrites()+tr(" blocs"," blocks");
            case RECOVER, RESTORE_READY, DONE -> state+" · "+placed;
            case RESTORE -> state+" · "+job.writes()+tr(" blocs restants"," blocks left");
            default -> state;
        };
    }

    private static void chantier(Panel p,ProgressiveBus.Status job) {
        p.heading(tr("Construction du bus","Bus construction"));
        p.live(BuilderTools::progress);
        if (job.phase()==ProgressiveBus.Phase.BUILD)
            p.progress(()->{
                var current=ProgressiveBus.status();
                if (current==null || current.id()!=job.id()) return 0;
                if (current.phase()==ProgressiveBus.Phase.VERIFY || current.phase()==ProgressiveBus.Phase.DONE) return 100;
                return (int)(100L*current.writes()/Math.max(1,current.totalWrites()));
            });
        long id=job.id();
        p.button(showBuildDetails?tr("Masquer les détails","Hide details"):tr("Détails","Details"),
                ()->{ showBuildDetails=!showBuildDetails; p.refresh(); });
        if (showBuildDetails) {
            p.text(job.route());
            p.text(job.speed()+tr(" blocs/tick"," blocks/tick"));
            if (job.delay()>0) p.text(tr("Délai du signal · ","Signal delay · ")+job.delay()+" RT");
        }
        if (job.active() && !job.message().isEmpty()) p.text(job.message());
        if (!job.active()) {
            if (!job.message().isEmpty()) p.text(job.message());
            p.button(tr("Fermer le bilan","Close summary"),()->command(id,Action.CLOSE));
            return;
        }
        if (job.phase()==ProgressiveBus.Phase.RECOVER) {
            p.primary(tr("Vérifier avant reprise","Check before resuming"),()->command(id,Action.CHECK));
            if (job.writes()>0) p.button(tr("Vérifier avant retrait","Check before removal"),()->command(id,Action.REVIEW_RESTORE));
            p.button(tr("Garder les blocs sans reprendre","Keep blocks and discard progress"),()->command(id,Action.CANCEL));
            return;
        }
        if (job.phase()==ProgressiveBus.Phase.RESTORE_READY) {
            p.text(tr("Retirer les blocs posés par le mod ?","Remove the blocks placed by the mod?"));
            p.primary(tr("Retirer ces blocs","Remove these blocks"),()->command(id,Action.RESTORE));
        } else if (job.phase()==ProgressiveBus.Phase.READY) {
            if (job.power()>0) p.text(tr("Signal prévu en sortie · ","Expected output strength · ")+job.power()
                    +tr(" pour une entrée de 15."," with an input of 15."));
            p.primary(tr("Confirmer la construction","Confirm construction"),()->command(id,Action.CONFIRM));
        } else p.button(job.paused()?tr("Reprendre","Resume"):tr("Pause","Pause"),
                ()->command(id,job.paused()?Action.RESUME:Action.PAUSE));
        p.button(tr("Vitesse · ","Speed · ")+switch(job.speed()) {
            case 16 -> tr("Très lente","Very slow");
            case 32 -> tr("Lente","Slow");
            case 64 -> tr("Normale","Normal");
            case 128 -> tr("Rapide","Fast");
            default -> job.speed()+tr(" blocs/tick"," blocks/tick");
        },()->command(id,Action.SPEED));
        if (stopping==id) {
            p.text(tr("Arrêter et garder les blocs déjà posés ?","Stop and keep the blocks already placed?"));
            p.pair(tr("Confirmer","Confirm"),()->{stopping=-1;command(id,Action.CANCEL);},
                    tr("Retour","Back"),()->{stopping=-1;p.refresh();});
        } else p.button(tr("Arrêter et garder les blocs","Stop and keep blocks"),()->{
            stopping=id;
            if (!job.paused()) command(id,Action.PAUSE);
            p.refresh();
        });
        if (job.phase()==ProgressiveBus.Phase.BUILD && job.cells()==job.totalWrites() && job.paused())
            p.button(tr("Annuler et restaurer","Cancel and restore"),()->command(id,Action.REVIEW_RESTORE));
        if (job.phase()==ProgressiveBus.Phase.BUILD)
            p.text(tr("Après l’arrêt, utilise Annuler pour retirer les blocs.",
                    "After stopping, use Undo to remove the blocks."));
    }

    private static BuilderServer.RouteStats stats;
    private static boolean expandedReport;
    private static long stopping=-1;
    static BusSettings settings() { return busSettings; }
    static String points() { return (a==null?"A –":"A ✓")+(b==null?"  B –":"  B ✓")+(busSettings.outputC()==null?"  C –":"  C ✓"); }

    private static String range(int low,int high) { return low==high?""+low:low+"–"+high; }

    private static void summary(Panel p) {
        var cfg=pending.options().bus();
        int rise=pending.b().getY()-pending.a().getY();
        String type=stats.glass()>0?tr("Montée en verre","Glass climb"):rise>0?tr("Montée","Climb"):
                rise<0?tr("Descente","Descent"):tr("Horizontal","Horizontal");
        p.heading(type+" · "+cfg.width()+(cfg.width()==1?" bit":" bits"));
        p.text(stats.blocks()+tr(" blocs · "," blocks · ")+stats.repeaters()+tr(" répéteurs"," repeaters"));
        p.text(tr("Délai · ","Delay · ")+range(stats.low(),stats.high())+" RT");
        p.text(tr("Sortie estimée · ","Estimated output · ")+range(stats.minPower(),stats.maxPower())+"/15");
        if (cfg.width()>1 || cfg.branch()!=null)
            p.text(cfg.branch()==null && !cfg.sync() && cfg.mode()!=fr.guimex.redstoneengineering.builder.BusPlanner.Mode.SYNC
                    ?tr("Synchronisation désactivée","Sync off"):
                    cfg.branch()!=null && cfg.copy().independent()?tr("Synchronisés par sortie","Synced by output"):
                    stats.low()==stats.high()?tr("Bits synchronisés","Bits in sync"):tr("Délais différents","Different delays"));
        if (cfg.branch()!=null) p.text(cfg.copy().mapping(cfg.width()));
        p.button((expandedReport?"− ":"+ ")+BusSettings.text("details"),()->{expandedReport=!expandedReport;p.refresh();});
        if (expandedReport) {
            p.text(report);
            if (!details.isEmpty() && contacts.isEmpty()) copyDetails(p);
        }
        if (contacts.isEmpty()) {
            p.primary(BusSettings.text("build"),()->{if (pending!=null) send(p,Tool.BUS,true);});
            p.pair(tr("Modifier","Edit"),()->{clear();p.tab(0);},tr("Abandonner","Discard"),()->{clear();p.tab(2);});
        }
    }

    public static void routes(Panel p) {
        var job=ProgressiveBus.status();
        if (job!=null) { chantier(p,job); return; }
        if (searching || pending!=null || !details.isEmpty()) { selection(p,false);return; }
        if (!report.isEmpty() && !ghosts.isEmpty()) { selection(p,false);return; }
        switch (p.tabs("Bus",tr("Trajet","Path"),tr("Zone","Area"))) {
            case 0 -> bus(p);
            case 1 -> {
                p.heading(tr("Séparer les fils", "Keep wires apart"));
                p.text(tr("Vise les blocs sous les fils. De A à B, le tracé suit les marches et évite les obstacles et les fils voisins.",
                        "Aim at the blocks under the wires. The route from A to B follows steps and avoids obstacles and nearby wires."));
                p.primary(tr("Tracer en 3D","Route in 3D"),()->planBus(p,1,false));
                p.button(tr("Comparer les trajets X et Z", "Compare X and Z paths"), () -> send(p, Tool.ROUTE, false));
                p.button(tr("Priorité · ", "Priority · ") + (priority == 0 ? "Auto" : priority == 1 ? "X" : "Z"),
                        () -> { priority = (priority + 1) % 3; refresh(p); });
                p.pair(tr("Passer par le bloc visé", "Go through target"), () -> {
                    var pos = target();
                    if (pos == null) { p.message(tr("Vise le bloc qui portera la poudre.", "Aim at the block that will hold the dust.")); return; }
                    via = pos.above();
                    refresh(p);
                }, tr("Retirer le passage", "Clear waypoint"), () -> { via = null; refresh(p); });
                if (via != null) p.text(tr("Via ", "Via ") + label(via));
                p.pair(tr("Éviter la zone A → B", "Avoid area A → B"), () -> {
                    var start=a;
                    var end=b;
                    if (start == null) { p.message(tr("Fixe d’abord A dans Zone.", "Open Area and set A first.")); return; }
                    avoid = new BuilderServer.Exclusion(start,end==null ? start : end);
                    refresh(p);
                },tr("Autoriser cette zone","Allow this area"), () -> { avoid=null; refresh(p); });
                if (avoid!=null)
                    p.text(tr("Zone exclue ","Excluded area ")+label(avoid.a())+" → "+label(avoid.b())
                            +tr(". Fixe maintenant le départ et l’arrivée.",". Now set the start and end."));
                p.text(tr("Auto choisit le trajet avec le moins de répéteurs, puis le plus court, puis celui qui tourne le moins. Départ à 15. Chaque répéteur ajoute 1 RT (0,1 s).",
                        "Auto favors fewer repeaters, then shorter paths, then fewer turns. Start at strength 15. Each repeater adds 1 RT (0.1 s)."));
            }
            case 2 -> selection(p,false);
        }
    }

    private static void bus(Panel p) {
        busSettings.show(p,a,b,via);
        if (busSettings.submenu() || !busSettings.advanced() && editing==0) return;
        if (editing==0) {
            p.button(tr("Retrouver un bus depuis A","Find bus from A"),()->{
                if (a==null) { p.message(tr("Fixe A sur le premier fil.","Set A on the first wire.")); return; }
                editing=1;
                send(p,Tool.BUS,false,null,busSettings.snapshot(0,false));
                editing=0;
            });
            p.text(tr("Sans fiche, indique A, B, largeur et pas.","For unrecorded lines, set A, B, width and spacing."));
        } else {
            p.heading(tr("Modifier le bus sélectionné","Edit selected bus"));
            p.pair(tr("Voir les blocs à retirer","Preview blocks to remove"),()->{
                editing=-editing;
                send(p,Tool.BUS,false,null,busSettings.snapshot(0,false));
                editing=-editing;
            },tr("Quitter la sélection","Deselect"),()->{editing=0;refresh(p);});
        }
        if (!busSettings.advanced()) return;
        p.heading(tr("Deux bus 3D","Two 3D buses"));
        p.text(tr("Enregistre A et B, puis marque la seconde paire. Le tracé commence par la paire active. Les deux bus partagent les réglages 3D.",
                "Save A and B, then mark the other pair. Routing starts with the active pair. Both buses use the same 3D settings."));
        p.button(tr("Préparer les deux bus 3D","Plan both 3D buses"),()->{
            if (a==null || b==null || view==null || view.second()==null) {
                p.message(tr("Fixe A et B pour chacun des deux bus.","Set A and B for each bus."));
                return;
            }
            send(p,Tool.BUS,false,new BuilderServer.SecondBus(view.first(),view.second()),busSettings.snapshot(0,false));
        });
        p.heading(tr("Bus classique · 1 à 8 bits","Classic bus · 1 to 8 bits"));
        p.text(tr("Place A et B à la même hauteur. Le premier fil (bit 0) part de A. Décale chaque fil de deux blocs à droite. Même longueur pour tous, sans répéteur.",
                "Set A and B at the same height. Line 0 starts at A. Place each new line two blocks to the right. All lines have equal length and no repeaters."));
        p.pair(width + " bits", () -> { width = width % 8 + 1; lane = 0; refresh(p); },
                tr("Tracer à portée", "Plan nearby"), () -> send(p, Tool.BUS, false));
        p.text(tr("Bus large · garde A et B. Avance de deux blocs par fil. Confirme chaque fil à portée.",
                "Wide bus · keep A and B. Move two blocks per line. Confirm each line within reach."));
        p.pair("Bit " + lane, () -> { lane = (lane + 1) % width; refresh(p); },
                tr("Tracer ce bit", "Plan this bit"), () -> send(p, Tool.LANE, false));
        p.text(tr("Deux bus · mémorise A et B, puis marque la seconde ligne. Même largeur pour les deux.",
                "For two buses, save A and B, then mark the second line. Both buses use the same width."));
        p.button(tr("Comparer et tracer les deux bus", "Compare and plan both buses"), () -> {
            if (view == null || view.second() == null || b == null) {
                p.message(tr("Fixe A et B pour chacun des deux bus.", "Set A and B for each bus."));
                return;
            }
            send(p, Tool.BUS, false, new BuilderServer.SecondBus(view.first(), view.second()));
        });
    }

    private static String volumeWarning() {
        if (a==null || b==null) return "";
        long count=(Math.abs((long)a.getX()-b.getX())+1)*(Math.abs((long)a.getY()-b.getY())+1)
                *(Math.abs((long)a.getZ()-b.getZ())+1);
        return count<=BuilderServer.LIMIT ? "" : count+" > "+BuilderServer.LIMIT
                +tr(" cases. Découpe la zone."," cells. Split the area.");
    }

    private static void copyDetails(Panel p) {
        p.button(tr("Copier les détails","Copy details"),()->{
            Minecraft.getInstance().keyboardHandler.setClipboard(Objects.requireNonNull(details));
            p.message(tr("Détails copiés.","Details copied."));
        });
    }

    private static void selection(Panel p, boolean build) {
        if (build && !volumeWarning().isEmpty()) p.text(volumeWarning());
        boolean organized=!build && pending!=null && stats!=null;
        if (organized) {
            summary(p);
            if (contacts.isEmpty()) return;
        } else if (!report.isEmpty() && contacts.isEmpty()) p.text(report);
        if (searching) {
            p.button(tr("Arrêter le calcul","Stop calculation"),()->refresh(p));
            return;
        }
        if (!details.isEmpty()) {
            p.button(tr("Modifier le trajet","Edit route"),()->{clear();p.tab(1);});
            copyDetails(p);
        }
        if (pending==null && !ghosts.isEmpty()) p.button(tr("Fermer l’aperçu","Close preview"),()->refresh(p));
        if (pending != null && !contacts.isEmpty()) {
            var c=contacts.get(contactIndex);
            if (report.startsWith("Auto · A ")) {
                var axes=report.split(" · ",4);
                if (axes.length>=3) p.text(axes[1]+" · "+axes[2]);
            }
            p.text(tr("Vert · raccordement prévu.","Green · intended connection."));
            p.heading(tr("Contacts à confirmer","Confirm connections")+" · "+contacts.size());
            p.text((contactIndex+1)+"/"+contacts.size()+" · Bit "+c.bit()+" · "+c.wire().toShortString()
                    +(c.wire().equals(c.neighbor())?tr(" · poudre réutilisée"," · reused dust"):" → "+(c.otherBit()<0?"":"Bit "+c.otherBit()+" · ")+c.neighbor().toShortString()));
            p.text(c.otherBit()>=0 ? tr("Rouge · deux fils risquent de se connecter.","Red · two data lines may connect.")
                    : tr("Orange · vérifie le contact avec ton circuit.","Orange · check the link to your circuit."));
            p.pair(approved.contains(c)?tr("Retirer","Revoke"):tr("Autoriser","Allow"),()->{
                if (!approved.add(c)) approved.remove(c);
                p.refresh();
            },tr("Éviter","Avoid"),()->{
                if (pending==null || pending.options().bus()==null) return;
                var exclusions=new java.util.HashSet<>(blocked);
                exclusions.add(c.wire());
                blocked=java.util.Set.copyOf(exclusions);
                planBus(p,pending.options().bus().width(),false);
            });
            if (contacts.size()>1) p.pair(tr("Précédent","Previous"),()->{
                contactIndex=Math.floorMod(contactIndex-1,contacts.size());p.refresh();
            },tr("Suivant","Next"),()->{contactIndex=(contactIndex+1)%contacts.size();p.refresh();});
            p.toggle(tr("Accepter les contacts","Allow contacts"),acknowledged,()->{acknowledged=!acknowledged;p.refresh();});
        }
        if (pending != null) {
            p.pair(contacts.isEmpty()?tr("Confirmer", "Confirm"):tr("Construire quand même","Build anyway"), () -> {
                if (!contacts.isEmpty() && !acknowledged && !approved.containsAll(contacts)) {
                    p.message(tr("Coche « Accepter les contacts ».","Select Allow contacts before confirming."));return;
                }
                if (pending != null) send(p, pending.tool(), true);
            }, tr("Abandonner", "Discard"), () -> refresh(p));
        }
        if (!contacts.isEmpty() && !organized) p.text(report);
        p.pair(tr("Fixer A", "Set A"), () -> mark(p, true), tr("Fixer B", "Set B"), () -> mark(p, false));
        if (!build && retryAuto && a!=null && b!=null)
            p.hint(tr("Réessayer en Auto","Retry on Auto"),
                    tr("Seule la priorité du trajet change.","Only the routing priority changes."),()->{
                busSettings.retryMode();
                planBus(p,activeBits,false);
            });
        if (!build && pending==null) {
            if (a!=null && b!=null) {
                int bits=busSettings.snapshot(0,false).width();
                p.text(busSettings.capacity(a,b));
                p.pair(tr("Tracer un fil","Plan wire"),()->planBus(p,1,false),
                        "Bus · "+bits+" bits",()->planBus(p,0,false));
            }
            if (Wrench.equipped(Minecraft.getInstance()))
                p.button(tr("Palette Multiclé","Wrench palette")+" · "+Workbench.wrenchKey(),Workbench::wrenchPalette);
        }
        if (a == null || b == null) Workbench.selectionHint(p);
        if (a != null) p.text("A · " + label(a) + (b == null ? "" : "   B · " + label(b)));
        if (build) pair(p, tr("Poser la poudre", "Place dust"), Tool.DUST, tr("Retirer la poudre", "Remove dust"), Tool.REMOVE);
        pair(p, tr("Annuler…", "Undo…"), Tool.UNDO, tr("Rétablir…", "Redo…"), Tool.REDO);
        p.pair(exact ? tr("Bloc visé", "Target block") : tr("Dessus / circuit", "Top / circuit"),
                () -> { changeSelection(); p.refresh(); },
                busSettings.outputC()==null?tr("Effacer A et B","Clear A and B"):tr("Effacer A, B et C","Clear A, B and C"),
                () -> { a = b = null;busSettings.clearCopy();refresh(p); });
        p.pair(tr("Garder cette vue", "Save view"), () -> {
            var player = Minecraft.getInstance().player;
            if (player == null || a == null) { p.message(tr("Fixe le premier coin A.", "Set the first corner A.")); return; }
            view = new View(a, b, exact, player.getYRot(), player.getXRot());
            p.message(tr("Repères et orientation mémorisés.", "Markers and view saved."));
        }, tr("Rouvrir la vue", "Load view"), () -> {
            var player = Minecraft.getInstance().player;
            if (player == null || view == null) { p.message(tr("Aucune vue enregistrée.", "No saved view.")); return; }
            player.setYRot(view.yaw());
            player.setXRot(view.pitch());
            a = view.first();
            b = view.second();
            exact = view.target();
            refresh(p);
        });
        if (a != null) {
            var end = b == null ? a : b;
            int x = Math.abs(end.getX() - a.getX()) + 1, y = Math.abs(end.getY() - a.getY()) + 1;
            int z = Math.abs(end.getZ() - a.getZ()) + 1;
            p.text(x + " × " + y + " × " + z + " = " + (long)x * y * z
                    + (x == 1 && y == 1 && z == 1 ? tr(" case · distance ", " cell · distance ") : tr(" cases · distance ", " cells · distance ")) + a.distManhattan(end));
            int minimum = Math.max(x + z - 1, y);
            if (minimum > 15) {
                p.text(tr("Même à pleine puissance (15), le signal ne passe pas. Délai minimum estimé ", "Even full power (15) falls short. Estimated minimum delay ")
                        + minimum / 16 + " RT.");
                if (y == 1 && (x == 1 || z == 1)) {
                    int i = Math.min(15, minimum - 2);
                    var first = a.offset(Integer.compare(end.getX(), a.getX()) * i, 0,
                            Integer.compare(end.getZ(), a.getZ()) * i);
                    p.text(tr("Premier relais proposé · ", "Suggested first repeater · ") + first.toShortString());
                }
            }
        }
        if (build) {
            p.heading(tr("Sauvegarde de zone", "Area backup"));
            p.text(tr("Sauve une couche visible à portée (512 cases max.), sans coffre ni bloc à données. Remplace la sauvegarde de cette dimension. Un changement extérieur bloque la restauration.",
                    "Save one visible layer within reach (up to 512 cells). Exclude blocks that store data. Replaces this dimension’s backup. Outside changes block restoration."));
            pair(p, tr("Sauvegarder", "Back up"), Tool.BACKUP, tr("Restaurer…", "Restore…"), Tool.RESTORE);
            p.button(tr("Compter les matériaux", "Count materials"), () -> send(p, Tool.COUNT, false));
        }
    }

    private static void pair(Panel p, String left, Tool first, String right, Tool second) {
        p.pair(left, () -> send(p, first, false), right, () -> send(p, second, false));
    }

    static void automaticPath() { via=null; priority=0; }
    static void refresh(Panel p) { clear(); p.refresh(); }
    private static String label(BlockPos pos) { return pos == null ? "—" : pos.toShortString(); }

    static BlockPos target() {
        if (Minecraft.getInstance().hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK)
            return hit.getBlockPos().immutable();
        return null;
    }

    static void mark(Panel p, boolean first) {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        var pos = target();
        var level = client.level;
        String error = null;
        if (server == null || server.isPublished() || !Permissions.allowed(Permissions.Right.MEASURE))
            error = tr("Active les mesures en solo.", "Enable measurements in single-player.");
        else if (!first && a == null) error = tr("Fixe d’abord A.", "Set A first.");
        else if (pos == null || level == null || !level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4))
            error = tr("Vise un bloc.", "Aim at a block.");
        if (error != null) {
            if (p == null) notice(error);
            else p.message(error);
            return;
        }
        if (pos == null || level == null) return;
        var state = level.getBlockState(pos);
        if (!exact && !DiodeBlock.isDiode(state) && !state.is(Blocks.REDSTONE_WIRE)) pos = pos.above();
        busSettings.resetPorts();
        if (first) { a = pos; if (editing==0) { b = null; busSettings.resetBranch(); } }
        else {
            b=pos;
            if (Objects.equals(b,busSettings.outputC())) busSettings.clearCopy();
        }
        clear();
        if (p == null) notice((first ? "A · " : "B · ") + label(pos));
        else p.refresh();
    }

    private static void sample(Panel p) {
        if (!Permissions.allowed(Permissions.Right.MEASURE)) {
            p.message(tr("Active les mesures dans Réglages → Droits.", "Enable measurements in Settings → Rights."));
            return;
        }
        var pos = target();
        var level = Minecraft.getInstance().level;
        if (pos == null || level == null) return;
        var state = level.getBlockState(pos);
        if (!DiodeBlock.isDiode(state)) { p.message(tr("Vise un répéteur ou un comparateur.", "Aim at a repeater or comparator.")); return; }
        output = state.getValue(DiodeBlock.FACING).getOpposite();
        if (state.is(Blocks.REPEATER)) delay = state.getValue(RepeaterBlock.DELAY);
        else subtract = state.getValue(ComparatorBlock.MODE) == ComparatorMode.SUBTRACT;
        changed();
        refresh(p);
    }

    private static void send(Panel p, Tool tool, boolean confirm) {
        send(p, tool, confirm, confirm && pending != null ? pending.second() : null);
    }

    static void planBus(Panel p,int bits,boolean audit) {
        if (a==null || b==null) { p.message(tr("Fixe A puis B dans Zone.","Set A and B in Area.")); return; }
        var config=busSettings.snapshot(bits,audit);
        if (config.width()<1 || config.width()>fr.guimex.redstoneengineering.builder.BusPlanner.MAX_BITS) {
            p.message(tr("Choisis de 1 à 32 bits dans Bus.","Choose 1 to 32 bits under Bus."));return;
        }
        if (config.branch()!=null) {
            if (audit) {p.message(tr("Analyse une seule sortie à la fois.","Analyze one output at a time."));return;}
            if (!config.copy().valid(config.width())) {p.message(BusSettings.copyError());return;}
        }
        if (config.split() && (audit || config.outlets().size()>=config.width())) {
            p.message(audit?tr("Analyse une seule sortie à la fois.","Analyze one output at a time."):
                    tr("Prévois au moins un bit par sortie.","Allow at least one bit per output."));return;
        }
        if (!config.validSizes()) {p.message(busSettings.splitError(config));return;}
        send(p,Tool.BUS,false,null,config);
    }

    private static void send(Panel p, Tool tool, boolean confirm, BuilderServer.SecondBus second) {
        send(p,tool,confirm,second,confirm && pending!=null?pending.options().bus():null);
    }

    private static void send(Panel p, Tool tool, boolean confirm, BuilderServer.SecondBus second,
                             fr.guimex.redstoneengineering.builder.BusPlanner.Config config) {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        var player = client.player;
        var level = client.level;
        if (player == null || server == null || level == null || server.isPublished()) {
            p.message(tr("Ouvre un monde créatif solo sans partage en réseau.", "Open a Creative single-player world with LAN sharing off."));
            clear();
            return;
        }
        if (!confirm && (tool==Tool.DUST || tool==Tool.REMOVE) && !volumeWarning().isEmpty()) {
            refresh(p);
            p.message(volumeWarning());
            return;
        }
        var pattern = tool == Tool.COPY ? new Stencil.Pattern(library.get(key(), ""), turns, mirror, columns, rows) : null;
        var request = new Request(player.getUUID(), level.dimension(), a, b == null ? a : b, tool,
                output, delay, subtract, dye, config==null?width:config.width(), tr("fr", "en").equals("fr"), pattern, second,
                tool == Tool.WORD ? bits : "", new BuilderServer.Options(lane, priority, via, tool==Tool.ROUTE || config!=null ? avoid : null,config,config==null?java.util.Set.of():blocked,
                        config==null || config.width()==1 || config.audit()?BuilderServer.Pins.EMPTY:via==null?busSettings.outputPins(a,b,config):busSettings.pins(),
                        config!=null && !config.audit() && second==null && busSettings.progressive(),
                        confirm && pending!=null?pending.options().edit():config!=null && !config.audit() && second==null?editing:0));
        boolean allowContacts=confirm && (acknowledged || approved.containsAll(contacts)) && !contacts.isEmpty();
        long key = confirm ? token : 0;
        if (confirm && (key == 0 || !request.equals(pending))) {
            refresh(p);
            p.message(tr("Sélection modifiée. Recalcule l’aperçu.", "The selection changed. Generate a new preview."));
            return;
        }
        // Éviter qu’un double clic de préparation tombe sur le nouveau bouton de confirmation.
        if (confirm && player.tickCount - previewTick < 3) {
            p.message(tr("Vérifie l’aperçu puis confirme.", "Review the preview, then confirm."));
            return;
        }
        String initial=retryAuto && !initialMode.isEmpty()?initialMode:config==null?"":config.mode().name();
        clear();
        initialMode=initial;
        if (config!=null && !confirm) {
            activeBits=config.width();
            blocked=request.options().blocked();
        }
        long revisionSent = revision;
        long expectedRights = Permissions.revision();
        rights = expectedRights;
        report = tr("Vérification…", "Checking…");
        searching=key==0 && config!=null && !config.audit();
        if (searching) report=tr("Recherche du trajet…","Finding a route…");
        var slices=searching?new fr.guimex.redstoneengineering.builder.BusPlanner.Slices(
                ()->revisionSent==revision && expectedRights==Permissions.revision()):null;
        if (searching) p.tab(0);
        class Step implements Runnable {
            public void run() {
                if (revisionSent!=revision || client.level!=level || client.player!=player) return;
                server.execute(()->{
                    if (slices!=null && (revisionSent!=revision || expectedRights!=Permissions.revision())) return;
                    var reply=slices==null?BuilderServer.run(server,request,key,allowContacts)
                            :BuilderServer.calculate(server,request,slices);
                    client.execute(()->{
                        if (revisionSent!=revision || client.level!=level || client.player!=player) return;
                        if (slices!=null && expectedRights!=Permissions.revision()) return;
                        if (reply!=null) {
                            searching=false;
                            show(reply);
                            return;
                        }
                        if (slices==null) return;
                        var status=switch(slices.phase()) {
                            case 0 -> tr("Analyse de la zone…","Checking the area…");
                            case 1 -> tr("Recherche du passage…","Finding a path…");
                            case 2 -> tr("Planification des bits…","Planning bits…");
                            case 3 -> tr("Optimisation du trajet…","Optimizing the route…");
                            case 4 -> tr("Synchronisation électrique…","Synchronizing signals…");
                            default -> tr("Vérification finale…","Final checks…");
                        };
                        if (!status.equals(report)) {
                            report=status;
                            if (client.gui.screen()==p) p.refresh();
                        }
                        resume=this;
                    });
                });
            }
            void show(BuilderServer.Result reply) {
                if (revisionSent != revision || client.player != player || client.level != level) return;
                report = BLOCK_NAME.matcher(reply.report()).replaceAll(match -> java.util.regex.Matcher.quoteReplacement(
                        net.minecraft.network.chat.Component.translatable(java.util.Objects.requireNonNull(match.group())).getString()));
                if (!reply.data().isEmpty()) {
                    if (!save(reply.data())) report = tr("Enregistrement impossible. Vérifie les noms et le carnet.",
                            "Couldn’t save. Check the names and notebook.");
                    p.refresh();
                }
                var stage=ProgressiveBus.status();
                if (stage!=null && stage.active()) { clear(); p.top(); return; }
                if (request.options().edit()==1) {
                    var found=BusLibrary.selection();
                    if (found!=null) {
                        editing=found.id();
                        a=found.a(); b=found.b();
                        via=found.options().via();
                        avoid=found.options().avoid();
                        priority=found.options().priority();
                        busSettings.loadBus(found.options().bus());
                    }
                } else if (confirm && BusLibrary.selection()==null) editing=0;
                previewTick = player.tickCount;
                token = reply.token();
                if (slices!=null && request.options().edit()==0 && config!=null) {
                    var start=request.a();
                    var end=request.b();
                    details="A ("+label(start)+") B ("+label(end)+")"+
                            (config.branch()==null?"":" C ("+label(config.branch())+")")+
                            "\nΔX="+(end.getX()-start.getX())+" ΔY="+(end.getY()-start.getY())+" ΔZ="+(end.getZ()-start.getZ())+
                            "\n"+config.mode()+" · "+config.width()+" bits · "+config.start()+" → "+config.end()+
                            tr(" · écart "," · spacing ")+config.pitch()+"\n"+report+
                            "\n"+slices.expanded()+tr(" positions explorées"," positions explored")+" · "+slices.steps()+tr(" étapes"," steps");
                    long between=reply.contacts().stream().filter(c->c.otherBit()>=0).count();
                    long reuse=reply.contacts().stream().filter(c->c.otherBit()<0 && c.wire().equals(c.neighbor())).count();
                    details+="\nC="+config.branch()+" width="+config.width()+" planned="+(token==0?"—":slices.planned()==0?config.width():slices.planned())
                            +" layout="+slices.layout()+" mode="+initialMode+" → "+config.mode()+" sync="+config.sync()+" min="+config.minOutput()
                            +" reverse="+request.options().pins().reverse()+" via="+request.options().via()+"\n"+config.base()+" "+config.overrides()+" outputs="+config.outlets()+" copy="+config.copy()
                            +"\nvertical="+config.ascent()+"/"+config.descent()+" path="+slices.geometry()
                            +" sections="+(slices.sections()==0?"—":slices.sections())+" rejected="+slices.rejections()
                            +"\ntotal µs="+(slices.searchNanos()+slices.previewNanos())/1000+" max µs="+slices.peakNanos()/1000
                            +" >3ms="+slices.overruns()+"\nports="+reply.connections().size()+" contacts="+reply.contacts().size()
                            +" inter-bit="+between+" reused="+reuse+" external="+(reply.contacts().size()-between-reuse);
                    retryAuto=token==0 && request.second()==null && config.width()>1
                            && config.mode()!=fr.guimex.redstoneengineering.builder.BusPlanner.Mode.AUTO;
                }
                if (token==0 && !retryAuto) activeBits=0;
                stats=reply.stats();
                expandedReport=false;
                pending = token == 0 ? null : request;
                p.message(token == 0 ? report : tr("Vérifie l’aperçu avant de confirmer.", "Review the preview before confirming."));
                contacts=reply.contacts();
                contactIndex=0;
                approved.clear();
                acknowledged=false;
                if (pending!=null) blocked=request.options().blocked();
                var preview=new java.util.ArrayList<>(reply.ghosts());
                for (var port:reply.connections()) preview.add(new BuilderServer.Ghost(Objects.requireNonNull(port),false,true,null,0xFF53EC87));
                for (var contact:contacts) {
                    int tint=contact.otherBit()>=0?0xFFFF3545:0xFFFFA331;
                    preview.add(new BuilderServer.Ghost(Objects.requireNonNull(contact.wire()),false,false,null,tint));
                    preview.add(new BuilderServer.Ghost(contact.neighbor(),false,false,null,tint));
                }
                ghosts=List.copyOf(preview);
                if (token != 0 || !ghosts.isEmpty() || tool == Tool.ROUTE || tool == Tool.BACKUP || tool == Tool.COUNT || config!=null) p.tab(0);
                else p.refresh();
            }
        }
        new Step().run();
    }
}
