package fr.guimex.redstoneengineering.wrench;

import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

/** Une action de Multiclé est locale à la partie solo privée et vérifiée sur le fil serveur. */
public final class WrenchServer {
    /** Sortie de la diode ou propriété FACING pour les autres pièces. Une direction absente conserve le sens vanilla. */
    public record Action(@NonNull UUID owner, ResourceKey<Level> dimension, @NonNull BlockHitResult hit, @NonNull Item part,
                         @Nullable Direction output, int delay, boolean subtract, long revision) {}

    private static final @NonNull InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final ThreadLocal<Attempt> CURRENT = new ThreadLocal<>();

    private WrenchServer() {}

    private static boolean valid(Action a) {
        return a != null && java.util.Objects.nonNull(a.owner) && a.dimension != null && java.util.Objects.nonNull(a.hit)
                && a.hit.getType() == HitResult.Type.BLOCK && !a.hit.isInside() && !a.hit.isWorldBorderHit()
                && a.part instanceof BlockItem && WrenchItem.PARTS.contains(a.part)
                && a.delay >= 1 && a.delay <= 4 && (!(a.output instanceof Direction output) || output.getAxis().isHorizontal()
                || a.part == Items.OBSERVER || a.part == Items.PISTON || a.part == Items.STICKY_PISTON);
    }

    /** Case voisine de la face visée. L’occupation est vérifiée séparément, sans écraser un bloc remplaçable. */
    public static @NonNull BlockPos target(Player player, Action action) {
        return action.hit.getBlockPos().relative(action.hit.getDirection()).immutable();
    }

    /** Aperçu conservateur. Un refus ne déclenche jamais une pose de substitution. */
    public static @Nullable BlockState preview(Player player, Action a) {
        if (!valid(a)) return null;
        Level level = player.level();
        BlockPos pos = target(player, a);
        if (!level.dimension().equals(a.dimension) || !level.isInWorldBounds(pos) || !loaded(level, pos, 3)
                || !level.getBlockState(pos).isAir() || !player.isWithinBlockInteractionRange(pos, 0)
                || !player.isWithinBlockInteractionRange(a.hit.getBlockPos(), 0)) return null;
        var context = new BlockPlaceContext(player, HAND, new ItemStack(a.part), a.hit);
        if (!context.canPlace() || !context.getClickedPos().equals(pos)) return null;
        var block = ((BlockItem) a.part).getBlock();
        BlockState state = a.part == Items.REDSTONE_TORCH ? torch(context) : block.getStateForPlacement(context);
        if (state == null || !state.canSurvive(level, pos)) return null;
        var result = configure(level, pos, state, a);
        return result.canSurvive(level, pos) && level.isUnobstructed(result, pos, CollisionContext.placementContext(player))
                ? result : null;
    }

    // StandingAndWallBlockItem privilégie la face visée puis les autres supports possibles.
    private static @Nullable BlockState torch(@NonNull BlockPlaceContext context) {
        var wall = Blocks.REDSTONE_WALL_TORCH.getStateForPlacement(context);
        for (Direction side : context.getNearestLookingDirections()) {
            if (side == Direction.UP) continue;
            var state = side == Direction.DOWN ? Blocks.REDSTONE_TORCH.getStateForPlacement(context) : wall;
            if (state != null && state.canSurvive(context.getLevel(), context.getClickedPos())) return state;
        }
        return null;
    }

    private static @NonNull BlockState configure(@NonNull Level level, @NonNull BlockPos pos, @NonNull BlockState state, Action a) {
        Direction output = a.output;
        if (DiodeBlock.isDiode(state)) {
            if (output != null) state = Objects.requireNonNull(state.setValue(DiodeBlock.FACING, opposite(output)));
            if (state.getBlock() instanceof RepeaterBlock repeater) {
                return Objects.requireNonNull(state.setValue(RepeaterBlock.DELAY, a.delay)
                        .setValue(RepeaterBlock.LOCKED, repeater.isLocked(level, pos, state)));
            }
            return Objects.requireNonNull(state.setValue(ComparatorBlock.MODE, a.subtract ? ComparatorMode.SUBTRACT : ComparatorMode.COMPARE));
        }
        if (output == null) return state;
        if (state.is(Blocks.LEVER)) return Objects.requireNonNull(state.setValue(LeverBlock.FACING, output));
        if (state.is(Blocks.OBSERVER) || state.getBlock() instanceof PistonBaseBlock)
            return Objects.requireNonNull(state.setValue(DirectionalBlock.FACING, output));
        return state;
    }

