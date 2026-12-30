package fr.guimex.redstoneengineering.lab;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Schéma immuable. Les fils utilisent les identifiants des ports, jamais les positions de dessin. */
public final class LogicBoard {
    private final List<Node> nodes;
    private final List<Link> links;
    private final Map<Integer,Node> index;

    /** Le simulateur garde les nœuds réels. Seuls les ports publics traversent la façade. */
    public record Chip(String name,List<Integer> members,List<Integer> inputs,List<Integer> outputs) {
        public Chip {
            members=List.copyOf(members);
            inputs=List.copyOf(inputs);
            outputs=List.copyOf(outputs);
            check(!name.isBlank() && name.length()<=24 && name.chars().noneMatch(Character::isISOControl),"name");
            check(!members.isEmpty() && !outputs.isEmpty(),"outputs");
        }
        public int anchor() { return members.getFirst(); }
        private Chip remap(Map<Integer,Integer> ids) {
            return new Chip(name,members.stream().map(ids::get).toList(),
                    inputs.stream().map(ids::get).toList(),outputs.stream().map(ids::get).toList());
        }
    }
    private final List<Chip> chips;
    private final Map<Integer,Chip> owners;
    public List<Chip> chips() { return chips; }
    public Chip chip(int id) { return owners.get(id); }
    public boolean visible(Node n) { return chip(n.id)==null || chip(n.id).anchor()==n.id; }

    public List<Node> nodes() { return nodes; }
    public List<Link> links() { return links; }

    @Override public boolean equals(Object other) {
        return other instanceof LogicBoard b && nodes.equals(b.nodes) && links.equals(b.links) && chips.equals(b.chips);
    }

    @Override public int hashCode() { return 31*nodes.hashCode()+links.hashCode()+chips.hashCode(); }

    public static final int UNKNOWN = -1;
    public static final int LIMIT = 160;
    private static final int DOCUMENT_LIMIT = 65536;
    private static final String ORIGINAL = "RE-BOARD-1";
    private static final String WITH_ROM = "RE-BOARD-ROM-1";

    public enum Kind {
        INPUT, OUTPUT, WIRE, NOT, AND, OR, XOR, NAND, NOR, XNOR, SUM, CARRY,
        CLOCK, D, T, JK, REGISTER, MUX, DECODE, SPLIT, JOIN, ROM;

        public boolean storage() { return this == D || this == T || this == JK || this == REGISTER; }
        public boolean bus() {
            return switch (this) {
                case INPUT, OUTPUT, WIRE, REGISTER, MUX, SPLIT, JOIN -> true;
                default -> false;
            };
        }
    }

    /** Mémoire virtuelle. Les adresses de fin non programmées restent inconnues. */
    public record Rom(String profile, Assembler.Image image, int capacity) {
        public Rom {
            if (profile == null || image == null) throw new IllegalArgumentException("rom");
            check(capacity >= image.words().size() && capacity <= 4096, "capacity");
            check((long)image.width() * image.words().size() + profile.length() <= DOCUMENT_LIMIT, "limit");
            Assembler.validate(profile,image);
        }

        /** Une mémoire d'un seul mot garde une broche, à relier au zéro. */
        public int addressWidth() {
            return Math.max(1,Integer.SIZE - Integer.numberOfLeadingZeros(capacity - 1));
        }

        private String encodedProfile() {
            return Base64.getEncoder().encodeToString(profile.getBytes(StandardCharsets.UTF_8));
        }

        private void append(StringBuilder out) {
            out.append(' ').append(capacity).append(' ').append(encodedProfile());
            for (var word : image.words()) out.append(' ').append(word.line()).append(':').append(word.bits());
        }

        private static Rom read(String[] fields, int width) {
            check(fields.length <= 7 + 4096, "limit");
            String profile = new String(Base64.getDecoder().decode(fields[6]),StandardCharsets.UTF_8);
            var words = new ArrayList<Assembler.Word>();
            for (int i = 7; i < fields.length; i++) {
                String entry = fields[i];
                int colon = entry.indexOf(':');
                check(colon > 0, "format");
                words.add(new Assembler.Word(i - 7,entry.substring(colon + 1),number(entry.substring(0,colon))));
            }
            var rom = new Rom(profile,new Assembler.Image(width,words),number(fields[5]));
            check(rom.encodedProfile().equals(fields[6]),"format");
            return rom;
        }
    }

