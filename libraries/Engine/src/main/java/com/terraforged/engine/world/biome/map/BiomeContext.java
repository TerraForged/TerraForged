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

package com.terraforged.engine.world.biome.map;

import com.terraforged.engine.world.biome.TempCategory;
import com.terraforged.engine.world.biome.map.defaults.DefaultBiomes;
import com.terraforged.engine.world.biome.map.defaults.FallbackBiomes;
import it.unimi.dsi.fastutil.ints.IntComparator;
import it.unimi.dsi.fastutil.ints.IntSet;

public interface BiomeContext<T> extends IntComparator {

    int getId(T biome);

    T getValue(int id);

    String getName(int id);

    IntSet getRiverOverrides();

    Defaults<T> getDefaults();

    Properties<T> getProperties();

    @Override
    default int compare(int a, int b) {
        return getName(a).compareTo(getName(b));
    }

    interface Defaults<T> {

        DefaultBiomes getDefaults();

        FallbackBiomes<T> getFallbacks();
    }

    interface Properties<T> {

        BiomeContext<T> getContext();

        float getDepth(T biome);

        float getMoisture(T biome);

        float getTemperature(T biome);

        TempCategory getTempCategory(T biome);

        TempCategory getMountainCategory(T biome);

        default float getDepth(int id) {
            return getDepth(getContext().getValue(id));
        }

        default float getMoisture(int id) {
            return getMoisture(getContext().getValue(id));
        }

        default float getTemperature(int id) {
            return getTemperature(getContext().getValue(id));
        }

        default TempCategory getTempCategory(int id) {
            return getTempCategory(getContext().getValue(id));
        }

        default TempCategory getMountainCategory(int id) {
            return getMountainCategory(getContext().getValue(id));
        }
    }
}
