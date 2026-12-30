package fr.guimex.redstoneengineering.client.instruments;

import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Acquisition en fin de tick sur le serveur intégré. Aucun accès au monde depuis le rendu. */
final class CircuitSession {
    static final int LIMIT = 16;
    record Pin(@NonNull BlockPos pos, Direction face) {}
    record Reading(@NonNull String key, int value, int input, int output, int direct, int weak, int delay,
                   boolean locked, boolean diode, boolean wire, boolean qc, String flow, String sides) {}
    static final Reading GAP = new Reading("", -1, -1, -1, -1, -1, 0, false, false, false, false, "", "");

    static final Reading AIR = new Reading("block.minecraft.air", -1, -1, -1, -1, -1, 0,
            false, false, false, false, "", "");

    final SignalTrace inspection = new SignalTrace();
    private Pin previousTarget;
    private long observed = -1;
    volatile long focusStart = -1;
    volatile java.time.Instant focusTime;
    final TraceBrowser browser = new TraceBrowser();
    final ProbeRange range = new ProbeRange();
    final LiveStudy study = new LiveStudy();
    final DiagnosticPanel diagnosis = new DiagnosticPanel();
    final MinecraftServer server;
    final @NonNull UUID owner;
    final @NonNull ResourceKey<Level> dimension;
    final SignalTrace trace = new SignalTrace();
    final List<Pin> pins = new ArrayList<>();
    final List<String> names = new ArrayList<>();
    final List<Integer> colors = new ArrayList<>();
    final boolean[] disabled = new boolean[LIMIT];
    volatile boolean reversed;
    volatile Pin target;
    volatile Reading focus = GAP;
    volatile Reading[] readings = new Reading[0];
    Reading[] baseline = new Reading[0];
    int route;
    volatile long started = -1;
    volatile long lastTick = -1;
    volatile double mspt;
    final fr.guimex.redstoneengineering.instruments.SamplingBudget budget =
            new fr.guimex.redstoneengineering.instruments.SamplingBudget();
    volatile long inspected;
    volatile float speed;
    volatile boolean frozen;
    volatile int trigger;
    private long triggerRevision;
    private final long[] componentSince = new long[LIMIT];

    synchronized int torchFalls(int channel) {
        if (channel<0 || channel>=readings.length) return 0;
        return fr.guimex.redstoneengineering.instruments.CircuitReport.torchFalls(
                trace.snapshot(),channel,componentSince[channel]);
    }
    private long controlRevision = -1;
    private String armedPattern = "";
    volatile String pattern = "";
    volatile String event = "";
    private Frame previous;
    private float initialRate, appliedRate;
    private boolean ownsFreeze;
    volatile boolean gapPending;
    private boolean probesSuspended;
    private volatile boolean closed;

    CircuitSession(MinecraftServer server, @NonNull UUID owner, @NonNull ResourceKey<Level> dimension) {
        this.server = server;
        this.owner = owner;
        this.dimension = dimension;
    }

    private boolean authorized() {
        var player = server.getPlayerList().getPlayer(owner);
        return !server.isPublished() && !server.isDedicatedServer() && player != null
                && player.level().dimension() == dimension && server.isSingleplayerOwner(player.nameAndId())
                && player.connection.isAcceptingMessages() && Permissions.allowed(Right.MEASURE);
    }

    synchronized void reset() {
        trace.clear();
        started = -1;
        lastTick = -1;
        changed();
    }

    /** Le passage à un nouveau câblage invalide les commandes, les références et les rôles. */
    synchronized void remap(int[] sources) {
        trace.remap(sources);
        if (sources.length == 0) { started = -1; lastTick = -1; }
        diagnosis.reset();
        changed();
    }

    private void changed() {
        if (lastTick < 0) probesSuspended = false;
        trigger = 0;
        previous = null;
        readings = new Reading[0];
        event = "";
    }

    /** Un changement même transitoire des droits invalide tout ancien point d'arrêt. */
    synchronized void arm(int mode) {
        synchronized (Permissions.class) {
            triggerRevision = Permissions.revision();
            armedPattern = pattern;
            trigger = !closed && Permissions.allowed(Right.MEASURE) && Permissions.allowed(Right.TIME)
                    && Permissions.allowed(Right.ADVANCED) ? mode : 0;
        }
    }

