package fr.guimex.redstoneengineering.client.instruments;

import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.instruments.CircuitReport.Component;
import fr.guimex.redstoneengineering.instruments.WireMap;

import java.util.ArrayList;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Hypothèses limitées aux coordonnées explicitement sondées. */
final class ProbeDiagnostics {
    private ProbeDiagnostics() {}

    static String hint(CircuitSession s, int k) {
        var readings=s.readings;
        if (s.disabled[k]) return tr("Sonde désactivée · réactive-la dans le panneau Instruments","Probe disabled. Turn it back on in Instruments.");
        if (k>=readings.length || readings[k].value()<0) {
            return tr("Mesure absente · approche-toi et vérifie que le bloc est chargé",
                    "No reading. Move closer and check that the block is loaded.");
        }
        var r=readings[k];
        if (r.locked()) return tr("Répéteur verrouillé · vérifie les répéteurs sur les côtés",
                "Repeater locked. Check the repeaters on either side.");
        if (r.delay()>0 && r.input()>0 && r.output()==0) {
            return tr("Entrée active · vérifie la sortie après le délai du répéteur",
                    "Input on. Check the output after the repeater delay.");
        }
        if (r.wire() && r.value()==0) return tr("Fil éteint · vérifie la source d’alimentation en amont",
                "Wire off. Check the power source.");
        if (r.wire() && r.value()==1) return tr("Niveau 1 · ajoute un répéteur pour remettre le signal à 15",
                "Signal strength 1. Add a repeater to restore it to 15.");
        if (r.key().contains("redstone_torch") || r.key().contains("redstone_wall_torch")) {
            int falls=s.torchFalls(k);
            if (falls>=8) return falls+tr(" extinctions en ≤ 60 GT · surchauffe possible, ralentis le signal",
                    " falls in ≤ 60 GT · possible burnout, slow the clock");
        }
        return tr("Niveau ","Level ")+r.value()+tr(" · Change la source pour comparer les états",
                " · Toggle the source to compare both states");
    }

    private static Component component(CircuitSession.Reading r) {
        return new Component(r.key(),r.delay(),r.flow(),r.sides(),r.locked());
    }

    static void map(Panel p,CircuitSession s) {
        p.heading(tr("Sondes · Monde","World probes"));
        p.button(tr("Mémoriser les composants","Remember components"), () -> {
            var readings = s.readings;
            if (readings.length != s.pins.size()) {
                p.message(tr("Attends la première mesure.","Wait for the first reading."));
                return;
            }
            s.baseline = readings.clone();
            p.refresh();
        });
        p.live(() -> {
            var readings=s.readings;
            var baseline=s.baseline;
            var text=new StringBuilder();
            for (int i=0;i<s.pins.size();i++) {
                var r=i<readings.length ? readings[i] : CircuitSession.GAP;
                var before=baseline.length==s.pins.size() ? baseline[i] : null;
                boolean diff=before!=null && component(r).differsFrom(component(before));
                text.append(diff ? "Δ " : "").append(s.names.get(i)).append(" [")
                        .append(s.pins.get(i).pos().toShortString()).append("] ");
                if (r.key().isBlank()) {
                    text.append(s.disabled[i] ? tr("? désactivée","? disabled")
                            : tr("? hors de vue ou secteur non chargé","? Out of sight or in an unloaded area"));
                } else {
                    if (before!=null && before.key().isBlank()) text.append(tr("témoin ? · ","baseline ? · "));
                    text.append(r==CircuitSession.AIR ? tr("Air (aucun bloc)","Air (no block)") : InstrumentTools.name(r))
                            .append(" ").append(InstrumentTools.directions(r.flow()+r.sides()));
                    if (r.delay()>0) text.append(" ").append(r.delay()).append(" RT");
                    if (r.locked()) text.append(tr(" verrouillé"," locked"));
                }
                text.append("\n");
            }
            return text.toString().strip();
        });
        if (s.pins.size()<2) return;
        p.heading(tr("P1 et P2 · liaison prévue","P1 and P2 · expected link"));
        p.pair(tr("Indépendants","Independent"), () -> { s.route=1; p.revealResult(); },
                tr("Reliés par fil","Wired together"), () -> { s.route=2; p.revealResult(); });
        p.live(() -> connection(s));
    }

    private static String connection(CircuitSession s) {
        var r=s.readings;
        if (s.route==0) return tr("Continuité horizontale · une seule sonde par poudre",
                "Horizontal continuity · one probe per dust block");
        var points=new ArrayList<WireMap.Point>();
        for (int i=0;i<r.length;i++) {
            var pos=s.pins.get(i).pos();
            points.add(new WireMap.Point(pos.getX(),pos.getY(),pos.getZ(),r[i].wire()));
        }
        var path=r.length>=2 ? WireMap.path(points) : java.util.List.<Integer>of();
        if (path.isEmpty()) {
            for (int i=0;i<s.pins.size();i++) {
                if (i>=r.length || r[i].key().isBlank())
                    return tr("Continuité inconnue en ","Unknown continuity at ")+s.pins.get(i).pos().toShortString();
            }
        }
        if (path.isEmpty()) return s.route==2
                ? tr("Continuité non confirmée · vérifie la poudre et les sondes",
                    "Can't confirm the connection. Check the dust and probes.")
                : tr("Aucun pont détecté · vérifie les autres chemins",
                    "No bridge detected · check other paths");
        var middle=s.pins.get(path.get(path.size()/2)).pos().toShortString();
        return (s.route==1 ? tr("Pont détecté. Vérifie la poudre en ","Bridge detected. Check wire at ")
                : tr("Liaison horizontale observée par ","Horizontal path via "))+middle;
    }
}
