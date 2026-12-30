package fr.guimex.redstoneengineering.gametest;

import fr.guimex.redstoneengineering.builder.MirrorLayout;
import fr.guimex.redstoneengineering.builder.RomAccess;
import fr.guimex.redstoneengineering.builder.RomGrid;
import fr.guimex.redstoneengineering.builder.RomReader;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Objects;

/** Test technique du serveur intégré, sur une paire câblée dans un monde jetable. */
public final class MirrorWriteJourney implements FabricClientGameTest {
    private static final @NonNull BlockPos EAST=new BlockPos(1,91,0), WEST=new BlockPos(-1,91,0);

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            int initial=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                play(game,world.getServer());
                mixedPanel(game,world.getServer());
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

    private static void mixedPanel(ClientGameTestContext game,TestServerContext server) {
        server.runCommand("fill -5 91 -4 5 95 6 air");
        server.runCommand("tp @a 0.5 92 2.5 180 65");
        for (int z:new int[]{0,2,4}) {
            for(int x:new int[]{-2,0,2}) server.runCommand("setblock "+x+" 91 "+z+" redstone_wire");
            for(int x:new int[]{-1,1}) server.runCommand("setblock "+x+" 91 "+z+
                    (z==2?" purple_wool":" repeater[facing="+(x<0?"west":"east")+",delay=3]"));
        }
        server.runCommand("setblock 2 91 3 repeater[facing=north,delay=3]");
        server.runCommand("setblock -2 91 3 purple_wool");
        game.waitTicks(12);
        var access=server.computeOnServer(s->new RomAccess(s,s.getPlayerList().getPlayers().getFirst().getUUID(),
                Level.OVERWORLD,Permissions.revision()));
        var writer=server.computeOnServer(_->RomWriter.session(access));
        var left=new BlockPos(-1,91,2);
        var right=left.east(2);
        var wool=Blocks.WOOL.pick(DyeColor.PURPLE).defaultBlockState();
        server.runOnServer(s->{
            var grid=fr.guimex.redstoneengineering.builder.RomDetector.classic(access,left,2,3);
            require(grid.width()==2 && grid.capacity()==3 && !grid.wiring().inputs().isEmpty(),"panneau");
            var sample=new BlockPos(2,91,3);
            var memory=new RomMemory("Panel",grid,sample,new BlockPos(-2,91,3),s.overworld().getBlockState(sample),wool);
            writer.prepareAt(memory,Assembler.assemble("2\nSET 11","SET"),1,()->true);
        });
        var preview=await(game,access,Phase.PREVIEW);
        require(preview.changes()==2,"projection");
        server.runOnServer(s->{
            require(s.overworld().getBlockState(left)==wool && s.overworld().getBlockState(right)==wool,"avant confirmation");
            writer.confirm(preview.token());
        });
        await(game,access,Phase.DONE);
        server.runOnServer(s->{
            for(var p:List.of(left,right)) {
                var state=s.overworld().getBlockState(p);
                require(state.is(Blocks.REPEATER) && state.getValue(RepeaterBlock.DELAY)==3
                        && state.getValue(RepeaterBlock.FACING)==(p.equals(left)?Direction.WEST:Direction.EAST),"sens");
            }
            writer.undo();
        });
        var undo=await(game,access,Phase.RESTORE_PREVIEW);
        server.runOnServer(_->writer.confirm(undo.token()));
        await(game,access,Phase.RESTORED);
        server.runOnServer(s->require(s.overworld().getBlockState(left)==wool
                && s.overworld().getBlockState(right)==wool,"restauration du panneau"));
    }