    private boolean mayControl(long revision) {
        return !closed && revision == Permissions.revision() && authorized()
                && Permissions.allowed(Right.TIME) && Permissions.allowed(Right.ADVANCED);
    }

    synchronized void reverseBus() {
        reversed = !reversed;
        if (trigger == 2) {
            trigger = 0;
            event = "Ordre du bus modifié · point d’arrêt désarmé";
        }
    }

    synchronized void sample() {
        if (triggerRevision != Permissions.revision()) trigger = 0;
        if (controlRevision != Permissions.revision() && controlRevision >= 0) restoreClock();
        if (closed || !authorized()) {
            study.clear();
            range.release(server.getLevel(dimension));
            restore();
            return;
        }
        if (!Permissions.allowed(Right.TIME) || !Permissions.allowed(Right.ADVANCED)) restore();
        ServerLevel level = server.getLevel(dimension);
        if (level == null) return;
        range.update(this,level);
        study.sample(this,level);
        long tick = level.getGameTime();
        var timer = server.tickRateManager();
        speed = timer.tickrate();
        frozen = timer.isFrozen();
        if (!frozen) ownsFreeze = false;
        if (appliedRate > 0 && speed != appliedRate) appliedRate = 0;
        mspt = server.getAverageTickTimeNanos() / 1e6;
        Pin selected = target;
        if (!Objects.equals(selected, previousTarget)) {
            observed = -1;
            previousTarget = selected;
            inspection.clear();
            focusStart = selected == null ? -1 : tick;
            focusTime = selected == null ? null : java.time.Instant.now();
        }
        focus = selected == null ? GAP : read(level, selected);
        if (!Permissions.allowed(Right.ADVANCED)) {
            inspection.clear();
            gapPending = true;
            previous = null;
            readings = new Reading[0];
            return;
        }
        if (selected != null && !server.isPaused()) {
            if (observed > tick) inspection.clear();
            if (observed != tick) {
                inspection.add(new Frame(tick,System.nanoTime(),false,focus.value(),focus.input(),focus.output()));
                observed = tick;
            }
        }
        if (pins.isEmpty() || tick == lastTick || server.isPaused()) return;
        if (tick < lastTick) reset();
        int active = 0;
        for (int i = 0; i < pins.size(); i++) if (!disabled[i]) active++;
        boolean skip = budget.skip(tick, mspt, speed, active, trigger != 0 || frozen || ownsFreeze);
        if (active == 0) {
            // Conserver les mesures précédentes sans remplir la trace de trames vides.
            if (readings.length != 0) readings = new Reading[0];
            previous = null;
            probesSuspended = lastTick >= 0;
            return;
        }
        if (started < 0) started = tick;
        boolean gap = gapPending || probesSuspended || skip;
        probesSuspended = false;
        gapPending = false;
        int[] values = new int[pins.size()];
        Reading[] current = new Reading[pins.size()];
        for (int i = 0; i < pins.size(); i++) {
            Pin pin = pins.get(i);
            current[i] = gap || disabled[i] ? GAP : pin.equals(selected) ? focus : read(level, pin);
            if (i>=readings.length || !current[i].key().equals(readings[i].key())) componentSince[i]=tick;
            values[i] = current[i].value();
        }
        readings = current;
        var frame = new Frame(tick, System.nanoTime(), reversed, values);
        trace.add(frame);
        lastTick = tick;
        int mode = trigger;
        if (mode != 0 && Permissions.allowed(Right.TIME) && Permissions.allowed(Right.ADVANCED)) {
            String bits = frame.bus(values.length, reversed);
            boolean hit = switch (mode) {
                case 1 -> frame.rising(previous, 0);
                case 2 -> bits.equals(armedPattern);
                case 3 -> frame.level(0) > 0 && frame.level(1) > 0;
                case 4 -> previous != null && SignalTrace.violation(List.<Frame>of(previous, frame), 0, 1) >= 0;
                default -> false;
            };
            if (hit) {
                synchronized (Permissions.class) {
                    if (!timer.isFrozen() && mayControl(triggerRevision)) {
                        trigger = 0;
                        controlRevision = triggerRevision;
                        timer.setFrozen(true);
                        ownsFreeze = true;
                        String reason = switch (mode) {
                            case 1 -> "P1 ↑";
                            case 2 -> "Bus = " + armedPattern;
                            case 3 -> "P1 & P2";
                            default -> "WRITE · Δ DATA";
                        };
                        event = "GT " + tick + "  ·  #" + mode + "  " + reason + "  ·  "
                                + bits + (reversed ? " LSB" : " MSB");
                        frozen = true;
                    }
                }
            }
        } else trigger = 0;
        previous = frame;
    }

