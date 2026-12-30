package fr.guimex.redstoneengineering.gametest;

import java.util.Objects;
import fr.guimex.redstoneengineering.builder.BusPlanner.*;
import fr.guimex.redstoneengineering.builder.BuilderServer;
import fr.guimex.redstoneengineering.builder.BuilderServer.*;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneWireBlock;
import org.jspecify.annotations.NonNull;
import java.util.Map;
import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.world.level.block.RepeaterBlock;

public final class HighGlassJourney implements FabricClientGameTest {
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
                var a=game.computeOnClient(c->Objects.requireNonNull(c.player).blockPosition().offset(-16,35,-7));
                var b=a.above(65);
                var cfg=new Config(2,32,Layout.RIGHT,Layout.RIGHT,2,2,Mode.SYNC,true,true,true,
                        new Finish(Material.GLASS,DyeColor.BLUE),Map.of(),null,null,false);
                server.runOnServer(s->{
                    var level=s.overworld();
                    var r=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),level.dimension(),a,b,Tool.BUS,
                            Direction.EAST,1,false,DyeColor.BLUE,2,true,null,null,"",new Options(0,0,null,null,cfg));
                    var preview=BuilderServer.run(s,r,0);
                    check(preview.token()!=0 && preview.contacts().isEmpty(),preview.report());
                    var reply=BuilderServer.run(s,r,preview.token());
                    check(reply.report().contains("appliqué"),reply.report());
                    int count=0;
                    for(var g:preview.ghosts()) {
                        var state=level.getBlockState(g.pos());
                        if(g.output()!=null) {
                            check(state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.FACING).getOpposite()==g.output(),"orientation");
                            check(g.delay()==state.getValue(RepeaterBlock.DELAY),"délai "+g.pos());
                            count++;
                        } else check(g.low()?state.is(Blocks.REDSTONE_WIRE):state.is(Blocks.STAINED_GLASS.pick(DyeColor.BLUE)),"projection "+g.pos());
                    }
                    check(count>0,"aucun relais");
                    level.setBlockAndUpdate(a.north(),Blocks.REDSTONE_BLOCK.defaultBlockState());
                });
                game.waitTicks(32);
                server.runOnServer(s->{
                    var l=s.overworld();
                    check(l.getBlockState(b).getValue(RedstoneWireBlock.POWER)>0,"montée 65");
                    check(l.getBlockState(b.south(2)).getValue(RedstoneWireBlock.POWER)==0,"couplage");
                    l.setBlockAndUpdate(a.north(),Blocks.AIR.defaultBlockState());
                });
                game.waitTicks(32);
                server.runOnServer(s->check(s.overworld().getBlockState(b).getValue(RedstoneWireBlock.POWER)==0,"reste alimenté"));
            } finally {
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
