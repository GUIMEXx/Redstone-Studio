package fr.guimex.redstoneengineering.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import org.jspecify.annotations.NonNull;

public final class CourseGameTest implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            game.waitTicks(8);
            StudyJourney.play(game,world.getServer());
            PackJourney.play(game,world.getServer());
        }
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            game.waitTicks(8);
            ReportJourney.play(game,world.getServer());
        }
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            game.waitTicks(8);
            GuideJourney.play(game,world.getServer());
        }
    }
}
