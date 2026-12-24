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

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.terraforged.mod.data.codec.WorldGenCodec;
import com.terraforged.mod.worldgen.biome.BiomeGenerator;
import com.terraforged.mod.worldgen.biome.Source;
import com.terraforged.mod.worldgen.noise.ContinentMode;
import com.terraforged.mod.worldgen.noise.INoiseGenerator;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallOptions;
import com.terraforged.mod.worldgen.terrain.StructureLevelling;
import com.terraforged.mod.worldgen.terrain.TerrainCache;
import com.terraforged.mod.worldgen.terrain.TerrainData;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import com.terraforged.mod.worldgen.util.ChunkUtil;
import com.terraforged.mod.worldgen.util.ThreadPool;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public class Generator extends ChunkGenerator implements IGenerator {
    public static final MapCodec<Generator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            TerrainLevels.CODEC.optionalFieldOf("levels", TerrainLevels.DEFAULT.get()).forGetter(g -> g.levels),
            ContinentMode.CODEC.optionalFieldOf("continent", ContinentMode.STRATHFALL).forGetter(g -> g.continentMode),
            // Always written, the default's values too: a world saved without them would change with the default preset.
            StrathfallOptions.CODEC.optionalFieldOf("strathfall").forGetter(g -> Optional.of(g.strathfallOptions)),
            WorldGenCodec.CODEC.forGetter(Generator::getRegistries)
    ).apply(instance, instance.stable((levels, continent, options, registries) ->
            GeneratorPreset.build(levels, continent, options.orElse(StrathfallOptions.DEFAULT), registries))));

    protected final Source biomeSource;
    protected final TerrainLevels levels;
    protected final ContinentMode continentMode;
    protected final StrathfallOptions strathfallOptions;
    protected final VanillaGen vanillaGen;
    protected final BiomeGenerator biomeGenerator;
    protected final INoiseGenerator noiseGenerator;
    protected final TerrainCache terrainCache;
    protected final ThreadLocal<GeneratorResource> localResource = ThreadLocal.withInitial(GeneratorResource::new);

    public Generator(TerrainLevels levels,
                     ContinentMode continentMode,
                     StrathfallOptions strathfallOptions,
                     VanillaGen vanillaGen,
                     Source biomeSource,
                     BiomeGenerator biomeGenerator,
                     INoiseGenerator noiseGenerator) {
        super(biomeSource);
        this.levels = levels;
        this.continentMode = continentMode;
        this.strathfallOptions = strathfallOptions;
        this.vanillaGen = vanillaGen;
        this.biomeSource = biomeSource;
        this.biomeGenerator = biomeGenerator;
        this.noiseGenerator = noiseGenerator;
        this.terrainCache = new TerrainCache(levels, noiseGenerator);
    }

    @Override
    public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> structures, RandomState state, long seed) {
        biomeSource.withSeed(seed);
        return super.createState(structures, state, seed);
    }

    protected RegistryAccess getRegistries() {
        return biomeSource.getRegistries();
    }

    public TerrainLevels getLevels() {
        return levels;
    }

    public ContinentMode getContinentMode() {
        return continentMode;
    }

    public StrathfallOptions getStrathfallOptions() {
        return strathfallOptions;
    }

    public BiomeGenerator getBiomeGenerator() {
        return biomeGenerator;
    }

    public VanillaGen getVanillaGen() {
        return vanillaGen;
    }

    public INoiseGenerator getNoiseGenerator() {
        return noiseGenerator;
    }

    public TerrainData getChunkData(int seed, ChunkPos pos) {
        return terrainCache.getNow(seed, pos);
    }

    public CompletableFuture<TerrainData> getChunkDataAsync(int seed, ChunkPos pos) {
        return terrainCache.getAsync(seed, pos);
    }

    @Override
    public MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public int getMinY() {
        return levels.minY;
    }

    @Override
    public int getSeaLevel() {
        // The game counts the sea level one above the highest water block (63 for water up to 62), as its own
        // worlds do; the levels here hold the highest water block.
        return levels.seaLevel + 1;
    }

    @Override
    public int getGenDepth() {
        return levels.maxY - levels.minY;
    }

    @Override
    public Source getBiomeSource() {
        return biomeSource;
    }

    @Override
    public void createStructures(RegistryAccess registries, ChunkGeneratorStructureState state, StructureManager structures, ChunkAccess chunk, StructureTemplateManager templates, ResourceKey<Level> level) {
        // Starts already here were levelled when they were made
        var existing = List.copyOf(chunk.getAllStarts().values());
        super.createStructures(registries, state, structures, chunk, templates, level);

        int seed = Seeds.get(state.randomState());
        for (var start : chunk.getAllStarts().values()) {
            if (existing.contains(start)) continue;
            StructureLevelling.apply(start, (x, z) -> getFirstFree(seed, x, z), levels.maxY - 1);
        }
    }

    /** The first free height above the ground or water a chunk will have at a column, making its terrain if need be. */
    private int getFirstFree(int seed, int x, int z) {
        var data = getChunkData(seed, new ChunkPos(x >> 4, z >> 4));
        return Math.max(data.getHeight(x & 15, z & 15), TerrainLevels.getWaterLevel(x & 15, z & 15, levels.seaLevel, data)) + 1;
    }

    @Override
    public void createReferences(WorldGenLevel level, StructureManager structureFeatures, ChunkAccess chunk) {
        terrainCache.hint(Seeds.get(level.getSeed()), chunk.getPos());
        super.createReferences(level, structureFeatures, chunk);
    }

    @Override
    public CompletableFuture<ChunkAccess> createBiomes(RandomState state, Blender blender, StructureManager structures, ChunkAccess chunk) {
        terrainCache.hint(Seeds.get(state), chunk.getPos());
        return CompletableFuture.supplyAsync(() -> {
            ChunkUtil.fillNoiseBiomes(chunk, biomeSource, localResource.get());
            return chunk;
        }, ThreadPool.EXECUTOR);
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState state, StructureManager structureManager, ChunkAccess chunkAccess) {
        return terrainCache.combineAsync(ThreadPool.EXECUTOR, Seeds.get(state), chunkAccess, (chunk, terrainData) -> {
            ChunkUtil.fillChunk(levels.seaLevel, chunk, terrainData, ChunkUtil.FILLER, localResource.get());
            ChunkUtil.primeHeightmaps(levels.seaLevel, chunk, terrainData, ChunkUtil.FILLER);
            ChunkUtil.buildStructureTerrain(chunk, structureManager);
            return chunk;
        });
    }

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState state, ChunkAccess chunk) {
        biomeGenerator.surface(chunk, region, state, this);
    }

    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState state, BiomeManager biomes, StructureManager structures, ChunkAccess chunk) {
        biomeGenerator.carve(seed, chunk, region, biomes, this);
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel region, ChunkAccess chunk, StructureManager structures) {
        int seed = Seeds.get(region.getSeed());
        biomeGenerator.decorate(chunk, region, structures, this);
        terrainCache.drop(seed, chunk.getPos());
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {
        // See NoiseBasedChunkGenerator
        var settings = vanillaGen.getSettings().value();
        if (settings.disableMobGeneration()) return;

        var chunkPos = region.getCenter();
        var position = chunkPos.getWorldPosition().atY(region.getMaxY());

        var holder = region.getBiome(position);
        var random = new WorldgenRandom(new LegacyRandomSource(region.getSeed()));
        random.setDecorationSeed(region.getSeed(), chunkPos.getMinBlockX(), chunkPos.getMinBlockZ());

        NaturalSpawner.spawnMobsForChunkGeneration(region, holder, chunkPos, random);
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types types, LevelHeightAccessor levelHeightAccessor, RandomState state) {
        var sample = terrainCache.getSample(Seeds.get(state), x, z);

        float scaledBase = levels.getScaledBaseLevel(sample.baseNoise);
        float scaledHeight = levels.getScaledHeight(sample.heightNoise);

        int base = levels.getHeight(scaledBase);
        int height = levels.getHeight(scaledHeight);

        int result = switch (types) {
            case WORLD_SURFACE, WORLD_SURFACE_WG, MOTION_BLOCKING, MOTION_BLOCKING_NO_LEAVES -> Math.max(base, height) + 1;
            case OCEAN_FLOOR, OCEAN_FLOOR_WG -> height + 1;
        };
        return Math.max(levelHeightAccessor.getMinY(), Math.min((levelHeightAccessor.getMaxY() + 1), result));
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor levelHeightAccessor, RandomState state) {
        var sample = terrainCache.getSample(Seeds.get(state), x, z);

        float scaledBase = levels.getScaledBaseLevel(sample.baseNoise);
        float scaledHeight = levels.getScaledHeight(sample.heightNoise);

        int base = levels.getHeight(scaledBase);
        int height = levels.getHeight(scaledHeight);
        int surface = Math.max(base, height);

        int minY = levelHeightAccessor.getMinY();
        int maxY = (levelHeightAccessor.getMaxY() + 1);
        int stoneEnd = Math.max(minY, Math.min(maxY, height + 1));
        int waterEnd = Math.max(stoneEnd, Math.min(maxY, surface + 1));
        var states = new BlockState[waterEnd - minY];
        Arrays.fill(states, 0, stoneEnd - minY, Blocks.STONE.defaultBlockState());
        Arrays.fill(states, stoneEnd - minY, states.length, Blocks.WATER.defaultBlockState());

        return new NoiseColumn(minY, states);
    }

    @Override
    public void addDebugScreenInfo(List<String> lines, RandomState state, BlockPos pos) {
        int seed = Seeds.get(state);

        var sample = biomeSource.getBiomeSampler().getSample();
        terrainCache.sample(seed, pos.getX(), pos.getZ(), sample);
        biomeSource.getBiomeSampler().sample(seed, pos.getX(), pos.getZ(), sample);

        lines.add("");
        lines.add("[TerraForged]");
        lines.add("Terrain Type: " + sample.terrainType.getName());
        lines.add("Climate Type: " + sample.climateType.name());
        lines.add("Base Noise: " + sample.baseNoise);
        lines.add("Height Noise: " + sample.heightNoise);
        lines.add("Ocean Proximity: " + (1 - sample.continentNoise));
        lines.add("River Proximity: " + (1 - sample.riverNoise));
    }

    public static boolean isTerraForged(ChunkGenerator generator) {
        return generator instanceof Generator;
    }
}