    /** Restaure seulement les changements dont cet outil est encore propriétaire. */
    void restore() {
        trigger = 0;
        restoreClock();
    }

    private void restoreClock() {
        controlRevision = -1;
        var timer = server.tickRateManager();
        if (ownsFreeze && timer.isFrozen()) {
            if (timer.isSteppingForward()) timer.stopStepping();
            timer.setFrozen(false);
        }
        ownsFreeze = false;
        if (appliedRate > 0 && timer.tickrate() == appliedRate) timer.setTickRate(initialRate);
        appliedRate = 0;
    }

    void close() {
        closed = true;
        study.clear();
        if (!server.isStopped()) server.execute(()->{ range.release(server.getLevel(dimension)); restore(); });
    }

    /** Vérification des droits au moment même de l'exécution, sur le fil serveur. */
    void time(int step, int rate) {
        long revision = Permissions.revision();
        server.execute(() -> applyTime(step, rate, revision));
    }

    private void applyTime(int step, int rate, long revision) {
        synchronized (Permissions.class) {
            if (!mayControl(revision)) return;
            if (controlRevision >= 0 && controlRevision != revision) restoreClock();
            controlRevision = revision;
            var timer = server.tickRateManager();
            if (timer.isFrozen() && !ownsFreeze) return;
            if (rate >= 1 && rate <= 40) {
                if (appliedRate == 0 || timer.tickrate() != appliedRate) initialRate = timer.tickrate();
                timer.setTickRate(rate);
                appliedRate = timer.tickrate();
            } else if (step < 0 && ownsFreeze) {
                if (timer.isSteppingForward()) timer.stopStepping();
                timer.setFrozen(false);
                ownsFreeze = false;
            } else if (step == 0 && !timer.isFrozen()) {
                timer.setFrozen(true);
                ownsFreeze = true;
            } else if (step > 0 && step <= 200 && timer.isFrozen() && ownsFreeze) {
                timer.stepGameIfPaused(step);
            }
        }
    }

    /** Le rayon vanilla et les formes qu'il consulte ne voient que les chunks déjà disponibles. */
    private static final class LoadedRay implements BlockGetter {
        private final ServerLevel level;
        private LevelChunk last;
        private long key;
        private boolean missing;

        LoadedRay(ServerLevel level) { this.level = level; }

        private @Nullable LevelChunk chunk(@NonNull BlockPos pos) {
            long packed = ChunkPos.pack(pos);
            if (last == null || packed != key) {
                key = packed;
                last = level.getChunkSource().getChunkNow(pos.getX() >> 4,pos.getZ() >> 4);
                if (last == null) missing = true;
            }
            return last;
        }

        @Override public int getHeight() { return level.getHeight(); }
        @Override public int getMinY() { return level.getMinY(); }

        @Override public @Nullable BlockEntity getBlockEntity(@NonNull BlockPos pos) {
            var current = chunk(pos);
            return current == null ? null : current.getBlockEntities().get(pos);
        }

        @Override public @NonNull BlockState getBlockState(@NonNull BlockPos pos) {
            var current = chunk(pos);
            return current == null ? Blocks.BARRIER.defaultBlockState() : current.getBlockState(pos);
        }

        @Override public @NonNull FluidState getFluidState(@NonNull BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }
    }

    boolean visible(ServerLevel level, @NonNull BlockPos pos) {
        return visible(level,pos,null);
    }

