package fr.guimex.redstoneengineering.client.instruments;

import org.jspecify.annotations.NonNull;
import fr.guimex.redstoneengineering.instruments.SignalTrace;
import fr.guimex.redstoneengineering.lab.Assembler;
import net.minecraft.core.BlockPos;

import java.util.*;
import java.util.function.ToIntFunction;

/** Les listes sont en ordre de poids croissant, les mots affichés en ordre de lecture. */
final class PhysicalCpu {
    static final String CLK="CLK", END="END", ADDRESS="@", WORD="IR";
    record Layout(Map<String,List<@NonNull BlockPos>> ports) {
        Layout {
            var copy=new LinkedHashMap<String,List<@NonNull BlockPos>>();
            ports.forEach((name,row)->{
                if (!name.matches("CLK|END|@|IR|R[0-9]{1,2}") || row.isEmpty() || row.size()>32
                        || new HashSet<>(row).size()!=row.size()
                        || ((name.equals(CLK)||name.equals(END)) && row.size()!=1))
                    throw new IllegalArgumentException(name);
                copy.put(name,List.copyOf(row));
            });
            if (copy.values().stream().mapToInt(row->row.size()).sum()>96
                    || copy.containsKey(CLK) && copy.get(CLK).equals(copy.get(END)))
                throw new IllegalArgumentException("ports");
            ports=Collections.unmodifiableMap(copy);
        }
        Layout with(String key,List<@NonNull BlockPos> bits) {
            var next=new LinkedHashMap<>(ports);
            if (bits.isEmpty()) next.remove(key); else next.put(key,bits);
            return new Layout(next);
        }
        String encode() {
            var b=new StringBuilder("0");
            ports.forEach((name,row)->{
                b.append(';').append(name);
                for (var p:row) b.append(',').append(p.asLong());
            });
            return b.toString();
        }
        static Layout parse(String raw) {
            var rows=raw.split(";");
            if (!rows[0].matches("0|5")) throw new IllegalArgumentException();
            var map=new LinkedHashMap<String,List<@NonNull BlockPos>>();
            for (int i=1;i<rows.length;i++) {
                var cells=rows[i].split(",");
                map.put(cells[0],Arrays.stream(cells).skip(1).map(s->BlockPos.of(Long.parseLong(s))).toList());
            }
            return new Layout(map);
        }
    }

    static List<@NonNull BlockPos> row(BlockPos first,BlockPos next,int width) {
        if (width<1 || width>32) throw new IllegalArgumentException("width");
        var step=next.subtract(Objects.requireNonNull(first));
        var bits=new ArrayList<@NonNull BlockPos>();
        for (int j=0;j<width;j++) bits.add(first.offset(step.multiply(j)));
        return bits;
    }

    record View(Map<String,String> words,SignalTrace.CpuRates rates,List<String> history,int clocks,double hz) {}
    private final SignalTrace trace=new SignalTrace();
    private final Deque<String> events=new ArrayDeque<>();
    private SignalTrace.Frame previous;
    private long last=-1;
    final Layout layout;
    volatile View view;
    PhysicalCpu(Layout layout) { this.layout=layout; }

    void update(long tick,long now,ToIntFunction<BlockPos> read) {
        if (tick==last) return;
        last=tick;
        var words=new LinkedHashMap<String,String>();
        layout.ports.forEach((name,bits)->{
            var b=new StringBuilder();
            for (var p:bits.reversed()) {
                int value=read.applyAsInt(p);
                b.append(value<0?'?':value>0?'1':'0');
            }
            words.put(name,b.toString());
        });
        int clock=bit(words,CLK),end=bit(words,END);
        var frame=new SignalTrace.Frame(tick,now,false,clock,end);
        trace.add(frame);
        if (previous!=null) {
            for (int channel=0;channel<2;channel++)
                if (frame.follows(previous,channel) && frame.rising(previous,channel)) {
                    events.addFirst(tick+" GT · "+(channel==0?CLK:END)+"  @"+decimal(words.get(ADDRESS))
                            +"  IR "+words.getOrDefault(WORD,"—"));
                    if (events.size()>6) events.removeLast();
                }
        }
        previous=frame;
        var data=trace.snapshot();
        int count=0;
        for (int j=data.size()-1;j>0 && data.get(j).follows(data.get(j-1),0);j--)
            if (data.get(j).rising(data.get(j-1),0)) count++;
        view=new View(Collections.unmodifiableMap(words),SignalTrace.cpuRates(data,0,1),List.copyOf(events),
                count,SignalTrace.analyze(data,0).hz());
    }
    private static int bit(Map<String,String> words,String role) {
        return switch(words.getOrDefault(role,"?")) {case "1"->15;case "0"->0;default->-1;};
    }
    static String decimal(String bits) {
        return bits==null || bits.contains("?")?"?":Long.toString(Long.parseLong(bits,2));
    }
    private String previousBits,previousProfile,decoded;
    String instruction(String custom) {
        var snapshot=view;
        String bits=snapshot==null?null:snapshot.words.get(WORD);
        if (bits==null || bits.contains("?")) return "?";
        String profile=custom;
        if (!bits.equals(previousBits)||!profile.equals(previousProfile)) {
            previousBits=bits;
            previousProfile=profile;
            try { decoded=Assembler.decode(profile,bits); }
            catch (IllegalArgumentException ex) { decoded=".bits "+bits; }
        }
        return decoded;
    }
}
