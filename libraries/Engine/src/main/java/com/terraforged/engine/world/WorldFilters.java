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

package com.terraforged.engine.world;

import com.terraforged.engine.filter.BeachDetect;
import com.terraforged.engine.filter.Erosion;
import com.terraforged.engine.filter.Filterable;
import com.terraforged.engine.filter.Smoothing;
import com.terraforged.engine.filter.Steepness;
import com.terraforged.engine.settings.FilterSettings;
import com.terraforged.engine.tile.Tile;

import java.util.function.IntFunction;

public class WorldFilters {

    private final Smoothing smoothing;
    private final Steepness steepness;
    private final BeachDetect beach;
    private final FilterSettings settings;
    private final WorldErosion<Erosion> erosion;

    private final int erosionIterations;
    private final int smoothingIterations;

    public WorldFilters(GeneratorContext context) {
        // use of context is not deferred here so copy() not necessary
        IntFunction<Erosion> factory = Erosion.factory(context);
        this.settings = context.settings.filters;

        this.beach = new BeachDetect(context);
        this.smoothing = new Smoothing(context.settings, context.levels);
        this.steepness = new Steepness(1, 10F, context.levels);

        this.erosion = new WorldErosion<>(factory, (e, size) -> e.getSize() == size);
        this.erosionIterations = context.settings.filters.erosion.dropletsPerChunk;
        this.smoothingIterations = context.settings.filters.smoothing.iterations;
    }

    public FilterSettings getSettings() {
        return settings;
    }

    public void apply(Tile tile, boolean optionalFilters) {
        Filterable map = tile.filterable();

        if (optionalFilters) {
            applyOptionalFilters(map, tile.getRegionX(), tile.getRegionZ());
        }

        applyRequiredFilters(map, tile.getRegionX(), tile.getRegionZ());
    }

    public void applyRequiredFilters(Filterable map, int seedX, int seedZ) {
        steepness.apply(map, seedX, seedZ, 1);
        beach.apply(map, seedX, seedZ, 1);
    }

    public void applyOptionalFilters(Filterable map, int seedX, int seedZ) {
        Erosion erosion = this.erosion.get(map.getSize().total);
        erosion.apply(map, seedX, seedZ, erosionIterations);
        smoothing.apply(map, seedX, seedZ, smoothingIterations);
    }
}
