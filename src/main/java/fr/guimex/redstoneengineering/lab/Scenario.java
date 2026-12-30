package fr.guimex.redstoneengineering.lab;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Une séquence manuelle impose ses couples, sa sortie de référence et ses instants de lecture. */
public record Scenario(Bench.Plan plan, List<Step> steps) {
    public record Step(int a, int b, int expected, int settle) {}
    public Scenario {
        steps=List.copyOf(steps);
        int limit=1<<plan.bits();
        if (steps.size()>64) throw new IllegalArgumentException("≤ 64");
        for (Step s:steps) {
            if (s.a<0 || s.b<0 || s.expected<0 || s.a>=limit || s.b>=limit || s.expected>=limit)
                throw new IllegalArgumentException("A B S · 0…"+(limit-1));
            if (s.settle<0 || s.settle>255) throw new IllegalArgumentException("t · 0…255");
        }
    }

    public int size() { return steps.isEmpty() ? plan.size() : steps.size(); }
    public int total() { return size()*plan.cycles(); }

    public static Scenario parse(Bench.Plan plan, String text) {
        if (text.isBlank()) return new Scenario(plan,List.of());
        if (text.length()>1200) throw new IllegalArgumentException("1200");
        var steps=new ArrayList<Step>();
        for (String line:text.split(";",66)) {
            var cols=line.strip().split("\\s+",5);
            if (cols.length!=4) throw new IllegalArgumentException("#"+(steps.size()+1)+" · A B S t");
            steps.add(new Step(Integer.parseInt(cols[0]),Integer.parseInt(cols[1]),
                    Integer.parseInt(cols[2]),Integer.parseInt(cols[3])));
        }
        return new Scenario(plan,steps);
    }

    public String sequence() {
        return steps.stream().map(s->s.a+" "+s.b+" "+s.expected+" "+s.settle).collect(Collectors.joining("; "));
    }

    public String export() {
        return steps.isEmpty() ? plan.export() : "RE-STEPS-1\n"+plan.export()+"\n"+sequence();
    }

    public static Scenario read(String text) {
        if (text.length()>1500) throw new IllegalArgumentException("1500");
        var lines=text.strip().lines().toList();
        if (lines.size()==1) return new Scenario(Bench.Plan.read(lines.getFirst()),List.of());
        if (lines.size()!=3 || !lines.getFirst().equals("RE-STEPS-1") || lines.getLast().isBlank())
            throw new IllegalArgumentException("RE-BENCH-1 / RE-STEPS-1");
        return parse(Bench.Plan.read(lines.get(1)),lines.getLast());
    }
}