    public record Port(int id, int pin) {}
    public record Link(Port from, Port to) {}
    public record Node(int id, Kind kind, int x, int y, int width, int value, Rom rom) {
        public Node(int id, Kind kind, int x, int y, int width, int value) {
            this(id,kind,x,y,width,value,null);
        }

        public Node {
            if (kind==null) throw new IllegalArgumentException("kind");
            check(id > 0 && id < 1_000_000 && x >= -30000 && x <= 30000
                    && y >= -30000 && y <= 30000, "position");
            check((kind == Kind.ROM) == (rom != null), "rom");
            if (rom != null) check(width == rom.image.width(), "width");
            else check(width >= 1 && width <= 8 && (kind.bus() || width == 1), "width");
            check(kind == Kind.INPUT ? value >= 0 && value < 1 << width : value == 0, "value");
        }
        public int inputs() {
            return switch (kind) {
                case ROM -> (rom.addressWidth() + 7) / 8;
                case CLOCK -> 0;
                case INPUT, OUTPUT, WIRE, NOT, SPLIT -> 1;
                case JK, MUX -> 3;
                case JOIN -> width;
                default -> 2;
            };
        }
        public int outputs() {
            return switch (kind) {
                case ROM -> (width + 7) / 8;
                case SPLIT -> width;
                case DECODE -> 4;
                default -> 1;
            };
        }
        public int inputWidth(int pin) {
            return switch (kind) {
                case ROM -> slice(rom.addressWidth(),pin);
                case JOIN -> 1;
                case REGISTER, MUX -> pin == inputs()-1 ? 1 : width;
                default -> width;
            };
        }
        public int outputWidth() { return outputWidth(0); }
        public int outputWidth(int pin) {
            if (kind == Kind.ROM) return slice(width,pin);
            return kind == Kind.SPLIT ? 1 : width;
        }

        // Les octets de poids faible sont complets. La tranche du haut contient les bits restants.
        private static int slice(int bits, int pin) {
            check(pin >= 0 && pin < (bits + 7) / 8, "port");
            return pin == 0 ? 1 + (bits - 1) % 8 : 8;
        }

        public Node at(int nx, int ny) { return new Node(id,kind,nx,ny,width,value,rom); }
        public Node input(int v) { return new Node(id,kind,x,y,width,v,rom); }
    }

    public LogicBoard(List<Node> parts, List<Link> wires) { this(parts,wires,List.of()); }

    public LogicBoard(List<Node> parts,List<Link> wires,List<Chip> groups) {
        chips=List.copyOf(groups);
        nodes = List.copyOf(parts);
        links = List.copyOf(wires);
        check(nodes.size() <= LIMIT && links.size() <= LIMIT * 8, "limit");
        var ids = new HashMap<Integer, Node>();
        // Majorant peu coûteux. Vérifier la taille exacte seulement près de la limite du carnet.
        long budget = WITH_ROM.length() + nodes.size() * 48L + links.size() * 28L;
        for (var n : nodes) {
            check(ids.put(n.id,n) == null, "duplicate");
            if (n.rom != null) budget += 4L * n.rom.profile.length()
                    + (n.width + 12L) * n.rom.image.words().size();
        }
        var groupsById=new HashMap<Integer,Chip>();
        for (var chip:chips) {
            for (int id:chip.members) check(ids.containsKey(id) && groupsById.put(id,chip)==null,"format");
            for (int id:chip.inputs) check(groupsById.get(id)==chip && ids.get(id).kind==Kind.INPUT,"format");
            for (int id:chip.outputs) check(groupsById.get(id)==chip && ids.get(id).kind==Kind.OUTPUT,"format");
            check(new HashSet<>(chip.inputs).size()==chip.inputs.size()
                    && new HashSet<>(chip.outputs).size()==chip.outputs.size(),"format");
        }
        owners=Map.copyOf(groupsById);
        if (budget > DOCUMENT_LIMIT || !chips.isEmpty()) encode();
        index = Map.copyOf(ids);
        var sources = new HashSet<Port>();
        var dependencies = new HashMap<Integer,List<Integer>>();
        for (var link : links) {
            var a = ids.get(link.from.id);
            var b = ids.get(link.to.id);
            if (a==null || b==null) throw new IllegalArgumentException("port");
            if (chip(a.id)!=chip(b.id)) {
                check(chip(a.id)==null || chip(a.id).outputs.contains(a.id),"port");
                check(chip(b.id)==null || chip(b.id).inputs.contains(b.id),"port");
            }
            check(link.from.pin >= 0 && link.from.pin < a.outputs()
                    && link.to.pin >= 0 && link.to.pin < b.inputs(), "port");
            check(a.outputWidth(link.from.pin) == b.inputWidth(link.to.pin), "width");
            check(sources.add(link.to), "duplicate");
            if (!b.kind.storage()) dependencies.computeIfAbsent(b.id, _ -> new ArrayList<>()).add(a.id);
        }
        var done = new HashSet<Integer>();
        for (var n : nodes) visit(n.id, dependencies, new HashSet<>(), done);
    }

