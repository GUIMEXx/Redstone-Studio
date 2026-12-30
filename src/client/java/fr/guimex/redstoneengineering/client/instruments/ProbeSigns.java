package fr.guimex.redstoneengineering.client.instruments;

import fr.guimex.redstoneengineering.client.ui.Industrial;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.phys.Vec3;

import org.jspecify.annotations.NonNull;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Repères locaux sur les seules positions explicitement sondées. */
final class ProbeSigns {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private ProbeSigns() {}

    static void observation(Panel p,CircuitSession s) {
        p.heading(tr("Cible · Monde","World target"));
        p.live(() -> {
            var date = s.focusTime;
            return s.target == null || date == null ? tr("Cible absente · vise un bloc avant l’ouverture","No target · aim at a block before opening")
                    : s.target.pos().toShortString()+"\n"+DATE.format(date);
        });
        if (!Permissions.allowed(Permissions.Right.ADVANCED)) {
            p.text(tr("Historique désactivé · active Enregistrements","History off · enable Recording"));
            return;
        }
        p.heading(tr("Niveau · entrée → sortie","Level · input → output"));
        p.live(() -> {
            var d = s.inspection.snapshot();
            var b = new StringBuilder();
            for (int i = d.size()-1, n = 0; i >= 0 && n < 6; i--) {
                var f = d.get(i);
                if (i != 0 && i < d.size()-1 && same(d.get(i-1), f)) continue;
                b.append(value(f.level(0))).append("  ·  ")
                        .append(value(f.level(1))).append(" → ").append(value(f.level(2))).append('\n');
                n++;
            }
            return b.toString().strip();
        });
        p.text(tr("Suivi réinitialisé au changement de bloc ou de face",
                "Changing block or face clears the history"));
    }

    private static boolean same(SignalTrace.Frame a, SignalTrace.Frame b) {
        return a.tick+1 == b.tick && a.level(0) == b.level(0) && a.level(1) == b.level(1) && a.level(2) == b.level(2);
    }

    static Direction output(CircuitSession.Reading r) {
        String flow = r.flow();
        for (Direction side : Direction.values()) if (flow.endsWith(side.getName())) return side;
        return null;
    }

    private static String value(int v) { return v < 0 ? "?" : Integer.toString(v); }
    private static @NonNull Vec3 vector(Direction dir) {
        return new Vec3(dir.getStepX(),dir.getStepY(),dir.getStepZ()).scale(.39);
    }

    static void draw(Minecraft client,CircuitSession s,int layers,int only) {
        var player = client.player;
        if (Workbench.hidden() || player == null || client.gui.overlay()!=null || s.gapPending) return;
        var readings = s.readings;
        if (readings.length != s.pins.size() || readings.length == 0) return;
        var trace = s.trace.snapshot();
        try (var _ = client.collectPerTickGizmos()) {
            for (int i = 0; i < readings.length; i++) {
                if (s.disabled[i] || only >= 0 && only != i) continue;
                var r = readings[i];
                var center = Vec3.atBottomCenterOf(s.pins.get(i).pos());
                int color = r.value() < 0 ? 0xFFFF9C95 : r.value() > 0 ? 0xFF81EAD3 : 0xFFFFC58C;
                boolean flash = Industrial.motion && trace.size()>1 && trace.getLast().follows(trace.get(trace.size()-2),i)
                        && trace.getLast().level(i) != trace.get(trace.size()-2).level(i);
                String label = java.util.Objects.requireNonNull(s.names.get(i));
                if ((layers & 1)!=0 || r.value()<0) label += " "+value(r.value());
                if ((layers & 4)!=0 && r.delay()>0) label += " "+r.delay()+" RT";
                Gizmos.billboardText(label,center.add(0,r.wire() || r.diode() ? .46 : 1.24,0),
                        TextGizmo.Style.forColorAndCentered(flash ? 0xFFFFFFFF : color));
                var origin = center.add(0,r.wire() ? .1 : r.diode() ? .2 : 1.06,0);
                var dir = output(r);
                if ((layers & 2)!=0 && dir!=null)
                    Gizmos.arrow(origin.subtract(vector(dir)),origin.add(vector(dir)),Industrial.COPPER,2);
                if ((layers & 8)!=0 && r.wire()) for (var side : Direction.Plane.HORIZONTAL) {
                    if (r.sides().contains(side.getName()))
                        Gizmos.arrow(origin, origin.add(vector(side)),color,1.5f);
                }
            }
        }
    }
}
