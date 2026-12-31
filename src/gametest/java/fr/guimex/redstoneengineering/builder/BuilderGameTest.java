package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.BuilderServer.Request;
import fr.guimex.redstoneengineering.builder.BuilderServer.Tool;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class BuilderGameTest {
    private static final @NonNull BlockPos A = new BlockPos(2, 2, 2);

    private static Request request(GameTestHelper test, Tool tool) {
        return new Request(Objects.requireNonNull(UUID.randomUUID()), test.getLevel().dimension(), A, A.east(), tool,
                Direction.EAST, 3, true, DyeColor.RED, 2, true);
    }

    @GameTest
    public void slicedCreationKeepsTheSameRecord(GameTestHelper test) {
        var config=new BusPlanner.Config(1,32,BusPlanner.Layout.RIGHT,BusPlanner.Layout.RIGHT,2,2,
                BusPlanner.Mode.AUTO,true,true,true,new BusPlanner.Finish(BusPlanner.Material.WOOL,DyeColor.BLUE),
                java.util.Map.of(),null,null,false);
        var r=new Request(Objects.requireNonNull(UUID.randomUUID()),test.getLevel().dimension(),A,A.east(64),
                Tool.BUS,Direction.EAST,1,false,DyeColor.BLUE,1,true,null,null,"",new BuilderServer.Options(0,0,null,null,config));
        var edits=new ArrayList<BuilderServer.Edit>();
        var air=Objects.requireNonNull(Blocks.AIR.defaultBlockState());
        var wire=Objects.requireNonNull(Blocks.REDSTONE_WIRE.defaultBlockState());
        var stone=Objects.requireNonNull(Blocks.STONE.defaultBlockState());
        for(int i=0;i<65;i++) edits.add(new BuilderServer.Edit(Objects.requireNonNull(A.east(i)),air,wire,stone,false));
        edits.add(new BuilderServer.Edit(A,air,stone,stone,false));
        var creation=new BusLibrary.Creation(r);
        edits.forEach(creation::add);
        var slices=new BusPlanner.Slices(3);
        BusLibrary.Delta result=null;
        while (result==null && slices.steps()<100) result=slices.advance(()->creation.finish(r,slices));
        test.assertTrue(slices.steps()>1 && result!=null && result.equals(BusLibrary.creation(r,edits)),"Grouped state mismatch");
        var existing=new BusLibrary.Creation(r);
        existing.add(new BuilderServer.Edit(A,stone,wire,stone,false));
        test.assertTrue(existing.finish(r,slices)==null,"Existing support cannot become owned");
        test.succeed();
    }

    @GameTest
    public void darkDustBetweenRepeaters(GameTestHelper test) {
        for(int x=-2;x<=2;x++) {
            var p=A.east(x);
            test.setBlock(p.below(),Blocks.STONE);
            test.setBlock(p,Math.abs(x)==2?Objects.requireNonNull(Blocks.REPEATER.defaultBlockState()
                    .setValue(RepeaterBlock.FACING,Direction.WEST)):Blocks.REDSTONE_WIRE.defaultBlockState());
        }
        var port=Objects.requireNonNull(test.absolutePos(A));
        var input=new PortTrace(test.getLevel(),port,Direction.WEST,true,java.util.Map.of());
        var output=new PortTrace(test.getLevel(),port,Direction.EAST,false,java.util.Map.of());
        test.assertTrue(input.input()==14 && !input.active(),"A éteint, une perte depuis le relais");
        test.assertTrue(output.minimum()==2,"Une perte avant le relais aval");
        test.setBlock(A.west(),Objects.requireNonNull(Blocks.REPEATER.defaultBlockState()
                .setValue(RepeaterBlock.FACING,Direction.EAST)));
        var reversed=new PortTrace(test.getLevel(),port,Direction.WEST,true,java.util.Map.of());
        test.assertTrue(reversed.input()==0,"Relais à contre-sens");
        test.succeed();
    }

    @GameTest
    public void tapBetweenDiodes(GameTestHelper test) {
        var port=Objects.requireNonNull(test.absolutePos(A));
        for (var dir:Direction.Plane.HORIZONTAL) {
            var flow=Objects.requireNonNull(dir);
            for (int i=-2;i<=2;i++) {
                var p=A.relative(flow,i);
                test.setBlock(p.below(),Blocks.STONE);
                test.setBlock(p,Math.abs(i)==2?Objects.requireNonNull(Blocks.REPEATER.defaultBlockState()
                        .<Direction,Direction>setValue(RepeaterBlock.FACING,flow.getOpposite())):Blocks.REDSTONE_WIRE.defaultBlockState());
            }
            var side=Objects.requireNonNull(flow.getClockWise());
            var trace=new PortTrace(test.getLevel(),port,side,true,java.util.Map.of());
            test.assertTrue(trace.input()==14 && !trace.assumed(),"Side tap "+flow);
            test.setBlock(A.relative(flow,-2),Blocks.AIR);
            var unpowered=new PortTrace(test.getLevel(),port,side,true,java.util.Map.of());
            test.assertTrue(unpowered.input()==0,"Receiver alone "+flow);
            for(int i=-2;i<=2;i++) test.setBlock(A.relative(flow,i),Blocks.AIR);
        }
        test.succeed();
    }

    @GameTest
    public void dedicatedServerCannotPreviewOrCommit(GameTestHelper test) {
        test.setBlock(A.below(), Blocks.STONE);
        var request = request(test, Tool.DUST);
        var server = test.getLevel().getServer();
        test.assertTrue(!BuilderServer.grantsLab(server, request.owner(), request.dimension()), "Laboratoire réservé au solo.");
        boolean refused=false;
        try {
            RomWriter.session(new RomAccess(server,request.owner(),request.dimension(),
                    fr.guimex.redstoneengineering.core.Permissions.revision()));
        } catch (IllegalArgumentException ex) { refused="rights".equals(ex.getMessage()); }
        test.assertTrue(refused, "Aucune transaction ROM sur un serveur dédié.");
        test.assertTrue(BuilderServer.run(server, request, 0).token() == 0, "Pas de jeton hors solo.");
        test.assertTrue(BuilderServer.run(server, request, 42).token() == 0, "Pas de validation sans droit.");
        var preset = new BuilderServer.Preset(request.owner(), request.dimension(), true, 3, true, true,
                Direction.NORTH, false, fr.guimex.redstoneengineering.core.Permissions.revision());
        test.assertTrue(BuilderServer.configure(server, preset) == 0, "Pas de réglage automatique hors solo.");
        test.assertBlockPresent(Blocks.AIR, A);
        test.succeed();
    }

    @GameTest
    public void mirrorChecksBothInputsButNeverWritesOnDedicated(GameTestHelper test) {
        var center=A.east();
        for (int dx=-2;dx<=2;dx++) test.setBlock(center.offset(dx,-1,0),Blocks.STONE);
        test.setBlock(center.north(),Blocks.TARGET);
        test.setBlock(center.east(),Blocks.GLASS);
        test.setBlock(center.west(),Blocks.GLASS);
        test.setBlock(center,Blocks.REDSTONE_WIRE);
        test.setBlock(center.east(2),Blocks.REDSTONE_WIRE);
        test.setBlock(center.west(2),Blocks.REDSTONE_WIRE);
        var player=(ServerPlayer)test.makeMockServerPlayer(GameType.CREATIVE);
        var origin=test.absolutePos(center.east());
        player.setPos(origin.getX()+0.5,origin.getY(),origin.getZ()+2.5);
        var grid=new RomGrid(origin,origin.above(2),origin.south(2),1,2,false,false,
                new MirrorLayout(Direction.WEST,16,8,false));
        var memory=new RomMemory("Miroir",grid,origin.south(),origin.north(),
                Blocks.REPEATER.defaultBlockState(),Blocks.GLASS.defaultBlockState());
        var cell=new RomGrid.Cell(0,0,origin,true);
        var support=Blocks.STONE.defaultBlockState().toString();
        var target=memory.state(cell);
        test.assertTrue(target.getValue(RepeaterBlock.FACING)==Direction.EAST,"Sortie vers la cible centrale.");
        RomSafety.check(player,memory,cell,memory.zero(),target,support);
        boolean forbidden=false;
        try {
            RomSafety.apply(player,memory,cell,memory.zero(),target,support);
        } catch (IllegalArgumentException ex) { forbidden="rights".equals(ex.getMessage()); }
        test.assertTrue(forbidden,"Écriture miroir réservée au solo.");
        test.setBlock(center.west(2),Blocks.AIR);
        boolean refused=false;
        try {
            RomSafety.check(player,memory,cell,memory.zero(),target,support);
        } catch (IllegalArgumentException ex) { refused="unsafe".equals(ex.getMessage()); }
        test.assertTrue(refused,"La poudre d'entrée de l'autre moitié est obligatoire.");
        test.assertBlockPresent(Blocks.GLASS,center.east());
        test.assertBlockPresent(Blocks.GLASS,center.west());
        test.assertBlockPresent(Blocks.REDSTONE_WIRE,center);
        test.succeed();
    }

    @GameTest
    public void removalOnlyTargetsDustInMixedSelection(GameTestHelper test) {
        var level = test.getLevel();
        var request = request(test, Tool.REMOVE);
        var positions = new ArrayList<@NonNull BlockPos>();
        for (var pos : BlockPos.betweenClosed(A.west(), A.east().south())) {
            test.setBlock(pos.below(), Blocks.STONE);
            positions.add(test.absolutePos(pos.immutable()).immutable());
        }
        test.setBlock(A.west(), Blocks.REDSTONE_WIRE);
        test.setBlock(A, Objects.requireNonNull(Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.DELAY, 3)));
        test.setBlock(A.east(), Blocks.REDSTONE_WIRE);
        test.setBlock(A.south(), Blocks.COMPARATOR);
        test.setBlock(A.south().east(), Objects.requireNonNull(Blocks.WOOL.blue()));
        test.setBlock(A.north().below(), Blocks.STONE);
        test.setBlock(A.north(), Blocks.REDSTONE_WIRE);
        var outside = test.getBlockState(A.north());
        var before = positions.stream().map(level::getBlockState).toList();
        var removal = BuilderServer.removal(level, request, positions, _ -> true);
        test.assertTrue(removal.ready() && removal.kept()==4 && removal.conflicts()==0, "Deux fils, quatre cases intactes.");
        test.assertTrue(removal.report(request).equals("Fils à retirer 2 · cases conservées 4 · conflits 0. "),
                "L’aperçu doit compter les cibles, les cases épargnées et les conflits.");
        test.assertTrue(removal.edits().stream().map(edit -> edit.pos()).toList()
                .equals(List.of(test.absolutePos(A.west()), test.absolutePos(A.east()))), "Uniquement les deux fils sélectionnés.");
        for (var edit : removal.edits()) {
            test.assertTrue(edit.before()==level.getBlockState(edit.pos()) && edit.before().is(Blocks.REDSTONE_WIRE)
                    && edit.after().isAir() && edit.support().is(Blocks.STONE), "État initial et support pour Annuler.");
        }
        var hidden = test.absolutePos(A.south());
        var blocked = BuilderServer.removal(level, request, positions, pos -> !pos.equals(hidden));
        test.assertTrue(!blocked.ready() && blocked.conflicts()==1 && blocked.kept()==3,
                "Une case inaccessible interdit toute l’opération, même hors des fils.");
        var empty = BuilderServer.removal(level, request, List.of(test.absolutePos(A), hidden), _ -> true);
        test.assertTrue(!empty.ready() && empty.edits().isEmpty() && empty.kept()==2 && empty.conflicts()==0,
                "Sans fil, aucun jeton ni conflit.");
        boolean tooLarge = false;
        try {
            BuilderServer.removal(level, request, Collections.nCopies(129, hidden), _ -> {
                throw new AssertionError("Une sélection surdimensionnée doit être refusée avant le parcours.");
            });
        } catch (IllegalArgumentException ex) {
            tooLarge = "limit".equals(ex.getMessage());
        }
        test.assertTrue(tooLarge, "Le plafond de 128 cases s’applique avant le filtrage des fils.");
        test.assertTrue(before.equals(positions.stream().map(level::getBlockState).toList())
                && outside==test.getBlockState(A.north()), "L’aperçu n’écrit ni dans la zone ni à côté.");
        test.succeed();
    }

    @GameTest
    public void constrainsSubstitutionsAndPreservesDiodeFacing(GameTestHelper test) {
        var stone = Blocks.STONE.defaultBlockState();
        var wire = Blocks.REDSTONE_WIRE.defaultBlockState();
        test.assertTrue(BuilderServer.transform(request(test, Tool.REMOVE), stone) == null, "Support protégé.");
        test.assertTrue(BuilderServer.transform(request(test, Tool.REMOVE), wire).isAir(), "Seule la poudre est retirée.");
        var repeater = BuilderServer.transform(request(test, Tool.REPEATER), wire);
        test.assertTrue(repeater.getValue(RepeaterBlock.FACING) == Direction.WEST, "Sortie à l'est.");
        for (int i = 0; i < 2; i++) {
            var pos = A.east(i);
            test.setBlock(pos.below(), Blocks.STONE);
            test.setBlock(pos, Objects.requireNonNull(repeater.setValue(RepeaterBlock.DELAY, 1)));
            test.setBlock(pos, Objects.requireNonNull(BuilderServer.transform(request(test, Tool.TUNE), test.getBlockState(pos))));
            test.assertBlockProperty(pos, RepeaterBlock.DELAY, 3);
            test.assertBlockProperty(pos, RepeaterBlock.FACING, Direction.WEST);
        }
        test.assertTrue(BuilderServer.transform(request(test, Tool.TUNE), stone) == stone, "Aucun autre composant.");
        test.assertTrue(BuilderServer.transform(request(test, Tool.COLOR), Blocks.WOOL.blue().defaultBlockState())
                .is(Blocks.WOOL.red()), "La famille de laine est conservée.");
        test.succeed();
    }
}
