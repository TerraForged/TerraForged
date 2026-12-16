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

package com.terraforged.engine.world.biome.modifier;

import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.biome.map.BiomeMap;

public class CoastModifier implements BiomeModifier {

    private final float seaLevel;
    private final BiomeMap<?> biomeMap;

    public CoastModifier(GeneratorContext context, BiomeMap<?> biomeMap) {
        this.seaLevel = context.levels.water;
        this.biomeMap = biomeMap;
    }

    @Override
    public int priority() {
        return 10;
    }

    @Override
    public boolean test(int biome, Cell cell) {
        return cell.terrain.isCoast() || (cell.terrain.isShallowOcean() && cell.value > seaLevel);
    }

    @Override
    public int modify(int in, Cell cell, int x, int z) {
        int coast = biomeMap.getCoast(cell);
        if (BiomeMap.isValid(coast)) {
            return coast;
        }
        return in;
    }
}
