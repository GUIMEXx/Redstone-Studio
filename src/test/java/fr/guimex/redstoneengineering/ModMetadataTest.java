package fr.guimex.redstoneengineering;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.ModInitializer;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModMetadataTest {
    private JsonObject metadata;

    @BeforeEach
    void readPackagedMetadata() throws IOException {
        var resource = ModMetadataTest.class.getResourceAsStream("/fabric.mod.json");
        assertNotNull(resource, "fabric.mod.json doit être présent dans les ressources du mod");
        try (var reader = new InputStreamReader(resource, StandardCharsets.UTF_8)) {
            metadata = JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    @Test
    void declaresRedstoneEngineeringForBothEnvironments() {
        assertEquals(new JsonPrimitive(1), metadata.get("schemaVersion"), "Schéma du manifeste Fabric");
        assertEquals(new JsonPrimitive("redstoneengineering"), metadata.get("id"), "Identifiant public du mod");
        assertEquals(new JsonPrimitive("CPULab"), metadata.get("name"), "Nom affiché du mod");
        assertEquals(new JsonPrimitive("assets/redstoneengineering/icon.png"), metadata.get("icon"));
        assertEquals(new JsonPrimitive("*"), metadata.get("environment"), "Chargement côté client et serveur");
    }

    @ParameterizedTest(name = "point d’entrée {0}")
    @MethodSource("entrypoints")
    void declaresLoadableEntrypoint(String key, String className, Class<?> initializer)
            throws ReflectiveOperationException {
        var entrypoints = metadata.getAsJsonObject("entrypoints");
        assertNotNull(entrypoints, "La section entrypoints est obligatoire pour CPULab");
        var declarations = entrypoints.getAsJsonArray(key);
        assertNotNull(declarations, "Point d’entrée manquant : " + key);
        assertTrue(declarations.contains(new JsonPrimitive(className)), "Classe attendue : " + className);

        var entrypoint = Class.forName(className, false, ModMetadataTest.class.getClassLoader());
        assertTrue(initializer.isAssignableFrom(entrypoint), "Interface Fabric attendue : " + initializer.getName());
        entrypoint.getConstructor();
    }

    private static Stream<@NonNull Arguments> entrypoints() {
        return Stream.of(
                Arguments.of("main", "fr.guimex.redstoneengineering.RedstoneEngineering", ModInitializer.class),
                Arguments.of("client", "fr.guimex.redstoneengineering.client.RedstoneEngineeringClient",
                        ClientModInitializer.class));
    }
}
