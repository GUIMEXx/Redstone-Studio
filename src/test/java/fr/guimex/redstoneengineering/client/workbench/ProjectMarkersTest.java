package fr.guimex.redstoneengineering.client.workbench;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import static org.junit.jupiter.api.Assertions.*;

final class ProjectMarkersTest {
    @TempDir Path temp;

    @Test void markersSurviveReopeningButDoNotFollowARecreatedDirectory() throws Exception {
        var world = Files.createDirectory(temp.resolve("Atelier"));
        var lock = Files.writeString(world.resolve("session.lock"), "test");
        String dim = "minecraft:overworld";
        String prefix = Projects.pointPrefix(world, dim);
        assertFalse(prefix.contains(temp.toString()));
        assertFalse(("Atelier / minecraft:overworld / 1, 2, 3").startsWith(prefix));
        Files.writeString(lock, "réouverture");
        try (var channel = FileChannel.open(lock, StandardOpenOption.WRITE); var held = channel.lock()) {
            assertTrue(held.isValid());
            assertEquals(prefix, Projects.pointPrefix(world.resolve("."), dim));
        }
        assertNotEquals(prefix, Projects.pointPrefix(world, "minecraft:the_nether"));
        try (var files = Files.list(world)) {
            assertEquals(java.util.List.of(lock), files.toList());
        }
        Files.move(world, temp.resolve("Archives"));
        var other = Files.createDirectory(temp.resolve("Autre"));
        Files.writeString(other.resolve("session.lock"), "réouverture");
        Files.move(other, world);
        assertNotEquals(prefix, Projects.pointPrefix(world, dim));
    }

    @Test void missingIdentityDoesNotCreateAMarkerFile() throws Exception {
        var world = Files.createDirectory(temp.resolve("Atelier"));
        assertThrows(IOException.class, () -> Projects.pointPrefix(world, "minecraft:overworld"));
        try (var files = Files.list(world)) {
            assertEquals(0, files.count());
        }
    }
}
