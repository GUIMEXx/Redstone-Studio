package fr.guimex.redstoneengineering.lab;

import fr.guimex.redstoneengineering.builder.Stencil;
import net.minecraft.core.Direction;

import java.util.ArrayList;

/**
 * Deux lignes indépendantes vers l’est, quatre composants par ligne, une rangée vide entre elles.
 * Aucun bloc du monde n’est lu ou modifié. Les cellules étrangères ou les branchements sont refusés.
 */
public final class CircuitStencil {
    private CircuitStencil() {}

    /** Exporte après contrôle des quatre combinaisons AB, y compris les délais. */
    public static Stencil encode(Circuit circuit) {
        var cells = new ArrayList<Stencil.Cell>();
        for (int i = 0; i < 8; i++) {
            var c = circuit.cells().get(i);
            if (c.gate() != Circuit.Gate.WIRE || c.left() != i || c.delay() > 4)
                throw new IllegalArgumentException("A → S, B → C · WIRE 0…4 RT · " + Circuit.name(i + 2));
            cells.add(new Stencil.Cell(i / 2, i % 2 * 2, c.delay() == 0 ? Direction.NORTH : Direction.WEST, c.delay()));
        }
        var result = new Stencil(1, 4, 3, "AB-SC", "A B", "S C", cells);
        String vectors = "00 01 10 11";
        if (!circuit.simulate(vectors, true, -1).equals(decode(result).simulate(vectors, true, -1)))
            throw new IllegalArgumentException("AB → SC");
        return result;
    }

    /** Lit une tranche personnelle en conservant uniquement les propriétés interprétables sans ambiguïté. */
    public static Circuit decode(Stencil stencil) {
        if (stencil.width() != 4 || stencil.depth() != 3 || stencil.cells().size() != 8)
            throw new IllegalArgumentException("4 × 3 · 8");
        Circuit result = Circuit.empty();
        for (var c : stencil.cells()) {
            if (c.z() == 1 || c.comparator() || c.delay() != 0 && c.facing() != Direction.WEST)
                throw new IllegalArgumentException("A → S, B → C · X+ · " + c.x() + "," + c.z());
            int i = c.x() * 2 + c.z() / 2;
            result = result.with(i + 2, new Circuit.Cell(Circuit.Gate.WIRE, i, i, c.delay()));
        }
        return result;
    }
}
