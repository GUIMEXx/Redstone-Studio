package fr.guimex.redstoneengineering.lab;

import java.util.ArrayList;
import java.util.StringJoiner;

/** Adaptation explicite du CPU existant. Une largeur de 16 bits ne suffit pas à définir le processeur. */
public final class CpuBridge {
    private CpuBridge() {}

    public static String definition(Cpu.Profile cpu) {
        var lines = new StringJoiner("\n");
        lines.add("16");
        lines.add("# CPU · "+cpu.exportIsa());
        for (int i=0;i<cpu.isa().size();i++) {
            var op=cpu.isa().get(i);
            String bits=Integer.toBinaryString(i+16).substring(1);
            String fields=switch (Cpu.Profile.form(op)) {
                case "" -> "z12";
                case "A" -> "z7 u5";
                case "RA" -> "u2 z5 u5";
                case "RN" -> "u2 z2 u8";
                case "R" -> "u2 z10";
                case "RR" -> "u2 u2 z8";
                default -> throw new IllegalArgumentException("CPU");
            };
            lines.add(op.name()+" "+bits+" "+fields);
        }
        return lines.toString();
    }

    public static String source(Cpu.Image image) {
        var lines=new StringJoiner("\n");
        for (int word:image.words()) lines.add(image.profile().decode(word).replaceAll(" R([0-3])"," $1"));
        return lines.toString();
    }

    public static Cpu.Image executable(Cpu.Profile cpu,String definition,Assembler.Image image) {
        if (image.width()!=16 || image.words().size()>32 || !definition(cpu).equals(definition.strip()))
            throw new IllegalArgumentException("CPU 32 × 16");
        Assembler.validate(definition,image);
        var words=new ArrayList<Integer>();
        for (var word:image.words()) words.add(Integer.parseInt(word.bits(),2));
        while (words.size()<32) words.add(0);
        return new Cpu.Image(cpu,words);
    }
}
