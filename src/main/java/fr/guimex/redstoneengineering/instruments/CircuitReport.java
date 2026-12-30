package fr.guimex.redstoneengineering.instruments;

import fr.guimex.redstoneengineering.instruments.SignalTrace.Frame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Analyses bornées aux échantillons et blocs explicitement choisis. */
public final class CircuitReport {
    private CircuitReport() {}

    public record Activity(int changes, int peak, long peakTick, int missing, int intervals,
                           double seconds, List<Integer> perChannel) {
        public Activity { perChannel = List.copyOf(perChannel); }
        public double tps() { return seconds > 0 ? intervals / seconds : Double.NaN; }
    }

    /** Compare uniquement deux ticks contigus connus. Un changement analogique compte même sans front. */
    public static Activity activity(List<Frame> data, int width) {
        int[] counts = new int[width];
        int total = 0, peak = 0, holes = 0, intervals = 0;
        long peakTick = -1;
        double seconds = 0;
        Frame prev = null;
        for (Frame f : data) {
            int changes = 0;
            if (prev != null && f.tick == prev.tick + 1) {
                intervals++;
                seconds += (f.nanos - prev.nanos) / 1e9;
            }
            for (int i = 0; i < width; i++) {
                if (f.level(i) < 0) holes++;
                else if (prev != null && f.follows(prev, i) && f.level(i) != prev.level(i)) {
                    changes++;
                    counts[i]++;
                }
            }
            if (changes > peak) { peak = changes; peakTick = f.tick; }
            total += changes;
            prev = f;
        }
        return new Activity(total, peak, peakTick, holes, intervals, seconds,
                Arrays.stream(counts).boxed().toList());
    }

    /** Deux sorties dont les activations ont été déclarées mutuellement exclusives. */
    public static long overlap(List<Frame> data, int a, int b) {
        if (a == b) return -1;
        for (var f : data) if (f.level(a) > 0 && f.level(b) > 0) return f.tick;
        return -1;
    }

    /** Huit extinctions observées sur une fenêtre contiguë de 60 GT au plus. */
    public static int torchFalls(List<Frame> data,int channel,long componentSince) {
        int falls=0;
        for (int i=data.size()-1;i>0 && data.getLast().tick-data.get(i).tick<=60;i--) {
            Frame frame=data.get(i), prev=data.get(i-1);
            if (prev.tick<componentSince || !frame.follows(prev,channel)) break;
            if (frame.level(channel)==0 && prev.level(channel)>0) falls++;
        }
        return falls;
    }

    /** Une transition au moins est nécessaire pour soupçonner une redondance. */
    public static int twin(List<Frame> data, int selected, int width) {
        if (data.size() < 4) return -1;
        candidate: for (int k = 0; k < width; k++) {
            if (k == selected) continue;
            boolean changed = false;
            Frame prev = null;
            for (var f : data) {
                if (f.level(k) < 0 || f.level(k) != f.level(selected)
                        || prev != null && !f.follows(prev, k)) continue candidate;
                if (prev != null && prev.level(k) != f.level(k)) changed = true;
                prev = f;
            }
            if (changed) return k;
        }
        return -1;
    }

    /** Les fils sont bidirectionnels. Une diode reçoit par l'arrière et émet vers sa sortie. */
    public record Node(int x, int y, int z, boolean wire, int dx, int dz, int delay) {
        private boolean reaches(Node next) {
            int xStep = next.x - x, zStep = next.z - z;
            return y == next.y && Math.abs(xStep) + Math.abs(zStep) == 1
                    && (wire || xStep == dx && zStep == dz)
                    && (next.wire || xStep == next.dx && zStep == next.dz);
        }
    }

    public record Path(List<Integer> channels, int delay) {
        public Path { channels = List.copyOf(channels); }
    }

    /** Recherche des chemins horizontaux plausibles les plus courts, par nombre de cases. */
    public static Path route(List<Node> nodes, int source, int destination) {
        if (source == destination || source < 0 || destination < 0
                || source >= nodes.size() || destination >= nodes.size()) return new Path(List.of(), 0);
        int[] previous = new int[nodes.size()];
        Arrays.fill(previous, -1);
        previous[source] = source;
        var queue = new ArrayList<Integer>();
        queue.add(source);
        for (int i = 0; i < queue.size(); i++) {
            int from = queue.get(i);
            for (int j = 0; j < nodes.size(); j++) {
                if (previous[j] < 0 && nodes.get(from).reaches(nodes.get(j))) {
                    previous[j] = from;
                    queue.add(j);
                }
            }
        }
        if (previous[destination] < 0) return new Path(List.of(), 0);
        int delay = 0;
        var path = new ArrayList<Integer>();
        for (int k = destination; k != source; k = previous[k]) {
            path.addFirst(k);
            delay += nodes.get(k).delay;
        }
        path.addFirst(source);
        return new Path(path, delay);
    }

