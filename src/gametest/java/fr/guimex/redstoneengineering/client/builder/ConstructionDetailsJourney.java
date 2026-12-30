package fr.guimex.redstoneengineering.client.builder;

import fr.guimex.redstoneengineering.builder.Stencil;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.phys.Vec3;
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
import fr.guimex.redstoneengineering.core.Permissions;
import net.minecraft.world.level.block.RepeaterBlock;

public final class ConstructionDetailsJourney implements FabricClientGameTest {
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
                var hit=new Vec3(1.37,145.5,2.4);
                for(var face:Direction.values()) {
                    var box=WrenchView.hitFace(hit,face);
                    check(box.getCenter().distanceToSqr(hit)<1e-10,"impact");
                    check((box.getXsize()<.02)==(face.getStepX()!=0)
                            && (box.getYsize()<.02)==(face.getStepY()!=0)
                            && (box.getZsize()<.02)==(face.getStepZ()!=0),"face "+face);
                }
                server.runCommand("fill -4 145 -4 4 145 5 stone");
                server.runCommand("fill -4 146 -4 4 150 5 air");
                server.runCommand("tp @a 0.5 146 -1.5");
                game.waitTicks(4);
                server.runOnServer(s->{
                    var l=s.overworld();
                    var owner=s.getPlayerList().getPlayers().getFirst().getUUID();
                    var a=new BlockPos(-1,146,0);
                    var families=java.util.List.of(Blocks.WOOL,Blocks.CONCRETE,Blocks.STAINED_GLASS);
                    for(int i=0;i<3;i++) l.setBlockAndUpdate(a.below().east(i),java.util.Objects.requireNonNull(families.get(i)).pick(DyeColor.WHITE).defaultBlockState());
                    var color=new Request(owner,l.dimension(),a.below(),a.below().east(2),Tool.COLOR,
                            Direction.EAST,1,false,DyeColor.BLUE,1,true);
                    var palette=BuilderServer.run(s,color,0);
                    check(palette.token()!=0 && palette.ghosts().size()==3,palette.report());
                    for(var g:palette.ghosts()) check(g.tint()==(0xff000000|DyeColor.BLUE.getTextureDiffuseColor()),"teinte");
                    BuilderServer.run(s,color,palette.token());
                    for(int i=0;i<3;i++) check(l.getBlockState(a.below().east(i)).is(java.util.Objects.requireNonNull(families.get(i)).pick(DyeColor.BLUE)),"matière "+i);
                    var slice=new Stencil(2,3,1,"Mix","A","B",java.util.List.<Stencil.Cell>of(
                            new Stencil.Cell(0,0,Direction.WEST,4),
                            new Stencil.Cell(1,0,Direction.NORTH,0),
                            new Stencil.Cell(2,0,Direction.WEST,1,true,true)));
                    var pattern=new Stencil.Pattern(slice.encode(),1,true,2,1);
                    var request=new Request(owner,l.dimension(),a,a,Tool.COPY,Direction.EAST,1,false,DyeColor.BLUE,1,true,pattern,null);
                    var obstacle=a.east(2).south();
                    l.setBlockAndUpdate(obstacle,Blocks.DIRT.defaultBlockState());
                    var blocked=BuilderServer.run(s,request,0);
                    check(blocked.token()==0 && blocked.ghosts().stream().map(Ghost::pos)
                            .collect(java.util.stream.Collectors.toSet()).equals(java.util.Set.of(obstacle,obstacle.south())),blocked.report());
                    l.setBlockAndUpdate(obstacle,Blocks.AIR.defaultBlockState());
                    var preview=BuilderServer.run(s,request,0);
                    check(preview.token()!=0 && preview.ghosts().size()==6,preview.report());
                    for(var g:preview.ghosts()) {
                        if(g.pos().getZ()!=1) check(g.output()==Direction.NORTH,"orientation "+g);
                        check(g.delay()==(g.pos().getZ()==2?4:0),"délai "+g);
                    }
                    var result=BuilderServer.run(s,request,preview.token());
                    check(result.report().contains("appliqué"),result.report());
                    for(int i:new int[]{0,2}) {
                        var comparator=l.getBlockState(a.east(i));
                        var repeater=l.getBlockState(a.east(i).south(2));
                        check(comparator.getValue(ComparatorBlock.MODE)==ComparatorMode.SUBTRACT
                                && comparator.getValue(ComparatorBlock.FACING)==Direction.SOUTH,"comparateur");
                        check(repeater.getValue(RepeaterBlock.FACING)==Direction.SOUTH && repeater.getValue(RepeaterBlock.DELAY)==4,"relais");
                    }
                });
            } finally {
                if (Permissions.selected()!=rights) Permissions.privateWorld(rights);
            }
        }
    }
}
