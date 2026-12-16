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

package com.terraforged.engine.world.biome.map.defaults;

public class DefaultBiomes {

    public final DefaultBiome beach;
    public final DefaultBiome coast;
    public final DefaultBiome river;
    public final DefaultBiome lake;
    public final DefaultBiome wetland;
    public final DefaultBiome ocean;
    public final DefaultBiome deepOcean;
    public final DefaultBiome mountain;
    public final DefaultBiome volcanoes;
    public final DefaultBiome land;

    public DefaultBiomes(DefaultBiome beach,
                         DefaultBiome coast,
                         DefaultBiome river,
                         DefaultBiome lake,
                         DefaultBiome wetland,
                         DefaultBiome ocean,
                         DefaultBiome deepOcean,
                         DefaultBiome mountain,
                         DefaultBiome volcanos,
                         DefaultBiome land) {
        this.beach = beach;
        this.coast = coast;
        this.river = river;
        this.lake = lake;
        this.wetland = wetland;
        this.ocean = ocean;
        this.deepOcean = deepOcean;
        this.mountain = mountain;
        this.volcanoes = volcanos;
        this.land = land;
    }
}
