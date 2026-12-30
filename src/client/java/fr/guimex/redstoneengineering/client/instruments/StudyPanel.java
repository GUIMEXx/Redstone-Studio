package fr.guimex.redstoneengineering.client.instruments;

import fr.guimex.redstoneengineering.client.lab.Programs;
import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.client.workbench.Workbench;
import fr.guimex.redstoneengineering.workbench.Notebook;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

final class StudyPanel {
    static final Notebook SLOTS=new Notebook(FabricLoader.getInstance().getConfigDir().resolve("re-debug-ports.json"));
    private BlockPos a,b,first;
    private boolean edit,show=true;
    private String width="8",register="1";
    private int role,slot=1,locator;
    private SpatialTrace drawn;
    private List<BlockPos> order=List.of();
    private Set<BlockPos> selected=Set.of();
    private PhysicalCpu.Layout layout=new PhysicalCpu.Layout(Map.of());
    private static String pos(BlockPos p) { return p==null?"—":p.toShortString(); }

    void build(Panel p,LiveStudy study,boolean cpu,BlockPos aim) {
        var player=Minecraft.getInstance().player;
        if (player==null || !player.isCreative() || cpu && !Workbench.labAccess()) {
            p.text(tr("Créatif solo privé requis · pour le CPU, active aussi le Labo","Use a private Creative world. Enable Laboratory to inspect the CPU."));
            return;
        }
        if (cpu) { processor(p,study,aim); return; }
        p.heading(tr("Monde · Diagnostic 3D","World · 3D diagnostics"));
        p.text(tr("Marque deux fils · A pour l’entrée, B pour la sortie.",
                "Mark two wires · A for input, B for output."));
        p.pair("A · "+pos(a),()->corner(p,study,true,aim),"B · "+pos(b),()->corner(p,study,false,aim));
        p.primary(tr("Analyser la zone","Scan area"),()->{
            if (a==null||b==null||Objects.equals(a,b)) p.message(tr("Zone absente · fixe deux coins A et B distincts","Set two different corners, A and B."));
            else if (SpatialTrace.volume(a,b)>SpatialTrace.LIMIT) p.message(tr("Zone trop grande · sélectionne au maximum 4 096 blocs","Area too large · reduce to 4,096 blocks or fewer"));
            else { study.scan(a,b);p.refresh(); }
        });
        p.live(()->summary(study.result));
        p.live(()->timing(study.result));
        p.live(()->comparison(study.result));
        p.pair(tr("Garder l’essai","Save trial"),()->{
            var r=study.result;
            if (r==null || r.samples()<32) p.message(tr("Enregistre 32 ticks de jeu (GT) après l’allumage de l’entrée.","Record 32 game ticks (GT) after the input turns on."));
            else { study.remember();p.top(); }
        },tr("Arrêter","Stop"),()->{study.stop();p.refresh();});
        p.toggle(tr("Tracé en jeu","World overlay"),show,()->{show=!show;p.refresh();});
        p.text(tr("Bleu · trajet prévu   Orange · branche ou écart   Rouge · verrou   Gris · mesure perdue   Vert · délai attendu",
                "Blue · predicted path   Orange · branch or mismatch   Red · lock   Gray · missing reading   Green · expected delay"));
        p.text(tr("Comparaison · relance avec la même entrée · capture partagée avec le CPU",
                "Repeat the scan with the same input. The CPU and 3D tools share a recording."));
    }

    private void corner(Panel p,LiveStudy study,boolean start,BlockPos aim) {
        if (aim==null) { miss(p);return; }
        if (start) a=aim; else b=aim;
        if (study.scanning()) study.stop();
        p.refresh();
    }
    private static void miss(Panel p) { p.message(tr("Cible absente · vise un bloc avant d’ouvrir l’outil","Aim at a block before opening this tool.")); }

