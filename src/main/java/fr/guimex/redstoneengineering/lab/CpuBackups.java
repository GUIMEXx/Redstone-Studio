package fr.guimex.redstoneengineering.lab;

import fr.guimex.redstoneengineering.workbench.Notebook;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Huit images distinctes. Un historique incohérent interdit le remplacement de la ROM. */
public final class CpuBackups {
    private final Notebook file;
    private List<Cpu.Image> images = List.of();
    private boolean invalid;

    public CpuBackups(Path path) {
        file = new Notebook(path);
        try {
            var lines = file.list("images");
            if (lines.size() > 8) throw new IllegalArgumentException("8");
            images = lines.stream().map(Cpu.Image::read).toList();
        } catch (IllegalArgumentException ex) {
            invalid = true;
        }
    }

    public boolean readOnly() { return invalid || file.readOnly(); }
    public List<Cpu.Image> images() { return images; }

    /** À appeler avant l'écriture simulée après confirmation du joueur. */
    public boolean keep(Cpu.Image old) {
        if (readOnly()) return false;
        var next = new ArrayList<>(images);
        next.remove(old);
        next.add(old);
        if (next.size() > 8) next.removeFirst();
        if (!file.put("images", String.join("\n",next.stream().map(image -> image.export()).toList()))) return false;
        images = List.copyOf(next);
        return true;
    }
}
