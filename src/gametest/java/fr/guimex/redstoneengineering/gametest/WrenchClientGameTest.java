package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.builder.BuilderTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.wrench.WrenchGameTest;
import fr.guimex.redstoneengineering.wrench.WrenchItem;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;

import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

/** Gestes sur la fenêtre Minecraft, puis lecture indépendante du monde et de l'inventaire serveur. */
public final class WrenchClientGameTest implements FabricClientGameTest {
    private static final @NonNull BlockPos A = new BlockPos(0, 91, 0), B = A.east();
    private static final @NonNull BlockPos COPY = A.east(3), BUS = A.north(6);
    private static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT;
    private static final int RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
    private static final int PICK = InputConstants.MOUSE_BUTTON_MIDDLE;

    @Override public void runTest(@NonNull ClientGameTestContext context) {
        try (var world = context.worldBuilder().adjustSettings(
                s -> s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server = world.getServer();
            world.getConnection().waitForChunksRender();
            server.runCommand("fill -6 90 -10 8 90 6 minecraft:smooth_stone");
            server.runCommand("fill -6 91 -10 8 95 6 minecraft:air");
            server.runCommand("setblock -3 91 0 minecraft:stone");
            server.runCommand("tp @a 0.5 91 3.5 180 28");
            context.waitFor(c -> {
                var player = c.player;
                return player != null && player.onGround() && player.getY() == 91
                        && c.gui.screen() == null && c.gui.overlay() == null && c.isWindowActive();
            });
            AutoDustScreenGameTest.setDisplay(context, 1920, 1080, 3, "fr_fr");
            creativeTab(context);
            context.getInput().pressKey(InputConstants.KEY_F7);
            context.waitForScreen(Panel.class);
            click(context, "Réglages");
            if (!Permissions.allowed(Permissions.Right.BULK)) click(context, "Édition de zone");
            require(Permissions.allowed(Permissions.Right.BULK), "Édition de zone activée");
            close(context);
            context.runOnClient(c -> {
                var inv = Objects.requireNonNull(c.player).getInventory();
                var mode = Objects.requireNonNull(c.gameMode);
                for (int slot = 0; slot < 2; slot++) {
                    var item = new ItemStack(slot == 0 ? WrenchItem.ITEM : Blocks.WOOL.blue().asItem());
                    inv.setItem(slot, item);
                    mode.handleCreativeModeItemAdd(item, 36 + slot);
                }
            });
            context.getInput().pressKey(InputConstants.KEY_1);
            server.waitFor(game -> {
                var p = game.getPlayerList().getPlayers().getFirst();
                return p.getMainHandItem().is(WrenchItem.ITEM)
                        && p.getInventory().getItem(1).is(Blocks.WOOL.blue().asItem());
            }, 40);
            var baseline = Objects.requireNonNull(context.computeOnClient(c -> contents(
                    Objects.requireNonNull(c.player).getInventory())));
            inventory(context, server, baseline, "départ");
            construction(context, server);
            inventory(context, server, baseline, "construction");
            selection(context, server);
            inventory(context, server, baseline, "sélection");
            tune(context, server);
            inventory(context, server, baseline, "réglage et pipette");
            copy(context, server);
            inventory(context, server, baseline, "copie");
            route(context, server);
            inventory(context, server, baseline, "routage");
            catalogue(context, server, baseline);
            vanilla(context, server);
            LogUtils.getLogger().info("Multiclé : 5 modes, molette, Maj, K, 3 boutons, inventaires client/serveur, "
                    + "confirmations et retour vanilla vérifiés");
        } finally {
            Permissions.reset();
        }
    }

    private static void creativeTab(ClientGameTestContext context) {
        context.getInput().pressKey(InputConstants.KEY_E);
        context.waitForScreen(CreativeModeInventoryScreen.class);
        context.waitTicks(4);
        var target = Objects.requireNonNull(context.computeOnClient(c -> {
            var tab = BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(CreativeModeTabs.REDSTONE_BLOCKS);
            require(tab.getDisplayItems().stream().filter(stack -> stack.is(WrenchItem.ITEM)).count() == 1,
                    "Une seule Multiclé dans les objets de redstone");
            var screen = Objects.requireNonNull(c.gui.screen());
            // Panneau créatif vanilla de 195 × 136 unités et onglets hauts de 27 unités de large.
            int left = (screen.width - 195) / 2, top = (screen.height - 136) / 2;
            return new int[]{left + 27 * tab.column() + 13, top - 15, left + 17, top + 26};
        }));
        AutoDustScreenGameTest.moveGuiCursor(context, target[0], target[1]);
        press(context, LEFT);
        context.waitFor(c -> {
            var player = c.player;
            return player != null && player.containerMenu.getSlot(0).getItem().is(WrenchItem.ITEM);
        }, 40);
        AutoDustScreenGameTest.moveGuiCursor(context, target[2], target[3]);
        capture(context, "inventaire-redstone");
        close(context);
        LogUtils.getLogger().info("Multiclé présente une seule fois et visible en tête de l'onglet créatif redstone");
    }

    private static List<ItemStack> contents(Inventory inventory) {
        return IntStream.range(0, inventory.getContainerSize()).<ItemStack>mapToObj(i -> inventory.getItem(i).copy()).toList();
    }

    private static void inventory(ClientGameTestContext context, TestServerContext server,
                                  List<ItemStack> baseline, String stage) {
        context.runOnClient(c -> verify(Objects.requireNonNull(c.player).getInventory(), baseline, "client " + stage));
        server.runOnServer(game -> verify(game.getPlayerList().getPlayers().getFirst().getInventory(),
                baseline, "serveur " + stage));
    }

    private static void verify(Inventory inventory, List<ItemStack> baseline, String stage) {
        require(inventory.getSelectedSlot() == 0 && inventory.getSelectedItem().is(WrenchItem.ITEM)
                        && baseline.size() == inventory.getContainerSize()
                        && IntStream.range(0, baseline.size()).allMatch(i ->
                            ItemStack.matches(Objects.requireNonNull(baseline.get(i)), inventory.getItem(i))),
                "Inventaire et case active inchangés · " + stage);
    }

    private static void close(ClientGameTestContext context) {
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(context);
        context.waitTicks(4);
    }

    private static void capture(ClientGameTestContext context, String label) {
        context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
        context.waitTicks(3);
        context.takeScreenshot("multicle-" + label);
    }

    // Le téléport ne transmet aucune position à l'outil. Le clic part de la visée calculée par Minecraft.
    static void aim(ClientGameTestContext context, TestServerContext server, BlockPos target, int pitch) {
        double x = target.getX() + .5, z = target.getZ() + 3.5;
        server.runCommand("tp @a " + x + " 91 " + z + " 180 " + pitch);
        context.waitFor(c -> {
            var player = c.player;
            return player != null && Math.abs(player.getX() - x) < .01
                    && Math.abs(player.getZ() - z) < .01 && player.onGround() && c.mouseHandler.isMouseGrabbed();
        });
        context.getInput().lookAt(180, pitch);
        context.waitFor(c -> c.hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK
                && h.getBlockPos().equals(target), 40);
        context.waitTicks(4);
    }

    private static void wheel(ClientGameTestContext context, int delta) {
        context.getInput().scroll(delta);
        context.waitTicks(3);
    }

    private static void nextMode(ClientGameTestContext context) {
        context.getInput().holdKey(InputConstants.KEY_LSHIFT);
        try {
            context.waitFor(c -> c.hasShiftDown(), 20);
            wheel(context, -1);
        } finally {
            context.getInput().releaseKey(InputConstants.KEY_LSHIFT);
        }
        context.waitFor(c -> !c.hasShiftDown(), 20);
        context.waitTicks(4);
    }

    private static void press(ClientGameTestContext context, int button) {
        context.getInput().pressMouse(button);
        context.waitTicks(6);
    }

    private static void panel(ClientGameTestContext context, String label) {
        context.waitForScreen(Panel.class);
        context.waitFor(c -> c.gui.screen() instanceof Panel p && p.children().stream().anyMatch(
                child -> child instanceof Button b && b.getMessage().getString().contains(label)), 50);
        context.waitTicks(4);
    }

    private static void configure(ClientGameTestContext context, String label) {
        context.getInput().pressKey(InputConstants.KEY_K);
        panel(context, label);
    }

    private static void construction(ClientGameTestContext context, TestServerContext server) {
        aim(context, server, A.below(), 28);
        server.runOnServer(WrenchGameTest::intercept);
        context.waitTicks(4);
        context.waitFor(c -> {
            var level = c.level;
            return level != null && level.getBlockState(A).isAir()
                    && level.getBlockState(A.below()).is(Blocks.SMOOTH_STONE);
        }, 40);
        capture(context, "construction");
        long start = System.nanoTime();
        context.waitFor(_ -> System.nanoTime() - start > 2_700_000_000L, 500);
        capture(context, "au-repos");
        press(context, RIGHT);
        server.waitFor(game -> game.overworld().getBlockState(A).is(Blocks.REDSTONE_WIRE), 40);
        var wall = A.west(3);
        aim(context, server, wall, 24);
        wheel(context, -1);
        press(context, RIGHT);
        server.waitFor(game -> game.overworld().getBlockState(wall.south()).is(Blocks.REDSTONE_WALL_TORCH), 40);
        capture(context, "torche-murale");
        aim(context, server, B.below(), 28);
        wheel(context, -1);
        capture(context, "apercu-repeteur");
        press(context, RIGHT);
        server.waitFor(game -> {
            var state = game.overworld().getBlockState(B);
            return state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.FACING) == Direction.SOUTH
                    && state.getValue(RepeaterBlock.DELAY) == 1;
        }, 40);
        configure(context, "Délai");
        capture(context, "k-diodes");
        close(context);
        LogUtils.getLogger().info("Multiclé Construction : poudre, torche murale, répéteur orienté, K vers Diodes");
    }