    static void play(ClientGameTestContext game,TestServerContext server) {
        server.runCommand("tp @a 0.5 91 3.5 180 40");
        game.waitTicks(10);
        server.runCommand("fill -5 90 -4 5 90 6 smooth_stone");
        server.runCommand("fill -5 91 -4 5 95 6 air");
        server.runCommand("tp @a 0.5 91 3.5 180 40");
        server.runCommand("setblock 2 91 2 repeater[facing=east,delay=3]");
        server.runCommand("setblock -2 91 2 purple_wool");
        server.runCommand("setblock 2 92 0 purple_stained_glass");
        server.runCommand("setblock 1 91 0 purple_wool");
        server.runCommand("setblock -1 91 0 purple_wool");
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
        var image=Assembler.assemble("1\nSET 1","SET\nSET");
        var access=server.computeOnServer(s->new RomAccess(s,s.getPlayerList().getPlayers().getFirst().getUUID(),
                Level.OVERWORLD,Permissions.revision()));
        var writer=server.computeOnServer(_->RomWriter.session(access));
        server.runOnServer(_->writer.prepare(memory,image,()->true));
        require("unsafe".equals(await(game,access,Phase.STOPPED).issue()),"sortie absente acceptée");

        server.runCommand("setblock 0 91 0 redstone_wire[north=side,south=side]");
        server.runCommand("setblock -1 91 0 repeater[facing=south,delay=3]");
        game.waitTicks(6);
        server.runOnServer(_->writer.prepare(memory,image,()->true));
        await(game,access,Phase.STOPPED);
        server.runOnServer(s->require(writer.mutations().isEmpty() && s.overworld().getBlockState(WEST)
                .getValue(RepeaterBlock.FACING)==Direction.SOUTH,"transport touché"));

        server.runCommand("setblock -1 91 0 purple_wool");
        server.runCommand("setblock 1 91 0 repeater[facing=east,delay=3]");
        server.runCommand("setblock 3 91 0 redstone_block");
        game.waitTicks(16);
        server.runOnServer(_->writer.prepare(memory,image,()->true));
        var active=await(game,access,Phase.STOPPED);
        var diagnostic=Objects.requireNonNull(active.diagnostic());
        require(!active.saved() && !active.resumable() && !active.undoable() && active.token()==0,
                "reprise proposée sans aperçu confirmé");
        require(diagnostic.cell().equals(EAST) && diagnostic.powered() && diagnostic.delay()==3
                && diagnostic.input()==15 && diagnostic.output()==15 && diagnostic.bit()==0,
                "mesure du circuit alimenté "+diagnostic);
        server.runOnServer(s->require(writer.mutations().isEmpty()
                && s.overworld().getBlockState(EAST).getValue(RepeaterBlock.POWERED),"alimentation altérée"));
        server.runCommand("setblock 3 91 0 air");
        game.waitTicks(16);
        server.runCommand("setblock 1 91 0 purple_wool");
        game.waitTicks(6);
        server.runOnServer(_->writer.prepare(memory,image,()->true));
        var preview=await(game,access,Phase.PREVIEW);
        require(preview.changes()==2 && preview.token()!=0,"aperçu");
        server.runCommand("setblock -3 91 0 redstone_block");
        game.waitTicks(6);
        server.runOnServer(_->writer.confirm(preview.token()));
        var blocked=await(game,access,Phase.STOPPED);
        require(blocked.resumable() && !blocked.undoable() && blocked.saved()
                && Objects.requireNonNull(blocked.diagnostic()).opposite()==15,"reprise après confirmation");
        server.runOnServer(s->require(writer.mutations().isEmpty() && s.overworld().getBlockState(EAST)==zero
                && s.overworld().getBlockState(WEST)==zero,"écriture sur entrée opposée active"));

        server.runCommand("setblock -3 91 0 air");
        game.waitTicks(8);
        server.runOnServer(_->writer.resume(blocked));
        await(game,access,Phase.DONE);
        server.runOnServer(_->{
            require(writer.mutations().equals(List.of(EAST,WEST)),"reprise incomplète");
            writer.undo();
        });
        var restore=await(game,access,Phase.RESTORE_PREVIEW);
        server.runOnServer(_->writer.confirm(restore.token()));
        await(game,access,Phase.RESTORED);
        var wires=List.of(EAST.east(),EAST.west(),WEST.west());
        var initial=Objects.requireNonNull(server.computeOnServer(s->wires.stream().map(s.overworld()::getBlockState).toList()));
        server.runOnServer(_->writer.prepare(memory,image,()->true));
        var safe=await(game,access,Phase.PREVIEW);
        server.runOnServer(_->writer.confirm(safe.token()));
        await(game,access,Phase.DONE);
        server.runOnServer(s->{
            var level=s.overworld();
            require(writer.mutations().equals(List.of(EAST,WEST)),"mutation hors grille ou ordre incorrect");
            require(level.getBlockState(EAST)==one && level.getBlockState(WEST)==one.setValue(
                    RepeaterBlock.FACING,Direction.WEST),"entrées opposées, délai 3");
            for (var wire:wires) {
                var state=level.getBlockState(wire);
                require(state.is(Blocks.REDSTONE_WIRE) && state.getValue(BlockStateProperties.POWER)==0,"poudre");
            }
            writer.undo();
        });
        var undo=await(game,access,Phase.RESTORE_PREVIEW);
        server.runOnServer(_->writer.confirm(undo.token()));
        await(game,access,Phase.RESTORED);
        server.runOnServer(s->{
            var level=s.overworld();
            require(level.getBlockState(EAST)==zero && level.getBlockState(WEST)==zero,"restauration");
            require(initial.equals(wires.stream().map(level::getBlockState).toList()),"poudre après restauration");
            require(level.getBlockState(new BlockPos(0,91,-1))==Blocks.REPEATER.defaultBlockState()
                    .setValue(RepeaterBlock.FACING,Direction.SOUTH),"transport modifié");
        });

        server.runCommand("setblock 1 91 0 air");
        game.waitTicks(8);
        server.runOnServer(_->writer.prepare(memory,image,()->true));
        var unknown=await(game,access,Phase.STOPPED);
        require(Objects.requireNonNull(unknown.diagnostic()).airUnknown() && unknown.token()==0,"air non défini");
        for (char value:new char[]{'0','1'}) {
            var explicit=new RomMemory(memory.name(),grid,memory.onePos(),memory.zeroPos(),one,zero,value);
            server.runOnServer(_->writer.prepare(explicit,image,()->true));
            var proposal=await(game,access,Phase.PREVIEW);
            require(proposal.changes()==(value=='0'?2:1),"air compté à tort");
            server.runOnServer(_->writer.confirm(proposal.token()));
            await(game,access,Phase.DONE);
            server.runOnServer(s->{
                require(writer.mutations().equals(value=='0'?List.of(EAST,WEST):List.of(WEST)),
                        "écriture superflue sur l’air");
                require(s.overworld().getBlockState(EAST)==(value=='0'?one:Blocks.AIR.defaultBlockState()),
                        "valeur physique de l’air");
                writer.undo();
            });
            var rollback=await(game,access,Phase.RESTORE_PREVIEW);
            server.runOnServer(_->writer.confirm(rollback.token()));
            await(game,access,Phase.RESTORED);
            server.runOnServer(s->require(s.overworld().getBlockState(EAST).isAir()
                    && s.overworld().getBlockState(WEST)==zero,"restauration exacte de l’air"));
        }
        server.runCommand("setblock 1 91 0 purple_wool");

        // Les fils de cette seconde paire remplacent les anciens exemples.
        server.runCommand("setblock 5 91 0 repeater[facing=east,delay=3]");
        server.runCommand("setblock -5 91 0 purple_wool");
        server.runCommand("fill 0 91 1 0 91 2 redstone_wire");
        server.runCommand("setblock 2 91 2 redstone_wire");
        server.runCommand("setblock -2 91 2 redstone_wire");
        game.waitTicks(6);
        server.runOnServer(_ -> {
            try {
                RomReader.detect(access,EAST);
                throw new AssertionError("Dimensions inventées à partir de fils sans décodeur");
            } catch (IllegalArgumentException ex) { require("uncertain".equals(ex.getMessage()),"repères requis"); }
            var pair=new RomMemory("Paire",grid,EAST.east(4),WEST.west(4),one,zero);
            var manual=new RomReader(access,pair,true).scan();
            require(manual.observed()==2 && manual.words().equals(List.of("0","0")),"paire manuelle à portée");
            var larger=new RomGrid(EAST,EAST.above(2),EAST.south(2),4,4,true,false,
                    new MirrorLayout(Direction.WEST,1,2,false));
            var model=new RomMemory("Test",larger,EAST.east(4),WEST.west(4),one,zero);
            var batch=new RomReader(access,model,true).scan();
            require(batch.observed()==16 && batch.anomalies()>0 && batch.words().getFirst().equals("???0"),
                    "anomalie dans la grille explicite");
            var first=new RomReader(access,model).scan();
            require(first.observed()<16 && first.unknown()>0,"portée des lectures");
        });
        server.runCommand("setblock 0 91 1 air");
        game.waitTicks(5);
        server.runOnServer(_ -> {
            try { RomReader.detect(access,EAST); throw new AssertionError("Sortie ambiguë acceptée"); }
            catch (IllegalArgumentException ex) { require("uncertain".equals(ex.getMessage()),"motif ambigu"); }
        });
    }
}
