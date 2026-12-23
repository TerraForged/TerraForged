package com.terraforged.mod.worldgen.biome;

import com.terraforged.engine.world.biome.type.BiomeType;
import com.terraforged.mod.worldgen.biome.util.BiomeMapManager;
import com.terraforged.mod.worldgen.noise.climate.ClimateSample;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallOptions;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.ChunkPlan.Habitat;
import com.terraforged.strathfall.world.Terrain;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

/**
 * Names the biome of a place from the simulated world it lies in. The simulation says what kind of country a
 * column is: its habitat, its temperature and moisture and the landform it is part of. That kind picks a family
 * of biomes, and the biome cell the column falls in picks one member of the family, so a tract of forest is one
 * forest and not a mixture. The biome's own features and mobs then decorate it.
 */
public class StrathfallBiomeSampler extends BiomeSampler {
    private final StrathfallNoise noise;
    private final float relief;
    /**
     * The biomes of every kind of country, and their holders by the table's numbers. Made at the first asking and
     * not with the sampler, which the game makes before it has given the biomes their tags.
     */
    private volatile Baked baked;

    private record Baked(StrathfallBiomeTable table, Holder<Biome>[] holders) {}

    public StrathfallBiomeSampler(StrathfallNoise noise, BiomeMapManager biomeMapManager) {
        super(noise, biomeMapManager);
        this.noise = noise;
        this.relief = (float) noise.getSettings().relief();
    }

    @Override
    public Holder<Biome> sampleBiome(int seed, int x, int z) {
        // The plan is fetched before the thread's sample is taken: fetching can wait on a simulation.
        var plan = noise.plan(seed, x, z);
        int index = noise.planIndex(seed, x, z);

        var sample = localSample.get().reset();
        fill(seed, x, z, plan, index, sample);

        return pick(plan, index, sample.biomeNoise);
    }

    private Holder<Biome> pick(ChunkPlan plan, int index, float choice) {
        var baked = this.baked;
        if (baked == null) baked = bake();

        int seaLevel = levels().seaLevel;
        var habitat = Habitat.VALUES[plan.habitat[index]];
        boolean sea = StrathfallBiomes.sea(plan, index, seaLevel);
        boolean deep = sea && (habitat == Habitat.OPEN_OCEAN || seaLevel - plan.ground[index] > StrathfallBiomes.DEEP_SEA);
        boolean water = plan.water[index] != Terrain.NO_WATER;

        int biome = baked.table.pick(
                StrathfallBiomeTable.zone(habitat, water, sea, deep),
                StrathfallBiomeTable.sub(plan.form[index], StrathfallBiomes.stony(plan.top[index])),
                plan.temperature[index], plan.moisture[index], (plan.ground[index] - seaLevel) / relief, choice);
        return baked.holders[biome];
    }

    /** Works the table out from the biomes the game holds, and says in the log where each biome of a mod went. */
    @SuppressWarnings("unchecked")
    private synchronized Baked bake() {
        if (baked != null) return baked;

        var options = noise.getOptions();
        var registry = biomeMapManager.getBiomes();
        var built = StrathfallBiomeReport.build(registry,
                (float) options.get(StrathfallOptions.MODDED_BIOMES),
                (float) options.get(StrathfallOptions.RARE_BIOMES));

        var holders = new Holder[built.biomes().size()];
        for (int i = 0; i < holders.length; i++) {
            holders[i] = registry.getOrThrow(built.biomes().get(i));
        }
        return baked = new Baked(built, holders);
    }

    /**
     * The biome of a column of a plan the caller already holds, the same as {@link #sampleBiome(int, int, int)}
     * names it, without the plan being looked for in the world's cache.
     */
    public Holder<Biome> sampleBiome(int seed, int x, int z, ChunkPlan plan, int index) {
        var sample = localSample.get().reset();
        fill(seed, x, z, plan, index, sample);

        return pick(plan, index, sample.biomeNoise);
    }

    @Override
    public ClimateSample getSample(int seed, int x, int z) {
        var plan = noise.plan(seed, x, z);
        int index = noise.planIndex(seed, x, z);

        var sample = localSample.get().reset();
        fill(seed, x, z, plan, index, sample);
        return sample;
    }

    @Override
    public void sample(int seed, int x, int z, ClimateSample sample) {
        var plan = noise.plan(seed, x, z);
        fill(seed, x, z, plan, noise.planIndex(seed, x, z), sample);
    }

    private void fill(int seed, int x, int z, ChunkPlan plan, int index, ClimateSample sample) {
        // The cells still shape which member of a family a tract is; the climate itself is the simulation's.
        climateNoise.sample(seed, x * levels.frequency, z * levels.frequency, sample);
        noise.fill(plan, index, sample);

        sample.temperature = clamp((plan.temperature[index] + 10F) / 40F);
        sample.moisture = clamp(plan.moisture[index] / 1.2F);
        sample.climateType = climate(Habitat.VALUES[plan.habitat[index]], plan.temperature[index], plan.moisture[index]);
    }

    private static BiomeType climate(Habitat habitat, float temperature, float moisture) {
        return switch (habitat) {
            case DESERT, SCRUB -> BiomeType.DESERT;
            case SAVANNA -> BiomeType.SAVANNA;
            case STEPPE -> temperature < 9F ? BiomeType.COLD_STEPPE : BiomeType.STEPPE;
            case JUNGLE, ISLAND_FOREST -> BiomeType.TROPICAL_RAINFOREST;
            case TAIGA -> BiomeType.TAIGA;
            case TUNDRA, GLACIER -> BiomeType.TUNDRA;
            case MOUNTAIN, VOLCANO, WASTES -> BiomeType.ALPINE;
            case FOREST, SWAMP -> moisture > 0.85F ? BiomeType.TEMPERATE_RAINFOREST : BiomeType.TEMPERATE_FOREST;
            default -> temperature < -2F ? BiomeType.TUNDRA
                    : temperature < 5F ? BiomeType.TAIGA
                    : temperature > 20F ? (moisture > 0.7F ? BiomeType.TROPICAL_RAINFOREST : BiomeType.SAVANNA)
                    : BiomeType.GRASSLAND;
        };
    }

    private TerrainLevels levels() {
        return noise.getTerrainLevels();
    }

    private static float clamp(float value) {
        return Math.max(0F, Math.min(1F, value));
    }
}
