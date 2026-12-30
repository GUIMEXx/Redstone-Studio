package fr.guimex.redstoneengineering.autodust;

import static java.util.Objects.requireNonNull;

import fr.guimex.redstoneengineering.config.AutoDustFilter;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.core.Permissions.Right;
import fr.guimex.redstoneengineering.workbench.BoardProtocol;
import fr.guimex.redstoneengineering.workbench.Notebook;
import fr.guimex.redstoneengineering.workbench.ProjectBoard;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.NonNull;

/** Deux transitions sur un monde jetable non publié. */
public final class GrantJourney implements FabricClientGameTest {
    private static final String POLICY="fr.guimex.redstoneengineering.client.workbench.LocalPolicy";
    private static ProjectBoard.View view() {
        try {
            var field=Class.forName(POLICY).getDeclaredField("remote");
            field.setAccessible(true);
            return (ProjectBoard.View)field.get(null);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(v ->
                v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            server.runOnServer(s->{
                var player=s.getPlayerList().getPlayers().getFirst();
                var active=new AutoDustServer.Activation(player,player.level(),requireNonNull(AutoDustFilter.defaults()),Permissions.placementRevision());
                if (!active.valid(s)) throw new AssertionError("initial");
                Permissions.toggle(Right.LAB);
                Permissions.toggle(Right.LAB);
                if (!active.valid(s)) throw new AssertionError("révocation étrangère");
                Permissions.toggle(Right.PLACE);
                Permissions.toggle(Right.PLACE);
                if (active.valid(s)) throw new AssertionError("activation périmée");
                System.out.println("PLACEMENT GRANT OK");
            });
            game.runOnClient(mc->{
                try {
                    var enter=Class.forName(POLICY).getDeclaredMethod("enterRemote",net.minecraft.client.Minecraft.class);
                    enter.setAccessible(true);
                    enter.invoke(null,mc);
                } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            });
            game.waitFor(_->Permissions.allowed(Right.STUDY),80);
            for (int step=0;step<3;step++) {
                int mask=step==1 ? ProjectBoard.READ : ProjectBoard.READ|ProjectBoard.SHARE;
                server.runOnServer(s->{
                    var rules=new Notebook(s.getWorldPath(LevelResource.ROOT).resolve("re-access.json"));
                    if (!rules.put("default",Integer.toString(mask))) throw new AssertionError("règles");
                });
                game.waitTicks(10);
                var old=game.computeOnClient(_->java.util.Optional.ofNullable(view()));
                int action=step==0 ? ProjectBoard.SUBMIT : ProjectBoard.FETCH;
                game.runOnClient(_->ClientPlayNetworking.send(new BoardProtocol.Request(action,0,
                        action==ProjectBoard.SUBMIT?"test":"")));
                game.waitFor(_->view()!=null && view()!=requireNonNull(old).orElse(null),100);
                int n=step;
                game.runOnClient(_->{
                    if (view().mask()!=mask || !view().accepted() || view().revision()!=(n==0?1:2)
                            || !view().pending().equals(n==0?"test":"")) throw new AssertionError(view().toString());
                });
            }
            System.out.println("BOARD REVOKE OK");
        }
    }
}
