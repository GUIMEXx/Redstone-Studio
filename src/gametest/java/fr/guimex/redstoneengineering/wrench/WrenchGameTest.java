package fr.guimex.redstoneengineering.wrench;

import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.wrench.WrenchServer.Action;
import net.fabricmc.fabric.api.event.player.ItemEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

public final class WrenchGameTest {
    private static final @NonNull BlockPos BASE = new BlockPos(2, 2, 2);

    /** Exécuté par le parcours client dans son monde créatif jetable, avec une vraie connexion locale. */
    public static void intercept(MinecraftServer server) {
        var player = server.getPlayerList().getPlayers().getFirst();
        var level = player.level();
        var source = new BlockPos(0, 90, 0);
        var target = source.above();
        var initial = level.getBlockState(source);
        var hand = player.getMainHandItem();
        if (!initial.is(Blocks.SMOOTH_STONE) || !level.getBlockState(target).isAir() || !hand.is(WrenchItem.ITEM))
            throw new AssertionError("Plateforme ou main indisponible avant le test de la Multiclé.");
        if (!(player.pick(player.blockInteractionRange(), 1, false) instanceof BlockHitResult hit)
                || !hit.getBlockPos().equals(source) || hit.getDirection() != Direction.UP)
            throw new AssertionError("Visée serveur non synchronisée sur " + source);
        Probe.player = player;
        try {
            for (int step = 1; step <= 5; step++) {
                var action = new Action(player.getUUID(), level.dimension(), hit, Items.REDSTONE, null, 1, false, Permissions.revision());
                Probe.step = step;
                Probe.calls = 0;
                if (WrenchServer.place(server, action) || Probe.calls != 1 || player.getMainHandItem() != hand
                        || (step == 2 ? !level.getBlockState(target).is(Blocks.BARRIER) : !level.getBlockState(target).isAir()))
                    throw new AssertionError("Pose interdite ou absence du callback Fabric, essai " + step + ", appels " + Probe.calls);
                level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(source, initial);
            }
            com.mojang.logging.LogUtils.getLogger().info("Multiclé · cinq refus Fabric vérifiés, outil inchangé");
        } finally {
            Probe.player = null;
            level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(source, initial);
        }
    }

    private static final class Probe {
        static ServerPlayer player;
        static int step, calls;
        static {
            ItemEvents.USE_ON.register(context -> {
                if (player == null || context.getPlayer() != player || !context.getItemInHand().is(Items.REDSTONE)) return null;
                calls++;
                var source = context.getClickedPos();
                switch (step) {
                    case 1 -> { return InteractionResult.FAIL; }
                    case 2 -> context.getLevel().setBlockAndUpdate(source.above(), Blocks.BARRIER.defaultBlockState());
                    case 3 -> context.getLevel().setBlockAndUpdate(source, Blocks.COBBLESTONE.defaultBlockState());
                    case 4 -> context.getItemInHand().setCount(2);
                    case 5 -> {
                        Permissions.toggle(Permissions.Right.PLACE);
                        Permissions.toggle(Permissions.Right.PLACE);
                    }
                }
                return null;
            });
        }
    }

    private static ServerPlayer prepare(GameTestHelper test) {
        var player = (ServerPlayer) test.makeMockServerPlayer(GameType.CREATIVE);
        var base = test.absolutePos(BASE);
        test.setBlock(BASE, Blocks.STONE);
        player.setPos(base.getX() + .5, base.getY() + 1, base.getZ() + 2.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WrenchItem.ITEM));
        return player;
    }

    private static Action action(ServerPlayer player, @NonNull BlockPos source, @NonNull Direction face, @NonNull Item part, Direction output) {
        var hit = new BlockHitResult(Vec3.atCenterOf(source).relative(face, .5), face, source, false);
        return new Action(player.getUUID(), player.level().dimension(), hit, part, output, 3, true, Permissions.revision());
    }

    @GameTest
    public void previewsWithoutInventoryChangesAndRefusesDedicatedServer(GameTestHelper test) {
        var player = prepare(test);
        var base = test.absolutePos(BASE);
        var server = test.getLevel().getServer();
        var wrench = player.getMainHandItem();
        var relay = action(player, base, Direction.UP, Items.REPEATER, Direction.EAST);
        var state = WrenchServer.preview(player, relay);
        test.assertTrue(state != null && state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.FACING) == Direction.WEST
                && state.getValue(RepeaterBlock.DELAY) == 3, "Sortie est, délai de trois pas.");
        var comparator = WrenchServer.preview(player, action(player, base, Direction.UP, Items.COMPARATOR, Direction.SOUTH));
        test.assertTrue(comparator != null && comparator.getValue(ComparatorBlock.MODE) == ComparatorMode.SUBTRACT
                && comparator.getValue(ComparatorBlock.FACING) == Direction.NORTH, "Comparateur orienté en soustraction.");
        var torch = WrenchServer.preview(player, action(player, base, Direction.EAST, Items.REDSTONE_TORCH, null));
        test.assertTrue(torch != null && torch.is(Blocks.REDSTONE_WALL_TORCH)
                && torch.getValue(WallTorchBlock.FACING) == Direction.EAST, "Torche murale attendue.");
        test.assertFalse(WrenchServer.place(server, relay), "Interdiction hors solo privé.");
        test.assertBlockPresent(Blocks.AIR, BASE.above());
        test.setBlock(BASE.above(), Blocks.REPEATER);
        var adjust = action(player, base.above(), Direction.UP, Items.REPEATER, Direction.SOUTH);
        test.assertFalse(WrenchServer.adjust(server, adjust), "Pas d’édition sur le serveur de test.");
        test.assertBlockProperty(BASE.above(), RepeaterBlock.DELAY, 1);
        test.assertTrue(player.getMainHandItem() == wrench && wrench.is(WrenchItem.ITEM) && wrench.getCount() == 1,
                "La Multiclé est inchangée.");
        test.succeed();
    }

    @GameTest
    public void rejectsUnsupportedOccupiedAndUnsafeTargets(GameTestHelper test) {
        var player = prepare(test);
        var base = test.absolutePos(BASE);
        test.assertTrue(WrenchServer.preview(player, action(player, base, Direction.UP, Items.TNT, null)) == null,
                "Refus des pièces hors catalogue.");
        test.assertTrue(WrenchServer.preview(player, action(player, base, Direction.UP, Items.REPEATER, Direction.UP)) == null,
                "Pas de sortie verticale sur une diode.");
        test.setBlock(BASE.above(), Blocks.SHORT_GRASS);
        test.assertTrue(WrenchServer.preview(player, action(player, base, Direction.UP, Items.REDSTONE, null)) == null,
                "Ne pas écraser un occupant remplaçable.");
        test.setBlock(BASE.above(), Blocks.REPEATER);
        test.assertTrue(WrenchServer.adjustment(player, action(player, base.above(), Direction.UP, Items.COMPARATOR, null)) == null,
                "Le réglage ne convertit pas une diode en une autre.");
        test.setBlock(BASE.above(), Objects.requireNonNull(Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.EXTENDED, true)));
        test.assertTrue(WrenchServer.adjustment(player, action(player, base.above(), Direction.UP, Items.PISTON, Direction.SOUTH)) == null,
                "Pas de rotation d’un piston étendu.");
        test.succeed();
    }
}
