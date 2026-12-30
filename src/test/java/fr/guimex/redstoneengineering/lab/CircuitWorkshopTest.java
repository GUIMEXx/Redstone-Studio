package fr.guimex.redstoneengineering.lab;

import fr.guimex.redstoneengineering.builder.Stencil;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class CircuitWorkshopTest {
    private static final String VECTORS = "00 01 10 11";

    @Test void reconnectAndReuseHalfAdderAfterRoundTrip() {
        var adder = Circuit.empty().with(2, new Circuit.Cell(Circuit.Gate.XOR, 0, 0, 2))
                .with(3, new Circuit.Cell(Circuit.Gate.AND, 1, 1, 1)).connect(1, 2, true).connect(0, 3, false);
        var block = Circuit.read(adder.export());
        assertEquals(1, block.span());
        for (int col = 1; col <= 4; col++) {
            var combined = Circuit.empty().insert(col, block);
            var expected = List.of("00", "10", "10", "01");
            assertEquals(expected, combined.simulate(VECTORS, true, -1).outputs());
            assertEquals(expected, combined.simulate(VECTORS, false, -1).outputs());
        }
        var wide = adder.with(4, new Circuit.Cell(Circuit.Gate.NOT, 2, 2, 1));
        assertEquals(2, wide.span());
        assertThrows(IllegalArgumentException.class, () -> adder.insert(4, wide));
        assertThrows(IllegalArgumentException.class, () -> adder.connect(3, 2, true));
    }

    @Test void missingSamplesDoNotHideLaterMismatches() {
        var circuit = Circuit.halfAdder();
        var run = circuit.simulate(VECTORS, true, -1);
        var compared = Circuit.compare(run, "0000 ? 1000 1101", true);
        assertEquals(2, compared.row());
        assertEquals(1, compared.firstUnknown());
        assertEquals("1010", compared.expected());
        assertFalse(compared.inputMismatch());
        assertTrue(Circuit.compare(run, "0000 1010 1010 1101", true).inputMismatch());
        assertEquals(-1, Circuit.compare(run, "00 10 10 01", false).row());
        assertEquals(2, Circuit.compare(run, "00 10", false).firstUnknown());
        assertThrows(IllegalArgumentException.class, () -> Circuit.compare(run, "0000 12", true));
        assertEquals(List.of(0, 1, 2, 4, 6, 8), circuit.causes(run, 2, 8).stream().map(e -> e.node()).toList());
        assertFalse(circuit.causes(run, 2, 9).stream().anyMatch(e -> e.node() == 2));
    }

    @Test void physicalLanesPreserveAllEventsAndRejectAmbiguousPlans() {
        var source = Circuit.empty().with(3, new Circuit.Cell(Circuit.Gate.WIRE, 1, 1, 4))
                .with(8, new Circuit.Cell(Circuit.Gate.WIRE, 6, 6, 2));
        var physical = CircuitStencil.encode(source);
        var recovered = CircuitStencil.decode(Stencil.decode(physical.encode()));
        assertEquals(source.simulate(VECTORS, true, -1), recovered.simulate(VECTORS, true, -1));
        assertEquals(6, physical.delaySum());
        assertThrows(IllegalArgumentException.class, () -> CircuitStencil.encode(Circuit.halfAdder()));
        assertThrows(IllegalArgumentException.class, () -> CircuitStencil.encode(source.connect(1, 2, false)));
        assertThrows(IllegalArgumentException.class, () -> CircuitStencil.encode(source.with(2,
                new Circuit.Cell(Circuit.Gate.WIRE, 0, 0, 5))));
        var cells = new ArrayList<>(physical.cells());
        cells.set(0, new Stencil.Cell(0, 0, Direction.EAST, 1));
        assertThrows(IllegalArgumentException.class, () -> CircuitStencil.decode(new Stencil(1, 4, 3, "A", "B", "C", cells)));
        cells.set(0, new Stencil.Cell(0, 1, Direction.NORTH, 0));
        assertThrows(IllegalArgumentException.class, () -> CircuitStencil.decode(new Stencil(1, 4, 3, "A", "B", "C", cells)));
    }
}
