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

package com.terraforged.engine.world.terrain.populator;

import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.cell.Populator;
import com.terraforged.engine.settings.TerrainSettings;
import com.terraforged.engine.world.terrain.Terrain;
import com.terraforged.noise.Module;
import com.terraforged.noise.Source;

public class TerrainPopulator implements Populator {

    protected final float weight;
    protected final Terrain type;
    protected final Module base;
    protected final Module variance;

    public TerrainPopulator(Terrain type, Module base, Module variance, float weight) {
        this.type = type;
        this.base = base;
        this.weight = weight;
        this.variance = variance;
    }

    public float getWeight() {
        return weight;
    }

    public Module getVariance() {
        return variance;
    }

    public Terrain getType() {
        return type;
    }

    @Override
    public void apply(Cell cell, float x, float z) {
        float base = this.base.getValue(0, x, z);
        float variance = this.variance.getValue(0, x, z);

        cell.value = base + variance;

        if (cell.value < 0) {
            cell.value = 0;
        } else if (cell.value > 1) {
            cell.value = 1;
        }

        cell.terrain = type;
    }

    public TerrainConfig asConfig() {
        return new TerrainConfig(type, variance, weight);
    }

    public static Module clamp(Module module) {
        if (module.minValue() < 0 || module.maxValue() > 1) {
            return module.clamp(0, 1);
        }
        return module;
    }

    public static TerrainPopulator of(Terrain type, Module variance) {
        return new TerrainPopulator(type, Source.ZERO, variance, 1F);
    }

    public static TerrainPopulator of(Terrain type, Module base, Module variance, TerrainSettings.Terrain settings) {
        if (settings.verticalScale == 1 && settings.baseScale == 1) {
            return new TerrainPopulator(type, base, variance, settings.weight);
        }
        // vertical scaling only
        return new ScaledPopulator(type, base, variance, settings.baseScale, settings.verticalScale, settings.weight);
    }
}
