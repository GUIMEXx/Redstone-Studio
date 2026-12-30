package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.builder.BuilderServer.Request;
import fr.guimex.redstoneengineering.builder.BuilderServer.Tool;
import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.builder.Stencil;
import fr.guimex.redstoneengineering.client.builder.BuilderTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.lab.Cpu;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

/** Exerce les commandes du panneau dans un vrai serveur intégré, y compris les refus. */
public final class BuilderClientGameTest implements FabricClientGameTest {
    private static final @NonNull BlockPos A = new BlockPos(-1, 91, 1);
    private static final @NonNull BlockPos B = A.east(3);

    @Override public void runTest(@NonNull ClientGameTestContext context) {
        try (var world = context.worldBuilder().adjustSettings(
                s -> s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server = world.getServer();
            server.runCommand("tp @a 1.0 91 3.5 180 12");
            context.waitFor(c -> c.level != null && requireNonNull(c.level).getChunkSource().hasChunk(0, 0));
            server.runCommand("fill -6 90 -3 7 90 6 minecraft:smooth_stone");
            server.runCommand("fill -6 91 -3 7 94 6 minecraft:air");
            // Un entier dans /tp centre le joueur à x + 0,5, ce qui décale le rayon de visée.
            server.runCommand("tp @a 1.0 91 3.5 180 35");
            context.waitFor(c -> {
            var player = c.player;
            return player != null && player.onGround() && Math.abs(player.getY() - 91) < .01;
        });
            gestures(context, server);
            server.runCommand("fill -6 91 -3 7 94 6 minecraft:air");
            server.runOnServer(game -> {
                try { validate(game); } finally { Permissions.reset(); }
            });
            try {
                advanced(server);
                survival(context, server);
            } finally { Permissions.reset(); }
        }
    }

    private static void advanced(TestServerContext server) {
        server.runCommand("fill -6 90 -3 7 90 19 minecraft:smooth_stone");
        server.runCommand("fill -6 91 -3 7 94 19 minecraft:air");
        if (!Permissions.allowed(Right.BULK)) Permissions.toggle(Right.BULK);
        server.runOnServer(game -> {
            var level = game.overworld();
            var count = BuilderServer.run(game, request(game, Tool.COUNT), 0);
            check(count.report().contains("4 × vide"), count.report());
            var backup = BuilderServer.run(game, request(game, Tool.BACKUP), 0);
            check(backup.report().contains("Sauvegarde"), backup.report());
            for (var pos : java.util.List.of(A, B)) {
                var dust = new Request(request(game, Tool.DUST).owner(), Level.OVERWORLD, pos, pos, Tool.DUST,
                        Direction.EAST, 1, false, DyeColor.BLUE, 1, true);
                var preview = BuilderServer.run(game, dust, 0);
                check(preview.token() > 0, preview.report());
                BuilderServer.run(game, dust, preview.token());
                check(level.getBlockState(pos).is(Blocks.REDSTONE_WIRE), "Cible de sauvegarde");
            }
            var restore = request(game, Tool.RESTORE);
            var preview = BuilderServer.run(game, restore, 0);
            check(preview.token() > 0 && preview.ghosts().size() == 2, preview.report());
            level.setBlockAndUpdate(A.east(), Blocks.STONE.defaultBlockState());
            BuilderServer.run(game, restore, preview.token());
            check(level.getBlockState(A).is(Blocks.REDSTONE_WIRE) && level.getBlockState(A.east()).is(Blocks.STONE),
                    "Un conflit sur une case inchangée bloque toute la restauration.");
            level.setBlockAndUpdate(A.east(), Blocks.AIR.defaultBlockState());
            apply(game, Tool.RESTORE);
            for (var permission : new @NonNull Right[]{Right.MEASURE, Right.BULK}) {
                Permissions.toggle(permission);
                var blocked = BuilderServer.run(game, request(game, Tool.UNDO), 0);
                check(blocked.token() == 0 && blocked.ghosts().isEmpty(), "Historique accessible sans " + permission);
                Permissions.toggle(permission);
            }
            apply(game, Tool.UNDO);
            apply(game, Tool.REDO);
            check(level.getBlockState(A).isAir() && level.getBlockState(B).isAir(), "Retour aux quatre cases initiales.");
            apply(game, Tool.PLANE);
            check(level.getBlockState(B).is(Blocks.WOOL.blue()), "Plan de supports bleus");
            apply(game, Tool.UNDO);
            var obstacle = A.east();
            level.setBlockAndUpdate(obstacle, Blocks.STONE.defaultBlockState());
            var conflict = BuilderServer.run(game, request(game, Tool.DUST), 0);
            check(conflict.token() == 0 && conflict.ghosts().stream().anyMatch(g -> g.pos().equals(obstacle)),
                    "La case en conflit est signalée sans rendre le plan confirmable.");
            level.setBlockAndUpdate(obstacle, Blocks.AIR.defaultBlockState());
            com.mojang.logging.LogUtils.getLogger().info("Atelier · inventaire des matériaux, sauvegarde, conflit de restauration et plan validés");
        });
        for (int bit = 0; bit < 8; bit++) {
            int lane = bit;
            server.runCommand("tp @a 1.0 91 " + (3.5 + lane * 2) + " 180 35");
            server.runOnServer(game -> {
                var request = new Request(request(game, Tool.BUS).owner(), Level.OVERWORLD, A, B, Tool.LANE,
                        Direction.EAST, 1, false, DyeColor.BLUE, 8, true, null, null, "",
                        new BuilderServer.Options(lane, 0, null));
                var preview = BuilderServer.run(game, request, 0);
                check(preview.token() > 0 && preview.ghosts().size() == 4 && preview.report().contains("bit " + lane),
                        "Aperçu bit " + lane + " " + preview.report());
                var confirmation = BuilderServer.run(game, request, preview.token());
                check(confirmation.report().contains("4 changements"), confirmation.report());
            });
        }
        server.runOnServer(game -> {
            var level = game.overworld();
            for (int bit = 0; bit < 8; bit++) {
                var source = A.south(2 * bit).west();
                level.setBlockAndUpdate(source, Blocks.REDSTONE_BLOCK.defaultBlockState());
                for (int output = 0; output < 8; output++) {
                    var end = B.south(2 * output);
                    check(level.getBlockState(end).getValue(RedstoneWireBlock.POWER) == (bit == output ? 12 : 0),
                            "Signal du bit " + bit + " sur la sortie " + output);
                    check(level.getBlockState(end.south()).isAir(), "Espace entre bits");
                }
                level.setBlockAndUpdate(source, Blocks.AIR.defaultBlockState());
            }
            com.mojang.logging.LogUtils.getLogger().info("Bus physique 8 × 4 · 64 lectures dans le tick, puissance 12 sur le seul bit visé");
        });
    }

    private static void survival(ClientGameTestContext context, TestServerContext server) {
        server.runCommand("fill -6 91 -3 7 94 19 minecraft:air");
        server.runCommand("tp @a 0.5 91 3.5 180 28");
        server.runCommand("gamemode survival @a");
        server.runCommand("item replace entity @a weapon.mainhand with minecraft:stone");
        context.waitFor(c -> c.gameMode != null && requireNonNull(c.gameMode).getPlayerMode() == net.minecraft.world.level.GameType.SURVIVAL);
        context.getInput().lookAt(180, 28);
        var target = new BlockPos(0, 91, 0);
        context.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(target.below()));
        server.runOnServer(game -> {
            var dust = new Request(request(game, Tool.DUST).owner(), Level.OVERWORLD, target, target, Tool.SURVIVAL,
                    Direction.EAST, 1, false, DyeColor.BLUE, 1, true);
            check(BuilderServer.run(game, dust, 0).token() == 0 && game.overworld().getBlockState(target).isAir(),
                    "Survie sans poudre, refus sans pose");
            check(BuilderServer.run(game, request(game, Tool.DUST), 0).token() == 0, "Survie sans accès au créatif");
        });
        server.runCommand("item replace entity @a weapon.mainhand with minecraft:redstone 2");
        context.waitFor(c -> c.player != null && requireNonNull(c.player).getMainHandItem().is(net.minecraft.world.item.Items.REDSTONE));
        context.waitTicks(4);
        context.getInput().pressKey(InputConstants.KEY_F7);
        context.waitForScreen(Panel.class);
        click(context, "Construction");
        click(context, "Voir avant de poser");
        context.waitTicks(5);
        context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
        context.takeScreenshot("atelier-builder-survie");
        click(context, "Confirmer");
        server.waitFor(game -> game.overworld().getBlockState(target).is(Blocks.REDSTONE_WIRE), 40);
        server.runOnServer(game -> {
            var hand = game.getPlayerList().getPlayers().getFirst().getMainHandItem();
            check(hand.is(net.minecraft.world.item.Items.REDSTONE) && hand.getCount() == 1, "Seule une poudre consommée.");
        });
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        AutoDustScreenGameTest.assertClosed(context);
        com.mojang.logging.LogUtils.getLogger().info("Survie · refus sans poudre et pose F7 confirmée, pile de 2 à 1");
    }

