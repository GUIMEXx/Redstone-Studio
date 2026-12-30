package fr.guimex.redstoneengineering.config;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import fr.guimex.redstoneengineering.config.AutoDustFilter.Color;
import fr.guimex.redstoneengineering.config.AutoDustFilter.SupportFamily;
import fr.guimex.redstoneengineering.config.HudPreferences.Anchor;
import fr.guimex.redstoneengineering.config.HudPreferences.Format;
import fr.guimex.redstoneengineering.config.HudPreferences.Information;
import fr.guimex.redstoneengineering.config.HudPreferences.Position;
import org.jspecify.annotations.NonNull;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

final class ConfigurationJson {
    private static final int SCHEMA_VERSION = 1;
    private static final Pattern INTEGER = Pattern.compile("-?(0|[1-9][0-9]*)");

    private ConfigurationJson() {
    }

    record Document(AutoDustFilter filter, HudPreferences hud) {
        static Document defaults() {
            return new Document(AutoDustFilter.defaults(), HudPreferences.defaults());
        }
    }

    static Document decode(byte[] bytes) throws IOException {
        String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        // Distinguer une version inconnue même si ses propriétés précèdent la version.
        validateVersion(json);

        try (JsonReader reader = strictReader(json)) {
            reader.beginObject();
            AutoDustFilter filter = null;
            HudPreferences hud = null;
            while (reader.hasNext()) {
                switch (reader.nextName()) {
                    case "schemaVersion" -> reader.skipValue();
                    case "autodust" -> {
                        require(filter == null, "Propriété autodust répétée");
                        filter = readFilter(reader);
                    }
                    case "hud" -> {
                        require(hud == null, "Propriété hud répétée");
                        hud = readHud(reader);
                    }
                    default -> throw new IOException("Propriété racine inconnue");
                }
            }
            reader.endObject();
            return new Document(filter == null ? AutoDustFilter.defaults() : filter,
                    hud == null ? HudPreferences.defaults() : hud);
        }
    }

    private static void validateVersion(String json) throws IOException {
        try (JsonReader reader = strictReader(json)) {
            require(reader.peek() == JsonToken.BEGIN_OBJECT, "Objet racine attendu");
            reader.beginObject();
            String version = null;
            while (reader.hasNext()) {
                if (!reader.nextName().equals("schemaVersion")) {
                    reader.skipValue();
                    continue;
                }

                require(version == null, "Propriété schemaVersion répétée");
                require(reader.peek() == JsonToken.NUMBER, "Version entière attendue");
                version = reader.nextString();
                require(INTEGER.matcher(version).matches(), "Version entière attendue");
            }
            reader.endObject();
            require(reader.peek() == JsonToken.END_DOCUMENT, "Contenu après l'objet racine");
            if (version == null) {
                throw new IOException("Propriété schemaVersion obligatoire");
            }
            if (!version.equals(Integer.toString(SCHEMA_VERSION))) {
                throw new UnsupportedVersionException();
            }
        }
    }

    private static AutoDustFilter readFilter(JsonReader reader) throws IOException {
        require(reader.peek() == JsonToken.BEGIN_OBJECT, "Objet autodust attendu");
        reader.beginObject();
        Set<@NonNull SupportFamily> families = null;
        Set<@NonNull Color> colors = null;
        while (reader.hasNext()) {
            switch (reader.nextName()) {
                case "supportFamilies" -> {
                    require(families == null, "Propriété supportFamilies répétée");
                    families = readIds(reader, SupportFamily.values(), SupportFamily::id);
                }
                case "colors" -> {
                    require(colors == null, "Propriété colors répétée");
                    colors = readIds(reader, Color.values(), Color::id);
                }
                default -> throw new IOException("Propriété autodust inconnue");
            }
        }
        reader.endObject();

        AutoDustFilter defaults = AutoDustFilter.defaults();
        return new AutoDustFilter(families == null ? defaults.supportFamilies() : families,
                colors == null ? defaults.colors() : colors);
    }

