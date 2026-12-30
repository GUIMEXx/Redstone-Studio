package fr.guimex.redstoneengineering.autodust;

import fr.guimex.redstoneengineering.config.AutoDustFilter;
import fr.guimex.redstoneengineering.config.AutoDustFilter.Color;
import fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily;
import net.fabricmc.fabric.api.event.player.ItemEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

import static java.util.Objects.requireNonNull;

/**
 * Le serveur de test ne possède aucun joueur solo autorisé. On vérifie ce refus par
 * un geste réel, puis on exerce directement le moteur de pose sans modifier les droits du mod.
 */
@NullMarked
public final class AutoDustPlacementGameTest {
    private static final BlockPos SOURCE = new BlockPos(3, 2, 3);
    private static final BlockPos TARGET = SOURCE.above();
    private static final Block BLUE = requireNonNull(Blocks.WOOL.blue());
    private static final Block RED = requireNonNull(Blocks.WOOL.red());
    private static final AutoDustFilter ALL = requireNonNull(AutoDustFilter.defaults());
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    @GameTest
    public void serverWithoutSoloOwnerLeavesPlacementsAlone(GameTestHelper test) {
        var player = prepare(test);
        try (var probe = new DustProbe(player)) {
            test.assertTrue(placeSupport(test, player, SOURCE) instanceof InteractionResult.Success,
                    "Le serveur accepte la laine.");
            test.assertBlockPresent(BLUE, SOURCE);
            test.assertBlockPresent(Blocks.AIR, TARGET);
            test.assertTrue(placeSupport(test, player, SOURCE) == InteractionResult.FAIL,
                    "Le serveur refuse la deuxième pose dans la même case.");
            test.assertTrue(probe.calls == 0, "Aucune tentative automatique hors du solo privé.");
        }
        test.succeed();
    }

    @GameTest
    public void eightWiresTransmitPowerWithoutDuplicateAttempts(GameTestHelper test) {
        var player = prepare(test);
        // Ligne coudée pour contenir les deux extrémités dans la structure de 8 × 8.
        var start = new BlockPos(1, 2, 2);
        var corner = start.east(4);
        var end = corner.south(3);
        @NonNull BlockPos[] line = {start, start.east(), start.east(2), start.east(3), corner,
                corner.south(), corner.south(2), end};
        var lamp = end.above().south();
        test.setBlock(lamp, Blocks.REDSTONE_LAMP);
        try (var probe = new DustProbe(player)) {
            for (var pos : line) {
                test.assertTrue(placeSupport(test, player, pos) instanceof InteractionResult.Success,
                        "Chaque support est accepté par Minecraft.");
                var held = player.getItemInHand(HAND);
                int count = held.getCount();
                test.assertTrue(dust(test, player, pos, BLUE, ALL), "Le fil doit être posé sur " + pos);
                test.assertFalse(dust(test, player, pos, BLUE, ALL), "Un rejeu doit être sans effet.");
                test.assertTrue(player.getItemInHand(HAND) == held && held.getCount() == count,
                        "La pile du joueur doit rester intacte.");
            }
            test.assertBlockProperty(lamp, RedstoneLampBlock.LIT, false);
            var power = start.west().above();
            test.setBlock(power, Blocks.REDSTONE_BLOCK);
            test.assertBlockProperty(lamp, RedstoneLampBlock.LIT, true);
            test.setBlock(power, Blocks.AIR);
            test.assertBlockProperty(end.above(), RedstoneWireBlock.POWER, 0);
            test.setBlock(power, Blocks.REDSTONE_BLOCK);
            for (int i = 0; i < line.length; i++) {
                test.assertBlockPresent(BLUE, line[i]);
                test.assertBlockPresent(Blocks.REDSTONE_WIRE, line[i].above());
                test.assertBlockProperty(line[i].above(), RedstoneWireBlock.POWER, 15 - i);
            }
            test.assertTrue(probe.calls == 8, "Huit usages de poudre, malgré les rejeux et les mises à jour.");
        }
        test.succeed();
    }

