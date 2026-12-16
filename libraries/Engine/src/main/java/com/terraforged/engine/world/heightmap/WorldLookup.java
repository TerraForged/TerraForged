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

package com.terraforged.engine.world.heightmap;

import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.concurrent.Resource;
import com.terraforged.engine.tile.Tile;
import com.terraforged.engine.tile.api.TileProvider;
import com.terraforged.engine.tile.chunk.ChunkReader;
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.terrain.TerrainType;

public class WorldLookup {

    private final float waterLevel;
    private final float beachLevel;
    private final TileProvider cache;
    private final Heightmap heightmap;

    public WorldLookup(GeneratorContext context) {
        this.cache = context.cache.get();
        this.heightmap = context.worldGenerator.get().getHeightmap();
        this.waterLevel = context.levels.water;
        this.beachLevel = context.levels.water(5);
    }

    public Resource<Cell> get(int x, int z) {
        ChunkReader chunk = cache.getChunk(x >> 4, z >> 4);
        Resource<Cell> cell = Cell.getResource();
        cell.get().copyFrom(chunk.getCell(x & 15, z & 15));
        return cell;
    }

    public Resource<Cell> getCell(int x, int z) {
        return getCell(x, z, false);
    }

    public Resource<Cell> getCell(int x, int z, boolean load) {
        Resource<Cell> resource = Cell.getResource();
        applyCell(resource.get(), x, z, load);
        return resource;
    }

    public void applyCell(Cell cell, int x, int z) {
        applyCell(cell, x, z, false);
    }

    public void applyCell(Cell cell, int x, int z, boolean load) {
        if (load && computeAccurate(cell, x, z)) {
            return;
        }

        if (computeCached(cell, x, z)) {
            return;
        }

        compute(cell, x, z);
    }

    private boolean computeAccurate(Cell cell, int x, int z) {
        int rx = cache.chunkToRegion(x >> 4);
        int rz = cache.chunkToRegion(z >> 4);
        Tile tile = cache.getTile(rx, rz);
        Cell c = tile.getCell(x, z);
        if (c != null) {
            cell.copyFrom(c);
        }
        return cell.terrain != null;
    }

    private boolean computeCached(Cell cell, int x, int z) {
        int rx = cache.chunkToRegion(x >> 4);
        int rz = cache.chunkToRegion(z >> 4);
        Tile tile = cache.getTileIfPresent(rx, rz);
        if (tile != null) {
            Cell c = tile.getCell(x, z);
            if (c != null) {
                cell.copyFrom(c);
            }
            return cell.terrain != null;
        }
        return false;
    }

    private void compute(Cell cell, int x, int z) {
        heightmap.apply(cell, x, z);

        // approximation - actual beaches depend on steepness but that's too expensive to calculate
        if (cell.terrain == TerrainType.COAST && cell.value > waterLevel && cell.value <= beachLevel) {
            cell.terrain = TerrainType.BEACH;
        }
    }
}
