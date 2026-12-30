package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.builder.RomAccess;
import fr.guimex.redstoneengineering.builder.RomGrid;
import fr.guimex.redstoneengineering.builder.MirrorLayout;
import fr.guimex.redstoneengineering.builder.RomReader;
import net.minecraft.core.Direction;
import fr.guimex.redstoneengineering.builder.RomMemory;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT;
import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Brouillon limité à un monde, une dimension et une révision des permissions. */
public final class RomGuide {
    private static RomAccess access;
    private static final RomAccess.Sample[] marks=new RomAccess.Sample[5];
    private static String name="", message="";
    private static int width,capacity;
    private static boolean reverseBits,reverseWords;
    private static @Nullable MirrorLayout layout;
    private static char air='?';
    static char air() { return air; }
    static void air(char value) {
        if (layout==null || air==value || "?01".indexOf(value)<0) return;
        air=value;
        epoch++;
        overwrite=null;
        message="";
    }

    static int bitNumber(int width,int index) { return width-1-index; }
    static @Nullable MirrorLayout layout() { return layout; }

    static void cycle() {
        if(!banks.isEmpty()){message=error("banks");return;}
        var old=layout;
        var origin=point(0);
        var step=point(2);
        var dir=origin!=null && step!=null && origin.getZ()==step.getZ()?Direction.NORTH:Direction.WEST;
        layout=old==null || old.decoder()?new MirrorLayout(dir,16,8,false):
                old.inward()==dir?new MirrorLayout(dir.getOpposite(),16,8,false):null;
        air='?';
        epoch++;
        message="";
    }

    static void detect() {
        var start=point(0);
        if (start==null) { message=error("aim"); return; }
        message=tr("Analyse…","Inspecting…");
        send(a -> RomReader.detect(a,start),g -> {
            acceptGrid(g);
            air='?';
            if (point(3)!=null || point(4)!=null) message=tr("Proposition · %d bits × %d mots. Vérifie l’ordre des bits et l’adresse de chaque ligne.",
                    "Suggested layout · %d bits × %d words. Check bit order and row addresses.").formatted(g.width(),g.capacity());
        });
    }
    private static net.minecraft.client.gui.screens.Screen aiming;
    private static Consumer<RomAccess.Sample> pick;
    private static String prompt="";
    private static List<RomGrid.Bank> banks=List.of();

    static void select(RomAssistant screen,String title,Consumer<RomAccess.Sample> callback) {
        select(screen,title,false,callback);
    }

    static void select(RomAssistant screen,String title,boolean neighbour,Consumer<RomAccess.Sample> callback) {
        if (!current() || !Permissions.allowed(Permissions.Right.MEASURE)) { message=error("rights"); return; }
        epoch++;
        index=-1;
        prompt=title;
        pick=callback;
        adjacent=neighbour;
        aiming=screen;
        waiting=false;
        message="";
        Minecraft.getInstance().gui.setScreen(null);
    }

    static void acceptGrid(RomGrid g) {
        epoch++;
        overwrite=null;
        boolean inside=(point(3)!=null && g.contains(point(3))) || (point(4)!=null && g.contains(point(4)));
        if (inside) marks[3]=marks[4]=null;
        if (!Objects.equals(layout,g.layout()) || !Objects.equals(g.origin(),point(0))
                || !Objects.equals(g.bit(),point(1)) || !Objects.equals(g.word(),point(2)) || !banks.equals(g.banks())) {
            air='?';
            attach=false;
            if (point(0)!=null && !Objects.equals(g.origin(),point(0))) marks[3]=marks[4]=null;
        }
        layout=g.layout();
        configure(g.width(),g.capacity(),g.reverseBits(),g.reverseWords());
        wiring=g.wiring();
        banks=g.banks();
        var state=net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        marks[0]=new RomAccess.Sample(g.origin(),state);
        marks[1]=new RomAccess.Sample(g.bit(),state);
        marks[2]=new RomAccess.Sample(g.word(),state);
        message=inside?tr("Les exemples sont dans la nouvelle grille. Choisis un 1 et un 0 hors ROM.",
                "Your samples are inside the new grid. Pick a 1 and a 0 outside the ROM."):
                tr("Grille sélectionnée · vérifie les exemples 1 et 0.","Grid selected. Check the samples for 1 and 0.");
    }
    private static int index;
    private static boolean adjacent,waiting;
    private static volatile long epoch;
    private static long until;
    static long revision() { return epoch; }
    static RomAccess access() { return current()?access:null; }
    static void cancelOverwrite() {
        if (overwrite!=null) { overwrite=null; overwriteProfile=""; message=""; }
    }
    private static RomMemory overwrite;
    private static String overwriteProfile="";
    private static RomGrid.@org.jspecify.annotations.NonNull Wiring wiring=RomGrid.Wiring.DIRECT;
    private record Saved(RomMemory memory,String profile) {}
    private static @Nullable Saved saved;
    private static boolean attach;

