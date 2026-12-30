package fr.guimex.redstoneengineering.client.instruments;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.Direction;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.NonNull;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.properties.RedstoneSide;

public final class InspectionReliabilityJourney implements FabricClientGameTest {
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            server.runCommand("fill -6 160 -6 6 160 6 stone");
            server.runCommand("fill -6 161 -6 6 165 6 air");
            server.runCommand("tp @a 1.5 161 -3.5");
            server.runCommand("setblock 0 161 0 dropper");
            server.runCommand("setblock 0 163 0 redstone_block");
            server.runCommand("setblock 2 161 0 redstone_block");
            server.runCommand("setblock 3 161 0 repeater[facing=west,powered=true]");
            game.waitTicks(5);
            server.runOnServer(s->{
                var session=new CircuitSession(s,s.getPlayerList().getPlayers().getFirst().getUUID(),s.overworld().dimension());
                try {
                    session.arm(2);
                    check(session.trigger==2,"armement");
                    session.reverseBus();
                    check(session.trigger==0,"ordre du bus");
                    var timer=s.tickRateManager();
                    float initial=timer.tickrate();
                    session.time(0,10);
                    session.time(0,0);
                    session.time(3,0);
                    check(timer.tickrate()==10 && timer.isSteppingForward(),"pas à vitesse réduite");
                    session.restore();
                    check(timer.tickrate()==initial && !timer.isFrozen() && !timer.isSteppingForward(),"restauration");
                    var low=new BlockPos(0,161,0);
                    var high=low.east().above();
                    var states=new java.util.HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
                    var dust=Blocks.REDSTONE_WIRE.defaultBlockState();
                    states.put(low,dust.setValue(RedstoneWireBlock.EAST,RedstoneSide.UP));
                    states.put(high,dust.setValue(RedstoneWireBlock.WEST,RedstoneSide.SIDE));
                    states.put(low.above(),Blocks.AIR.defaultBlockState());
                    states.put(high.below(),Blocks.STONE.defaultBlockState());
                    var slope=new SpatialTrace(high,low,states::get);
                    check(slope.path.size()==2,"descente conductrice");
                    states.put(high.below(),Blocks.GLASS.defaultBlockState());
                    check(slope.supportChanged(0,states::get),"support remplacé");
                    check(new SpatialTrace(high,low,states::get).path.isEmpty(),"descente sur verre");
                    check(new SpatialTrace(low,high,states::get).path.size()==2,"montée sur verre");
                    states.remove(high.below());
                    check(new SpatialTrace(high,low,states::get).path.isEmpty(),"support inconnu");
                    var same=new SpatialTrace.Trial();
                    same.accept(new int[]{0,0});
                    same.accept(new int[]{15,15});
                    check(same.measured==0 && !same.ambiguous,"front simultané");
                    var old=new SpatialTrace.Trial();
                    old.accept(new int[]{0,15});
                    old.accept(new int[]{15,15});
                    check(old.measured<0 && old.ambiguous,"sortie déjà haute");
                    session.target=new CircuitSession.Pin(low.east(2),Direction.EAST);
                    session.sample();
                    check(session.focus.direct()==0 && session.focus.weak()==15,"faible "+session.focus);
                    session.target=new CircuitSession.Pin(low.east(3),Direction.EAST);
                    session.sample();
                    check(session.focus.direct()==15 && session.focus.weak()==15,"forte "+session.focus);
                    session.target=new CircuitSession.Pin(low,Direction.EAST);
                    session.sample();
                    check(session.focus.qc(),"quasi-connectivité "+session.focus);
                    s.overworld().setBlockAndUpdate(low.east(),Blocks.REDSTONE_BLOCK.defaultBlockState());
                    session.sample();
                    check(!session.focus.qc() && session.focus.input()==15,"source adjacente "+session.focus);
                } finally { session.close(); }
            });
        }
    }
}
