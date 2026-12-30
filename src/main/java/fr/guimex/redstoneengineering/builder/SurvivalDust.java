package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

/** Geste de survie explicite. Seul BlockItem modifie la pile réellement tenue. */
public final class SurvivalDust {
    private static final ThreadLocal<SurvivalDust> CURRENT = new ThreadLocal<>();
    private final ServerPlayer player;
    private final BuilderServer.Request request;
    private final BuilderServer.Edit edit;
    private final @NonNull ItemStack stack;
    private final @NonNull ItemStack initial;
    private final long revision;
    private final int slot;
    private boolean used;

    private SurvivalDust(ServerPlayer player, BuilderServer.Request request, BuilderServer.Edit edit, long revision) {
        this.player = player;
        this.request = request;
        this.edit = edit;
        this.revision = revision;
        this.stack = player.getMainHandItem();
        this.initial = stack.copy();
        this.slot = player.getInventory().getSelectedSlot();
    }

    static BlockHitResult aimed(ServerPlayer player, BlockPos pos) {
        if (!player.getMainHandItem().is(Items.REDSTONE) || player.getMainHandItem().has(net.minecraft.core.component.DataComponents.BLOCK_STATE)
                || player.getCooldowns().isOnCooldown(player.getMainHandItem())
                || !player.mayUseItemAt(pos.below(), Direction.UP, player.getMainHandItem())
                || !player.mayUseItemAt(pos, Direction.UP, player.getMainHandItem())) return null;
        return player.pick(Math.min(5, player.blockInteractionRange()), 1, false) instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && !hit.isInside() && !hit.isWorldBorderHit()
                && hit.getDirection() == Direction.UP && hit.getBlockPos().equals(pos.below()) ? hit : null;
    }

    static boolean place(ServerPlayer player, BuilderServer.Request request, BuilderServer.Edit edit, long revision) {
        if (CURRENT.get() != null || !edit.before().isAir() || !edit.after().is(Blocks.REDSTONE_WIRE)) return false;
        var hit = aimed(player, edit.pos());
        if (hit == null) return false;
        var attempt = new SurvivalDust(player, request, edit, revision);
        CURRENT.set(attempt);
        try {
            var result = attempt.stack.useOn(new UseOnContext(java.util.Objects.requireNonNull(player), InteractionHand.MAIN_HAND, hit));
            return result instanceof InteractionResult.Success && attempt.used
                    && attempt.initial.getCount() == attempt.stack.getCount() + 1
                    && player.level().getBlockState(edit.pos()).is(Blocks.REDSTONE_WIRE);
        } finally {
            CURRENT.remove();
        }
    }

    /** Dernier contrôle après les callbacks Fabric. Une tentative ne peut aboutir qu’une fois. */
    public static boolean mayPlace(BlockPlaceContext context, BlockState state) {
        var t = CURRENT.get();
        if (t == null || context.getItemInHand() != t.stack) return true;
        if (t.used) return false;
        t.used = true;
        var pos = t.edit.pos();
        var player = t.player;
        var level = player.level();
        return context.getLevel() == level && context.getPlayer() == player && context.getHand() == InteractionHand.MAIN_HAND
                && context.getClickedPos().equals(pos) && state.is(Blocks.REDSTONE_WIRE)
                && player.getInventory().getSelectedSlot() == t.slot && player.getMainHandItem() == t.stack
                && ItemStack.matches(t.initial, t.stack) && t.revision == Permissions.revision()
                && Permissions.allowed(Permissions.Right.PLACE)
                && BuilderServer.eligible(level.getServer(), player, t.request) && BuilderServer.reachable(player, pos)
                && aimed(player, pos) != null && level.getBlockState(pos.below()) == t.edit.support()
                && level.getBlockState(pos) == t.edit.before() && state.canSurvive(level, pos);
    }
}