    private static @NonNull BlockHitResult aimedAt(BlockPos cell) {
        var floor = cell.below();
        return new BlockHitResult(Vec3.atCenterOf(floor).add(0, .5, 0), Direction.UP, floor, false);
    }

    private static void place(ClientGameTestContext context, BlockPos cell, @NonNull Block block) {
        context.runOnClient(client -> {
            var player = Objects.requireNonNull(client.player);
            var controller = Objects.requireNonNull(client.gameMode);
            var stack = new ItemStack(block);
            player.getInventory().setSelectedItem(stack);
            controller.handleCreativeModeItemAdd(stack, 36 + player.getInventory().getSelectedSlot());
            check(controller.useItemOn(player, InteractionHand.MAIN_HAND, aimedAt(cell)) instanceof InteractionResult.Success,
                    "Pose vanilla de " + block + " en " + cell);
        });
    }

    private static void equip(ClientGameTestContext context, String tool) {
        context.getInput().pressKey(InputConstants.KEY_F7);
        context.waitForScreen(Panel.class);
        click(context, "Outil actif");
        click(context, tool);
        context.waitFor(c -> c.gui.screen() == null);
    }

    private static void key(ClientGameTestContext context, boolean secondary) {
        var input = context.getInput();
        if (secondary) input.holdKey(InputConstants.KEY_LSHIFT);
        try {
            input.pressKey(InputConstants.KEY_R);
            context.waitTicks(2);
        } finally {
            if (secondary) input.releaseKey(InputConstants.KEY_LSHIFT);
        }
    }

