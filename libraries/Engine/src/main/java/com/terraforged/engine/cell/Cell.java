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

package com.terraforged.engine.cell;

import com.terraforged.engine.concurrent.Resource;
import com.terraforged.engine.concurrent.SimpleResource;
import com.terraforged.engine.concurrent.pool.ThreadLocalPool;
import com.terraforged.engine.world.biome.type.BiomeType;
import com.terraforged.engine.world.terrain.Terrain;
import com.terraforged.engine.world.terrain.TerrainType;

// General Notes:
// - all float are values expected to be within the range 0.0 - 1.0 inclusive
// - an 'identity' is a value that is constant for all cells within a voronoi cell
// - the 'edge' value is the corresponding worley/distance noise for that voronoi cell
public class Cell {

    // purely used to reset a cell's to defaults
    // this is separate to the public Cell.EMPTY as that may accidentally be mutated
    private static final Cell defaults = new Cell();
    private static final Cell EMPTY = new Cell() {
        @Override
        public boolean isAbsent() {
            return true;
        }
    };
    private static final ThreadLocalPool<Cell> POOL = new ThreadLocalPool<>(32, Cell::new, Cell::reset);
    private static final ThreadLocal<SimpleResource<Cell>> LOCAL = ThreadLocal.withInitial(() -> new SimpleResource<>(new Cell(), Cell::reset));

    // height
    public float value;
    public float erosion;
    public float sediment;
    public float gradient;
    // climate
    public float moisture = 0.5F;
    public float temperature = 0.5F;
    // regions
    public float continentId;
    public float continentEdge;
    public float terrainRegionId;
    public float terrainRegionEdge;
    public long terrainRegionCenter;
    public float biomeRegionId;
    public float biomeRegionEdge = 1F;
    public float macroBiomeId;
    // masks
    public float riverMask = 1F;
    // misc
    public int continentX;
    public int continentZ;
    public boolean erosionMask = false;
    public Terrain terrain = TerrainType.NONE;
    public BiomeType biome = BiomeType.GRASSLAND;

    public void copyFrom(Cell other) {
        value = other.value;
        continentX = other.continentX;
        continentZ = other.continentZ;
        continentId = other.continentId;
        continentEdge = other.continentEdge;
        terrainRegionId = other.terrainRegionId;
        terrainRegionEdge = other.terrainRegionEdge;
        biomeRegionId = other.biomeRegionId;
        biomeRegionEdge = other.biomeRegionEdge;
        riverMask = other.riverMask;
        erosionMask = other.erosionMask;
        moisture = other.moisture;
        temperature = other.temperature;
        macroBiomeId = other.macroBiomeId;
        gradient = other.gradient;
        erosion = other.erosion;
        sediment = other.sediment;
        biome = other.biome;
        terrain = other.terrain;
    }

    public Cell reset() {
        copyFrom(defaults);
        return this;
    }

    public boolean isAbsent() {
        return false;
    }

    public static Cell empty() {
        return EMPTY;
    }

    public static Resource<Cell> getResource() {
        SimpleResource<Cell> resource = LOCAL.get();
        if (resource.isOpen()) {
            return POOL.get();
        }
        return resource;
    }

    public interface Visitor {

        void visit(Cell cell, int dx, int dz);
    }

    public interface ContextVisitor<C> {

        void visit(Cell cell, int dx, int dz, C ctx);
    }
}
