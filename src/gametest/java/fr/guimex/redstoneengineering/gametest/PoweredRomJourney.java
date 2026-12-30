package fr.guimex.redstoneengineering.gametest;

import static java.util.Objects.requireNonNull;

import fr.guimex.redstoneengineering.builder.MirrorLayout;
import fr.guimex.redstoneengineering.builder.RomAccess;
import fr.guimex.redstoneengineering.builder.RomGrid;
import fr.guimex.redstoneengineering.builder.RomMemory;
import fr.guimex.redstoneengineering.builder.RomWriter;
import fr.guimex.redstoneengineering.builder.RomWriter.Phase;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.lab.Assembler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import org.jspecify.annotations.NonNull;
import java.util.List;


/** Test technique du serveur intégré, sur une paire câblée dans un monde jetable. */
public final class PoweredRomJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos EAST=new BlockPos(1,91,0), WEST=new BlockPos(-1,91,0);

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            int initial=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                play(game,world.getServer());
                manual(game,world.getServer());
                torches(game,world.getServer(),false,List.of("1010","0101","1100","0011"));
                torches(game,world.getServer(),true,List.of("00000000","00000001","00000010","11111111"));

            } finally {
                if (Permissions.selected()!=initial) Permissions.privateWorld(initial);
            }
        }
    }

    private static void require(boolean ok,String message) {
        if (!ok) throw new AssertionError("Miroir · "+message);
    }

    private static RomWriter.View await(ClientGameTestContext game,RomAccess access,Phase phase) {
        for (int i=0;i<50;i++) {
            var view=RomWriter.view(access);
            if (view.phase()==phase) return view;
            if (view.phase()==Phase.STOPPED) break;
            game.waitTicks(2);
        }
        throw new AssertionError("Miroir · "+phase+" attendu, reçu "+RomWriter.view(access));
    }

    /** Deux lignes au-delà de la portée de pose, sans décodeur ni profil de processeur. */
    private static void manual(ClientGameTestContext game,TestServerContext server) {
        server.runCommand("fill 9 90 5 35 90 10 smooth_stone");
        server.runCommand("fill 9 91 5 35 94 10 air");
        server.runCommand("fill 10 91 6 33 91 8 stone");
        server.runCommand("setblock 9 91 10 glass");
        server.runCommand("setblock 10 91 10 stone");
        var origin=new BlockPos(10,91,6);
        var grid=new RomGrid(origin,origin.south(2),origin.east(),2,24,true,false);
        var memory=new RomMemory("Grille",grid,new BlockPos(9,91,10),new BlockPos(10,91,10),
                Blocks.GLASS.defaultBlockState(),Blocks.STONE.defaultBlockState());
        var image=Assembler.assemble("2\nSET 10", "SET\n".repeat(24));
        var access=server.computeOnServer(s->new RomAccess(s,s.getPlayerList().getPlayers().getFirst().getUUID(),
                Level.OVERWORLD,Permissions.revision()));
        var writer=server.computeOnServer(_->RomWriter.session(access));
        server.runOnServer(_->{
            var before=new fr.guimex.redstoneengineering.builder.RomReader(access,memory,true).scan();
            require(before.observed()==48 && before.words().stream().allMatch("00"::equals),"lecture complète");
            writer.prepareConnected(memory,image,0,false,()->true);
        });
        var preview=await(game,access,Phase.PREVIEW);
        require(preview.rows().size()==48 && preview.changes()==24,"aperçu global");
        server.runOnServer(s->{
            for(var row:preview.rows()) {
                require(s.overworld().getBlockState(requireNonNull(row.pos())).is(Blocks.STONE),"écriture anticipée");
                require(row.sourceLine()==row.address()+1,"ligne source");
                require(row.projected().is(row.bit()==0?Blocks.GLASS:Blocks.STONE),"projection inversée");
            }
            writer.confirm(preview.token());
        });
        require(await(game,access,Phase.DONE).saved(),"sauvegarde");
        server.runOnServer(_->{
            var after=new fr.guimex.redstoneengineering.builder.RomReader(access,memory,true).scan();
            require(after.words().equals(java.util.Collections.nCopies(24,"10")),"relecture");
            writer.undo();
        });
        var undo=await(game,access,Phase.RESTORE_PREVIEW);
        server.runOnServer(_->writer.confirm(undo.token()));
        await(game,access,Phase.RESTORED);
        server.runOnServer(s->{
            for(var row:preview.rows()) require(s.overworld().getBlockState(requireNonNull(row.pos())).is(Blocks.STONE),"restauration");
        });
    }

    /** Matrices à torches inspirées de Redstone Memory et 1KByte ROM. Voir QUALIFICATION.md. */
    private static void torches(ClientGameTestContext game,TestServerContext server,boolean wall,List<String> words) {
        int width=words.getFirst().length();
        var origin=new BlockPos(-7,100,6);
        var grid=new RomGrid(origin,origin.west(3),origin.south(4),width,words.size(),false,false);
        var one=wall ? Blocks.REDSTONE_WALL_TORCH.defaultBlockState().setValue(
                net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,Direction.SOUTH)
                : Blocks.REDSTONE_TORCH.defaultBlockState();
        var memory=new RomMemory("Torches",grid,origin.east(4),origin.east(7),one,Blocks.AIR.defaultBlockState());
        var data=new java.util.ArrayList<Assembler.Word>();
        for(int a=0;a<words.size();a++) data.add(new Assembler.Word(a,words.get(a),a+1));
        var image=new Assembler.Image(width,data);
        var access=server.computeOnServer(s->new RomAccess(s,s.getPlayerList().getPlayers().getFirst().getUUID(),
                Level.OVERWORLD,Permissions.revision()));
        var writer=server.computeOnServer(_->RomWriter.session(access));
        server.runCommand("fill -31 98 3 1 103 20 air");
        server.runOnServer(s->{
            var level=s.overworld();
            var backing=wall?Direction.NORTH:Direction.DOWN;
            for(var cell:grid.plan(image)) level.setBlockAndUpdate(cell.pos().relative(backing),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(memory.onePos().relative(backing),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(requireNonNull(memory.onePos()),requireNonNull(one));
        });
        game.waitTicks(8);
        server.runOnServer(_->writer.prepareConnected(memory,image,0,false,()->true));
        var preview=await(game,access,Phase.PREVIEW);
        require(preview.rows().size()==grid.size(),"grille des torches");
        if (!wall) {
            server.runCommand("fill -3 108 2 -1 108 4 smooth_stone");
            server.runCommand("tp @a -1.5 109 3.5 50 38");
            game.waitTicks(8);
            AutoDustScreenGameTest.setDisplay(game,1920,1080,3,"fr_fr");
            game.runOnClient(c->{
                c.gui.hud.getChat().clearMessages(false);
                fr.guimex.redstoneengineering.client.lab.RomGuide.begin();
                c.gui.setScreen(new fr.guimex.redstoneengineering.client.lab.RomWriteScreen(null));
                fr.guimex.redstoneengineering.client.lab.RomJobs.walk();
            });
            game.getInput().lookAt(50,38);
            game.waitTicks(12);
            game.takeScreenshot("rom-projection-torches");
            game.runOnClient(c->{
                require(fr.guimex.redstoneengineering.client.lab.RomJobs.returnFromWalk(),"retour aperçu");
                c.gui.setScreen(null);
            });
            server.runCommand("tp @a 0.5 91 3.5 180 40");
            game.waitTicks(5);
            server.runOnServer(s->{
                for(var cell:grid.plan(image)) require(s.overworld().getBlockState(cell.pos()).isAir(),"projection seule");
            });
        }
        server.runOnServer(_->writer.confirm(preview.token()));
        await(game,access,Phase.DONE);
        game.waitTicks(8);
        server.runOnServer(s->{
            var level=s.overworld();
            require(new fr.guimex.redstoneengineering.builder.RomReader(access,memory,true).scan().words().equals(words),
                    "lecture des torches");
            for(var cell:grid.plan(image)) {
                int signal=level.getBestNeighborSignal(cell.pos().above());
                require(signal==(cell.one()?15:0),"sortie électrique "+cell.pos());
            }
            if (!wall) for(int b=0;b<width;b++) {
                var support=grid.at(0,b).below();
                level.setBlockAndUpdate(support.south(),requireNonNull(Blocks.LEVER.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.LeverBlock.FACE,
                                net.minecraft.world.level.block.state.properties.AttachFace.WALL)
                        .setValue(net.minecraft.world.level.block.LeverBlock.FACING,Direction.SOUTH)
                        .setValue(net.minecraft.world.level.block.LeverBlock.POWERED,true)));
                level.updateNeighborsAt(support,Blocks.LEVER);
                require(level.hasNeighborSignal(support),"alimentation du support");
            }
        });
        if (!wall) {
            game.waitTicks(8);
            server.runOnServer(s->{
                for(int b=0;b<width;b++) {
                    require(s.overworld().getBestNeighborSignal(grid.at(0,b).above())==0,"ligne désélectionnée");
                    s.overworld().setBlockAndUpdate(grid.at(0,b).below().south(),Blocks.AIR.defaultBlockState());
                    s.overworld().updateNeighborsAt(grid.at(0,b).below(),Blocks.LEVER);
                }
            });
            game.waitTicks(10);
        }
        server.runOnServer(_->writer.undo());
        var undo=await(game,access,Phase.RESTORE_PREVIEW);
        server.runOnServer(_->writer.confirm(undo.token()));
        await(game,access,Phase.RESTORED);
        server.runOnServer(s->{
            for(var cell:grid.plan(image)) require(s.overworld().getBlockState(cell.pos()).isAir(),"torche résiduelle");
        });
    }

    static void play(ClientGameTestContext game,TestServerContext server) {
        mirror(game,server,false);
    }

    static void mirror(ClientGameTestContext game,TestServerContext server,boolean variants) {
        server.runCommand("tp @a 0.5 91 3.5 180 40");
        game.waitTicks(10);
        server.runCommand("fill -5 90 -4 5 90 6 smooth_stone");
        server.runCommand("fill -5 91 -4 5 95 6 air");
        server.runCommand("tp @a 0.5 91 3.5 180 40");
        server.runCommand("setblock 2 91 2 repeater[facing=east,delay=3]");
        server.runCommand("setblock -2 91 2 purple_wool");
        server.runCommand("setblock 2 92 0 orange_stained_glass");
        server.runCommand(variants?"setblock 1 91 0 red_wool":"setblock 1 91 0 purple_wool");
        server.runCommand(variants?"setblock -1 91 0 blue_wool":"setblock -1 91 0 purple_wool");
        server.runCommand("setblock 0 91 -1 repeater[facing=south]");
        server.runCommand("fill -2 91 -1 -2 91 0 redstone_wire");
        server.runCommand("fill 2 91 -1 2 91 0 redstone_wire");
        game.waitTicks(10);

        var one=Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING,Direction.EAST)
                .setValue(RepeaterBlock.DELAY,3);
        var zero=Blocks.WOOL.pick(DyeColor.PURPLE).defaultBlockState();
        var grid=new RomGrid(EAST,EAST.above(2),EAST.south(2),1,2,false,false,
                new MirrorLayout(Direction.WEST,16,8,false));
        var memory=new RomMemory("Miroir",grid,new BlockPos(2,91,2),new BlockPos(-2,91,2),one,zero);
        var image=variants?Assembler.assemble("1\nSET 1\nCLR 0","SET\nCLR"):Assembler.assemble("1\nSET 1","SET\nSET");
        var access=server.computeOnServer(s->new RomAccess(s,s.getPlayerList().getPlayers().getFirst().getUUID(),
                Level.OVERWORLD,Permissions.revision()));
        var writer=server.computeOnServer(_->RomWriter.session(access));

        server.runCommand("setblock 0 91 0 redstone_wire[north=side,south=side]");
        server.runCommand("setblock 3 91 0 redstone_block");
        game.waitTicks(16);
        server.runOnServer(_->writer.prepareConnected(memory,image,0,false,()->true));
        var preview=await(game,access,Phase.PREVIEW);
        server.runOnServer(s->{
            if (variants) {
                require(preview.changes()==1 && s.overworld().getBlockState(EAST).is(Blocks.WOOL.pick(DyeColor.RED)),"teinte avant pose");
            } else require(s.overworld().getBlockState(EAST)==zero,"pose anticipée");
            writer.confirm(preview.token());
        });
        await(game,access,Phase.DONE);
        game.waitTicks(10);
        if (variants) {
            server.runOnServer(s->{
                require(s.overworld().getBlockState(EAST).is(Blocks.REPEATER),"écriture refusée");
                require(s.overworld().getBlockState(WEST).is(Blocks.WOOL.pick(DyeColor.BLUE)),"zéro recoloré");
                writer.undo();
            });
            var restore=await(game,access,Phase.RESTORE_PREVIEW);
            server.runOnServer(_->writer.confirm(restore.token()));
            await(game,access,Phase.RESTORED);
            server.runOnServer(s->require(s.overworld().getBlockState(EAST).is(Blocks.WOOL.pick(DyeColor.RED)),"couleur perdue"));
            return;
        }
        var off=Assembler.assemble("1\nCLR 0","CLR");
        server.runOnServer(s->{
            require(s.overworld().getBlockState(EAST).getValue(RepeaterBlock.POWERED),"sortie inactive");
            writer.prepareConnected(memory,off,0,true,()->true);
        });
        var word=await(game,access,Phase.PREVIEW);
        server.runOnServer(_->writer.confirm(word.token()));
        await(game,access,Phase.DONE);
        server.runOnServer(s->{
            require(s.overworld().getBlockState(EAST)==zero,"mot ciblé");
            require(s.overworld().getBlockState(WEST).is(Blocks.REPEATER),"mot voisin");
            writer.undo();
        });
        var undo=await(game,access,Phase.RESTORE_PREVIEW);
        server.runOnServer(_->writer.confirm(undo.token()));
        await(game,access,Phase.RESTORED);
        game.waitTicks(10);
        server.runOnServer(s->require(s.overworld().getBlockState(EAST).getValue(RepeaterBlock.POWERED),"restauration"));
    }
}
