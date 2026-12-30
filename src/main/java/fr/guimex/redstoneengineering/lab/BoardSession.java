package fr.guimex.redstoneengineering.lab;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

import static fr.guimex.redstoneengineering.lab.LogicBoard.*;

/** La simulation ne dépend ni du rendu, ni de Minecraft. Un pas inverse les horloges. */
public final class BoardSession {
    private record Snapshot(LogicBoard board, Map<Integer,Integer> memory, long tick) {}
    private final ArrayDeque<Snapshot> past = new ArrayDeque<>();
    private final ArrayDeque<Snapshot> future = new ArrayDeque<>();
    private Snapshot current = new Snapshot(LogicBoard.empty(), Map.of(), 0);
    private Signals signals = new Signals(current);

    public LogicBoard board() { return current.board; }
    public long tick() { return current.tick; }
    public int read(int id, int port) { return signals.read(new Port(id,port)); }
    public int input(int id, int port) { return signals.input(id,port); }

    private void restore(Snapshot state) {
        current = state;
        signals = new Signals(state);
    }

    private void remember() {
        if (past.size() == 80) past.removeFirst();
        past.addLast(current);
        future.clear();
    }

    public boolean undo() {
        if (past.isEmpty()) return false;
        future.addLast(current);
        restore(past.removeLast());
        return true;
    }

    public boolean redo() {
        if (future.isEmpty()) return false;
        past.addLast(current);
        restore(future.removeLast());
        return true;
    }

    public void edit(LogicBoard next) {
        if (next.equals(board())) return;
        remember();
        var memory = new HashMap<Integer,Integer>();
        for (var n : next.nodes()) {
            if (!n.kind().storage() || !current.memory.containsKey(n.id())) continue;
            var old=board().node(n.id());
            if (n.kind()==old.kind() && n.width()==old.width()) memory.put(n.id(),current.memory.get(n.id()));
        }
        restore(new Snapshot(next,Map.copyOf(memory),current.tick));
    }

    public void load(LogicBoard next) {
        remember();
        restore(new Snapshot(next,Map.of(),0));
    }

    public void reset() {
        if (tick()==0 && current.memory.isEmpty()) return;
        remember();
        restore(new Snapshot(board(),Map.of(),0));
    }

    /** Le schéma de bibliothèque reste indépendant de l’état d’une simulation. */
    private static final String HEADER = "RE-SESSION-1 ";

    public String save() {
        String document=board().encode();
        if (tick()==0 && current.memory.isEmpty()) return document;
        var out=new StringBuilder(HEADER).append(tick());
        for (var n:board().nodes()) if (n.kind().storage())
            out.append(' ').append(n.id()).append('=').append(current.memory.getOrDefault(n.id(),0));
        out.append('\n').append(document);
        if (out.length()>65536) throw new IllegalArgumentException("sessionSize");
        return out.toString();
    }

    private static Snapshot decode(String data) {
        if (data.length()>65536) throw new IllegalArgumentException("limit");
        if (!data.startsWith(HEADER)) return new Snapshot(LogicBoard.decode(data),Map.of(),0);
        int end=data.indexOf('\n');
        if (end<HEADER.length() || end>4096) throw new IllegalArgumentException("format");
        String[] fields=data.substring(HEADER.length(),end).split(" ",-1);
        long time=Long.parseLong(fields[0]);
        if (time<0 || time>Long.MAX_VALUE/2) throw new IllegalArgumentException("format");
        var graph=LogicBoard.decode(data.substring(end+1));
        var memory=new HashMap<Integer,Integer>();
        int index=1;
        for (var node:graph.nodes()) {
            if (!node.kind().storage()) continue;
            String prefix=node.id()+"=";
            if (index>=fields.length || !fields[index].startsWith(prefix))
                throw new IllegalArgumentException("format");
            int value=Integer.parseInt(fields[index++].substring(prefix.length()));
            if (value<UNKNOWN || value>=(1<<node.width())) throw new IllegalArgumentException("value");
            memory.put(node.id(),value);
        }
        if (index!=fields.length) throw new IllegalArgumentException("format");
        return new Snapshot(graph,Map.copyOf(memory),time);
    }

    public void open(String data) {
        Snapshot saved=decode(data);
        remember();
        restore(saved);
    }

    /** Une copie adopte l’horloge du circuit hôte et garde ses propres registres. */
    public void insert(String data,int x,int y) {
        Snapshot saved=decode(data);
        var next=board().insert(saved.board,x,y);
        var memory=new HashMap<>(current.memory);
        int first=board().nodes().size();
        for (int i=0;i<saved.board.nodes().size();i++) {
            var n=saved.board.nodes().get(i);
            if (n.kind().storage()) memory.put(next.nodes().get(first+i).id(),saved.memory.getOrDefault(n.id(),0));
        }
        remember();
        restore(new Snapshot(next,Map.copyOf(memory),tick()));
    }

