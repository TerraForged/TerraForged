/*
 * MIT License
 *
 * Copyright (c) 2021 TerraForged
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.terraforged.mod.data.gen;

import com.google.common.hash.Hashing;
import com.google.common.hash.HashingOutputStream;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.terraforged.mod.CommonAPI;
import com.terraforged.mod.TerraForged;
import com.terraforged.mod.data.VanillaFeatureOrder;
import com.terraforged.mod.data.codec.Codecs;
import com.terraforged.mod.data.util.JsonFormatter;
import com.terraforged.mod.hooks.BuiltinBiomes;
import com.terraforged.mod.registry.DataRegistry;
import com.terraforged.mod.util.FileUtil;
import com.terraforged.mod.util.TagLoader;
import com.terraforged.mod.worldgen.GeneratorPreset;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.CachedOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class DataGen {
    private static final float CLOUD_HEIGHT = 300F;

    private final CachedOutput cache;
    private final List<CompletableFuture<?>> tasks = new ObjectArrayList<>();

    public DataGen(CachedOutput cache) {
        this.cache = cache;
    }

    protected CompletableFuture<?> doExport(Path dir) {
        FileUtil.delete(dir);

        var registries = BuiltinBiomes.builtinCopy();
        var writeOps = RegistryOps.create(JsonOps.INSTANCE, registries);

        TagLoader.bindTags(registries);

        genPreset(dir, registries, writeOps);
        genBuiltin(dir, registries, writeOps);
        genDimensionType(dir, registries, writeOps);

        return CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new));
    }

    public static CompletableFuture<?> export(Path dir, CachedOutput cache) {
        return new DataGen(cache).doExport(dir);
    }

    private void genPreset(Path dir, RegistryAccess registries, RegistryOps<JsonElement> writeOps) {
        var normal = registries.lookupOrThrow(Registries.WORLD_PRESET)
                .getOrThrow(WorldPresets.NORMAL);

        var json = Codecs.encode(normal.value(), WorldPreset.DIRECT_CODEC, writeOps).getAsJsonObject();
        var dimension = GeneratorPreset.getDefault(registries);
        var dimensionJson = Codecs.encode(dimension, LevelStem.CODEC, writeOps).getAsJsonObject();
        dimensionJson.addProperty("type", TerraForged.location("overworld").toString());

        var dimensions = json.getAsJsonObject("dimensions");
        dimensions.add(LevelStem.OVERWORLD.identifier().toString(), dimensionJson);

        export(dir, Registries.WORLD_PRESET, TerraForged.WORLD_PRESET, json);
    }

    private void genDimensionType(Path dir, RegistryAccess registries, RegistryOps<JsonElement> writeOps) {
        var registry = registries.lookupOrThrow(Registries.DIMENSION_TYPE);
        var overworld = registry.getOrThrow(BuiltinDimensionTypes.OVERWORLD);

        var json = Codecs.encode(overworld.value(), DimensionType.DIRECT_CODEC, writeOps).getAsJsonObject();
        json.addProperty("height", 1024);
        json.addProperty("logical_height", 1024);
        json.getAsJsonObject("attributes").addProperty(BuiltInRegistries.ENVIRONMENT_ATTRIBUTE.getKey(EnvironmentAttributes.CLOUD_HEIGHT).toString(), CLOUD_HEIGHT);

        export(dir, Registries.DIMENSION_TYPE, TerraForged.location("overworld"), json);
    }

    private void genBuiltin(Path dir, RegistryAccess registries, RegistryOps<JsonElement> writeOps) {
        for (var registry : CommonAPI.get().getRegistryManager().getRegistries()) {
            export(dir, registry, registries, writeOps);
        }
    }

    private void genTags(Path dir, RegistryAccess registries, RegistryOps<JsonElement> writeOps) {

    }

    private <T> void export(Path dir, DataRegistry<T> builtin, RegistryAccess access, DynamicOps<JsonElement> ops) {
        var registry = access.lookupOrThrow(builtin.key().get());

        TerraForged.LOG.info("Exporting registry: {}", registry.key());
        for (var entry : builtin) {
            try {
                var value = registry.getOptional(entry.getKey()).orElseGet(entry::getValue);
                var json = value instanceof Biome biome
                        ? encodeBiome(biome, ops)
                        : builtin.codec().encodeStart(ops, value).getOrThrow();

                export(dir, registry.key(), entry.getKey().identifier(), json);
            } catch (Throwable t) {
                throw new EncodingException(entry.getKey(), t);
            }
        }
    }

    /**
     * Writes a biome. One defined in code takes its features and carvers from another set of registries than the one
     * being written, so they are written by name.
     */
    private static JsonElement encodeBiome(Biome biome, DynamicOps<JsonElement> ops) {
        var bare = new Biome.BiomeBuilder()
                .temperature(biome.getBaseTemperature())
                .downfall(CommonAPI.get().getDownfall(biome))
                .hasPrecipitation(biome.hasPrecipitation())
                .specialEffects(biome.getSpecialEffects())
                .putAttributes(biome.getAttributes())
                .mobSpawnSettings(biome.getMobSettings())
                .generationSettings(BiomeGenerationSettings.EMPTY)
                .build();

        var json = Biome.DIRECT_CODEC.encodeStart(ops, bare).getOrThrow().getAsJsonObject();
        var source = VanillaFeatureOrder.sort(biome.getGenerationSettings());

        var features = new JsonArray();
        for (var step : source.features()) {
            var names = new JsonArray();
            for (var feature : step) {
                names.add(feature.unwrapKey().orElseThrow().identifier().toString());
            }
            features.add(names);
        }
        json.add("features", features);

        var carvers = new JsonArray();
        for (var carver : source.getCarvers()) {
            carvers.add(carver.unwrapKey().orElseThrow().identifier().toString());
        }
        json.add("carvers", carvers);

        return json;
    }

    private void export(Path dir, ResourceKey<?> registry, Identifier name, JsonElement json) {
        var file = dir.resolve("data")
                .resolve(name.getNamespace())
                .resolve(registry.identifier().getPath())
                .resolve(name.getPath() + ".json");

        if (cache != null) {
            writeCached(file, json);
        } else {
            tasks.add(CompletableFuture.runAsync(() -> writeDirect(file, json)));
        }
    }

    protected void writeDirect(Path path, JsonElement json) {
        var parent = path.getParent();
        if (!Files.exists(parent)) {
            try {
                Files.createDirectories(parent);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        try (var out = Files.newBufferedWriter(path)) {
            JsonFormatter.format(json, out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @SuppressWarnings("UnstableApiUsage")
    protected void writeCached(Path path, JsonElement json) {
        try {
            var byteOut = new ByteArrayOutputStream();
            var hashOut = new HashingOutputStream(Hashing.sha1(), byteOut);

            JsonFormatter.format(json, hashOut);

            cache.writeIfNeeded(path, byteOut.toByteArray(), hashOut.hash());
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static String logError(String s) {
        TerraForged.LOG.warn(s);
        return s;
    }
}
