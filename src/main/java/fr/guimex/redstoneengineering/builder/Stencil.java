package fr.guimex.redstoneengineering.builder;

import com.google.gson.Gson;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.state.properties.ComparatorMode;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Tranche horizontale personnelle, sans coordonnées du monde, entités, commandes ou état alimenté. */
public record Stencil(int version, int width, int depth, String name, String input, String output, List<Cell> cells) {
    private static final Gson JSON = new Gson();
    public record Pattern(String data, int turns, boolean mirror, int columns, int rows) {
        public Pattern {
            if (data == null || data.length() > 16384 || turns < 0 || turns > 3
                    || columns < 1 || columns > 4 || rows < 1 || rows > 4) throw new IllegalArgumentException();
        }
    }

    /** Les tranches v1 antérieures sans indicateurs de comparateur restent lisibles. */
    public record Cell(int x, int z, Direction facing, int delay, boolean comparator, boolean subtract) {
        public Cell(int x, int z, Direction facing, int delay) { this(x, z, facing, delay, false, false); }

        public Cell {
            if (facing == null || !facing.getAxis().isHorizontal() || delay < 0 || delay > 4
                    || comparator && delay != 1 || !comparator && subtract)
                throw new IllegalArgumentException();
        }

        public BlockState state() {
            if (comparator) return Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, facing)
                    .setValue(ComparatorBlock.MODE, subtract ? ComparatorMode.SUBTRACT : ComparatorMode.COMPARE);
            return delay == 0 ? Blocks.REDSTONE_WIRE.defaultBlockState() : Blocks.REPEATER.defaultBlockState()
                    .setValue(RepeaterBlock.FACING, facing).setValue(RepeaterBlock.DELAY, delay);
        }
    }

    public Stencil {
        if (width < 1 || width > 16 || depth < 1 || depth > 16 || width * depth > 128
                || cells == null || cells.isEmpty() || cells.size() > width * depth) throw new IllegalArgumentException();
        if (version != schema(cells)) throw new IllegalArgumentException();
        for (var label : List.of(name, input, output)) {
            if (label.isBlank() || label.length() > 32 || label.chars().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException();
        }
        cells = List.copyOf(cells);
        var used = new HashSet<Integer>();
        for (var cell : cells) {
            if (cell.x < 0 || cell.z < 0 || cell.x >= width || cell.z >= depth
                    || !used.add(cell.x + width * cell.z)) throw new IllegalArgumentException();
        }
    }

    public String encode() { return JSON.toJson(this); }

    public static Stencil decode(String data) {
        if (data == null || data.length() > 16384) throw new IllegalArgumentException();
        Stencil result = JSON.fromJson(data, (java.lang.reflect.Type) Stencil.class);
        if (result == null) throw new IllegalArgumentException();
        return result;
    }

    public int delaySum() { return cells.stream().mapToInt(cell -> cell.delay()).sum(); }

    /** Miroir X, puis quarts de tour horaires. L'espacement laisse une case vide entre copies. */
    public List<Cell> grid(Pattern pattern) {
        if (cells.size() * pattern.columns * pattern.rows > 128) throw new IllegalArgumentException();
        var result = new ArrayList<Cell>();
        for (var cell : cells) {
            int x = cell.x, z = cell.z, w = width, d = depth;
            Direction facing = cell.facing;
            if (pattern.mirror) {
                x = w - 1 - x;
                if (facing.getAxis() == Direction.Axis.X) facing = facing.getOpposite();
            }
            for (int i = 0; i < pattern.turns; i++) {
                int next = d - z - 1;
                z = x;
                x = next;
                int temp = d;
                d = w;
                w = temp;
                facing = facing.getClockWise();
            }
            for (int row = 0; row < pattern.rows; row++)
                for (int col = 0; col < pattern.columns; col++)
                    result.add(new Cell(x + col * (w + 1), z + row * (d + 1), facing, cell.delay, cell.comparator, cell.subtract));
        }
        return List.copyOf(result);
    }

    static Stencil capture(int width, int depth, List<Cell> cells) {
        return new Stencil(schema(cells), width, depth, "1", "A", "B", cells);
    }

    private static int schema(List<Cell> cells) { return cells.stream().anyMatch(cell -> cell.comparator()) ? 2 : 1; }
}
