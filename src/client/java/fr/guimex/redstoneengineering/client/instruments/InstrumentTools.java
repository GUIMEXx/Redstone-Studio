package fr.guimex.redstoneengineering.client.instruments;

import fr.guimex.redstoneengineering.client.instruments.CircuitSession.Pin;
import fr.guimex.redstoneengineering.client.instruments.CircuitSession.Reading;
import fr.guimex.redstoneengineering.client.overlay.Overlay;
import fr.guimex.redstoneengineering.client.overlay.TraceGraph;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Locale;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Outils d'observation du propriétaire en partie privée. Aucun bloc fictif ni écriture de bloc. */
public final class InstrumentTools {
    private static volatile CircuitSession session;
    private static Pin aim;
    private static fr.guimex.redstoneengineering.workbench.Course.Lesson lesson;
    private static int selected, layers, zoom = 1, cursor;
    private static List<Frame> paused, reference;
    private static String threshold = "3", table = "0110", steps = "2", rate = "20";
    private static boolean course, writeRule, tags=true, focused;
    private static final int DEFAULT_LAYERS=1 | 2 | 4; // Valeur, direction et délai

    private enum Project { CIRCUIT, FARM, MACHINE, CPU }
    private static Project project=Project.CIRCUIT;

    private InstrumentTools() {}

    /** Enregistre une seule fois les événements Fabric depuis l'initialisation client. */
    public static void register() {
        ClientPlayConnectionEvents.DISCONNECT.register((_, _) -> { close(); RemoteMeasurements.clear(); });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            RemoteMeasurements.tick(client);
            if (Workbench.online()) {
                if (session!=null || aim!=null || lesson!=null) close();
                return;
            }
            CircuitSession s = session;
            var player = client.player;
            var level = client.level;
            if (s != null && (player == null || level == null || !available(client) || client.getSingleplayerServer() != s.server
                    || level.dimension() != s.dimension || !player.getUUID().equals(s.owner))) close();
            if (!Permissions.allowed(Right.STUDY)) clearStudy();
            if (!Permissions.allowed(Right.ADVANCED)) {
                reference = paused = null;
                markA = markB = -1;
                nextMarkB = false;
            }
            if (session != null && Permissions.allowed(Right.ADVANCED)) {
                if (client.gui.screen()==null) session.study.panel.draw(client,session.study.result);
                if (client.gui.screen() instanceof Panel) session.browser.advance();
                else if (client.gui.screen()==null && tags)
                    ProbeSigns.draw(client,session,layers==0?DEFAULT_LAYERS:layers,focused?selected:-1);
            }
            if (client.gui.screen() == null) {
                lesson = null;
                aim = client.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                        ? targetPin(client, hit) : null;
                if (available(client) && (Overlay.active("inspect") || Overlay.active("perf"))) ensure(client);
                if (session != null) session.target = Overlay.active("inspect") ? aim : null;
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            var s = session;
            if (s != null && s.server == server) {
                s.range.release(server.getLevel(s.dimension));
                s.restore();
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            var s = session;
            if (s != null && s.server == server) s.sample();
        });

    }

    /** Instantané immuable du bus du joueur local, vide hors session ou sans droits. */
    /** Nombre de lectures ciblées du serveur intégré dans la session courante. */
    public static long inspected() {
        var s=session;
        return s==null?0:s.inspected;
    }

    public static boolean limited() {
        var s=session;
        return s!=null && s.budget.limited();
    }

    public static List<Frame> trace() {
        var s = session;
        return !Workbench.online() && s != null && !s.gapPending && Permissions.allowed(Right.MEASURE) && Permissions.allowed(Right.ADVANCED)
                ? s.trace.snapshot() : List.of();
    }

    /** Niveaux du composant visé. Les entrées non observables restent à -1. */
    public static int[] measurement() {
        var s = session;
        Reading r = Workbench.online() || s == null || !Permissions.allowed(Right.MEASURE) ? CircuitSession.GAP : s.focus;
        return new int[]{r.input(),r.output(),r.delay()};
    }

    private static void close() {
        var old = session;
        session = null;
        if (old != null) old.close();
        aim = null;
        lesson = null;
        reference = paused = null;
        selected = layers = 0;
        project=Project.CIRCUIT;
        markA = markB = -1;
        nextMarkB = false;
        course = writeRule = focused = false;
        tags = true;
    }

    private static boolean available(Minecraft client) {
        var server = client.getSingleplayerServer();
        return !Workbench.online() && server != null && !server.isPublished() && client.level != null && client.player != null
                && Permissions.allowed(Right.MEASURE);
    }

    private static CircuitSession start(Panel p) {
        Minecraft client = Minecraft.getInstance();
        CircuitSession s = ensure(client);
        if (s == null) {
            p.text(tr("Solo privé requis · vérifie Mesures simples","Private world required · check Simple measurements"));
            return null;
        }
        if (!java.util.Objects.equals(s.target, aim)) {
            s.focus = CircuitSession.GAP;
            s.target = aim;
        }
        return s;
    }

    static String directions(String text) {
        return tr(text.replace("west","ouest").replace("east","est").replace("north","nord")
                .replace("south","sud").replace("up","haut").replace("down","bas"), text);
    }

    /** Un seul groupe pour éviter une coupure entre entrée et sortie dans le HUD. */
    private static String compass(String text) {
        return text.strip().replace(" → ","→")
                .replace("west",tr("O","W")).replace("east","E")
                .replace("north","N").replace("south","S")
                .replace("up",tr("haut","up")).replace("down",tr("bas","down"));
    }

