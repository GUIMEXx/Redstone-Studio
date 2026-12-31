package fr.guimex.redstoneengineering.builder;

import java.util.*;

/** Sélection des sources de C. Une liste vide signifie la copie intégrale. */
public record BusCopy(List<Integer> bits,boolean independent) {
    public static final BusCopy ALL=new BusCopy(List.of(),false);

    public BusCopy { bits=List.copyOf(bits); }

    public static BusCopy parse(String text,boolean independent) {
        if (text.isBlank()) return new BusCopy(List.of(),independent);
        var invalid=new BusCopy(List.of(-1),independent);
        var result=new TreeSet<Integer>();
        for (var item:text.split(",",-1)) {
            var range=item.strip().split("\\s*-\\s*",-1);
            if (range.length>2 || !range[0].matches("[0-9]{1,2}") || !range[range.length-1].matches("[0-9]{1,2}"))
                return invalid;
            int first=Integer.parseInt(range[0]),last=Integer.parseInt(range[range.length-1]);
            if (first>last || last>=BusPlanner.MAX_BITS) return invalid;
            for (int bit=first;bit<=last;bit++) if (!result.add(bit)) return invalid;
        }
        return new BusCopy(List.copyOf(result),independent);
    }

    public boolean valid(int width) {
        int previous=-1;
        for (int bit:bits) {
            if (bit<=previous || bit>=width) return false;
            previous=bit;
        }
        return true;
    }

    public int slot(int bit) { return bits.isEmpty()?bit:bits.indexOf(bit); }

    public String mapping(int width) {
        if (bits.isEmpty()) return width==1?"A0 → C0":"A0–"+(width-1)+" → C0–"+(width-1);
        var result=new StringJoiner(", ");
        for (int i=0;i<bits.size();i++) result.add("A"+bits.get(i)+" → C"+i);
        return result.toString();
    }
}
