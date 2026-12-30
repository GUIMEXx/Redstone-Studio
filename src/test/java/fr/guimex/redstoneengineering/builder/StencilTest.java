package fr.guimex.redstoneengineering.builder;

import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class StencilTest {
    @Test
    void persistsPersonalLabelsAndTransformsRepeaterDirection() {
        var original = new Stencil(1, 3, 1, "Pont", "Entrée", "Sortie", List.<Stencil.Cell>of(
                new Stencil.Cell(0, 0, Direction.NORTH, 0),
                new Stencil.Cell(1, 0, Direction.WEST, 3),
                new Stencil.Cell(2, 0, Direction.NORTH, 0)));
        var read = Stencil.decode(original.encode());
        assertEquals(original, read);
        assertEquals(3, read.delaySum());
        var transformed = read.grid(new Stencil.Pattern(original.encode(), 1, true, 2, 2));
        assertEquals(12, transformed.size());
        assertTrue(transformed.contains(new Stencil.Cell(0, 1, Direction.SOUTH, 3)));
        assertTrue(transformed.contains(new Stencil.Cell(2, 5, Direction.SOUTH, 3)));
    }

    @Test
    void comparatorUsesVersionTwoWithoutBreakingOlderWireSlices() {
        var original = Stencil.capture(1, 1, List.<Stencil.Cell>of(new Stencil.Cell(0, 0, Direction.NORTH, 1, true, true)));
        assertEquals(2, original.version());
        var rotated = Stencil.decode(original.encode()).grid(new Stencil.Pattern(original.encode(), 1, false, 1, 1));
        assertEquals(new Stencil.Cell(0, 0, Direction.EAST, 1, true, true), rotated.getFirst());
        var old = Stencil.capture(1, 1, List.<Stencil.Cell>of(new Stencil.Cell(0, 0, Direction.NORTH, 0)));
        assertEquals(old, Stencil.decode(old.encode().replace(",\"comparator\":false,\"subtract\":false", "")));
        assertThrows(IllegalArgumentException.class, () -> new Stencil.Cell(0, 0, Direction.EAST, 0, true, true));
    }

    @Test
    void rejectsTamperedAndOversizedTemplates() {
        var cell = new Stencil.Cell(0, 0, Direction.NORTH, 0);
        assertThrows(IllegalArgumentException.class, () -> Stencil.capture(2, 1, List.<Stencil.Cell>of(cell, cell)));
        assertThrows(IllegalArgumentException.class, () -> new Stencil.Cell(0, 0, Direction.DOWN, 3));
        assertThrows(IllegalArgumentException.class, () -> new Stencil.Cell(1, 0, Direction.SOUTH, 9));
        assertThrows(IllegalArgumentException.class, () -> new Stencil(2, 1, 1, "A", "B", "C", List.<Stencil.Cell>of(cell)));
        assertThrows(IllegalArgumentException.class, () -> Stencil.decode("x".repeat(16385)));
        assertThrows(IllegalArgumentException.class, () -> new Stencil.Pattern("v1", 0, false, 5, 1));
    }
}
