package fr.guimex.redstoneengineering.gametest;

import fr.guimex.redstoneengineering.builder.ProgressiveBus;
import fr.guimex.redstoneengineering.builder.ProgressiveBus.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.impl.client.gametest.world.TestWorldSaveImpl;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import org.jspecify.annotations.NonNull;
import java.nio.file.*;
import java.util.Objects;

public final class RestartJourney implements FabricClientGameTest {
    private static Status stage() { return Objects.requireNonNull(ProgressiveBus.status()); }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        int rights=Permissions.selected();
        try {
            if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
            String mode=System.getProperty("route.restart","both");
            Path marker=Path.of("route-restart.txt");
            System.out.println("R06B PID "+ProcessHandle.current().pid()+" mode="+mode);
            TestWorldSave save;
            if (mode.equals("resume")) {
                var name=Files.readString(marker);
                if (!name.matches("[a-zA-Z0-9 _()\\-]+")) throw new AssertionError(name);
                var dir=Path.of("saves",name);
                if (!Files.isRegularFile(dir.resolve("route-test-only"))) throw new AssertionError(dir);
                save=new TestWorldSaveImpl(game,dir);
            } else {
                try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
                    save=world.getWorldSave();
                    world.getConnection().waitForChunksRender();
                    var server=world.getServer();
                    game.waitFor(_->Workbench.labAccess(),80);
                    server.runCommand("forceload add -160 -16 159 15");
                    server.runCommand("setblock 0 250 0 glass");
                    server.runCommand("tp @a 0.5 251 0.5 0 90");
                    game.waitTicks(45);
                    ProgressiveJourney.prepare(game,server);
                    game.waitFor(_->stage().writes()>2200,300);
                    server.runOnServer(s->ProgressiveBus.control(s,stage().id(),Action.PAUSE));
                    if (!stage().paused()) throw new AssertionError(stage());
                    System.out.println("R06B SAVED "+stage());
                    Files.writeString(save.getSaveDirectory().resolve("route-test-only"),"test");
                    Files.writeString(marker,save.getSaveDirectory().getFileName().toString());
                }
                if (mode.equals("save")) return;
            }
            try(var world=save.open()) {
                var server=world.getServer();
                world.getConnection().waitForChunksRender();
                game.waitFor(_->ProgressiveBus.status()!=null,120);
                var saved=stage();
                System.out.println("R06B OPEN "+saved);
                game.waitTicks(45);
                if (saved.phase()!=Phase.RECOVER || saved.writes()<2200 || !saved.equals(stage())) throw new AssertionError(stage());
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                if (Boolean.getBoolean("route.restore")) {
                    AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
                    game.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F7);
                    game.waitForScreen(fr.guimex.redstoneengineering.client.workbench.Panel.class);
                    WorkbenchGameTest.click(game,"Routage et bus");
                    game.waitTicks(4);
                    game.takeScreenshot("route06b-recovery");
                    game.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_F7);
                    game.waitFor(c->c.gui.screen()==null,30);
                    server.runOnServer(s->ProgressiveBus.control(s,saved.id(),Action.REVIEW_RESTORE));
                    ProgressiveJourney.waitPhase(game,Phase.RESTORE_READY);
                    server.runOnServer(s->ProgressiveBus.control(s,saved.id(),Action.RESTORE));
                    ProgressiveJourney.waitPhase(game,Phase.DONE);
                    server.runOnServer(s->{
                        for(int i=0;i<saved.writes()/2;i++) {
                            var p=new net.minecraft.core.BlockPos(-150+i/32,180+2*(i%32),0);
                            if (!s.overworld().getBlockState(p).isAir() || !s.overworld().getBlockState(p.below()).isAir())
                                throw new AssertionError(p);
                        }
                    });
                    System.out.println("R06B RESTORED "+saved.writes());
                    return;
                }
                server.runOnServer(s->ProgressiveBus.control(s,saved.id(),Action.CHECK));
                if (stage().phase()==Phase.RECOVER) throw new AssertionError("Reprise refusée "+stage());
                ProgressiveJourney.waitPhase(game,Phase.READY);
                if (stage().writes()!=saved.writes()) throw new AssertionError(stage());
                server.runOnServer(s->{
                    ProgressiveBus.control(s,saved.id(),Action.SPEED);
                    ProgressiveBus.control(s,saved.id(),Action.CONFIRM);
                });
                ProgressiveJourney.waitPhase(game,Phase.DONE);
                if (stage().writes()!=19264) throw new AssertionError(stage());
                try { ProgressiveJourney.power(game,server); }
                finally { ProgressiveJourney.clearObserver(); }
                server.runCommand("forceload remove -160 -16 159 15");
                game.waitTicks(5);
            }
            try(var world=save.open()) {
                world.getConnection().waitForChunksRender();
                game.waitTicks(10);
                if (ProgressiveBus.status()!=null) throw new AssertionError(stage());
                System.out.println("R06B CLEAN");
            }
        } catch(java.io.IOException e) { throw new AssertionError(e); }
        finally { if (Permissions.selected()!=rights) Permissions.privateWorld(rights); }
    }
}
