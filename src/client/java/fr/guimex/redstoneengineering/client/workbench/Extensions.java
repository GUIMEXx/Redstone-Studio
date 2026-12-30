package fr.guimex.redstoneengineering.client.workbench;

import fr.guimex.redstoneengineering.api.EngineeringTool;
import fr.guimex.redstoneengineering.client.instruments.InstrumentTools;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;
import java.util.function.ToDoubleFunction;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Charge les contributions de mods déjà installés, exclusivement sur demande. */
final class Extensions implements EngineeringTool.Registry {
    private record Gate(String name, IntBinaryOperator operator) {}
    private record Meter(String name, String unit, ToDoubleFunction<List<Frame>> read) {}
    private final List<Gate> gates = new ArrayList<>();
    private final List<Meter> meters = new ArrayList<>();
    private static Extensions active;
    private String mod;

    @Override public void gate(String name, IntBinaryOperator evaluate) {
        if (gates.size() >= 32 || name.isBlank() || name.length() > 32) throw new IllegalArgumentException();
        gates.add(new Gate(mod + " / " + name, evaluate));
    }

    @Override public void instrument(String name, String unit, ToDoubleFunction<List<Frame>> read) {
        if (meters.size() >= 32 || name.isBlank() || name.length() > 32 || unit.length() > 15)
            throw new IllegalArgumentException();
        meters.add(new Meter(mod + " / " + name, unit, read));
    }

    static void reset() { active = null; }

    static void show(Panel p) {
        p.heading("Extensions");
        p.text(tr("Les mods Fabric installés peuvent ajouter des outils. Les packs de cours ne peuvent pas lancer de scripts.",
                "Installed Fabric mods can add tools. Lesson packs can’t run scripts."));
        if (active == null) {
            p.button(tr("Activer pour cette partie", "Enable for this session"), () -> {
                try {
                    var next = new Extensions();
                    Class<? extends EngineeringTool> type = EngineeringTool.class;
                    for (var entry : FabricLoader.getInstance().getEntrypointContainers("redstoneengineering:tools", type)) {
                        next.mod = entry.getProvider().getMetadata().getId();
                        var tool = entry.getEntrypoint();
                        if (tool == null) throw new IllegalStateException(next.mod);
                        tool.register(next);
                    }
                    active = next;
                    p.message("");
                    p.refresh();
                } catch (RuntimeException | LinkageError error) {
                    p.message(tr("Extension incompatible. Vérifie sa version.", "Incompatible extension. Check its version."));
                }
            });
            return;
        }
        p.button(tr("Désactiver les outils ajoutés", "Turn off added tools"), () -> { active = null; p.message(tr("Outils ajoutés désactivés","Added tools turned off")); p.refresh(); });
        if (active.gates.isEmpty() && active.meters.isEmpty()) p.text(tr("Aucune extension détectée.", "No extensions found."));
        for (var gate : active.gates) p.button(gate.name, () -> {
            if (!Permissions.allowed(Permissions.Right.LAB)) { p.message(tr("Active le labo dans Réglages → Droits.", "Enable the lab in Settings → Rights.")); return; }
            try {
                StringBuilder table = new StringBuilder("00 01 10 11   →  ");
                for (int i = 0; i < 4; i++) {
                    int bit = gate.operator.applyAsInt(i >> 1, i & 1);
                    if (bit < 0 || bit > 1) throw new IllegalArgumentException();
                    table.append(bit).append(' ');
                }
                p.message(table.toString());
            } catch (RuntimeException | LinkageError error) { p.message(tr("Cette porte ne renvoie pas un résultat utilisable.", "This gate didn’t return a usable result.")); }
        });
        for (var meter : active.meters) p.button(meter.name, () -> {
            var server = Minecraft.getInstance().getSingleplayerServer();
            var trace = InstrumentTools.trace();
            if (server == null || server.isPublished() || trace.isEmpty()) { p.message(tr("? Aucune mesure. En solo privé, enregistre une courbe.", "? No reading. Record a graph in private single-player.")); return; }
            try {
                double measured = meter.read.applyAsDouble(List.copyOf(trace));
                p.message(Double.isFinite(measured) ? measured + " " + meter.unit : "?");
            } catch (RuntimeException | LinkageError error) { p.message(tr("Impossible de lire la mesure de cette extension.", "Can’t read this extension’s measurement.")); }
        });
    }
}