    @GameTest
    public void checksEveryVanillaSupportAndExcludesLookalikes(GameTestHelper test) {
        var player = prepare(test);
        for (var dye : DyeColor.values()) {
            var oneColor = Set.of(Color.valueOf(dye.name()));
            checkSupport(test, player, requireNonNull(Blocks.WOOL.pick(dye)),
                    new AutoDustFilter(Set.of(SupportFamily.WOOL), oneColor));
            checkSupport(test, player, requireNonNull(Blocks.CONCRETE.pick(dye)),
                    new AutoDustFilter(Set.of(SupportFamily.CONCRETE), oneColor));
            checkSupport(test, player, requireNonNull(Blocks.STAINED_GLASS.pick(dye)),
                    new AutoDustFilter(Set.of(SupportFamily.STAINED_GLASS), oneColor));
        }
        checkSupport(test, player, Blocks.GLASS, new AutoDustFilter(Set.of(SupportFamily.CLEAR_GLASS), Set.of()));
        for (Block block : List.of(Blocks.GLASS_PANE, requireNonNull(Blocks.STAINED_GLASS_PANE.blue()),
                Blocks.TINTED_GLASS, requireNonNull(Blocks.CONCRETE_POWDER.blue()),
                requireNonNull(Blocks.CONCRETE_SLAB.blue()), Blocks.STONE_SLAB, Blocks.STONE)) {
            test.assertFalse(AutoDustPlacement.matches(block, ALL), "Support exclu " + block);
        }
        var blueOnly = new AutoDustFilter(Set.of(SupportFamily.WOOL), Set.of(Color.BLUE));
        for (Block block : List.of(RED, requireNonNull(Blocks.CONCRETE.blue()), Blocks.GLASS_PANE)) {
            test.setBlock(SOURCE, block);
            test.assertFalse(dust(test, player, SOURCE, block, blueOnly), "Filtre refusé pour " + block);
            test.assertBlockPresent(block, SOURCE);
            test.assertBlockPresent(Blocks.AIR, TARGET);
        }
        test.succeed();
    }

    @GameTest
    public void respectsOccupantsPermissionsRangeAndGameMode(GameTestHelper test) {
        var player = prepare(test);
        test.setBlock(SOURCE, BLUE);
        try (var probe = new DustProbe(player)) {
            for (Block block : List.of(Blocks.STONE, Blocks.SNOW, Blocks.WATER, Blocks.REDSTONE_WIRE)) {
                test.setBlock(TARGET, block);
                test.assertFalse(dust(test, player, SOURCE, BLUE, ALL), "Case déjà occupée par " + block);
                test.assertBlockPresent(block, TARGET);
            }
            test.setBlock(TARGET, Blocks.AIR);
            test.assertFalse(AutoDustPlacement.tryDust(test.getLevel(), player, test.absolutePos(SOURCE),
                    BLUE, HAND, ALL, () -> false), "La session n'autorise pas la pose.");
            player.getAbilities().mayBuild = false;
            test.assertFalse(dust(test, player, SOURCE, BLUE, ALL), "Droit de construire retiré.");
            player.getAbilities().mayBuild = true;
            moveNear(player, test.absolutePos(SOURCE).east(20));
            test.assertFalse(dust(test, player, SOURCE, BLUE, ALL), "Support hors de portée.");
            test.assertTrue(probe.calls == 0, "Aucun usage de poudre après un refus préalable.");
        }
        var survival = (ServerPlayer) test.makeMockServerPlayer(GameType.SURVIVAL);
        moveNear(survival, test.absolutePos(SOURCE));
        test.assertFalse(dust(test, survival, SOURCE, BLUE, ALL), "La survie est hors du périmètre.");
        test.assertBlockPresent(BLUE, SOURCE);
        test.assertBlockPresent(Blocks.AIR, TARGET);
        test.succeed();
    }