    private static String summary(LiveStudy.Result r) {
        if (r==null) return "—";
        var g=r.graph();
        String text=g.parts.size()+tr(" composants · masqués "," parts · hidden ")+g.unknown+"\n"+
                tr("Verrous ","Locks ")+g.locked.size()+tr(" · branches "," · forks ")+g.forks.size();
        if (!g.locked.isEmpty()) text+="\n"+tr("Verrou ","Lock ")+pos(g.locked.iterator().next());
        if (!g.forks.isEmpty()) text+="\n"+tr("Vérifie la jonction latérale ","Check junction ")+pos(g.forks.iterator().next());
        if (g.path.isEmpty()) return text+tr("\nTrajet invisible · vérifie le sens des répéteurs et les obstacles","\nNo visible path. Check repeater direction and look for obstacles.");
        return text+"\n"+(g.automatic?tr("Auto ","Auto "):"")+pos(g.path.getFirst())+" → "+pos(g.path.getLast())+(g.partial?" …":"");
    }
    private static String timing(LiveStudy.Result r) {
        if (r==null || r.graph().path.isEmpty()) return "";
        if (r.changed()!=null) return tr("Masqué ou modifié · relance à ","Hidden or changed · rescan at ")+pos(r.changed());
        String t=tr("Estimation ","Estimate ")+r.graph().delay+" GT";
        if (r.graph().path.size()>64) return t+tr(" · mesure limitée à 64 blocs · réduis le trajet"," · 64-block limit · shorten path");
        if (r.samples()==0) return t+tr(" · active l’entrée pour mesurer"," · pulse the input");
        if (r.ambiguous()) return t+tr(" · plusieurs allumages possibles"," · multiple possible rising edges");
        String delta=r.observed()>=0 && r.observed()!=r.graph().delay?
                tr("\nÉcart à vérifier ","\nCheck difference ")+(r.observed()-r.graph().delay)+" GT":"";
        if (r.observed()>=0 && r.graph().delay-r.observed()==1)
            delta+=tr(" · relevé en fin de tick, vérifier le front initial"," · end-of-tick sampling, check input edge");
        return t+tr(" · observé "," · observed ")+(r.observed()<0?"?":r.observed())+" GT · "+r.samples()+"/32"+delta;
    }
    private static String comparison(LiveStudy.Result r) {
        if (r==null) return "";
        int d=r.difference();
        if (d>=0) return tr("Premier écart ","First difference ")+pos(r.graph().path.get(d%64))+" +"+d/64+" GT";
        return switch(d) {
            case -4 -> tr("Trajet différent · refais le même parcours","Path changed · use the original path");
            case -2 -> tr("Essai incomplet ou entrée différente · rejoue le même signal","Incomplete trial or different input. Send the same signal again.");
            case -1 -> tr("Référence identique sur 32 GT","Matches the reference for 32 GT");
            default -> "";
        };
    }

    void draw(Minecraft client,LiveStudy.Result r) {
        var player=client.player;
        if (!show || r==null || Workbench.hidden() || player==null || !player.isCreative()) return;
        var g=r.graph();
        try (var _=client.collectPerTickGizmos()) {
            int budget=256;
            if (drawn!=g) {
                drawn=g;
                selected=Set.copyOf(g.path);
                var points=new LinkedHashSet<>(g.path);
                points.addAll(g.locked);points.addAll(g.forks);points.addAll(g.parts.keySet());
                order=List.copyOf(points);
            }
            for (var point:order) {
                if (point==null) continue;
                if (--budget<0) break;
                int color=g.locked.contains(point)?0xffff5555:g.forks.contains(point)?0xffffab44:
                        selected.contains(point)?0xff66abff:0xff8998aa;
                if (Objects.equals(point,r.changed())) color=0xffaaaaaa;
                else if (!g.path.isEmpty() && Objects.equals(point,g.path.getLast()) && r.observed()>=0 && !r.ambiguous())
                    color=r.observed()==g.delay?0xff33ee88:0xffffab44;
                Gizmos.cuboid(new AABB(.04,.02,.04,.96,.19,.96).move(point),GizmoStyle.strokeAndFill(color,2,(color&0xffffff)|0x44000000));
                var dir=g.parts.get(point).output();
                if (dir!=null) {
                    var c=Vec3.atBottomCenterOf(point).add(0,.27,0);
                    var v=new Vec3(.36*dir.getStepX(),0,.36*dir.getStepZ());
                    Gizmos.arrow(c.subtract(v),c.add(v),color,2);
                }
            }
        }
    }

