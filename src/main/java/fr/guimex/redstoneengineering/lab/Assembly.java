package fr.guimex.redstoneengineering.lab;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Propositions à partir de la dernière instruction, sans écraser ses opérandes valides. */
public final class Assembly {
    private Assembly() {}

    public static List<String> complete(Cpu.Profile profile, String source) {
        if (source.length() > 1024) return List.of();
        int at = 1 + Math.max(source.lastIndexOf(';'), Math.max(source.lastIndexOf('\n'), source.lastIndexOf('\r')));
        String head = source.substring(0,at);
        String tail = source.substring(at).strip().toUpperCase(Locale.ROOT);
        if (tail.startsWith(",") || tail.matches(".*,\\s*,.*")) return List.of();
        String[] parts = tail.split("[,\\s]+");
        var result = new ArrayList<String>();
        for (var op : profile.isa()) {
            var form = Cpu.Profile.form(op);
            if (!op.name().startsWith(parts[0]) || parts.length > form.length()+1) continue;
            StringBuilder instruction = new StringBuilder(op.name());
            for (int i=0;i<form.length();i++) {
                String operand = i+1 < parts.length ? parts[i+1] : "";
                if (form.charAt(i)=='R' && (operand.isEmpty() || operand.equals("R"))) operand="R"+i;
                else if (operand.isEmpty()) operand="0";
                instruction.append(" ").append(operand);
            }
            String text = head + (at==0?"":" ") + instruction;
            try {
                profile.assemble(text);
                result.add(text);
            } catch (IllegalArgumentException invalid) {
                // Refuser une proposition qui rendrait l'ensemble impossible à programmer.
            }
        }
        return List.copyOf(result);
    }

    /** Toutes les données insérées ici ont été décodées par le processeur. */
    public static String listing(Cpu.Image image, boolean light) {
        var lines = image.source().split("; ");
        StringBuilder text = new StringBuilder();
        for (int i=0;i<lines.length;i++) {
            String[] parts = lines[i].split(" ");
            if(i!=0) text.append('\n');
            text.append("@%02d  ".formatted(i));
            text.append(light?"§1":"§b").append(parts[0]);
            for (int j=1;j<parts.length;j++) {
                boolean reg=parts[j].startsWith("R");
                text.append(" ").append(light ? reg?"§5":"§2" : reg?"§e":"§a").append(parts[j]);
            }
            text.append("§r");
        }
        return text.toString();
    }
}