    boolean visible(ServerLevel level, @NonNull BlockPos pos, @Nullable Direction face) {
        if (range.follows(pos) || Permissions.allowed(Right.HIDDEN)) return true;
        var player = server.getPlayerList().getPlayer(owner);
        if (player == null) return false;
        Vec3 eye = player.getEyePosition();
        Vec3 center = Vec3.atCenterOf(pos);
        // Une sonde reste fixe quand on tourne la tête ou sort de la portée de pose.
        // Borner le parcours à la distance de vue du serveur, même pour un chunk forcé.
        int radius = 16 * (server.getPlayerList().getViewDistance() + 2);
        if (Math.abs(eye.x - center.x) > radius || Math.abs(eye.z - center.z) > radius
                || Math.abs(eye.y - center.y) > level.getHeight() + 2) return false;
        var ray = new LoadedRay(level);
        fr.guimex.redstoneengineering.builder.WorldActivity.ray();
        var hit = ray.clip(new ClipContext(eye,center,ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,CollisionContext.empty()));
        if (ray.missing) return false;
        if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos)) return true;
        if (face == null) return false;

        // Le bloc voisin peut masquer le centre sans cacher la face visée.
        // Terminer juste à l'intérieur pour que le serveur vérifie le premier impact.
        var end = center.relative(face, 0.5 - 1.0e-4);
        fr.guimex.redstoneengineering.builder.WorldActivity.ray();
        var surface = ray.clip(new ClipContext(eye,end,ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,CollisionContext.empty()));
        return !ray.missing && surface.getType() == HitResult.Type.BLOCK
                && surface.getBlockPos().equals(pos) && surface.getDirection() == face;
    }

    private Reading read(ServerLevel level, Pin pin) {
        inspected++;
        fr.guimex.redstoneengineering.builder.WorldActivity.acquisition();
        BlockPos pos = pin.pos();
        // Les lectures vanilla du signal peuvent consulter les voisins des voisins.
        for (int x = (pos.getX() - 3) >> 4; x <= (pos.getX() + 3) >> 4; x++) {
            for (int z = (pos.getZ() - 3) >> 4; z <= (pos.getZ() + 3) >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return GAP;
            }
        }
        if (!level.shouldTickBlocksAt(ChunkPos.pack(pos)) || !visible(level,pos,pin.face())) return GAP;
        var state = level.getBlockState(pos);
        if (state.isAir()) return AIR;
        boolean diode = state.getBlock() instanceof DiodeBlock;
        boolean repeat = state.is(Blocks.REPEATER);
        boolean wire = state.is(Blocks.REDSTONE_WIRE);
        int input = level.getBestNeighborSignal(pos);
        int output = 0;
        for (Direction side : Direction.values()) output = Math.max(output, state.getSignal(level, pos, side));
        String flow = "";
        if (diode) {
            var back = state.getValue(DiodeBlock.FACING);
            if (back == null) return GAP;
            var from = pos.relative(back);
            var source = level.getBlockState(from);
            input = level.getSignal(from, back);
            if (source.is(Blocks.REDSTONE_WIRE)) input = Math.max(input, source.getValue(RedstoneWireBlock.POWER));
            flow = back.getName() + " → " + back.getOpposite().getName();
        } else if (state.hasProperty(BlockStateProperties.FACING)) {
            flow = state.getValue(BlockStateProperties.FACING).getName();
        }
        int value = wire ? state.getValue(RedstoneWireBlock.POWER) : output;
        if (!wire && !diode && !state.isSignalSource()) {
            value = input;
            for (var flag : List.of(BlockStateProperties.LIT, BlockStateProperties.EXTENDED,
                    BlockStateProperties.OPEN, BlockStateProperties.POWERED, BlockStateProperties.TRIGGERED)) {
                if (state.hasProperty(flag)) {
                    value = state.getValue(flag) ? 15 : 0;
                    break;
                }
            }
        }
        StringBuilder sides = new StringBuilder();
        if (wire) {
            RedstoneWireBlock.PROPERTY_BY_DIRECTION.forEach((dir, property) -> {
                if (state.getValue(Objects.requireNonNull(property)).isConnected()) sides.append(dir.getName()).append(" ");
            });
        }
        var toward = pin.face().getOpposite();
        boolean qc = input==0 && (state.is(Blocks.PISTON) || state.is(Blocks.STICKY_PISTON)
                || state.is(Blocks.DISPENSER) || state.is(Blocks.DROPPER))
                && visible(level,pos.above()) && level.hasNeighborSignal(pos.above());
        return new Reading(state.getBlock().getDescriptionId(), value, input, output,
                state.getDirectSignal(level, pos, toward), state.getSignal(level, pos, toward),
                repeat ? state.getValue(RepeaterBlock.DELAY) : 0,
                repeat && state.getValue(RepeaterBlock.LOCKED), diode, wire, qc, flow, sides.toString());
    }
}
