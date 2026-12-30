package fr.guimex.redstoneengineering.builder;

import static java.util.Objects.requireNonNull;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

final class RomDetectorTest {
    @BeforeAll static void vanilla() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final Map<BlockPos,BlockState> scene=new HashMap<>();
    private final RomDetector detector=new RomDetector(p -> scene.getOrDefault(p,Blocks.AIR.defaultBlockState()));

    private void decoder(@NonNull BlockPos origin,@NonNull Direction toward,int code,int bits) {
        for (int i=0;i<bits;i++) {
            boolean invert=(code&(1<<i))!=0;
            var state=(invert?Blocks.REDSTONE_WALL_TORCH:Blocks.REPEATER).defaultBlockState();
            scene.put(origin.above(2*i),state.<Direction,Direction>setValue(BlockStateProperties.HORIZONTAL_FACING,
                    invert?toward.getOpposite():toward));
        }
    }

    /** Coordonnées de référence directement dérivées des colonnes de laine et des trois bus. */
    private BlockPos pair(@NonNull BlockPos origin,@NonNull Direction inward,@NonNull Direction step,int bank,int row) {
        var base=origin.relative(inward,1+7*bank);
        var center=base.relative(step,2*row+(row<16?bank%2:4-bank%2));
        decoder(base.relative(step,-3).below(24),step.getOpposite(),bank,4);
        decoder(center.relative(inward,-1).below(16),inward,row,6);
        decoder(center.relative(inward).below(16),inward.getOpposite(),row+32,6);
        for (int y:new int[]{0,2,4,6,8,10,12,14,18,20,22,24,26,28,30,32}) {
            for (int d:new int[]{-2,0,2})
                scene.put(center.relative(inward,d).above(y),Blocks.REDSTONE_WIRE.defaultBlockState());
            for (int d:new int[]{-1,1})
                scene.put(center.relative(inward,d).above(y),Blocks.WOOL.pick(DyeColor.PURPLE).defaultBlockState());
        }
        return center;
    }

    @Test void dimensionsComeFromTheSelectorAndObservedOutputLayers() {
        var origin=new BlockPos(73,121,-39);
        var center=Objects.requireNonNull(pair(origin,Direction.EAST,Direction.NORTH,0,0));
        var selector=center.relative(Direction.SOUTH,3).below(24);
        scene.remove(selector.above(4));
        scene.remove(selector.above(6));
        for (int y=8;y<=32;y+=2) scene.remove(center.above(y));
        var detected=detector.cpu(center.above(6));
        assertEquals(4,detected.width());
        assertEquals(256,detected.capacity());
        assertEquals(origin,detected.origin());
        assertEquals(4,requireNonNull(detected.layout()).banks());
        scene.remove(selector);
        assertThrows(IllegalArgumentException.class,()->detector.cpu(center));
    }

    @Test void anySideHeightAndOutputRecoverSameOriginAcrossRotationsAndReflections() {
        for (var axis:Direction.Plane.HORIZONTAL) {
            var toward=Objects.requireNonNull(axis);
            for (var d:List.of(toward.getClockWise(),toward.getCounterClockWise())) {
                var step=Objects.requireNonNull(d);
                var origin=new BlockPos(37,114,-61);
                var expected=new RomGrid(origin,origin.above(2),origin.relative(step,2),16,1024,true,false,
                        new MirrorLayout(toward,16,8,true));
                for (int bank:new int[]{0,1,14,15}) for (int row:new int[]{0,15,16,31}) {
                    scene.clear();
                    var mid=Objects.requireNonNull(pair(origin,toward,step,bank,row));
                    for (int y:new int[]{0,14,18,32}) for (int offset=-1;offset<=1;offset++) {
                        var hit=mid.above(y).relative(toward,offset);
                        assertEquals(expected,detector.cpu(hit));
                        if (offset!=0) assertEquals(hit,expected.at(bank+16*row+(offset>0?512:0),
                                15-y/2+(y>14?1:0)));
                    }
                }
            }
        }
    }

    @Test void wrongLayerAndCorruptOrUnloadedDecoderDoNotSupplyAFalseStart() {
        var start=new BlockPos(-21,88,43);
        var center=Objects.requireNonNull(pair(start,Direction.WEST,Direction.SOUTH,0,0));
        assertThrows(IllegalArgumentException.class,()->detector.cpu(start.above()));
        assertThrows(IllegalArgumentException.class,()->detector.cpu(center.east(2)));
        var key=start.below(16);
        var original=scene.remove(key);
        assertThrows(IllegalArgumentException.class,()->detector.cpu(start));
        scene.put(key,null);
        assertEquals("unloaded",assertThrows(IllegalArgumentException.class,()->detector.cpu(start)).getMessage());
        scene.put(key,original);
        scene.remove(start.above(28));
        assertEquals(start,detector.cpu(start.above(28)).origin());
    }

    @Test void correctionRecognizesOneBlockOrOneStoreyAndRejectsAnUnrelatedClick() {
        var origin=new BlockPos(37,114,-61);
        var center=Objects.requireNonNull(pair(origin,Direction.WEST,Direction.SOUTH,15,28));
        var top=center.east().above(32);
        var expected=detector.cpu(top);
        int size=scene.size();
        for (var hit:List.of(top,top.above(),top.above(2),top.east(),top.north(),center.above(16)))
            assertEquals(expected,detector.nearby(Objects.requireNonNull(hit)));
        assertThrows(IllegalArgumentException.class,()->detector.nearby(top.above(3)));
        assertEquals(size,scene.size());
    }

