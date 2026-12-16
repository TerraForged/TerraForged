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

package com.terraforged.engine.world.terrain.provider;

import com.terraforged.engine.Seed;
import com.terraforged.engine.cell.Populator;
import com.terraforged.engine.settings.TerrainSettings;
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.heightmap.Levels;
import com.terraforged.engine.world.heightmap.RegionConfig;
import com.terraforged.engine.world.terrain.LandForms;
import com.terraforged.engine.world.terrain.Terrain;
import com.terraforged.engine.world.terrain.TerrainType;
import com.terraforged.engine.world.terrain.populator.TerrainPopulator;
import com.terraforged.engine.world.terrain.special.VolcanoPopulator;
import com.terraforged.noise.Module;
import com.terraforged.noise.Source;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BiFunction;
import java.util.function.Consumer;

public class StandardTerrainProvider implements TerrainProvider {

    private final List<TerrainPopulator> mixable = new ArrayList<>();
    private final List<TerrainPopulator> unmixable = new ArrayList<>();
    private final Map<Terrain, List<Populator>> populators = new HashMap<>();

    private final Seed seed;
    private final Levels levels;
    private final LandForms landForms;
    private final RegionConfig config;
    private final TerrainSettings settings;
    private final Populator defaultPopulator;

    public StandardTerrainProvider(GeneratorContext context, RegionConfig config, Populator defaultPopulator) {
        this.seed = context.seed.offset(context.settings.terrain.general.terrainSeedOffset);
        this.config = config;
        this.levels = context.levels;
        this.settings = context.settings.terrain;
        this.landForms = new LandForms(context.settings.terrain, context.levels, createGroundNoise(context));
        this.defaultPopulator = defaultPopulator;
        init(context);
    }

    protected Module createGroundNoise(GeneratorContext context) {
        return Source.constant(context.levels.ground);
    }

    protected void init(GeneratorContext context) {
        registerMixable(TerrainType.FLATS, landForms.getLandBase(), landForms.steppe(seed), settings.steppe);
        registerMixable(TerrainType.FLATS, landForms.getLandBase(), landForms.plains(seed), settings.plains);
        registerMixable(TerrainType.HILLS, landForms.getLandBase(), landForms.dales(seed), settings.dales);
        registerMixable(TerrainType.HILLS, landForms.getLandBase(), landForms.hills1(seed), settings.hills);
        registerMixable(TerrainType.HILLS, landForms.getLandBase(), landForms.hills2(seed), settings.hills);
        registerMixable(TerrainType.HILLS, landForms.getLandBase(), landForms.torridonian(seed), settings.torridonian);
        registerMixable(TerrainType.PLATEAU, landForms.getLandBase(), landForms.plateau(seed), settings.plateau);
        registerMixable(TerrainType.BADLANDS, landForms.getLandBase(), landForms.badlands(seed), settings.badlands);

        registerUnMixable(TerrainType.BADLANDS, landForms.getLandBase(), landForms.badlands(seed), settings.badlands);
        registerUnMixable(TerrainType.MOUNTAINS, landForms.getLandBase(), landForms.mountains(seed), settings.mountains);
        registerUnMixable(TerrainType.MOUNTAINS, landForms.getLandBase(), landForms.mountains2(seed), settings.mountains);
        registerUnMixable(TerrainType.MOUNTAINS, landForms.getLandBase(), landForms.mountains3(seed), settings.mountains);
        registerUnMixable(new VolcanoPopulator(seed, config, levels, settings.volcano.weight));
    }

    @Override
    public void forEach(Consumer<TerrainPopulator> consumer) {
        mixable.forEach(consumer);
        unmixable.forEach(consumer);
    }

    @Override
    public Terrain getTerrain(String name) {
        for (Terrain terrain : populators.keySet()) {
            if (terrain.getName().equalsIgnoreCase(name)) {
                return terrain;
            }
        }
        return null;
    }

    @Override
    public void registerMixable(TerrainPopulator populator) {
        populators.computeIfAbsent(populator.getType(), t -> new ArrayList<>()).add(populator);
        mixable.add(populator);
    }

    @Override
    public void registerUnMixable(TerrainPopulator populator) {
        populators.computeIfAbsent(populator.getType(), t -> new ArrayList<>()).add(populator);
        unmixable.add(populator);
    }

    @Override
    public int getVariantCount(Terrain terrain) {
        List<Populator> list = populators.get(terrain);
        if (list == null) {
            return 0;
        }
        return list.size();
    }

    @Override
    public Populator getPopulator(Terrain terrain, int variant) {
        if (variant < 0) {
            return defaultPopulator;
        }

        List<Populator> list = populators.get(terrain);
        if (list == null) {
            return defaultPopulator;
        }

        if (variant >= list.size()) {
            variant = list.size() - 1;
        }

        return list.get(variant);
    }

    @Override
    public LandForms getLandforms() {
        return landForms;
    }

    @Override
    public List<Populator> getPopulators() {
        List<TerrainPopulator> mixed = combine(getMixable(mixable), this::combine);
        List<Populator> result = new ArrayList<>(mixed.size() + unmixable.size());
        result.addAll(mixed);
        result.addAll(unmixable);
        Collections.shuffle(result, new Random(seed.next()));
        return result;
    }

    public List<TerrainPopulator> getTerrainPopulators() {
        List<TerrainPopulator> populators = new ArrayList<>();
        populators.addAll(mixable);
        populators.addAll(unmixable);
        return populators;
    }

    private TerrainPopulator combine(TerrainPopulator tp1, TerrainPopulator tp2) {
        return combine(tp1, tp2, seed, config.scale / 2);
    }

    private TerrainPopulator combine(TerrainPopulator tp1, TerrainPopulator tp2, Seed seed, int scale) {
        Terrain type = TerrainType.registerComposite(tp1.getType(), tp2.getType());

        Module combined = Source.perlin(seed.next(), scale, 1)
                .warp(seed.next(), scale / 2, 2, scale / 2D)
                .blend(tp1.getVariance(), tp2.getVariance(), 0.5, 0.25)
                .clamp(0, 1);

        float weight = (tp1.getWeight() + tp2.getWeight()) / 2F;

        return new TerrainPopulator(type, landForms.getLandBase(), combined, weight);
    }

    private static <T> List<T> combine(List<T> input, BiFunction<T, T, T> operator) {
        int length = input.size();
        for (int i = 1; i < input.size(); i++) {
            length += (input.size() - i);
        }

        List<T> result = new ArrayList<>(length);
        for (int i = 0; i < length; i++) {
            result.add(null);
        }

        for (int i = 0, k = input.size(); i < input.size(); i++) {
            T t1 = input.get(i);
            result.set(i, t1);
            for (int j = i + 1; j < input.size(); j++, k++) {
                T t2 = input.get(j);
                T t3 = operator.apply(t1, t2);
                result.set(k, t3);
            }
        }

        return result;
    }

    private static List<TerrainPopulator> getMixable(List<TerrainPopulator> input) {
        List<TerrainPopulator> output = new ArrayList<>(input.size());
        for (TerrainPopulator populator : input) {
            if (populator.getWeight() > 0) {
                output.add(populator);
            }
        }
        return output;
    }
}
