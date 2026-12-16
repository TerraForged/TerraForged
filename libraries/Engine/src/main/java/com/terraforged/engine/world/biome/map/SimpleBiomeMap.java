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
import com.terraforged.engine.world.biome.map.set.RiverSet;
import com.terraforged.engine.world.biome.map.set.TemperatureSet;
import com.terraforged.engine.world.biome.map.set.WetlandSet;
import com.terraforged.engine.world.biome.type.BiomeType;
import com.terraforged.engine.world.heightmap.Levels;
import com.terraforged.engine.world.terrain.TerrainCategory;
import com.terraforged.noise.util.NoiseUtil;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntLists;

import java.util.function.BiConsumer;

public class SimpleBiomeMap<T> implements BiomeMap<T> {

    private final BiomeContext<T> context;
    private final BiomeSet deepOcean;
    private final BiomeSet shallowOcean;
    private final BiomeSet beach;
    private final BiomeSet coast;
    private final BiomeSet river;
    private final BiomeSet lake;
    private final BiomeSet wetland;
    private final BiomeTypeSet land;
    private final BiomeSet mountains;
    private final BiomeSet volcanoes;
    private final BiomeSet[] terrainBiomes;

    public SimpleBiomeMap(BiomeMapBuilder<T> builder) {
        context = builder.context;
        deepOcean = new TemperatureSet(builder.deepOceans, builder.defaults.deepOcean, builder.context);
        shallowOcean = new TemperatureSet(builder.oceans, builder.defaults.ocean, builder.context);
        beach = new TemperatureSet(builder.beaches, builder.defaults.beach, builder.context);
        coast = new TemperatureSet(builder.coasts, builder.defaults.coast, builder.context);
        river = new RiverSet(builder.rivers, this, builder.defaults.river, builder.context);
        lake = new TemperatureSet(builder.lakes, builder.defaults.lake, builder.context);
        wetland = new WetlandSet(builder.wetlands, this, builder.defaults.wetland, builder.context);
        mountains = new TemperatureSet(builder.mountains, builder.defaults.mountain, builder.context);
        volcanoes = new TemperatureSet(builder.volcanoes, builder.defaults.volcanoes, builder.context);
        land = new BiomeTypeSet(builder.map, builder.defaults.land, builder.context);
        terrainBiomes = new BiomeSet[TerrainCategory.values().length];
        terrainBiomes[TerrainCategory.SHALLOW_OCEAN.ordinal()] = shallowOcean;
        terrainBiomes[TerrainCategory.DEEP_OCEAN.ordinal()] = deepOcean;
        terrainBiomes[TerrainCategory.WETLAND.ordinal()] = wetland;
        terrainBiomes[TerrainCategory.RIVER.ordinal()] = river;
        terrainBiomes[TerrainCategory.LAKE.ordinal()] = lake;
        for (TerrainCategory type : TerrainCategory.values()) {
            if (terrainBiomes[type.ordinal()] == null) {
                terrainBiomes[type.ordinal()] = land;
            }
        }
    }

    @Override
    public BiomeContext<T> getContext() {
        return context;
    }

    @Override
    public int provideBiome(Cell cell, Levels levels) {
        TerrainCategory type = cell.terrain.getCategory();
        if (type.isSubmerged() && cell.value > levels.water) {
            return land.getBiome(cell);
        }
        return terrainBiomes[type.ordinal()].getBiome(cell);
    }

    @Override
    public int getDeepOcean(Cell cell) {
        return deepOcean.getBiome(cell);
    }

    @Override
    public int getShallowOcean(Cell cell) {
        return shallowOcean.getBiome(cell);
    }

    @Override
    public int getBeach(Cell cell) {
        return beach.getBiome(cell);
    }

    @Override
    public int getCoast(Cell cell) {
        // treat land & coast biome-sets as one combined set
        int[] inland = land.getSet(cell);
        int[] coastal = coast.getSet(cell);

        // calculate where in the combined set the cell.biome points
        int maxIndex = inland.length + coastal.length - 1;
        int index = NoiseUtil.round(maxIndex * cell.biomeRegionId);

        // if index lies within the coast section of the set
        if (index >= inland.length) {
            // relativize the index to start at 0
            index -= inland.length;

            // shouldn't be required but check that index is within bounds
            if (index < coastal.length) {
                return coastal[index];
            }
        }

        return BiomeMap.NULL_BIOME;
    }

    @Override
    public int getRiver(Cell cell) {
        return river.getBiome(cell);
    }

    @Override
    public int getLake(Cell cell) {
        return lake.getBiome(cell);
    }

    @Override
    public int getWetland(Cell cell) {
        return wetland.getBiome(cell);
    }

    @Override
    public int getMountain(Cell cell) {
        return mountains.getBiome(cell);
    }

    @Override
    public int getVolcano(Cell cell) {
        return volcanoes.getBiome(cell);
    }

    @Override
    public int getLand(Cell cell) {
        return land.getBiome(cell);
    }

    @Override
    public BiomeTypeSet getLandSet() {
        return land;
    }

    @Override
    public IntList getAllBiomes(BiomeType type) {
        if (type == BiomeType.ALPINE) {
            return IntLists.EMPTY_LIST;
        }
        int size = land.getSize(type.ordinal());
        if (size == 0) {
            return IntLists.EMPTY_LIST;
        }
        return IntArrayList.wrap(land.getSet(type.ordinal()));
    }

    @Override
    public void forEach(BiConsumer<String, BiomeSet> consumer) {
        consumer.accept("deep_ocean", deepOcean);
        consumer.accept("shallow_ocean", shallowOcean);
        consumer.accept("beach", beach);
        consumer.accept("coast", coast);
        consumer.accept("river", river);
        consumer.accept("lake", lake);
        consumer.accept("wetland", wetland);
        consumer.accept("land", land);
        consumer.accept("mountain", mountains);
        consumer.accept("volcano", volcanoes);
    }
}