    private void processor(Panel p,LiveStudy study,BlockPos aim) {
        p.heading(tr("Monde · CPU","World · CPU"));
        p.button(edit?tr("Retour","Back"):tr("Configurer","Configure"),()->{edit=!edit;p.top();});
        if (edit) { configure(p,study,aim);return; }
        p.pair(tr("Suivre","Monitor"),()->{
            if (layout.ports().isEmpty()) p.message(tr("Choisis les signaux du processeur dans Configurer.","Open Configure to choose processor signals."));
            else { study.watch(layout);p.refresh(); }
        },tr("Arrêter","Stop"),()->{study.stop();p.refresh();});
        p.live(()->status(study.cpu()));
        if (!layout.ports().isEmpty()) {
            var names=List.copyOf(layout.ports().keySet());
            String channel=names.get(locator%names.size());
            p.button(tr("Localiser · ","Locate · ")+channel+"  ›",()->{locator=(locator+1)%names.size();p.refresh();});
            p.live(()->locate(study.cpu(),channel));
        }
        p.live(()->{
            var cpu=study.cpu();
            return cpu==null||cpu.view==null?"":String.join("\n",cpu.view.history());
        });
        p.text(tr("CLK suit l’horloge. END ↑ marque une fin d’instruction. @ donne l’adresse, IR l’instruction et R0… les registres. ? indique une mesure inconnue. La vue 3D partage ce relevé.",
                "CLK tracks the clock. END ↑ marks instruction completion. @ is the address, IR the instruction and R0… the registers. A ? marks an unknown reading. The 3D view shares this recording."));
    }

    private static String locate(PhysicalCpu cpu,String channel) {
        if (cpu==null || cpu.view==null) return "";
        String bits=cpu.view.words().get(channel);
        if (bits==null) return "";
        int n=bits.lastIndexOf('?');
        int bit=n<0?0:bits.length()-1-n;
        return (n<0?tr("Visible · ","Visible · "):tr("Rapproche-toi · ","Move closer · "))
                +channel+" b"+bit+" → "+pos(cpu.layout.ports().get(channel).get(bit));
    }

    private static String status(PhysicalCpu cpu) {
        if (cpu==null || cpu.view==null) return tr("Relie les sondes puis clique sur Suivre.","Assign probes, then click Monitor.");
        var v=cpu.view;
        var s=new StringBuilder("CLK · ").append(v.words().getOrDefault("CLK","—"));
        if ("?".equals(v.words().get("CLK"))) s.append(tr(" · horloge indisponible"," · clock unavailable"));
        else if (v.words().containsKey("CLK")) s.append(tr(" · fronts "," · rises ")).append(v.clocks());
        var rates=v.rates();
        if (rates.intervals()>0) s.append(String.format(Locale.ROOT,"\n%.2f Hz · END ↑ %d · %.2f instr/s* · %d GT",
                rates.clockHz(),rates.commits(),rates.instructionsPerSecond(),rates.intervals()));
        else {
            if (Double.isFinite(v.hz()) && v.hz()>0) s.append(String.format(Locale.ROOT," · %.2f Hz",v.hz()));
            s.append(v.words().containsKey("END")?tr("\nDébit inconnu · vérifie les sondes CLK et END","\nUnknown rate. Check the probes on CLK and END."):
                    tr("\nEND non configuré · affecte une voie pour calculer le débit","\nAssign a channel to END to measure instructions per second."));
        }
        if (rates.sameEdges()) s.append(tr("\nCLK et END montent ensemble. Vérifie la sonde END.",
                "\nCLK and END rise together. Check the END probe."));
        if (rates.intervals()>0) s.append(tr("\n* Si chaque montée END valide une instruction.",
                "\n* If each END rise commits one instruction."));
        if (v.words().containsKey("IR") && !v.words().get("IR").contains("?"))
            s.append("\n").append(cpu.instruction(Programs.profile()));
        v.words().forEach((name,bits)->{
            if (name.equals("CLK")) return;
            s.append("\n").append(name).append("  ");
            if (bits.chars().allMatch(c->c=='?')) s.append(tr("mesure indisponible","reading unavailable"));
            else s.append(bits).append("  ").append(PhysicalCpu.decimal(bits));
        });
        return s.toString();
    }