    public void setInput(int id, int value) {
        Node node = board().node(id);
        if (node.kind()!=Kind.INPUT) throw new IllegalArgumentException("input");
        if (value == node.value()) return;
        var next = board().replace(node.input(value));
        remember();
        advance(next,current.tick);
    }

    public void manualStep() {
        remember();
        step();
    }

    public void step() {
        future.clear();
        advance(board(),Math.incrementExact(current.tick));
    }

    private void advance(LogicBoard next, long time) {
        // Lire tous les registres avant de publier la moindre nouvelle sortie.
        var nextSignals = new Signals(new Snapshot(next,current.memory,time));
        var memory = new HashMap<>(current.memory);
        for (var n : next.nodes()) {
            if (!n.kind().storage()) continue;
            int id = n.id(), clk = n.inputs()-1;
            if (signals.input(id,clk)!=0 || nextSignals.input(id,clk)!=1) continue;
            int a = nextSignals.input(id,0);
            int b = n.kind()==Kind.JK ? nextSignals.input(id,1) : 0;
            int old = current.memory.getOrDefault(id,0);
            int value;
            if (a == UNKNOWN || b == UNKNOWN) value = UNKNOWN;
            else if (n.kind()==Kind.T || n.kind()==Kind.JK && a==b)
                value = old == UNKNOWN ? UNKNOWN : old ^ a;
            else value = a;
            memory.put(id,value);
        }
        restore(new Snapshot(next,Map.copyOf(memory),time));
    }

    private static final class Signals {
        private final Snapshot state;
        private final Map<Integer,Node> nodes = new HashMap<>();
        private final Map<Port,Port> incoming = new HashMap<>();
        private final Map<Port,Integer> values = new HashMap<>();

        Signals(Snapshot state) {
            this.state = state;
            for (var n : state.board.nodes()) nodes.put(n.id(),n);
            for (var link : state.board.links()) incoming.put(link.to(),link.from());
        }

        int input(int id, int pin) {
            var port = incoming.get(new Port(id,pin));
            return port == null ? UNKNOWN : read(port);
        }

        int read(Port port) {
            Integer cached = values.get(port);
            if (cached != null) return cached;
            int value = evaluate(nodes.get(port.id()),port.pin());
            values.put(port,value);
            return value;
        }

        int evaluate(Node n, int pin) {
            int id = n.id();
            Kind kind = n.kind();
            if (kind==Kind.INPUT) return incoming.containsKey(new Port(id,0)) ? input(id,0) : n.value();
            if (kind==Kind.CLOCK) return (int)(state.tick & 1);
            if (kind==Kind.ROM) {
                int address = 0;
                for (int i = 0; i < n.inputs(); i++) {
                    int part = input(id,i);
                    if (part == UNKNOWN) return UNKNOWN;
                    address = (address << n.inputWidth(i)) | part;
                }
                var words = n.rom().image().words();
                if (address >= words.size()) return UNKNOWN;
                // Un port contient au plus huit bits, même si le mot dépasse 64 bits.
                int end = n.width() - 8 * (n.outputs() - pin - 1);
                return Integer.parseInt(words.get(address).bits(),end - n.outputWidth(pin),end,2);
            }
            if (kind.storage()) return state.memory.getOrDefault(id,0);
            if (kind==Kind.MUX) {
                int select = input(id,2);
                return select==UNKNOWN ? UNKNOWN : input(id,select);
            }
            if (kind==Kind.JOIN) {
                int word=0;
                for (int i=0;i<n.width();i++) {
                    int bit = input(id,i);
                    if (bit==UNKNOWN) return UNKNOWN;
                    word = (word<<1) | bit;
                }
                return word;
            }
            int a = input(id,0), b = n.inputs()>1 ? input(id,1) : 0;
            if (a==UNKNOWN || b==UNKNOWN) return UNKNOWN;
            return switch (kind) {
                case OUTPUT, WIRE -> a;
                case SPLIT -> (a >>> (n.width()-1-pin)) & 1;
                case DECODE -> (2*a+b)==pin ? 1 : 0;
                case NAND -> 1-Circuit.Gate.AND.eval(a,b);
                case NOR -> 1-Circuit.Gate.OR.eval(a,b);
                case XNOR -> 1-Circuit.Gate.XOR.eval(a,b);
                default -> Circuit.Gate.valueOf(kind.name()).eval(a,b);
            };
        }
    }
}
