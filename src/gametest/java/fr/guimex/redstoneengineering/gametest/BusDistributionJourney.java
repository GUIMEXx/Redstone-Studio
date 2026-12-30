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
import java.util.List;
import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.world.level.block.RepeaterBlock;

public final class BusDistributionJourney implements FabricClientGameTest {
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
                var b=a.east(21);
                var cfg=new Config(8,32,Layout.SOUTH,Layout.SOUTH,2,4,Mode.SYNC,true,true,true,
                        new Finish(Material.WOOL,DyeColor.BLUE),Map.of(),null,null,false,
                        List.<net.minecraft.core.BlockPos>of(a.east(33).south(10),a.east(13).south(14)),false,List.of(5,2,1));
                server.runOnServer(s->{
                    var level=s.overworld();
                    var r=new Request(s.getPlayerList().getPlayers().getFirst().getUUID(),level.dimension(),a,b,Tool.BUS,
                            Direction.EAST,1,false,DyeColor.BLUE,8,true,null,null,"",new Options(0,0,null,null,cfg));
                    var preview=BuilderServer.run(s,r,0);
                    check(preview.token()!=0 && preview.contacts().isEmpty(),preview.report());
                    for(var g:preview.ghosts()) check(level.getBlockState(g.pos()).isAir(),"anticipation "+g.pos());
                    var reply=BuilderServer.run(s,r,preview.token());
                    check(reply.report().contains("appliqué"),reply.report());
                    int[] delays=new int[8];
                    for(var g:preview.ghosts()) {
                        var state=level.getBlockState(g.pos());
                        if(g.output()!=null) {
                            check(state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.FACING).getOpposite()==g.output(),"orientation");
                            delays[(g.pos().getZ()-a.getZ())/2]+=state.getValue(RepeaterBlock.DELAY);
                        } else check(g.low()?state.is(Blocks.REDSTONE_WIRE):state.is(Blocks.WOOL.pick(DyeColor.BLUE)),"projection "+g.pos());
                    }
                    for(int d:delays) check(d==2,"délai "+d);
                });
                for(int bit=0;bit<8;bit++) {
                    int input=bit;
                    server.runOnServer(s->s.overworld().setBlockAndUpdate(a.west().south(input*2),Blocks.REDSTONE_BLOCK.defaultBlockState()));
                    game.waitTicks(8);
                    server.runOnServer(s->{
                        for(int j=0;j<8;j++) {
                            var output=a.south(2*j).east(j<5?21:j<7?33:13);
                            int power=s.overworld().getBlockState(output).getValue(RedstoneWireBlock.POWER);
                            check((power>0)==(j==input),"entrée "+input+" sortie "+j+" puissance "+power);
                        }
                        s.overworld().setBlockAndUpdate(a.west().south(input*2),Blocks.AIR.defaultBlockState());
                    });
                    game.waitTicks(8);
                }
            } finally {
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
