package fr.guimex.redstoneengineering.config;

import fr.guimex.redstoneengineering.config.ConfigurationJson.Document;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardOpenOption.WRITE;

/**
 * Charge et sauvegarde les préférences locales. Une instance propriétaire par fichier
 * sérialise les accès et expose un instantané immuable sans lectures répétées.
 */
public final class ConfigurationStore {
    private static final int MAX_BYTES = 16 * 1024;

    private final Path file;
    private final Path backupFile;
    private final AtomicMove atomicMove;
    private FileState primary;
    private @Nullable FileState backup;
    private LoadResult current;

    /** Charge le fichier indiqué et consulte sa copie de secours si nécessaire. */
    public ConfigurationStore(Path file) {
        this(file, (source, target) -> Files.move(source, target, ATOMIC_MOVE));
    }

    // Le test d'un refus de déplacement utilise le même chemin que la sauvegarde réelle.
    ConfigurationStore(Path file, AtomicMove atomicMove) {
        this.file = file.toAbsolutePath();
        this.backupFile = this.file.resolveSibling(this.file.getFileName() + ".bak");
        this.atomicMove = atomicMove;
        reload();
    }

    /** Renvoie le résultat courant en mémoire. */
    public synchronized LoadResult current() {
        return current;
    }

    /** Relit explicitement le fichier et publie le filtre complet ou le résultat de reprise. */
    public synchronized LoadResult reload() {
        primary = inspect(file);
        FileState inspectedBackup = switch (primary.status()) {
            case MISSING, INVALID -> inspect(backupFile);
            default -> null;
        };
        backup = inspectedBackup;
        LoadStatus backupStatus = inspectedBackup == null ? null : inspectedBackup.status();
        Document document = switch (primary.status()) {
            case LOADED -> primary.document();
            case MISSING, INVALID -> inspectedBackup != null && inspectedBackup.status() == LoadStatus.LOADED
                    ? inspectedBackup.document() : Document.defaults();
            default -> Document.defaults();
        };
        current = new LoadResult(document.filter(), document.hud(), primary.status(), backupStatus);
        return current;
    }

    /**
     * Sauvegarde le filtre complet. Le succès publie le filtre en mémoire.
     * @throws IOException si une restauration est requise, si un conflit est détecté
     *                     ou si l'écriture sûre échoue
     */
    public synchronized void save(AutoDustFilter filter) throws IOException {
        saveSettings(new Document(Objects.requireNonNull(filter), current.hud()));
    }

    /** Enregistre le HUD si ses préférences ont changé, en conservant le filtre chargé. */
    public synchronized void saveHud(HudPreferences hud) throws IOException {
        if (!Objects.requireNonNull(hud).equals(current.hud())) {
            saveSettings(new Document(current.filter(), hud));
        }
    }

    private void saveSettings(Document document) throws IOException {
        if (primary.status() == LoadStatus.INVALID) {
            throw new IOException("Une restauration explicite est requise");
        }
        persist(document);
    }

    /**
     * Rétablit les valeurs d'origine et les enregistre. Si le principal était
     * invalide, renvoie le nom relatif de son archive.
     * @throws IOException si la configuration est en lecture seule ou si l'écriture sûre échoue
     */
    public synchronized Optional<Path> restoreDefaults() throws IOException {
        return persist(new Document(AutoDustFilter.defaults(), current.hud()));
    }

    /**
     * Réinstalle la copie de secours chargée. Renvoie le nom relatif de l'archive
     * du principal si ce dernier était invalide.
     * @throws IOException si aucune copie valide n'a été chargée, si elle a changé
     *                     ou si l'écriture sûre échoue
     */
    public synchronized Optional<Path> restoreBackup() throws IOException {
        FileState loadedBackup = backup;
        if (loadedBackup == null || loadedBackup.status() != LoadStatus.LOADED) {
            throw new IOException("Aucune copie de secours valide chargée");
        }
        return persist(loadedBackup.document());
    }

    private Optional<Path> persist(Document document) throws IOException {
        if (current.readOnly()) {
            throw new IOException("Configuration en lecture seule");
        }
        requireUnchanged(file, primary.bytes());
        requireLoadedBackupUnchanged();
        byte[] encoded = ConfigurationJson.encode(document);
        Files.createDirectories(file.getParent());
        Path temporary = writeNewFile(file, "-", ".tmp", encoded);
        Path archive = null;

        try {
            if (primary.status() == LoadStatus.LOADED) {
                replaceBackup();
            } else if (primary.status() == LoadStatus.INVALID) {
                archive = writeNewFile(file, ".corrupt-", ".bak", primary.bytes());
            }
            installChecked(temporary, encoded, file, primary.bytes());
        } catch (IOException | RuntimeException error) {
            discardTemporary(temporary, error);
            throw error;
        }

        primary = new FileState(LoadStatus.LOADED, encoded, document);
        backup = null;
        current = new LoadResult(document.filter(), document.hud(), LoadStatus.LOADED, null);
        return archive == null ? Optional.empty() : Optional.ofNullable(archive.getFileName());
    }

    private void requireLoadedBackupUnchanged() throws IOException {
        FileState loadedBackup = backup;
        if (loadedBackup != null && loadedBackup.status() == LoadStatus.LOADED) {
            requireUnchanged(backupFile, loadedBackup.bytes());
        }
    }

