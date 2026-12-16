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

import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.world.biome.map.set.BiomeSet;
import com.terraforged.engine.world.biome.map.set.BiomeTypeSet;
import com.terraforged.engine.world.biome.type.BiomeType;
import com.terraforged.engine.world.heightmap.Levels;
import it.unimi.dsi.fastutil.ints.IntList;

import java.util.function.BiConsumer;

public interface BiomeMap<T> {

    int NULL_BIOME = Integer.MIN_VALUE;

    BiomeContext<T> getContext();

    int getBeach(Cell cell);

    int getCoast(Cell cell);

    int getRiver(Cell cell);

    int getLake(Cell cell);

    int getWetland(Cell cell);

    int getShallowOcean(Cell cell);

    int getDeepOcean(Cell cell);

    int getLand(Cell cell);

    int getMountain(Cell cell);

    int getVolcano(Cell cell);

    int provideBiome(Cell cell, Levels levels);

    BiomeTypeSet getLandSet();

    IntList getAllBiomes(BiomeType type);

    void forEach(BiConsumer<String, BiomeSet> consumer);

    static boolean isValid(int id) {
        return id != NULL_BIOME;
    }

    interface Builder<T> {

        Builder<T> addOcean(T biome, int count);

        Builder<T> addBeach(T biome, int count);

        Builder<T> addCoast(T biome, int count);

        Builder<T> addRiver(T biome, int count);

        Builder<T> addWetland(T biome, int count);

        Builder<T> addLake(T biome, int count);

        Builder<T> addMountain(T biome, int count);

        Builder<T> addVolcano(T biome, int count);

        Builder<T> addLand(BiomeType type, T biome, int count);

        BiomeMap<T> build();
    }
}
