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

package com.terraforged.engine.tile.gen;

import com.terraforged.engine.concurrent.cache.Cache;
import com.terraforged.engine.concurrent.cache.CacheEntry;
import com.terraforged.engine.concurrent.task.LazyCallable;
import com.terraforged.engine.concurrent.thread.ThreadPool;
import com.terraforged.engine.tile.Tile;
import com.terraforged.engine.tile.api.TileFactory;
import com.terraforged.engine.tile.api.TileProvider;


public class TileCache implements TileProvider {

    public static final int QUEUING_MIN_POOL_SIZE = 4;

    private final boolean canQueue;
    private final TileFactory generator;
    private final ThreadPool threadPool;
    private final Cache<CacheEntry<Tile>> cache;

    public TileCache(TileFactory generator, ThreadPool threadPool) {
        this.canQueue = threadPool.size() > QUEUING_MIN_POOL_SIZE;
        this.generator = generator;
        this.threadPool = threadPool;
        this.cache = new Cache<>("TileCache", 256);
        generator.setListener(this);
    }

    @Override
    public void onDispose(Tile tile) {
        long key = tile.getRegionId();
        var entry = cache.get(key);
        if (entry != null && entry.isValue(tile) && cache.remove(key, entry)) return;
        tile.close();
    }

    @Override
    public int chunkToRegion(int coord) {
        return generator.chunkToRegion(coord);
    }

    @Override
    public CacheEntry<Tile> get(long id) {
        return cache.get(id);
    }

    @Override
    public CacheEntry<Tile> getOrCompute(long id) {
        return cache.computeIfAbsent(id, this::computeCacheEntry);
    }

    @Override
    public void queueChunk(int chunkX, int chunkZ) {
        if (!canQueue) {
            return;
        }

        queueRegion(chunkToRegion(chunkX), chunkToRegion(chunkZ));
    }

    @Override
    public void queueRegion(int regionX, int regionZ) {
        if (!canQueue) {
            return;
        }

        getOrCompute(Tile.getRegionId(regionX, regionZ));
    }

    protected CacheEntry<Tile> computeCacheEntry(long id) {
        int regionX = Tile.getRegionX(id);
        int regionZ = Tile.getRegionZ(id);
        LazyCallable<Tile> tile = generator.getTile(regionX, regionZ);
        return CacheEntry.computeAsync(tile, threadPool);
    }
}
