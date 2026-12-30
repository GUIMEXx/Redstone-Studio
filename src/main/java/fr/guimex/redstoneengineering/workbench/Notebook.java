package fr.guimex.redstoneengineering.workbench;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.GZIPInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardOpenOption;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Carnet local borné. Les entrées invalides restent intactes sur le disque. */
public final class Notebook {
    private static final Gson JSON = new Gson();
    private static final int LIMIT = 1_048_576;
    private final Path file;
    private Map<String, String> data = new LinkedHashMap<>();
    private boolean protectedFile;
    private boolean recovered;
    private static final long EXPORT_BUDGET = 16L * LIMIT;

    public Notebook(Path path) {
        this.file = path.toAbsolutePath().normalize();
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS) && Files.notExists(backup(), LinkOption.NOFOLLOW_LINKS)) return;
        try {
            data = decode(file);
        } catch (IOException | RuntimeException error) {
            protectedFile = true;
            if (error instanceof UnknownSchema || Files.isSymbolicLink(file)) return;
            try {
                data = decode(backup());
                recovered = true;
            } catch (IOException | RuntimeException ignored) {
                // Sans sauvegarde reconnue, aucune écriture sur le carnet illisible.
            }
        }
    }

    private Path backup() { return file.resolveSibling(file.getFileName() + ".bak"); }
    private Path archive() { return file.resolveSibling(file.getFileName() + ".gz"); }
    private static final class UnknownSchema extends IOException {
        private static final long serialVersionUID=1L;
    }

    private static byte[] read(Path source, boolean zipped) throws IOException {
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS) || Files.size(source)>LIMIT+4096)
            throw new IOException("Taille ou type invalide");
        try (var raw=Files.newInputStream(source, LinkOption.NOFOLLOW_LINKS);
             var input=zipped ? new GZIPInputStream(raw) : raw) {
            byte[] result=input.readNBytes(LIMIT+1);
            if (result.length>LIMIT) throw new IOException("Budget du carnet dépassé");
            return result;
        }
    }

    private static Map<String, String> decode(Path file) throws IOException {
        return parse(read(file, false));
    }

    private static Map<String,String> parse(byte[] bytes) throws IOException {
        String text = StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        var root = JsonParser.parseString(text).getAsJsonObject();
        if (root.has("schema") && !"1".equals(root.get("schema").toString())) throw new UnknownSchema();
        if (root.size()!=2 || !root.has("schema")) throw new IOException("Format du carnet");
        Map<String, String> result = new LinkedHashMap<>();
        var values = root.getAsJsonObject("values");
        for (String key : values.keySet()) {
            var value = values.getAsJsonPrimitive(key);
            if (!value.isString() || !valid(key, value.getAsString())) throw new IOException("Entrée invalide");
            result.put(key, value.getAsString());
        }
        return result;
    }

    private static boolean valid(String key, String value) {
        return key.matches("[a-zA-Z0-9._-]{1,80}") && value.length() <= 65536 && !value.contains("\0");
    }

    public String get(String key, String fallback) { return data.getOrDefault(key, fallback); }
    public boolean readOnly() { return protectedFile; }

    public boolean recovered() { return recovered; }
    public boolean hasArchive() { return Files.isRegularFile(archive(), LinkOption.NOFOLLOW_LINKS); }

    private static void replace(Path destination, byte[] bytes) throws IOException {
        Path tmp=Files.createTempFile(Files.createDirectories(destination.getParent()),"re-notes-", ".tmp");
        try {
            Files.write(tmp,bytes);
            try (var channel=java.nio.channels.FileChannel.open(tmp,StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(tmp,destination,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
    }

    /** Archive manuelle indépendante de la copie de sécurité glissante. */
    public boolean compress() {
        try {
            byte[] source=read(file,false);
            if (protectedFile || !parse(source).equals(data)) return false;
            var bytes = new ByteArrayOutputStream();
            try (var out=new GZIPOutputStream(bytes)) { out.write(source); }
            replace(archive(), bytes.toByteArray());
            return true;
        } catch (IOException | RuntimeException error) { return false; }
    }

    public boolean restore() {
        try {
            if (recovered) {
                byte[] good = read(backup(),false);
                if (!parse(good).equals(data)) return false;
                if (!Files.notExists(file,LinkOption.NOFOLLOW_LINKS)) {
                    byte[] damaged=read(file,false);
                    try {
                        parse(damaged);
                        return false;
                    } catch (UnknownSchema newer) { return false; }
                    catch (IOException | RuntimeException bad) {
                        Path preserved = Files.createTempFile(file.getParent(),"re-damaged-", ".json");
                        Files.write(preserved,damaged);
                    }
                }
                replace(file,good);
                protectedFile=false;
                recovered=false;
                return true;
            }
            return !protectedFile && commit(parse(read(archive(),true)));
        } catch (IOException | RuntimeException error) { return false; }
    }

    /** Un deuxième clic ne confirme que les mêmes fichiers pendant la durée du dialogue. */
    public List<String> stamp(String action) {
        var out = new ArrayList<String>();
        try {
            if ("purge".equals(action)) {
                var dir=file.getParent().resolve("redstoneengineering-exports");
                if (!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)) return List.of();
                try (var files=Files.newDirectoryStream(dir,"RE-*.md")) {
                    for (Path child:files) addStamp(out,child);
                }
            } else {
                addStamp(out,file);
                addStamp(out,archive());
                addStamp(out,backup());
            }
        } catch (IOException error) { return List.of(java.util.UUID.randomUUID().toString()); }
        out.sort(java.util.Comparator.naturalOrder());
        return List.copyOf(out);
    }

    private static void addStamp(List<String> list, Path p) throws IOException {
        if (Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))
            list.add(p.getFileName()+" "+Files.size(p)+" "+Files.getLastModifiedTime(p,LinkOption.NOFOLLOW_LINKS));
    }

    public boolean purgeExports() {
        Path dir=file.getParent().resolve("redstoneengineering-exports");
        if (!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)) return false;
        try (var files=Files.newDirectoryStream(dir)) {
            for (Path child : files) {
                if (child.getFileName().toString().matches("RE-[0-9]+[.]md")
                        && Files.isRegularFile(child,LinkOption.NOFOLLOW_LINKS)) Files.delete(child);
            }
            return true;
        } catch (IOException error) { return false; }
    }

    /** Applique un changement complet ou conserve la version précédente. */
    public boolean put(String key, String value) {
        if (protectedFile || !valid(key, value)) return false;
        Map<String, String> next = new LinkedHashMap<>(data);
        next.put(key, value);
        return commit(next);
    }

    /** La version de secours et la nouvelle valeur partagent le même contrôle de taille et le même remplacement. */
    public boolean putWithPrevious(String key, String previousKey, String value) {
        if (protectedFile || key.equals(previousKey) || !valid(key, value) || !valid(previousKey, "")) return false;
        var next = new LinkedHashMap<>(data);
        var original = next.put(key, value);
        if (original != null && !original.isEmpty() && !original.equals(value)) next.put(previousKey, original);
        return commit(next);
    }

    /** Publie deux entrées liées, ou laisse les deux valeurs précédentes intactes. */
    public boolean putPair(String first,String value,String second,String other) {
        if (protectedFile || first.equals(second) || !valid(first,value) || !valid(second,other)) return false;
        var next = new LinkedHashMap<>(data);
        next.put(first,value);
        next.put(second,other);
        return commit(next);
    }

    private boolean commit(Map<String,String> next) {
        var root = new JsonObject();
        root.addProperty("schema", 1);
        root.add("values", JSON.toJsonTree(next));
        byte[] json = JSON.toJson(root).getBytes(StandardCharsets.UTF_8);
        if (json.length > LIMIT) return false;
        try {
            if (!Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
                byte[] old=read(file,false);
                if (!parse(old).equals(data)) return false;
                replace(backup(),old);
            } else if (!data.isEmpty()) return false;
            replace(file,json);
            data=next;
            return true;
        } catch (IOException | RuntimeException error) {
            return false;
        }
    }

    public List<String> list(String key) {
        return new ArrayList<>(get(key, "").lines().filter(s -> !s.isBlank()).toList());
    }

    /** Un export possède un nom généré et un chemin indépendant du texte du joueur. */
    public Path export(String contents) throws IOException {
        Path dir = Files.createDirectories(file.getParent().resolve("redstoneengineering-exports"));
        long used=contents.getBytes(StandardCharsets.UTF_8).length;
        if (Files.isSymbolicLink(dir) || used > LIMIT) throw new IOException("Export refusé");
        try (var files=Files.newDirectoryStream(dir)) {
            for (Path child:files) {
                if (Files.isRegularFile(child,LinkOption.NOFOLLOW_LINKS)) used+=Files.size(child);
                if (used>EXPORT_BUDGET) throw new IOException("Budget des exports atteint");
            }
        }
        return Files.writeString(Files.createTempFile(dir, "RE-", ".md"), contents);
    }
}
