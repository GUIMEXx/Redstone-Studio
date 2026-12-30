package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import fr.guimex.redstoneengineering.client.lab.LabTools;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.client.gui.components.Button;
import fr.guimex.redstoneengineering.lab.Circuit;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

import static fr.guimex.redstoneengineering.gametest.WorkbenchGameTest.click;

/** Les clics passent par les contrôles visibles de F7. */
public final class LabClientGameTest implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext context) {
        try (var world=context.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            AutoDustScreenGameTest.setDisplay(context,1920, 1080, 3, "fr_fr");
            context.getInput().pressKey(InputConstants.KEY_F7);
            context.waitForScreen(Panel.class);
            click(context,"Laboratoire");
            awaitBench(context,true);
            Permissions.toggle(Permissions.Right.LAB);
            try { awaitBench(context,false); }
            finally { Permissions.toggle(Permissions.Right.LAB); }
            awaitBench(context,true);
            world.getServer().runCommand("gamemode survival @a");
            awaitBench(context,false);
            world.getServer().runCommand("gamemode creative @a");
            awaitBench(context,true);
            assertFields(context, 0);
            click(context,"Lancer");
            context.waitFor(_->LabTools.tested()==4,20);
            context.takeScreenshot("lab-xor");
            click(context, "Logique");
            assertFields(context, 3);
            WorkbenchGameTest.type(context,1,"0");
            click(context, "Simplifier");
            context.waitFor(c -> Objects.requireNonNull(c.gui.screen()).children().stream()
                    .anyMatch(w -> w instanceof EditBox e && "B & C".equals(e.getValue())), 20);
            click(context, "Réglages");
            assertFields(context, 6);
            click(context, "8 bits · 65 536");
            context.waitFor(_ -> LabTools.tested() == 65536, 20);
            LabSeriesClientJourney.run(context);
            click(context,"<");
            click(context,"Circuit");
            new BoardJourney(context).play();
            new ProgramJourney(context).play();
            click(context,"Grille");
            assertFields(context, 0);
            click(context, "Éditer");
            click(context, "Forcer à 0");
            context.waitFor(_ -> !LabTools.outputs().equals("00 10 10 01"), 20);
            click(context, "Sans panne");
            click(context, "Vue");
            click(context,"Pas  ▶");
            click(context,"Fin de séquence");
            context.waitFor(_->LabTools.outputs().equals("00 10 10 01"),20);
            context.takeScreenshot("lab-demi-additionneur");
            SimBridgeClientJourney.run(context);
            click(context,"<");
            click(context,"CPU");
            assertFields(context, 0);
            click(context,"Exécuter");
            context.waitFor(_->LabTools.register(0)==15,20);
            context.takeScreenshot("lab-cpu-15");
            click(context, "ROM");
            click(context, "Prévisualiser les bits modifiés");
            click(context, "Annuler");
            click(context, "Suivi");
            context.waitFor(_ -> LabTools.status().contains("R0 15"), 20);
            CpuClientJourney.run(context);
            click(context,"×");
            halfAdder(context,world.getServer());
            new MemoryJourney(context,world.getServer()).play();
            RomTransactionJourney.run(context,world.getServer());
            LargeRomJourney.run(context,world.getServer());
        }
    }

    private static void awaitBench(ClientGameTestContext context, boolean allowed) {
        context.waitFor(c -> c.gui.screen() instanceof Panel p && p.getRectangle().width()==640
                && p.getRectangle().height()==360 && p.children().stream().anyMatch(b ->
                b instanceof Button button && button.getMessage().getString().equals("Lancer"))==allowed,50);
    }

    /** La somme est (A − B) OU (B − A), la retenue est NON (NON A OU NON B). */
    private static void halfAdder(ClientGameTestContext context, TestServerContext server) {
        server.runCommand("tp @a 0.5 91 8.5 180 5");
        context.waitFor(c -> c.level != null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
        server.runCommand("fill -5 90 -4 5 90 10 minecraft:smooth_stone");
        server.runCommand("fill -5 91 -4 5 97 10 minecraft:air");
        // Sorties des deux comparateurs soustracteurs, isolées par les répéteurs.
        server.runCommand("setblock 1 91 0 minecraft:comparator[facing=west,mode=subtract]");
        server.runCommand("setblock 0 91 1 minecraft:comparator[facing=east,mode=subtract]");
        server.runCommand("setblock 2 91 0 minecraft:repeater[facing=west]");
        server.runCommand("setblock -1 91 1 minecraft:repeater[facing=east]");
        server.runCommand("fill 3 91 0 3 91 6 minecraft:redstone_wire");
        server.runCommand("fill -2 91 1 -2 91 6 minecraft:redstone_wire");
        server.runCommand("fill -1 91 6 2 91 6 minecraft:redstone_wire");
        // Deux inverseurs à la base, puis une porte NOR sur la couche supérieure.
        server.runCommand("setblock 0 91 -1 minecraft:repeater[facing=south]");
        server.runCommand("setblock 1 91 2 minecraft:repeater[facing=north]");
        server.runCommand("setblock 0 91 -2 minecraft:stone");
        server.runCommand("setblock 1 91 3 minecraft:stone");
        server.runCommand("setblock 0 92 -2 minecraft:redstone_torch");
        server.runCommand("setblock 1 92 3 minecraft:redstone_torch");
        server.runCommand("fill 0 93 -2 0 93 3 minecraft:stone");
        server.runCommand("setblock 1 93 3 minecraft:stone");
        server.runCommand("fill 0 94 -2 0 94 3 minecraft:redstone_wire");
        server.runCommand("setblock 1 94 3 minecraft:redstone_wire");
        server.runCommand("setblock 1 93 0 minecraft:stone");
        server.runCommand("setblock 1 94 0 minecraft:repeater[facing=west]");
        server.runCommand("setblock 2 94 0 minecraft:stone");
        server.runCommand("setblock 2 95 0 minecraft:redstone_torch");
        server.runCommand("tp @a 0.5 98 8.5 180 38");
        var observed = new java.util.StringJoiner(" ");
        for (int pair = 0; pair < 4; pair++) {
            // Le test ne pilote que les deux entrées. Les calculs ont lieu dans le monde.
            server.runCommand("setblock 0 91 0 minecraft:" + (pair < 2 ? "air" : "redstone_block"));
            server.runCommand("setblock 1 91 1 minecraft:" + (pair % 2 == 0 ? "air" : "redstone_block"));
            context.waitTicks(24);
            server.runOnServer(game -> {
                var world = game.overworld();
                int sum = world.getBlockState(new BlockPos(0,91,6)).getValue(BlockStateProperties.POWER);
                boolean carry = world.getBlockState(new BlockPos(2,95,0)).getValue(BlockStateProperties.LIT);
                observed.add((sum > 0 ? "1" : "0") + (carry ? "1" : "0"));
            });
        }
        var virtual = Circuit.halfAdder().simulate("00 01 10 11", true, -1);
        int delta = virtual.firstDifference(observed.toString());
        LogUtils.getLogger().info("Demi-additionneur, SC physique {} et simulation {}",observed,virtual.outputs());
        if (delta != -1) throw new AssertionError("Demi-additionneur, écart " + delta + " sur " + observed);
        server.runCommand("tp @a 8.5 99 10.5 135 36");
        context.waitTicks(2);
        context.getInput().lookAt(135,36);
        context.runOnClient(c -> c.gui.hud.getChat().clearMessages(false));
        context.getInput().pressKey(InputConstants.KEY_F1);
        context.waitTicks(2);
        context.takeScreenshot("lab-demi-additionneur-physique");
        context.getInput().pressKey(InputConstants.KEY_F1);
    }

    private static void assertFields(ClientGameTestContext context, long count) {
        context.waitFor(client -> Objects.requireNonNull(client.gui.screen()).children().stream()
                .filter(EditBox.class::isInstance).count() == count, 20);
    }
}