    private void panelCell(BlockPos pos,Direction flow,BlockState value) {
        scene.put(pos,value);
        scene.put(pos.relative(Objects.requireNonNull(flow)),Blocks.REDSTONE_WIRE.defaultBlockState());
        scene.put(pos.relative(flow.getOpposite()),Blocks.REDSTONE_WIRE.defaultBlockState());
    }

    @Test void mixedPanelsInferPhysicalInputsAcrossRotationRemapAndReload() {
        var origin=new BlockPos(10,80,10);
        var zero=Blocks.CONCRETE.pick(DyeColor.BLUE).defaultBlockState();
        var sample=Blocks.REPEATER.defaultBlockState().setValue(BlockStateProperties.DELAY,3);
        for (var direction:Direction.Plane.HORIZONTAL) for (boolean vertical:new boolean[]{true,false}) {
            var flow=Objects.requireNonNull(direction);
            scene.clear();
            var bit=Objects.requireNonNull(vertical?Direction.UP:flow);
            var word=flow==Direction.NORTH||flow==Direction.SOUTH?Direction.EAST:Direction.SOUTH;
            for (int a=0;a<3;a++) for (int i=0;i<4;i++) {
                var cell=origin.relative(bit,3*i).relative(word,2*a);
                panelCell(cell,flow,i==1?zero:sample.<Direction,Direction>setValue(BlockStateProperties.HORIZONTAL_FACING,
                        a==1?flow.getOpposite():flow));
            }
            var hit=origin.relative(bit,3).relative(word,2);
            var grid=detector.panel(hit,4,3);
            assertEquals(4,grid.width());
            assertEquals(3,grid.capacity());
            var mapped=grid.remap(new int[]{3,2,1,0},new int[]{1,0,2});
            var memory=new RomMemory("Panel",mapped,origin.below(5),origin.below(6),sample,zero);
            assertEquals(memory,RomMemory.decode(memory.encode()));
            for(int a=0;a<3;a++) for(int i=0;i<4;i++) {
                var pos=mapped.at(a,i);
                var state=memory.state(new RomGrid.Cell(a,i,pos,true));
                assertEquals(a==0?flow.getOpposite():flow,state.getValue(BlockStateProperties.HORIZONTAL_FACING));
                assertEquals(3,state.getValue(BlockStateProperties.DELAY).intValue());
                assertEquals('1',memory.logical(a,i,state));
                assertEquals('0',memory.logical(a,i,zero));
            }
            scene.remove(origin.relative(flow));
            assertThrows(IllegalArgumentException.class,()->detector.panel(hit,4,3));
        }
    }

    @Test void irregularSpacingRequiresMatchingDimensionsAndSurvivesReload() {
        var start=new BlockPos(0,70,0);
        var one=Blocks.REPEATER.defaultBlockState();
        var zero=Blocks.WOOL.pick(DyeColor.YELLOW).defaultBlockState();
        for(int y:new int[]{0,2,6,8}) for(int x:new int[]{0,3,7})
            panelCell(start.above(y).east(x),Direction.NORTH,y==6?zero:one);
        assertThrows(IllegalArgumentException.class,()->detector.panel(start,16,4));
        var grid=detector.panel(start.above(2).east(3),4,3);
        assertEquals(start.above(6).east(7),grid.at(2,2));
        var memory=new RomMemory("Steps",grid,start.below(3),start.below(4),one,zero);
        assertEquals(memory,RomMemory.decode(memory.encode()));
    }

    @Test void symmetricDustDoesNotSupplySignalDirection() {
        var origin=new BlockPos(1,80,1);
        for(int i=0;i<2;i++) for(int j=0;j<2;j++)
            panelCell(origin.above(2*i).south(j*3),Direction.WEST,Blocks.WOOL.pick(DyeColor.RED).defaultBlockState());
        assertThrows(IllegalArgumentException.class,()->detector.panel(origin,2,2));
        scene.put(origin.above(2),Blocks.REPEATER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.WEST));
        scene.put(origin.south(3),Blocks.REPEATER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.EAST));
        assertThrows(IllegalArgumentException.class,()->detector.panel(origin,2,2));
    }

    @Test void regularPanelsHaveMeasuredPitchAndDimensions() {
        for (var axis:List.of(Direction.SOUTH,Direction.UP)) {
            var d=Objects.requireNonNull(axis);
            scene.clear();
            var origin=new BlockPos(5,70,7);
            for (int i=0;i<5;i++) for (int j=0;j<3;j++)
                scene.put(origin.east(i*2).relative(d,3*j),Blocks.WOOL.pick((i+j)%2==0?DyeColor.RED:DyeColor.GREEN).defaultBlockState());
            var point=origin.east(4).relative(d,3);
            assertEquals(new RomGrid(origin,origin.east(2),origin.relative(d,3),5,3,false,false),
                    detector.rectangle(point,5,4));
            assertEquals(new RomGrid(origin,origin.relative(d,3),origin.east(2),3,5,false,false),
                    detector.rectangle(point,3,5));
            scene.put(origin,Blocks.WOOL.pick(DyeColor.BLACK).defaultBlockState());
            assertThrows(IllegalArgumentException.class,()->detector.rectangle(point,5,3));
        }
    }
}