    private static Direction opposite(Direction output) { return output.getOpposite(); }

    private static boolean loaded(Level level, BlockPos pos, int radius) {
        int x = pos.getX(), z = pos.getZ();
        for (int cx = (x - radius) >> 4; cx <= (x + radius) >> 4; cx++)
            for (int cz = (z - radius) >> 4; cz <= (z + radius) >> 4; cz++)
                if (level instanceof ServerLevel server ? server.getChunkSource().getChunkNow(cx, cz) == null
                        : !level.getChunkSource().hasChunk(cx, cz)) return false;
        return true;
    }

    private static boolean allowed(ServerPlayer player, Action a, @NonNull BlockPos pos, @NonNull ItemStack stack) {
        var level = player.level();
        var server = level.getServer();
        var source = a.hit.getBlockPos();
        var wrench = player.getMainHandItem();
        if (server.isDedicatedServer() || !server.isSingleplayer() || server.isPublished()
                || server.getPlayerCount() != 1 || !server.isSingleplayerOwner(player.nameAndId())
                || server.getPlayerList().getPlayer(a.owner) != player || !player.connection.isAcceptingMessages()
                || !level.dimension().equals(a.dimension) || !player.isAlive() || player.isRemoved()
                || !player.isCreative() || !player.mayBuild() || !wrench.is(WrenchItem.ITEM)
                || player.getCooldowns().isOnCooldown(wrench) || player.getCooldowns().isOnCooldown(stack)
                || !stack.is(a.part) || !Permissions.allowed(Permissions.Right.PLACE) || a.revision != Permissions.revision()
                || !level.isInWorldBounds(source) || !level.isInWorldBounds(pos)
                || !player.isWithinBlockInteractionRange(source, 0) || !player.isWithinBlockInteractionRange(pos, 0)
                || !loaded(level, pos, 3) || !loaded(level, player.blockPosition(), 7)
                || !player.mayInteract(level, source) || !player.mayInteract(level, pos)
                || !player.mayUseItemAt(source, a.hit.getDirection(), wrench)
                || !player.mayUseItemAt(pos, a.hit.getDirection(), stack)) return false;
        // La face est recalculée côté serveur. Les coordonnées transmises ne permettent pas de traverser un obstacle.
        return player.pick(Math.min(6, player.blockInteractionRange()), 1, false) instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(source)
                && hit.getDirection() == a.hit.getDirection() && hit.getLocation().distanceToSqr(a.hit.getLocation()) < .25;
    }

    /** Utilise une pile indépendante avec le parcours vanilla complet, y compris les refus Fabric. */
    public static boolean place(MinecraftServer server, Action a) {
        if (!server.isSameThread() || CURRENT.get() != null || !valid(a)) return false;
        var player = server.getPlayerList().getPlayer(a.owner);
        if (player == null) return false;
        var stack = new ItemStack(a.part);
        var pos = target(player, a);
        if (!allowed(player, a, pos, stack)) return false;
        var expected = preview(player, a);
        if (expected == null) return false;
        var attempt = new Attempt(player, a, stack, pos, expected);
        CURRENT.set(attempt);
        try {
            var use = new UseOnContext(player.level(), player, HAND, stack, a.hit);
            var result = stack.useOn(use);
            return result instanceof InteractionResult.Success && attempt.authorized
                    && player.level().getBlockState(pos).is(expected.getBlock());
        } finally {
            CURRENT.remove();
        }
    }

    private static final class Attempt {
        final ServerPlayer player;
        final Action action;
        @NonNull final ItemStack stack;
        @NonNull final BlockPos pos;
        final BlockState expected;
        final BlockState source;
        final ItemStack wrench;
        @NonNull final ItemStack original;
        final int slot;
        boolean consumed, authorized;

