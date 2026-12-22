package com.terraforged.mod.compat.voxy;

import com.terraforged.mod.worldgen.GeneratorPreset;
import com.terraforged.mod.worldgen.Seeds;
import com.terraforged.mod.worldgen.biome.SimulatedClimate;
import com.terraforged.mod.worldgen.biome.Source;
import com.terraforged.mod.worldgen.biome.StrathfallBiomeSampler;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import net.minecraft.server.level.ServerLevel;

/**
 * What the far ground of one level is made from, for whichever mod shows it: the level's simulation, its biomes
 * and what grows in them, and its heights. It may be used by many threads at once.
 */
public final class FarGround {
    /** Blocks along the side of a plan, the square of columns that is made at once. */
    public static final int PLAN = 32;
    private static final boolean[] NONE_SKIPPED = new boolean[4];

    final StrathfallNoise noise;
    final StrathfallBiomeSampler sampler;
    final FarFlora.Source flora;
    final int seed;
    public final int minY;
    public final int maxY;
    public final int seaLevel;
    /** The level above which the game cools the air: see {@link SimulatedClimate}. */
    private final int coolingLevel;
    private final ThreadLocal<FarSections> builders = ThreadLocal.withInitial(FarSections::new);

    private FarGround(ServerLevel level, StrathfallNoise noise, StrathfallBiomeSampler sampler) {
        var generator = GeneratorPreset.getGenerator(level);
        this.noise = noise;
        this.sampler = sampler;
        this.flora = new FarFlora.Source(level, generator);
        this.seed = Seeds.get(level.getSeed());
        this.minY = generator.getLevels().minY;
        this.maxY = generator.getLevels().maxY;
        this.seaLevel = level.getSeaLevel();
        this.coolingLevel = SimulatedClimate.coolingLevel(level, seaLevel);
    }

    /** The far ground of a level, or null where the level is not made by the simulation. */
    public static FarGround of(ServerLevel level) {
        var generator = GeneratorPreset.getGenerator(level);
        if (generator == null || !(generator.getNoiseGenerator() instanceof StrathfallNoise noise)) return null;
        if (!(generator.getBiomeSource() instanceof Source source)) return null;
        if (!(source.getBiomeSampler() instanceof StrathfallBiomeSampler sampler)) return null;

        return new FarGround(level, noise, sampler);
    }

    /** Whether a plan lies inside the world, where a world has an edge; beyond it there is only sea. */
    public boolean inside(int planX, int planZ) {
        int blockX = planX * PLAN;
        int blockZ = planZ * PLAN;
        return noise.local(blockX) == blockX && noise.local(blockZ) == blockZ;
    }

    /** Builds all four chunks of a plan inside the world and hands them to the sink. Returns how many sections went. */
    public int build(FarSections.Sink sink, int planX, int planZ) throws Throwable {
        return build(sink, planX, planZ, NONE_SKIPPED);
    }

    /** As {@link #build(FarSections.Sink, int, int)}, but for the chunks {@code skip} marks, in the order of {@link FarSections#chunk}. */
    int build(FarSections.Sink sink, int planX, int planZ, boolean[] skip) throws Throwable {
        var world = noise.region(seed, planX * PLAN, planZ * PLAN).world();
        return builders.get().build(sink, world, sampler, flora, noise, seed, planX, planZ, skip, minY, maxY, coolingLevel);
    }
}
