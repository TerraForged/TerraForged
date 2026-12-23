package com.terraforged.mod.worldgen.datapack;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.terraforged.mod.TerraForged;
import com.terraforged.mod.worldgen.noise.ContinentMode;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallOptions;
import net.minecraft.SharedConstants;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The data pack a world's own settings are kept in. It holds one file, the TerraForged world preset, which is the
 * mod's default preset with the options chosen on the settings screen written under the generator's "strathfall".
 * It is written to the folder of data packs a new world is given, and is loaded over the defaults in the mod.
 */
public final class SettingsPack {
    public static final String NAME = "terraforged-settings";
    /** The pack as a pack repository names it. */
    public static final String ID = "file/" + NAME;

    private static final String PRESET = "data/" + TerraForged.MODID + "/worldgen/world_preset/normal.json";

    private SettingsPack() {}

    /** Writes the pack into a folder of data packs, over the one already there if there is one. */
    public static void write(Path packs, StrathfallOptions options) throws IOException {
        var defaults = DataPackExporter.getDefaultsPath();
        var source = defaults.getLeft().resolve(defaults.getRight()).normalize();
        var gson = new GsonBuilder().setPrettyPrinting().create();

        JsonObject preset;
        try (var reader = Files.newBufferedReader(source.resolve(PRESET))) {
            preset = JsonParser.parseReader(reader).getAsJsonObject();
        }

        var generator = preset.getAsJsonObject("dimensions").getAsJsonObject("minecraft:overworld").getAsJsonObject("generator");
        generator.addProperty("continent", ContinentMode.STRATHFALL.getSerializedName());
        generator.add("strathfall", gson.toJsonTree(options.asMap()));

        var pack = new JsonObject();
        pack.addProperty("description", "TerraForged world settings");
        var format = new JsonArray();
        format.add(SharedConstants.DATA_PACK_FORMAT_MAJOR);
        format.add(SharedConstants.DATA_PACK_FORMAT_MINOR);
        pack.add("min_format", format);
        pack.addProperty("max_format", SharedConstants.DATA_PACK_FORMAT_MAJOR);
        var meta = new JsonObject();
        meta.add("pack", pack);

        var root = packs.resolve(NAME);
        var file = root.resolve(PRESET);
        Files.createDirectories(file.getParent());
        Files.writeString(root.resolve("pack.mcmeta"), gson.toJson(meta));
        Files.writeString(file, gson.toJson(preset));

        TerraForged.LOG.info("Wrote world settings datapack to {}", root);
    }
}