    @GameTest
    public void rechecksWorldAndPermissionsAfterFabricCallbacks(GameTestHelper test) {
        var player = prepare(test);
        test.setBlock(SOURCE, BLUE);
        try (var probe = new DustProbe(player)) {
            probe.intercept = _ -> InteractionResult.FAIL;
            test.assertFalse(dust(test, player, SOURCE, BLUE, ALL), "Fabric refuse la poudre seule.");
            test.assertBlockPresent(BLUE, SOURCE);
            test.assertBlockPresent(Blocks.AIR, TARGET);
            probe.intercept = _ -> {
                test.setBlock(TARGET, Blocks.SNOW);
                test.assertTrue(test.getBlockState(TARGET).canBeReplaced(), "La neige est remplaçable.");
                return null;
            };
            test.assertFalse(dust(test, player, SOURCE, BLUE, ALL), "La nouvelle neige doit être préservée.");
            test.assertBlockPresent(Blocks.SNOW, TARGET);
            test.assertBlockPresent(Blocks.AIR, TARGET.above());
            test.setBlock(TARGET, Blocks.AIR);
            probe.intercept = _ -> {
                test.setBlock(SOURCE, RED);
                return null;
            };
            test.assertFalse(dust(test, player, SOURCE, BLUE, ALL), "Même admissible, le support a changé.");
            test.assertBlockPresent(RED, SOURCE);
            test.assertBlockPresent(Blocks.AIR, TARGET);
            test.setBlock(SOURCE, BLUE);
            probe.intercept = _ -> {
                player.getAbilities().mayBuild = false;
                return null;
            };
            test.assertFalse(dust(test, player, SOURCE, BLUE, ALL), "Droit retiré pendant l'usage de la poudre.");
            test.assertBlockPresent(Blocks.AIR, TARGET);
            test.assertTrue(probe.calls == 4, "Chaque scénario doit atteindre le callback une seule fois.");
            player.getAbilities().mayBuild = true;
            var active = new AtomicBoolean(true);
            probe.intercept = _ -> {
                active.set(false);
                return null;
            };
            test.assertFalse(AutoDustPlacement.tryDust(test.getLevel(), player, test.absolutePos(SOURCE),
                    BLUE, HAND, ALL, active::get), "Désactivation pendant l'usage de la poudre.");
            test.assertTrue(probe.calls == 5, "L'autorisation est réévaluée après le callback.");
            test.assertBlockPresent(Blocks.AIR, TARGET);
            probe.intercept = _ -> null;
            test.assertTrue(dust(test, player, SOURCE, BLUE, ALL), "La tentative suivante reste possible.");
        }
        test.succeed();
    }

    @GameTest
    public void doesNotRestoreWireRemovedDuringReentrantPlacement(GameTestHelper test) {
        var player = prepare(test);
        test.setBlock(SOURCE, BLUE);
        try (var probe = new DustProbe(player)) {
            probe.intercept = context -> {
                test.assertTrue(probe.calls == 1, "Un rappel imbriqué ne doit pas relancer l'usage de poudre.");
                test.assertFalse(dust(test, player, SOURCE, BLUE, ALL), "Pas de deuxième demande imbriquée.");
                // Simuler un autre mod qui utilise la pile reçue avant de rendre la main à Minecraft.
                var dustItem = (BlockItem) context.getItemInHand().getItem();
                test.assertTrue(dustItem.place(new BlockPlaceContext(context)) instanceof InteractionResult.Success,
                        "La première pose de cette pile est acceptée.");
                test.assertBlockPresent(Blocks.REDSTONE_WIRE, TARGET);
                test.setBlock(TARGET, Blocks.AIR);
                test.assertBlockPresent(Blocks.AIR, TARGET);
                test.assertFalse(context.getItemInHand().isEmpty(), "La pile créative permettrait un second usage.");
                return null;
            };
            test.assertFalse(dust(test, player, SOURCE, BLUE, ALL), "Une demande consommée ne repose pas le fil.");
            test.assertTrue(probe.calls == 1, "Un seul passage par le callback Fabric.");
            test.assertBlockPresent(BLUE, SOURCE);
            test.assertBlockPresent(Blocks.AIR, TARGET);
            test.assertFalse(AutoDustPlacement.inProgress(), "La garde est libérée à la fin de la tentative.");
        }
        test.succeed();
    }

