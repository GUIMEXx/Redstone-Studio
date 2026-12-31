package fr.guimex.redstoneengineering.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.builder.*;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.ProgressiveBus.*;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import org.jspecify.annotations.NonNull;
import java.util.*;

public final class SectionResumeJourney implements FabricClientGameTest {
    private static Status stage() { return Objects.requireNonNull(ProgressiveBus.status()); }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        int rights=Permissions.selected();
        var a=new BlockPos(-100,190,-45);
        var b=a.east(200).south(90);
        TestWorldSave save;
        try {
            try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
                save=world.getWorldSave();
                var server=world.getServer();
                world.getConnection().waitForChunksRender();
                game.waitFor(_->Workbench.labAccess(),80);
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                server.runCommand("forceload add -112 -64 111 63");
                server.runCommand("setblock 50 237 5 glass");
                server.runCommand("tp @a 50.5 238 5.5 -135 16");
                game.waitTicks(35);
                AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
                game.getInput().pressKey(InputConstants.KEY_F7);
                game.waitForScreen(Panel.class);
                for(var label:List.of("Routage et bus","Bus","Paramètres avancés","Construire par étapes","Écart en B · comme A","Écart en B · 2"))
                    WorkbenchGameTest.click(game,label);
                WorkbenchGameTest.scrollTo(game,w->w.getMessage().getString().equals("Écart en B · 3"));
                game.waitTicks(4);
                game.takeScreenshot("route06d-spacing");
                game.getInput().pressKey(InputConstants.KEY_F7);
                game.waitFor(c->c.gui.screen()==null,30);
                server.runOnServer(s->{
                    var cfg=new Config(32,32,Layout.UP,Layout.UP,2,2,Mode.AUTO,true,true,true,
                            new Finish(Material.WOOL,DyeColor.BLUE),Map.<Integer,Finish>of(5,new Finish(Material.CONCRETE,DyeColor.YELLOW)),null,null,false);
                    var request=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension(),a,b,Tool.BUS,
                            Direction.EAST,1,false,DyeColor.BLUE,32,true,null,null,"",new Options(0,0,a.east(200),null,cfg));
                    var reply=BuilderServer.run(s,request,0);
                    if (stage().phase()!=Phase.PLAN) throw new AssertionError(reply.report());
                });
                ProgressiveJourney.waitPhase(game,Phase.READY);
                server.runOnServer(s->{
                    ProgressiveBus.control(s,stage().id(),Action.SPEED);
                    ProgressiveBus.control(s,stage().id(),Action.CONFIRM);
                });
                game.waitFor(_->stage().writes()>=4100 || !stage().active(),400);
                server.runOnServer(s->ProgressiveBus.control(s,stage().id(),Action.PAUSE));
                if (!stage().paused()) throw new AssertionError(stage());
                System.out.println("R06D PAUSE "+stage());
                game.getInput().pressKey(InputConstants.KEY_F1);
                game.waitTicks(6);
                game.takeScreenshot("route06d-partial");
                game.getInput().pressKey(InputConstants.KEY_F1);
            }
            try(var world=save.open()) {
                world.getConnection().waitForChunksRender();
                var server=world.getServer();
                game.waitFor(_->ProgressiveBus.status()!=null,100);
                game.waitTicks(35);
                var saved=stage();
                if (saved.phase()!=Phase.RECOVER || saved.writes()<4100 || saved.speed()!=128) throw new AssertionError(saved);
                server.runOnServer(s->ProgressiveBus.control(s,saved.id(),Action.CHECK));
                ProgressiveJourney.waitPhase(game,Phase.READY);
                if (stage().writes()!=saved.writes()) throw new AssertionError(stage());
                server.runOnServer(s->ProgressiveBus.control(s,saved.id(),Action.CONFIRM));
                ProgressiveJourney.waitPhase(game,Phase.DONE);
                if (stage().writes()!=18624 || stage().maxWrites()>128) throw new AssertionError(stage());
                game.getInput().pressKey(InputConstants.KEY_F1);
                game.waitTicks(8);
                game.takeScreenshot("route06d-complete");
                game.getInput().pressKey(InputConstants.KEY_F1);
                ProgressiveJourney.power(game,server,a,b);
                server.runCommand("forceload remove -112 -64 111 63");
                game.waitTicks(5);
            }
        } finally {
            ProgressiveJourney.clearObserver();
            if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
        }
    }
}
