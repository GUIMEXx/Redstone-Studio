package fr.guimex.redstoneengineering.client.instruments;

import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.NonNull;

import java.util.LinkedHashSet;

/** Dix-sept secteurs distincts et deux cibles dans le même secteur. */
public final class ProbeRangeJourney implements FabricClientGameTest {
    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            server.runCommand("tp @a 0 230 0");
            world.getConnection().waitForChunksRender();
            server.runOnServer(s->{
                var level=s.overworld();
                var player=s.getPlayerList().getPlayers().getFirst();
                var session=new CircuitSession(s,player.getUUID(),Level.OVERWORLD);
                var range=session.range;
                var positions=new LinkedHashSet<@NonNull BlockPos>();
                try {
                    for (int n=0;n<17;n++) {
                        var pos=new BlockPos((n%4-2)*16+8,220,(n/4-2)*16+8);
                        level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
                        positions.add(pos);
                        if (n<16) session.pins.add(new CircuitSession.Pin(pos,Direction.UP));
                    }
                    range.update(session,level);
                    if (!range.active() || session.pins.stream().anyMatch(pin->!range.follows(pin.pos())))
                        throw new AssertionError("Suivi initial de 16 secteurs");
                    var extra=java.util.Objects.requireNonNull(positions.getFirst()).east();
                    level.setBlockAndUpdate(extra,Blocks.STONE.defaultBlockState());
                    positions.add(extra);
                    var overflow=java.util.Objects.requireNonNull(positions.stream().skip(16).findFirst().orElseThrow());
                    range.refresh(session,level,positions);
                    if (range.follows(overflow) || !range.follows(extra)) throw new AssertionError("Quota par secteur");
                    positions.remove(positions.getFirst());
                    positions.remove(extra);
                    range.refresh(session,level,positions);
                    if (!range.follows(overflow) || range.follows(extra)) throw new AssertionError("Réaffectation");
                    range.setRequested(false);
                    range.update(session,level);
                    if (range.active() || positions.stream().anyMatch(range::follows)) throw new AssertionError("Arrêt");
                    // La cible supplémentaire masquait la première sur le rayon de visée.
                    level.setBlockAndUpdate(extra,Blocks.AIR.defaultBlockState());
                    range.setRequested(true);
                    range.update(session,level);
                    if (!range.follows(extra.west())) throw new AssertionError("Reprise");
                    Permissions.toggle(Permissions.Right.ADVANCED);
                    try {
                        range.update(session,level);
                        if (range.active()) throw new AssertionError("Révocation");
                    } finally {
                        Permissions.toggle(Permissions.Right.ADVANCED);
                    }
                } finally {
                    range.release(level);
                }
            });
        }
    }
}
