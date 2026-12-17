package com.terraforged.mod.worldgen.noise.strathfall;

import com.terraforged.engine.settings.Settings;
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.heightmap.ControlPoints;
import com.terraforged.mod.worldgen.noise.IContinentNoise;
import com.terraforged.mod.worldgen.noise.NoiseSample;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;

/**
 * The continent interface over simulated worlds, for the callers that ask about land and rivers by noise
 * coordinate. The simulation works in blocks, so coordinates are turned back into blocks first.
 */
public class StrathfallContinent implements IContinentNoise {
    private static final int SEED_OFFSET = 18749560;

    private final StrathfallNoise noise;
    private final TerrainLevels levels;
    private final GeneratorContext context;
    private final ControlPoints controlPoints;

    public StrathfallContinent(StrathfallNoise noise, TerrainLevels levels) {
        this.noise = noise;
        this.levels = levels;

        var settings = new Settings();
        settings.world.seed = SEED_OFFSET;
        settings.world.properties.seaLevel = levels.seaLevel;
        settings.world.properties.worldHeight = levels.maxY;
        settings.climate.biomeShape.biomeSize = 220;
        settings.world.controlPoints.deepOcean = 0.05f;
        settings.world.controlPoints.shallowOcean = 0.3f;
        settings.world.controlPoints.beach = 0.45f;
        settings.world.controlPoints.coast = 0.75f;
        settings.world.controlPoints.inland = 0.80f;

        this.context = new GeneratorContext(settings);
        this.controlPoints = new ControlPoints(settings.world.controlPoints);
    }

    @Override
    public GeneratorContext getContext() {
        return context;
    }

    @Override
    public ControlPoints getControlPoints() {
        return controlPoints;
    }

    @Override
    public void sampleContinent(int seed, float x, float z, NoiseSample sample) {
        sampleContinentExact(seed, x, z, sample);
    }

    @Override
    public void sampleRiver(int seed, float x, float z, NoiseSample sample) {
        sampleContinentExact(seed, x, z, sample);
    }

    @Override
    public void sampleContinentExact(int seed, double x, double z, NoiseSample sample) {
        int blockX = (int) Math.floor(x / levels.noiseLevels.frequency);
        int blockZ = (int) Math.floor(z / levels.noiseLevels.frequency);
        noise.sample(seed, blockX, blockZ, sample);
    }

    @Override
    public void sampleRiverExact(int seed, double x, double z, NoiseSample sample) {
        sampleContinentExact(seed, x, z, sample);
    }
}
