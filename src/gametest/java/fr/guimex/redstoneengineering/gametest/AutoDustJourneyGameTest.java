package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.config.HudPreferences.Format;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

import static fr.guimex.redstoneengineering.gametest.AutoDustScreenGameTest.*;
import static fr.guimex.redstoneengineering.gametest.ShortcutClientGameTest.*;

/** Parcours client → serveur intégré → client. Les supports passent par l'usage normal de la main. */
public final class AutoDustJourneyGameTest implements FabricClientGameTest {
    private static final String PANEL = "screen.redstoneengineering.autodust.";
    private static final String HOLD = "key.redstoneengineering.autodust_hold";
    private static final int F9 = InputConstants.KEY_F9;
    private static final int Y = InputConstants.KEY_Y;
    private static final Block BLUE = Blocks.WOOL.blue();

    @Override
    public void runTest(@NonNull ClientGameTestContext context) {
        try (var world = context.worldBuilder().adjustSettings(
                settings -> settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server = world.getServer();
            prepare(context, server);
            setDisplay(context, 1920, 1080, 3, "fr_fr");
            place(context, server, -2, 1, BLUE, false);
            open(context);
            click(context, PANEL + "reset");
            click(context, "color.minecraft.red");
            click(context, PANEL + "switch_off");
            moveGuiCursor(context, 14, 14);
            context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
            context.waitTicks(2);
            context.takeScreenshot("mission-14-filtre");
            click(context, PANEL + "done");
            assertClosed(context);
            assertHud(context, Format.COMPACT);

            for (int x = -3; x <= 4; x++) {
                place(context, server, x, 0, BLUE, true);
            }
            server.runCommand("setblock -4 92 0 minecraft:redstone_block");
            server.runOnServer(game -> {
                for (int x = -3; x <= 4; x++) {
                    var state = game.overworld().getBlockState(new BlockPos(x, 92, 0));
                    check(state.is(Blocks.REDSTONE_WIRE) && state.getValue(RedstoneWireBlock.POWER) == 12 - x,
                            "Niveau électrique incohérent à x=" + x);
                }
            });
            // Prendre du recul pour cadrer les deux extrémités, puis reprendre la construction.
            server.runCommand("tp @a 0.5 94 6.5 180 22");
            context.waitTicks(6);
            context.getInput().lookAt(180, 22);
            context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
            context.waitTicks(6);
            context.takeScreenshot("mission-14-ligne");
            server.runCommand("tp @a 1 91 3.5 180 12");
            context.waitTicks(5);
            LogUtils.getLogger().info("AD-02 : huit supports posés au client, huit fils alimentés de 15 à 8 au serveur");

            place(context, server, -1, 1, Blocks.CONCRETE.red(), false);
            place(context, server, 0, 1, Blocks.GLASS, true);
            context.getInput().pressKey(F9);
            assertHud(context, null);
            place(context, server, 1, 1, BLUE, false);
            var reserved = new BlockPos(1, 91, 1);
            useOn(context, reserved, Blocks.REPEATER);
            server.waitFor(game -> game.overworld().getBlockState(reserved.above()).is(Blocks.REPEATER), 40);
            LogUtils.getLogger().info("Répéteur posé par le client sur le support réservé après F9");
            bind(context, HOLD, InputConstants.Type.KEYBOARD.getOrCreate(Y));
            context.getInput().holdKey(Y);
            assertHud(context, Format.MINIMAL);
            place(context, server, 2, 1, Blocks.CONCRETE.blue(), true);
            context.getInput().releaseKey(Y);
            place(context, server, 3, 1, BLUE, false);
            bind(context, HOLD, InputConstants.UNKNOWN);

            context.getInput().pressKey(F9);
            assertHud(context, Format.COMPACT);
            server.runOnServer(game -> game.getPlayerList().getPlayers().getFirst().getCooldowns()
                    .addCooldown(new ItemStack(Items.REDSTONE), 40));
            place(context, server, 0, 2, BLUE, false);
            server.runCommand("gamemode survival @a");
            context.waitFor(client -> client.gameMode != null && requireNonNull(client.gameMode).getPlayerMode() == GameType.SURVIVAL);
            assertHud(context, null);
            server.runCommand("gamemode creative @a");
            context.waitFor(client -> client.gameMode != null && requireNonNull(client.gameMode).getPlayerMode() == GameType.CREATIVE);
            context.waitTicks(41);
            place(context, server, 1, 2, BLUE, false);
            context.getInput().pressKey(F9);
            assertHud(context, Format.COMPACT);
        }
        try (var world = context.worldBuilder().adjustSettings(
                settings -> settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server = world.getServer();
            prepare(context, server);
            assertHud(context, null);
            place(context, server, 0, 0, BLUE, false);
            context.getInput().pressKey(F9);
            assertHud(context, Format.COMPACT);
            place(context, server, 1, 0, Blocks.WOOL.red(), false);
            place(context, server, 2, 0, BLUE, true);
            open(context);
            click(context, PANEL + "reset");
            click(context, PANEL + "done");
            assertClosed(context);
            place(context, server, 3, 0, BLUE, false);
            exerciseQuickInputs(context, server);
            exerciseEmptyFilter(context, server);
            exerciseMouse(context, server);
            exerciseWoolOnly(context, server);
            exerciseDimension(context, server);
            LogUtils.getLogger().info("AD-07 : nouveau monde à l’arrêt, filtre restauré et coupure F8 vérifiée");
        }
    }

    private static void exerciseQuickInputs(ClientGameTestContext context, TestServerContext server) {
        bind(context, HOLD, InputConstants.Type.KEYBOARD.getOrCreate(Y));
        context.runOnClient(client -> {
            // Les deux bascules et le maintien se terminent avant le premier accusé serveur.
            for (int key : new int[]{F9, F9, Y}) {
                var event = new KeyEvent(key, 0, 0);
                client.keyboardHandler.keyPress(client.getWindow().handle(), InputConstants.PRESS, event);
                client.keyboardHandler.keyPress(client.getWindow().handle(), InputConstants.RELEASE, event);
            }
        });
        context.waitTicks(4);
        assertHud(context, null);
        place(context, server, -1, 0, BLUE, false);
        bind(context, HOLD, InputConstants.UNKNOWN);
    }

    private static void exerciseEmptyFilter(ClientGameTestContext context, TestServerContext server) {
        open(context);
        click(context, PANEL + "none");
        click(context, PANEL + "family.clear_glass");
        context.waitTick();
        click(context, PANEL + "done");
        assertClosed(context);
        context.getInput().pressKey(F9);
        context.waitTicks(3);
        assertHud(context, null);
        place(context, server, -2, 0, Blocks.GLASS, false);
        check(Boolean.TRUE.equals(context.computeOnClient(_ -> field(hud(), "hint") != null)),
                "Indication de filtre vide attendue");
        open(context);
        check(Boolean.TRUE.equals(context.computeOnClient(_ -> field(hud(), "hint") == null)),
                "L’aide de filtre vide doit disparaître à la réouverture de F8");
        click(context, PANEL + "reset");
        click(context, PANEL + "done");
        assertClosed(context);
    }

    private static void exerciseMouse(ClientGameTestContext context, TestServerContext server) {
        // Viser le sol et cliquer réellement avec la main secondaire, sans fournir de cible au jeu.
        server.runCommand("item replace entity @a weapon.mainhand with air");
        server.runCommand("item replace entity @a weapon.offhand with blue_wool");
        context.waitFor(client -> {
            var player = client.player;
            return player != null && player.getMainHandItem().isEmpty() && player.getOffhandItem().is(BLUE.asItem());
        });
        context.getInput().lookAt(180, 39);
        context.waitTicks(3);
        var floor = Objects.requireNonNull(context.computeOnClient(client ->
                client.hitResult instanceof BlockHitResult hit && hit.getDirection() == Direction.UP
                        ? hit.getBlockPos() : null), "Le viseur doit toucher le sol");
        context.getInput().pressKey(F9);
        assertHud(context, Format.COMPACT);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        server.waitFor(game -> game.overworld().getBlockState(floor.above()).is(BLUE), 40);
        server.runOnServer(game -> check(game.overworld().getBlockState(floor.above(2)).is(Blocks.REDSTONE_WIRE),
                "Clic droit avec la main secondaire sans fil"));
        context.getInput().pressKey(F9);
        assertHud(context, null);
        LogUtils.getLogger().info("Clic droit réel simulé, main secondaire, support et poudre au serveur en {}", floor);
    }

    private static void exerciseWoolOnly(ClientGameTestContext context, TestServerContext server) {
        open(context);
        click(context, PANEL + "family.concrete");
        click(context, PANEL + "family.clear_glass");
        click(context, PANEL + "family.stained_glass");
        click(context, PANEL + "none");
        click(context, "color.minecraft.blue");
        context.waitTicks(2);
        click(context, PANEL + "switch_off");
        moveGuiCursor(context, 14, 14);
        context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
        context.waitTicks(3);
        context.takeScreenshot("mission-14-laine-bleue");
        click(context, PANEL + "done");
        assertClosed(context);
        assertHud(context, Format.COMPACT);
        place(context, server, -2, 1, Blocks.CONCRETE.blue(), false);
        place(context, server, -1, 1, Blocks.WOOL.red(), false);
        place(context, server, 0, 1, BLUE, true);

        context.getInput().pressKey(InputConstants.KEY_E);
        context.waitForScreen(CreativeModeInventoryScreen.class);
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        assertClosed(context);
        assertHud(context, null);
        context.waitTicks(2);
        check(Boolean.TRUE.equals(context.computeOnClient(_ -> field(hud(), "hint") != null)),
                "Rappel de reprise après l’inventaire");
        context.takeScreenshot("mission-14-reprise");
        place(context, server, 2, 1, BLUE, false);
        context.getInput().pressKey(F9);
        assertHud(context, Format.COMPACT);
        context.getInput().pressKey(InputConstants.KEY_F1);
        context.waitFor(client -> client.gui.hud.isHidden());
        place(context, server, 3, 1, BLUE, true);
        context.getInput().pressKey(InputConstants.KEY_F1);
        assertHud(context, Format.COMPACT);
        LogUtils.getLogger().info("Filtre laine bleue seul, arrêt par inventaire, reprise F9 et pose sous F1 vérifiés");
    }

    private static void exerciseDimension(ClientGameTestContext context, TestServerContext server) {
        server.runCommand("execute in minecraft:the_nether run tp @a 0 170 0");
        context.waitFor(client -> client.level != null && requireNonNull(client.level).dimension() == Level.NETHER
                && client.gui.screen() == null);
        assertHud(context, null);
        server.runCommand("execute in minecraft:overworld run tp @a 1 91 3.5 180 12");
        context.waitFor(client -> client.level != null && requireNonNull(client.level).dimension() == Level.OVERWORLD
                && client.gui.screen() == null && client.mouseHandler.isMouseGrabbed());
        context.waitFor(client -> client.level != null && requireNonNull(client.level).getBlockState(new BlockPos(0, 90, 2))
                .is(Blocks.SMOOTH_STONE));
        place(context, server, 0, 2, BLUE, false);
        context.getInput().pressKey(F9);
        assertHud(context, Format.COMPACT);
        place(context, server, 1, 2, BLUE, true);
        open(context);
        click(context, PANEL + "reset");
        click(context, PANEL + "done");
        assertClosed(context);
        LogUtils.getLogger().info("Changement de dimension aller-retour, arrêt et réactivation manuelle vérifiés");
    }

    private static void prepare(ClientGameTestContext context, TestServerContext server) {
        server.runCommand("tp @a 1 91 3.5 180 12");
        context.waitFor(client -> client.level != null && requireNonNull(client.level).getChunkSource().hasChunk(0, 0));
        server.runCommand("fill -6 90 -3 7 90 6 minecraft:smooth_stone");
        server.runCommand("fill 0 93 6 1 93 6 minecraft:smooth_stone");
        server.runCommand("tp @a 1 91 3.5 180 12");
        context.waitFor(client -> {
            var player = client.player;
            return player != null && player.onGround() && Math.abs(player.getY() - 91) < 0.01;
        });
    }

    private static void place(ClientGameTestContext context, TestServerContext server, int x, int z,
                              Block block, boolean expected) {
        BlockPos floor = new BlockPos(x, 90, z);
        useOn(context, floor, block);
        server.waitFor(game -> game.overworld().getBlockState(floor.above()).is(block), 40);
        server.runOnServer(game -> {
            var actual = game.overworld().getBlockState(floor.above(2));
            check(expected ? actual.is(Blocks.REDSTONE_WIRE) : actual.isAir(),
                    "Poudre attendue=" + expected + " sur " + block + " en " + floor + ", constat " + actual);
            var hand = game.getPlayerList().getPlayers().getFirst().getMainHandItem();
            check(hand.is(block.asItem()) && hand.getCount() == 1, "La main créative a changé");
        });
        context.waitFor(client -> {
            var level = client.level;
            return level != null && level.getBlockState(floor.above()).is(block)
                    && level.getBlockState(floor.above(2)).is(Blocks.REDSTONE_WIRE) == expected;
        }, 40);
    }

    private static void useOn(ClientGameTestContext context, @NonNull BlockPos floor, Block block) {
        var hit = new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false);
        context.runOnClient(client -> {
            var player = Objects.requireNonNull(client.player);
            var controller = Objects.requireNonNull(client.gameMode);
            var stack = new ItemStack(Objects.requireNonNull(block));
            player.getInventory().setSelectedItem(stack);
            controller.handleCreativeModeItemAdd(stack, 36 + player.getInventory().getSelectedSlot());
            check(controller.useItemOn(player, InteractionHand.MAIN_HAND, hit) instanceof InteractionResult.Success,
                    "Le client doit pouvoir poser " + block + " sur " + floor);
        });
    }

    private static void check(boolean passed, String message) {
        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
