package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.NullMarked;

import java.util.*;
import java.util.function.Predicate;

/** Les aperçus et historiques vivent exclusivement sur le fil du serveur intégré. */
public final class BuilderServer {
    public enum Tool { DUST, REMOVE, REPEATER, TUNE, ROTATE, MODE, COLOR, ROUTE, BUS, UNDO, REDO, SAVE, COPY, WORD,
                       SURVIVAL, PLANE, STEPS, LANE, BACKUP, RESTORE, COUNT }
    /** Choix géométriques accessibles dans la page de routage. Priorité 0 automatique, 1 X, 2 Z. */
    /** Un seul volume réservé, testé à la demande sans charger ni énumérer ses cases. */
    public record Exclusion(@NonNull BlockPos a, @NonNull BlockPos b) {
        public Exclusion {
            a=a.immutable();
            b=b.immutable();
        }

        public boolean contains(BlockPos pos) {
            return between(pos.getX(),a.getX(),b.getX()) && between(pos.getY(),a.getY(),b.getY())
                    && between(pos.getZ(),a.getZ(),b.getZ());
        }

        private static boolean between(int value,int first,int second) {
            return value>=Math.min(first,second) && value<=Math.max(first,second);
        }
    }

    public record Pins(Map<Integer,BlockPos> a,Map<Integer,BlockPos> b,boolean reverse) {
        public static final Pins EMPTY=new Pins(Map.of(),Map.of(),false);
        public Pins { a=Map.copyOf(a); b=Map.copyOf(b); }
    }
    public record Options(int lane, int priority, BlockPos via, Exclusion avoid, BusPlanner.Config bus, Set<BlockPos> blocked, Pins pins,boolean progressive,long edit) {
        public Options(int lane,int priority,BlockPos via,Exclusion avoid,BusPlanner.Config bus,Set<BlockPos> blocked,Pins pins,boolean progressive) {
            this(lane,priority,via,avoid,bus,blocked,pins,progressive,0);
        }
        public Options editing(long id) { return new Options(lane,priority,via,avoid,bus,blocked,pins,false,id); }
        public Options(int lane,int priority,BlockPos via,Exclusion avoid,BusPlanner.Config bus,Set<BlockPos> blocked,Pins pins) {
            this(lane,priority,via,avoid,bus,blocked,pins,false);
        }
        public Options { blocked=Set.copyOf(blocked); }
        public Options(int lane,int priority,BlockPos via,Exclusion avoid,BusPlanner.Config bus) {
            this(lane,priority,via,avoid,bus,Set.of(),Pins.EMPTY);
        }
        public Options(int lane,int priority,BlockPos via,Exclusion avoid) { this(lane,priority,via,avoid,null); }
        public Options(int lane,int priority,BlockPos via) { this(lane,priority,via,null); }
    }
    public record SecondBus(BlockPos start, BlockPos end) {}
    public record Request(@NonNull UUID owner, ResourceKey<Level> dimension, BlockPos a, BlockPos b, Tool tool,
                          Direction output, int delay, boolean subtract, DyeColor dye, int width, boolean french,
                          Stencil.Pattern pattern, SecondBus second, String bits, Options options) {
        public Request(@NonNull UUID owner, ResourceKey<Level> dimension, BlockPos a, BlockPos b, Tool tool,
                       Direction output, int delay, boolean subtract, DyeColor dye, int width, boolean french,
                       Stencil.Pattern pattern, SecondBus second, String bits) {
            this(owner, dimension, a, b, tool, output, delay, subtract, dye, width, french, pattern, second, bits,
                    new Options(0, 0, null));
        }
        public Request(@NonNull UUID owner, ResourceKey<Level> dimension, BlockPos a, BlockPos b, Tool tool,
                       Direction output, int delay, boolean subtract, DyeColor dye, int width, boolean french,
                       Stencil.Pattern pattern, SecondBus second) {
            this(owner, dimension, a, b, tool, output, delay, subtract, dye, width, french, pattern, second, "");
        }
        public Request(@NonNull UUID owner, ResourceKey<Level> dimension, BlockPos a, BlockPos b, Tool tool,
                       Direction output, int delay, boolean subtract, DyeColor dye, int width, boolean french) {
            this(owner, dimension, a, b, tool, output, delay, subtract, dye, width, french, null, null);
        }
        String tr(String fr, String en) { return french ? fr : en; }
    }
    /** Instantané borné des changements à dessiner. Les références du monde restent côté serveur. */
    public record Ghost(@NonNull BlockPos pos, boolean remove, boolean low, Direction output,int tint,int delay) {
        public Ghost(@NonNull BlockPos pos,boolean remove,boolean low,Direction output,int tint) {
            this(pos,remove,low,output,tint,0);
        }
        public Ghost(@NonNull BlockPos pos,boolean remove,boolean low,Direction output) {
            this(pos,remove,low,output,0);
        }
    }
    public record Contact(int bit, BlockPos wire, @NonNull BlockPos neighbor, int otherBit) {
        Contact(int bit,BlockPos wire,BlockPos neighbor) { this(bit,wire,Objects.requireNonNull(neighbor),-1); }
    }
    public record RouteStats(int blocks,int repeaters,int low,int high,int minPower,int maxPower,int glass) {}
    public record Result(long token, String report, String data, List<@NonNull Ghost> ghosts, List<Contact> contacts,Set<BlockPos> connections,RouteStats stats) {
        Result(long token,String report,String data,List<@NonNull Ghost> ghosts,List<Contact> contacts,Set<BlockPos> connections) {
            this(token,report,data,ghosts,contacts,connections,null);
        }
        Result(long token,String report,String data,List<@NonNull Ghost> ghosts,List<Contact> contacts) {
            this(token,report,data,ghosts,contacts,Set.of());
        }
        Result(long token,String report,String data,List<@NonNull Ghost> ghosts) {
            this(token,report,data,ghosts,List.of());
        }
        Result(long token, String report) { this(token, report, "", List.of()); }
        Result(long token, String report, String data) { this(token, report, data, List.of()); }
    }
    public record Preset(@NonNull UUID owner, ResourceKey<Level> dimension, boolean repeaters, int delay,
                         boolean comparators, boolean subtract, Direction output, boolean locked, long revision) {}
    private static Preset preset;
    private static ServerPlayer presetOwner;
    private static volatile long presetToken;
    @NullMarked record Edit(BlockPos pos, BlockState before, BlockState after, BlockState support, boolean isolated) {}
    private record Change(List<Edit> edits, boolean measurement, Right right, Map<BlockPos,BlockState> guard, List<Contact> contacts,BusLibrary.Delta delta) {
        Change(List<Edit> edits,boolean measurement,Right right,Map<BlockPos,BlockState> guard,List<Contact> contacts) {
            this(edits,measurement,right,guard,contacts,null);
        }
        Change(List<Edit> edits,boolean measurement,Right right) { this(edits,measurement,right,null,List.of()); }
        boolean routed() { return guard!=null; }
        Change inverse(List<Edit> reverse, ServerLevel level) {
            // Le raccordement peut changer la forme de la poudre voisine.
            var next=guard;
            if (routed()) {
                var snapshot=new HashMap<>(guard);
                snapshot.replaceAll((pos,state)->{
                    if (!state.is(Blocks.REDSTONE_WIRE)) return state;
                    var actual=loadedState(level,Objects.requireNonNull(pos));
                    return actual!=null && actual.is(Blocks.REDSTONE_WIRE)?actual:state;
                });
                next=java.util.Collections.unmodifiableMap(snapshot);
            }
            return new Change(routed()?List.copyOf(reverse.reversed()):reverse,measurement,right,next,contacts,delta==null?null:delta.inverse());
        }
        String conflict(ServerPlayer player, Request r) {
            var level=player.level();
            if (routed()) {
                for (var e:edits) {
                    if (!BusWorld.available(player,e.pos))
                        return r.tr("Zone inaccessible · ","Area unavailable · ")+e.pos.toShortString();
                    if (level.getBlockState(e.pos)!=e.before)
                        return r.tr("Bloc modifié · ","Block changed · ")+e.pos.toShortString();
                    if (level.getBlockState(e.pos.below())!=e.support)
                        return r.tr("Support modifié · ","Support changed · ")+e.pos.below().toShortString();
                    if (scheduledRepeater(level,e.pos,e.before))
                        return r.tr("Répéteur actif. Patiente · ","Repeater updating. Wait · ")+e.pos.toShortString();
                    if (!e.after.isAir() && !level.isUnobstructed(e.after,e.pos,CollisionContext.empty()))
                        return r.tr("Libère la case · ","Clear the cell · ")+e.pos.toShortString();
                }
                for (var entry:guard.entrySet()) {
                    var actual=loadedState(level,Objects.requireNonNull(entry.getKey()));
                    if (actual==null) return r.tr("Secteur déchargé · ","Unloaded area · ")+entry.getKey().toShortString();
                    if (actual!=entry.getValue())
                        return r.tr("Voisin modifié · ","Neighbor changed · ")+entry.getKey().toShortString();
                }
            } else for (var e:edits) {
                if (!reachable(player,e.pos))
                    return r.tr("Zone inaccessible · ","Area unavailable · ")+e.pos.toShortString();
                if (level.getBlockState(e.pos.below())!=e.support)
                    return r.tr("Support modifié · ","Support changed · ")+e.pos.below().toShortString();
                if (!compatible(level,e))
                    return r.tr("Conflit · ","Conflict · ")+e.pos.toShortString();
            }
            return "";
        }
    }
    private record Preview(long token, Request request, Change change, long expires, long revision) {}
    public static final int LIMIT = 128;
    private static final Deque<Change> undo = new ArrayDeque<>();
    private static final Deque<Change> redo = new ArrayDeque<>();
    private static ServerPlayer owner;
    private static Preview pending;
    private static ZoneBackup backup;
    private static long serial;

