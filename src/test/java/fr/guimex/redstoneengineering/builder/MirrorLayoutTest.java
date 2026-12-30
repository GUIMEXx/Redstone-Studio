package fr.guimex.redstoneengineering.builder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import static org.junit.jupiter.api.Assertions.*;

final class MirrorLayoutTest {
    private static final @NonNull BlockPos O=new BlockPos(-11,104,-442);

    @BeforeAll static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static RomGrid cpu(boolean rev) {
        return new RomGrid(O,O.above(2),O.south(2),16,1024,true,rev,
                new MirrorLayout(Direction.WEST,16,8,true));
    }

    @Test void tenAddressLinesAndTwoGroupsOfEight() {
        var g=cpu(false);
        var reversed=cpu(true);
        var cells=new HashSet<BlockPos>();
        assertEquals(O,g.at(0,15));
        assertEquals(new BlockPos(-11,132,-442),g.at(0,2));
        assertEquals(new BlockPos(-18,104,-441),g.at(1,15));
        assertEquals(new BlockPos(-25,104,-442),g.at(2,15));
        assertEquals(new BlockPos(-13,104,-442),g.at(512,15));
        assertEquals(new BlockPos(-118,136,-377),g.at(1023,0));
        for (int a=0;a<1024;a++) for (int bit=0;bit<16;bit++) {
            var p=g.at(a,bit);
            assertTrue(cells.add(p));
            assertEquals(a^512,g.partner(a));
            assertEquals(g.output(a,bit),g.output(g.partner(a),bit));
            assertEquals(p,reversed.at(1023-a,bit));
            assertEquals(bit<8?136-2*bit:134-2*bit,p.getY());
        }
        assertFalse(g.contains(O.west()));
        assertTrue(g.contains(O.west(2)));
    }

