package fr.guimex.redstoneengineering.builder;

import fr.guimex.redstoneengineering.lab.Assembler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/**
 * Sauvegarde durable par monde, dimension, joueur et opération, utilisée sur le fil serveur.
 * L'original est écrit une seule fois. Chaque lot ne remplace que le petit journal des bits.
 * Une erreur de validation ou d'accès interdit la poursuite de l'opération.
 */
public final class RomArchive {
    private static final int INITIAL = 0x52454901; // REI, version 1
    private static final int JOURNAL = 0x52454A01; // REJ, version 1
    private static final int DIGEST = 32;
    private static final int CELLS = 65536;
    private static final int MAX_DATA = 16 << 20;
    private static final int MAX_PROGRESS = 17 << 10;
    private static final int MAX_TOTAL = 128 << 20;
    private static final int OPERATIONS = 1024;
    private static final String ORIGINAL = "initial.bin";
    private static final String STATUS = "progress.bin";
    private final Path directory;
    private final UUID scope;
    private Active active;

    /** Une entrée par bit programmé, dans l'ordre des mots puis du poids fort au poids faible. */
    public record Data(UUID id, RomMemory memory, Assembler.Image image, List<BlockState> before,
                       List<String> supports,int firstAddress) {
        public Data(UUID id,RomMemory memory,Assembler.Image image,List<BlockState> before,List<String> supports) {
            this(id,memory,image,before,supports,0);
        }

        public Data {
            if (id == null || memory == null || image == null || before == null || supports == null)
                throw new IllegalArgumentException("storage");
            var grid = memory.grid();
            check(image.width() == grid.width() && image.words().size() <= grid.capacity());
            check(firstAddress>=0 && firstAddress<grid.capacity() && (firstAddress==0 || image.words().size()==1));
            int count = image.width() * image.words().size();
            check(before.size() == count && supports.size() == count && count <= CELLS);
            for (int i=0; i<count; i++) encodeState(memory,firstAddress*grid.width()+i,before.get(i));
            for (String support : supports) {
                if (support == null || support.length() > 512 || support.isBlank()) throw new IllegalArgumentException("storage");
                for (int i = 0; i < support.length(); i++)
                    check(!Character.isISOControl(support.charAt(i)) && !Character.isSurrogate(support.charAt(i)));
            }
            before = List.copyOf(before);
            supports = List.copyOf(supports);
        }

        private BitSet changes() {
            BitSet result = new BitSet();
            int i = 0;
            for (var word : image.words()) for (int b = 0; b < image.width(); b++) {
                int state=encodeState(memory,firstAddress*image.width()+i,before.get(i));
                // L'air conserve son état physique dans l'archive, y compris lorsqu'il vaut déjà le bit demandé.
                if (state>=3) state=memory.colorBit(before.get(i))-'0';
                if (state==2 && memory.grid().mirror()) state=memory.air()-'0';
                if (state != word.bits().charAt(b)-'0') result.set(i);
                i++;
            }
            return result;
        }
    }

    /** En restauration, une écriture encore présente peut aussi avoir une intention de retrait. */
    public record Progress(BitSet written, BitSet pending, boolean complete, boolean restoring) {
        public Progress(BitSet written, BitSet pending, boolean complete) { this(written, pending, complete, false); }
        public Progress {
            if (written == null || pending == null || written.length() > CELLS || pending.length() > CELLS)
                throw new IllegalArgumentException("storage");
            check(!complete || pending.isEmpty());
            written = BitSet.valueOf(written.toLongArray());
            pending = BitSet.valueOf(pending.toLongArray());
        }
        @Override public BitSet written() { return (BitSet) written.clone(); }
        @Override public BitSet pending() { return (BitSet) pending.clone(); }

        private void validate(BitSet changes) {
            var invalid = written();
            invalid.or(pending);
            invalid.andNot(changes);
            check(invalid.isEmpty());
            if (complete) check(written.isEmpty() || !restoring && written.equals(changes));
        }
    }

