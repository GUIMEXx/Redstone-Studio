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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.NonNull;

import java.util.Objects;

/**
 * Protocole réel sur la connexion intégrée d'un monde jetable, sans publication LAN.
 * L'entrée en mode distant et la demande de rafraîchissement remplacent la connexion externe
 * et le contrôle périodique du serveur dédié. Aucune valeur de sonde n'est injectée.
 */
public final class RemoteJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos DUST=new BlockPos(0,91,0);
    private static final int SIMPLE=ProjectBoard.READ|ProjectBoard.MEASURE;
    private static final int RECORD=SIMPLE|ProjectBoard.ADVANCED;

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            server.runCommand("tp @a 0.5 91 3.5 180 28");
            game.waitFor(c->c.level!=null && requireNonNull(c.level).getChunkSource().hasChunk(0,0));
            server.runCommand("fill -5 90 -3 5 90 6 smooth_stone");
            server.runCommand("fill -5 91 -3 5 94 6 air");
            server.runCommand("setblock 0 91 0 redstone_wire");
            server.runCommand("setblock -1 91 0 repeater[facing=west]");
            server.runCommand("setblock -2 91 0 redstone_block");
            server.runCommand("tp @a 0.5 91 3.5 180 28");
            world.getConnection().waitForChunksRender();
            game.waitTicks(10);
            aim(game);

            policy(game,server,ProjectBoard.READ|ProjectBoard.NO_HINTS,true);
            game.getInput().pressKey(InputConstants.KEY_J);
            game.waitTicks(5);
            cleared(game,"lecture sans droit");

            policy(game,server,SIMPLE,false);
            aim(game);
            game.getInput().pressKey(InputConstants.KEY_J);
            game.waitFor(_->RemoteMeasurements.active() && RemoteMeasurements.value()==15,80);
            game.waitTicks(6);
            game.runOnClient(_->require(RemoteMeasurements.trace().isEmpty(),"historique en lecture simple"));
            game.takeScreenshot("remote-simple");

            policy(game,server,RECORD|ProjectBoard.NO_HINTS,false);
            cleared(game,"réarmement après attribution");
            aim(game);
            game.getInput().pressKey(InputConstants.KEY_J);
            game.waitFor(_->RemoteMeasurements.trace().size()>=3 && latest(15),80);

            refreshBoard(game,server);
            refreshBoard(game,server);

            // Le stimulus a lieu derrière le mur. La mesure doit rester inconnue, même si le
            // client reçoit les mises à jour des blocs occultés.
            server.runCommand("fill 0 91 2 0 92 2 stone");
            game.waitFor(_->latest(-1),60);
            server.runCommand("setblock -2 91 0 air");
            server.waitFor(s->s.overworld().getBlockState(DUST).getValue(BlockStateProperties.POWER)==0,60);
            game.waitTicks(6);
            game.runOnClient(_->require(latest(-1) && RemoteMeasurements.trace().stream()
                    .noneMatch(f->f.level(0)==0),"niveau dévoilé derrière le mur"));
            game.takeScreenshot("remote-mur");
            server.runCommand("fill 0 91 2 0 92 2 air");
            game.waitFor(_->latest(0),60);
            game.runOnClient(_->{
                var frames=RemoteMeasurements.trace();
                require(frames.stream().anyMatch(f->f.level(0)==15)
                        && frames.stream().anyMatch(f->f.level(0)==-1),"lacune ou début perdu");
                for(int i=1;i<frames.size();i++) if(frames.get(i-1).level(0)==-1 && frames.get(i).level(0)==0)
                    require(!frames.get(i).follows(frames.get(i-1),0),"front inventé pendant la lacune");
            });
            game.takeScreenshot("remote-reprise");

            policy(game,server,SIMPLE,false);
            cleared(game,"acquisition révoquée");
            aim(game);
            game.getInput().pressKey(InputConstants.KEY_J);
            game.waitFor(_->RemoteMeasurements.active() && RemoteMeasurements.value()==0,60);
            policy(game,server,ProjectBoard.READ,false);
            cleared(game,"mesures révoquées");
            policy(game,server,RECORD,false);
            cleared(game,"ancienne trace après réattribution");
            aim(game);
            game.getInput().pressKey(InputConstants.KEY_J);
            game.waitFor(_->latest(0),60);
            game.runOnClient(_->require(RemoteMeasurements.trace().stream().allMatch(f->f.level(0)==0),
                    "ancienne trace réapparue"));
            fr.guimex.redstoneengineering.gametest.StudyJourney.revokeHints(game,
                    ()->policy(game,server,RECORD|ProjectBoard.NO_HINTS,false),
                    ()->policy(game,server,RECORD,false));
            server.runCommand("tp @a -0.5 91 3.5 180 27");
            game.getInput().lookAt(180,27);
            game.waitFor(c->c.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                    && hit.getBlockPos().equals(DUST.west()),60);
            game.getInput().pressKey(InputConstants.KEY_J);
            game.waitFor(_->latest(0),60);
            server.runCommand("setblock -2 91 0 redstone_block");
            game.waitFor(_->latest(15),60);
            game.takeScreenshot("remote-repeteur");
            server.runCommand("setblock -2 91 0 air");
            game.waitFor(_->latest(0),60);
            policy(game,server,ProjectBoard.ADVANCED,false);
            cleared(game,"masque avancé seul");
            server.runOnServer(s->require(!s.isPublished() && s.overworld().getBlockState(DUST).is(Blocks.REDSTONE_WIRE)
                    && s.overworld().getBlockState(DUST).getValue(BlockStateProperties.POWER)==0,
                    "changement inattendu du monde"));
        }
        cleared(game,"déconnexion");
    }

    private static void aim(ClientGameTestContext game) {
        game.getInput().lookAt(180,28);
        game.waitFor(c->c.gui.screen()==null && c.hitResult instanceof BlockHitResult hit
                && hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(DUST),80);
    }

    private static boolean latest(int value) {
        var trace=RemoteMeasurements.trace();
        return RemoteMeasurements.active() && RemoteMeasurements.value()==value && !trace.isEmpty()
                && trace.getLast().level(0)==value;
    }

    private static void cleared(ClientGameTestContext game,String reason) {
        game.runOnClient(_->require(!RemoteMeasurements.active() && RemoteMeasurements.value()==-1
                && RemoteMeasurements.trace().isEmpty(),reason));
    }

    private static ProjectBoard.View receivedBoard() {
        try {
            var field=LocalPolicy.class.getDeclaredField("remote");
            field.setAccessible(true);
            return (ProjectBoard.View)field.get(null);
        } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
    }

    private static void refreshBoard(ClientGameTestContext game,TestServerContext server) {
        int now=Objects.requireNonNull(server.computeOnServer(s->s.getTickCount()));
        server.waitFor(s->s.getTickCount()>=now+8,80);
        var previous=Objects.requireNonNull(game.computeOnClient(_->java.util.Optional.ofNullable(receivedBoard())));
        var last=Objects.requireNonNull(game.computeOnClient(_->RemoteMeasurements.trace().getLast()));
        long revision=Permissions.revision();
        game.runOnClient(_->ClientPlayNetworking.send(new BoardProtocol.Request(ProjectBoard.FETCH,0,"")));
        game.waitFor(_->receivedBoard()!=null && receivedBoard()!=previous.orElse(null),80);
        game.waitTicks(3);
        game.runOnClient(_->{
            var frames=RemoteMeasurements.trace();
            require(receivedBoard().accepted() && Permissions.revision()==revision,"actualisation des mêmes droits");
            require(RemoteMeasurements.active() && frames.contains(last) && frames.getLast().tick>last.tick,
                    "perte de la sonde après consultation");
            require(frames.stream().allMatch(f->f.level(0)==15),"lacune ou faux front après consultation");
        });
    }

    private static void policy(ClientGameTestContext game,TestServerContext server,int mask,boolean first) {
        int now=Objects.requireNonNull(server.computeOnServer(s->s.getTickCount()));
        server.waitFor(s->s.getTickCount()>=now+8,80);
        server.runOnServer(s->{
            require(!s.isPublished() && !s.isDedicatedServer(),"monde hors test");
            var rules=new Notebook(s.getWorldPath(LevelResource.ROOT).resolve("re-access.json"));
            var id=s.getPlayerList().getPlayers().getFirst().getUUID();
            require(rules.put(id.toString(),Integer.toString(mask)),"enregistrement des droits");
        });
        long before=Permissions.revision();
        game.runOnClient(c->{
            require(ClientPlayNetworking.canSend(BoardProtocol.Request.TYPE),"protocole indisponible");
            if (first) LocalPolicy.enterRemote(c);
            else ClientPlayNetworking.send(new BoardProtocol.Request(-1,0,""));
        });
        int expected=ProjectBoard.permissions(mask);
        game.waitFor(_->Workbench.online() && Permissions.revision()>before
                && Workbench.serverAllows(Right.STUDY)==((expected&Permissions.bit(Right.STUDY))!=0)
                && Workbench.serverAllows(Right.MEASURE)==((expected&ProjectBoard.MEASURE)!=0)
                && Workbench.serverAllows(Right.ADVANCED)==((expected&ProjectBoard.ADVANCED)!=0),100);
        game.waitTicks(3);
        game.runOnClient(_->{
            require(Workbench.hintsAllowed()==((expected&Permissions.bit(Right.STUDY))!=0
                    && (expected&ProjectBoard.NO_HINTS)==0),"aides pour le masque "+mask);
            require(!Workbench.labAccess(),"accès au laboratoire physique");
            for(var right:new Right[]{Right.HIDDEN,Right.PLACE,Right.BULK,Right.TIME})
                require(!Workbench.serverAllows(right) && !Permissions.allowed(right),"droit inattendu "+right);
        });
    }

    private static void require(boolean ok,String message) {
        if (!ok) throw new AssertionError("Mesures réseau sur connexion intégrée · "+message);
    }
}
