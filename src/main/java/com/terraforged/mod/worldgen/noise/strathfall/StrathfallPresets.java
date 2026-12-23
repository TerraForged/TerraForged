package com.terraforged.mod.worldgen.noise.strathfall;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.terraforged.mod.TerraForged;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;

/**
 * Named sets of options to start a world from. The built-in ones are files in the mod's jar under
 * {@code terraforged/presets/}, listed in order by its {@code index.json}; they are read off the classpath, so a
 * server and the checks have them as well as the settings screen. A player's own are files of the same form in a
 * folder of the config.
 *
 * <p>A preset is {@code {"name": ..., "description": ..., "options": {key: value, ...}}}. The description may be
 * left out. An option the preset leaves out takes what the default preset has: the first the index lists, which must give
 * every option. The name and description of a built-in preset are keys in the language file; a player's own are
 * shown as written.
 */
public final class StrathfallPresets {
    /**
     * A preset as read.
     *
     * @param id          its file's name, less ".json"
     * @param description empty where the file gives none
     */
    public record Preset(String id, String name, String description, boolean builtIn, StrathfallOptions options) {}

    /** The built-in presets in the order they are listed; the first is the default, that the rest are filled out from. */
    public record Index(List<String> presets) {
        public String defaultPreset() {
            return presets.get(0);
        }
    }

    private static final String ROOT = "/terraforged/presets/";
    /** A player's file larger than this is not a preset, and is passed over unread. */
    private static final long LARGEST_FILE = 64 * 1024;
    private static final int LONGEST_ID = 48;
    public static final int LONGEST_NAME = 32;
    private static final int LONGEST_DESCRIPTION = 200;
    // The mod's own log by name: TerraForged.LOG would load the mod's main class, which a check run without the game cannot.
    private static final Logger LOG = LogManager.getLogger(TerraForged.TITLE);

    private StrathfallPresets() {}

    // ---- the built-in presets ----

    private static final class Holder {
        static final Index INDEX = readIndex();
    }

    private static final class BuiltIn {
        static final List<Preset> PRESETS = readBuiltIn();
    }

    public static Index index() {
        return Holder.INDEX;
    }

    /** The built-in presets, in order. A missing or broken one stops the game, as the mod is then broken. */
    public static List<Preset> builtIn() {
        return BuiltIn.PRESETS;
    }

    /** The values a built-in preset gives, by key, as its file has them. */
    static Map<String, Double> builtInValues(String id) {
        return values(readResource(id + ".json"), ROOT + id + ".json");
    }

    private static Index readIndex() {
        var json = readResource("index.json");
        try {
            var presets = new ArrayList<String>();
            for (JsonElement id : json.getAsJsonArray("presets")) presets.add(id.getAsString());
            if (presets.isEmpty()) throw new IllegalStateException("it lists no presets");
            return new Index(List.copyOf(presets));
        } catch (RuntimeException e) {
            throw new IllegalStateException("The built-in preset index " + ROOT + "index.json is broken", e);
        }
    }

    private static List<Preset> readBuiltIn() {
        var presets = new ArrayList<Preset>();
        for (String id : index().presets()) {
            var json = readResource(id + ".json");
            presets.add(new Preset(id, name(json, id), description(json), true, StrathfallOptions.fromMap(values(json, ROOT + id + ".json"))));
        }
        return List.copyOf(presets);
    }

