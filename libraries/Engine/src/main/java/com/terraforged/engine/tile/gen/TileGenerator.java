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

import com.terraforged.engine.concurrent.Disposable;
import com.terraforged.engine.concurrent.task.LazyCallable;
import com.terraforged.engine.concurrent.thread.ThreadPool;
import com.terraforged.engine.concurrent.thread.ThreadPools;
import com.terraforged.engine.tile.Tile;
import com.terraforged.engine.tile.api.TileFactory;
import com.terraforged.engine.tile.api.TileProvider;
import com.terraforged.engine.world.WorldGenerator;
import com.terraforged.engine.world.WorldGeneratorFactory;

public class TileGenerator implements TileFactory {

    protected final int factor;
    protected final int border;
    protected final int batchSize;
    protected final ThreadPool threadPool;
    protected final WorldGenerator generator;
    private final TileResources resources = new TileResources();

    private Disposable.Listener<Tile> listener = r -> {};

    protected TileGenerator(Builder builder) {
        this.factor = builder.factor;
        this.border = builder.border;
        this.batchSize = builder.batchSize;
        this.generator = builder.factory.get();
        this.threadPool = Builder.getOrDefaultPool(builder);
    }

    public WorldGenerator getGenerator() {
        return generator;
    }

    @Override
    public void setListener(Disposable.Listener<Tile> listener) {
        this.listener = listener;
    }

    @Override
    public int chunkToRegion(int i) {
        return i >> factor;
    }

    @Override
    public LazyCallable<Tile> getTile(int regionX, int regionZ) {
        return new CallableTile(regionX, regionZ, this);
    }

    @Override
    public LazyCallable<Tile> getTile(float centerX, float centerZ, float zoom, boolean filter) {
        return new CallableZoomTile(centerX, centerZ, zoom, filter, this);
    }

    @Override
    public TileFactory async() {
        return new TileGeneratorAsync(this, threadPool);
    }

    @Override
    public TileProvider cached() {
        return new TileCache(this, threadPool);
    }

    public Tile generateRegion(int regionX, int regionZ) {
        Tile tile = createEmptyRegion(regionX, regionZ);
        tile.generate(generator.getHeightmap());
        postProcess(tile);
        return tile;
    }

    public Tile generateRegion(float centerX, float centerZ, float zoom, boolean filter) {
        Tile tile = createEmptyRegion(0, 0);
        tile.generate(generator.getHeightmap(), centerX, centerZ, zoom);
        postProcess(tile, filter);
        return tile;
    }

    public Tile createEmptyRegion(int regionX, int regionZ) {
        return new Tile(regionX, regionZ, factor, border, resources, listener);
    }

    protected void postProcess(Tile tile) {
        generator.getFilters().apply(tile, true);
    }

    protected void postProcess(Tile tile, boolean filter) {
        generator.getFilters().apply(tile, filter);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {

        protected int factor = 0;
        protected int border = 0;
        protected int batchSize = 0;
        protected boolean striped = false;
        protected WorldGeneratorFactory factory;

        private ThreadPool threadPool;

        public Builder size(int factor, int border) {
            return factor(factor).border(border);
        }

        public Builder factor(int factor) {
            this.factor = factor;
            return this;
        }

        public Builder border(int border) {
            this.border = border;
            return this;
        }

        public Builder pool(ThreadPool threadPool) {
            this.threadPool = threadPool;
            return this;
        }

        public Builder factory(WorldGeneratorFactory factory) {
            this.factory = factory;
            return this;
        }

        public Builder batch(int batchSize) {
            this.batchSize = batchSize;
            return this;
        }

        public Builder striped() {
            this.striped = true;
            return this;
        }

        public TileGenerator build() {
            if (batchSize > 0) {
                if (striped) {
                    return new TileGeneratorStriped(this);
                }
                return new TileGeneratorBatched(this);
            }
            return new TileGenerator(this);
        }

        protected static ThreadPool getOrDefaultPool(Builder builder) {
            return builder.threadPool == null ? ThreadPools.NONE : builder.threadPool;
        }
    }
}
