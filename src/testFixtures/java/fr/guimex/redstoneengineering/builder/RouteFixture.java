package fr.guimex.redstoneengineering.builder;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.NonNull;

/** Deux couloirs sur supports existants. Les virages du plus court retardent le signal. */
public final class RouteFixture {
    private RouteFixture() {}
    public static Set<BlockPos> corridors(@NonNull BlockPos a) {
        var cells=new LinkedHashSet<BlockPos>();
        cells.add(a);
        for (String moves:List.of("NNNN"+"E".repeat(38)+"SSSS","S"+"E".repeat(12)+"SES"+"E".repeat(25)+"NNN")) {
            var p=a;
            for (char move:moves.toCharArray()) {
                p=p.relative(switch (move) {
                    case 'N' -> Direction.NORTH;
                    case 'S' -> Direction.SOUTH;
                    default -> Direction.EAST;
                });
                cells.add(p);
            }
            if (!p.equals(a.east(38))) throw new AssertionError(p);
        }
        return cells;
    }
}