    private static void visit(int id, Map<Integer,List<Integer>> dependencies, Set<Integer> chain, Set<Integer> done) {
        if (done.contains(id)) return;
        check(chain.add(id), "cycle");
        for (int source : dependencies.getOrDefault(id,List.of())) visit(source,dependencies,chain,done);
        chain.remove(id);
        done.add(id);
    }

    private static void check(boolean ok, String code) {
        if (!ok) throw new IllegalArgumentException(code);
    }

    public static LogicBoard empty() { return new LogicBoard(List.of(),List.of()); }
    public int nextId() { return nodes.stream().mapToInt(n -> n.id()).max().orElse(0)+1; }
    public Node node(int id) {
        var n=index.get(id);
        if (n==null) throw new IllegalArgumentException("port");
        return n;
    }

    public LogicBoard add(Kind kind, int x, int y, int width) {
        var next = new ArrayList<>(nodes);
        next.add(new Node(nextId(),kind,x,y,width,0));
        return new LogicBoard(next,links,chips);
    }

    /** Place une ROM et conserve son profil avec l'image assemblée. */
    public LogicBoard addRom(int x, int y, Rom rom) {
        var next = new ArrayList<>(nodes);
        next.add(new Node(nextId(),Kind.ROM,x,y,rom.image.width(),0,rom));
        return new LogicBoard(next,links,chips);
    }

    /** Le nouveau contenu doit respecter la géométrie de la mémoire et de ses fils. */
    public LogicBoard reloadRom(int id, Rom rom) {
        Node part = node(id);
        check(part.kind == Kind.ROM, "rom");
        check(rom.image.width() == part.width, "width");
        check(rom.capacity == part.rom.capacity, "capacity");
        return replace(new Node(id,Kind.ROM,part.x,part.y,part.width,0,rom));
    }

    public LogicBoard replace(Node node) {
        var next = new ArrayList<>(nodes);
        next.set(next.indexOf(node(node.id)),node);
        return new LogicBoard(next,links,chips);
    }

    public LogicBoard remove(int id) {
        return remove(Set.of(id));
    }

    public LogicBoard remove(Set<Integer> ids) {
        var removed=new HashSet<>(ids);
        for (int id:ids) if (chip(id)!=null) removed.addAll(chip(id).members);
        return new LogicBoard(nodes.stream().filter(n -> !removed.contains(n.id)).toList(),
                links.stream().filter(l -> !removed.contains(l.from.id) && !removed.contains(l.to.id)).toList(),
                chips.stream().filter(g->!removed.contains(g.anchor())).toList());
    }

    public LogicBoard unplug(Port input) {
        return new LogicBoard(nodes,links.stream().filter(l -> !l.to.equals(input)).toList(),chips);
    }

    public LogicBoard connect(Port from, Port to) {
        var next = new ArrayList<>(unplug(to).links);
        next.add(new Link(from,to));
        return new LogicBoard(nodes,next,chips);
    }

    /** Insertion dépliée. Chaque copie possède ses propres fils et ses propres mémoires. */
    public LogicBoard insert(LogicBoard block, int x, int y) {
        check(!block.nodes.isEmpty(), "empty");
        int dx = x - block.nodes.stream().filter(block::visible).mapToInt(n -> n.x()).min().orElseThrow();
        int dy = y - block.nodes.stream().filter(block::visible).mapToInt(n -> n.y()).min().orElseThrow();
        var ids = new HashMap<Integer,Integer>();
        var all = new ArrayList<>(nodes);
        int next = nextId();
        for (var n : block.nodes) {
            ids.put(n.id,next);
            var anchor=block.visible(n)?n:block.node(block.chip(n.id).anchor());
            all.add(new Node(next++,n.kind,anchor.x+dx,anchor.y+dy,n.width,n.value,n.rom));
        }
        var wires = new ArrayList<>(links);
        for (var l : block.links) wires.add(new Link(new Port(ids.get(l.from.id),l.from.pin),
                new Port(ids.get(l.to.id),l.to.pin)));
        var groups=new ArrayList<>(chips);
        for (var group:block.chips) groups.add(group.remap(ids));
        return new LogicBoard(all,wires,groups);
    }

