package fr.guimex.redstoneengineering.client.instruments;

import fr.guimex.redstoneengineering.client.workbench.Panel;
import fr.guimex.redstoneengineering.instruments.CircuitReport;
import fr.guimex.redstoneengineering.core.Permissions;
import fr.guimex.redstoneengineering.instruments.PerformanceSample;
import fr.guimex.redstoneengineering.instruments.CircuitReport.Node;
import fr.guimex.redstoneengineering.instruments.SignalTrace;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

import static fr.guimex.redstoneengineering.client.workbench.Panel.tr;

/** Diagnostics et hypothèses associés à un seul ensemble ordonné de sondes. */
final class DiagnosticPanel {
    private int source, destination = 1, clock, done = 1;
    private boolean exclusive;
    private Trial before,after,current;
    private String savedPath;
    private long savedAt;
    private List<Node> cachedNodes = List.of();
    private CircuitReport.Branches cachedPaths;
    private boolean showGate;
    private int second, settle = 2;
    private List<SignalTrace.Frame> measured;

    void reset() {
        source = clock = 0;
        destination = done = 1;
        exclusive = false;
        before=after=current=null;
        changedPath();
        showGate = false;
        second = 0;
        settle = 2;
        measured = null;
    }

    private static String label(CircuitSession s,int i) {
        return s.names.get(i)+" ["+s.pins.get(i).pos().toShortString()+"]";
    }

    private static String fmt(String f, Object... args) { return String.format(Locale.ROOT,f,args); }

    private static String rate(double rate) {
        return Double.isFinite(rate) ? fmt("%.2f",rate) : "?";
    }

    void roles(Panel p,CircuitSession s) {
        p.heading(tr("Monde · cycles et instructions","World · cycles and instructions"));
        int n = s.names.size();
        if (n<2 || s.pins.size()!=n) return;
        clock=Math.floorMod(clock,n);
        done=Math.floorMod(done,n);
        p.pair("CLK · "+s.names.get(clock), () -> { clock=(clock+1)%n; p.refresh(); },
                "END · "+s.names.get(done), () -> { done=(done+1)%n; p.refresh(); });
        p.live(() -> {
            if (clock>=s.pins.size() || done>=s.pins.size()) return tr("Choisis deux sondes.","Select two probes.");
            if (clock == done || s.pins.get(clock).pos().equals(s.pins.get(done).pos())) return tr("Sépare les fils de l’horloge (CLK) et de fin d’instruction (END).","Use separate wires for the clock (CLK) and instruction completion (END).");
            var rates = SignalTrace.cpuRates(s.trace.snapshot(),clock,done);
            if (rates.intervals() == 0) return tr("Aucune lecture commune. Vérifie les sondes de l’horloge (CLK) et de fin d’instruction (END).",
                    "No simultaneous readings. Check the clock (CLK) and completion (END) probes.");
            return "CLK "+rate(rates.clockHz())+" Hz · END "+rate(rates.instructionsPerSecond())+" instr/s\n"
                    +rates.commits()+(rates.commits()==1 ? tr(" validation sur "," commit in ")
                    : tr(" validations sur "," commits in "))+rates.intervals()+" GT"
                    +(rates.sameEdges()?tr("\nCLK et END montent ensemble. Vérifie la sonde END.","\nCLK and END rise together. Check the END probe."):"");
        });
        p.text(tr("L’horloge CLK peut tourner à l’arrêt. Pour mesurer la vitesse, END doit s’allumer une fois par instruction terminée.",
                "CLK may keep running after a halt. To measure speed, END must rise once per completed instruction."));
        p.toggle(tr("P1 et P2 · jamais actifs ensemble","P1 and P2 · never on together"), exclusive, () -> {
            exclusive = !exclusive;
            p.refresh();
        });
        if (exclusive) p.live(() -> {
            long tick = CircuitReport.overlap(s.trace.snapshot(),0,1);
            return tick < 0 ? tr("Aucun chevauchement observé","No overlap observed")
                    : "GT "+tick+" · "+label(s,0)+" + "+label(s,1)+tr(
                    " actifs en même temps · décale une sortie",
                    " active together · stagger output enables");
        });
    }

