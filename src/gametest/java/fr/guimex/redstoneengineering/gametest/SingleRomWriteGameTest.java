package fr.guimex.redstoneengineering.gametest;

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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.NonNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Transactions techniques sur un vrai serveur intégré. Le serveur dédié refuse toute session d’écriture. */
public final class SingleRomWriteGameTest implements FabricClientGameTest {
    private static final @NonNull BlockPos ONE=new BlockPos(2,91,2), ZERO=new BlockPos(-2,91,2);

    @Override public void runTest(@NonNull ClientGameTestContext game) {
        try (var world=game.worldBuilder().adjustSettings(
                s->s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
            world.getConnection().waitForChunksRender();
            int initial=Permissions.selected();
            try {
                if (!Permissions.allowed(Permissions.Right.BULK)) Permissions.toggle(Permissions.Right.BULK);
                var server=world.getServer();
                server.runCommand("tp @a 0.5 91 3.5 180 40");
                game.waitTicks(10);
                server.runCommand("fill -6 90 -5 10 90 6 smooth_stone");
                server.runCommand("fill -6 91 -5 10 95 6 air");
                server.runCommand("tp @a 0.5 91 3.5 180 40");
                server.runCommand("setblock -2 91 2 stone");
                server.runCommand("setblock 2 91 2 glass");
                server.runCommand("fill 6 91 -2 7 91 0 stone");
                server.runCommand("fill -2 91 -2 2 91 0 stone");
                server.runCommand("setblock 0 91 0 smooth_stone");
                game.waitTicks(8);
                var access=Objects.requireNonNull(server.computeOnServer(s->new RomAccess(s,
                        s.getPlayerList().getPlayers().getFirst().getUUID(),Level.OVERWORLD,Permissions.revision())));
                var writer=Objects.requireNonNull(server.computeOnServer(_->RomWriter.session(access)));
                var first=new BlockPos(7,91,0);
                var second=new BlockPos(-2,91,0);
                var grid=new RomGrid(first,first.north(),first.west(),3,2,false,false)
                        .withBanks(List.<RomGrid.Bank>of(
                                new RomGrid.Bank(first,first.north(),first.west(),2,List.of(),List.of()),
                                new RomGrid.Bank(second,second.east(),second.north(2),2,List.of(0,1,4),List.of())))
                        .remap(new int[]{2,0,1},new int[]{0,1,3,2});
                var memory=new RomMemory("Banques",grid,ONE,ZERO,Blocks.GLASS.defaultBlockState(),
                        Blocks.STONE.defaultBlockState());
                var image=Assembler.assemble("3\nTEST 110","TEST");
                server.runOnServer(_->{
                    rejected(()->writer.prepareAt(memory,image,4,()->true));
                    rejected(()->writer.prepareAt(memory,image,-1,()->true));
                    rejected(()->writer.prepareAt(memory,Assembler.assemble("3\nTEST 110","TEST\nTEST"),0,()->true));
                    require(writer.mutations().isEmpty() && RomWriter.view(access).phase()==Phase.IDLE,"refus");
                });
                var fixture=new Fixture(game,server,access,writer);
                fixture.program(memory,image,3,List.<BlockPos>of(new BlockPos(2,91,0),second,new BlockPos(-1,91,0)),
                        List.<BlockPos>of(new BlockPos(2,91,0),second),Blocks.GLASS.defaultBlockState());

                server.runCommand("fill -4 91 -4 8 91 0 air");
                server.runCommand("setblock 2 91 2 repeater[facing=east,delay=3]");
                server.runCommand("setblock 1 91 0 stone");
                server.runCommand("setblock -1 91 0 stone");
                server.runCommand("setblock 0 91 -1 repeater[facing=south]");
                server.runCommand("fill -2 91 -1 -2 91 0 redstone_wire");
                server.runCommand("fill 2 91 -1 2 91 0 redstone_wire");
                server.runCommand("setblock 0 91 0 redstone_wire[north=side,south=side]");
                game.waitTicks(8);
                var origin=new BlockPos(1,91,0);
                var mirrored=new RomGrid(origin,origin.above(2),origin.south(2),1,1024,true,false,
                        new MirrorLayout(Direction.WEST,16,1,true));
                var one=Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING,Direction.EAST)
                        .setValue(RepeaterBlock.DELAY,3);
                var pair=new RomMemory("Miroir",mirrored,ONE,ZERO,one,Blocks.STONE.defaultBlockState());
                var west=List.<BlockPos>of(new BlockPos(-1,91,0));
                var set=Assembler.assemble("1\nSET 1","SET");
                // Isoler les sélecteurs du terrain généré sous la plateforme.
                server.runCommand("fill -2 66 -4 2 86 1 air");
                fixture.rejectMissingDecoder(pair,set);
                fixture.buildDecoder();
                fixture.program(pair,set,512,west,west,
                        one.setValue(RepeaterBlock.FACING,Direction.WEST));
                fixture.torches();
            } finally {
                if (Permissions.selected()!=initial) Permissions.privateWorld(initial);
            }
        }
    }