    @Test void sameLogicalBitBothDirectionsAndStableArchive() {
        var g=cpu(false);
        var m=new RomMemory("Test",g,O.north(),O.north(2),Blocks.REPEATER.defaultBlockState(),
                Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.PURPLE).defaultBlockState());
        assertEquals(m,RomMemory.decode(m.encode()));
        for (int a:new int[]{0,512}) {
            var s=m.state(new RomGrid.Cell(a,0,g.at(a,0),true));
            assertEquals(a==0?Direction.EAST:Direction.WEST,s.getValue(RepeaterBlock.FACING));
            assertEquals('1',m.logical(a,0,s.setValue(RepeaterBlock.POWERED,true)));
            assertEquals('?',m.logical(a,0,s.setValue(RepeaterBlock.DELAY,2)));
            assertEquals('?',m.logical(g.partner(a),0,s));
            assertEquals('?',m.logical(a,0,Blocks.AIR.defaultBlockState()));
            assertEquals('0',m.logical(a,0,m.zero()));
        }
    }

    @Test void rejectAmbiguityAndRotatePairs() {
        var layout=new MirrorLayout(Direction.SOUTH,1,8,false);
        var grid=new RomGrid(O,O.above(2),O.east(2),4,4,false,false,layout);
        assertEquals(O.south(2),grid.at(1,0));
        assertEquals(O.east(2),grid.at(2,0));
        assertThrows(IllegalArgumentException.class,()->new RomGrid(O,O.above(2),O.south(2),4,4,false,false,layout));
        assertThrows(IllegalArgumentException.class,()->new RomGrid(O,O.above(2),O.east(2),4,3,false,false,layout));
    }

    @Test void threeCyclesKeepPhysicalPositionsUnderAllInversions() {
        int[] bits={1,2,0}, words={2,0,1,3};
        // Deux paires dans le monde, aux profondeurs 0 et 2. La face sud porte le rang impair.
        BlockPos[] bases={O,O.south(2),O.east(2),O.east(2).south(2)};
        var layout=new MirrorLayout(Direction.SOUTH,1,8,false);
        var wired=new RomGrid(O,O.above(2),O.east(2),3,4,false,false,layout).remap(bits,words);
        for (boolean rb:new boolean[]{false,true}) for (boolean rw:new boolean[]{false,true}) {
            var raw=new RomGrid(O,O.above(2),O.east(2),3,4,rb,rw,layout);
            // Inverser le plan enregistré et saisir les rangs physiques après inversion sont deux actions distinctes.
            var reversed=new RomGrid(O,O.above(2),O.east(2),3,4,rb,rw,layout,wired.wiring());
            int[] inputBits=bits.clone(),inputWords=words.clone();
            var grid=raw.remap(inputBits,inputWords);
            inputBits[0]=0;
            inputWords[0]=0;
            for (int a=0;a<4;a++) {
                int physical=words[a];
                assertEquals(physical,grid.physicalWord(a));
                assertEquals(a,grid.logicalWord(physical));
                int pair=grid.partner(a);
                assertEquals(physical^1,words[pair]);
                assertEquals(a,grid.partner(pair));
                assertEquals(pair,reversed.partner(a));
                for (int i=0;i<3;i++) {
                    int row=rw?3-physical:physical;
                    var flipped=bases[row].above(2*(rb?2-bits[i]:bits[i]));
                    assertEquals(flipped,reversed.at(a,i));
                    assertEquals(flipped.relative(row%2==0?Direction.SOUTH:Direction.NORTH),reversed.output(a,i));
                    assertEquals(bits[i],grid.physicalBit(i));
                    assertEquals(i,grid.logicalIndex(bits[i]));
                    var expected=bases[physical].above(2*bits[i]);
                    assertEquals(expected,grid.at(a,i));
                    assertTrue(grid.contains(expected));
                    var center=expected.relative(physical%2==0?Direction.SOUTH:Direction.NORTH);
                    assertEquals(center,grid.output(a,i));
                    assertEquals(center,grid.output(pair,i));
                    assertFalse(grid.contains(center));
                }
            }
        }
    }

    @Test void decoderCycleCrossesTheTwoHalvesAndTheGapBetweenBitGroups() {
        int[] words=java.util.stream.IntStream.range(0,1024).toArray();
        int[] bits=java.util.stream.IntStream.range(0,16).toArray();
        words[0]=512; words[512]=1; words[1]=0;
        bits[0]=8; bits[8]=15; bits[15]=0;
        var grid=cpu(true).remap(bits,words);
        assertEquals(1,grid.partner(0));
        assertEquals(0,grid.partner(1));
        assertEquals(513,grid.partner(512));
        assertEquals(new BlockPos(-13,122,-442),grid.at(0,0));
        assertEquals(new BlockPos(-11,122,-442),grid.at(1,0));
        assertEquals(new BlockPos(-18,136,-441),grid.at(512,8));
        assertEquals(O,grid.at(1,15));
        assertEquals(O.west(),grid.output(0,15));
        var memory=new RomMemory("Cycles",grid,O.north(),O.north(2),Blocks.REPEATER.defaultBlockState(),
                Blocks.STONE.defaultBlockState(),'1');
        assertEquals(memory,RomMemory.decode(memory.encode()));
        for (int address:new int[]{0,1}) {
            var state=memory.state(new RomGrid.Cell(address,0,grid.at(address,0),true));
            assertEquals(address==0?Direction.WEST:Direction.EAST,state.getValue(RepeaterBlock.FACING));
            assertEquals('?',memory.logical(grid.partner(address),0,state));
            assertEquals('1',memory.logical(address,0,Blocks.AIR.defaultBlockState()));
        }
    }

    @Test void invalidPhysicalPermutationsCannotAliasTwoCells() {
        var grid=new RomGrid(O,O.above(2),O.east(2),3,4,false,true,new MirrorLayout(Direction.SOUTH,1,8,false));
        int[] bits={1,2,0}, words={2,0,1,3};
        for (var bad:new int[][]{{0,1},{0,1,1},{0,1,3},{-1,1,2}})
            assertThrows(IllegalArgumentException.class,()->grid.remap(bad,words));
        for (var bad:new int[][]{{0,1,2},{0,1,1,3},{0,1,2,4},{-1,1,2,3}})
            assertThrows(IllegalArgumentException.class,()->grid.remap(bits,bad));
    }
}