    private static HudPreferences readHud(JsonReader reader) throws IOException {
        HudPreferences defaults = HudPreferences.defaults();
        Format format = defaults.format();
        boolean enabled = defaults.enabled();
        int scale = defaults.scale();
        int opacity = defaults.opacity();
        Anchor anchor = defaults.position().anchor();
        int horizontal = 0;
        int vertical = 0;
        Set<@NonNull Information> information = defaults.information();
        boolean notifications = defaults.notifications();
        Set<String> seen = new HashSet<>();

        require(reader.peek() == JsonToken.BEGIN_OBJECT, "Objet hud attendu");
        reader.beginObject();
        while (reader.hasNext()) {
            String name = reader.nextName();
            require(seen.add(name), "Propriété hud répétée");
            switch (name) {
                case "format" -> format = readEnum(reader, Format.values());
                case "enabled" -> enabled = readBoolean(reader);
                case "scale" -> scale = readInteger(reader);
                case "opacity" -> opacity = readInteger(reader);
                case "anchor" -> anchor = readEnum(reader, Anchor.values());
                case "horizontal" -> horizontal = readInteger(reader);
                case "vertical" -> vertical = readInteger(reader);
                case "information" -> information = readIds(reader, Information.values(), ConfigurationJson::enumId);
                case "notifications" -> notifications = readBoolean(reader);
                default -> throw new IOException("Propriété hud inconnue");
            }
        }
        reader.endObject();
        return new HudPreferences(format, enabled, scale, opacity, new Position(anchor, horizontal, vertical),
                information, notifications);
    }

    private static int readInteger(JsonReader reader) throws IOException {
        require(reader.peek() == JsonToken.NUMBER, "Entier attendu");
        String value = reader.nextString();
        require(INTEGER.matcher(value).matches(), "Entier attendu");
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException error) {
            throw new IOException("Entier hors limites", error);
        }
    }

    private static boolean readBoolean(JsonReader reader) throws IOException {
        require(reader.peek() == JsonToken.BOOLEAN, "Booléen attendu");
        return reader.nextBoolean();
    }

    private static <E extends Enum<E>> @NonNull E readEnum(JsonReader reader, @NonNull E[] values) throws IOException {
        require(reader.peek() == JsonToken.STRING, "Identifiant texte attendu");
        return findId(reader.nextString(), values, ConfigurationJson::enumId);
    }

    private static String enumId(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static <E extends Enum<E>> Set<@NonNull E> readIds(JsonReader reader, @NonNull E[] values,
                                                             Function<@NonNull E, String> id) throws IOException {
        require(reader.peek() == JsonToken.BEGIN_ARRAY, "Tableau d'identifiants attendu");
        reader.beginArray();
        Set<@NonNull E> selected = new HashSet<>();
        while (reader.hasNext()) {
            require(reader.peek() == JsonToken.STRING, "Identifiant texte attendu");
            selected.add(findId(reader.nextString(), values, id));
        }
        reader.endArray();
        return selected;
    }

    private static <E> @NonNull E findId(String expected, @NonNull E[] values, Function<@NonNull E, String> id)
            throws IOException {
        for (var value : values) {
            if (id.apply(value).equals(expected)) {
                return value;
            }
        }
        throw new IOException("Identifiant de configuration inconnu");
    }

    static byte[] encode(Document document) throws IOException {
        AutoDustFilter filter = document.filter();
        HudPreferences hud = document.hud();
        StringWriter output = new StringWriter();
        try (JsonWriter writer = new JsonWriter(output)) {
            writer.setStrictness(Strictness.STRICT);
            writer.setIndent("  ");
            writer.beginObject();
            writer.name("schemaVersion").value(SCHEMA_VERSION);
            writer.name("autodust").beginObject();
            writer.name("supportFamilies");
            writeIds(writer, filter.supportFamilies(), SupportFamily.values(), SupportFamily::id);
            writer.name("colors");
            writeIds(writer, filter.colors(), Color.values(), Color::id);
            writer.endObject();
            if (!hud.equals(HudPreferences.defaults())) {
                writer.name("hud").beginObject();
                writer.name("format").value(enumId(hud.format()));
                writer.name("enabled").value(hud.enabled());
                writer.name("scale").value(hud.scale());
                writer.name("opacity").value(hud.opacity());
                writer.name("anchor").value(enumId(hud.position().anchor()));
                writer.name("horizontal").value(hud.position().horizontal());
                writer.name("vertical").value(hud.position().vertical());
                writer.name("information");
                writeIds(writer, hud.information(), Information.values(), ConfigurationJson::enumId);
                writer.name("notifications").value(hud.notifications());
                writer.endObject();
            }
            writer.endObject();
        }
        return (output + "\n").getBytes(StandardCharsets.UTF_8);
    }

    private static <E> void writeIds(JsonWriter writer, Set<@NonNull E> selected, @NonNull E[] values,
                                     Function<@NonNull E, String> id) throws IOException {
        writer.beginArray();
        for (var value : values) {
            if (selected.contains(value)) {
                writer.value(id.apply(value));
            }
        }
        writer.endArray();
    }

    private static JsonReader strictReader(String json) {
        JsonReader reader = new JsonReader(new StringReader(json));
        reader.setStrictness(Strictness.STRICT);
        return reader;
    }

    private static void require(boolean valid, String message) throws IOException {
        if (!valid) {
            throw new IOException(message);
        }
    }

    static final class UnsupportedVersionException extends IOException {
        private static final long serialVersionUID=1L;
    }
}