    private static void rejected(Runnable action) {
        try { action.run(); }
        catch (IllegalArgumentException ex) {
            require("address".equals(ex.getMessage()),"motif "+ex);
            return;
        }
        throw new AssertionError("Adresse ou taille invalide acceptée");
    }

    private static void require(boolean ok,String message) {
        if (!ok) throw new AssertionError("ROM un mot · "+message);
    }

    private static Map<BlockPos,BlockState> snapshot(ServerLevel level) {
        var result=new HashMap<BlockPos,BlockState>();
        for (var p:BlockPos.betweenClosed(new BlockPos(-3,90,-3),new BlockPos(8,92,3)))
            result.put(p.immutable(),level.getBlockState(p));
        return result;
    }

    private record Fixture(ClientGameTestContext game,TestServerContext server,RomAccess access,RomWriter writer) {
        void rejectMissingDecoder(RomMemory pair,Assembler.Image image) {
            var before=Objects.requireNonNull(server.computeOnServer(s->snapshot(s.overworld())));
            server.runOnServer(_->writer.prepareAt(pair,image,512,()->true));
            var stopped=await(Phase.STOPPED);
            require("origin".equals(stopped.issue()) && stopped.done()==0 && stopped.changes()==0
                    && stopped.token()==0 && stopped.rows().isEmpty(),"décodeur absent "+stopped);
            server.runOnServer(s->require(writer.mutations().isEmpty() && snapshot(s.overworld()).equals(before),
                    "mutation malgré le décodeur absent"));
        }

        void buildDecoder() {
            // Une banque sur 16 (code 0000), ligne 0 sur les deux faces (000000 et 100000).
            // Le sixième sélecteur inverse la face ouest, soit l'adresse 16 × 32 = 512.
            for (int y=67;y<=73;y+=2) {
                server.runCommand("setblock 0 "+(y-1)+" -3 stone");
                server.runCommand("setblock 0 "+y+" -3 repeater[facing=north]");
            }
            for (int y=75;y<=85;y+=2) {
                server.runCommand("setblock 1 "+(y-1)+" 0 stone");
                server.runCommand("setblock 1 "+y+" 0 repeater[facing=west]");
                if (y<85) {
                    server.runCommand("setblock -1 "+(y-1)+" 0 stone");
                    server.runCommand("setblock -1 "+y+" 0 repeater[facing=east]");
                }
            }
            server.runCommand("setblock 0 85 0 stone");
            server.runCommand("setblock -1 85 0 redstone_wall_torch[facing=west]");
            game.waitTicks(8);
        }

