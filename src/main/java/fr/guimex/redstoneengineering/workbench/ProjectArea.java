package fr.guimex.redstoneengineering.workbench;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** Ordre X puis Z puis Y. Une cellule non observable ne vaut jamais de l’air. */
public record ProjectArea(int schema, Box box, List<String> palette, String cells) {
    public static final int LIMIT=4096;
    public static final String UNKNOWN="?", AIR="air";
    private static final Gson JSON=new Gson();

    public record Box(String world,int x,int y,int z,int width,int height,int depth) {
        public Box {
            if (world==null || world.isBlank() || world.length()>512
                    || width<1 || height<1 || depth<1 || width>LIMIT || height>LIMIT || depth>LIMIT
                    || (long)width*height*depth>LIMIT || Math.abs((long)x)>30000000
                    || Math.abs((long)z)>30000000 || Math.abs((long)y)>30000000)
                throw new IllegalArgumentException("area");
        }
        public int size() { return width*height*depth; }
        public int px(int i) { return x+i%width; }
        public int py(int i) { return y+i/(width*depth); }
        public int pz(int i) { return z+i/width%depth; }
    }

    public ProjectArea {
        palette=List.copyOf(palette);
        if (schema!=1 || cells.length()!=box.size() || palette.isEmpty() || palette.size()>box.size()
                || palette.stream().anyMatch(entry->entry==null || entry.isBlank())) throw new IllegalArgumentException("area");
        for (int i=0;i<cells.length();i++) {
            int id=cells.charAt(i)-0x100;
            if (id<0 || id>=palette.size()) throw new IllegalArgumentException("palette");
        }
    }

    @FunctionalInterface public interface Reader { String read(int x,int y,int z); }

    public static ProjectArea capture(Box box,Reader reader) {
        var ids=new LinkedHashMap<String,Integer>();
        var data=new StringBuilder(box.size());
        for (int i=0;i<box.size();i++) {
            String state=reader.read(box.px(i),box.py(i),box.pz(i));
            int id=ids.computeIfAbsent(state,_->ids.size());
            data.append((char)(0x100+id));
        }
        if (ids.size()==1 && ids.containsKey(UNKNOWN)) throw new IllegalArgumentException("visibility");
        return new ProjectArea(1,box,List.copyOf(ids.keySet()),data.toString());
    }

    public String encode() {
        var data=JSON.toJson(this);
        if (data.length()>65536) throw new IllegalArgumentException("quota");
        return data;
    }

    public static ProjectArea decode(String data) {
        if (data.length()>65536) throw new IllegalArgumentException("quota");
        return java.util.Objects.requireNonNull(JSON.fromJson(data,ProjectArea.class));
    }

    private String value(int i) { return palette.get(cells.charAt(i)-0x100); }
    public int missing() {
        int count=0;
        for (int i=0;i<cells.length();i++) if (UNKNOWN.equals(value(i))) count++;
        return count;
    }

    public record Change(int x,int y,int z,String before,String after) {}
    public record Diff(int added,int removed,int modified,int unknown,List<Change> changes) {}

    public Diff compare(ProjectArea next) {
        if (!box.equals(next.box)) throw new IllegalArgumentException("bounds");
        var changes=new ArrayList<Change>();
        int added=0,removed=0,modified=0,unknown=0;
        for (int i=0;i<box.size();i++) {
            String before=value(i),after=next.value(i);
            if (UNKNOWN.equals(before) || UNKNOWN.equals(after)) { unknown++; continue; }
            if (before.equals(after)) continue;
            if (AIR.equals(before)) added++;
            else if (AIR.equals(after)) removed++;
            else modified++;
            changes.add(new Change(box.px(i),box.py(i),box.pz(i),before,after));
        }
        return new Diff(added,removed,modified,unknown,List.copyOf(changes));
    }
}
