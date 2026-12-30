package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.NonNull;
import java.util.Map;
import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.world.level.block.RepeaterBlock;

public final class RouteDiagnosticsJourney implements FabricClientGameTest {
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try(var world=game.worldBuilder().adjustSettings(v->v.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            var server=world.getServer();
            world.getConnection().waitForChunksRender();
            game.waitFor(_->Workbench.labAccess(),80);
            int rights=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                game.waitFor(_->Workbench.labAccess(),80);
                server.runCommand("fill -5 145 -5 24 145 12 stone");
                server.runCommand("fill -5 146 -5 24 150 12 air");
                server.runCommand("tp @a 0.5 146 0.5");
                game.waitTicks(4);
                server.runOnServer(s->{
                    var level=s.overworld();
                    var owner=s.getPlayerList().getPlayers().getFirst().getUUID();
                    var a=new BlockPos(0,146,2);
                    var both=new Request(owner,level.dimension(),a,a.east(3),Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,
                            2,true,null,new SecondBus(a.south(3),a.south(3).east(3)));
                    var conflict=BuilderServer.run(s,both,0);
                    check(conflict.token()==0 && conflict.ghosts().size()==8,conflict.report());
                    for(var g:conflict.ghosts()) check(g.tint()==0xFFFF3545 && level.getBlockState(g.pos()).isAir()
                            && (g.pos().getZ()==4 || g.pos().getZ()==5),"conflit "+g.pos());
                    var cfg=new Config(1,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.AUTO,true,true,true,
                            new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,true);
                    java.util.function.BiFunction<BlockPos,BlockPos,Result> audit=(p,q)->BuilderServer.run(s,
                            new Request(owner,level.dimension(),p,q,Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,
                                    1,true,null,null,"",new Options(0,0,null,null,cfg)),0);
                    var wire=Blocks.REDSTONE_WIRE.defaultBlockState();
                    var top=a.east(7).above();
                    level.setBlockAndUpdate(top.below(),Blocks.GLASS.defaultBlockState());
                    level.setBlockAndUpdate(top,wire);
                    level.setBlockAndUpdate(top.east().below(),wire);
                    var down=audit.apply(top,top.east().below());
                    check(down.token()==0 && down.report().contains("verre") && down.report().contains(top.below().toShortString()),down.report());
                    var start=a.south(5);
                    level.setBlockAndUpdate(start,wire);
                    level.setBlockAndUpdate(start.east(),requireNonNull(Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING,Direction.WEST)));
                    level.setBlockAndUpdate(start.east().south(),wire);
                    var corner=audit.apply(start,start.east().south());
                    check(corner.token()==0 && corner.report().contains("mal orientée"),corner.report());
                    var run=a.south(9);
                    for(int i=0;i<20;i++) level.setBlockAndUpdate(run.east(i),wire);
                    var hint=audit.apply(run,run.east(19));
                    check(hint.token()==0 && hint.ghosts().size()==1,hint.report());
                    var relay=java.util.Objects.requireNonNull(hint.ghosts().getFirst());
                    check(relay.output()==Direction.EAST && relay.delay()==1 && level.getBlockState(relay.pos()).is(Blocks.REDSTONE_WIRE),"relais "+relay);
                });
            } finally {
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
