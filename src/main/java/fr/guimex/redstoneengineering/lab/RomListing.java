package fr.guimex.redstoneengineering.lab;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** Lecture immuable en ordre logique. Aucune case absente ne se transforme en zéro. */
public final class RomListing {
    private static final int EDITOR_LIMIT=30_000;
    private static final String HEX="0123456789ABCDEF";
    private final List<String> bits;
    private final List<String> lines;
    private final boolean importable;
    private final int rawCount;

    private RomListing(List<String> bits,List<String> lines,boolean importable,int rawCount) {
        this.bits=bits;
        this.lines=List.copyOf(lines);
        this.importable=importable;
        this.rawCount=rawCount;
    }

    /** Un caractère par bit, poids fort à gauche. Le signe ? désigne une case illisible. */
    public static RomListing decode(String profile,List<String> words) {
        if (words.isEmpty() || words.size()>4096) throw new IllegalArgumentException("words");
        var bits=List.copyOf(words);
        int width=bits.getFirst().length();
        if (width<1 || width>4096) throw new IllegalArgumentException("width");
        UnaryOperator<String> decoder;
        try {
            decoder=Assembler.decoder(profile,width);
        } catch (Assembler.Problem incompatible) {
            // Le défaut du profil ne doit empêcher ni l'inspection ni l'export binaire.
            decoder=null;
        }
        boolean ready=decoder!=null && profile.length()<=EDITOR_LIMIT;
        var lines=new ArrayList<String>(bits.size());
        int raw=0;
        long length=bits.size()-1L;
        for (String word:bits) {
            if (word.length()!=width || !word.chars().allMatch(c -> c=='0' || c=='1' || c=='?'))
                throw new IllegalArgumentException("bits @"+lines.size());
            if (word.indexOf('?')>=0) {
                lines.add("?");
                ready=false;
                continue;
            }
            String assembly=null;
            if (decoder!=null) {
                try {
                    assembly=decoder.apply(word);
                } catch (Assembler.Problem unknown) {
                    // Opcode, remplissage ou opérande hors profil. Conserver le mot entier.
                }
            }
            if (assembly==null) {
                assembly=".bits "+word;
                raw++;
            }
            lines.add(assembly);
            length+=assembly.length();
        }
        if (ready && length<=EDITOR_LIMIT) {
            var image=Assembler.assemble(profile,String.join("\n",lines));
            ready=matches(bits,image);
        } else ready=false;
        return new RomListing(bits,lines,ready,raw);
    }

    /** L'indice est l'adresse, y compris pour un mot illisible. */
    public List<String> lines() { return lines; }
    public String source() { return String.join("\n",lines); }
    public boolean importable() { return importable; }
    public int rawCount() { return rawCount; }

    /** Compare les adresses et tous les bits. Les commentaires et les numéros de ligne sont sans effet. */
    public boolean matches(Assembler.Image image) { return matches(bits,image); }

    private static boolean matches(List<String> bits,Assembler.Image image) {
        if (bits.size()!=image.words().size()) return false;
        for (Assembler.Word word:image.words())
            if (!bits.get(word.address()).equals(word.bits())) return false;
        return true;
    }

    public String hex(int address) {
        String word=bits.get(address);
        var out=new StringBuilder();
        for (int end=(word.length()-1)%4+1;end<=word.length();end+=4) {
            String group=word.substring(Math.max(0,end-4),end);
            out.append(group.indexOf('?')>=0 ? '?' : HEX.charAt(Integer.parseInt(group,2)));
        }
        return out.toString();
    }

    /** Tableau tabulé. Le binaire garde les zéros de tête et la position exacte des inconnues. */
    public String export() {
        var out=new StringBuilder("ADDR\tBIN\tHEX\tASM\n");
        for (int i=0;i<bits.size();i++) {
            String word=bits.get(i);
            out.append(i).append('\t').append(word).append('\t');
            out.append(hex(i));
            out.append('\t').append(lines.get(i)).append('\n');
        }
        return out.toString();
    }
}