    public LogicBoard insertChip(LogicBoard source,String name,int x,int y) {
        var order=java.util.Comparator.comparingInt((Node n)->n.y).thenComparingInt(n->n.x).thenComparingInt(n->n.id);
        var connected=new HashSet<Integer>();
        for (var link:source.links) connected.add(link.to.id);
        var inputs=source.nodes.stream().filter(n->source.chip(n.id)==null && n.kind==Kind.INPUT
                && !connected.contains(n.id)).sorted(order).map(n->n.id).toList();
        var outputs=source.nodes.stream().filter(n->source.chip(n.id)==null && n.kind==Kind.OUTPUT)
                .sorted(order).map(n->n.id).toList();
        var chip=new Chip(name.strip(),source.nodes.stream().map(n->n.id).toList(),inputs,outputs);
        var collapsed=new LogicBoard(source.nodes.stream().map(n->n.at(0,0)).toList(),source.links,List.<Chip>of(chip));
        return insert(collapsed,x,y);
    }

    private static String ids(List<Integer> group) {
        return group.isEmpty()?"-":group.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
    }
    private static List<Integer> ids(String encoded) {
        return encoded.equals("-")?List.of():java.util.Arrays.stream(encoded.split(",",-1)).map(Integer::valueOf).toList();
    }

    public String encode() {
        var text = new StringBuilder(nodes.stream().anyMatch(n -> n.rom != null) ? WITH_ROM : ORIGINAL);
        for (var n : nodes) {
            if (n.rom == null) {
                text.append("\nN ").append(n.id).append(' ').append(n.kind)
                        .append(' ').append(n.x).append(' ').append(n.y).append(' ').append(n.width).append(' ').append(n.value);
            } else {
                text.append("\nR ").append(n.id).append(' ').append(n.x).append(' ').append(n.y).append(' ').append(n.width);
                n.rom.append(text);
                check(text.length() <= DOCUMENT_LIMIT,"limit");
            }
        }
        for (var g:chips) text.append("\nG ").append(Base64.getEncoder().encodeToString(g.name.getBytes(StandardCharsets.UTF_8)))
                .append(' ').append(ids(g.members)).append(' ').append(ids(g.inputs)).append(' ').append(ids(g.outputs));
        for (var l : links) text.append("\nL ").append(l.from.id).append(' ').append(l.from.pin)
                .append(' ').append(l.to.id).append(' ').append(l.to.pin);
        check(text.length() <= DOCUMENT_LIMIT,"limit");
        return text.toString();
    }

    public static LogicBoard decode(String source) {
        check(source.length() <= DOCUMENT_LIMIT,"limit");
        String[] lines = source.split("\n",-1);
        boolean withRom = lines[0].equals(WITH_ROM);
        check((lines[0].equals(ORIGINAL) || withRom) && lines.length <= 1+LIMIT*9,"format");
        var nodes = new ArrayList<Node>();
        var wires = new ArrayList<Link>();
        var groups=new ArrayList<Chip>();
        for (int i=1;i<lines.length;i++) {
            String[] t = lines[i].split(" ",-1);
            if (t[0].equals("N") && t.length==7) nodes.add(new Node(number(t[1]),Kind.valueOf(t[2]),
                    number(t[3]),number(t[4]),number(t[5]),number(t[6])));
            else if (withRom && t[0].equals("R") && t.length >= 8) {
                int width = number(t[4]);
                nodes.add(new Node(number(t[1]),Kind.ROM,number(t[2]),number(t[3]),width,0,Rom.read(t,width)));
            } else if (t[0].equals("G") && t.length==5) {
                groups.add(new Chip(new String(Base64.getDecoder().decode(t[1]),StandardCharsets.UTF_8),ids(t[2]),ids(t[3]),ids(t[4])));
            } else if (t[0].equals("L") && t.length==5) wires.add(new Link(new Port(number(t[1]),number(t[2])),
                    new Port(number(t[3]),number(t[4]))));
            else throw new IllegalArgumentException("format");
        }
        check(!withRom || nodes.stream().anyMatch(n -> n.rom != null),"format");
        return new LogicBoard(nodes,wires,groups);
    }

    private static int number(String value) { return Integer.parseInt(value); }
}