        void torches() {
            server.runCommand("fill -4 91 -4 4 93 2 air");
            server.runCommand("setblock 2 91 2 redstone_torch");
            game.waitTicks(8);
            var origin=new BlockPos(0,91,0);
            var grid=new RomGrid(origin,origin,origin,1,1,false,false);
            var cells=List.<BlockPos>of(origin);
            var floor=Blocks.REDSTONE_TORCH.defaultBlockState();
            var air=Blocks.AIR.defaultBlockState();
            var standing=new RomMemory("Sol",grid,ONE,ZERO,floor,air);
            var on=Assembler.assemble("1\nSET 1","SET");
            program(standing,on,0,cells,cells,floor);
            server.runCommand("setblock 2 91 1 stone");
            server.runCommand("setblock 2 91 2 redstone_wall_torch[facing=south]");
            var wall=Blocks.REDSTONE_WALL_TORCH.defaultBlockState().setValue(
                    BlockStateProperties.HORIZONTAL_FACING,Direction.SOUTH);
            var mounted=new RomMemory("Mur",grid,ONE,ZERO,wall,air);
            game.waitTicks(8);
            server.runOnServer(_->writer.prepareAt(mounted,on,0,()->true));
            require("support".equals(await(Phase.STOPPED).issue()),"paroi absente");
            server.runCommand("setblock 0 91 -1 stone");
            server.runCommand("setblock 0 91 -2 redstone_block");
            game.waitTicks(6);
            server.runOnServer(_->writer.prepareAt(mounted,on,0,()->true));
            require("unsafe".equals(await(Phase.STOPPED).issue()),"paroi alimentée");
            server.runCommand("setblock 0 91 -2 air");
            server.runCommand("setblock 1 91 0 repeater[facing=west]");
            game.waitTicks(6);
            server.runOnServer(_->writer.prepareAt(mounted,on,0,()->true));
            require("unsafe".equals(await(Phase.STOPPED).issue()),"répéteur voisin");
            server.runCommand("setblock 1 91 0 air");
            game.waitTicks(6);
            program(mounted,on,0,cells,cells,wall);
            server.runCommand("setblock 0 91 0 redstone_wall_torch[facing=south]");
            game.waitTicks(6);
            program(mounted,Assembler.assemble("1\nCLR 0","CLR"),0,cells,cells,air);
            server.runCommand("setblock 0 91 0 air");
            game.waitTicks(6);
            server.runOnServer(_->writer.prepareAt(mounted,on,0,()->true));
            var preview=await(Phase.PREVIEW);
            server.runCommand("setblock 0 91 -1 smooth_stone");
            server.runOnServer(_->writer.confirm(preview.token()));
            require("support".equals(await(Phase.STOPPED).issue()),"paroi modifiée après aperçu");
            server.runOnServer(s->require(writer.mutations().isEmpty() && s.overworld().getBlockState(origin).isAir(),
                    "pose malgré un changement de paroi"));
        }

        private RomWriter.View await(Phase expected) {
            for(int i=0;i<60;i++) {
                var view=RomWriter.view(access);
                if (view.phase()==expected) return view;
                if (view.phase()==Phase.STOPPED) break;
                game.waitTicks(2);
            }
            throw new AssertionError("Phase attendue "+expected+", obtenu "+RomWriter.view(access));
        }

        void program(RomMemory memory,Assembler.Image image,int address,List<BlockPos> positions,
                     List<BlockPos> changes,BlockState target) {
            var initial=Objects.requireNonNull(server.computeOnServer(s->snapshot(s.overworld())));
            server.runOnServer(_->writer.prepareAt(memory,image,address,()->true));
            var preview=await(Phase.PREVIEW);
            require(preview.token()!=0 && preview.changes()==changes.size(),"jeton et changements");
            require(preview.rows().stream().allMatch(row->row.address()==address)
                    && preview.rows().stream().map(row->row.pos()).toList().equals(positions),"positions "+preview);
            server.runOnServer(s->{
                require(snapshot(s.overworld()).equals(initial),"mutation avant confirmation");
                writer.confirm(preview.token());
            });
            await(Phase.DONE);
            server.runOnServer(s->{
                require(writer.mutations().equals(changes),"mutations directes "+writer.mutations());
                var expected=new HashMap<>(initial);
                for(var pos:changes) expected.put(pos,target);
                var actual=snapshot(s.overworld());
                for(var entry:expected.entrySet()) {
                    var p=entry.getKey();
                    var state=actual.get(p);
                    // La forme des poudres peut s'adapter au répéteur par les mises à jour vanilla.
                    if (entry.getValue().is(Blocks.REDSTONE_WIRE))
                        require(state.is(Blocks.REDSTONE_WIRE) && state.getValue(
                                net.minecraft.world.level.block.state.properties.BlockStateProperties.POWER)==0,"poudre "+p);
                    else require(state==entry.getValue(),"état inattendu en "+p+" : "+state);
                }
                writer.previous();
                writer.undo();
            });
            var undo=await(Phase.RESTORE_PREVIEW);
            require(undo.rows().stream().allMatch(row->row.address()==address)
                    && undo.rows().stream().map(row->row.pos()).toList().equals(changes),"archive "+undo);
            server.runOnServer(_->writer.confirm(undo.token()));
            await(Phase.RESTORED);
            server.runOnServer(s->require(snapshot(s.overworld()).equals(initial),"restauration incomplète"));
        }
    }
}