    private void replaceBackup() throws IOException {
        FileState previousBackup = inspect(backupFile);
        if (previousBackup.status() != LoadStatus.MISSING && previousBackup.status() != LoadStatus.LOADED) {
            throw new IOException("Copie de secours à déplacer avant sauvegarde");
        }

        Path temporary = writeNewFile(backupFile, "-", ".tmp", primary.bytes());
        try {
            installChecked(temporary, primary.bytes(), backupFile, previousBackup.bytes());
        } catch (IOException | RuntimeException error) {
            discardTemporary(temporary, error);
            throw error;
        }
    }

    // Un verrou Windows très bref peut empêcher le renommage. Toujours garder le déplacement atomique.
    private void installChecked(Path temporary, byte[] payload, Path target, byte @Nullable [] previous)
            throws IOException {
        for (int attempt = 0; ; attempt++) {
            if (attempt > 0) requireUnchanged(temporary, payload);
            if (target.equals(file)) requireLoadedBackupUnchanged();
            else requireUnchanged(file, primary.bytes());
            requireUnchanged(target, previous);
            try {
                atomicMove.install(temporary, target);
                return;
            } catch (AccessDeniedException locked) {
                if (attempt >= 2) throw locked;
                try {
                    Thread.sleep(5L << attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    locked.addSuppressed(interrupted);
                    throw locked;
                }
            }
        }
    }

    private static Path writeNewFile(Path target, String nameSuffix, String extension, byte[] bytes)
            throws IOException {
        Path temporary = Files.createTempFile(target.getParent(), target.getFileName() + nameSuffix, extension);
        try (FileChannel channel = FileChannel.open(temporary, WRITE, NOFOLLOW_LINKS)) {
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            channel.force(true);
        } catch (IOException | RuntimeException error) {
            discardTemporary(temporary, error);
            throw error;
        }
        return temporary;
    }

    private static void discardTemporary(Path path, Exception error) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException | RuntimeException cleanupError) {
            error.addSuppressed(cleanupError);
        }
    }

    private static void requireUnchanged(Path path, byte @Nullable [] expected) throws IOException {
        if (!Arrays.equals(expected, readBytes(path))) {
            throw new IOException("Le fichier " + path.getFileName() + " a changé. Rechargez la configuration.");
        }
    }

    private static FileState inspect(Path path) {
        byte[] bytes;
        try {
            bytes = readBytes(path);
        } catch (TooLargeException error) {
            return new FileState(LoadStatus.TOO_LARGE, null, null);
        } catch (IOException | SecurityException error) {
            return new FileState(LoadStatus.UNREADABLE, null, null);
        }
        if (bytes == null) {
            return new FileState(LoadStatus.MISSING, null, null);
        }

        try {
            return new FileState(LoadStatus.LOADED, bytes, ConfigurationJson.decode(bytes));
        } catch (ConfigurationJson.UnsupportedVersionException error) {
            return new FileState(LoadStatus.UNSUPPORTED_VERSION, null, null);
        } catch (IOException error) {
            return new FileState(LoadStatus.INVALID, bytes, null);
        }
    }

    // null représente seulement une absence confirmée. Tout autre refus remonte à l'appelant.
    private static byte @Nullable [] readBytes(Path path) throws IOException {
        try {
            Class<? extends BasicFileAttributes> type = BasicFileAttributes.class;
            BasicFileAttributes attributes = Files.readAttributes(path, type, NOFOLLOW_LINKS);
            if (attributes == null || !attributes.isRegularFile()) {
                throw new IOException("Fichier ordinaire attendu");
            }
            try (var input = Files.newInputStream(path, NOFOLLOW_LINKS)) {
                byte[] bytes = input.readNBytes(MAX_BYTES + 1);
                if (bytes.length > MAX_BYTES) {
                    throw new TooLargeException();
                }
                return bytes;
            }
        } catch (NoSuchFileException error) {
            return null;
        }
    }

    /** État observé à la dernière lecture du document. */
    public enum LoadStatus {
        MISSING, LOADED, INVALID, UNSUPPORTED_VERSION, TOO_LARGE, UNREADABLE
    }

    /**
     * Instantané des préférences et de leur origine.
     *
     * @param filter filtre complet disponible en mémoire
     * @param hud réglages du HUD disponibles en mémoire
     * @param primaryStatus état du fichier principal
     * @param backupStatus état de la copie de secours, ou null si elle n'a pas été consultée
     */
    public record LoadResult(AutoDustFilter filter, HudPreferences hud, LoadStatus primaryStatus,
                             @Nullable LoadStatus backupStatus) {
        /** Indique que le filtre provient de la copie de secours. */
        public boolean recoveredFromBackup() {
            return backupStatus == LoadStatus.LOADED;
        }

        /** Indique qu'une intervention externe est requise avant d'écrire. */
        public boolean readOnly() {
            return switch (primaryStatus) {
                case UNSUPPORTED_VERSION, TOO_LARGE, UNREADABLE -> true;
                default -> false;
            };
        }
    }

    @FunctionalInterface
    interface AtomicMove {
        void install(Path source, Path target) throws IOException;
    }

    // Le document existe après un chargement valide et les octets sont aussi gardés en cas de JSON invalide.
    private record FileState(LoadStatus status, byte[] bytes, Document document) {
    }

    private static final class TooLargeException extends IOException {
        private static final long serialVersionUID=1L;
    }
}
