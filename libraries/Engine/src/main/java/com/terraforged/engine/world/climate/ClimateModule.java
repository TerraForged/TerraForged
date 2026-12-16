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

package com.terraforged.engine.world.climate;

import com.terraforged.engine.NumConstants;
import com.terraforged.engine.Seed;
import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.settings.Settings;
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.biome.type.BiomeType;
import com.terraforged.engine.world.continent.Continent;
import com.terraforged.engine.world.heightmap.ControlPoints;
import com.terraforged.engine.world.terrain.TerrainType;
import com.terraforged.noise.Module;
import com.terraforged.noise.Source;
import com.terraforged.noise.func.DistanceFunc;
import com.terraforged.noise.func.EdgeFunc;
import com.terraforged.noise.util.NoiseUtil;
import com.terraforged.noise.util.Vec2f;

public class ClimateModule {

    private static final float MOISTURE_SIZE = 2.5F;

    private final int seed;

    private final float edgeClamp;
    private final float edgeScale;
    private final float biomeFreq;
    private final float warpStrength;

    private final Module warpX;
    private final Module warpZ;
    private final Module moisture;
    private final Module temperature;
    private final Module macroBiomeNoise;
    private final Continent continent;
    private final ControlPoints controlPoints;

    public ClimateModule(Continent continent, GeneratorContext context) {
        Seed seed = context.seed;
        Settings settings = context.settings;

        int biomeSize = settings.climate.biomeShape.biomeSize;
        float tempScaler = settings.climate.temperature.scale;
        float moistScaler = settings.climate.moisture.scale * MOISTURE_SIZE;

        float biomeFreq = 1F / biomeSize;
        float moistureSize = moistScaler * biomeSize;
        float temperatureSize = tempScaler * biomeSize;
        int moistScale = NoiseUtil.round(moistureSize * biomeFreq);
        int tempScale = NoiseUtil.round(temperatureSize * biomeFreq);
        int warpScale = settings.climate.biomeShape.biomeWarpScale;

        this.continent = continent;
        this.seed = seed.next();
        this.edgeClamp = 1F;
        this.edgeScale = 1 / edgeClamp;
        this.biomeFreq = 1F / biomeSize;
        this.controlPoints = new ControlPoints(context.settings.world.controlPoints);
        this.warpStrength = settings.climate.biomeShape.biomeWarpStrength;
        this.warpX = Source.simplex(seed.next(), warpScale, 2).bias(-0.5);
        this.warpZ = Source.simplex(seed.next(), warpScale, 2).bias(-0.5);

        Seed moistureSeed = seed.offset(settings.climate.moisture.seedOffset);
        Module moisture = new Moisture(moistureSeed.next(), moistScale, settings.climate.moisture.falloff);
        this.moisture = settings.climate.moisture.apply(moisture)
                .warp(moistureSeed.next(), Math.max(1, moistScale / 2), 1, moistScale / 4D)
                .warp(moistureSeed.next(),  Math.max(1, moistScale / 6), 2, moistScale / 12D);

        Seed tempSeed = seed.offset(settings.climate.temperature.seedOffset);
        Module temperature = new Temperature(1F / tempScale, settings.climate.temperature.falloff);
        this.temperature = settings.climate.temperature.apply(temperature)
                .warp(tempSeed.next(), tempScale * 4, 2, tempScale * 4)
                .warp(tempSeed.next(), tempScale, 1, tempScale);

        this.macroBiomeNoise = Source.cell(seed.next(), context.settings.climate.biomeShape.macroNoiseSize);
    }

    public void apply(Cell cell, float x, float y) {
        apply(cell, x, y, true);
    }

    public void apply(Cell cell, float x, float y, boolean mask) {
        float ox = warpX.getValue(0, x, y) * warpStrength;
        float oz = warpZ.getValue(0, x, y) * warpStrength;

        x += ox;
        y += oz;

        x *= biomeFreq;
        y *= biomeFreq;

        int xr = NoiseUtil.floor(x);
        int yr = NoiseUtil.floor(y);

        int cellX = xr;
        int cellY = yr;
        float centerX = x;
        float centerY = y;

        float edgeDistance = NumConstants.LARGE;
        float edgeDistance2 = NumConstants.LARGE;
        DistanceFunc dist = DistanceFunc.EUCLIDEAN;

        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                int cx = xr + dx;
                int cy = yr + dy;
                Vec2f vec = NoiseUtil.cell(seed, cx, cy);

                float cxf = cx + vec.x;
                float cyf = cy + vec.y;
                float distance = dist.apply(cxf - x, cyf - y);

                if (distance < edgeDistance) {
                    edgeDistance2 = edgeDistance;
                    edgeDistance = distance;
                    centerX = cxf;
                    centerY = cyf;
                    cellX = cx;
                    cellY = cy;
                } else if (distance < edgeDistance2) {
                    edgeDistance2 = distance;
                }
            }
        }

        cell.biomeRegionId = cellValue(seed, cellX, cellY);
        cell.moisture = moisture.getValue(0, centerX, centerY);
        cell.temperature = temperature.getValue(0, centerX, centerY);
        cell.macroBiomeId = macroBiomeNoise.getValue(0, centerX, centerY);

        int posX = NoiseUtil.floor(centerX / biomeFreq);
        int posZ = NoiseUtil.floor(centerY / biomeFreq);
        float continentEdge = continent.getLandValue(posX, posZ);

        if (mask) {
            cell.biomeRegionEdge = edgeValue(edgeDistance, edgeDistance2);
            modifyTerrain(cell, continentEdge);
        }

        modifyMoisture(cell, continentEdge);

        cell.biome = BiomeType.get(cell.temperature, cell.moisture);
    }

    private void modifyMoisture(Cell cell, float continentEdge) {
        float limit = 0.75F;
        float range = 1 - limit;

        if (continentEdge < limit) {
            float alpha = (limit - continentEdge) / range;
            float multiplier = 1F + (alpha * range);
            cell.moisture = NoiseUtil.clamp(cell.moisture * multiplier, 0, 1F);
        } else {
            float alpha = (continentEdge - limit) / range;
            float multiplier = 1F - (alpha * range);
            cell.moisture *= multiplier;
        }
    }

    private void modifyTerrain(Cell cell, float continentEdge) {
        if (cell.terrain.isOverground() && !cell.terrain.overridesCoast() && continentEdge <= controlPoints.coastMarker) {
            cell.terrain = TerrainType.COAST;
        }
    }

    private float cellValue(int seed, int cellX, int cellY) {
        float value = NoiseUtil.valCoord2D(seed, cellX, cellY);
        return NoiseUtil.map(value, -1, 1, 2);
    }

    private float edgeValue(float distance, float distance2) {
        EdgeFunc edge = EdgeFunc.DISTANCE_2_DIV;
        float value = edge.apply(distance, distance2);
        value = 1 - NoiseUtil.map(value, edge.min(), edge.max(), edge.range());
        return value;
    }
}