    private void configure(Panel p,LiveStudy study,BlockPos aim) {
        p.text(tr("Ports · ","Ports · ")+String.join(", ",layout.ports().keySet()));
        p.text(tr("Instructions du profil actif de l’assembleur","Instructions from the active assembler profile"));
        String[] roles={tr("Horloge","Clock"),tr("Fin d’instruction (END)","Instruction complete (END)"),tr("Adresse @","Address @"),
                tr("Instruction en cours (IR)","Current instruction (IR)"),tr("Registre R","Register R")};
        p.button(tr("Voie · ","Channel · ")+roles[role],()->{role=(role+1)%roles.length;first=null;p.refresh();});
        if (role==4) p.field(tr("Registre 0–99","Register 0–99"),register,2,s->register=s);
        if (role>=2) {
            p.field(tr("Largeur · 1–32 bits","Width · 1–32 bits"),width,2,s->width=s);
            p.button(tr("Premier bit (poids faible) · ","First bit (least significant) · ")+pos(first),()->{if (aim==null) miss(p);else {first=aim;p.refresh();}});
            p.text(tr("Vise le bit qui vaut 1, puis son voisin pour fixer le sens et l’écart. Pour un seul bit, vise une seule fois.",
                    "Aim at the lowest bit, then its neighbor to set direction and spacing. For one bit, aim once."));
        }
        p.pair(role<2?tr("Utiliser le bloc visé","Use target block"):tr("Finir la rangée","Finish row"),()->{
            if (aim==null) { miss(p);return; }
            try {
                int n=role<2?1:Integer.parseInt(width);
                if (n>1 && first==null) {p.message(tr("Vise d’abord le bit qui vaut 1.","Aim at the lowest bit first. It has a weight of 1."));return;}
                layout=layout.with(key(),n==1?List.of(aim):PhysicalCpu.row(first,aim,n));
                changed(p,study);
            } catch (IllegalArgumentException ex) { invalid(p); }
        },tr("Retirer ce signal","Remove this signal"),()->{
            try { layout=layout.with(key(),List.of());changed(p,study); }
            catch (IllegalArgumentException ex) {invalid(p);}
        });
        p.button(tr("Profil local ","Local profile ")+slot,()->{slot=slot%8+1;p.refresh();});
        p.pair(tr("Sauver","Save"),()->{
            if (layout.ports().isEmpty()) {invalid(p);return;}
            p.message(SLOTS.put("cpu"+slot,layout.encode())?tr("Ports enregistrés","Ports saved"):tr("Positions non enregistrées. Vérifie le fichier des sondes CPU.","Positions not saved. Check the CPU probe file."));
        },tr("Charger","Load"),()->{
            try { layout=PhysicalCpu.Layout.parse(SLOTS.get("cpu"+slot,""));changed(p,study); }
            catch (IllegalArgumentException ex) {p.message(tr("Profil vide ou invalide · change de profil","Empty or invalid profile · switch profiles"));}
        });
        p.text(tr("Sauver remplace les positions · profils liés à l’assembleur actif",
                "Save overwrites positions · custom profiles use the active assembler"));
    }
    private void changed(Panel p,LiveStudy study) { first=null;locator=0;study.stop();p.refresh(); }
    private static void invalid(Panel p) {p.message(tr("Vérifie les signaux, leur largeur et leur écart. Sépare CLK et END. Limite · 96 bits.",
            "Check signals, width and spacing. Keep CLK and END separate. Limit · 96 bits."));}
    private String key() {
        return switch(role) {
            case 0 -> "CLK";case 1 -> "END";case 2 -> "@";case 3 -> "IR";
            default -> "R"+Integer.parseInt(register);
        };
    }
}
