package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.lab.Assembler;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class RomGridTest {
    private static final @NonNull BlockPos O = new BlockPos(-8,70,12);
    private static final Assembler.Image PROGRAM = Assembler.assemble("4\nLIRE 0 u3\nPOSER 10 u2\nFIN 11 u2",
            "POSER 3\nLIRE 5\nFIN 0\nLIRE 1");

    private static Map<BlockPos,Boolean> planned(RomGrid grid) {
        var cells = grid.plan(PROGRAM);
        var values = new HashMap<BlockPos,Boolean>();
        assertEquals(16,cells.size());
        for (int i = 0; i < cells.size(); i++) {
            var c = cells.get(i);
            assertEquals(i / 4,c.address());
            assertEquals(i % 4,c.index());
            assertTrue(grid.contains(c.pos()));
            assertNull(values.put(c.pos(),c.one()));
        }
        assertThrows(UnsupportedOperationException.class,cells::clear);
        return values;
    }

    @Test void physicalRowsAreIndependentOfTheAddressingCode() {
        var a = new RomGrid(O,O.east(),O.south(),4,4,false,false);
        var b = new RomGrid(O,O.north(),O.east(2),4,4,true,true);
        var first = planned(a);
        var second = planned(b);
        String[] expectedA = {"1011","0101","1100","0001"};
        String[] expectedB = {"1000","0011","1010","1101"};
        for (int z = 0; z < 4; z++) {
            for (int x = 0; x < 4; x++) {
                assertEquals(expectedA[z].charAt(x) == '1',first.get(new BlockPos(-8+x,70,12+z)));
                assertEquals(expectedB[z].charAt(x) == '1',second.get(new BlockPos(-8+2*z,70,12-x)));
                var gap = new BlockPos(-7+2*z,70,12-x);
                assertFalse(b.contains(gap));
                assertFalse(second.containsKey(gap));
            }
        }
        assertFalse(a.contains(O.above()));
        assertFalse(b.contains(O.north(4)));
    }

    @Test void fourIndependentOrdersUseFullCapacityIncludingUnwrittenWords() {
        for (boolean bits : List.of(false,true)) for (boolean words : List.of(false,true)) {
            var grid = new RomGrid(O,O.below(3),O.west(2),4,7,bits,words);
            assertEquals(28,grid.size());
            var values = planned(grid);
            for (int address = 0; address < 7; address++) {
                for (int i = 0; i < 4; i++) {
                    var p = new BlockPos(-8 - 2*(words ? 6-address : address),70 - 3*(bits ? 3-i : i),12);
                    assertEquals(p,grid.at(address,i));
                    assertTrue(grid.contains(p));
                    assertEquals(address < 4,values.containsKey(p));
                    assertFalse(grid.contains(p.above()));
                    assertFalse(grid.contains(p.south()));
                }
            }
        }
    }

    @Test void obliqueAxesNeverAuthorizeTheBoundingBoxOrFractionsOfSteps() {
        var grid = new RomGrid(O,O.offset(-2,1,1),O.offset(1,2,-3),4,3,true,false);
        Set<BlockPos> expected = new HashSet<>();
        for (int bit = 0; bit < 4; bit++) for (int row = 0; row < 3; row++) {
            var pos = O.offset(-2*bit + row,bit + 2*row,bit - 3*row);
            assertEquals(pos,grid.at(row,3-bit));
            assertTrue(expected.add(pos));
        }
        for (int x = -7; x <= 3; x++) for (int y = -1; y <= 8; y++) for (int z = -7; z <= 4; z++) {
            var p = O.offset(x,y,z);
            assertEquals(expected.contains(p),grid.contains(p));
        }
    }

    @Test void singletonAxesIgnoreTheUnusedStepAndMutableReferencesAreFrozen() {
        var point = new BlockPos.MutableBlockPos(-8,70,12);
        var grid = new RomGrid(point,point,point,1,1,true,true);
        point.set(9,9,9);
        assertEquals(O,grid.at(0,0));
        assertEquals(O,grid.bit());
        assertEquals(O,grid.word());
        assertTrue(grid.contains(O));
        assertFalse(grid.contains(O.east()));
        var column = new RomGrid(O,O,O.below(2),1,3,true,true);
        var row = new RomGrid(O,O.north(2),O,3,1,true,true);
        assertEquals(O.below(4),column.at(0,0));
        assertEquals(O.north(4),row.at(0,0));
        assertTrue(column.contains(O.below(2)));
        assertTrue(row.contains(O.north(2)));
        assertFalse(column.contains(O.below()));
        assertFalse(row.contains(O.north()));
    }

    @Test void invalidGeometryAndImageNeverYieldPartialPlans() {
        assertThrows(IllegalArgumentException.class,() -> new RomGrid(O,O,O.east(),2,2,false,false));
        assertThrows(IllegalArgumentException.class,() -> new RomGrid(O,O.west(),O,2,2,false,false));
        assertThrows(IllegalArgumentException.class,() -> new RomGrid(O,O.east(2),O.west(3),3,3,false,false));
        assertThrows(IllegalArgumentException.class,() -> new RomGrid(O,O.offset(1,2,3),O.offset(2,4,6),4,4,true,false));
        for (int n : List.of(Integer.MIN_VALUE,0,4097,Integer.MAX_VALUE)) {
            assertThrows(IllegalArgumentException.class,() -> new RomGrid(O,O.east(),O.south(),n,1,false,false));
            assertThrows(IllegalArgumentException.class,() -> new RomGrid(O,O.east(),O.south(),1,n,false,false));
        }
        var grid = new RomGrid(O,O.east(),O.south(),4,3,false,false);
        assertThrows(IllegalArgumentException.class,() -> grid.plan(PROGRAM));
        assertThrows(IllegalArgumentException.class,() -> grid.plan(Assembler.assemble("1\nA 0","A")));
        assertThrows(IllegalArgumentException.class,() -> grid.at(-1,0));
        assertThrows(IllegalArgumentException.class,() -> grid.at(3,0));
        assertThrows(IllegalArgumentException.class,() -> grid.at(0,-1));
        assertThrows(IllegalArgumentException.class,() -> grid.at(0,4));
    }

    @Test void absoluteWorldExtremaAndBudgetAreCheckedBeforeAllocation() {
        var max = new BlockPos(29_999_999,2031,29_999_999);
        var min = new BlockPos(-30_000_000,-2032,-30_000_000);
        var across = new RomGrid(min,new BlockPos(29_999_999,-2032,-30_000_000),
                new BlockPos(-30_000_000,2031,29_999_999),2,2,false,false);
        assertTrue(across.contains(max));
        assertFalse(across.contains(max.east()));
        assertFalse(across.contains(new BlockPos(Integer.MAX_VALUE,0,Integer.MIN_VALUE)));
        assertThrows(IllegalArgumentException.class,() -> new RomGrid(max,max.east(),max.below(),2,2,false,false));
        assertThrows(IllegalArgumentException.class,() -> new RomGrid(min,min.north(),min.above(),2,2,false,false));
        assertThrows(IllegalArgumentException.class,() -> new RomGrid(min,min.below(),min.east(),2,2,false,false));
        assertThrows(IllegalArgumentException.class,() -> new RomGrid(max,max.above(),max.west(),2,2,false,false));
        // Deux repères licites, mais le dernier sommet sort du monde.
        assertThrows(IllegalArgumentException.class,() -> new RomGrid(max.west(),max,max.below(),
                2,2,false,false));
        assertThrows(IllegalArgumentException.class,() -> new RomGrid(O,max,min,4096,1,false,false));
        assertEquals(65536,new RomGrid(O,O.east(),O.south(),4096,16,false,false).size());
        assertThrows(IllegalArgumentException.class,() -> new RomGrid(O,O.east(),O.south(),4096,17,false,false));
    }
}