    @GameTest
    public void rejectsWorldCeilingAndDoesNotLoadRemoteChunks(GameTestHelper test) {
        var player = prepare(test);
        var level = test.getLevel();
        var ceiling = test.absolutePos(SOURCE).atY(level.getMaxY());
        test.assertTrue(level.getBlockState(ceiling).isAir(), "La case de test en altitude doit être libre.");
        try (var probe = new DustProbe(player)) {
            moveNear(player, ceiling);
            try {
                level.setBlockAndUpdate(ceiling, BLUE.defaultBlockState());
                test.assertTrue(level.getBlockState(ceiling).is(BLUE), "Support au dernier niveau constructible.");
                test.assertFalse(AutoDustPlacement.tryDust(level, player, ceiling, BLUE, HAND, ALL, () -> true),
                        "La case supérieure est hors du monde.");
                test.assertTrue(level.getBlockState(ceiling).is(BLUE), "Le support reste en place.");
            } finally {
                level.setBlockAndUpdate(ceiling, Blocks.AIR.defaultBlockState());
            }
            var remote = test.absolutePos(SOURCE).east(1_000_000);
            moveNear(player, remote);
            int x = remote.getX() >> 4;
            int z = remote.getZ() >> 4;
            var chunks = level.getChunkSource();
            test.assertTrue(chunks.getChunkNow(x, z) == null, "Zone témoin non chargée.");
            test.assertFalse(AutoDustPlacement.tryDust(level, player, remote, BLUE, HAND, ALL, () -> true),
                    "Une zone indisponible impose le refus.");
            test.assertTrue(chunks.getChunkNow(x, z) == null, "La tentative ne doit pas charger la zone.");
            test.assertTrue(probe.calls == 0, "Aucun usage de poudre dans une zone interdite.");
        }
        test.succeed();
    }

    private static void checkSupport(GameTestHelper test, ServerPlayer player, Block block, AutoDustFilter filter) {
        test.setBlock(SOURCE, block);
        test.assertTrue(dust(test, player, SOURCE, block, filter), "Support admissible " + block);
        test.assertBlockPresent(Blocks.REDSTONE_WIRE, TARGET);
        test.setBlock(TARGET, Blocks.AIR);
    }

    private static ServerPlayer prepare(GameTestHelper test) {
        var player = (ServerPlayer) test.makeMockServerPlayer(GameType.CREATIVE);
        moveNear(player, test.absolutePos(SOURCE));
        return player;
    }

    private static void moveNear(ServerPlayer player, BlockPos source) {
        player.setPos(source.getX() + 0.5, source.getY(), source.getZ() - 0.5);
    }

    private static InteractionResult placeSupport(GameTestHelper test, ServerPlayer player, BlockPos pos) {
        test.setBlock(pos.below(), Blocks.STONE);
        var base = test.absolutePos(pos.below());
        moveNear(player, base.above());
        var hit = new BlockHitResult(Vec3.atCenterOf(base).add(0, 0.5, 0), Direction.UP, base, false);
        var stack = new ItemStack(BLUE);
        player.setItemInHand(HAND, stack);
        return player.gameMode.useItemOn(player, test.getLevel(), stack, HAND, hit);
    }

    private static boolean dust(GameTestHelper test, ServerPlayer player, BlockPos pos, Block support,
                                AutoDustFilter filter) {
        return AutoDustPlacement.tryDust(test.getLevel(), player, test.absolutePos(pos), support, HAND, filter, () -> true);
    }

    /** Limite le callback Fabric à un joueur et à la durée du scénario synchrone. */
    private static final class DustProbe implements AutoCloseable {
        private static @Nullable DustProbe active;
        private final ServerPlayer player;
        private Function<UseOnContext, @Nullable InteractionResult> intercept = _ -> null;
        private int calls;

        static {
            ItemEvents.USE_ON.register(context -> {
                var probe = active;
                if (probe != null && context.getPlayer() == probe.player
                        && context.getItemInHand().getItem() == Items.REDSTONE) {
                    probe.calls++;
                    return probe.intercept.apply(context);
                }
                return null;
            });
        }

        DustProbe(ServerPlayer player) {
            this.player = player;
            active = this;
        }

        @Override
        public void close() {
            active = null;
        }
    }
}
