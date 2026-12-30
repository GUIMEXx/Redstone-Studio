package fr.guimex.redstoneengineering.builder;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class WireRoutesTest {
    private static final @NonNull BlockPos A = new BlockPos(-1, 0, 0);

    @Test
    void stepsCanRiseGraduallyAndDescendWithoutSkippingAHeight() {
        assertEquals(List.of(A, A.east(), A.east(2).above(), A.east(3).above(), A.east(4).above(2)),
                WireRoutes.steps(A, A.east(4).above(2)));
        assertEquals(List.of(A, A.north().below(), A.north(2).below(2)), WireRoutes.steps(A, A.north(2).below(2)));
        assertTrue(WireRoutes.steps(A, A.above(3).west()).isEmpty());
        assertTrue(WireRoutes.steps(A, A.north().west()).isEmpty());
    }

    @Test
    void repeatersOnlyUseStraightLevelRunsAndAvoidSelfContact() {
        assertEquals(List.of(), WireRoutes.evaluate(WireRoutes.bus(A, A.east(14), 1)).repeaters());
        assertEquals(List.of(14), WireRoutes.evaluate(WireRoutes.bus(A, A.east(15), 1)).repeaters());
        assertEquals(List.of(15, 31), WireRoutes.evaluate(WireRoutes.bus(A, A.east(32), 1)).repeaters());
        assertFalse(WireRoutes.evaluate(List.<BlockPos>of(A, A.east(), A.east().north(), A.north())).valid());
        assertFalse(WireRoutes.evaluate(WireRoutes.steps(A, A.above(16).east(16))).valid());
    }

    @Test
    void waypointChangesThePathAndAlternativesStayComparable() {
        var end = A.east(3).south(3);
        var x = WireRoutes.route(A, end, null, p -> p.getY() == 0, _ -> true, false);
        var z = WireRoutes.route(A, end, null, p -> p.getY() == 0, _ -> true, true);
        assertEquals(7, x.powder());
        assertEquals(7, z.powder());
        assertNotEquals(x.path(), z.path());
        var via = A.south(3);
        var path = WireRoutes.route(A, end, via, p -> p.getY() == 0, _ -> true, false);
        assertTrue(path.path().contains(via));
        assertTrue(path.betterThan(WireRoutes.evaluate(List.of())));
    }

    @Test
    void eightLanesHaveOneEmptyColumnBetweenBits() {
        var bus = WireRoutes.bus(A, A.east(4), 8);
        assertEquals(40, bus.size());
        for (int bit = 0; bit < 8; bit++)
            for (int n = 0; n < 5; n++) assertEquals(A.offset(n, 0, bit * 2), bus.get(bit * 5 + n));
        assertEquals(40, Set.copyOf(bus).size());
        assertEquals(A.west(2), WireRoutes.bus(A, A.south(2), 2).get(3));
    }

    @Test
    void twoBusesMustNotTouchEvenOnSlopes() {
        var first = WireRoutes.bus(A, A.east(3), 2);
        assertEquals(0, WireRoutes.contacts(first, WireRoutes.bus(A.south(4), A.south(4).east(3), 2)));
        assertEquals(4, WireRoutes.contacts(first, WireRoutes.bus(A.north().above(), A.north().above().east(3), 1)));
        assertTrue(WireRoutes.contacts(first, WireRoutes.bus(A, A.south(3), 2)) > 0);
    }

    @Test
    void invalidBusesNeverProducePartialRoutes() {
        assertTrue(WireRoutes.bus(A, A.east().south(), 2).isEmpty());
        assertTrue(WireRoutes.bus(A, A.above(), 2).isEmpty());
        assertTrue(WireRoutes.bus(A, A.west(200), 2).isEmpty());
        assertTrue(WireRoutes.bus(A, A.north(), 9).isEmpty());
    }

    @Test
    void routeClimbsOnlyWithHeadroom() {
        var top = A.east(2).above();
        var stair = List.of(A, A.east().above(), top);
        assertEquals(stair, WireRoutes.path(A, top, stair::contains, _ -> true, false));
        assertTrue(WireRoutes.path(A, top, stair::contains, _ -> false, false).isEmpty());
        assertTrue(WireRoutes.path(top, A, stair::contains, _ -> false, false).isEmpty());
    }

    @Test
    void obstacleDetoursAndSealedBarriers() {
        var b = A.east(2);
        var path = List.of(A, A.north(), A.north().east(), b.north(), b);
        assertEquals(path, WireRoutes.path(A, b, path::contains, _ -> true, true));
        assertTrue(WireRoutes.path(A, b, Set.of(A, b)::contains, _ -> true, true).isEmpty());
    }
}
