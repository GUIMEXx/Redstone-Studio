package fr.guimex.redstoneengineering.autodust;

import fr.guimex.redstoneengineering.config.AutoDustFilter;
import fr.guimex.redstoneengineering.config.AutoDustFilter.Color;
import fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Une tentative synchrone sur le fil serveur, sans tâche différée ni parcours du monde au repos. */
@NullMarked
public final class AutoDustPlacement {
    private static final ThreadLocal<@Nullable Attempt> CURRENT = new ThreadLocal<>();

    private AutoDustPlacement() {}

    /** Compare l'identité des blocs vanilla, y compris le verre incolore, indépendant des teintes. */
    public static boolean matches(Block block, AutoDustFilter filter) {
        Support support = Support.BY_BLOCK.get(block);
        return support != null && filter.allows(support.family(), support.color());
    }

    private record Support(SupportFamily family, @Nullable Color color) {
        private static final Map<Block, Support> BY_BLOCK = index();

        private static Map<Block, Support> index() {
            var blocks = new IdentityHashMap<Block, Support>();
            blocks.put(Blocks.GLASS, new Support(SupportFamily.CLEAR_GLASS, null));
            for (Color color : Color.values()) {
                DyeColor dye = DyeColor.valueOf(Objects.requireNonNull(color.name()));
                blocks.put(Blocks.WOOL.pick(dye), new Support(SupportFamily.WOOL, color));
                blocks.put(Blocks.CONCRETE.pick(dye), new Support(SupportFamily.CONCRETE, color));
                blocks.put(Blocks.STAINED_GLASS.pick(dye), new Support(SupportFamily.STAINED_GLASS, color));
            }
            return blocks;
        }
    }

    /**
     * Revérifie l'autorisation de la session avant l'usage de la poudre puis avant l'écriture.
     * Renvoie vrai uniquement si Minecraft a accepté l'usage et si le fil est présent.
     */
    static boolean tryDust(ServerLevel level, ServerPlayer player, BlockPos source, Block support,
                           InteractionHand hand, AutoDustFilter filter, BooleanSupplier active) {
        if (!level.getServer().isSameThread() || inProgress() || !matches(support, filter)) {
            return false;
        }
        var attempt = new Attempt(level, player, source.immutable(), support, hand, active);
        CURRENT.set(attempt);
        try {
            return attempt.place();
        } finally {
            CURRENT.remove();
        }
    }

    /** Évite de traiter les poses imbriquées produites par l'usage de la poudre. */
    public static boolean inProgress() {
        return CURRENT.get() != null;
    }

    /** Dernier contrôle avant l'écriture vanilla, limité à la pile temporaire de cette tentative. */
    public static boolean mayPlace(BlockPlaceContext context, BlockState state) {
        Attempt attempt = CURRENT.get();
        if (attempt == null || context.getItemInHand() != attempt.dust) {
            return true;
        }
        if (attempt.consumed) {
            return false;
        }
        attempt.consumed = true;
        return context.getPlayer() == attempt.player && context.getLevel() == attempt.level
                && context.getHand() == attempt.hand && state.is(Blocks.REDSTONE_WIRE)
                && context.getClickedPos().equals(attempt.target) && attempt.allowed();
    }

    private static final class Attempt {
        private final ServerLevel level;
        private final ServerPlayer player;
        private final BlockPos source;
        private final BlockPos target;
        private final Block support;
        private final InteractionHand hand;
        private final BooleanSupplier active;
        private final ItemStack dust = new ItemStack(Items.REDSTONE);
        private boolean consumed;

        private Attempt(ServerLevel level, ServerPlayer player, BlockPos source, Block support,
                        InteractionHand hand, BooleanSupplier active) {
            this.level = level;
            this.player = player;
            this.source = source;
            this.target = source.above();
            this.support = support;
            this.hand = hand;
            this.active = active;
        }

        private boolean place() {
            if (!allowed()) {
                return false;
            }
            var hit = new BlockHitResult(Vec3.atCenterOf(source).add(0, 0.5, 0), Direction.UP, source, false);
            var use = new UseOnContext(level, player, hand, dust, hit);
            // ItemEvents.USE_ON peut refuser la pose ou changer le monde. Le Mixin revalide ensuite la cible.
            if (!(dust.useOn(use) instanceof InteractionResult.Success) || !consumed) {
                return false;
            }
            var chunk = level.getChunkSource().getChunkNow(target.getX() >> 4, target.getZ() >> 4);
            return chunk != null && chunk.getBlockState(target).is(Blocks.REDSTONE_WIRE);
        }

        private boolean allowed() {
            return active.getAsBoolean() && player.level() == level && player.isAlive()
                    && player.isCreative() && player.mayBuild() && !player.getCooldowns().isOnCooldown(dust)
                    && level.isInWorldBounds(source) && level.isInWorldBounds(target)
                    && player.isWithinBlockInteractionRange(source, 0.0)
                    && player.isWithinBlockInteractionRange(target, 0.0)
                    && neighborsLoaded() && player.mayInteract(level, source) && player.mayInteract(level, target)
                    && player.mayUseItemAt(source, Direction.UP, dust) && player.mayUseItemAt(target, Direction.UP, dust)
                    && level.getBlockState(source).is(support) && level.getBlockState(target).isAir();
        }

        // Couvrir les notifications de coin et leurs voisins directs. getChunkNow ne demande jamais de chargement.
        private boolean neighborsLoaded() {
            var chunks = level.getChunkSource();
            int x = target.getX();
            int z = target.getZ();
            for (int cx = (x - 3) >> 4; cx <= (x + 3) >> 4; cx++) {
                for (int cz = (z - 3) >> 4; cz <= (z + 3) >> 4; cz++) {
                    if (chunks.getChunkNow(cx, cz) == null) {
                        return false;
                    }
                }
            }
            return true;
        }
    }
}