    void hypotheses(Panel p,CircuitSession s,int selected) {
        p.heading(tr("Qualité du signal","Signal quality"));
        p.live(() -> {
            var d = s.trace.snapshot();
            if (d.isEmpty()) return "…";
            int unknown = 0;
            long last = -1;
            for (var f:d) if (f.level(selected)<0) { unknown++; last=f.tick; }
            var b = new StringBuilder(label(s,selected)).append(" · ").append(d.size()).append(" GT");
            if (unknown>0) b.append("\n? × ").append(unknown).append(" · GT ").append(last);
            var readings = s.readings;
            if (selected>=readings.length) return b.toString();
            var current = readings[selected];
            if (s.disabled[selected]) return b+tr(" · désactivée"," · disabled");
            if (current == CircuitSession.AIR) return b+tr(" · aucun bloc ici. Vérifie la position de la sonde."," · no block here. Check probe position.");
            if (current == CircuitSession.GAP) return b+tr(" · mesure interrompue. Rapproche-toi et vérifie la zone.",
                    " · reading interrupted. Move closer and check the area.");
            if (current.key().contains("torch")) {
                int drops = 0;
                for (int i=d.size()-1; i>0 && d.getLast().tick-d.get(i).tick < 60; i--) {
                    if (!d.get(i).follows(d.get(i-1),selected)) break;
                    if (d.get(i).level(selected)==0 && d.get(i-1).level(selected)>0) drops++;
                }
                b.append("\n").append(drops).append(tr(" extinctions sur ≤ 60 GT (3,0 s). Indice seul, pas un défaut",
                        " drops in 60 GT (3 s) or less. This alone doesn't prove a fault."));
            }
            int twin = CircuitReport.twin(d,selected,s.pins.size());
            if (twin>=0) b.append(tr("\nMême signal que ","\nSame waveform as ")).append(label(s,twin))
                    .append(tr(". Doublon possible : change une entrée pour comparer.",
                            ". Possible duplicate. Change one input and compare the results."));
            return b.toString();
        });
    }

    private static List<Node> nodes(CircuitSession s) {
        var nodes = new ArrayList<Node>();
        var readings = s.readings;
        for (int i = 0; i < readings.length; i++) {
            var r = readings[i];
            var pos = s.pins.get(i).pos();
            var dir = r.diode() && !r.locked() ? ProbeSigns.output(r) : null;
            nodes.add(new Node(pos.getX(),pos.getY(),pos.getZ(),r.wire(),dir==null?0:dir.getStepX(),
                    dir==null?0:dir.getStepZ(),dir!=null ? Math.max(1,r.delay())*2 : 0));
        }
        return nodes;
    }

    private void changedPath() {
        savedPath = null;
        cachedNodes = List.of();
        cachedPaths = null;
    }

    private CircuitReport.Branches paths(List<Node> nodes) {
        if (cachedPaths == null || !cachedNodes.equals(nodes)) {
            cachedNodes = nodes;
            cachedPaths = CircuitReport.branches(nodes,source,destination);
        }
        return cachedPaths;
    }

    private String timing(CircuitSession s, CircuitReport.Path path) {
        var trace = s.trace.snapshot();
        if (savedPath != null) {
            int from = trace.size();
            while (from > 0 && trace.get(from - 1).tick >= savedAt) from--;
            trace = trace.subList(from,trace.size());
        }
        var measured = SignalTrace.responseDelay(trace,source,destination);
        return tr("Estimation ","Estimated ")+(path.channels().isEmpty() ? "?" : path.delay())
                +" GT · "+measured.map(n->tr("réponse observée ","observed response ")+n+" GT")
                .orElse(tr("réponse incertaine · envoie une seule impulsion","unclear response · send one pulse"));
    }

    private String report(CircuitSession s) {
        if (source == destination) return tr("Positions invalides · choisis deux points distincts","Choose two different points.");
        var branches = paths(nodes(s));
        var path = branches.slowest();
        var route = new StringJoiner(" → ");
        for (int i : path.channels()) route.add(s.names.get(i));
        String text = path.channels().isEmpty() ? tr("Chemin inconnu · vérifie tes sondes et les répéteurs verrouillés",
                "Can't trace the path. Check your probes and look for locked repeaters.") : route.toString();
        if (branches.truncated()) text += tr("\nRecherche partielle · d’autres chemins existent peut-être",
                "\nPartial search. Other paths may exist.");
        else if (branches.count()>1) text += "\n"+branches.count()+tr(" chemins · délai maximal estimé",
                " paths · largest estimated delay");
        return text+"\n"+timing(s,path);
    }

