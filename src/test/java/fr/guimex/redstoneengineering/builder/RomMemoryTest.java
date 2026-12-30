package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.builder.RomMemory.Catalog;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

final class RomMemoryTest {
    private static final String WORLD = "minecraft:overworld";
    private static final @NonNull BlockPos O = new BlockPos(-15, 70, 5);
    private static final RomGrid GRID = new RomGrid(O, O.north(), O.east(2), 4, 4, true, true);

    @BeforeAll static void vanillaStates() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static RomMemory memory(String name, BlockState one) {
        return new RomMemory(name, GRID, O.west(), O.east(), one, Blocks.AIR.defaultBlockState());
    }

    @Test void onlySupportedStaticStatesRoundTrip() {
        for (var color : DyeColor.values()) {
            for (var family : List.of(Blocks.WOOL, Blocks.CONCRETE, Blocks.STAINED_GLASS)) {
                var original = memory("Unité 1", family.pick(color).defaultBlockState());
                assertEquals(original, RomMemory.decode(original.encode()));
            }
        }
        for (var face : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
            var repeater = Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING, face);
            for (int delay = 1; delay <= 4; delay++) {
                var original = memory("R", repeater.setValue(RepeaterBlock.DELAY, delay));
                assertSame(original.one(), RomMemory.decode(original.encode()).one());
            }
            assertFalse(RomMemory.supported(repeater.setValue(RepeaterBlock.POWERED, true)));
            assertFalse(RomMemory.supported(repeater.setValue(RepeaterBlock.LOCKED, true)));
            for (var mode : ComparatorMode.values()) {
                var comparator = Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, face);
                if (comparator.getValue(ComparatorBlock.MODE) != mode) comparator = comparator.cycle(ComparatorBlock.MODE);
                assertEquals(mode, comparator.getValue(ComparatorBlock.MODE));
                var original = memory("C", comparator);
                assertSame(comparator, RomMemory.decode(original.encode()).one());
                assertFalse(RomMemory.supported(comparator.setValue(ComparatorBlock.POWERED, true)));
            }
        }
        for (var invalid : List.of(Blocks.CHEST, Blocks.REDSTONE_BLOCK, Blocks.PISTON, Blocks.GLASS_PANE,
                Blocks.REDSTONE_WIRE, Objects.requireNonNull(Blocks.CONCRETE_POWDER.blue()),
                Objects.requireNonNull(Blocks.WOOL_SLAB.red())))
            assertThrows(IllegalArgumentException.class, () -> memory("ROM", invalid.defaultBlockState()));
    }

    @Test void litRedstoneTorchesRequireAirAndRetainTheWallFace() {
        var air=Blocks.AIR.defaultBlockState();
        for(var block:List.of(Blocks.REDSTONE_TORCH,Blocks.REDSTONE_WALL_TORCH)) {
            for (var state:block.getStateDefinition().getPossibleStates()) {
                if (!state.getValue(BlockStateProperties.LIT)) {
                    assertFalse(RomMemory.supported(state));
                    assertThrows(IllegalArgumentException.class,()->memory("No",state));
                    continue;
                }
                var positive=memory("Torche",state);
                var inverted=new RomMemory("Inversion",GRID,O.west(),O.east(),air,state);
                assertEquals(positive,RomMemory.decode(positive.encode()));
                assertEquals(inverted,RomMemory.decode(inverted.encode()));
                assertEquals('1',positive.logical(0,0,state));
                assertEquals('0',inverted.logical(0,0,state));
                assertEquals('?',positive.logical(0,0,state.setValue(BlockStateProperties.LIT,false)));
                if (state.is(Blocks.REDSTONE_WALL_TORCH)) {
                    var face=state.getValue(BlockStateProperties.HORIZONTAL_FACING);
                    assertEquals(O.relative(Objects.requireNonNull(face).getOpposite()),RomSafety.backing(O,state));
                    assertEquals('?',positive.logical(0,0,state.<Direction,Direction>setValue(
                            BlockStateProperties.HORIZONTAL_FACING,face.getOpposite())));
                } else assertEquals(O.below(),RomSafety.backing(O,state));
                assertThrows(IllegalArgumentException.class,()->new RomMemory(
                        "No",GRID,O.west(),O.east(),state,Blocks.STONE.defaultBlockState()));
            }
        }
        assertFalse(RomMemory.supported(Blocks.TORCH.defaultBlockState()));
        assertFalse(RomMemory.supported(Blocks.WALL_TORCH.defaultBlockState()));
    }

    @Test void examplePositionsAreImmutableAndExcludedEvenWhenAir() {
        var stone = Blocks.STONE.defaultBlockState();
        var air = Blocks.AIR.defaultBlockState();
        var sample = O.east().mutable();
        var original = new RomMemory("ROM", GRID, O.west(), sample, stone, air);
        sample.set(O);
        assertEquals(O.east(), original.zeroPos());
        assertFalse(GRID.contains(original.zeroPos()));
        assertThrows(IllegalArgumentException.class, () -> new RomMemory("ROM", GRID, O.west(), O.west(), stone, air));
        assertThrows(IllegalArgumentException.class, () -> new RomMemory("ROM", GRID, O.west(), O.east(), air, air));
        for (int a = 0; a < 4; a++) for (int bit = 0; bit < 4; bit++) {
            var p = GRID.at(a, bit);
            assertThrows(IllegalArgumentException.class, () -> new RomMemory("ROM", GRID, O.west(), p, stone, air));
            assertThrows(IllegalArgumentException.class, () -> new RomMemory("ROM", GRID, p, O.west(), stone, air));
        }
    }

    @Test void rejectsBadNamesVersionsPropertiesAndCoordinates() {
        var stone = Blocks.STONE.defaultBlockState();
        for (var invalid : List.of("", " ", "../ROM", "a|b", " test", "a\nb", "ROM ", "x".repeat(33)))
            assertThrows(IllegalArgumentException.class, () -> memory(invalid, stone));
        var s = memory("Essai", stone).encode();
        for (var invalid : List.of("", s + "|", s.replace("RE-ROM-1", "RE-ROM-2"), s.replace("true", "oui"),
                s.replace("minecraft:stone", "minecraft:chest"), s.replace("minecraft:air", "minecraft:stone"),
                s.replace("-15", "2147483648"), s.replace("-15", "30000000"), s + "\n"))
            assertThrows(IllegalArgumentException.class, () -> RomMemory.decode(invalid));
    }

    @Test void persistsOnlyInThisWorldAndDimensionAndRejectsStaleSaves(@TempDir Path root) {
        var a = memory("ROM A", Blocks.STONE.defaultBlockState());
        var b = memory("ROM B", Blocks.GLASS.defaultBlockState());
        var book = new Catalog(root, WORLD);
        book.save(a, false);
        var stale = new Catalog(root, WORLD);
        book.save(b, false);
        var edit = memory("Rom A", b.one());
        assertThrows(IllegalArgumentException.class, () -> stale.save(edit, true));
        assertThrows(IllegalArgumentException.class, () -> book.save(edit, false));
        var reopened = new Catalog(root, WORLD);
        assertEquals(List.of("ROM A", "ROM B"), reopened.names());
        assertEquals(a, reopened.load("rom a"));
        assertTrue(new Catalog(root, "minecraft:the_nether").names().isEmpty());
        assertTrue(new Catalog(root.resolve("other"), WORLD).names().isEmpty());
        reopened.save(edit, true);
        assertEquals(edit, new Catalog(root, WORLD).load("ROM A"));
        assertEquals(b, new Catalog(root, WORLD).load("ROM B"));
    }

    @Test void corruptPrimaryIsNeverSilentlyReplaced(@TempDir Path root) throws IOException {
        var book = new Catalog(root, WORLD);
        book.save(memory("A", Blocks.STONE.defaultBlockState()), false);
        book.save(memory("B", Blocks.GLASS.defaultBlockState()), false);
        Path file;
        try (var files = Files.list(root)) {
            file = files.filter(p -> p.toString().endsWith(".json")).findFirst().orElseThrow();
        }
        String text = Files.readString(file);
        for (var invalid : List.of(text.replace("RE-ROM-1", "RE-ROM-0"), "{")) {
            Files.writeString(file, invalid);
            assertThrows(IllegalArgumentException.class, () -> new Catalog(root, WORLD));
            assertEquals(invalid, Files.readString(file));
        }
    }
}