        Attempt(ServerPlayer player, Action action, @NonNull ItemStack stack, @NonNull BlockPos pos, BlockState expected) {
            this.player = player;
            this.action = action;
            this.stack = stack;
            this.pos = pos;
            this.expected = expected;
            this.source = player.level().getBlockState(action.hit.getBlockPos());
            this.wrench = player.getMainHandItem();
            this.original = stack.copy();
            this.slot = player.getInventory().getSelectedSlot();
        }
    }

    /** Crochet de BlockItem. Applique la direction avant les notifications et ticks de pose vanilla. */
    public static BlockState orient(@NonNull BlockPlaceContext context, BlockState state) {
        var attempt = CURRENT.get();
        return attempt != null && context.getItemInHand() == attempt.stack && state.is(attempt.expected.getBlock())
                ? attempt.expected : state;
    }

    /** Revalidation finale de la pile, du monde et de la forme au dernier point commun des BlockItem. */
    public static boolean mayPlace(@NonNull BlockPlaceContext context, BlockState state) {
        var t = CURRENT.get();
        if (t == null || context.getItemInHand() != t.stack) return true;
        if (t.consumed) return false;
        t.consumed = true;
        var level = t.player.level();
        t.authorized = context.getPlayer() == t.player && context.getLevel() == level && context.getHand() == HAND
                && context.getClickedPos().equals(t.pos) && t.wrench == t.player.getMainHandItem() && state == t.expected
                && t.slot == t.player.getInventory().getSelectedSlot() && ItemStack.matches(t.stack, t.original)
                && allowed(t.player, t.action, t.pos, t.stack)
                && level.getBlockState(t.action.hit.getBlockPos()) == t.source && preview(t.player, t.action) == state;
        return t.authorized;
    }

    /** État qu’un réglage produirait sur le composant visé, sans toucher à son entité de bloc. */
    public static @Nullable BlockState adjustment(Player player, Action a) {
        if (!valid(a)) return null;
        Level level = player.level();
        var pos = a.hit.getBlockPos();
        if (!level.dimension().equals(a.dimension) || !level.isInWorldBounds(pos)
                || !player.isWithinBlockInteractionRange(pos, 0) || !loaded(level, pos, 3)) return null;
        var state = level.getBlockState(pos);
        if (!state.is(((BlockItem) a.part).getBlock())) return null;
        boolean piston = state.getBlock() instanceof PistonBaseBlock;
        if (!(DiodeBlock.isDiode(state) || piston || state.is(Blocks.LEVER) || state.is(Blocks.OBSERVER))) return null;
        if (piston && (state.getValue(PistonBaseBlock.EXTENDED) || level.hasNeighborSignal(pos) || level.hasNeighborSignal(pos.above()))
                || state.is(Blocks.LEVER) && state.getValue(LeverBlock.POWERED)
                || state.is(Blocks.OBSERVER) && state.getValue(ObserverBlock.POWERED)) return null;
        var after = configure(level, pos, state, a);
        if (state == after || !after.canSurvive(level, pos)) return null;
        if (level instanceof ServerLevel server && (state.is(Blocks.OBSERVER)
                || state.is(Blocks.REPEATER) && state.getValue(DiodeBlock.FACING) != after.getValue(DiodeBlock.FACING))
                && (server.getBlockTicks().hasScheduledTick(pos, state.getBlock())
                || server.getBlockTicks().willTickThisTick(pos, state.getBlock()))) return null;
        return after;
    }

    /** Applique uniquement le réglage choisi au bloc exact sous le viseur du propriétaire. */
    public static boolean adjust(MinecraftServer server, Action a) {
        if (!server.isSameThread() || CURRENT.get() != null || !valid(a)) return false;
        var player = server.getPlayerList().getPlayer(a.owner);
        var pos = a.hit.getBlockPos();
        var stack = new ItemStack(a.part);
        if (player == null || !allowed(player, a, pos, stack)) return false;
        var level = player.level();
        var before = level.getBlockState(pos);
        var after = adjustment(player, a);
        if (after == null || !allowed(player, a, pos, stack) || before != level.getBlockState(pos)
                || !level.setBlockAndUpdate(pos, after)) return false;
        level.neighborChanged(pos, after.getBlock(), null);
        return level.getBlockState(pos).is(after.getBlock());
    }
}