    private static String value(int v) { return v < 0 ? "?" : String.valueOf(v); }
    static String name(Reading r) { return r.value() < 0 ? "?" : Component.translatable(r.key()).getString(); }
    private static String fmt(String f, Object... args) { return String.format(Locale.ROOT, f, args); }
    private static String on(boolean b) { return b ? "✓ " : "· "; }
    private static String pos(Pin pin) { return pin == null ? "?" : pin.pos().toShortString(); }

    private static long markA=-1, markB=-1;
    private static long timeA, timeB;

    static String duration(long nanos) {
        return Math.abs(nanos)<1_000_000_000L ? fmt("%.0f ms",nanos/1e6) : fmt("%.2f s",nanos/1e9);
    }
    private static boolean nextMarkB;

    /** Données en lecture seule partagées entre le panneau et la superposition. */
    public record ScopeView(List<Frame> frames,List<String> names,int selected,int zoom,
                            boolean held,long markA,long markB,List<Integer> colors,List<Frame> timeline,
                            int disabledMask) {
        public boolean disabled(int channel) { return (disabledMask & (1<<channel))!=0; }
    }

    private static ScopeView snapshot(CircuitSession s) {
        var data=view(s);
        int mask=0;
        for(int i=0;i<s.pins.size();i++) if(s.disabled[i]) mask|=1<<i;
        return new ScopeView(data,List.copyOf(s.names),selected,zoom,paused!=null,markA,markB,
                List.copyOf(s.colors),paused==null ? data : paused,mask);
    }

    public static ScopeView scopeView() {
        var s=session;
        if (s==null || !available(Minecraft.getInstance()) || !Permissions.allowed(Right.ADVANCED)
                || s.pins.isEmpty() || s.gapPending) return null;
        return snapshot(s);
    }

    private static void hold(CircuitSession s) {
        if (paused!=null) paused=null;
        else {
            var data=s.trace.snapshot();
            if (!data.isEmpty()) { paused=data; cursor=data.size()-1; }
        }
    }

    private static void mark(CircuitSession s) {
        var data=view(s);
        if (data.isEmpty()) return;
        if (nextMarkB) { markB=data.getLast().tick; timeB=data.getLast().nanos; }
        else { markA=data.getLast().tick; timeA=data.getLast().nanos; }
        nextMarkB=!nextMarkB;
    }

    private static String marks() {
        return "A "+(markA<0?"—":"✓")+"   B "+(markB<0?"—":"✓")
                +(markA>=0 && markB>=0 ? "   Δ "+duration(Math.abs(timeA-timeB)) : "");
    }

    private static void remove(CircuitSession s,int index) {
        synchronized (s) {
            s.pins.remove(index);
            s.names.remove(index);
            s.colors.remove(index);
            System.arraycopy(s.disabled,index+1,s.disabled,index,CircuitSession.LIMIT-index-1);
            s.disabled[CircuitSession.LIMIT-1]=false;
            selected=Math.min(index,Math.max(0,s.pins.size()-1));
            changed(s,i->i>=index ? i+1 : i);
        }
    }

    private static void insert(CircuitSession s,Pin pin) {
        synchronized (s) {
            selected=s.pins.size();
            int number=1;
            while(s.names.contains("P"+number)) number++;
            s.pins.add(pin);
            s.names.add("P"+number);
            s.colors.add(selected%TraceGraph.colorCount());
            changed(s,i->i);
        }
    }

