package fr.guimex.redstoneengineering.client.workbench;

import static java.util.Objects.requireNonNull;

import fr.guimex.redstoneengineering.workbench.ProjectArea;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;

/** Banc jetable. Seules les commandes du montage changent le monde. */
public final class AreaJourney implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(v ->
                v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            server.runCommand("fill -2 160 -2 6 160 2 stone");
            server.runCommand("fill -2 161 -2 6 167 2 air");
            server.runCommand("tp @a 2.5 161 -1.5");
            server.runCommand("setblock 1 161 0 stone");
            server.runCommand("setblock 2 161 0 repeater[delay=1]");
            server.runCommand("setblock 4 162 0 stone");
            game.waitTicks(6);
            var eye=new Vec3(2.5,166,.5);
            var box=new ProjectArea.Box("fixture",0,161,0,5,1,1);
            var a=game.computeOnClient(mc->AreaPanel.read(mc.level,eye,box));
            server.runCommand("setblock 0 161 0 gold_block");
            server.runCommand("setblock 1 161 0 air");
            server.runCommand("setblock 2 161 0 repeater[delay=3]");
            server.runCommand("setblock 4 161 0 diamond_block");
            game.waitTicks(6);
            var b=game.computeOnClient(mc->AreaPanel.read(mc.level,eye,box));
            var diff=requireNonNull(a).compare(b);
            if (diff.added()!=1 || diff.removed()!=1 || diff.modified()!=1 || diff.unknown()!=1
                    || requireNonNull(b).encode().contains("diamond_block")) throw new AssertionError(diff.toString());
            System.out.println("PROJECT AREA "+diff);
        }
    }
}
