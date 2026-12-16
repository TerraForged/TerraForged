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

package com.terraforged.engine.world.biome.map.set;

import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.world.biome.map.defaults.DefaultBiome;
import com.terraforged.noise.util.NoiseUtil;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntComparator;
import it.unimi.dsi.fastutil.ints.IntList;

import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

public abstract class BiomeSet {

    private static final int[] EMPTY = new int[0];
    private static final IntList EMPTY_LIST = new IntArrayList();

    protected final int[][] biomes;
    protected final DefaultBiome defaultBiome;

    public BiomeSet(int[][] biomes, DefaultBiome defaultBiome) {
        this.biomes = biomes;
        this.defaultBiome = defaultBiome;
    }

    public int getSize(int index) {
        return biomes[index].length;
    }

    public int getSize(Cell cell) {
        return biomes[getIndex(cell)].length;
    }

    public int[] getSet(int index) {
        return biomes[index];
    }

    public int[] getSet(Cell cell) {
        return biomes[getIndex(cell)];
    }

    public int getBiome(Cell cell) {
        int[] set = biomes[getIndex(cell)];
        if (set.length == 0) {
            return defaultBiome.getDefaultBiome(cell);
        }

        int maxIndex = set.length - 1;
        int index = NoiseUtil.round(maxIndex * cell.biomeRegionId);

        // shouldn't happen but safety check the bounds
        if (index < 0 || index >= set.length) {
            return defaultBiome.getDefaultBiome(cell);
        }

        return set[index];
    }

    public abstract int getIndex(Cell cell);

    public abstract void forEach(BiConsumer<String, int[]> consumer);

//    public abstract JsonElement toJson(BiomeContext<?> context);

    protected static int[][] collect(Map<? extends Enum<?>, IntList> map, int size, Function<Enum<?>, Integer> indexer, IntComparator comparator) {
        int[][] biomes = new int[size][];
        for (Enum<?> type : map.keySet()) {
            int index = indexer.apply(type);
            if (index < 0 || index >= size) {
                continue;
            }
            IntList list = map.getOrDefault(type, EMPTY_LIST);
            list = minimize(list);
            list.sort(comparator);
            biomes[index] = list.toIntArray();
        }
        for (int i = 0; i < size; i++) {
            if (biomes[i] == null) {
                biomes[i] = EMPTY;
            }
        }
        return biomes;
    }

    private static IntList minimize(IntList list) {
        Int2IntMap counts = count(list);
        IntList result = new IntArrayList(list.size());
        int min = counts.values().stream().min(Integer::compareTo).orElse(1);
        for (int t : list) {
            int count = counts.get(t);
            int amount = count / min;
            for (int i = 0; i < amount; i++) {
                result.add(t);
            }
        }
        return result;
    }

    private static Int2IntMap count(IntList list) {
        Int2IntMap map = new Int2IntOpenHashMap();
        for (int t : list) {
            int count = map.getOrDefault(t, 0);
            map.put(t, ++count);
        }
        return map;
    }
}
