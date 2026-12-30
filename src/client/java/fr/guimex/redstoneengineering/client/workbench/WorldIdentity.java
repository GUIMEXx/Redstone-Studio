package fr.guimex.redstoneengineering.client.workbench;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.UUID;

/** Le dossier du monde est seulement consulté. Aucune donnée n'y est ajoutée. */
final class WorldIdentity {
    private WorldIdentity() {}

    static UUID id(Path root) throws IOException {
        var path = root.toAbsolutePath().normalize();
        Class<? extends BasicFileAttributes> attributes = BasicFileAttributes.class;
        var directory = Files.readAttributes(path, attributes, LinkOption.NOFOLLOW_LINKS);
        if (directory == null || !directory.isDirectory()) throw new IOException("world");
        var lock = Files.readAttributes(path.resolve("session.lock"), attributes, LinkOption.NOFOLLOW_LINKS);
        if (lock == null || !lock.isRegularFile() || directory.fileKey() == null && lock.fileKey() == null
                && directory.creationTime().toMillis() <= 0 && lock.creationTime().toMillis() <= 0)
            throw new IOException("session");
        // session.lock est créé par Minecraft. Sa date de modification change à chaque ouverture.
        // La date de création complète fileKey, absent notamment sous Windows.
        String identity = path + "\0" + directory.fileKey() + "\0" + directory.creationTime()
                + "\0" + lock.fileKey() + "\0" + lock.creationTime();
        return UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    }
}
