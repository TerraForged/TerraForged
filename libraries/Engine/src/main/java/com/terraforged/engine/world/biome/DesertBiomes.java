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

package com.terraforged.engine.world.biome;

import com.terraforged.engine.util.ListUtils;
import com.terraforged.engine.world.biome.map.BiomeContext;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;

public class DesertBiomes {

    private final IntSet reds;
    private final IntSet whites;
    private final IntSet deserts;
    private final IntList redSand;
    private final IntList whiteSand;

    private final int maxRedIndex;
    private final int maxWhiteIndex;

    private final int defaultRed;
    private final int defaultWhite;

    public DesertBiomes(IntList deserts, IntList redSand, IntList whiteSand, int defaultRed, int defaultWhite, BiomeContext<?> context) {
        this.deserts = new IntOpenHashSet(deserts);
        this.whites = new IntOpenHashSet(whiteSand);
        this.reds = new IntOpenHashSet(redSand);
        this.redSand = redSand;
        this.whiteSand = whiteSand;
        this.whiteSand.sort(context);
        this.redSand.sort(context);
        this.maxRedIndex = redSand.size() - 1;
        this.maxWhiteIndex = whiteSand.size() - 1;
        this.defaultRed = defaultRed;
        this.defaultWhite = defaultWhite;
    }

    public boolean isDesert(int biome) {
        return deserts.contains(biome);
    }

    public boolean isRedDesert(int biome) {
        return reds.contains(biome);
    }

    public boolean isWhiteDesert(int biome) {
        return whites.contains(biome);
    }

    public int getRedDesert(float shape) {
        return ListUtils.get(redSand, maxRedIndex, shape, defaultRed);
    }

    public int getWhiteDesert(float shape) {
        return ListUtils.get(whiteSand, maxWhiteIndex, shape, defaultWhite);
    }
}
