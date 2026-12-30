package fr.guimex.redstoneengineering.client.workbench;

import static java.util.Objects.requireNonNull;

import com.mojang.blaze3d.platform.InputConstants;
import fr.guimex.redstoneengineering.client.instruments.RemoteMeasurements;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.workbench.BoardProtocol;
import fr.guimex.redstoneengineering.workbench.Notebook;
import fr.guimex.redstoneengineering.workbench.ProjectBoard;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

/** Transitions sur la connexion intégrée, sans publication du monde. */
public final class RightsTransitionJourney implements FabricClientGameTest {
    private static final int RECORD=ProjectBoard.READ|ProjectBoard.MEASURE|ProjectBoard.ADVANCED;
    private static final BlockPos DUST=new BlockPos(0,151,0);

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            server.runCommand("fill -4 150 -3 4 150 6 stone");
            server.runCommand("fill -4 151 -3 4 155 6 air");
            server.runCommand("setblock 0 151 0 redstone_wire");
            server.runCommand("tp @a 0.5 151 3.5 180 28");
            world.getConnection().waitForChunksRender();
            game.waitTicks(8);
            game.runOnClient(_->{
                LocalPolicy.beginRemote(false);
                check(Workbench.online() && Permissions.allowed(Right.STUDY) && Permissions.allowed(Right.LAB),
                        "mode sans module");
                for (var r:Right.values()) if (r!=Right.STUDY && r!=Right.LAB)
                    check(!Permissions.allowed(r),"hors module "+r);
            });
            policy(game,server,RECORD,true);
            game.getInput().lookAt(180,28);
            game.waitFor(c->c.hitResult instanceof BlockHitResult h && h.getBlockPos().equals(requireNonNull(DUST)),80);
            game.getInput().pressKey(InputConstants.KEY_J);
            game.waitFor(_->RemoteMeasurements.trace().size()>=3,80);
            var prior=game.computeOnClient(_->RemoteMeasurements.trace().getLast());
            var lesson=new fr.guimex.redstoneengineering.workbench.Course.Lesson("A","B","C","D","Q","H","R",
                    new fr.guimex.redstoneengineering.workbench.Course.Rules(true,java.util.List.of("r2")));
            policy(game,server,RECORD|ProjectBoard.NO_HINTS|ProjectBoard.SHARE,false);
            game.runOnClient(_->{
                check(!lesson.hintsAllowed(Workbench.hintsAllowed()),"pack 2");
                check(RemoteMeasurements.trace().contains(prior),"trace après restriction des indices");
                try { AreaPanel.context(); throw new AssertionError("relevé solo accessible"); }
                catch (java.io.IOException denied) { /* attendu */ }
            });
            policy(game,server,RECORD,false);
            game.runOnClient(_->{
                check(lesson.hintsAllowed(Workbench.hintsAllowed()),"réouverture des indices");
                check(RemoteMeasurements.trace().contains(prior),"trace après retrait du partage");
                LocalPolicy.toggle(Right.LAB);
                check(RemoteMeasurements.trace().contains(prior),"choix local sans rapport");
                LocalPolicy.toggle(Right.ADVANCED);
                LocalPolicy.toggle(Right.ADVANCED);
                check(RemoteMeasurements.trace().isEmpty(),"ancienne acquisition ressuscitée");
            });
            System.out.println("TRANSITIONS OK");
        }
    }

    private static void policy(ClientGameTestContext game,TestServerContext server,int mask,boolean first) {
        int now=Objects.requireNonNull(server.computeOnServer(s->s.getTickCount()));
        server.waitFor(s->s.getTickCount()>=now+8,80);
        server.runOnServer(s->{
            var rules=new Notebook(s.getWorldPath(LevelResource.ROOT).resolve("re-access.json"));
            var id=s.getPlayerList().getPlayers().getFirst().getUUID();
            check(rules.put(id.toString(),Integer.toString(mask)),"politique");
        });
        long before=Permissions.revision();
        game.runOnClient(c->{
            if (first) LocalPolicy.enterRemote(c);
            else ClientPlayNetworking.send(new BoardProtocol.Request(-1,0,""));
        });
        game.waitFor(_->Permissions.revision()>before && Permissions.allowed(Right.ADVANCED)
                && Workbench.hintsAllowed()==((mask&ProjectBoard.NO_HINTS)==0),100);
        game.waitTicks(2);
    }

    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }
}
