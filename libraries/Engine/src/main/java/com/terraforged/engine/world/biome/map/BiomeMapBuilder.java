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
import com.terraforged.engine.world.biome.type.BiomeType;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

public class BiomeMapBuilder<T> implements BiomeMap.Builder<T> {

    protected final Map<TempCategory, IntList> rivers = new HashMap<>();
    protected final Map<TempCategory, IntList> lakes = new HashMap<>();
    protected final Map<TempCategory, IntList> coasts = new HashMap<>();
    protected final Map<TempCategory, IntList> beaches = new HashMap<>();
    protected final Map<TempCategory, IntList> oceans = new HashMap<>();
    protected final Map<TempCategory, IntList> deepOceans = new HashMap<>();
    protected final Map<TempCategory, IntList> mountains = new HashMap<>();
    protected final Map<TempCategory, IntList> volcanoes = new HashMap<>();
    protected final Map<TempCategory, IntList> wetlands = new HashMap<>();
    protected final Map<BiomeType, IntList> map = new EnumMap<>(BiomeType.class);

    protected final BiomeContext<T> context;
    protected final DefaultBiomes defaults;
    protected final FallbackBiomes<T> fallbacks;
    private final Function<BiomeMapBuilder<T>, BiomeMap<T>> constructor;

    BiomeMapBuilder(BiomeContext<T> context, Function<BiomeMapBuilder<T>, BiomeMap<T>> constructor) {
        this.context = context;
        this.constructor = constructor;
        this.defaults = context.getDefaults().getDefaults();
        this.fallbacks = context.getDefaults().getFallbacks();
    }

    @Override
    public BiomeMap.Builder<T> addOcean(T biome, int count) {
        TempCategory category = context.getProperties().getTempCategory(biome);
        if (context.getProperties().getDepth(biome) < -1) {
            add(deepOceans.computeIfAbsent(category, c -> new IntArrayList()), biome, count);
        } else {
            add(oceans.computeIfAbsent(category, c -> new IntArrayList()), biome, count);
        }
        return this;
    }

    @Override
    public BiomeMap.Builder<T> addBeach(T biome, int count) {
        TempCategory category = context.getProperties().getTempCategory(biome);
        add(beaches.computeIfAbsent(category, c -> new IntArrayList()), biome, count);
        return this;
    }

    @Override
    public BiomeMap.Builder<T> addCoast(T biome, int count) {
        TempCategory category = context.getProperties().getTempCategory(biome);
        add(coasts.computeIfAbsent(category, c -> new IntArrayList()), biome, count);
        return this;
    }

    @Override
    public BiomeMap.Builder<T> addRiver(T biome, int count) {
        TempCategory category = context.getProperties().getTempCategory(biome);
        add(rivers.computeIfAbsent(category, c -> new IntArrayList()), biome, count);
        return this;
    }

    @Override
    public BiomeMap.Builder<T> addLake(T biome, int count) {
        TempCategory category = context.getProperties().getTempCategory(biome);
        add(lakes.computeIfAbsent(category, c -> new IntArrayList()), biome, count);
        return this;
    }

    @Override
    public BiomeMap.Builder<T> addWetland(T biome, int count) {
        TempCategory category = context.getProperties().getTempCategory(biome);
        add(wetlands.computeIfAbsent(category, c -> new IntArrayList()), biome, count);
        return this;
    }

    @Override
    public BiomeMap.Builder<T> addMountain(T biome, int count) {
        TempCategory category = context.getProperties().getMountainCategory(biome);
        add(mountains.computeIfAbsent(category, c -> new IntArrayList()), biome, count);
        return this;
    }

    @Override
    public BiomeMap.Builder<T> addVolcano(T biome, int count) {
        TempCategory category = context.getProperties().getTempCategory(biome);
        add(volcanoes.computeIfAbsent(category, c -> new IntArrayList()), biome, count);
        return this;
    }

    @Override
    public BiomeMap.Builder<T> addLand(BiomeType type, T biome, int count) {
        add(map.computeIfAbsent(type, t -> new IntArrayList()), biome, count);
        return this;
    }

    @Override
    public BiomeMap<T> build() {
        makeSafe();
        return constructor.apply(this);
    }

    private void makeSafe() {
        addIfEmpty(rivers, fallbacks.river, TempCategory.class);
        addIfEmpty(lakes, fallbacks.lake, TempCategory.class);
        addIfEmpty(beaches, fallbacks.beach, TempCategory.class);
        addIfEmpty(oceans, fallbacks.ocean, TempCategory.class);
        addIfEmpty(deepOceans, fallbacks.deepOcean, TempCategory.class);
        addIfEmpty(wetlands, fallbacks.wetland, TempCategory.class);
        addIfEmpty(map, fallbacks.land, BiomeType.class);
    }

    private void add(IntList list, T biome, int count) {
        if (biome != null) {
            int id = context.getId(biome);
            for (int i = 0; i < count; i++) {
                list.add(id);
            }
        }
    }

    private <E extends Enum<E>> void addIfEmpty(Map<E, IntList> map, T biome, Class<E> enumType) {
        for (E e : enumType.getEnumConstants()) {
            addIfEmpty(map.computeIfAbsent(e, t -> new IntArrayList()), biome);
        }
    }

    private void addIfEmpty(IntList list, T biome) {
        if (list.isEmpty()) {
            list.add(context.getId(biome));
        }
    }

    public static <T> BiomeMap.Builder<T> create(BiomeContext<T> context) {
        return new BiomeMapBuilder<>(context, SimpleBiomeMap::new);
    }
}