    /** Famille de chemins simples observables, sans supposer de propagation dans une boucle. */
    public record Branches(Path slowest, int count, boolean truncated) {}

    /** Compare aussi les détours. Le bornage reste explicite si une grille est très connectée. */
    public static Branches branches(List<Node> nodes, int source, int destination) {
        if (source < 0 || destination < 0) return new Branches(new Path(List.of(),0),0,false);
        return new Search(nodes).find(source,destination);
    }

    /** Compare les connexions entre tous les couples de sondes, sur demande du joueur. */
    public static Branches slowest(List<Node> nodes) {
        return new Search(nodes).find(-1,-1);
    }

    private static final class Search {
        private final List<Node> nodes;
        private final boolean[] visited;
        private final List<Integer> path = new ArrayList<>();
        private Path best = new Path(List.of(),0);
        private int remaining = 4096;
        private int count;
        private boolean truncated;

        Search(List<Node> nodes) {
            if (nodes.size() > 32) throw new IllegalArgumentException("width");
            this.nodes = nodes;
            visited = new boolean[nodes.size()];
        }

        Branches find(int source, int destination) {
            if (source < 0 && destination < 0) {
                for (int i = 0; i < nodes.size() && !truncated; i++) visit(i,-1,0);
            } else if (source >= 0 && destination >= 0 && source != destination
                    && source < nodes.size() && destination < nodes.size()) {
                visit(source,destination,0);
            }
            return new Branches(best,count,truncated);
        }

        private void visit(int at, int destination, int delay) {
            if (remaining-- <= 0) { truncated = true; return; }
            visited[at] = true;
            path.add(at);
            if (path.size() > 1 && (at == destination || destination < 0)) {
                count++;
                if (best.channels().isEmpty() || delay > best.delay()
                        || delay == best.delay() && path.size() > best.channels().size())
                    best = new Path(path,delay);
            }
            if (at != destination) {
                for (int i = 0; i < nodes.size() && !truncated; i++) {
                    if (!visited[i] && nodes.get(at).reaches(nodes.get(i)))
                        visit(i,destination,delay + nodes.get(i).delay());
                }
            }
            path.removeLast();
            visited[at] = false;
        }
    }

    /** Préférer une extrémité sans alimentation amont sondée. L'hypothèse reste corrigible. */
    public static int suggestInput(List<Node> nodes, int destination) {
        int best = -1, fewest = Integer.MAX_VALUE, length = 0;
        for (int i = 0; i < nodes.size(); i++) {
            var path = route(nodes,i,destination).channels();
            if (path.isEmpty()) continue;
            int feeding = 0;
            for (int j = 0; j < nodes.size(); j++) {
                if (j != path.get(1) && nodes.get(j).reaches(nodes.get(i))) feeding++;
            }
            if (feeding < fewest || feeding == fewest && path.size() > length) {
                best = i;
                fewest = feeding;
                length = path.size();
            }
        }
        return best;
    }

    /**
     * Table du sous-circuit vu depuis trois sondes. Après chaque changement d'entrée,
     * attendre le nombre convenu de GT consécutifs. ? signifie inconnu et ! contradictoire.
     */
    public static String truthTable(List<Frame> data, int first, int second, int output, int settle) {
        if (first == second || first == output || second == output || settle < 0 || settle > SignalTrace.CAPACITY)
            throw new IllegalArgumentException("table");
        char[] result = {'?','?','?','?'};
        int previous = -1, stable = 0;
        long tick = -1;
        for (Frame frame : data) {
            if (frame.level(first) < 0 || frame.level(second) < 0 || frame.level(output) < 0) {
                previous = -1;
                continue;
            }
            int input = (frame.level(first) > 0 ? 2 : 0) + (frame.level(second) > 0 ? 1 : 0);
            stable = input == previous && frame.tick == tick + 1 ? stable + 1 : 0;
            previous = input;
            tick = frame.tick;
            if (stable < settle) continue;
            char value = frame.level(output) == 0 ? '0' : '1';
            result[input] = result[input] == '?' || result[input] == value ? value : '!';
        }
        return new String(result);
    }

    /** Une lacune est distincte d'un retrait de bloc, représenté par une case d'air observée. */
    public record Component(String key, int delay, String flow, String sides, boolean locked) {
        public boolean differsFrom(Component other) {
            return !key.isBlank() && !other.key.isBlank() && !equals(other);
        }
    }

    public static boolean isolated(List<Node> nodes, int at) {
        Node node = nodes.get(at);
        for (Node other : nodes) if (node.reaches(other) || other.reaches(node)) return false;
        return true;
    }
}