    private static JsonObject readResource(String file) {
        var stream = StrathfallPresets.class.getResourceAsStream(ROOT + file);
        if (stream == null) throw new IllegalStateException("The built-in preset file " + ROOT + file + " is missing");

        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("The built-in preset file " + ROOT + file + " could not be read", e);
        }
    }

    // ---- a player's own presets ----

    /** The presets in a folder, by name. A file that is not a preset is passed over and said so in the log. */
    public static List<Preset> user(Path dir) {
        var presets = new ArrayList<Preset>();
        if (!Files.isDirectory(dir)) return presets;

        List<Path> files;
        try (var listing = Files.list(dir)) {
            files = listing.filter(file -> file.getFileName().toString().endsWith(".json")).toList();
        } catch (IOException e) {
            LOG.warn("Could not list the presets in {}", dir, e);
            return presets;
        }

        for (Path file : files) {
            String fileName = file.getFileName().toString();
            String id = fileName.substring(0, fileName.length() - ".json".length());
            try {
                if (!Files.isRegularFile(file) || Files.size(file) > LARGEST_FILE) {
                    LOG.warn("Passed over {}: it is not a preset file", file);
                    continue;
                }
                var json = readFile(file);
                presets.add(new Preset(id, name(json, id), description(json), false, StrathfallOptions.fromMap(values(json, file.toString()))));
            } catch (IOException | RuntimeException e) {
                LOG.warn("Passed over the preset {}: {}", file, e.getMessage());
            }
        }
        presets.sort(Comparator.comparing(preset -> preset.name().toLowerCase(Locale.ROOT)));
        return presets;
    }

    private static JsonObject readFile(Path file) throws IOException {
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    /**
     * The name of the file a preset of this name is kept in, less ".json": the name in lower case with anything
     * but letters, the digits 0 to 9, '-' and '_' made '_'. Null where nothing of the name is left to make one.
     */
    public static String fileId(String name) {
        String id = name.strip().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}0-9_-]+", "_").replaceAll("^_+|_+$", "");
        if (id.length() > LONGEST_ID) id = id.substring(0, LONGEST_ID);
        if (id.isEmpty()) return null;
        // Names Windows keeps for devices, which no file may have whatever follows the dot.
        if (id.matches("con|prn|aux|nul|com[0-9]|lpt[0-9]")) id += "_";
        return id;
    }

    /** Whether a preset may be written to the file of this id: {@link #user} reads files of any name. */
    public static boolean isFileId(String id) {
        return id != null && id.matches("[\\p{L}0-9_-]+") && !id.matches("(?i)con|prn|aux|nul|com[0-9]|lpt[0-9]");
    }

    /**
     * Writes a preset of every option into a folder, as the file of the given id, over the one there if there is
     * one, whose description is kept. The id is one {@link #fileId} made or one {@link #user} read.
     */
    public static Preset save(Path dir, String id, String name, StrathfallOptions options) throws IOException {
        if (!isFileId(id)) throw new IllegalArgumentException("Not a preset file name: " + id);

        var file = dir.resolve(id + ".json");
        String description = descriptionIn(file);
        var json = new JsonObject();
        json.addProperty("name", name.strip());
        if (!description.isEmpty()) json.addProperty("description", description);
        var values = new JsonObject();
        options.asMap().forEach(values::addProperty);
        json.add("options", values);

        Files.createDirectories(dir);
        var temporary = dir.resolve(id + ".json.tmp");
        Files.writeString(temporary, new GsonBuilder().setPrettyPrinting().create().toJson(json), StandardCharsets.UTF_8);
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        return new Preset(id, name.strip(), description, false, options.copy());
    }

    public static void delete(Path dir, Preset preset) throws IOException {
        if (preset.builtIn()) throw new IllegalArgumentException("A built-in preset cannot be deleted");
        Files.deleteIfExists(dir.resolve(preset.id() + ".json"));
    }

    // ---- reading one ----

    private static String name(JsonObject json, String id) {
        var name = json.get("name");
        String text = name != null && name.isJsonPrimitive() && !name.getAsString().isBlank() ? name.getAsString().strip() : id;
        return text.length() > LONGEST_NAME ? text.substring(0, LONGEST_NAME) : text;
    }

    private static String description(JsonObject json) {
        var description = json.get("description");
        if (description == null || !description.isJsonPrimitive()) return "";
        String text = description.getAsString().strip();
        return text.length() > LONGEST_DESCRIPTION ? text.substring(0, LONGEST_DESCRIPTION) : text;
    }

    /** The description in a player's preset file, empty where there is no file or it cannot be read. */
    private static String descriptionIn(Path file) {
        try {
            return Files.isRegularFile(file) && Files.size(file) <= LARGEST_FILE ? description(readFile(file)) : "";
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    /** The numbers under "options", by key. Anything there that is not a number is passed over. */
    private static Map<String, Double> values(JsonObject json, String where) {
        var options = json.get("options");
        if (options == null || !options.isJsonObject()) {
            throw new IllegalStateException(where + " has no \"options\" object");
        }
        var values = new HashMap<String, Double>();
        for (var entry : options.getAsJsonObject().entrySet()) {
            var value = entry.getValue();
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
                values.put(entry.getKey(), value.getAsDouble());
            }
        }
        return values;
    }
}
