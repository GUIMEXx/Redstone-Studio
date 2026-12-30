package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.lab.Assembler;
import fr.guimex.redstoneengineering.lab.EpisodeFive;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class RomSelectionTest {
    @Test void guidedMarkersKeepSourceLinesOnTheirOwnPhysicalRows() {
        var first=new BlockPos(115,63,-7);
        var image=Assembler.assemble("3\nA 101\nB 010","A\n\nB");
        for (var bit:Direction.values()) for(var word:Direction.values()) {
            if (bit.getAxis()==word.getAxis()) continue;
            var grid=RomSelection.adjacent(first,first.relative(bit,3),first.relative(word,4),3,2);
            for (var cell:grid.plan(image)) {
                assertEquals(first.relative(bit,3*cell.index()).relative(word,4*cell.address()),cell.pos());
                assertEquals(cell.address()==0?1:3,image.words().get(cell.address()).line());
            }
        }
        assertEquals(first,RomSelection.adjacent(first,null,null,1,1).at(0,0));
        assertEquals(first.north(),RomSelection.adjacent(first,null,first.north(),1,2).at(1,0));
        assertEquals(first.above(),RomSelection.adjacent(first,first.above(),null,2,1).at(0,1));
        assertThrows(IllegalArgumentException.class,()->RomSelection.adjacent(first,null,null,4,8));
        assertThrows(IllegalArgumentException.class,()->RomSelection.adjacent(first,first.above(),first.below(),4,8));
    }

    @Test void cornersAcrossOrientationsAndDegenerateAxes() {
        var p=new BlockPos(80,110,-700);
        for (var axis:Direction.Axis.values()) {
            var end=p.offset(6,-6,6);
            var g=RomSelection.corners(p,end,4,4,axis,false);
            assertEquals(p,g.at(0,0));
            assertEquals(end,g.at(3,3));
            assertEquals(end,RomSelection.corners(end,p,4,4,axis,true).at(0,3));
            assertThrows(IllegalArgumentException.class,()->RomSelection.corners(p,end,5,4,axis,false));
        }
        assertEquals(p.east(4),RomSelection.corners(p,p.east(4),1,3,Direction.Axis.Y,false).at(2,0));
    }

    @Test void highAndLowAreSeparateFromAddressOrder() {
        var p=new BlockPos(-11,104,-752);
        var g=new RomGrid(p,p.above(2),p.south(2),16,1024,true,false,new MirrorLayout(Direction.WEST,16,8,true));
        var flipped=RomSelection.weights(g,g.at(513,15),g.at(513,0));
        assertEquals(p,flipped.at(0,0));
        assertEquals(g.at(513,0),flipped.at(513,15));
        assertEquals(g.output(513,0),flipped.output(513,15));
        assertThrows(IllegalArgumentException.class,()->RomSelection.weights(g,p,g.at(1,0)));
        assertSame(g,RomSelection.output(g,g.at(513,0),g.output(513,0)));
        assertThrows(IllegalArgumentException.class,()->RomSelection.output(g,p,p.above()));
        var manual=RomSelection.guide(p,p.above(14),p.south(2),8,4);
        assertEquals(p.west(),RomSelection.output(manual,p,p.west()).output(0,0));
        assertEquals(p.above(14),manual.at(0,7));
    }

    @Test void swapGroupsIncludesDescendingRangesAndRejectsOverlap() {
        int[] in={0,1,2,3,4,5,6,7};
        assertArrayEquals(new int[]{4,5,6,7,0,1,2,3},RomSelection.exchange(in,"7-4","3-0",true));
        assertArrayEquals(new int[]{0,6,5,3,4,2,1,7},RomSelection.exchange(in,"1-2","6-5",false));
        assertThrows(IllegalArgumentException.class,()->RomSelection.exchange(in,"7-4","4-1",true));
        assertThrows(IllegalArgumentException.class,()->RomSelection.exchange(in,"7","1-3",true));
    }

    @Test void bitRoleFollowsTheInstructionProfile() {
        var bits="1000000100001000";
        assertEquals(Assembler.BitRole.OPCODE,Assembler.role(EpisodeFive.PROFILE,bits,15));
        assertEquals(Assembler.BitRole.REGISTER,Assembler.role(EpisodeFive.PROFILE,bits,9));
        assertEquals(Assembler.BitRole.VALUE,Assembler.role(EpisodeFive.PROFILE,bits,3));
        assertEquals(Assembler.BitRole.PADDING,Assembler.role(EpisodeFive.PROFILE,"0111001000000010",6));
        assertEquals(Assembler.BitRole.UNKNOWN,Assembler.role(EpisodeFive.PROFILE,"00?0000000001011",0));
    }

    @Test void padUsesActualProfileAndKeepsSourceUntouched() {
        String profile="4\nNOP 1010\nX 0011";
        var image=Assembler.assemble(profile,"X");
        var padded=RomSelection.fill(image,4,profile);
        assertEquals(1,image.words().size());
        assertEquals("0011",padded.words().getFirst().bits());
        assertEquals("1010",padded.words().getLast().bits());
        assertThrows(IllegalArgumentException.class,()->RomSelection.fill(image,4,"4\nX 0011"));
        assertThrows(IllegalArgumentException.class,()->RomSelection.fill(image,4,EpisodeFive.PROFILE));
    }
}
