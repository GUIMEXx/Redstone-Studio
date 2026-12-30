package fr.guimex.redstoneengineering.workbench;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Fiche locale. Les versions mémorisent les observations explicites, sans restaurer de blocs. */
public record Project(String name, String memo, List<Task> tasks, Map<String,String> blocks, List<Version> versions, Sheet sheet) {
    private static final Gson JSON = new Gson();
    public record Task(String name, int prerequisite, boolean done, List<Integer> also) {
        public Task {
            also = also==null?List.of():List.copyOf(also);
        }
        public List<Integer> requires() {
            if (prerequisite==0) return List.of();
            var all = new ArrayList<Integer>();
            all.add(prerequisite);
            all.addAll(also);
            return List.copyOf(all);
        }
    }

    public record Sheet(String dimensions,String inputs,String outputs,String latency,String origin) {
        public Sheet {
            for (String value:List.of(dimensions,inputs,outputs,latency,origin))
                if (value.length()>120 || value.chars().anyMatch(Character::isISOControl)) throw new IllegalArgumentException();
        }
    }

    public Project(String name,String memo,List<Task> tasks,Map<String,String> blocks,List<Version> versions) {
        this(name,memo,tasks,blocks,versions,null);
    }

    public Project withSheet(Sheet value) { return new Project(name,memo,tasks,blocks,versions,value); }

    public record Version(String name, String memo, Map<String,String> blocks) {}

    public Project {
        if (name == null || name.isBlank() || name.length() > 48 || memo == null || memo.length() > 1000
                || tasks.size() > 50 || blocks.size() > 100 || versions.size() > 20) throw new IllegalArgumentException();
        if (sheet==null) sheet=new Sheet("","","","","");
        tasks = new ArrayList<>(tasks);
        for (int i = 0; i < tasks.size(); i++) {
            Task t = tasks.get(i);
            if (t.prerequisite==0 && !t.also.isEmpty() || t.requires().stream().distinct().count()!=t.requires().size())
                throw new IllegalArgumentException();
            for (int id:t.requires()) if (id<=0 || id>i || t.done && !tasks.get(id-1).done) throw new IllegalArgumentException();
            if (t.name == null || t.name.isBlank() || t.name.length() > 80 || t.prerequisite < 0
                    || t.prerequisite > i)
                throw new IllegalArgumentException();
        }
        check(blocks);
        blocks = new TreeMap<>(blocks);
        versions = new ArrayList<>(versions);
        for (Version v : versions) {
            if (v.name == null || v.memo == null) throw new IllegalArgumentException();
            check(v.blocks);
        }
    }

    private static void check(Map<String,String> entries) {
        if (entries.size() > 100 || entries.containsValue(null)) throw new IllegalArgumentException();
    }

    public static Project load(String name, String data) {
        if (data.isEmpty()) return new Project(name, "", List.of(), new TreeMap<>(), List.of());
        Project p = JSON.fromJson(data, (java.lang.reflect.Type) Project.class);
        if (!p.name.equals(name)) throw new IllegalArgumentException();
        return p;
    }

    public String encode() { return JSON.toJson(this); }

    public Project withMemo(String note) {
        return new Project(name, note, tasks, blocks, versions,sheet);
    }

    public void add(String task, int dependency) {
        if (tasks.size() >= 50 || task.isBlank() || task.length() > 80 || dependency < 0 || dependency > tasks.size())
            throw new IllegalArgumentException();
        tasks.add(new Task(task, dependency, false, List.of()));
    }

    public void add(String task,String dependencies) {
        if (dependencies.isBlank() || dependencies.strip().equals("0")) { add(task,0); return; }
        var ids = new java.util.LinkedHashSet<Integer>();
        for (String item : dependencies.strip().split("[ ,]+")) {
            int id=Integer.parseInt(item);
            if (id<1 || id>tasks.size() || !ids.add(id)) throw new IllegalArgumentException();
        }
        if (ids.isEmpty() || task.isBlank() || task.length()>80 || tasks.size()>=50) throw new IllegalArgumentException();
        int first=ids.removeFirst();
        tasks.add(new Task(task,first,false,List.copyOf(ids)));
    }

    public boolean toggle(int index) {
        Task task = tasks.get(index);
        if (!task.done) for (int id:task.requires()) if (!tasks.get(id-1).done) return false;
        if (task.done && tasks.stream().anyMatch(t -> t.done && t.requires().contains(index+1))) return false;
        tasks.set(index, new Task(task.name, task.prerequisite, !task.done,task.also));
        return true;
    }

    public void snapshot() {
        if (versions.size() == 20) throw new IllegalStateException();
        versions.add(new Version("v" + (versions.size() + 1), memo, new TreeMap<>(blocks)));
    }

    public List<String> compare(Version v) {
        return compare(v,(old,now)->old+" → "+now);
    }

    public List<String> compare(Version v,java.util.function.BiFunction<String,String,String> description) {
        List<String> lines = new ArrayList<>();
        var keys = new java.util.TreeSet<>(blocks.keySet());
        keys.addAll(v.blocks.keySet());
        for (String key : keys) {
            String old = v.blocks.getOrDefault(key, "?"), now = blocks.getOrDefault(key, "?");
            if (!old.equals(now)) lines.add(key + " · " + description.apply(old,now));
        }
        return lines;
    }

    public String markdown() { return markdown(true); }

    public String markdown(boolean french) {
        StringBuilder text = new StringBuilder("# ").append(name).append("\n\n").append(memo).append("\n\n");
        text.append(french ? "## Fiche technique\n\n- Dimensions · " : "## Technical sheet\n\n- Dimensions · ").append(sheet.dimensions)
                .append(french ? "\n- Entrées · " : "\n- Inputs · ").append(sheet.inputs).append(french ? "\n- Sorties · " : "\n- Outputs · ").append(sheet.outputs)
                .append(french ? "\n- Délai · " : "\n- Delay · ").append(sheet.latency).append(french ? "\n- Provenance · " : "\n- Source · ").append(sheet.origin).append("\n\n");
        int index=0;
        for (Task t : tasks) text.append("- [").append(t.done ? "x" : " ").append("] ").append("#").append(++index).append(" ").append(t.name)
                .append(t.prerequisite > 0 ? " ← " + t.requires() : "").append("\n");
        blocks.forEach((k,v) -> text.append("\n- ").append(k).append(" · ").append(v));
        for (Version v : versions) {
            text.append("\n\n## ").append(v.name).append("\n\n").append(v.memo);
            v.blocks.forEach((k,b) -> text.append("\n- ").append(k).append(" · ").append(b));
        }
        return text.toString();
    }
}