    public static boolean attachProfile() { return attach; }

    public static String savedProfile() {
        var entry=saved;
        if (entry==null || !current() || entry.profile().isEmpty()) return "";
        try {
            return entry.memory().equals(memory())?entry.profile():"";
        } catch (IllegalArgumentException ex) { return ""; }
    }

    static void applyWiring(RomGrid requested,boolean link) {
        var active=grid();
        if (!current() || active==null || !requested.equals(new RomGrid(active.origin(),active.bit(),
                active.word(),width,capacity,reverseBits,reverseWords,layout,requested.wiring(),banks)))
            throw new IllegalArgumentException("axis");
        wiring=requested.wiring();
        attach=link;
        overwrite=null;
        epoch++;
        message=tr("Câblage appliqué · clique sur Sauver pour le conserver.",
                "Wiring applied. Click Save to keep it.");
    }
    private static List<String> names=List.of();

    private RomGuide() {}

    public static String name() { return name; }
    public static void name(String next) { if (!name.equals(next)) epoch++; name=next; }
    public static int width() { return width; }
    public static int capacity() { return capacity; }
    public static boolean reverseBits() { return reverseBits; }
    public static boolean reverseWords() { return reverseWords; }
    private static String language="";
    public static String message() {
        String currentLanguage=Minecraft.getInstance().getLanguageManager().getSelected();
        if (!language.equals(currentLanguage)) {
            language=currentLanguage;
            message="";
        }
        return message;
    }
    public static List<String> names() { return names; }
    public static @Nullable BlockPos point(int i) { return marks[i]==null ? null : marks[i].pos(); }
    public static String example(int i) { return marks[i]==null ? "" : RomMemory.describe(marks[i].state()); }
    public static void configure(int bits,int words,boolean rb,boolean rw) {
        if (width!=bits || capacity!=words) {
            if (!wiring.equals(RomGrid.Wiring.DIRECT)) message=tr("Dimensions modifiées · vérifie le câblage réinitialisé.",
                    "Changing the dimensions reset the wiring. Check it before continuing.");
            wiring=RomGrid.Wiring.DIRECT;
        }
        if (width!=bits || capacity!=words || reverseBits!=rb || reverseWords!=rw) epoch++;
        width=bits; capacity=words; reverseBits=rb; reverseWords=rw;
    }

    private static boolean current() {
        var c=Minecraft.getInstance();
        var player=c.player;
        var session=access;
        return session!=null && session.server()==c.getSingleplayerServer() && Workbench.labAccess()
                && player!=null && session.owner().equals(player.getUUID())
                && session.dimension().equals(player.level().dimension()) && session.revision()==Permissions.revision();
    }

    public static void abandon() {
        epoch++;
        banks=List.of();
        pick=null;
        RomFill.clear();
        Arrays.fill(marks,null);
        saved=null;
        attach=false;
        wiring=RomGrid.Wiring.DIRECT;
        layout=null;
        air='?';
        configure(0,0,false,false);
        name=message="";
        aiming=null;
        overwrite=null;
        access=null;
        RomJobs.leave();
        names=List.of();
        waiting=false;
    }

    public static void begin() {
        if (current()) return;
        abandon();
        var c=Minecraft.getInstance();
        var s=c.getSingleplayerServer();
        var p=c.player;
        if (s==null || p==null || !Workbench.labAccess()) return;
        access=new RomAccess(s,p.getUUID(),p.level().dimension(),Permissions.revision());
        var image=Programs.image();
        configure(image==null?4:image.width(),image==null?4:image.words().size(),false,false);
        name="ROM 1";
        refreshNames();
    }

