package fr.guimex.redstoneengineering.client.instruments;

import fr.guimex.redstoneengineering.core.Permissions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.NonNull;

/** #12 · Le sol cache le centre de la source mais laisse sa face supérieure visible. */
public final class RecessedProbeJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos SOURCE = new BlockPos(0,90,0);

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            server.runCommand("tp @a 0.5 94 3.5 180 28");
            world.getConnection().waitForChunksRender();
            server.runCommand("fill -4 90 -4 4 90 4 stone");
            server.runCommand("fill -4 91 -4 4 96 4 air");
            server.runCommand("setblock 0 90 0 redstone_block");
            server.runCommand("tp @a 0.5 91 3.5 180 28");
            game.waitFor(c->c.hitResult instanceof BlockHitResult hit
                    && hit.getBlockPos().equals(SOURCE) && hit.getDirection()==Direction.UP,80);
            server.runOnServer(s->{
                var level=s.overworld();
                var player=s.getPlayerList().getPlayers().getFirst();
                var session=new CircuitSession(s,player.getUUID(),Level.OVERWORLD);
                try {
                    session.range.setRequested(false);
                    if (Permissions.allowed(Permissions.Right.HIDDEN) || session.visible(level,SOURCE))
                        throw new AssertionError("Le centre doit être masqué");
                    var pin=new CircuitSession.Pin(SOURCE,Direction.UP);
                    session.pins.add(pin);
                    session.sample();
                    int value=session.readings[0].value();
                    System.out.println("MES-02 eyes="+player.getEyePosition()+" face=UP flush="+value);
                    if (value!=15) throw new AssertionError("Face visible, attendu 15, obtenu "+value);
                    if (session.visible(level,SOURCE,Direction.DOWN))
                        throw new AssertionError("Face opposée acceptée");

                    // L'inscription au suivi doit effectuer le même contrôle initial.
                    session.range.setRequested(true);
                    session.range.update(session,level);
                    if (!session.range.follows(SOURCE)) throw new AssertionError("Inscription refusée");
                    session.range.setRequested(false);
                    session.range.update(session,level);

                    // Sans suivi, une obstruction après la pose doit couper la lecture.
                    session.target=pin;
                    level.setBlockAndUpdate(SOURCE.above(),Blocks.STONE.defaultBlockState());
                    session.sample();
                    if (session.focus!=CircuitSession.GAP) throw new AssertionError("Lecture à travers le sol");
                    session.range.setRequested(true);
                    session.range.update(session,level);
                    if (session.range.follows(SOURCE)) throw new AssertionError("Suivi à travers le sol");
                    session.range.setRequested(false);
                    session.range.update(session,level);

                    level.setBlockAndUpdate(SOURCE.above(),Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(SOURCE,Blocks.STONE.defaultBlockState());
                    session.sample();
                    if (session.focus.value()!=0) throw new AssertionError("Zéro confondu avec une mesure absente");
                    level.setBlockAndUpdate(SOURCE.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());
                    session.target=new CircuitSession.Pin(SOURCE.above(),Direction.SOUTH);
                    session.sample();
                    if (session.focus.value()!=15) throw new AssertionError("Source surélevée");
                    System.out.println("MES-02 opposite=blocked tracking=ok covered=gap coveredTracking=blocked zero=0 raised=15");
                } finally {
                    session.range.release(level);
                }
            });
        }
    }
}
