package fr.guimex.redstoneengineering.client.autodust;

import fr.guimex.redstoneengineering.config.AutoDustFilter;
import fr.guimex.redstoneengineering.config.AutoDustFilter.Color;
import fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily;
import fr.guimex.redstoneengineering.config.ConfigurationStore;
import fr.guimex.redstoneengineering.config.ConfigurationStore.LoadStatus;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Gère le brouillon local et regroupe chaque glissement en une seule modification. */
final class FilterEditor {
    record Support(SupportFamily family, @Nullable Color color) {}

    private final ConfigurationStore store;
    private final EnumSet<@NonNull Color> visited = EnumSet.noneOf(Color.class);
    private AutoDustFilter filter;
    private @Nullable AutoDustFilter previous;
    private List<Support> supports;
    private boolean painting;
    private boolean selectColor;

    FilterEditor(ConfigurationStore store) {
        this.store = store;
        update(store.current().filter());
    }

    AutoDustFilter filter() {
        return filter;
    }

    List<Support> supports() {
        return supports;
    }

    boolean canEdit() {
        var loaded = store.current();
        return !loaded.readOnly() && loaded.primaryStatus() != LoadStatus.INVALID;
    }

    LoadStatus loadStatus() {
        return store.current().primaryStatus();
    }

    boolean canUndo() {
        return canEdit() && previous != null;
    }

    void toggle(@NonNull SupportFamily family) {
        var families = EnumSet.noneOf(SupportFamily.class);
        families.addAll(filter.supportFamilies());
        if (!families.remove(family)) {
            families.add(family);
        }
        change(new AutoDustFilter(families, filter.colors()));
    }

    void setColors(Set<@NonNull Color> colors) {
        change(new AutoDustFilter(filter.supportFamilies(), colors));
    }

    void invertColors() {
        var colors = EnumSet.allOf(Color.class);
        colors.removeAll(filter.colors());
        setColors(colors);
    }

    void startPaint(@NonNull Color color) {
        if (canEdit()) {
            Objects.requireNonNull(color, "color");
            previous = filter;
            visited.clear();
            selectColor = !filter.colors().contains(color);
            painting = true;
            paint(color);
        }
    }

    boolean paint(@NonNull Color color) {
        if (!painting || !visited.add(color) || filter.colors().contains(color) == selectColor) {
            return false;
        }
        var colors = EnumSet.noneOf(Color.class);
        colors.addAll(filter.colors());
        if (selectColor) {
            colors.add(color);
        } else {
            colors.remove(color);
        }
        update(new AutoDustFilter(filter.supportFamilies(), colors));
        return true;
    }

    void endPaint() {
        painting = false;
        visited.clear();
    }

    void reset() {
        change(AutoDustFilter.defaults());
    }

    void undo() {
        endPaint();
        AutoDustFilter toRestore = previous;
        if (toRestore != null && canEdit()) {
            update(toRestore);
            previous = null;
        }
    }

    void save() throws IOException {
        endPaint();
        if (!filter.equals(store.current().filter())) {
            store.save(filter);
        }
        previous = null;
    }

    void discard() {
        endPaint();
        update(store.reload().filter());
        previous = null;
    }

    private void change(AutoDustFilter next) {
        endPaint();
        if (canEdit() && !next.equals(filter)) {
            previous = filter;
            update(next);
        }
    }

    private void update(AutoDustFilter next) {
        filter = next;
        List<Support> allowed = new ArrayList<>();
        for (Color color : Color.values()) {
            for (SupportFamily family : SupportFamily.values()) {
                if (family != SupportFamily.CLEAR_GLASS && filter.allows(family, color)) {
                    allowed.add(new Support(family, color));
                }
            }
        }
        if (filter.allows(SupportFamily.CLEAR_GLASS, null)) {
            // Le verre incolore reste visible parmi les premiers exemples.
            allowed.add(Math.min(2, allowed.size()), new Support(SupportFamily.CLEAR_GLASS, null));
        }
        supports = List.copyOf(allowed);
    }
}
