package fr.guimex.redstoneengineering.workbench;

import com.google.gson.Gson;

import java.util.List;
import fr.guimex.redstoneengineering.lab.Logic;

/** Pack de données passif. Les exercices n'interprètent aucune commande du document. */
public record Course(int schema, List<Lesson> lessons) {
    /** Extensions du format 2. Les choix locaux ne peuvent lever une restriction du serveur. */
    public record Rules(Boolean hints,List<String> alternatives) {
        public Rules {
            alternatives=List.copyOf(alternatives);
            if (hints==null || alternatives.size()>8) throw new IllegalArgumentException("rules");
            for (String value:alternatives)
                if (value.isBlank() || value.length()>60 || value.chars().anyMatch(Character::isISOControl))
                    throw new IllegalArgumentException("alternative");
        }
    }

    public record Lesson(String title, String concept, String details, String expert,
                         String question, String hint, String answer,Rules rules) {
        public Lesson(String title,String concept,String details,String expert,String question,String hint,String answer) {
            this(title,concept,details,expert,question,hint,answer,null);
        }
        public boolean hintsAllowed(boolean serverAllows) {
            return serverAllows && (rules==null || rules.hints());
        }
        public Lesson {
            for (String value : List.of(title, concept, details, expert, question, hint, answer)) {
                if (value.isBlank() || value.length() > 400 || value.chars().anyMatch(Character::isISOControl))
                    throw new IllegalArgumentException();
            }
            if (title.length() > 48 || answer.length() > 60) throw new IllegalArgumentException();
        }
        public boolean accepts(String input) {
            String text=input.strip();
            return answer.strip().equalsIgnoreCase(text) || rules!=null && rules.alternatives().stream()
                    .anyMatch(other->other.strip().equalsIgnoreCase(text));
        }
    }

    public Course {
        if (schema != format(lessons) || lessons.isEmpty() || lessons.size() > 24) throw new IllegalArgumentException();
        lessons = List.copyOf(lessons);
    }

    public static int format(List<Lesson> lessons) {
        return lessons.stream().anyMatch(l->l.rules()!=null)?2:1;
    }

    /** Vérifie les deux sorties sur tous les couples, sans imposer une construction. */
    public static int halfAdderMismatch(String sum,String carry) {
        var s=Logic.parse(sum).rows();
        var c=Logic.parse(carry).rows();
        for (int i=0;i<8;i++) {
            int a=i>>2,b=(i>>1)&1;
            if (s.charAt(i)-'0'!=(a^b) || c.charAt(i)-'0'!=(a&b)) return i;
        }
        return -1;
    }

    public String encode() { return new Gson().toJson(this); }

    public static Course parse(String data) {
        if (data.length() > 65536) throw new IllegalArgumentException();
        var gson=new com.google.gson.GsonBuilder().setStrictness(com.google.gson.Strictness.STRICT).create();
        Object parsed=gson.fromJson(data,(java.lang.reflect.Type)com.google.gson.JsonObject.class);
        if (!(parsed instanceof com.google.gson.JsonObject doc) || !doc.has("schema") || !doc.get("schema").toString().matches("[12]"))
            throw new IllegalArgumentException("schema");
        var list=doc.getAsJsonArray("lessons");
        if (list==null || list.size()>24) throw new IllegalArgumentException("lessons");
        for (var entry:list) {
            var row=entry.getAsJsonObject();
            for (String key:List.of("title","concept","details","expert","question","hint","answer"))
                if (!row.has(key) || !row.getAsJsonPrimitive(key).isString()) throw new IllegalArgumentException(key);
            if (row.has("rules")) {
                var rules=row.getAsJsonObject("rules");
                if (!rules.keySet().equals(java.util.Set.of("hints","alternatives"))
                        || !rules.getAsJsonPrimitive("hints").isBoolean()) throw new IllegalArgumentException("rules");
                for (var answer:rules.getAsJsonArray("alternatives"))
                    if (!answer.isJsonPrimitive() || !answer.getAsJsonPrimitive().isString())
                        throw new IllegalArgumentException("alternative");
            }
        }
        return gson.fromJson(doc, Course.class);
    }
}