    private static void selection(ClientGameTestContext context, TestServerContext server) {
        nextMode(context);
        capture(context, "maj-molette");
        wheel(context, -1);
        configure(context, "Bloc visé");
        close(context);
        wheel(context, 1);
        aim(context, server, A, 28);
        press(context, LEFT);
        context.waitFor(_ -> BuilderTools.status().startsWith("A"), 30);
        server.runOnServer(game -> require(game.overworld().getBlockState(A).is(Blocks.REDSTONE_WIRE),
                "Clic gauche sans destruction du fil"));
        aim(context, server, B, 28);
        press(context, RIGHT);
        context.waitFor(_ -> BuilderTools.status().startsWith("A → B"), 30);
        server.runOnServer(game -> require(game.overworld().getBlockState(B).getValue(RepeaterBlock.DELAY) == 1,
                "Clic droit sans réglage vanilla du répéteur"));
        capture(context, "selection");
        LogUtils.getLogger().info("Multiclé Sélection : A sur le fil intact, B sur le répéteur intact");
    }

    private static void tune(ClientGameTestContext context, TestServerContext server) {
        nextMode(context);
        // Préparer 2 RT localement. Le prélèvement doit relire 1 RT dans le monde.
        // Si le clic milieu était ignoré, le cran suivant demanderait 3 RT.
        wheel(context, -1);
        press(context, PICK);
        configure(context, "Délai · 1 RT");
        close(context);
        wheel(context, -1);
        capture(context, "reglage");
        press(context, RIGHT);
        server.waitFor(game -> {
            var state = game.overworld().getBlockState(B);
            return state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.DELAY) == 2
                    && state.getValue(RepeaterBlock.FACING) == Direction.SOUTH;
        }, 40);
        LogUtils.getLogger().info("Multiclé Réglage : prélèvement et passage à 2 RT sans rotation");
    }

    private static void copy(ClientGameTestContext context, TestServerContext server) {
        nextMode(context);
        wheel(context, -1);
        configure(context, "Emplacement 2 / 12");
        click(context, "Enregistrer A → B");
        panel(context, "Prévisualiser la copie");
        close(context);
        aim(context, server, COPY.below(), 28);
        capture(context, "copie");
        press(context, RIGHT);
        panel(context, "Confirmer");
        server.runOnServer(game -> require(game.overworld().getBlockState(COPY).isAir()
                && game.overworld().getBlockState(COPY.east()).isAir(), "Aucune copie avant confirmation"));
        capture(context, "copie-confirmation");
        click(context, "Confirmer");
        server.waitFor(game -> {
            var state = game.overworld().getBlockState(COPY.east());
            return game.overworld().getBlockState(COPY).is(Blocks.REDSTONE_WIRE) && state.is(Blocks.REPEATER)
                    && state.getValue(RepeaterBlock.DELAY) == 2 && state.getValue(RepeaterBlock.FACING) == Direction.SOUTH;
        }, 40);
        close(context);
        LogUtils.getLogger().info("Multiclé Copie : case 2, aucune écriture avant accord, délai et sens préservés");
    }

    private static void route(ClientGameTestContext context, TestServerContext server) {
        nextMode(context);
        wheel(context, -1);
        aim(context, server, BUS.below(), 28);
        press(context, LEFT);
        aim(context, server, BUS.east(3).below(), 28);
        capture(context, "routage");
        press(context, RIGHT);
        panel(context, "Confirmer");
        server.runOnServer(game -> {
            for (int i = 0; i < 4; i++) {
                require(game.overworld().getBlockState(BUS.east(i)).isAir()
                        && game.overworld().getBlockState(BUS.east(i).south(2)).isAir(),
                        "Aucun fil de bus avant confirmation");
            }
        });
        capture(context, "routage-confirmation");
        click(context, "Confirmer");
        server.waitFor(game -> {
            for (int i = 0; i < 4; i++) {
                var cell = BUS.east(i);
                if (!game.overworld().getBlockState(cell).is(Blocks.REDSTONE_WIRE)
                        || !game.overworld().getBlockState(cell.south()).isAir()
                        || !game.overworld().getBlockState(cell.south(2)).is(Blocks.REDSTONE_WIRE)) return false;
            }
            return true;
        }, 40);
        close(context);
        context.getInput().lookAt(149, 36);
        capture(context, "bus");
        LogUtils.getLogger().info("Multiclé Routage : deux lignes de quatre fils séparées après confirmation");
    }

    private static void catalogue(ClientGameTestContext context, TestServerContext server, List<ItemStack> baseline) {
        nextMode(context);
        context.waitFor(_ -> fr.guimex.redstoneengineering.client.builder.Wrench.romMode(),20);
        nextMode(context);
        aim(context, server, A, 28);
        press(context, PICK);
        var cell = A.east(6);
        server.runCommand("setblock 6 91 -1 minecraft:stone");
        aim(context, server, cell.below(), 28);
        for (int i = 0; i < WrenchItem.PARTS.size(); i++) {
            var item = WrenchItem.PARTS.get(i);
            if (i > 0) wheel(context, -1);
            if (item == Items.TRIPWIRE_HOOK) aim(context, server, cell.north(), 24);
            else if (i > 0 && WrenchItem.PARTS.get(i - 1) == Items.TRIPWIRE_HOOK) aim(context, server, cell.below(), 28);
            var support = item == Items.TRIPWIRE_HOOK ? cell.north() : cell.below();
            context.waitFor(c -> {
            var level = c.level;
            return level != null && level.getBlockState(cell).isAir()
                        && c.hitResult instanceof BlockHitResult h && h.getBlockPos().equals(support);
        }, 40);
            LogUtils.getLogger().info("Multiclé · pose {} / {} · {}", i + 1, WrenchItem.PARTS.size(), item);
            press(context, RIGHT);
            server.waitFor(game -> game.overworld().getBlockState(cell).getBlock().asItem() == item, 40);
            inventory(context, server, baseline, item.toString());
            if (item == Items.TRIPWIRE_HOOK || item == Items.OBSERVER) capture(context, item == Items.OBSERVER
                    ? "observateur" : "crochet");
            server.runCommand("setblock 6 91 0 minecraft:air");
        }
        LogUtils.getLogger().info("Multiclé · catalogue vérifié · {} composants", WrenchItem.PARTS.size());
    }

    private static void vanilla(ClientGameTestContext context, TestServerContext server) {
        context.getInput().pressKey(InputConstants.KEY_2);
        context.waitFor(c -> {
            var player = c.player;
            return player != null && player.getMainHandItem().is(Blocks.WOOL.blue().asItem());
        }, 40);
        wheel(context, -1);
        context.waitFor(c -> {
            var player = c.player;
            return player != null && player.getInventory().getSelectedSlot() == 2;
        }, 40);
        wheel(context, 1);
        context.waitFor(c -> {
            var player = c.player;
            return player != null && player.getInventory().getSelectedSlot() == 1;
        }, 40);
        var target = A.west(1);
        aim(context, server, target.below(), 28);
        press(context, RIGHT);
        server.waitFor(game -> game.overworld().getBlockState(target).is(Blocks.WOOL.blue()), 40);
        capture(context, "retour-vanilla");
        press(context, LEFT);
        server.waitFor(game -> game.overworld().getBlockState(target).isAir(), 40);
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
}
