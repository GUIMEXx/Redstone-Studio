package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.lab.Assembler;
import fr.guimex.redstoneengineering.workbench.Notebook;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/** Brouillon local. Une modification invalide immédiatement l’image partagée. */
public final class Programs {
    private static final Notebook FILE = new Notebook(FabricLoader.getInstance().getConfigDir().resolve("re-programs.json"));
    private static String profile = "4\nPOSER 10 u2\nLIRE 0 u3\nFIN 11 u2";
    private static String source = "POSER 3\nLIRE 5\nFIN 0\nLIRE 1";
    private static volatile Assembler.@Nullable Image image;
    private static boolean dirty;
    static boolean dirty() { return dirty; }
    private Programs() {}

    public static String profile() { return profile; }
    public static String source() { return source; }
    public static Assembler.@Nullable Image image() { return image; }

    public static void edit(String definition, String program) {
        if (definition.equals(profile) && program.equals(source)) return;
        image = null;
        dirty = true;
        profile = definition;
        source = program;
    }

    public static Assembler.Image compile() {
        image = null;
        var result = Assembler.assemble(profile,source);
        image = result;
        return result;
    }

    private static String key(int slot) {
        if (slot < 1 || slot > 12) throw new IllegalArgumentException("slot");
        return "program."+slot;
    }

    public static boolean occupied(int slot) { return !FILE.get(key(slot),"").isEmpty(); }

    public static boolean save(int slot) {
        if (profile.length()>30000 || source.length()>30000) return false;
        boolean saved = FILE.put(key(slot),"RE-PROGRAM-1\n"+profile.length()+"\n"+profile+source);
        if (saved) dirty = false;
        return saved;
    }

    public static boolean load(int slot) {
        String data = FILE.get(key(slot),"");
        String prefix = "RE-PROGRAM-1\n";
        if (!data.startsWith(prefix)) return false;
        int split = data.indexOf('\n',prefix.length());
        if (split < 0) return false;
        try {
            int length = Integer.parseInt(data.substring(prefix.length(),split));
            int start = split+1;
            if (length<0 || length>30000 || length>data.length()-start || data.length()-start-length>30000)
                return false;
            edit(data.substring(start,start+length),data.substring(start+length));
            image = null;
            dirty = false;
            return true;
        } catch (NumberFormatException badLength) {
            return false;
        }
    }
}