    private static void refreshNames() {
        send(a -> RomMemory.names(a.authorize(false).level()),list -> names=list);
    }

    static <T> void send(Function<RomAccess,T> task, Consumer<T> done) {
        var a=access;
        if (a==null || !current()) { message=error("rights"); return; }
        long generation=epoch;
        var client=Minecraft.getInstance();
        a.server().execute(() -> {
            try {
                var result=task.apply(a);
                client.execute(() -> {
                    if (generation==epoch && current()) done.accept(result);
                });
            } catch (IllegalArgumentException ex) {
                String code=String.valueOf(ex.getMessage());
                client.execute(() -> {
                    if (generation!=epoch || !current()) return;
                    waiting=false;
                    message=error(code);
                });
            }
        });
    }

    private static long cacheRevision=-1;
    private static @Nullable RomGrid cachedGrid;
    public static @Nullable RomGrid grid() {
        if (epoch==cacheRevision) return cachedGrid;
        cachedGrid=buildGrid();
        cacheRevision=epoch;
        return cachedGrid;
    }

    private static @Nullable RomGrid buildGrid() {
        if (marks[0]==null || marks[1]==null || marks[2]==null) return null;
        try {
            return new RomGrid(marks[0].pos(),marks[1].pos(),marks[2].pos(),width,capacity,reverseBits,reverseWords,layout,wiring,banks);
        } catch (IllegalArgumentException e) { return null; }
    }

    static RomMemory memory() {
        for (var m:marks) if (m==null) throw new IllegalArgumentException("missing");
        var grid=new RomGrid(marks[0].pos(),marks[1].pos(),marks[2].pos(),width,capacity,reverseBits,reverseWords,layout,wiring,banks);
        return new RomMemory(name,grid,marks[3].pos(),marks[4].pos(),marks[3].state(),marks[4].state(),air);
    }

    public static void save() {
        try {
            var memory=memory();
            String profile=attach?Programs.profile():"";
            if (attach && profile.isBlank()) throw new IllegalArgumentException("rom.profile");
            boolean replace=memory.equals(overwrite) && profile.equals(overwriteProfile) && System.nanoTime()<until;
            if (names.stream().anyMatch(n -> n.equalsIgnoreCase(name)) && !replace) {
                overwrite=memory;
                overwriteProfile=profile;
                until=System.nanoTime()+5_000_000_000L;
                message=profile.isEmpty()?tr("Reclique pour remplacer la mémoire sans joindre de profil.",
                        "Click again to replace the memory without an assembler profile."):
                        tr("Reclique pour remplacer la mémoire et son profil.","Click again to replace both the memory and its profile.");
                return;
            }
            overwrite=null;
            send(a -> {
                a.verify(memory);
                var level=a.authorize(false).level();
                memory.save(level,replace,profile);
                return RomMemory.names(level);
            },list -> {
                saved=new Saved(memory,profile);
                names=list;
                message=tr("Mémoire enregistrée · ","Saved memory · ")+memory.name();
            });
        } catch (IllegalArgumentException e) { message=error(String.valueOf(e.getMessage())); }
    }

    public static void load() { load(name); }

    static void load(String key) {
        epoch++;
        send(a -> {
            var memory=RomMemory.load(a.authorize(false).level(),key);
            a.verify(memory);
            return new Saved(memory,memory.profile(a.authorize(false).level()));
        }, entry -> {
            epoch++;
            saved=entry;
            var m=entry.memory();
            attach=!entry.profile().isEmpty();
            var g=m.grid();
            name=m.name();
            layout=g.layout();
            air=m.air();
            configure(g.width(),g.capacity(),g.reverseBits(),g.reverseWords());
            banks=g.banks();
            wiring=g.wiring();
            marks[0]=new RomAccess.Sample(g.origin(),m.zero());
            marks[1]=new RomAccess.Sample(g.bit(),m.zero());
            marks[2]=new RomAccess.Sample(g.word(),m.zero());
            marks[3]=new RomAccess.Sample(m.onePos(),m.one());
            marks[4]=new RomAccess.Sample(m.zeroPos(),m.zero());
            overwrite=null;
            message=tr("Mémoire ouverte · ","Loaded memory · ")+name;
        });
    }

