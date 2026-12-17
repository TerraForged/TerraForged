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

package com.terraforged.mod.worldgen.noise;

import com.terraforged.engine.world.terrain.Terrain;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;

import java.util.function.Consumer;

public interface INoiseGenerator {
    NoiseLevels getLevels();

    TerrainLevels getTerrainLevels();

    IContinentNoise getContinent();

    NoiseSample getNoiseSample(int seed, int x, int z);

    void sample(int seed, int x, int z, NoiseSample sample);

    float getHeightNoise(int seed, int x, int z);

    long find(int seed, int x, int z, int minRadius, int maxRadius, Terrain terrain);

    void generate(int seed, int chunkX, int chunkZ, Consumer<NoiseData> consumer);

    default float getNoiseCoord(int coord) {
        return coord * getLevels().frequency;
    }

    /** Noise coordinate without the float rounding that grows with distance from the origin. */
    default double getNoiseCoordExact(int coord) {
        return (double) coord * getLevels().frequency;
    }
}
