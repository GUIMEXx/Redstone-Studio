package fr.guimex.redstoneengineering.client.workbench;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Format fermé. Les dix associations du mod sont les seules données importables. */
record ShortcutProfile(Map<String,String> values) {
    static final String NONE = "key.keyboard.unknown";
    static final List<String> IDS = List.of("workbench", "scope", "action", "tool_settings", "overlay",
            "freeze", "zoom", "menu", "autodust_toggle", "autodust_hold");
    static final int LIMIT = 1500;
    private static final String VERSION = "RE-KEYS-1";
    private static final Pattern NAME = Pattern.compile(
            "key\\.(keyboard\\.([a-z][a-z0-9.]{0,55}|[0-9])|mouse\\.(left|middle|right|[4-8]))");

    ShortcutProfile {
        values = Map.copyOf(values);
        if (!values.keySet().equals(Set.copyOf(IDS)) || !values.values().stream().allMatch(v -> NAME.matcher(v).matches()))
            throw new IllegalArgumentException(VERSION);
    }

    ShortcutProfile replace(String id, String key) {
        var update = new LinkedHashMap<>(values);
        update.put(id, key);
        return new ShortcutProfile(update);
    }

    String encode() {
        var out = new StringBuilder(VERSION);
        for (String id : IDS) out.append('|').append(id).append('=').append(values.get(id));
        return out.toString();
    }

    static ShortcutProfile parse(String raw) {
        if (raw.length() > LIMIT) throw new IllegalArgumentException(VERSION);
        var parts = raw.strip().split("\\|", -1);
        if (parts.length != IDS.size()+1 || !parts[0].equals(VERSION)) throw new IllegalArgumentException(VERSION);
        var entries = new LinkedHashMap<String,String>();
        for (int i=1;i<parts.length;i++) {
            var pair = parts[i].split("=", -1);
            if (pair.length != 2 || entries.put(pair[0], pair[1]) != null)
                throw new IllegalArgumentException(VERSION);
        }
        return new ShortcutProfile(entries);
    }

    List<String> conflicts(Set<String> occupied) {
        var result = new ArrayList<String>();
        var seen = new HashSet<String>();
        for (String id : IDS) {
            String key = values.get(id);
            if (NONE.equals(key)) {
                if (id.equals("workbench")) result.add(id);
            } else if (occupied.contains(key) || !seen.add(key)) result.add(id);
        }
        return List.copyOf(result);
    }

    static String suggest(Set<String> unavailable) {
        for (String suffix : List.of("f6", "f10", "f12", "k", "j", "u", "y", "v", "b", "n", "m", "h", "g",
                "o", "i", "l", "p", "x", "z", "r", "c")) {
            String key = "key.keyboard." + suffix;
            if (!unavailable.contains(key)) return key;
        }
        return NONE;
    }
}