    private static void gestures(ClientGameTestContext context, TestServerContext server) {
        context.waitFor(c -> {
            var level = c.level;
            return c.gui.screen() == null && c.gui.overlay() == null && c.isWindowActive()
                    && level != null && level.getBlockState(A.below()).is(Blocks.SMOOTH_STONE)
                    && level.getBlockState(B.below()).is(Blocks.SMOOTH_STONE);
        });
        context.runOnClient(_ -> check(BuilderTools.status().isEmpty(), "Aucun automatisme à la connexion"));
        AutoDustScreenGameTest.setDisplay(context, 1920, 1080, 3, "fr_fr");
        context.getInput().pressKey(InputConstants.KEY_F7);
        context.waitForScreen(Panel.class);
        click(context, "Construction");
        click(context, "Équiper Sélection A/B");
        context.waitFor(c -> c.gui.screen() == null);
        context.getInput().lookAt(143, 32);
        context.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(A.below()), 40);
        key(context, false);
        context.runOnClient(_ -> check(BuilderTools.status().equals("A"), "R fixe A"));
        context.getInput().lookAt(-143, 32);
        context.waitFor(c -> c.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(B.below()), 40);
        key(context, true);
        context.runOnClient(_ -> check(BuilderTools.status().equals("A → B"), "Maj + R fixe B"));
        context.getInput().lookAt(180, 32);
        context.getInput().pressKey(InputConstants.KEY_K);
        context.waitForScreen(Panel.class);
        click(context, "Garder cette vue");
        click(context, "Effacer A et B");
        context.waitFor(_ -> BuilderTools.status().isEmpty(),20);
        click(context, "×");
        context.getInput().lookAt(93, 10);
        context.waitTicks(3);
        context.getInput().pressKey(InputConstants.KEY_K);
        context.waitForScreen(Panel.class);
        click(context, "Rouvrir la vue");
        context.waitFor(c -> {
            var player = c.player;
            return BuilderTools.status().equals("A → B") && player != null
                    && Math.abs(Math.abs(player.getYRot()) - 180) < 1 && Math.abs(player.getXRot()-32) < 1;
        },20);
        click(context, "×");
        equip(context, "Répéteur");
        key(context, true);
        context.runOnClient(_ -> check(BuilderTools.status().equals("A → B"), "Le réglage seul ne doit pas activer"));
        key(context, false);
        context.waitFor(_ -> BuilderTools.status().contains("2 RT"), 40);
        context.getInput().pressKey(InputConstants.KEY_K);
        context.waitForScreen(Panel.class);
        click(context, "Comparaison");
        click(context, "Comparateur");
        click(context, "Sortie · nord");
        click(context, "Verrouiller la sortie");
        context.waitFor(_ -> BuilderTools.status().contains("2 RT") && BuilderTools.status().contains("Cmp −")
                && BuilderTools.status().endsWith("est"), 40);
        context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
        context.waitTicks(2);
        context.takeScreenshot("atelier-builder-diodes");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        context.waitFor(c -> c.gui.screen() == null);
        context.waitTicks(4);
        context.takeScreenshot("atelier-builder-selection");
        place(context, A, Blocks.REPEATER);
        server.waitFor(game -> {
            var state = game.overworld().getBlockState(A);
            return state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.DELAY) == 2
                    && state.getValue(RepeaterBlock.FACING) == Direction.WEST;
        }, 40);
        place(context, B, Blocks.COMPARATOR);
        server.waitFor(game -> {
            var state = game.overworld().getBlockState(B);
            return state.is(Blocks.COMPARATOR) && state.getValue(ComparatorBlock.MODE) == ComparatorMode.SUBTRACT
                    && state.getValue(ComparatorBlock.FACING) == Direction.WEST
                    && game.overworld().getBlockEntity(B) != null;
        }, 40);
        // L’entrée vanilla au sud est alimentée dès la pose. Une rotation vers l’est dévierait son impulsion.
        var powered = A.west();
        server.runOnServer(game -> game.overworld().setBlockAndUpdate(powered.south(), Blocks.REDSTONE_BLOCK.defaultBlockState()));
        context.waitFor(c -> c.level != null && requireNonNull(c.level).getBlockState(powered.south()).is(Blocks.REDSTONE_BLOCK), 40);
        place(context, powered, Blocks.REPEATER);
        server.waitFor(game -> game.overworld().getBlockState(powered).getOptionalValue(RepeaterBlock.POWERED).orElse(false), 40);
        server.runOnServer(game -> {
            var state = game.overworld().getBlockState(powered);
            check(state.getValue(RepeaterBlock.FACING) == Direction.SOUTH && state.getValue(RepeaterBlock.DELAY) == 2,
                    "Le tick programmé doit conserver sa sortie vanilla au nord et le réglage de délai.");
        });
        server.runOnServer(_ -> {
            Permissions.toggle(Right.PLACE);
            Permissions.toggle(Right.PLACE);
        });
        context.waitFor(_ -> BuilderTools.status().equals("A → B"), 40);
        place(context, A.east(), Blocks.REPEATER);
        server.waitFor(game -> game.overworld().getBlockState(A.east()).is(Blocks.REPEATER), 40);
        server.runOnServer(game -> check(game.overworld().getBlockState(A.east()).getValue(RepeaterBlock.DELAY) == 1,
                "Après révocation puis réactivation, les poses suivantes restent vanilla."));
        equip(context, "Oscilloscope");
        com.mojang.logging.LogUtils.getLogger().info("Sélection directe A/B, sortie est, répéteur 2 RT, comparateur en soustraction, impulsion préservée, révocation puis 1 RT");
    }

    private static Request request(MinecraftServer server, Tool tool) {
        return new Request(server.getPlayerList().getPlayers().getFirst().getUUID(), Level.OVERWORLD, A, B,
                tool, Direction.EAST, 3, false, DyeColor.BLUE, 2, true);
    }

    private static void validate(MinecraftServer server) {
        var level = server.overworld();
        Permissions.reset();
        var dust = request(server, Tool.DUST);
        var plan = BuilderServer.run(server, dust, 0);
        check(plan.token() > 0 && plan.ghosts().size() == 4 && plan.ghosts().stream().findFirst()
                .filter(ghost -> ghost.low() && !ghost.remove()).isPresent() && level.getBlockState(A).isAir(), "Aperçu sans pose " + plan.report());
        BuilderServer.run(server, dust, plan.token());
        check(level.getBlockState(A).isAir(), "Refus des opérations massives par défaut");
        Permissions.toggle(Right.BULK);
        var feet = server.getPlayerList().getPlayers().getFirst().blockPosition();
        var obstructed = new Request(dust.owner(), dust.dimension(), feet, feet, Tool.REPEATER,
                Direction.EAST, 1, false, DyeColor.BLUE, 1, true);
        check(BuilderServer.run(server, obstructed, 0).token() == 0 && level.getBlockState(feet).isAir(),
                "Pas de répéteur à travers le joueur");
        var revoked = BuilderServer.run(server, dust, 0);
        check(revoked.token() > 0, "Aperçu avant révocation");
        Permissions.toggle(Right.BULK);
        Permissions.toggle(Right.BULK);
        BuilderServer.run(server, dust, revoked.token());
        check(level.getBlockState(A).isAir(), "Jeton invalide après révocation et réactivation");
        var stale = BuilderServer.run(server, dust, 0);
        level.setBlockAndUpdate(B, Blocks.STONE.defaultBlockState());
        BuilderServer.run(server, dust, stale.token());
        check(level.getBlockState(A).isAir() && level.getBlockState(B).is(Blocks.STONE), "Conflit de dernière minute");
        level.setBlockAndUpdate(B, Blocks.AIR.defaultBlockState());
        apply(server, Tool.ROUTE);
        for (int i = 0; i < 4; i++) check(level.getBlockState(A.east(i)).is(Blocks.REDSTONE_WIRE), "Trajet " + i);
        apply(server, Tool.UNDO);
        for (int i = 0; i < 4; i++) check(level.getBlockState(A.east(i)).isAir(), "Annulation " + i);
        level.setBlockAndUpdate(B.north(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        check(BuilderServer.run(server, request(server, Tool.REDO), 0).token() == 0
                && level.getBlockState(A).isAir(), "Nouveau contact extérieur avant rétablissement");
        level.setBlockAndUpdate(B.north(), Blocks.AIR.defaultBlockState());
        apply(server, Tool.REDO);
        level.setBlockAndUpdate(A.west(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        check(level.getBlockState(B).getValue(RedstoneWireBlock.POWER) == 12, "Signal sur la ligne rétablie");
        level.setBlockAndUpdate(B, Blocks.STONE.defaultBlockState());
        check(BuilderServer.run(server, request(server, Tool.UNDO), 0).token() == 0, "Annulation sous conflit");
        level.setBlockAndUpdate(A.west(), Blocks.AIR.defaultBlockState());
        for (int i = 0; i < 4; i++) level.setBlockAndUpdate(A.east(i), Blocks.AIR.defaultBlockState());
        apply(server, Tool.BUS);
        for (int i = 0; i < 4; i++) {
            check(level.getBlockState(A.east(i)).is(Blocks.REDSTONE_WIRE), "Bus · bit 0");
            check(level.getBlockState(A.east(i).south()).isAir(), "Pas de pont");
            check(level.getBlockState(A.east(i).south(2)).is(Blocks.REDSTONE_WIRE), "Bus · bit 1");
        }
        apply(server, Tool.UNDO);
        int n=0;
        for (var family : java.util.List.of(Blocks.WOOL, Blocks.CONCRETE, Blocks.STAINED_GLASS))
            level.setBlockAndUpdate(A.east(n++), family.pick(DyeColor.WHITE).defaultBlockState());
        apply(server, Tool.COLOR);
        n=0;
        for (var family : java.util.List.of(Blocks.WOOL, Blocks.CONCRETE, Blocks.STAINED_GLASS))
            check(level.getBlockState(A.east(n++)).is(family.pick(DyeColor.BLUE)), "Recoloration du support");
        check(level.getBlockState(B).isAir(), "Case vide intacte");
        apply(server, Tool.UNDO);
        for (int i=0;i<3;i++) level.setBlockAndUpdate(A.east(i),Blocks.AIR.defaultBlockState());
        apply(server, Tool.DUST);
        apply(server, Tool.REPEATER);
        for (int i=0;i<4;i++) {
            var state=level.getBlockState(A.east(i));
            check(state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.FACING)==Direction.WEST
                    && state.getValue(RepeaterBlock.DELAY)==3, "Conversion du fil");
        }
        com.mojang.logging.LogUtils.getLogger().info("Trois familles recolorées et quatre fils convertis à 3 RT");
        var saved = BuilderServer.run(server, request(server, Tool.SAVE), 0);
        check(Stencil.decode(saved.data()).delaySum() == 12, "Quatre répéteurs à 3 RT");
        apply(server, Tool.UNDO);
        apply(server, Tool.UNDO);
        var duplicate = new Request(dust.owner(), dust.dimension(), A, A, Tool.COPY,
                Direction.EAST, 1, false, DyeColor.BLUE, 1, true,
                new Stencil.Pattern(saved.data(), 1, true, 1, 1), null);
        var preview = BuilderServer.run(server, duplicate, 0);
        check(preview.token() > 0, preview.report());
        BuilderServer.run(server, duplicate, preview.token());
        for (int i = 0; i < 4; i++) {
            var state = level.getBlockState(A.south(i));
            check(state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.FACING) == Direction.SOUTH
                    && state.getValue(RepeaterBlock.DELAY) == 3, "Copie orientée et délai préservé");
        }
        apply(server, Tool.UNDO);
        BuilderServer.run(server, duplicate, preview.token());
        check(level.getBlockState(A).isAir(), "Rejeu du jeton déjà consommé");
        var paired = new Request(dust.owner(), dust.dimension(), A, B, Tool.BUS,
                Direction.EAST, 1, false, DyeColor.BLUE, 1, true, null,
                new BuilderServer.SecondBus(A.south(), B.south()));
        check(BuilderServer.run(server, paired, 0).token() == 0 && level.getBlockState(A).isAir(),
                "Un contact entre deux bus interdit la validation du lot.");
        var word = new Request(dust.owner(), dust.dimension(), A, B, Tool.WORD,
                Direction.EAST, 1, false, DyeColor.BLUE, 1, true, null, null, "1011");
        check(BuilderServer.run(server, word, 0).token() == 0, "Aucune pose implicite de levier");
        var off = Objects.requireNonNull(Blocks.LEVER.defaultBlockState().setValue(net.minecraft.world.level.block.LeverBlock.FACE,
                net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
        for (int i = 0; i < 4; i++) level.setBlockAndUpdate(A.east(i), off);
        var original = BuilderServer.run(server, word, 0);
        check(original.token() > 0 && original.report().contains("0000 → 1011"), "Prévisualisation du mot");
        level.setBlockAndUpdate(A.east(), Objects.requireNonNull(
                off.setValue(net.minecraft.world.level.block.LeverBlock.POWERED, true)));
        BuilderServer.run(server, word, original.token());
        check(level.getBlockState(A) == off, "Bit inchangé du plan altéré, refus");
        level.setBlockAndUpdate(A.east(), off);
        var validated = BuilderServer.run(server, word, 0);
        check(BuilderServer.run(server, word, validated.token()).report().contains("relue · 1011"), "Lecture du mot réel");
        var restore = request(server, Tool.UNDO);
        var backup = BuilderServer.run(server, restore, 0);
        check(BuilderServer.run(server, restore, backup.token()).report().contains("relue · 0000"), "Restauration physique");
        var image = new Cpu().read();
        for (int i = 0; i < 16; i++) level.setBlockAndUpdate(A.offset(i % 4, 0, i / 4), off);
        for (int address = 0; address < 5; address++) {
            int expected = image.words().get(address);
            String bits = Integer.toBinaryString(65536 | expected).substring(1);
            var operation = new Request(dust.owner(), dust.dimension(), A, B.south(3), Tool.WORD,
                    Direction.EAST, 1, false, DyeColor.BLUE, 1, true, null, null, bits);
            var before = BuilderServer.run(server, operation, 0);
            check(before.token() != 0, "Aperçu instruction " + address + " " + before.report());
            var after = BuilderServer.run(server, operation, before.token());
            check(after.report().endsWith(bits), "Relecture de l’instruction " + after.report());
            int actual = 0;
            for (int i = 0; i < 16; i++) {
                var cell = level.getBlockState(A.offset(i % 4, 0, i / 4));
                actual = actual * 2 + (cell.getValue(net.minecraft.world.level.block.LeverBlock.POWERED) ? 1 : 0);
            }
            check(actual == expected, "Mot physique différent à l’adresse " + address);
            com.mojang.logging.LogUtils.getLogger().info("ROM physique, mot {} → {} → {}", address, bits,
                    image.profile().decode(actual));
        }
        com.mojang.logging.LogUtils.getLogger().info("ROM à leviers 0000 → 1011 → 0000, refus sur modification concurrente");
        com.mojang.logging.LogUtils.getLogger().info("Builder vérifié : droits et rejeu, signaux, bus isolés ou refusés, historique, quatre répéteurs copiés à 3 RT");
    }

    private static void apply(MinecraftServer server, Tool tool) {
        var request = request(server, tool);
        var preview = BuilderServer.run(server, request, 0);
        check(preview.token() > 0, tool + " " + preview.report());
        var result = BuilderServer.run(server, request, preview.token());
        check(result.report().contains("changements appliqués"), tool + " " + result.report());
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