    private BuilderServer() {}

    // Le client ne décide jamais de son accès. Le serveur publie uniquement l'identité autorisée.
    private record LabGrant(MinecraftServer server, UUID owner, ResourceKey<Level> dimension, long revision) {}
    private static volatile LabGrant labGrant;

    public static boolean grantsLab(MinecraftServer server, UUID owner, ResourceKey<Level> dimension) {
        var grant = labGrant;
        return grant != null && grant.server == server && grant.owner.equals(owner)
                && grant.dimension.equals(dimension) && grant.revision == Permissions.revision()
                && Permissions.allowed(Right.LAB);
    }

    // Indépendant de la sélection du laboratoire, y compris si le joueur l'a désactivé.
    public static boolean privateCreative(MinecraftServer server, UUID owner, ResourceKey<Level> dimension) {
        var grant=labGrant;
        return grant!=null && grant.server==server && !server.isPublished()
                && grant.owner.equals(owner) && grant.dimension.equals(dimension);
    }

    private static void updateLabAccess(MinecraftServer server) {
        if (!server.isDedicatedServer() && server.getPlayerCount() == 1) {
            var player = server.getPlayerList().getPlayers().getFirst();
            var id = player.getUUID();
            var dimension = player.level().dimension();
            if (eligible(server, player, id, dimension)) {
                var grant=labGrant;
                if (grant==null || grant.server!=server || !grant.owner.equals(id)
                        || !grant.dimension.equals(dimension) || grant.revision!=Permissions.revision())
                    labGrant = new LabGrant(server, id, dimension, Permissions.revision());
                return;
            }
        }
        labGrant = null;
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STOPPING.register(_ -> reset());
        ServerPlayConnectionEvents.DISCONNECT.register((_, _) -> reset());
        ServerPlayerEvents.AFTER_RESPAWN.register((_, _, _) -> reset());
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((_, _, _) -> reset());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            updateLabAccess(server);
            if (labGrant!=null && labGrant.server==server && Permissions.allowed(Right.MEASURE)
                    && Permissions.allowed(Right.BULK)) {
                var current=server.getPlayerList().getPlayer(Objects.requireNonNull(labGrant.owner));
                if (current!=null && ProgressiveBus.needsCheck(current)) ProgressiveBus.discover(current,++serial);
            }
            ProgressiveBus.tick(server);
            if (preset != null && !allowed(server, presetOwner, preset)) stopPreset();
        });
    }

    private static void reset() {
        ProgressiveBus.reset();
        BusLibrary.reset();
        labGrant = null;
        stopPreset();
        pending = null;
        backup = null;
        owner = null;
        undo.clear();
        interruptedBus=null;
        redo.clear();
    }

    static boolean eligible(MinecraftServer server, ServerPlayer player, Request request) {
        return privateOwner(server, player, request.owner, request.dimension) && (request.tool == Tool.SURVIVAL
                ? player.gameMode.getGameModeForPlayer() == net.minecraft.world.level.GameType.SURVIVAL
                : player.isCreative());
    }

    static boolean eligible(MinecraftServer server, ServerPlayer player, @NonNull UUID id, ResourceKey<Level> dimension) {
        return privateOwner(server, player, id, dimension) && player.isCreative();
    }

    private static boolean privateOwner(MinecraftServer server, ServerPlayer player, @NonNull UUID id, ResourceKey<Level> dimension) {
        return !server.isDedicatedServer() && server.isSingleplayer() && !server.isPublished()
                && server.getPlayerCount() == 1 && player != null && server.isSingleplayerOwner(player.nameAndId())
                && server.getPlayerList().getPlayer(id) == player
                && player.level().dimension().equals(dimension) && player.connection.isAcceptingMessages()
                && player.isAlive() && !player.isRemoved() && player.mayBuild();
    }

    private static void stopPreset() {
        presetToken = 0;
        preset = null;
        presetOwner = null;
    }

    private static boolean allowed(MinecraftServer server, ServerPlayer player, Preset next) {
        return next.revision == Permissions.revision() && Permissions.allowed(Right.PLACE)
                && eligible(server, player, next.owner, next.dimension);
    }

    /** Sur le serveur intégré uniquement. Aucun paquet ne peut sélectionner une position de diode. */
    public static long configure(MinecraftServer server, Preset next) {
        if (!server.isSameThread()) throw new IllegalStateException("Server thread required");
        var player = server.getPlayerList().getPlayer(next.owner);
        stopPreset();
        if (!next.repeaters && !next.comparators || next.delay < 1 || next.delay > 4
                || !next.output.getAxis().isHorizontal() || !allowed(server, player, next)) return 0;
        presetOwner = player;
        preset = next;
        presetToken = ++serial;
        return presetToken;
    }

    public static boolean active(long token) { return token != 0 && token == presetToken; }

    /** Applique un préréglage après le succès vanilla, en conservant le type et l’entité du comparateur. */
    public static void onPlaced(ServerLevel level, ServerPlayer player, @NonNull BlockPos pos, Block block, @NonNull InteractionHand hand) {
        if (block != Blocks.REPEATER && block != Blocks.COMPARATOR || !level.getServer().isSameThread()) return;
        Preset selected = preset;
        if (selected == null || player != presetOwner || player.level() != level
                || (block == Blocks.REPEATER ? !selected.repeaters : !selected.comparators)
                || player.getItemInHand(hand).getItem() != block.asItem()
                || !allowed(level.getServer(), player, selected) || !reachable(player, pos)) return;
        var before = level.getBlockState(pos);
        if (!before.is(block)) return;
        var after = block == Blocks.REPEATER ? before.setValue(RepeaterBlock.DELAY, selected.delay)
                : before.setValue(ComparatorBlock.MODE, selected.subtract ? ComparatorMode.SUBTRACT : ComparatorMode.COMPARE);
        if (selected.locked && before.getValue(DiodeBlock.FACING) != selected.output.getOpposite()) {
            // Une entrée déjà alimentée programme un tick vanilla avant le retour de BlockItem.place.
            // Ce tick pourrait émettre une impulsion vers la nouvelle sortie, même après rotation.
            if (scheduledRepeater(level, pos, before)) {
                player.sendOverlayMessage(Component.literal(player.clientInformation().language().startsWith("fr")
                        ? "Signal en attente · orientation conservée" : "Signal pending · direction unchanged"));
            } else after = after.setValue(DiodeBlock.FACING, opposite(selected.output));
        }
        if (before == after || !after.canSurvive(level, pos)) return;
        var edit = new Edit(pos.immutable(), before, after, level.getBlockState(pos.below()), false);
        if (preset == selected && allowed(level.getServer(), player, selected) && reachable(player, pos))
            write(player, edit, List.of(), false, false);
    }

    static boolean reachable(ServerPlayer player, BlockPos pos) {
        WorldActivity.checkReach();
        if (pos == null) return false;
        var level = player.level();
        if (!level.isInWorldBounds(pos) || !level.isInWorldBounds(pos.below())
                || !player.isWithinBlockInteractionRange(pos, 0)
                || !player.isWithinBlockInteractionRange(pos.below(), 0)) return false;
        int x = pos.getX(), z = pos.getZ();
        for (int cx = (x - 3) >> 4; cx <= (x + 3) >> 4; cx++)
            for (int cz = (z - 3) >> 4; cz <= (z + 3) >> 4; cz++)
                if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
        if (!player.mayInteract(level, pos) || !player.mayInteract(level, pos.below())) return false;
        var hit = level.clip(new ClipContext(player.getEyePosition(), Vec3.atCenterOf(pos),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    /** Un jeton nul demande un aperçu. Une confirmation doit retrouver le même aperçu non périmé. */
    // Un seul appel de calcul depuis l'interface par tick du serveur intégré.
    private static int calculationTick=-1;
    record Timing(int steps,long searchNs,long previewNs,long peakNs,int overruns) {}
    static Timing lastCalculation;
    static long lastConfirmationNs;
    public static Result calculate(MinecraftServer server,Request request,BusPlanner.Slices slice) {
        if (!server.isSameThread()) throw new IllegalStateException("Server thread required");
        if (calculationTick==server.getTickCount()) return null;
        calculationTick=server.getTickCount();
        var result=slice.advance(()->run(server,request,0,false));
        if (result!=null) lastCalculation=new Timing(slice.steps(),slice.searchNanos(),slice.previewNanos(),
                slice.peakNanos(),slice.overruns());
        return result;
    }

    static final class BusPreview {
        final BusWorld.Result result;
        final BusLibrary.Creation creation;
        Change prepared;
        final List<@NonNull Ghost> ghosts=new ArrayList<>();
        final Map<String,Integer> counts=new LinkedHashMap<>();
        final java.util.Iterator<Map.Entry<BlockPos,BlockState>> guard;
        int index;
        BusPreview(Request request,BusWorld.Result result) {
            this.result=result;
            creation=new BusLibrary.Creation(request);
            guard=result.guard().entrySet().iterator();
        }

        Result advance(MinecraftServer server,ServerPlayer player,Request r,BusPlanner.Slices slice) {
            slice.preparing();
            var edits=result.edits();
            while (index<edits.size()) {
                slice.checkpoint(slice.bit());
                int end=Math.min(index+16,edits.size());
                var part=new Change(edits.subList(index,end),true,Right.BULK,Map.of(),List.of());
                String problem=part.conflict(player,r);
                if (!problem.isEmpty()) return fail(problem);
                for (;index<end;index++) {
                    var e=edits.get(index);
                    creation.add(e);
                    if (e.before==e.after) continue;
                    ghosts.add(ghost(e,BusWorld.tint(e.before,e.after)));
                    counts.merge(describe(e.before,r)+" → "+describe(e.after,r),1,(left,right)->left+right);
                }
            }
            if (prepared==null) prepared=new Change(edits,true,Right.BULK,result.guard(),result.contacts(),creation.finish(r,slice));
            while (guard.hasNext()) {
                slice.checkpoint(slice.bit());
                var entry=guard.next();
                var pos=Objects.requireNonNull(entry.getKey());
                var state=loadedState(player.level(),pos);
                if (state==null) return fail(r.tr("Secteur déchargé · ","Unloaded area · ")+pos.toShortString());
                if (state!=entry.getValue()) return fail(r.tr("Voisin modifié · ","Neighbor changed · ")+pos.toShortString());
            }
            var change=prepared;
            var note=new StringBuilder(result.report()).append(ghosts.size()).append(r.tr(" changements · "," changes · "))
                    .append(edits.getFirst().pos.toShortString()).append(" → ").append(edits.getLast().pos.toShortString());
            counts.forEach((name,n)->note.append(" · ").append(n).append(" × ").append(name));
            long token=++serial;
            pending=new Preview(token,r,change,server.getTickCount()+600L,Permissions.revision());
            return new Result(token,note.toString(),"",List.copyOf(ghosts),change.contacts,result.connections(),result.stats());
        }
    }

    public static Result run(MinecraftServer server, Request r, long token) {
        return run(server,r,token,false);
    }

    public static Result run(MinecraftServer server, Request r, long token, boolean acceptContacts) {
        if (!server.isSameThread()) throw new IllegalStateException("Server thread required");
        var player = server.getPlayerList().getPlayer(r.owner);
        if (player==null || !eligible(server, player, r)) {
            reset();
            return fail(r.tr("Ouvre un monde créatif solo sans partage en réseau.", "Open a Creative single-player world with LAN sharing off."));
        }
        if (owner != player) {
            if (owner != null) reset();
            owner = player;
            backup=ZoneBackup.open(player.level(),player.getUUID());
        }
        if (ProgressiveBus.busy()) return fail(r.tr("Chantier en cours. Consulte Routage et bus.",
                "Build in progress. Open Routing and buses."));
        var previous = pending;
        pending = null;
        if (token != 0) {
            if (previous == null || token != previous.token || !r.equals(previous.request)
                    || server.getTickCount() > previous.expires || previous.revision != Permissions.revision())
                return fail(r.tr("Aperçu expiré. Recalcule-le.", "Preview expired. Generate a new preview."));
            if (r.tool!=Tool.UNDO && !previous.change.contacts.isEmpty() && !acceptContacts)
                return fail(r.tr("Des fils risquent de se toucher. Vérifie l’aperçu.","Wires may connect unintentionally. Check the preview."));
            long start=System.nanoTime();
            var applied=commit(server,player,previous);
            if (r.tool==Tool.BUS) lastConfirmationNs=System.nanoTime()-start;
            return applied;
        }
        if (r.delay < 1 || r.delay > 4 || r.output.getAxis() == Direction.Axis.Y || r.width < 1 || r.options == null
                || r.width > 8 && (r.tool!=Tool.BUS || r.options.bus()==null || r.width!=r.options.bus().width()) || r.options.priority < 0 || r.options.priority > 2)
            return fail(r.tr("Vérifie les réglages et réessaie.", "Check the settings and try again."));
        if (r.tool == Tool.UNDO || r.tool == Tool.REDO) {
            var history = r.tool == Tool.UNDO ? undo : redo;
            if (history.isEmpty()) return fail(r.tr("Historique vide.", "History is empty."));
            return preview(server, player, r, history.peek(), "");
        }
        return plan(server, player, r);
    }

    private static Result fail(String text) { return new Result(0, text); }

    private static Result plan(MinecraftServer server, ServerPlayer player, Request r) {
        WorldActivity.scan();
        var level = player.level();
        var a = r.a;
        var b = r.b;
        if (r.tool == Tool.RESTORE) {
            if (backup == null || !Permissions.allowed(Right.MEASURE)) return fail(r.tr("Sauvegarde ou mesure indisponible.", "Missing backup or measurement permission."));
            var plan = backup.restore(player, r);
            if (!plan.error().isEmpty()) return fail(plan.error());
            var changes = plan.edits();
            if (changes.isEmpty()) return fail(r.tr("La zone est déjà à l’identique.", "The area already matches."));
            return preview(server, player, r, changes, r.tr("Restaurer · ", "Restore · "));
        }
        if (a == null || b == null)
            return fail(r.tr("Fixe les deux repères A et B.", "Set both markers A and B."));
        if (r.tool==Tool.BUS && r.options.bus()!=null) {
            if (!r.options.bus().valid() || !Permissions.allowed(Right.MEASURE)
                    || !r.options.bus().audit() && !Permissions.allowed(Right.BULK))
                return fail(r.tr("Vérifie largeur, mesures et édition de zone.","Check width, measurement and area editing."));
            if (r.options.edit()!=0) {
                if (r.options.bus().audit() || !Permissions.allowed(Right.BULK)) return fail(r.tr("Accès refusé.","Access denied."));
                if (r.options.edit()==1) return BusLibrary.inspect(player,r,Math.max(2,++serial));
                var proposal=BusLibrary.edit(player,r);
                if (proposal.edits().isEmpty()) return fail(proposal.report());
                return preview(server,player,r,new Change(proposal.edits(),true,Right.BULK,proposal.guard(),List.of(),proposal.delta()),proposal.report());
            }
            if (r.second!=null) return pairedPreview(server,player,r);
            if (ProgressiveBus.required(r)) return ProgressiveBus.start(player,r,++serial);
            var slice=BusPlanner.Slices.current();
            if (slice!=null) {
                if (!slice.bind(player,r,Permissions.revision()))
                    return fail(slice.steps()>4096?r.tr("Limite totale de calcul atteinte.","Total search limit reached."):
                            r.tr("Sélection ou monde modifié.","Selection or world changed."));
                if (slice.preview!=null) return slice.preview.advance(server,player,r,slice);
            }
            var world=new BusWorld(player,r);
            var result=world.prepare();
            if (result.edits().isEmpty()) {
                var blocked=world.blockedAt();
                if (blocked!=null && !r.options.bus().audit())
                    return new Result(0,result.report(),"",List.of(new Ghost(blocked,false,false,null,0xFFFF3545)));
                return fail(result.report());
            }
            if (r.options.bus().audit()) {
                var hints=result.edits().stream().<@NonNull Ghost>map(e->ghost(e,e.after.is(Blocks.REPEATER)?0xffffba64:0)).toList();
                return new Result(0,result.report(),"",hints);
            }
            if (slice!=null && (slice.calculation!=null || result.edits().size()>384)) {
                slice.preparing();
                slice.preview=new BusPreview(r,result);
                slice.calculation=null;
                return slice.preview.advance(server,player,r,slice);
            }
            var proposal=preview(server,player,r,new Change(result.edits(),true,Right.BULK,result.guard(),result.contacts(),BusLibrary.creation(r,result.edits())),result.report());
            return proposal.token()==0?proposal:new Result(proposal.token(),proposal.report(),proposal.data(),
                    proposal.ghosts(),proposal.contacts(),result.connections(),result.stats());
        }
        if (r.tool != Tool.LANE) {
            for (var point : List.<@NonNull BlockPos>of(a, b)) {
                if (reachable(player, point)) continue;
                String marker = point == a ? "A" : "B";
                if (!player.isWithinBlockInteractionRange(point, 0)
                        || !player.isWithinBlockInteractionRange(point.below(), 0)) {
                    return fail(r.tr("Hors de portée · approche-toi de ", "Out of reach · move closer to ")
                            + marker + " (" + point.toShortString() + ")"
                            + r.tr(" ou divise le trajet.", " or split the route."));
                }
                return fail(marker + r.tr(" inaccessible · vérifie la vue, la zone et les droits.",
                        " inaccessible · check sight, area and permissions."));
            }
        }
        if (r.tool == Tool.SURVIVAL) {
            if (!Permissions.allowed(Right.PLACE))
                return fail(r.tr("Pose désactivée dans Réglages → Droits.", "Placement disabled in Settings → Rights."));
            if (!player.getMainHandItem().is(Items.REDSTONE))
                return fail(r.tr("Prends de la poudre de redstone en main principale.", "Hold redstone dust in your main hand."));
            if (!a.equals(b) || SurvivalDust.aimed(player, a) == null)
                return fail(r.tr("Pose refusée. Vise le dessus d’un seul support libre.",
                        "Placement denied. Aim at the top of a single free support."));
        }
        if (r.tool == Tool.WORD) return planWord(server, player, r);
        if (r.tool == Tool.SAVE) return capture(player, r);
        if (r.tool == Tool.COPY) return copy(server, player, r);
        var positions = new ArrayList<BlockPos>();
        var relays = new HashMap<BlockPos, Direction>();
        String note = "";
        if (r.tool == Tool.ROUTE) {
            var available = new HashMap<BlockPos, Boolean>();
            Predicate<BlockPos> free = point -> available.computeIfAbsent(point, pos ->
                    pos != null && (r.options.avoid == null || !r.options.avoid.contains(pos))
                    && reachable(player, pos) && level.getBlockState(pos).isAir()
                    && Blocks.REDSTONE_WIRE.defaultBlockState().canSurvive(level, pos) && isolated(level, pos, List.of()));
            Predicate<BlockPos> clear = p -> p != null && reachable(player, p) && level.getBlockState(p).isAir();
            var x = WireRoutes.route(a, b, r.options.via, free, clear, false);
            var z = WireRoutes.route(a, b, r.options.via, free, clear, true);
            var chosen = r.options.priority == 1 ? x : r.options.priority == 2 ? z : z.betterThan(x) ? z : x;
            note = r.tr("Entrée 15 · relais 1 RT (0,1 s). ", "Input level 15 · each repeater adds 1 RT (0.1 s). ")
                    + "X " + cost(x, r) + " · Z " + cost(z, r) + " · ";
            if (!chosen.valid()) return fail(note + r.tr("Aucun trajet isolé à portée. Vérifie la zone exclue, le passage et les supports.",
                    "No isolated path in reach. Check excluded area, waypoint and supports."));
            positions.addAll(chosen.path());
            note += (chosen == x ? "X" : "Z") + r.tr(" retenu. ", " selected. ");
            for (int i : chosen.repeaters()) {
                var previous = positions.get(i - 1).subtract(Objects.requireNonNull(positions.get(i)));
                relays.put(positions.get(i), Direction.getNearest(previous, Direction.NORTH));
                note += r.tr("Relais en ", "Repeater at ") + positions.get(i).toShortString() + ". ";
            }
        } else if (r.tool == Tool.BUS || r.tool == Tool.LANE) {
            positions.addAll(WireRoutes.bus(a, b, r.width));
            if (positions.isEmpty()) return fail(r.tr("Bus horizontal aligné X ou Z requis.", "Use a straight X or Z bus."));
            int length = positions.size() / r.width;
            if (length > 15) return fail(r.tr("Au-delà de 15 cases, ajoute des répéteurs.", "Beyond 15 blocks, add repeaters."));
            note = r.width + " × " + length + r.tr(" · bits 0 à ", " · bits 0 to ")
                    + (r.width - 1) + " · 0 RT · 15 → " + (16 - length) + ". ";
            if (r.tool == Tool.LANE) {
                int lane = r.options.lane;
                if (lane < 0 || lane >= r.width || r.second != null) return fail(r.tr("Bit invalide.", "Invalid bit."));
                positions = new ArrayList<>(positions.subList(lane * length, (lane + 1) * length));
                note += r.tr("Pose exclusive du bit ", "Only place bit ") + lane + ". ";
            }
            if (r.second != null) {
                var start = r.second.start();
                var end = r.second.end();
                if (start == null || end == null) return fail(r.tr("Bus incomplet", "Incomplete bus"));
                var other = WireRoutes.bus(start, end, r.width);
                if (other.isEmpty() || other.size() / r.width > 15) return fail(r.tr("Second bus invalide ou trop long.", "Invalid or long second bus."));
                if (other.size() + positions.size() > LIMIT) return fail((other.size() + positions.size()) + " > " + LIMIT);
                var conflicts = WireRoutes.collisions(positions, other);
                if (conflicts.pairs()>0) {
                    var markers=conflicts.positions().stream().map(pos->new Ghost(Objects.requireNonNull(pos),false,true,null,0xFFFF3545)).toList();
                    return new Result(0,conflicts.pairs()+r.tr(" contacts entre bus. Aucune pose · ",
                            " bus contacts. Nothing placed · ")+conflicts.positions().getFirst().toShortString(),"",markers);
                }
                positions.addAll(other);
                note += r.tr("Deuxième bus ", "Second bus ") + r.width + " × " + other.size() / r.width
                        + " · 15 → " + (16 - other.size() / r.width) + r.tr(" · écart théorique 0 RT (0 s). ", " · predicted skew 0 RT. ");
            }
        } else if (r.tool == Tool.STEPS) {
            positions.addAll(WireRoutes.steps(a, b));
            if (positions.isEmpty()) return fail(r.tr("Aligne X ou Z, une marche par bloc au maximum.", "Align X or Z, at most one step per block."));
        } else {
            if ((r.tool == Tool.PLANE || r.tool == Tool.BACKUP) && a.getY() != b.getY())
                return fail(r.tr("Place A et B à la même hauteur.", "Set A and B at the same height."));
            var size = BlockPos.betweenClosed(a, b);
            long count = (Math.abs(a.getX() - b.getX()) + 1L) * (Math.abs(a.getY() - b.getY()) + 1L)
                    * (Math.abs(a.getZ() - b.getZ()) + 1L);
            int limit=r.tool==Tool.BACKUP?ZoneBackup.LIMIT:LIMIT;
            if (count > limit) return fail(count + " > " + limit + r.tr(" cases. Découpe la zone.", " cells. Split it."));
            for (var pos : size) positions.add(pos.immutable());
        }
        if (positions.size() > LIMIT && r.tool!=Tool.BACKUP) return fail(positions.size() + " > " + LIMIT);
        if (r.tool == Tool.BACKUP || r.tool == Tool.COUNT) {
            if (!Permissions.allowed(Right.MEASURE)) return fail(r.tr("Mesure requise.", "Measurement required."));
            var materials = new TreeMap<String, Integer>();
            for (var pos : positions) {
                if (!reachable(player, pos)) return fail(r.tr("Zone inaccessible.", "Area unreachable."));
                var state = level.getBlockState(Objects.requireNonNull(pos));
                if (r.tool == Tool.BACKUP && state.hasBlockEntity())
                    return fail(r.tr("Écarte les blocs à données (coffres, panneaux…) de la sauvegarde.", "Leave containers, signs and other blocks with stored data out of the backup."));
                materials.merge(describe(state, r), 1, (one, more) -> one + more);
            }
            if (r.tool == Tool.BACKUP) {
                var next=new ZoneBackup(level, positions);
                if (!next.save(level,player.getUUID()))
                    return fail(r.tr("Sauvegarde impossible. Vérifie le disque ou réduis la zone.",
                                     "Backup failed. Check free space or shrink the area."));
                backup=next;
            }
            return fail((r.tool == Tool.BACKUP ? r.tr("Zone sauvegardée · ", "Area saved · ") : "")
                    + positions.size() + " · " + String.join(" · ", materials.entrySet().stream()
                    .map(e -> e.getValue() + " × " + e.getKey()).toList()));
        }
        if (r.tool == Tool.REMOVE) {
            var removal = removal(level, r, positions, pos -> reachable(player, pos));
            if (!removal.ready()) return fail(removal.report(r) + r.tr("Aucune écriture.", "No changes."));
            return preview(server, player, r, removal.edits, removal.report(r));
        }
        var edits = new ArrayList<Edit>();
        int conflicts = 0;
        var blocked = new ArrayList<@NonNull Ghost>();
        boolean bus = r.tool == Tool.BUS || r.tool == Tool.LANE;
        for (var pos : positions) {
            if (pos == null || !reachable(player, pos)) {
                conflicts++;
                continue;
            }
            var before = level.getBlockState(pos);
            var after = relays.containsKey(pos) ? Blocks.REPEATER.defaultBlockState()
                    .setValue(RepeaterBlock.FACING, relays.get(pos)) : transform(r, before);
            if (after == null || !after.canSurvive(level, pos) || bus && !isolated(level, pos, List.of())) {
                blocked.add(new Ghost(pos, true, false, null));
                conflicts++;
                continue;
            }
            if (before != after) edits.add(new Edit(pos, before, after, level.getBlockState(pos.below()),
                    r.tool == Tool.ROUTE || bus));
        }
        note += positions.size() + (positions.size() == 1 ? r.tr(" case", " cell") : r.tr(" cases", " cells"))
                + r.tr(" · conflits ", " · conflicts ") + conflicts + ". ";
        if (conflicts > 0 || edits.isEmpty()) return new Result(0, note + r.tr("Aucune écriture.", "No changes."), "", List.copyOf(blocked));
        return preview(server, player, r, edits, note);
    }

    /** Seuls les fils figurent dans l'aperçu, le jeton et l'historique. */
    record Removal(List<Edit> edits, int kept, int conflicts) {
        boolean ready() { return conflicts == 0 && !edits.isEmpty(); }

        String report(Request r) {
            return r.tr("Fils à retirer ", "Dust to remove ") + edits.size()
                    + r.tr(" · cases conservées ", " · unchanged cells ") + kept
                    + r.tr(" · conflits ", " · conflicts ") + conflicts + ". ";
        }
    }

    static Removal removal(ServerLevel level, Request r, List<? extends BlockPos> positions, Predicate<BlockPos> accessible) {
        if (r.tool != Tool.REMOVE) throw new IllegalArgumentException("tool");
        if (positions.size() > LIMIT) throw new IllegalArgumentException("limit");
        var edits = new ArrayList<Edit>();
        int kept = 0, conflicts = 0;
        for (var pos : positions) {
            // Une case inaccessible n'est jamais assimilée à une case vide.
            if (pos == null || !accessible.test(pos)) {
                conflicts++;
                continue;
            }
            var before = level.getBlockState(pos);
            var after = transform(r, before);
            if (after == null) {
                kept++;
                continue;
            }
            edits.add(new Edit(pos.immutable(), before, after, level.getBlockState(pos.below()), false));
        }
        return new Removal(List.copyOf(edits), kept, conflicts);
    }

    /** Deux trajets indépendants, une seule confirmation. Aucun jeton pour un plan partiel. */
    private static Result pairedPreview(MinecraftServer server,ServerPlayer player,Request r) {
        var o=r.options;
        var cfg=o.bus();
        if (r.second.start()==null || r.second.end()==null || cfg.audit() || cfg.split() || cfg.branch()!=null
                || o.via()!=null || !o.pins().equals(Pins.EMPTY) || cfg.mode()==BusPlanner.Mode.MANUAL)
            return fail(r.tr("Deux bus · utilise deux paires simples sans dérivation, ports personnalisés ni passage.",
                    "Two buses · use two simple pairs without branches, custom ports or waypoint."));
        var first=new BusWorld(player,r).prepare();
        if (first.edits().isEmpty()) return fail("Bus 1 · "+first.report());
        if (!first.contacts().isEmpty())
            return fail(r.tr("Bus 1 · isole les contacts avant de combiner les bus.",
                    "Bus 1 · isolate contacts before combining buses."));
        // Réserver aussi les supports et les voisins protégés. La deuxième recherche
        // ne peut ni réutiliser une piste, ni poser un support dans cette enveloppe.
        var reserved=new HashSet<>(o.blocked());
        reserved.addAll(first.guard().keySet());
        reserved.addAll(first.connections());
        for (var edit:first.edits()) reserved.add(edit.pos);
        var excluded=new HashSet<>(reserved);
        for (var pos:reserved) excluded.add(pos.above());
        var options=new Options(o.lane(),o.priority(),null,o.avoid(),cfg,excluded,Pins.EMPTY);
        var other=new Request(r.owner,r.dimension,r.second.start(),r.second.end(),Tool.BUS,r.output,
                r.delay,r.subtract,r.dye,r.width,r.french,null,null,"",options);
        var world=new BusWorld(player,other);
        var second=world.prepare();
        if (second.edits().isEmpty() || !second.contacts().isEmpty()) {
            var partial=new ArrayList<@NonNull Ghost>();
            for(var edit:first.edits()) partial.add(ghost(edit,0xFF53EC87));
            var pos=world.blockedAt();
            if (pos!=null) partial.add(new Ghost(pos,false,false,null,0xFFFF3545));
            return new Result(0,r.tr("Aperçu partiel sans pose. Inverse les paires ou décale le bus 2 · ",
                    "Partial preview only. Swap pairs or move bus 2 · ")+second.report(),"",List.copyOf(partial));
        }
        var edits=new ArrayList<>(first.edits());
        edits.addAll(second.edits());
        long signals=first.connections().size()+second.connections().size()+edits.stream().filter(e->e.after.is(Blocks.REDSTONE_WIRE)||e.after.is(Blocks.REPEATER)).count();
        if (signals>BusPlanner.MAX_CELLS || edits.size()>2*BusPlanner.MAX_CELLS)
            return fail(r.tr("Deux bus · limite totale de 8 192 cases de signal.","Two buses · combined limit of 8,192 signal cells."));
        for (var e:second.edits()) if (reserved.contains(e.pos))
            return fail(r.tr("Conflit entre bus · ","Bus conflict · ")+e.pos.toShortString());
        var guard=new HashMap<>(first.guard());
        guard.putAll(second.guard());
        for (var e:edits) guard.remove(e.pos);
        var connections=new HashSet<>(first.connections());
        connections.addAll(second.connections());
        var change=new Change(List.copyOf(edits),true,Right.BULK,java.util.Collections.unmodifiableMap(guard),List.of());
        var proposal=preview(server,player,r,change,"Bus 1 · "+first.report()+"Bus 2 · "+second.report());
        return proposal.token()==0?proposal:new Result(proposal.token(),proposal.report(),"",proposal.ghosts(),
                List.of(),Set.copyOf(connections));
    }

    private static String cost(WireRoutes.Route route, Request r) {
        return !route.valid() ? "—" : route.powder() + r.tr(" fils, ", " dust, ") + route.repeaters().size()
                + r.tr(" relais, ", " repeaters, ") + route.repeaters().size() + " RT, " + turns(route.path()) + r.tr(" virages", " turns");
    }

    private static Result capture(ServerPlayer player, Request r) {
        var a = r.a;
        var b = r.b;
        int w = Math.abs(a.getX() - b.getX()) + 1, d = Math.abs(a.getZ() - b.getZ()) + 1;
        if (!Permissions.allowed(Right.MEASURE) || a.getY() != b.getY() || w > 16 || d > 16 || w * d > LIMIT)
            return fail(r.tr("Active les mesures et choisis une couche horizontale de 128 cases maximum.",
                    "Enable measurements and select one horizontal layer of up to 128 cells."));
        var cells = new ArrayList<Stencil.Cell>();
        for (var pos : BlockPos.betweenClosed(a, b)) {
            if (pos == null || !reachable(player, pos)) return fail(r.tr("Case inaccessible.", "Unreachable cell."));
            var state = player.level().getBlockState(pos);
            int x = pos.getX() - Math.min(a.getX(), b.getX()), z = pos.getZ() - Math.min(a.getZ(), b.getZ());
            if (state.is(Blocks.REDSTONE_WIRE)) cells.add(new Stencil.Cell(x, z, Direction.NORTH, 0));
            else if (state.is(Blocks.REPEATER)) cells.add(new Stencil.Cell(x, z, state.getValue(RepeaterBlock.FACING),
                    state.getValue(RepeaterBlock.DELAY)));
            else if (state.is(Blocks.COMPARATOR)) cells.add(new Stencil.Cell(x, z, state.getValue(ComparatorBlock.FACING),
                    1, true, state.getValue(ComparatorBlock.MODE) == ComparatorMode.SUBTRACT));
            else if (!state.isAir()) return fail(r.tr("Garde seulement de la poudre, des répéteurs, des comparateurs ou de l’air.", "Use only dust, repeaters, comparators or air."));
        }
        if (cells.isEmpty()) return fail(r.tr("Tranche vide.", "Empty slice."));
        return new Result(0, r.tr("Tranche enregistrée.", "Slice saved."), Stencil.capture(w, d, cells).encode());
    }

    private static Result copy(MinecraftServer server, ServerPlayer player, Request r) {
        List<Stencil.Cell> cells;
        try {
            cells = Stencil.decode(r.pattern.data()).grid(r.pattern);
        } catch (RuntimeException invalid) {
            return fail(r.tr("Tranche invalide ou plus de 128 composants.", "Invalid slice or over 128 components."));
        }
        var edits = new ArrayList<Edit>();
        var level = player.level();
        var blocked = new ArrayList<@NonNull Ghost>();
        for (var cell : cells) {
            var pos = r.a.offset(cell.x(), 0, cell.z());
            var target = cell.state();
            if (target == null || !reachable(player, pos) || !level.getBlockState(pos).isAir() || !target.canSurvive(level, pos)) {
                blocked.add(new Ghost(pos,false,false,null,0xFFFF3545));
                continue;
            }
            edits.add(new Edit(pos, level.getBlockState(pos), target, level.getBlockState(pos.below()), false));
        }
        if (!blocked.isEmpty()) return new Result(0,blocked.size()+r.tr(" conflits sur "," conflicts out of ")+cells.size()
                +" · "+Objects.requireNonNull(blocked.getFirst()).pos.toShortString(),"",List.copyOf(blocked));
        return preview(server, player, r, edits, r.pattern.columns() + " × " + r.pattern.rows() + " · ");
    }

    static int turns(List<BlockPos> path) {
        int count = 0;
        for (int i = 2; i < path.size(); i++) {
            var previous = Objects.requireNonNull(path.get(i - 1));
            var start = Objects.requireNonNull(path.get(i - 2));
            if (!path.get(i).subtract(previous).equals(previous.subtract(start))) count++;
        }
        return count;
    }

    static boolean isolated(ServerLevel level, BlockPos pos, List<Edit> written) {
        return isolated(level,pos,written,null);
    }

    static boolean isolated(ServerLevel level, BlockPos pos, List<Edit> written, Set<BlockPos> contacts) {
        for (var dir : Direction.Plane.HORIZONTAL) {
            if (dir == null) continue;
            for (int dy = -1; dy <= 1; dy++) {
                var neighbor = pos.relative(dir).above(dy);
                var state = level.getBlockState(neighbor);
                if ((state.is(Blocks.REDSTONE_WIRE) || DiodeBlock.isDiode(state)) && written.stream().anyMatch(edit ->
                        edit.isolated && edit.after.is(state.getBlock()) && edit.pos.equals(neighbor))) continue;
                if (contacts!=null && (state.is(Blocks.REDSTONE_WIRE) || DiodeBlock.isDiode(state))) {
                    contacts.add(neighbor.immutable());
                    continue;
                }
                if (state.is(Blocks.REDSTONE_WIRE) || state.isSignalSource() || DiodeBlock.isDiode(state)
                        || state.is(Blocks.REDSTONE_LAMP) || state.is(Blocks.OBSERVER) || state.is(Blocks.TNT)
                        || state.is(Blocks.PISTON) || state.is(Blocks.STICKY_PISTON) || state.is(Blocks.DISPENSER)
                        || state.is(Blocks.DROPPER) || state.is(Blocks.NOTE_BLOCK)) return false;
            }
        }
        return true;
    }

    /** Un mot physique est un rectangle de leviers au sol. A porte le poids fort, X varie en premier. */
    private static Result planWord(MinecraftServer server, ServerPlayer player, Request r) {
        int dx = r.b.getX() - r.a.getX(), dz = r.b.getZ() - r.a.getZ();
        int columns = Math.abs(dx) + 1;
        if (!Permissions.allowed(Right.MEASURE) || r.bits == null || !r.bits.matches("[01]{1,16}")
                || r.a.getY() != r.b.getY() || r.bits.length() != columns * (Math.abs(dz) + 1)) {
            return fail(r.tr("Mesure requise. Un bit par levier, de 1 à 16, sur un plan horizontal.",
                    "Enable measurements. Place 1 to 16 levers on one level, one per bit."));
        }
        var level = player.level();
        var edits = new ArrayList<Edit>();
        var initial = new StringBuilder();
        for (int i = 0; i < r.bits.length(); i++) {
            var pos = r.a.offset(Integer.signum(dx) * (i % columns), 0, Integer.signum(dz) * (i / columns));
            if (!reachable(player, pos)) return fail(r.tr("Hors de portée.", "Out of reach."));
            var state = level.getBlockState(pos);
            if (!state.is(Blocks.LEVER) || state.getValue(LeverBlock.FACE) !=
                    net.minecraft.world.level.block.state.properties.AttachFace.FLOOR) {
                return fail(r.tr("Levier au sol requis en ", "Floor lever required at ") + pos.toShortString());
            }
            initial.append(state.getValue(LeverBlock.POWERED) ? '1' : '0');
            // Inclure les bits inchangés pour refuser tout changement concurrent du mot complet.
            var target = Objects.requireNonNull(state.setValue(LeverBlock.POWERED, r.bits.charAt(i) == '1'));
            edits.add(new Edit(pos, state, target, level.getBlockState(pos.below()), false));
        }
        if (r.bits.contentEquals(initial)) return fail(r.tr("Déjà programmé · ", "Already programmed · ") + initial);
        return preview(server, player, r, edits, "ROM · " + initial + " → " + r.bits + " · ");
    }

    private static Direction opposite(Direction output) { return output.getOpposite(); }

    static BlockState transform(Request r, @NonNull BlockState state) {
        return switch (r.tool) {
            case DUST, ROUTE, BUS, LANE, SURVIVAL -> state.isAir() ? Blocks.REDSTONE_WIRE.defaultBlockState() : null;
            case PLANE, STEPS -> state.isAir() && r.dye != null ? Blocks.WOOL.pick(Objects.requireNonNull(r.dye)).defaultBlockState() : null;
            case REMOVE -> state.is(Blocks.REDSTONE_WIRE) ? Blocks.AIR.defaultBlockState() : null;
            case REPEATER -> state.isAir() || state.is(Blocks.REDSTONE_WIRE) ? Blocks.REPEATER.defaultBlockState()
                    .setValue(RepeaterBlock.FACING, opposite(r.output)).setValue(RepeaterBlock.DELAY, r.delay) : null;
            case TUNE -> state.is(Blocks.REPEATER) ? state.setValue(RepeaterBlock.DELAY, r.delay) : state;
            case MODE -> state.is(Blocks.COMPARATOR) ? state.setValue(ComparatorBlock.MODE,
                    r.subtract ? ComparatorMode.SUBTRACT : ComparatorMode.COMPARE) : state;
            case ROTATE -> DiodeBlock.isDiode(state)
                    ? state.setValue(DiodeBlock.FACING, opposite(r.output)) : state;
            case COLOR -> recolor(state, r.dye);
            default -> null;
        };
    }

    private static BlockState recolor(BlockState state, DyeColor color) {
        if (color == null) return null;
        for (var family : List.of(Blocks.WOOL, Blocks.CONCRETE, Blocks.STAINED_GLASS)) {
            for (var dye : DyeColor.values()) if (state.is(family.pick(dye))) return family.pick(color).defaultBlockState();
        }
        return state;
    }

    private static boolean compatible(ServerLevel level, Edit edit) {
        return level.getBlockState(edit.pos) == edit.before && level.getBlockState(edit.pos.below()) == edit.support
                && permittedShape(level, edit, List.of(), false);
    }

    static boolean scheduledRepeater(ServerLevel level, @NonNull BlockPos pos, BlockState before) {
        return before.is(Blocks.REPEATER) && (level.getBlockTicks().hasScheduledTick(pos, Blocks.REPEATER)
                || level.getBlockTicks().willTickThisTick(pos, Blocks.REPEATER));
    }

    private static boolean permittedShape(@NonNull ServerLevel level, Edit edit, List<Edit> written, boolean routed) {
        if (!edit.after.canSurvive(level, edit.pos)) return false;
        if (edit.after.is(Blocks.REPEATER) && edit.before.is(Blocks.REPEATER)
                && edit.before.getValue(DiodeBlock.FACING) != edit.after.getValue(DiodeBlock.FACING)
                && scheduledRepeater(level, edit.pos, edit.before)) return false;
        if (edit.isolated && !edit.after.isAir() && !isolated(level, edit.pos, written)) return false;
        // Ne pas casser un bloc nouvellement attaché à un support créé par l’atelier.
        if (edit.after.isAir() && !edit.before.is(Blocks.REDSTONE_WIRE) && !DiodeBlock.isDiode(edit.before)) {
            for (var side : Direction.values()) {
                var adjacent = level.getBlockState(edit.pos.relative(side));
                // Un bloc de verre plein reste indépendant du support voisin, même en montée mixte.
                // Le voisinage du tracé a déjà été comparé à l'instantané avant l'annulation.
                // Poudre et diodes reposent sur le bloc du dessous, jamais sur sa face latérale.
                if (routed && side!=Direction.UP && (adjacent.is(Blocks.REDSTONE_WIRE) || DiodeBlock.isDiode(adjacent))) continue;
                if (routed && (adjacent.is(Blocks.GLASS) || adjacent.getBlock() instanceof StainedGlassBlock)) continue;
                if (!adjacent.isAir() && !adjacent.isSolidRender()) return false;
            }
        }
        return edit.after.isAir() || edit.before.is(edit.after.getBlock())
                || level.isUnobstructed(edit.after, edit.pos, CollisionContext.empty());
    }

    // Les notifications des poses précédentes peuvent changer la forme des fils de cette même ligne.
    // Tous les états étaient strictement identiques à l'aperçu au début de la transaction.
    static boolean write(ServerPlayer player, Edit e, List<Edit> written, boolean restoring, boolean routed) {
        var level = player.level();
        var current = level.getBlockState(e.pos);
        if (current != e.before && !(current.is(Blocks.REDSTONE_WIRE) && e.before.is(Blocks.REDSTONE_WIRE)
                && written.stream().anyMatch(other -> other.pos.distManhattan(e.pos) <= 2))) return false;
        var support = level.getBlockState(e.pos.below());
        // En retirant un étage du bus, la poudre existante sous le suivant peut
        // changer de forme. L'état initial a déjà été vérifié par Change.conflict.
        boolean reshaped = routed && e.after.isAir() && support.is(Blocks.REDSTONE_WIRE)
                && e.support.is(Blocks.REDSTONE_WIRE)
                && support.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWER)
                    .equals(e.support.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWER))
                && written.stream().anyMatch(other -> other.after.isAir() && other.before.is(Blocks.REDSTONE_WIRE)
                    && other.pos.distManhattan(e.pos.below()) == 1);
        if (support != e.support && !reshaped && written.stream().noneMatch(other -> other.pos.equals(e.pos.below())
                && other.after == support)) return false;
        BlockState after = e.after;
        if (!permittedShape(level, e, written, routed)) return false;
        if (current.is(Blocks.LEVER) && after.is(Blocks.LEVER)) {
            if (current != after) ((LeverBlock) current.getBlock()).pull(current, level, e.pos, player);
            return level.getBlockState(e.pos) == after;
        }
        if (!restoring && after.is(Blocks.REDSTONE_WIRE) && !current.is(Blocks.REDSTONE_WIRE)) {
            var base = e.pos.below();
            var hit = new BlockHitResult(Vec3.atCenterOf(base).add(0, .5, 0), Direction.UP, base, false);
            var ctx = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, new ItemStack(Items.REDSTONE), hit);
            if (!ctx.getClickedPos().equals(e.pos)) return false;
            after = Blocks.REDSTONE_WIRE.getStateForPlacement(ctx);
            if (after == null) return false;
        }
        if (after.getBlock() instanceof RepeaterBlock repeater) {
            after = Objects.requireNonNull(after.setValue(RepeaterBlock.LOCKED, repeater.isLocked(level, e.pos, after)));
        }
        if (!level.setBlockAndUpdate(e.pos, after)) return false;
        // Un tick imposé allumerait un répéteur sans source. Le voisinage décide de sa mise à jour.
        if (DiodeBlock.isDiode(after)) level.neighborChanged(e.pos, support.getBlock(), null);
        return true;
    }

    private static Result preview(MinecraftServer server, ServerPlayer player, Request r, List<Edit> edits, String note) {
        boolean measurement = r.tool == Tool.RESTORE || r.tool == Tool.WORD
                || edits.stream().anyMatch(e -> e.before.is(Blocks.LEVER) || e.after.is(Blocks.LEVER));
        var right = measurement || edits.size() > 1 || edits.getFirst().isolated ? Right.BULK : Right.PLACE;
        return preview(server, player, r, new Change(List.copyOf(edits), measurement, right), note);
    }

    private static Result preview(MinecraftServer server, ServerPlayer player, Request r, Change change, String note) {
        if (change.measurement && !Permissions.allowed(Right.MEASURE))
            return fail(r.tr("Mesure requise.", "Measurement required."));
        if ((r.tool == Tool.UNDO || r.tool == Tool.REDO) && !Permissions.allowed(change.right))
            return fail(r.tr("Autorisation requise.", "Permission required."));
        var edits = change.edits;
        var conflict=change.conflict(player,r);
        if (!conflict.isEmpty()) return fail(conflict);
        long token = ++serial;
        pending = new Preview(token, r, change, server.getTickCount() + 600L, Permissions.revision());
        var counts = new LinkedHashMap<String, Integer>();
        for (var edit : edits)
            counts.merge(describe(edit.before, r) + " → " + describe(edit.after, r), 1, (left,right) -> left + right);
        long changed = edits.stream().filter(e -> e.before != e.after).count();
        var report = new StringBuilder(note).append(changed)
                .append(changed == 1 ? r.tr(" changement · ", " change · ") : r.tr(" changements · ", " changes · "))
                .append(edits.getFirst().pos.toShortString()).append(" → ").append(edits.getLast().pos.toShortString());
        counts.forEach((name, count) -> report.append(" · ").append(count).append(" × ").append(name));
        if (r.tool == Tool.ROUTE) {
            report.append(r.tr(" · Trajet ", " · Path "));
            for (int i = 1; i < edits.size(); i++) {
                var step = edits.get(i).pos.subtract(edits.get(i - 1).pos);
                report.append(step.getX() > 0 ? "E" : step.getX() < 0 ? r.tr("O", "W") : step.getZ() < 0 ? "N" : "S");
                if (step.getY() != 0) report.append(step.getY() > 0 ? "+" : "−");
            }
        }
        var ghosts = edits.stream().filter(e -> e.before != e.after)
                .<@NonNull Ghost>map(e -> ghost(e,r.tool==Tool.COLOR?BusWorld.materialTint(e.after):change.routed()?BusWorld.tint(e.before,e.after):0)).toList();
        return new Result(token, report.toString(), "", ghosts, r.tool==Tool.UNDO?List.of():change.contacts);
    }

    /** Point cardinal visible dans l’aperçu et dans la commande d’orientation. */
    public static String direction(Direction direction, boolean french) {
        if (!french) return direction.getName();
        return switch (direction) {
            case NORTH -> "nord";
            case SOUTH -> "sud";
            case EAST -> "est";
            case WEST -> "ouest";
            default -> direction.getName();
        };
    }

    private static @NonNull Ghost ghost(Edit e,int tint) {
        return new Ghost(e.pos.immutable(), e.after.isAir(), e.after.is(Blocks.REDSTONE_WIRE)
                || DiodeBlock.isDiode(e.after) || e.after.isAir(),
                DiodeBlock.isDiode(e.after) ? e.after.getValue(DiodeBlock.FACING).getOpposite() : null,
                tint,e.after.is(Blocks.REPEATER)?e.after.getValue(RepeaterBlock.DELAY):0);
    }

    private static String describe(BlockState state, Request r) {
        if (state.isAir()) return r.tr("vide", "empty");
        if (state.is(Blocks.LEVER)) return state.getValue(LeverBlock.POWERED) ? "1" : "0";
        if (state.is(Blocks.REDSTONE_WIRE)) return r.tr("poudre", "dust");
        if (DiodeBlock.isDiode(state)) {
            var facing = direction(state.getValue(DiodeBlock.FACING).getOpposite(), r.french);
            if (state.is(Blocks.REPEATER))
                return r.tr("répéteur ", "repeater ") + facing + " " + state.getValue(RepeaterBlock.DELAY) + " RT";
            return r.tr("comparateur ", "comparator ") + facing + " " + (state.getValue(ComparatorBlock.MODE)==ComparatorMode.SUBTRACT
                    ? r.tr("soustraction","subtract") : r.tr("comparaison","compare"));
        }
        return state.getBlock().getDescriptionId();
    }

    private static Result commit(MinecraftServer server, ServerPlayer player, Preview preview) {
        var r = preview.request;
        var change = preview.change;
        var edits = change.edits;
        var level = player.level();
        boolean word = edits.stream().allMatch(e -> e.before.is(Blocks.LEVER));
        if (r.tool == Tool.RESTORE) {
            if (backup == null || !Permissions.allowed(Right.MEASURE))
                return fail(r.tr("Sauvegarde ou mesure indisponible.", "Missing backup or measurement permission."));
            var plan = backup.restore(player, r);
            if (!plan.error().isEmpty()) return fail(plan.error());
            if (!edits.equals(plan.edits()))
                return fail(r.tr("Sauvegarde en conflit. Aucun changement.", "Backup conflict. No changes."));
        }
        if (change.measurement && !Permissions.allowed(Right.MEASURE)) return fail(r.tr("Mesure requise.", "Measurement required."));
        var right = change.right;
        if (!Permissions.allowed(right)) return fail(r.tr("Vérifie les autorisations dans Réglages → Droits.",
                "Check permissions in Settings → Rights."));
        if (r.tool==Tool.BUS && r.options.edit()==0 && change.routed() && !r.options.bus().audit()
                && ProgressiveBus.automatic(edits.size(),change.guard.size()))
            return ProgressiveBus.confirmed(player,r,++serial,edits,change.guard,change.delta);
        var conflict=change.conflict(player,r);
        if (!conflict.isEmpty())
            return fail(conflict);
        if (r.tool == Tool.SURVIVAL) {
            if (edits.size() != 1 || !SurvivalDust.place(player, r, edits.getFirst(), preview.revision))
                return fail(r.tr("Pose refusée. Vérifie la poudre et la visée.", "Placement refused. Check dust and aim."));
            // Une pose avec coût ne peut pas être dupliquée ou remboursée par l’historique créatif.
            reset();
            return fail(r.tr("1 poudre posée et consommée.", "1 dust placed and consumed."));
        }
        var written = new ArrayList<Edit>();
        for (var e : edits) {
            if (!eligible(server, player, r) || !Permissions.allowed(right) || preview.revision != Permissions.revision()
                    || !(change.routed()?BusWorld.available(player,e.pos):reachable(player,e.pos))
                    || !write(player, e, written, !change.routed() && (r.tool == Tool.UNDO || r.tool == Tool.REDO), change.routed())) {
                return interrupted(level, r, written, change);
            }
            written.add(e);
        }
        var reverse = snapshot(level, written);
        if (reverse.size() != written.size()) return interrupted(level, r, written, change);
        if (backup != null) backup.record(written, reverse);
        if (r.tool == Tool.UNDO) {
            undo.pop();
            if (change==interruptedBus) {
                ProgressiveBus.undone(interruptedId,edits.size(),player);
                interruptedBus=null;
            }
        }
        else if (r.tool == Tool.REDO) redo.pop();
        else redo.clear();
        var stack = r.tool == Tool.UNDO ? redo : undo;
        stack.push(change.inverse(reverse,level));
        if (stack.size() > 12) stack.removeLast();
        if (!BusLibrary.record(player,change.delta)) return fail(r.tr("Pose effectuée. Fiche du bus non enregistrée.","Applied. Bus record not saved."));
        if (backup!=null && backup.diskFailure())
            return fail(r.tr("Modifications appliquées. Sauvegarde de zone en mémoire seulement. Reste en jeu.",
                             "Changes applied. Area backup in memory only. Stay in game."));
        if (word) {
            StringBuilder bits = new StringBuilder();
            for (var e : reverse) bits.append(e.before.getValue(LeverBlock.POWERED) ? '1' : '0');
            return fail(r.tr("ROM relue · ", "ROM read back · ") + bits);
        }
        return fail(written.size() == 1 ? r.tr("1 changement appliqué.", "1 change applied.")
                : written.size() + r.tr(" changements appliqués.", " changes applied."));
    }

    static BlockState loadedState(ServerLevel level, @NonNull BlockPos pos) {
        var chunk=level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        return chunk==null ? null : chunk.getBlockState(pos);
    }

    private static List<Edit> snapshot(ServerLevel level, List<Edit> written) {
        var reverse = new ArrayList<Edit>();
        for (var e : written) {
            var chunk = level.getChunkSource().getChunkNow(e.pos.getX() >> 4, e.pos.getZ() >> 4);
            if (chunk == null) continue;
            var actual = chunk.getBlockState(e.pos);
            if (actual == e.after || actual.is(Blocks.REDSTONE_WIRE) && e.after.is(Blocks.REDSTONE_WIRE)
                    || actual.is(Blocks.REPEATER) && e.after.is(Blocks.REPEATER)
                    && actual.getValue(RepeaterBlock.FACING) == e.after.getValue(RepeaterBlock.FACING)
                    && actual.getValue(RepeaterBlock.DELAY).equals(e.after.getValue(RepeaterBlock.DELAY)))
                reverse.add(new Edit(e.pos, actual, e.before, chunk.getBlockState(e.pos.below()), e.isolated));
        }
        return List.copyOf(reverse);
    }

    private static Change interruptedBus;
    private static long interruptedId;

    static void linkInterrupted(long id,int count) {
        if (!undo.isEmpty() && undo.peek().edits.size()==count) {
            interruptedBus=undo.peek();
            interruptedId=id;
        }
    }

    // Une entrée par section, y compris le préfixe posé en cas d'interruption.
    static boolean rememberSection(List<Edit> written,List<Edit> reverse,Map<BlockPos,BlockState> guard) {
        return rememberSection(written,reverse,guard,null);
    }

    static boolean rememberSection(List<Edit> written,List<Edit> reverse,Map<BlockPos,BlockState> guard,BusLibrary.Delta delta) {
        if (backup!=null) backup.record(written,reverse);
        redo.clear();
        undo.push(new Change(List.copyOf(reverse.reversed()),true,Right.BULK,Collections.unmodifiableMap(guard),List.of(),
                delta==null?null:delta.inverse()));
        if (undo.size()>12) undo.removeLast();
        return backup==null || !backup.diskFailure();
    }

    private static Result interrupted(ServerLevel level, Request r, List<Edit> written, Change change) {
        var reverse = snapshot(level, written);
        if (backup != null) backup.record(written, reverse);
        if (!written.isEmpty() && owner != null && owner.level()==level) {
            // Le préfixe exécuté change de pile. Les cases restantes gardent les contrôles d’origine.
            if (r.tool==Tool.UNDO || r.tool==Tool.REDO) {
                var source=r.tool==Tool.UNDO?undo:redo;
                if (source.peek()==change) {
                    source.pop();
                    if (written.size()<change.edits.size()) {
                        var rest=List.copyOf(change.edits.subList(written.size(),change.edits.size()));
                        source.push(new Change(rest,change.measurement,change.right,change.guard,change.contacts));
                    }
                }
            } else redo.clear();
            if (!reverse.isEmpty()) {
                var target=r.tool==Tool.UNDO?redo:undo;
                target.push(change.inverse(reverse,level));
                if (target.size()>12) target.removeLast();
            }
        }
        return fail(r.tr("Interruption après ", "Interrupted after ") + written.size()
                + (r.tool==Tool.UNDO ? r.tr(" changements. Rétablissables ", " changes. Can redo ")
                        : r.tr(" changements. Vérifie la zone. Annulables ", " changes. Inspect area. Reversible ")) + reverse.size()
                + (backup!=null && backup.diskFailure()?r.tr(" · Sauvegarde en mémoire seulement"," · Backup in memory only"):""));
    }
}
