package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.lab.Assembler;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class RomBankTest {
    private static final @NonNull BlockPos O=new BlockPos(-11,104,-442);
    private static final @NonNull BlockPos P=new BlockPos(55,76,-90);

    @BeforeAll static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static RomGrid base() {
        return new RomGrid(O,O.above(2),O.south(2),3,2,false,false);
    }

    private static RomGrid.Bank first() {
        return new RomGrid.Bank(O,O.above(2),O.south(2),3,List.of(0,2,7),List.of(0,2,5));
    }

    private static RomGrid banks() {
        return base().withBanks(List.<RomGrid.Bank>of(first(),new RomGrid.Bank(P,P.west(3),P.above(),2,
                List.of(0,3,4),List.of(0,1))));
    }

    @Test void physicalAddressesIncludeNeitherGapsNorTheSpaceBetweenBanks() {
        var g=banks();
        assertTrue(base().banks().isEmpty());
        assertEquals(5,g.capacity());
        assertEquals(15,g.size());
        for(int a=0;a<5;a++) for(int b=0;b<3;b++) {
            var expected=a<3 ? O.south(new int[]{0,2,5}[a]).above(new int[]{0,2,7}[b])
                    : P.above(a-3).west(new int[]{0,3,4}[b]);
            assertEquals(expected,g.at(a,b));
            assertTrue(g.contains(expected));
        }
        assertFalse(g.contains(O.above(4)));
        assertFalse(g.contains(O.south(4)));
        assertFalse(g.contains(P.west(2)));
        assertThrows(UnsupportedOperationException.class,()->g.banks().clear());
        var mapped=g.remap(new int[]{2,0,1},new int[]{4,1,0,3,2});
        assertEquals(P.west(4).above(),mapped.at(0,0));
        assertEquals(O.south(5),mapped.at(4,1));
        var selected=mapped.plan(Assembler.assemble("3\nA 101","A"),4);
        assertEquals(3,selected.size());
        assertTrue(selected.stream().allMatch(c->c.address()==4));
        assertEquals(O.above(7).south(5),selected.getFirst().pos());
    }

    @Test void rejectDuplicateCellsOverflowAndInvalidOffsets() {
        var duplicated=new RomGrid.Bank(O.south(5),O.south(5).west(),O,1,List.of(),List.of());
        assertThrows(IllegalArgumentException.class,()->base().withBanks(List.<RomGrid.Bank>of(first(),duplicated)));
        for(var bad:List.of(List.of(1,2,3),List.of(0,2,2),List.of(0,3,1),List.of(0,-1,2),
                List.of(0,2),List.of(0,2,Integer.MAX_VALUE))) {
            assertThrows(IllegalArgumentException.class,()->base().withBanks(List.<RomGrid.Bank>of(
                    new RomGrid.Bank(O,O.above(2),O.south(),1,bad,List.of()))));
        }
        assertThrows(IllegalArgumentException.class,()->base().withBanks(List.<RomGrid.Bank>of(
                new RomGrid.Bank(O,O.above(),O.south(),3,List.of(),List.of(0,1)))));
        var a=new ArrayList<>(List.of(0,2,6));
        var frozen=base().withBanks(List.<RomGrid.Bank>of(new RomGrid.Bank(O,O.above(2),O,1,a,List.of())));
        a.clear();
        assertEquals(O.above(6),frozen.at(0,2));
    }

    @Test void durableBankLayoutRoundTripsWithWiringAndRefusesTruncation(@TempDir Path root) {
        var grid=banks().remap(new int[]{2,0,1},new int[]{4,1,0,3,2});
        var memory=new RomMemory("Deux banques",grid,O.west(),O.east(),Blocks.GLASS.defaultBlockState(),
                Blocks.STONE.defaultBlockState());
        var encoded=memory.encode();
        assertEquals(memory,RomMemory.decode(encoded));
        assertThrows(IllegalArgumentException.class,()->RomMemory.decode(encoded.substring(0,encoded.length()-1)));
        assertThrows(IllegalArgumentException.class,()->RomMemory.decode(encoded.replace("0,2,7,","0,2,2,")));
        new RomMemory.Catalog(root,"minecraft:overworld").save(memory,false);
        assertEquals(memory,new RomMemory.Catalog(root,"minecraft:overworld").load(memory.name()));
    }

    @Test void selectedAddressUsesInvertedRanksAcrossAnIndependentBank() {
        var reversed=new RomGrid(O,O.above(2),O.south(2),3,2,true,true).withBanks(banks().banks());
        var one=Assembler.assemble("3\nX 011","X");
        assertEquals(List.of(
                new RomGrid.Cell(1,0,P.west(4),false),
                new RomGrid.Cell(1,1,P.west(3),true),
                new RomGrid.Cell(1,2,P,true)),reversed.plan(one,1));
        assertEquals(O,reversed.plan(one,4).getLast().pos());
        assertThrows(IllegalArgumentException.class,()->reversed.plan(Assembler.assemble("3\nX 011","X\nX"),4));
        assertThrows(IllegalArgumentException.class,()->reversed.plan(Assembler.assemble("1\nX 0","X"),1));
    }

    @Test void singleMirroredWordKeepsItsRealAddressWhenUndoIsReloaded(@TempDir Path root) {
        var g=new RomGrid(O,O.above(2),O.south(2),1,1024,false,false,
                new MirrorLayout(Direction.WEST,16,8,true));
        var image=Assembler.assemble("1\nCLR 0","CLR");
        var plan=g.plan(image,512);
        assertEquals(List.of(new RomGrid.Cell(512,0,O.west(2),false)),plan);
        assertEquals(O.west(),g.output(512,0));
        assertEquals(0,g.partner(512));
        assertThrows(IllegalArgumentException.class,()->g.plan(image,1024));
        assertThrows(IllegalArgumentException.class,()->g.plan(image,-1));
        assertThrows(IllegalArgumentException.class,()->g.withBanks(List.of(first())));
        var memory=new RomMemory("Miroir",g,O.north(),O.south(),Blocks.REPEATER.defaultBlockState(),
                Blocks.STONE.defaultBlockState());
        var previous=Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING,Direction.WEST);
        var id=UUID.randomUUID();
        var owner=UUID.randomUUID();
        var journal=new RomArchive(root,"minecraft:overworld",owner);
        var data=new RomArchive.Data(id,memory,image,List.of(previous),List.of("stone"),512);
        assertThrows(IllegalArgumentException.class,()->new RomArchive.Data(id,memory,image,
                List.<BlockState>of(previous),List.of("stone"),0));
        journal.create(data);
        var written=new BitSet();
        written.set(0);
        journal.update(id,new RomArchive.Progress(written,new BitSet(),true));
        var reloaded=new RomArchive(root,"minecraft:overworld",owner);
        var original=reloaded.read(id);
        assertEquals(data,original);
        assertEquals(plan,original.memory().grid().plan(original.image(),original.firstAddress()));
        assertEquals(previous,original.before().getFirst());
        assertEquals(written,reloaded.progress(id).written());
    }
}
