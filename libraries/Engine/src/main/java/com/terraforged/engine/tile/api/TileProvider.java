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

package com.terraforged.engine.tile.api;

import com.terraforged.engine.concurrent.Disposable;
import com.terraforged.engine.concurrent.task.LazyCallable;
import com.terraforged.engine.tile.Tile;
import com.terraforged.engine.tile.chunk.ChunkReader;

public interface TileProvider extends Disposable.Listener<Tile> {

    int chunkToRegion(int coord);

    void queueChunk(int chunkX, int chunkZ);

    void queueRegion(int chunkX, int chunkZ);

    LazyCallable<Tile> get(long id);

    LazyCallable<Tile> getOrCompute(long id);

    default Tile getTile(long id) {
        return getOrCompute(id).get();
    }

    default Tile getTile(int regionX, int regionZ) {
        return getTile(Tile.getRegionId(regionX, regionZ));
    }

    default Tile getTileIfPresent(long id) {
        LazyCallable<Tile> entry = get(id);
        if (entry == null || !entry.isDone()) {
            return null;
        }
        return entry.get();
    }

    default Tile getTileIfPresent(int regionX, int regionZ) {
        return getTileIfPresent(Tile.getRegionId(regionX, regionZ));
    }

    default ChunkReader getChunk(int chunkX, int chunkZ) {
        int regionX = chunkToRegion(chunkX);
        int regionZ = chunkToRegion(chunkZ);
        return getTile(regionX, regionZ).getChunk(chunkX, chunkZ);
    }
}
