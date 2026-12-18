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

package com.terraforged.mod.worldgen;

import com.terraforged.mod.TerraForged;
import com.terraforged.mod.worldgen.asset.TerrainNoise;
import com.terraforged.mod.worldgen.biome.BiomeGenerator;
import com.terraforged.mod.worldgen.biome.Source;
import com.terraforged.mod.worldgen.noise.NoiseGenerator;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallOptions;
import com.terraforged.mod.worldgen.noise.ContinentMode;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.WorldGenSettings;

public class GeneratorPreset {
    public static Generator build(TerrainLevels levels, RegistryAccess registries) {
        return build(levels, ContinentMode.STRATHFALL, registries);
    }

    public static Generator build(TerrainLevels levels, ContinentMode mode, RegistryAccess registries) {
        return build(levels, mode, StrathfallOptions.DEFAULT, registries);
    }

    public static Generator build(TerrainLevels levels, ContinentMode mode, StrathfallOptions options, RegistryAccess registries) {
        var terrain = TerraForged.TERRAINS.entries(registries, TerrainNoise[]::new);

        var biomeGenerator = new BiomeGenerator(registries);
        // The simulated worlds are eroded as they are built, so they take no erosion pass per chunk.
        var noiseGenerator = mode == ContinentMode.STRATHFALL
                ? new StrathfallNoise(levels, options)
                : new NoiseGenerator(levels, terrain, mode).withErosion();
        var biomeSource = new Source(noiseGenerator, registries);
        var vanillaGen = getVanillaGen(biomeSource, registries);

        return new Generator(levels, mode, options, vanillaGen, biomeSource, biomeGenerator, noiseGenerator);
    }

    public static LevelStem getDefault(RegistryAccess registries) {
        var generator = build(TerrainLevels.DEFAULT.get().copy(), registries);
        var type = registries.registryOrThrow(Registries.DIMENSION_TYPE);
        return new LevelStem(type.getHolderOrThrow(BuiltinDimensionTypes.OVERWORLD), generator);
    }

    public static VanillaGen getVanillaGen(BiomeSource biomes, RegistryAccess access) {
        var structures = access.registryOrThrow(Registries.STRUCTURE_SET);
        var parameters = access.registryOrThrow(Registries.NOISE);
        var settings = access.registryOrThrow(Registries.NOISE_SETTINGS)
                .getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD);
        return new VanillaGen(biomes, settings, parameters, structures);
    }

    public static boolean isTerraForgedWorld(WorldGenSettings settings) {
        var stem = settings.dimensions().dimensions().get(LevelStem.OVERWORLD);
        return stem != null && getGenerator(stem.generator()) != null;
    }

    public static boolean isTerraForgedWorld(ServerLevel level) {
        return getGenerator(level) != null;
    }

    public static Generator getGenerator(ServerLevel level) {
        return getGenerator(level.getChunkSource().getGenerator());
    }

    private static Generator getGenerator(ChunkGenerator chunkGenerator) {
//        if (chunkGenerator instanceof GeneratorProfiler profiler) {
//            chunkGenerator = profiler.getGenerator();
//        }

        if (chunkGenerator instanceof Generator generator) {
            return generator;
        }

        return null;
    }
}