    private record Entry(long number, UUID id, Path path) {}
    private record Index(List<Entry> entries, Usage usage) {}

    /** Le volume réservé inclut le remplacement atomique de chaque journal. */
    public record Usage(int occupied, int pending, long used) {
        public int slotsLeft() { return Math.max(0, OPERATIONS - occupied); }
        public long bytesLeft() { return Math.max(0L, MAX_TOTAL - used); }
        private void require(long bytes) {
            if (slotsLeft() == 0 || bytesLeft() < bytes + 2L * MAX_PROGRESS) throw new Quota();
        }
    }

    private static final class Quota extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        Quota() { super("quota"); }
    }

    public Usage usage() { return guarded(() -> index().usage); }
    void requireSpace() { usage().require(4096); }

    /** Le ticket reste sur le serveur et lie la confirmation aux deux fichiers relus. */
    public static final class Ticket {
        private final Entry entry;
        private final Stamp initial, progress;
        private final byte[] originalDigest, revision;
        private Ticket(Active source, Stamp progress) {
            entry = source.entry;
            initial = source.file;
            this.progress = progress;
            originalDigest = source.digest.clone();
            revision = source.revision.clone();
        }
        public long timestamp() { return initial.modified.toMillis(); }
    }

    private void checkContents(Entry entry) throws IOException {
        try (var files = Files.newDirectoryStream(entry.path)) {
            for (var file : files) {
                var name = file.getFileName().toString();
                check((ORIGINAL.equals(name) || STATUS.equals(name)) && Files.isRegularFile(file, NOFOLLOW_LINKS));
            }
        }
    }

    public Ticket ticket(UUID id) {
        return guarded(() -> {
            return ticket(find(id));
        });
    }

    private Ticket ticket(Entry entry) throws IOException {
        checkContents(entry);
        readInitial(entry);
        check(readProgress(active.revision).complete());
        return new Ticket(active, attributes(entry.path.resolve(STATUS)));
    }

    /** Déplacement local atomique et réversible. Ne détruit pas les fichiers du joueur. */
    public void shelve(Ticket ticket) {
        guarded(() -> {
            var entry = find(ticket.entry.id);
            check(entry.equals(ticket.entry));
            checkContents(entry);
            check(ticket.initial.equals(attributes(entry.path.resolve(ORIGINAL))));
            check(ticket.progress.equals(attributes(entry.path.resolve(STATUS))));
            readInitial(entry);
            check(MessageDigest.isEqual(active.digest, ticket.originalDigest));
            check(readProgress(ticket.revision).complete());
            var vault = directory.resolveSibling(directory.getFileName() + "-shelved");
            if (Files.notExists(vault, NOFOLLOW_LINKS)) Files.createDirectory(vault);
            check(Files.isDirectory(vault, NOFOLLOW_LINKS));
            var target = vault.resolve(entry.path.getFileName());
            check(Files.notExists(target, NOFOLLOW_LINKS));
            Files.move(entry.path, target, StandardCopyOption.ATOMIC_MOVE);
            active = null;
            return null;
        });
    }
    private record Stamp(long size, FileTime modified, Object fileKey) {}
    private record Active(Entry entry, Stamp file, byte[] digest, BitSet changes, byte[] revision) {}
    private record Frame(DataInputStream input, byte[] digest) {}

    public RomArchive(ServerLevel level, UUID owner) {
        this(level.getServer().getWorldPath(LevelResource.ROOT), level.dimension().identifier().toString(), owner);
    }

    RomArchive(Path root, String dimension, UUID owner) {
        if (root == null || dimension == null || dimension.isBlank() || owner == null)
            throw new IllegalArgumentException("storage");
        scope = UUID.nameUUIDFromBytes((owner + "/" + dimension).getBytes(StandardCharsets.UTF_8));
        directory = root.toAbsolutePath().normalize().resolve("redstoneengineering-rom-history-" + scope);
    }

    RomArchive(Path root) { this(root, "minecraft:overworld", new UUID(0, 0)); }

    /** Emplacement du journal, sans création ni lecture de bloc. */
    public Path directory() { return directory; }

    /** Crée et relit les deux fichiers avant que le serveur puisse modifier une seule case. */
    public void create(Data data) {
        guarded(() -> {
            if (data == null) throw new IllegalArgumentException("storage");
            var index = index();
            index.usage.require(4096);
            check(index.entries.stream().noneMatch(e -> e.id.equals(data.id)));
            var bytes = encode(data);
            index.usage.require(Math.max(4096, bytes.length + DIGEST));
            long next = index.entries.isEmpty() ? 1 : index.entries.getFirst().number + 1;
            check(next > 0 && next <= Integer.MAX_VALUE);
            if (Files.notExists(directory, NOFOLLOW_LINKS)) Files.createDirectory(directory);
            check(Files.isDirectory(directory, NOFOLLOW_LINKS));
            // Un arrêt entre les deux fichiers ne doit pas rendre invisibles les opérations précédentes.
            var stage = new Entry(next, data.id, directory.resolve("pending-" + data.id));
            Files.createDirectory(stage.path);
            install(stage.path.resolve(ORIGINAL), bytes);
            check(data.equals(readInitial(stage)));
            writeProgress(new Progress(new BitSet(), new BitSet(), false));
            var entry = new Entry(next, data.id, directory.resolve(next + "-" + data.id));
            Files.move(stage.path, entry.path, StandardCopyOption.ATOMIC_MOVE);
            active = new Active(entry, active.file, active.digest, active.changes, active.revision);
            activate(data.id);
            readProgress(active.revision);
            return null;
        });
    }

    /** Relit l'original, sa version, son identité et son empreinte avant de le rendre utilisable. */
    public Data read(UUID id) { return guarded(() -> readInitial(find(id))); }

    /** Relit puis remplace atomiquement le journal. Refuse un fichier modifié depuis la dernière lecture. */
    public void update(UUID id, Progress progress) {
        guarded(() -> {
            check(progress != null);
            activate(id);
            byte[] expected = active.revision;
            readProgress(expected);
            writeProgress(progress);
            return null;
        });
    }

    /** Relit le journal, y compris les intentions dont l'issue reste à confronter au monde. */
    public Progress progress(UUID id) {
        return guarded(() -> {
            activate(id);
            return readProgress(null);
        });
    }

    /** Les mises à jour et les restaurations ne changent pas l'ordre de création. */
    public List<UUID> list() {
        return guarded(() -> index().entries.stream().map(entry -> entry.id).toList());
    }

    record Snapshot(Data data, Progress progress) {}

    /** Un seul parcours du répertoire, même lorsque toutes les écritures sont déjà annulées. */
    java.util.Optional<Snapshot> previous(UUID current, boolean all) {
        return guarded(() -> previous(index(), current, all));
    }

    record Page(Snapshot selection, Usage usage, Ticket ticket) {}

    /** Un seul inventaire par page. Aucune réutilisation entre deux demandes ou lors du rangement. */
    Page page(UUID current, boolean move, boolean completed) {
        return guarded(() -> {
            var index = index();
            if (!move) return new Page(null, index.usage, completed ? ticket(find(index, current)) : null);
            var selection = previous(index, current, true).orElseThrow(() -> new IllegalArgumentException("empty"));
            Ticket token = null;
            if (selection.progress.complete()) {
                // previous vient de vérifier les deux fichiers et leur liaison.
                checkContents(active.entry);
                token = new Ticket(active, attributes(active.entry.path.resolve(STATUS)));
            }
            return new Page(selection, index.usage, token);
        });
    }

    private java.util.Optional<Snapshot> previous(Index index, UUID current, boolean all) throws IOException {
        var entries = index.entries;
        int start = 0;
        for (int i=0; i<entries.size(); i++) {
            if (entries.get(i).id.equals(current)) { start=i+1; break; }
        }
        for (int i=0; i<entries.size(); i++) {
            var entry = entries.get((start+i)%entries.size());
            var data = readInitial(entry);
            var progress = readProgress(null);
            if (all || !progress.complete || !progress.written.isEmpty())
                return java.util.Optional.<Snapshot>of(new Snapshot(data,progress));
        }
        return java.util.Optional.empty();
    }

    private Index index() throws IOException {
        check(Files.isDirectory(directory.getParent(), NOFOLLOW_LINKS));
        if (Files.notExists(directory, NOFOLLOW_LINKS)) return new Index(List.of(), new Usage(0, 0, 0));
        check(Files.isDirectory(directory, NOFOLLOW_LINKS));
        var entries = new ArrayList<Entry>();
        long used = 0;
        int visited = 0;
        var ids = new java.util.HashSet<UUID>();
        var numbers = new java.util.HashSet<Long>();
        try (var paths = Files.newDirectoryStream(directory)) {
            for (var path : paths) {
                // Marge de lecture pour les anciens historiques dépassant le quota après interruption.
                check(++visited <= 2 * OPERATIONS && Files.isDirectory(path, NOFOLLOW_LINKS));
                String name = path.getFileName().toString();
                int dash = name.indexOf('-');
                check(dash > 0 && dash <= 10);
                UUID id = UUID.fromString(name.substring(dash + 1));
                if (!name.equals("pending-" + id)) {
                    long number = Long.parseLong(name.substring(0, dash));
                    check(number > 0 && number <= Integer.MAX_VALUE && name.equals(number + "-" + id));
                    check(ids.add(id) && numbers.add(number));
                    entries.add(new Entry(number, id, path));
                }
                // Réserver la taille maximale des deux journaux, pendant le remplacement atomique.
                used += 2L * MAX_PROGRESS;
                try (var files = Files.newDirectoryStream(path)) {
                    for (var file : files) {
                        var info = attributes(file);
                        check(info.size() <= MAX_TOTAL);
                        if (!file.getFileName().toString().equals(STATUS)) used += Math.max(4096, info.size());
                        else check(info.size() <= MAX_PROGRESS);
                        check(used <= 2L * MAX_TOTAL);
                    }
                }
            }
        }
        entries.sort(Comparator.comparingLong((Entry e) -> e.number).reversed());
        return new Index(entries, new Usage(visited, visited - entries.size(), used));
    }

    private Entry find(UUID id) throws IOException {
        return find(index(), id);
    }

    private Entry find(Index index, UUID id) {
        for (var entry : index.entries) if (entry.id.equals(id)) return entry;
        throw new IllegalArgumentException("storage");
    }

    private static Stamp attributes(Path path) throws IOException {
        var attrs = Files.readAttributes(path, "basic:isRegularFile,size,lastModifiedTime,fileKey", NOFOLLOW_LINKS);
        check(Boolean.TRUE.equals(attrs.get("isRegularFile")));
        return new Stamp((Long) attrs.get("size"), (FileTime) attrs.get("lastModifiedTime"), attrs.get("fileKey"));
    }

    private void activate(UUID id) throws IOException {
        if (active == null || !active.entry.id.equals(id)) readInitial(find(id));
        check(Files.isDirectory(directory, NOFOLLOW_LINKS) && Files.isDirectory(active.entry.path, NOFOLLOW_LINKS));
        check(active.file.equals(attributes(active.entry.path.resolve(ORIGINAL))));
    }

    private static BlockState air() { return Blocks.AIR.defaultBlockState(); }

    /** Le code du journal désigne le bit logique. Son orientation dépend de la case de la grille archivée. */
    private static BlockState oneAt(RomMemory memory,int index) {
        var grid=memory.grid();
        if (!grid.mirror() && grid.wiring().inputs().isEmpty()) return memory.one();
        int address=index/grid.width(), bit=index%grid.width();
        return memory.state(new RomGrid.Cell(address,bit,grid.at(address,bit),true));
    }

    private static int encodeState(RomMemory memory,int index,BlockState state) {
        if (state==memory.zero()) return 0;
        if (state==oneAt(memory,index)) return 1;
        if (state==air() && (!memory.grid().mirror() || memory.air()!='?')) return 2;
        int code=memory.colorCode(state);
        if (code>=3) return code;
        throw new IllegalArgumentException("storage");
    }

    private byte[] encode(Data data) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            header(out, INITIAL, data.id);
            out.writeUTF(data.memory.encode());
            // Un programme historique contient au moins un mot. Zéro préfixe un seul mot relocalisé.
            if (data.firstAddress==0) out.writeInt(data.image.words().size());
            else {
                out.writeInt(0);
                out.writeInt(data.firstAddress);
            }
            for (var word : data.image.words()) {
                out.writeInt(word.line());
                out.writeUTF(word.bits());
            }
            // Les supports égaux partagent un indice de 16 bits, même pour une ROM de 65 536 cases.
            Map<String, Integer> palette = new LinkedHashMap<>();
            for (var support : data.supports) palette.putIfAbsent(support, palette.size());
            out.writeInt(palette.size());
            for (var support : palette.keySet()) {
                out.writeUTF(support);
                check(bytes.size() <= MAX_DATA);
            }
            for (int i = 0; i < data.before.size(); i++) {
                BlockState state = data.before.get(i);
                out.writeByte(encodeState(data.memory,data.firstAddress*data.image.width()+i,state));
                out.writeShort(palette.get(data.supports.get(i)));
            }
        }
        check(bytes.size() + DIGEST <= MAX_DATA);
        return bytes.toByteArray();
    }

    private Data readInitial(Entry entry) throws IOException {
        var path = entry.path.resolve(ORIGINAL);
        var file = attributes(path);
        Frame frame = open(path, MAX_DATA, INITIAL, entry.id);
        var input = frame.input;
        var memory = RomMemory.decode(input.readUTF());
        var grid = memory.grid();
        int words = input.readInt();
        int firstAddress=0;
        if (words==0) {
            firstAddress=input.readInt();
            check(firstAddress>0 && firstAddress<grid.capacity());
            words=1;
        }
        check(words > 0 && words <= grid.capacity());
        List<Assembler.Word> program = new ArrayList<>(words);
        for (int i = 0; i < words; i++) {
            int line = input.readInt();
            String bits = input.readUTF();
            check(bits.length() == grid.width());
            program.add(new Assembler.Word(i, bits, line));
        }
        var image = new Assembler.Image(grid.width(), program);
        int size = words * grid.width();
        int count = input.readInt();
        check(count > 0 && count <= size);
        List<String> palette = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String support = input.readUTF();
            check(support.length() <= 512);
            palette.add(support);
        }
        List<BlockState> states = new ArrayList<>(size);
        List<String> supports = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            int code=input.readUnsignedByte();
            states.add(switch (code) {
                case 0 -> memory.zero();
                case 1 -> oneAt(memory,firstAddress*grid.width()+i);
                case 2 -> air();
                default -> RomMemory.archivedColor(code);
            });
            int index = input.readUnsignedShort();
            check(index < count);
            supports.add(palette.get(index));
        }
        check(input.read() == -1);
        Data data = new Data(entry.id, memory, image, states, supports,firstAddress);
        byte[] previous = null;
        if (active != null && active.entry.equals(entry)) {
            check(MessageDigest.isEqual(frame.digest, active.digest));
            previous = active.revision;
        }
        active = new Active(entry, file, frame.digest, data.changes(), previous);
        return data;
    }

    private void writeProgress(Progress progress) throws IOException {
        progress.validate(active.changes);
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            header(out, JOURNAL, active.entry.id);
            out.write(active.digest);
            // Une progression revenue aux mêmes bits reste une nouvelle révision.
            UUID revision = UUID.randomUUID();
            out.writeLong(revision.getMostSignificantBits());
            out.writeLong(revision.getLeastSignificantBits());
            out.writeByte((progress.complete ? 1 : 0) | (progress.restoring ? 2 : 0));
            for (var marks : List.of(progress.written, progress.pending)) {
                var data = marks.toByteArray();
                out.writeShort(data.length);
                out.write(data);
            }
        }
        check(bytes.size() + DIGEST <= MAX_PROGRESS);
        install(active.entry.path.resolve(STATUS), bytes.toByteArray());
        check(progress.equals(readProgress(null)));
    }

    private Progress readProgress(byte[] expected) throws IOException {
        Frame frame = open(active.entry.path.resolve(STATUS), MAX_PROGRESS, JOURNAL, active.entry.id);
        check(expected == null || MessageDigest.isEqual(expected, frame.digest));
        var input = frame.input;
        check(MessageDigest.isEqual(input.readNBytes(DIGEST), active.digest));
        input.skipNBytes(16);
        int flags = input.readUnsignedByte();
        check(flags <= 3);
        var progress = new Progress(bits(input), bits(input), (flags & 1) != 0, (flags & 2) != 0);
        check(input.read() == -1);
        progress.validate(active.changes);
        active = new Active(active.entry, active.file, active.digest, active.changes, frame.digest);
        return progress;
    }

    private static BitSet bits(DataInputStream input) throws IOException {
        int length = input.readUnsignedShort();
        check(length <= CELLS / 8);
        byte[] bytes = input.readNBytes(length);
        check(bytes.length == length && (length == 0 || bytes[length - 1] != 0));
        return BitSet.valueOf(bytes);
    }

    private void header(DataOutputStream out, int version, UUID id) throws IOException {
        out.writeInt(version);
        out.writeLong(scope.getMostSignificantBits());
        out.writeLong(scope.getLeastSignificantBits());
        out.writeLong(id.getMostSignificantBits());
        out.writeLong(id.getLeastSignificantBits());
    }

    private Frame open(Path path, int limit, int version, UUID id) throws IOException {
        long size = attributes(path).size();
        check(size > DIGEST && size <= limit);
        byte[] bytes;
        try (var stream = Files.newInputStream(path, NOFOLLOW_LINKS)) {
            bytes = stream.readNBytes((int) size + 1);
        }
        check(bytes.length == size);
        int length = bytes.length - DIGEST;
        byte[] digest = digest(bytes, length);
        check(MessageDigest.isEqual(digest, Arrays.copyOfRange(bytes, length, bytes.length)));
        var input = new DataInputStream(new ByteArrayInputStream(bytes, 0, length));
        check(input.readInt() == version && input.readLong() == scope.getMostSignificantBits()
                && input.readLong() == scope.getLeastSignificantBits() && input.readLong() == id.getMostSignificantBits()
                && input.readLong() == id.getLeastSignificantBits());
        return new Frame(input, digest);
    }

    private static byte[] digest(byte[] bytes, int length) {
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            hash.update(bytes, 0, length);
            return hash.digest();
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalArgumentException("storage", error);
        }
    }

    private static void install(Path file, byte[] payload) throws IOException {
        Path tmp = Files.createTempFile(file.getParent(), "journal-", ".tmp");
        try {
            try (var channel = FileChannel.open(tmp, StandardOpenOption.WRITE, NOFOLLOW_LINKS)) {
                for (byte[] part : List.of(payload, digest(payload, payload.length))) {
                    var buffer = ByteBuffer.wrap(part);
                    while (buffer.hasRemaining()) channel.write(buffer);
                }
                channel.force(true);
            }
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new IllegalArgumentException("storage");
    }

    @FunctionalInterface
    private interface Access<T> { T run() throws IOException; }

    private static synchronized <T> T guarded(Access<T> operation) {
        try {
            return operation.run();
        } catch (Quota exhausted) {
            throw exhausted;
        } catch (IOException | RuntimeException error) {
            throw new IllegalArgumentException("storage", error);
        }
    }
}