    void paths(Panel p,CircuitSession s) {
        int n = s.pins.size();
        if (n < 2) return;
        p.heading(tr("Trajet estimé","Estimated path"));
        p.pair(tr("Entrée ","Input ")+s.names.get(source), () -> {
            source=(source+1)%n; changedPath(); p.refresh();
        },tr("Sortie ","Output ")+s.names.get(destination), () -> {
            destination=(destination+1)%n; changedPath(); p.refresh();
        });
        p.live(() -> report(s));
        p.button(tr("Trouver l’entrée probable","Find likely input"), () -> {
            int input = CircuitReport.suggestInput(nodes(s),destination);
            if (input < 0) { p.message(tr("Aucun lien trouvé. Vérifie les sondes ou ajoutes-en.","No link found. Check your probes or add more.")); return; }
            source = input;
            changedPath();
            p.refresh();
            p.message(tr("Entrée estimée · clique pour corriger si besoin","Estimated input · click to correct it"));
        });
        p.button(tr("Trouver le trajet le plus lent","Find slowest path"), () -> {
            var result=CircuitReport.slowest(nodes(s));
            var selected = result.slowest().channels();
            if (selected.isEmpty()) { p.message(tr("Aucun lien trouvé. Vérifie les sondes ou ajoutes-en.","No link found. Check your probes or add more.")); return; }
            source=selected.getFirst();
            destination=selected.getLast();
            changedPath();
            p.refresh();
            if (result.truncated()) p.message(tr("Parcours limité · vérifie les autres branches du circuit","Search limit reached. Check the other branches."));
        });
        p.button(tr("Garder les délais actuels","Save current delays"), () -> {
            if (source == destination) { p.message(tr("Positions invalides · choisis deux points distincts","Choose two different points.")); return; }
            savedPath=timing(s,paths(nodes(s)).slowest());
            savedAt=s.lastTick;
            p.refresh();
        });
        if (savedPath!=null) p.text(tr("Avant · ","Before · ")+savedPath
                +tr("\nAprès modification · rejoue la même impulsion pour comparer","\nAfter changing the circuit, send the same pulse again."));
        p.text(tr("Calcul limité aux sondes du même niveau, sans boucle. Départ exclu. Compte 2 GT (0,1 s) par comparateur.",
                "Estimate uses probes on one level, without loops. Start excluded. Allow 2 GT (0.1 s) per comparator."));
        p.live(() -> {
            var nodes = nodes(s);
            var b = new StringJoiner(", ");
            for (int i=0;i<nodes.size();i++) {
                var node=nodes.get(i);
                if ((node.wire() || node.delay()>0) && CircuitReport.isolated(nodes,i)) b.add(label(s,i));
            }
            return b.length()==0 ? "" : tr("Aucun voisin compatible sondé · ","No compatible neighbor with a probe · ")+b
                    +tr(" · Vérifie les dérivations autour du bloc"," · Check nearby branches");
        });
        if (n >= 3 && source != destination) gate(p,s,n);
    }

    private void gate(Panel p,CircuitSession s,int n) {
        p.toggle(tr("Résultats mesurés","Measured outputs"),showGate,() -> {
            showGate=!showGate;
            p.refresh();
        });
        if (!showGate) return;
        while (second == source || second == destination) second = (second+1)%n;
        p.pair(tr("Entrée B ","Input B ")+s.names.get(second),() -> {
            second=(second+1)%n;
            p.refresh();
        },tr("Attendre ","Wait ")+settle+" GT",() -> {
            settle=(settle+1)%17;
            p.refresh();
        });
        p.live(() -> {
            String bits = CircuitReport.truthTable(s.trace.snapshot(),source,second,destination,settle);
            String function = switch (bits) {
                case "0001" -> tr("ET","AND");
                case "0111" -> tr("OU","OR");
                case "0110" -> "XOR";
                case "1110" -> "NAND";
                case "1000" -> "NOR";
                case "1001" -> "XNOR";
                default -> bits.contains("!") ? tr("! résultat variable · garde les entrées fixes","! output varies · hold the inputs steady")
                        : bits.contains("?") ? tr("? essai manquant · teste les autres combinaisons","? missing result · try the remaining combinations") : tr("Autre table","Other table");
            };
            return s.names.get(source)+" + "+s.names.get(second)+" → "+s.names.get(destination)
                    +"\n00 01 10 11 → "+bits+"\n"
                    +(bits.contains("!") || bits.contains("?") ? "" : tr("Compatible avec ","Matches "))+function;
        });
        p.text(tr("Teste 00, 01, 10 et 11. Garde les entrées fixes pendant le délai. Vérifie le câblage toi-même.",
                "Test 00, 01, 10 and 11. Hold inputs steady during the delay. Check wiring yourself."));
    }

    private record Trial(PerformanceSample sample,String region) {
        static Trial read(CircuitSession s,List<SignalTrace.Frame> data) {
            var sample=PerformanceSample.read(data,s.pins.size(),s.mspt,used());
            var counts=new java.util.TreeMap<String,Integer>();
            for (int i=0;i<s.pins.size();i++) {
                var pos=s.pins.get(i).pos();
                String key=(pos.getX()>>4)+", "+(pos.getZ()>>4);
                counts.put(key,counts.getOrDefault(key,0)+sample.activity().perChannel().get(i));
            }
            var best=counts.entrySet().stream().max(java.util.Map.Entry.comparingByValue());
            String region=best.map(e -> e.getKey()+" · "+e.getValue()).orElse("");
            return new Trial(sample,region);
        }