    private static void clearFlow() {
        if (!wiring.inputs().isEmpty()) wiring=new RomGrid.Wiring(wiring.bits(),wiring.words());
    }

    public static void duplicate() {
        epoch++;
        banks=List.of();
        clearFlow();
        Arrays.fill(marks,0,3,null);
        overwrite=null;
        name=name.substring(0,Math.min(name.length(),25))+tr(" copie"," copy");
        message=tr("Copie · vise les trois repères du nouvel emplacement.","Copy · mark all three points at the new location.");
    }

    public static void aim(RomScreen screen,int i,boolean neighbour) {
        if (!current() || !Permissions.allowed(Permissions.Right.MEASURE)) { message=error("rights"); return; }
        epoch++;
        pick=null;
        if (i<3 && !banks.isEmpty()) {message=error("banks");return;}
        index=i;
        adjacent=neighbour;
        aiming=screen;
        waiting=false;
        message="";
        Minecraft.getInstance().gui.setScreen(null);
    }

    public static boolean click(long window,int button) {
        var c=Minecraft.getInstance();
        if (aiming==null || c.gui.screen()!=null || c.getWindow().handle()!=window) return false;
        if (waiting || !current()) return true;
        var screen=aiming;
        if (button!=MOUSE_BUTTON_RIGHT) {
            aiming=null;
            message=tr("Visée annulée.","Selection cancelled.");
            c.gui.setScreen(screen);
            return true;
        }
        if (!(c.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK) {
            message=error("aim");
            return true;
        }
        int i=index;
        boolean next=adjacent;
        waiting=true;
        send(a -> a.capture(hit,next,i>=3), sample -> {
            if (aiming!=screen) return;
            if (i<0) {
                var action=pick;
                pick=null;
                aiming=null;
                waiting=false;
                c.gui.setScreen(screen);
                if (action!=null) action.accept(sample);
                return;
            }
            if (i==0 && !Objects.equals(sample.pos(),point(0))) air='?';
            if (i<3 && !Objects.equals(sample.pos(),point(i))) clearFlow();
            marks[i]=sample;
            epoch++;
            overwrite=null;
            aiming=null;
            waiting=false;
            message=tr("Repère choisi · ","Selected · ")+sample.pos().toShortString();
            c.gui.setScreen(screen);
        });
        return true;
    }

    private static BlockPos target(Minecraft c) {
        if (!(c.hitResult instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK) return null;
        return adjacent ? hit.getBlockPos().relative(hit.getDirection()) : hit.getBlockPos();
    }

    private static void tick(Minecraft c) {
        if (access==null) return;
        if (!current()) { abandon(); return; }
        if (aiming==null) return;
        if (c.gui.screen()!=null) { aiming=null; waiting=false; return; }
        var pos=target(c);
        try (var _ = c.collectPerTickGizmos()) {
            if (pos!=null) Gizmos.cuboid(new AABB(pos).inflate(.006),GizmoStyle.strokeAndFill(0xFFFFBD68,2,0x33FFBD68));
            if (marks[0]!=null) {
                var origin=Vec3.atCenterOf(marks[0].pos());
                for(int i=1;i<=2;i++) if (marks[i]!=null && !marks[0].pos().equals(marks[i].pos()))
                    Gizmos.arrow(origin,Vec3.atCenterOf(marks[i].pos()),i==1?0xFF76E2CF:0xFFFFBD68,3f);
            }
        }
    }

    public static void register() {
        RomJobs.register();
        RomOverlay.register();
        ClientTickEvents.END_CLIENT_TICK.register(RomGuide::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((_,_) -> abandon());
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("redstoneengineering","rom_selection"),(g,_) -> {
            var c=Minecraft.getInstance();
            if (aiming==null || c.gui.screen()!=null || Workbench.hidden()) return;
            var target=target(c);
            String step=switch(index) {
                case -1 -> prompt;
                case 0 -> tr("Premier bit","First bit");
                case 1 -> tr("Bit suivant","Next bit");
                case 2 -> tr("Mot suivant","Next word");
                default -> tr("Exemple ","Example ")+(4-index);
            };
            String caption=(index+1)+"/5 · "+step+(adjacent ? tr(" · air"," · air"):"")
                    +" · "+(target==null?"?":target.toShortString());
            String help=tr("Clic droit · choisir   Clic gauche · revenir","Right-click to select · Left-click to go back");
            int width=c.getWindow().getGuiScaledWidth();
            int left=width/2;
            g.fill(0,0,width,message.isEmpty()?27:39,0xD614191C);
            g.centeredText(c.font,Objects.requireNonNull(caption),left,4,0xFFFFBD68);
            g.centeredText(c.font,Objects.requireNonNull(help),left,15,0xFFFFFFFF);
            if (!message.isEmpty()) g.centeredText(c.font,c.font.plainSubstrByWidth(Objects.requireNonNull(message),width-10),left,26,0xFFFF9281);
        });
    }

    static String error(String code) {
        return switch(code) {
            case "address" -> tr("Vérifie l’adresse puis saisis une seule instruction.","Check the address and enter a single instruction.");
            case "nop" -> tr("Ajoute NOP au profil sans valeur après son nom. Cette instruction ne fait rien.","Define NOP in the profile with no arguments. This instruction does nothing.");
            case "banks" -> tr("Ouvre Assistant pour régler les groupes de lignes (banques).","Open Assistant to set up groups of rows (banks).");
            case "unloaded" -> tr("Zone incomplète · approche-toi de la mémoire.","Part of the area is missing. Move closer to the memory.");
            case "rights" -> tr("En créatif solo, vérifie les droits Laboratoire et Mesures simples.","In Creative singleplayer, check Laboratory and Simple measurements under Rights.");
            case "aim" -> tr("Approche-toi et vise une face visible.","Move closer and aim at a visible block face.");
            case "air" -> tr("Vise une face qui touche une case d’air.","Aim at a block face next to air.");
            case "origin" -> tr("Approche-toi de la ROM. Dans Assistant, vise une case pour corriger le départ.",
                    "Move closer to the ROM. Open Assistant and aim at a cell to correct the start.");
            case "uncertain" -> tr("Sortie incertaine · dans Assistant, vise la sortie ou les bits fort et faible.","Output unclear. In Assistant, mark the output or both the high and low bits.");
            case "axis" -> tr("Choisis deux directions différentes pour les bits et les mots.","Choose different directions for bits and words.");
            case "bounds" -> tr("Grille hors du monde · vérifie le départ et les dimensions.","Grid outside world bounds. Check the start and dimensions.");
            case "width","capacity","limit" -> tr("Choisis 1 à 4 096 cases par axe, sans dépasser 65 536 cases au total.","Choose 1 to 4,096 cells per axis, up to 65,536 cells in total.");
            case "missing" -> tr("Choisis les cinq repères avant de continuer.","Set all five markers first.");
            case "rom.profile" -> tr("Profil incompatible · vérifie la largeur ou détache le profil dans Câblage.",
                    "Profile mismatch. Check the word width or detach the profile in Wiring.");
            case "rom.name" -> tr("Utilise 1 à 32 lettres ou chiffres pour le nom.","Use 1 to 32 letters or digits for the name.");
            case "rom.examples" -> tr("Choisis deux exemples différents en dehors de la grille.","Pick two different samples outside the grid.");
            case "rom.state" -> tr("Exemple refusé. Pour un miroir, vise un répéteur puis de la laine. Avec une torche, vérifie le support et l’espace libre.","Sample rejected. For a mirror, use a repeater and wool. For a torch, check the support and empty space.");
            case "rom.missing" -> tr("Mémoire introuvable · vérifie le nom et la dimension.","Memory not found. Check the name and dimension.");
            case "rom.exists" -> tr("Nom déjà utilisé · choisis un autre nom.","Name in use. Choose another.");
            case "rom.limit" -> tr("Bibliothèque pleine.","Library full.");
            default -> tr("Fichier inaccessible ou invalide · vérifie la sauvegarde.","Can't read the file. Check the saved memory.");
        };
    }
}