    /** Raccourcis sans écran. La touche répétée au même endroit retire la sonde active. */
    public static String quick(String tool, boolean secondary) {
        if (Workbench.online()) return RemoteMeasurements.quick(tool,secondary);
        var c=Minecraft.getInstance();
        var s = c.gui.screen()==null ? ensure(c) : null;
        if (s == null) {
            var server=c.getSingleplayerServer();
            if (server!=null && !server.isPublished() && !Permissions.allowed(Right.MEASURE))
                return tr("Mesures désactivées · active Mesures simples dans Droits",
                        "Measurements off · enable Simple measurements in Rights");
            return tr("Joue en solo sans ouvrir le monde au réseau local.","Play solo with LAN sharing off.");
        }
        if (tool.equals("inspect")) {
            if (!Overlay.enable("inspect",!secondary && !Overlay.active("inspect"))) return unknownTool();
            return tr("Inspecteur","Inspector")+" · "+(Overlay.active("inspect")?"ON":"OFF");
        }
        if (!Permissions.allowed(Right.ADVANCED)) return tr("Enregistrements désactivés · vérifie les droits","Recording off · check permissions");
        switch (tool) {
            case "freeze" -> { hold(s); return paused!=null ? tr("Courbe en pause","Graph paused") : tr("Direct","Live"); }
            case "zoom" -> { zoom=zoom==8?1:zoom*2; return "×"+zoom; }
            case "mark" -> { mark(s); return marks(); }
            case "next" -> {
                if (s.pins.isEmpty()) return tr("Aucune sonde · vise un fil","No probes · target a wire");
                selected=Math.floorMod(selected+(secondary?-1:1),s.pins.size());
                return s.names.get(selected);
            }
            case "scope_toggle" -> { return Overlay.enable("scope",!Overlay.active("scope"))?"":unknownTool(); }
            case "scope","bus","meter" -> {}
            default -> { return ""; }
        }
        if (!(c.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK)
            return tr("Cible absente · vise un fil ou un composant","No target · aim at a wire or component");
        var pin=targetPin(c, hit);
        for (int i=0;i<s.pins.size();i++) {
            if (!s.pins.get(i).pos().equals(pin.pos())) continue;
            String label=s.names.get(i);
            if (secondary || (selected==i && Overlay.active(tool))) {
                remove(s,i);
                return "− "+label+"  ·  "+pos(pin);
            }
            if (!Overlay.enable(tool,true)) return unknownTool();
            selected=i;
            return label+"  ·  "+pos(pin);
        }
        if (secondary) return tr("Aucune sonde ici · vise une sonde","No probe here · target a probe");
        if (s.pins.size()>=CircuitSession.LIMIT) return tr("Limite de 16 sondes. Retire-en une.","16 probes in use. Remove one first.");
        if (!Overlay.enable(tool,true)) return unknownTool();
        insert(s,pin);
        return "+ "+s.names.get(selected)+"  ·  "+pos(pin);
    }

    private static String unknownTool() {
        return tr("Outil indisponible · vérifie les réglages","Tool unavailable · check settings");
    }

    /** Texte court du HUD. Aucune valeur fictive en cas de perte d'accès. */
    public static String info(String id) {
        var c=Minecraft.getInstance();
        var s=session;
        if (s==null || !available(c)) return "";
        if (id.equals("inspect")) {
            boolean fixed=s.range.active() && Permissions.allowed(Right.ADVANCED) && selected<s.pins.size();
            Reading[] readings=s.readings;
            Reading r=fixed?(selected<readings.length?readings[selected]:CircuitSession.GAP):s.focus;
            if (fixed && (s.disabled[selected] || r.value()<0)) return s.names.get(selected)+" · ?";
            if (!fixed && (s.target==null || r.value()<0)) return "";
            // Garder les mesures en tête même si le nom traduit dépasse la carte.
            var values = new java.util.StringJoiner("  ");
            if (layers==0 || (layers&1)!=0) values.add(r.value()+"/15");
            if ((layers==0 || (layers&4)!=0) && r.delay()>0) values.add(r.delay()+" RT");
            if ((layers==0 || (layers&2)!=0) && !r.flow().isBlank()) values.add(compass(r.flow()));
            if ((layers&8)!=0 && !r.sides().isBlank()) values.add(compass(r.sides()));
            String component=fixed && r.wire()?tr("Poudre","Dust"):name(r);
            return (fixed?s.names.get(selected)+" · ":"")+(values.length()==0 ? component : values+"  "+component);
        }
        if (!Permissions.allowed(Right.ADVANCED)) return "";
        if (id.equals("perf")) {
            var samples=trace();
            double recent=SignalTrace.recentTps(samples);
            String ticks = Double.isFinite(recent) ? fmt("%.1f TPS",recent) : tr("cible ","target ")+Math.round(s.speed);
            return fmt("%d FPS · %s\n%.1f ms",c.getFps(),ticks,s.mspt);
        }
        if (s.pins.isEmpty() || s.gapPending) return "";
        if (allDisabled(s)) return tr("Sondes désactivées","Probes disabled");
        var d=view(s);
        if (d.isEmpty()) return "";
        Frame f=d.getLast();
        var label=s.names.get(selected);
        int level=f.level(selected);
        if (id.equals("bus")) return SignalTrace.decode(f.bus(s.pins.size(),f.reversed), tr("signé","signed"));
        if (id.equals("analysis")) return f.bus(s.pins.size(),false)+"  Δ "
                +SignalTrace.offsetNanos(d,0,1).map(nanos->duration(nanos)).orElse("?");
        if (id.equals("diag")) {
            var live=s.readings;
            if (selected>=live.length || live[selected].value()<0) return label+tr(" · Signal inconnu"," · Unknown signal");
            var r=live[selected];
            if (r.locked()) return label+tr(" · Verrouillé"," · Locked");
            return label+"   "+r.input()+" → "+r.output()+(r.delay()>0?"   "+r.delay()+" RT":"");
        }
        if (s.disabled[selected]) return label+tr(" · Désactivée"," · Disabled");
        var stats=SignalTrace.analyze(d,selected);
        if (id.equals("frequency")) return label+(stats.seconds()>0 ?
                fmt("  %.2f Hz  %.0f%%",stats.hz(),stats.duty()):"   ? Hz");
        return label+"  "+value(level)+"/15   "+value(stats.min())+"…"+value(stats.max())
                +"   bit "+(level<0?"?":level>0?"1":"0");
    }

    private static CircuitSession ensure(Minecraft c) {
        var player = c.player;
        var level = c.level;
        var server = c.getSingleplayerServer();
        if (Workbench.online() || player == null || level == null || server == null || server.isPublished() || !Permissions.allowed(Right.MEASURE)) return null;
        if (session == null) session = new CircuitSession(server, player.getUUID(), level.dimension());
        return session;
    }

    private static void clearStudy() {
        lesson = null;
        course = false;
    }

    /** Inspecteur du bloc visé avant l'ouverture de l'atelier. */
    public static void inspect(Panel p) {
        var s = start(p);
        if (s == null) return;
        int tab=p.tabs(tr("Cible","Target"),tr("Calques","Layers"),tr("Suivi","History"));
        if (tab==2) { ProbeSigns.observation(p,s); return; }
        if (tab==0) {
        if (!Permissions.allowed(Right.STUDY)) clearStudy();
        if (lesson != null) {
            var page=lesson;
            p.button(tr("Retour à la cible","Return to target"),()->{lesson=null;p.top();});
            p.heading(page.title());
            p.text(page.concept());
            p.text(page.details());
            p.text(page.expert());
            p.text(page.question());
            if (Workbench.hintsAllowed()) p.pair(tr("Indice","Hint"),()->{
                if (Workbench.hintsAllowed() && Permissions.allowed(Right.STUDY)) p.message(page.hint());
            },tr("Réponse","Answer"),()->{
                if (Workbench.hintsAllowed() && Permissions.allowed(Right.STUDY)) p.message(page.answer());
            });
            return;
        }
        p.heading(tr("Bloc visé","Target block"));
        if (aim == null) p.text(tr("Aucune cible · vise un bloc avant l’ouverture","No target · aim at a block before opening"));
        else {
            p.text(pos(aim) + "  ·  " + directions(aim.face().getName()));
            p.live(() -> {
                Reading r = s.focus;
                if (r.value() < 0) return r==CircuitSession.AIR ? tr("? Bloc absent · vérifie la cible","? Block missing · check target")
                        : tr("? Mesure en attente · vérifie la zone","? Reading pending · check area");
                return name(r) + "   " + r.value() + "/15" + (r.flow().isBlank() ? "" : "  ·  " + directions(r.flow()))
                        + (r.delay() == 0 ? "" : "  ·  " + r.delay() + " RT  " +
                        (r.locked() ? tr("verrouillé","locked") : tr("libre","unlocked")));
            });
            p.live(() -> tr("Entrée ","Input ") + value(s.focus.input()) + tr("  ·  Sortie max ","  ·  Max output ")
                    + value(s.focus.output()) + tr("  ·  Face, fort / normal ","  ·  Face, strong / normal ")
                    + value(s.focus.direct()) + " / " + value(s.focus.weak()) + "  " + directions(s.focus.sides()));
            p.live(() -> s.focus.qc() ? tr("Le bloc au-dessus peut activer ce composant à distance. Vérifie son alimentation (quasi-connectivité).",
                    "Power above this component may activate it indirectly. Check the block above for power (quasi-connectivity).") : "");
            addButton(p,s);
            if (Permissions.allowed(Right.STUDY)) {
                p.button(tr("Fiche du composant","Component notes"), () -> { course = Permissions.allowed(Right.STUDY) && !course; p.refresh(); });
                p.button(tr("Cours associé","Related lesson"),()->openLesson(p,s.focus));
                if (course) p.live(() -> s.focus.key().endsWith(".comparator")
                        ? tr("Le comparateur regarde le côté le plus fort. En soustraction, il retire cette valeur du signal arrière, sans descendre sous 0.",
                        "The comparator checks the stronger side. In subtraction mode it takes that value away from the back input, stopping at 0.")
                        : s.focus.key().contains("torch")
                        ? tr("Si son support reçoit du courant, la torche s’éteint après 1 tick de redstone (2 ticks de jeu).",
                        "Power the block holding the torch. It turns off after 1 redstone tick (2 game ticks).")
                        : s.focus.diode()
                        ? tr("L’entrée est à l’arrière. La sortie active vaut 15. Le côté peut verrouiller le répéteur. Délai · 1 RT vaut 2 GT.",
                        "Input is at the back. Output is 15 when on. A side signal can lock the repeater. One redstone tick equals two game ticks.")
                        : s.focus.wire() ? tr("La puissance baisse de 1 à chaque poudre traversée.",
                        "Signal strength drops by 1 for each dust connection.")
                        : tr("Entrée · signal voisin le plus fort",
                        "Input · strongest adjacent signal"));
            }
        }
        hudButton(p,"inspect");
        if (s.range.active() && !s.pins.isEmpty()) p.text(tr("En jeu · sonde active   Fiche · bloc visé","In game · active probe   Details · target block"));
        return;
        }
        p.heading(tr("Repères dans le monde","World markers"));
        if (layers==0 && tags) p.text(tr("Auto · valeur, direction et délai","Auto · value, direction and delay"));
        hudButton(p,"inspect");
        if (s.range.active() && !s.pins.isEmpty()) p.text(tr("En jeu · sonde active   Fiche · bloc visé","In game · active probe   Details · target block"));
        p.pair(on((layers&1)!=0)+tr("Valeur","Value"), () -> layer(p,1),
                on((layers&2)!=0)+tr("Direction","Direction"), () -> layer(p,2));
        p.pair(on((layers&4)!=0)+tr("Délai","Delay"), () -> layer(p,4),
                on((layers&8)!=0)+tr("Liaisons","Connections"), () -> layer(p,8));
        p.toggle(tr("Étiquettes des sondes","Probe labels"), tags, () -> { tags=!tags; p.refresh(); });
        p.toggle(tr("Uniquement la sonde active","Active probe only"), focused, () -> {
            focused=!focused; tags=true; p.refresh();
        });
        p.button(tr("Masquer les calques","Hide layers"), () -> { layers = 0; tags=false; Overlay.enable("inspect",false); p.refresh(); });
        p.text(tr("Ouvre Instruments pour gérer les sondes. ? indique une mesure inconnue.",
                "Manage probes in Instruments. A ? means the reading is unknown."));
    }

    private static void openLesson(Panel p,Reading target) {
        if (!Permissions.allowed(Right.STUDY) || !Permissions.allowed(Right.MEASURE)) return;
        String title=target.wire() ? tr("Perte de puissance","Signal loss")
                : target.key().endsWith(".comparator") ? tr("Comparateur en soustraction","Subtracting comparator")
                : target.diode() ? tr("Le répéteur","The repeater") : tr("Isoler une panne","Find a fault");
        String path="/assets/redstoneengineering/courses/"+tr("fr","en")+".json";
        try (var in=InstrumentTools.class.getResourceAsStream(path)) {
            if (in==null) throw new java.io.IOException();
            var pack=fr.guimex.redstoneengineering.workbench.Course.parse(
                    new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
            lesson=pack.lessons().stream().filter(l->title.equals(l.title())).findFirst().orElseThrow();
            p.top();
        } catch (java.io.IOException | RuntimeException ex) {
            p.message(tr("Cours indisponible · vérifie les ressources","Lesson unavailable · check resources"));
        }
    }

    private static void layer(Panel p, int mask) {
        if (!Overlay.enable("inspect",true)) { p.message(unknownTool()); return; }
        layers ^= mask;
        tags = layers != 0;
        p.refresh();
    }

    // Une torche sur pied est plus fine que son support. La visée latérale
    // du support reste disponible pour mesurer le bloc lui-même.
    private static Pin targetPin(Minecraft client, BlockHitResult hit) {
        var pos = hit.getBlockPos();
        var level = client.level;
        if (hit.getDirection() == Direction.UP && level != null
                && level.getBlockState(pos.above()).is(Blocks.REDSTONE_TORCH))
            return new Pin(pos.above(), Direction.UP);
        return new Pin(pos.immutable(), hit.getDirection());
    }

    private static void addButton(Panel p, CircuitSession s) {
        if (!Permissions.allowed(Right.ADVANCED) || aim == null || s.pins.size() >= CircuitSession.LIMIT) return;
        Pin pin = aim;
        p.primary(tr("+ Sonde ici  ","+ Probe here  ") + pos(pin), () -> {
            synchronized (s) {
                if (s.pins.size() >= CircuitSession.LIMIT) return;
                for (int i=0;i<s.pins.size();i++) {
                    if (s.pins.get(i).pos().equals(pin.pos())) {
                        selected=i; p.message(tr("Déjà sondé · vise un autre bloc","Already probed · target another block")); p.refresh(); return;
                    }
                }
                insert(s,pin);
            }
            p.refresh();
            p.message(tr("Sonde ajoutée","Probe added"));
        });
    }

    private static void changed(CircuitSession s,java.util.function.IntUnaryOperator source) {
        paused = reference = null;
        markA = markB = -1;
        nextMarkB = false;
        s.baseline = new Reading[0];
        s.route = 0;
        s.remap(java.util.stream.IntStream.range(0,s.pins.size()).map(source).toArray());
    }

    static void restart(CircuitSession s) {
        paused = null;
        markA = markB = -1;
        nextMarkB = false;
        s.reset();
    }

    private static List<Frame> view(CircuitSession s) {
        return paused == null ? s.trace.snapshot() : paused.subList(0, cursor + 1);
    }

    private static boolean allDisabled(CircuitSession s) {
        for(int i=0;i<s.pins.size();i++) if (!s.disabled[i]) return false;
        return true;
    }

    private static Panel.Choice projectChoice(Panel p,Project choice,@NonNull String name) {
        return new Panel.Choice(name,net.minecraft.world.item.ItemStack.EMPTY,project==choice,()->{
            project=choice;
            p.refresh();
        });
    }

    private static String projectReading(CircuitSession s,List<Frame> frames) {
        if (project==Project.CPU) {
            var word=frames.getLast().bus(s.pins.size(),frames.getLast().reversed);
            return (frames.getLast().reversed?"P1 → LSB":"P1 → MSB")+" · "+SignalTrace.decode(word,tr("signé","signed"));
        }
        if (project==Project.MACHINE) {
            if (s.pins.size()<2) return tr("Ajoute une seconde sonde avec ","Add a second probe with ")+Workbench.probeKey();
            int other=selected==0?1:selected;
            if (s.disabled[0] || s.disabled[other]) return tr("Réactive les deux sondes","Enable both probes");
            String pair=s.names.get(other)+" − "+s.names.getFirst();
            return tr("Dernières montées · ","Latest rises · ")+pair+" · "+
                    SignalTrace.offsetNanos(frames,0,other).map(nanos->duration(nanos))
                            .orElse(tr("Active les deux sondes","Enable both probes"));
        }
        var stats=SignalTrace.analyze(frames,selected);
        if (stats.length()<2) return tr("En attente du signal","Waiting for signal");
        double seconds=(frames.getLast().nanos-frames.get(frames.size()-stats.length()).nanos)/1e9;
        if (seconds<=0) return "?";
        return fmt(tr("%d montées en %.1f s · ≈ %.1f/min","%d rises in %.1f s · ≈ %.1f/min"),
                stats.rises(),seconds,60*stats.rises()/seconds);
    }

    private static String summary(CircuitSession s,boolean scope) {
        if (s.disabled[selected]) return tr("Sonde désactivée · historique conservé","Probe off · history kept");
        List<Frame> frames = view(s);
        if (frames.isEmpty()) return "…";
        if (scope && project!=Project.CIRCUIT) {
            if (s.gapPending && paused==null) return "?";
            return projectReading(s,frames);
        }
        Frame f = frames.getLast();
        var t = SignalTrace.analyze(frames,selected);
        if (t.length() == 0 || f.level(selected)<0)
            return tr("? Mesure indisponible. Rapproche-toi et dégage la vue sur la sonde.",
                    "? No reading. Move closer and clear the view of the probe.");
        int v = f.level(selected);
        var cycles=SignalTrace.cycles(frames,selected);
        String period=cycles.irregular()?tr(" · irrégulier "," · irregular ")+cycles.min()+"–"+cycles.max()+" GT":"";
        String elapsed=t.seconds()>0?fmt("%.3f s · %.2f Hz",t.seconds(),t.hz()):"? Hz";
        return v + "/15  ·  bit " + (v > 0 ? 1 : 0) + "  ·  min " + t.min() + " / max " + t.max()
                + (t.period() > 0 ? "\n"+t.period()+" GT · "+elapsed+fmt(" · %.1f%%",t.duty())+period
                : tr("\nActive deux fois la source","\nPulse the source twice"));
    }

    /** Sondes, chronogramme et bus. Le gel du tracé ne modifie pas le temps du monde. */
    public static void instruments(Panel p) {
        var s = start(p);
        if (s == null) return;
        int tab=p.tabs(tr("Oscillo","Scope"),tr("Sondes","Probes"),"Bus",tr("Temps","Time"));
        if (tab==3) { timePanel(p,s); return; }
        if (!Permissions.allowed(Right.ADVANCED)) {
            p.text(tr("Enregistrements désactivés · vérifie les droits","Recording off · check permissions"));
            return;
        }
        if (tab==2 && (s.pins.isEmpty() || s.browser.open())) {
            s.browser.controls(p,s,markA,markB);
            if (s.browser.open()) return;
        }
        if (tab==0) p.choices(List.of(
                projectChoice(p,Project.CIRCUIT,"Circuit"),
                projectChoice(p,Project.FARM,tr("Ferme","Farm")),
                projectChoice(p,Project.MACHINE,"Machine"),
                projectChoice(p,Project.CPU,"CPU")),4,false);
        if (tab==1 || s.pins.isEmpty()) addButton(p,s);
        s.range.controls(p);
        if (s.pins.isEmpty()) {
            String key = Workbench.probeKey();
            p.text(tr("En jeu · vise un fil puis appuie sur ", "In world · aim at a wire and press ") + key
                    + tr(" pour sonder", " to probe"));
            p.text(tr("Maj + ", "Shift + ") + key
                    + tr(" · Retirer la sonde visée · 16 sondes par dimension", " · Remove targeted probe · 16 probes per dimension"));
            hudButton(p,tab==2?"bus":tab==1?"meter":"scope");
            return;
        }
        int count = s.pins.size();
        if (tab!=2) {
        p.heading(s.names.get(selected) + "   ·   " + pos(s.pins.get(selected)));
        p.live(() -> summary(s,tab==0));
        if (tab==0) p.custom(new Scope(s,p.contentWidth()));
        p.pair(tr("Voie précédente","Previous channel"), () -> select(p,count,-1),
                tr("Voie suivante","Next channel"), () -> select(p,count,1));
        if (tab==0) {
        p.pair(paused == null ? tr("Figer le tracé","Hold display") : tr("Direct","Live"), () -> {
            hold(s);
            p.refresh();
        }, "Zoom ×" + zoom, () -> { zoom = zoom == 8 ? 1 : zoom*2; p.refresh(); });
        if (paused != null) {
            p.pair(tr("Précédent","Previous"), () -> cursor = Math.max(0,cursor-1), tr("Suivant","Next"), () -> cursor = Math.min(paused.size()-1,cursor+1));
            p.pair(tr("Montée précédente","Previous rise"), () -> edge(-1), tr("Montée suivante","Next rise"), () -> edge(1));
        }
        p.live(() -> limited()?tr("Charge élevée · mesures espacées","High load · reduced sampling"):"");
        hudButton(p,"scope");
        p.pair(nextMarkB?tr("Fixer B","Set B"):tr("Fixer A","Set A"),()->{ mark(s);p.refresh(); },
                tr("Effacer A/B","Clear A/B"),()->{ markA=markB=-1;nextMarkB=false;p.refresh(); });
        p.live(InstrumentTools::marks);
        p.button(tr("Ouvrir les archives","Open recordings"), () -> p.tab(2));
        hudButton(p,"frequency");
        hudButton(p,"analysis");
        p.text(tr("Figer le tracé bloque l’affichage. Les mesures continuent.",
                "Hold display freezes the graph. Recording continues."));
        return;
        }
        hudButton(p,"meter");
        p.field(tr("Nom de sonde","Probe name"),s.names.get(selected),18,v -> s.names.set(selected,v));
        p.button(tr("Couleur · ","Color · ")+TraceGraph.colorName(s.colors.get(selected)), () -> {
            s.colors.set(selected,(s.colors.get(selected)+1)%TraceGraph.colorCount());
            p.refresh();
        });
        p.pair(s.disabled[selected] ? tr("Réactiver","Enable") : tr("Désactiver","Disable"), () -> {
            synchronized (s) { s.disabled[selected] = !s.disabled[selected]; }
            paused = null;
            p.refresh();
        },tr("Déplacer ici","Move here"), () -> {
            if (aim == null) { p.message(tr("Cible absente · vise un bloc","No target · aim at a block")); return; }
            synchronized (s) {
                for (int i=0; i<s.pins.size(); i++) if (i!=selected && s.pins.get(i).pos().equals(aim.pos())) {
                    p.message(tr("Déjà sondé · vise un autre bloc","Already probed · target another block")); return;
                }
                s.pins.set(selected,aim);
                changed(s,i->i==selected?-1:i);
            }
            p.refresh();
        });
        p.pair(tr("Effacer courbes et repères","Clear graphs and markers"), () -> { restart(s); p.refresh(); },
                tr("Retirer la sonde","Remove probe"), () -> {
                    remove(s,selected);
                    p.refresh();
                });
        p.text(tr("Déplacer cette sonde efface son historique.",
                "Moving this probe clears its history."));
        return;
        }
        p.heading("Bus  ·  " + count + " bits");
        p.live(() -> {
            var d = view(s);
            if (allDisabled(s)) return tr("Sondes désactivées · historique seul","Probes off · history only");
            return d.isEmpty() ? "…" : SignalTrace.decode(d.getLast().bus(count, d.getLast().reversed));
        });
        p.text(tr("Lis la valeur en bits, en nombre sans signe, en hexadécimal puis avec signe.",
                "Read the bits, then the unsigned number, hexadecimal value and signed number."));
        p.text(tr("Clique pour changer l’ordre. MSB place la sonde P1 sur le bit le plus fort. LSB la place sur le plus faible.",
                "Click to reverse the order. MSB makes P1 the highest-value bit. LSB makes P1 the lowest."));
        p.button(s.reversed ? "P1 → LSB" : "P1 → MSB", () -> {
            s.reverseBus();
            p.refresh();
        });
        p.live(() -> {
            StringBuilder b = new StringBuilder();
            List<Frame> d = view(s);
            for (int i = d.size()-1; i >= Math.max(0,d.size()-4); i--) {
                Frame f = d.get(i);
                b.append(f.reversed ? " LSB " : " MSB ").append(f.bus(count,f.reversed)).append("   ");
            }
            return b.toString();
        });
        s.browser.controls(p,s,markA,markB);
        hudButton(p,"bus");
    }

    private static void hudButton(Panel p,String id) {
        p.toggle("HUD · "+Overlay.title(id),Overlay.active(id),()->{
            if (!Overlay.enable(id,!Overlay.active(id))) p.message(unknownTool());
            else p.refresh();
        });
    }

    private static void select(Panel p, int size, int delta) {
        selected = Math.floorMod(selected+delta,size);
        p.refresh();
    }

    private static void edge(int step) {
        for (int i=cursor+step; i>0 && i<paused.size(); i+=step) {
            if (paused.get(i).rising(paused.get(i-1),selected)) { cursor=i; return; }
        }
    }

    private static int number(String value, int bound) {
        try {
            int n = Integer.parseInt(value);
            return n > 0 && n <= bound ? n : 0;
        } catch (NumberFormatException ignored) { return 0; }
    }

    private static void timePanel(Panel p,CircuitSession s) {
        p.heading(tr("Temps du monde","World time"));
        if (!Permissions.allowed(Right.TIME) || !Permissions.allowed(Right.ADVANCED)) {
            p.text(tr("Temps bloqué · active Contrôle du temps et Enregistrements",
                    "Time controls locked · enable Time control and Recording"));
            return;
        }
        p.live(() -> (s.frozen ? "Pause" : "▶") + "   " + s.speed + " TPS   " + s.event);
        p.pair("Pause", () -> s.time(0,0),tr("Reprendre","Resume"), () -> s.time(-1,0));
        p.pair("+1 GT", () -> s.time(1,0),"+1 RT", () -> s.time(2,0));
        p.field(tr("Avance en pause · 1 à 200 ticks de jeu (GT)","While paused · 1 to 200 game ticks (GT)"),steps,3,v -> { steps=v; p.message(""); });
        p.button(tr("Avancer du nombre choisi","Advance by this amount"), () -> {
            int n = number(steps,200);
            if (n>0) s.time(n,0); else p.message(tr("Pas invalide · saisis 1 à 200 GT","Invalid step · enter 1–200 GT"));
        });
        p.pair("10 TPS", () -> s.time(0,10), tr("Réinitialiser le temps","Reset time controls"), () -> s.server.execute(s::restore));
        p.field("TPS · 1–40",rate,2,v -> { rate=v; p.message(""); });
        p.pair(tr("Régler la vitesse (TPS)","Set speed (TPS)"), () -> {
            int n = number(rate,40);
            if (n>0) s.time(0,n); else p.message(tr("Choisis une vitesse de 1 à 40 ticks par seconde (TPS).","Choose a speed of 1 to 40 ticks per second (TPS)."));
        },"20 TPS", () -> s.time(0,20));
        if (s.pins.isEmpty()) return;
        p.heading(tr("Pause automatique","Automatic pause"));
        p.live(() -> {
            int trigger = s.trigger;
            return trigger == 0 ? tr("Aucune condition active", "No trigger armed")
                    : tr("Pause prête · condition n°","Pause ready · condition #") + trigger;
        });
        p.field("Bus",s.pattern,16,v -> s.pattern=v);
        p.pair("#1 P1 ↑", () -> s.arm(1), "#2 Bus", () -> {
            if (s.pattern.matches("[01]{"+s.pins.size()+"}")) s.arm(2);
            else p.message(tr("Bus invalide · saisis un bit par sonde · ","Invalid bus · enter one bit per probe · ")+s.pins.size()+" bits");
        });
        if (s.pins.size() > 1) p.pair("#3 P1 & P2", () -> s.arm(3), "#4 WRITE / DATA", () -> s.arm(4));
        p.button(tr("Annuler la pause automatique","Cancel automatic pause"), () -> s.arm(0));
    }

    /** Compare les mesures à des hypothèses et règles explicites, sans corriger le montage. */
    public static void diagnostics(Panel p) {
        var s=start(p);
        if (s==null) return;
        int tab=p.tabs(tr("Signaux","Signals"),tr("Règles","Rules"),tr("Schéma","Map"),"TPS","3D","CPU");
        if (tab==3) {
        p.heading(tr("Monde solo","Single-player world"));
        p.live(() -> {
            var d=s.trace.snapshot();
            double elapsed=d.size()<2 ? 0 : (d.getLast().nanos-d.getFirst().nanos)/1e9;
            Runtime rt = Runtime.getRuntime();
            return fmt("%.2f MSPT · %d MiB JVM · %.2f s · ",s.mspt,(rt.totalMemory()-rt.freeMemory())/1048576,elapsed)
                    + (elapsed>0 ? fmt("%.2f TPS",(d.size()-1)/elapsed) : "? TPS");
        });
        s.diagnosis.performance(p,s);
        hudButton(p,"perf");
        return;
        }
        if (!Permissions.allowed(Right.ADVANCED)) {
            p.text(tr("Enregistrements désactivés · vérifie les droits","Recording off · check permissions"));
            return;
        }
        if (tab>=4) {
            s.study.panel.build(p,s.study,tab==5,aim==null?null:aim.pos());
            s.range.controls(p);
            return;
        }
        if (s.pins.isEmpty()) {
            p.heading(tr("Première mesure","First reading"));
            addButton(p,s);
            p.text(tr("Monde · vise un fil puis appuie sur %s et active la source",
                    "World · aim at a wire, press %s and activate the source").formatted(Workbench.probeKey()));
            return;
        }
        int width=s.pins.size();
        if (tab==2) { s.diagnosis.paths(p,s); ProbeDiagnostics.map(p,s); return; }
        if (tab==0) {
        p.heading(tr("Sonde active","Active probe"));
        p.live(() -> s.names.get(selected)+"   ·   "+ProbeDiagnostics.hint(s,selected));
        if (width>=2) p.live(() -> tr("Dernières montées P2 − P1 · ","Latest rises P2 − P1 · ")
                +SignalTrace.offset(s.trace.snapshot(),0,1).map(n->n+" GT").orElse("?"));
        p.live(() -> limited()?tr("Jeu ralenti · 1 mesure tous les 2 GT. ? indique un manque.","High load · sampling every 2 GT. ? marks a gap."):
                tr("Une mesure par tick de jeu (GT). Un signal plus court peut passer inaperçu.",
                "One reading per game tick (GT). Shorter pulses may go undetected."));
        p.field(tr("Impulsions plus courtes que (GT)","Pulses shorter than (GT)"),threshold,3,v -> threshold=v);
        for (int i=0;i<width;i++) {
            int k=i;
            p.live(() -> {
                var t=SignalTrace.analyze(s.trace.snapshot(),k);
                String title=s.names.get(k)+" · "+pos(s.pins.get(k))+"  ";
                if (t.length()==0) return title+tr("? Mesure absente · vérifie la sonde","? No reading · check probe");
                if (t.shortestHigh()>0 && t.shortestHigh()<number(threshold,512)) {
                    return title+tr("Impulsion de ","Pulse of ")+t.shortestHigh()+" GT @ "+t.shortStart()
                            +tr(" · Vérifie la source"," · Check source");
                }
                return title+t.rises()+(t.rises()==1 ? tr(" allumage"," rising edge") : tr(" allumages"," rising edges"));
            });
        }
        p.live(() -> {
            int delay=0;
            for (Reading r:s.readings) delay+=r.delay();
            return tr("Si les répéteurs sondés sont en série · estimation ","Probed repeaters if in series · estimate ")
                    +delay+" RT = "+delay*2+" GT";
        });
        s.diagnosis.hypotheses(p,s,selected);
        hudButton(p,"diag");
        }
        if (width>=2 && tab==1) {
            s.diagnosis.roles(p,s);
            p.heading(tr("Décalage entre sondes","Time between probes"));
            p.live(() -> tr("Dernières montées · P2 − P1 ","Latest rises · P2 − P1 ")
                    +SignalTrace.offset(s.trace.snapshot(),0,1).map(n->n+" GT").orElse("?"));
            p.button(on(writeRule)+tr("P1 · écriture (WRITE)   P2 · donnée (DATA)","P1 · write signal (WRITE)   P2 · value (DATA)"),
                    () -> { writeRule=!writeRule; p.refresh(); });
            p.live(() -> {
                if (!writeRule) return "";
                long t=SignalTrace.violation(s.trace.snapshot(),0,1);
                return t<0 ? tr("DATA n’a pas changé pendant l’écriture.","DATA stayed steady during write.")
                        : tr("DATA change pendant l’écriture. Garde la valeur stable au tick ","DATA changes during write. Hold the value steady at tick ")+t;
            });
        }
        if (tab==0) return;
        if (width>=3) {
            p.field(tr("Table P1 P2 → P3 · 00 01 10 11","Table P1 P2 → P3 · 00 01 10 11"),table,4,v -> table=v);
            p.live(() -> {
                if (!table.matches("[01]{4}")) return tr("Table invalide · saisis 4 bits","Invalid table · enter 4 bits");
                return SignalTrace.mismatch(s.trace.snapshot(),table).map(f->"GT "+f.tick+"  "+f.bus(2,false)
                        +tr(" · attendu "," · expected ")+table.charAt(Integer.parseInt(f.bus(2,false),2))
                        +tr(" · lu "," · read ")+(f.level(2)>0?1:0)
                        +tr(" · Maintiens les entrées et réessaie"," · Hold inputs and retry"))
                        .orElse(tr("Aucun écart observé · vérifie les quatre cas","No mismatch seen · check all four inputs"));
            });
        }
        p.button(tr("Garder la courbe et recommencer","Save graph and restart"), () -> {
            reference=SignalTrace.aligned(s.trace.snapshot(),width); restart(s); p.refresh(); p.revealResult();
        });
        var baseline=reference;
        if (baseline!=null) p.text(tr("Alignement à la première mesure complète.","Aligned at the first complete frame."));
        if (baseline!=null) p.live(() -> {
            var current=SignalTrace.aligned(s.trace.snapshot(),width);
            int index=SignalTrace.difference(baseline,current,width);
            if (index==-2) return tr("? Mesure manquante ou courbe vide","? Missing reading or empty graph");
            if (index>=0 && width>1 && baseline.get(index).reversed!=current.get(index).reversed)
                return tr("Ordre des bits différent à +","Bit order differs at +")+index+" GT";
            return index<0 ? tr("Même début de courbe","Graphs match so far") : tr("Premier écart à +","First difference at +")+index+" GT · "
                    +baseline.get(index).tick+" → "+current.get(index).tick+" · 1 GT";
        });
    }

    private static final class Scope extends AbstractWidget {
        private final CircuitSession s;

        Scope(CircuitSession s,int width) {
            super(0,0,width,21+Math.min(4,s.pins.size())*21,Component.literal("0–15"));
            this.s=s;
        }

        @Override protected void extractWidgetRenderState(@NonNull GuiGraphicsExtractor g,int mx,int my,float delta) {
            var snapshot=snapshot(s);
            g.fill(getX(),getY(),getX()+getWidth(),getY()+getHeight(),0xFF141719);
            TraceGraph.draw(g,snapshot,getX()+4,getY()+3,getWidth()-8,1);
        }

        @Override protected void updateWidgetNarration(@NonNull NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }
}