        String summary() {
            var a=sample.activity();
            return fmt("%.2f s · %d GT · %d Δ · %d ?",a.seconds(),a.intervals(),a.changes(),a.missing())
                    +"\n"+rate(sample.changesPerTick())+" Δ/GT"
                    +(a.changes()==0 ? "" : tr(" · pic "," · peak ")+a.peak()+" @ "+a.peakTick()+" GT"
                    +tr("\nSecteur actif ","\nActive area ")+region+" Δ");
        }

        String frozen() {
            return summary()+fmt("\n%.2f TPS · %.2f MSPT · %d MiB",sample.activity().tps(),sample.mspt(),sample.usedMiB());
        }
    }

    private String activity(CircuitSession s) {
        var data=s.trace.snapshot();
        if (data.isEmpty()) return tr("Pose une sonde pour commencer.","Place a probe to start.");
        if (measured!=data) {
            measured=data;
            current=Trial.read(s,data);
        }
        return current.summary();
    }

    private String variation(CircuitSession s) {
        if (before==null) return "";
        if (after==null) {
            var data=s.trace.snapshot();
            int size=before.sample.frames();
            if (data.size()<size) return tr("Rejoue le même signal · ","Repeat the same signal · ")
                    +Math.max(0,data.size()-1)+"/"+(size-1)+" GT";
            if (data.getFirst().tick!=s.started)
                return tr("Début perdu · relance l’essai depuis le début","Recording started too late. Restart the trial.");
            after=Trial.read(s,data.subList(0,size));
        }
        if (!after.sample.complete()) return tr("Essai incomplet · vérifie les sondes puis recommence",
                "Trial incomplete. Check your probes and try again.");
        var d=after.sample.since(before.sample);
        return tr("Essai · ","Trial · ")+after.frozen()+tr("\nÉcart par rapport au premier essai","\nChange since first run")
                +fmt("\n%+d Δ · %+.3f Δ/GT · %+.2f s\n%+.2f TPS · %+.2f MSPT · %+d MiB",
                        d.changes(),d.changesPerTick(),d.seconds(),d.tps(),d.mspt(),d.usedMiB());
    }

    void performance(Panel p,CircuitSession s) {
        if (!Permissions.allowed(Permissions.Right.ADVANCED)) {
            p.text(tr("Enregistrements désactivés · vérifie Réglages → Droits","Recording is off. Check Settings → Rights."));
            return;
        }
        p.heading(tr("Activité des sondes","Probe activity"));
        if (s.pins.isEmpty()) {
            p.text(tr("Aucune sonde · pose une sonde sur un fil ou un bloc","Place a probe on a wire or block."));
            return;
        }
        p.live(() -> activity(s));
        p.button(tr("Garder comme référence et relancer","Save as baseline and restart"), () -> {
            var reference=Trial.read(s,s.trace.snapshot());
            if (!reference.sample.complete()) {
                p.message(tr("Tracé trop court ou incomplet · recommence avec les sondes visibles",
                        "The trace is too short or incomplete. Try again with the probes in view."));
                return;
            }
            before=reference;
            after=null;
            InstrumentTools.restart(s);
            p.refresh();
        });
        if (before!=null) {
            p.live(() -> variation(s));
            p.text(tr("Référence · ","Baseline · ")+before.frozen());
        }
        p.button(tr("Effacer et recommencer","Clear and restart"), () -> {
            before=after=null;
            InstrumentTools.restart(s);
            p.message("");
            p.refresh();
        });
        p.text(tr("Δ compte les changements mesurés. TPS = GT par seconde. MSPT = temps moyen du serveur pour un tick, en millisecondes. La mémoire indique ce que Java utilise maintenant. De nombreux changements ne prouvent pas un ralentissement.",
                "Δ counts measured changes. TPS means game ticks per second. MSPT tells you how many milliseconds the server takes per tick on average. Memory shows Java usage now. Many changes alone don’t prove lag."));
        p.text(tr("Garde la même durée en GT. Reproduis le signal de référence. Le mod ne vérifie pas les entrées.",
                "Use the same duration in game ticks. Repeat the baseline signal. Inputs aren’t checked automatically."));
    }

    private static long used() {
        Runtime rt = Runtime.getRuntime();
        return (rt.totalMemory()-rt.freeMemory())/1048576;
    }
}
