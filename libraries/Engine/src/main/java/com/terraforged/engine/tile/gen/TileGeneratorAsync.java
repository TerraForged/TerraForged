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
import com.terraforged.engine.tile.Tile;
import com.terraforged.engine.tile.api.TileFactory;

public class TileGeneratorAsync implements TileFactory {
    protected final TileGenerator generator;
    protected final ThreadPool threadPool;

    public TileGeneratorAsync(TileGenerator generator, ThreadPool threadPool) {
        this.generator = generator;
        this.threadPool = threadPool;
    }

    @Override
    public int chunkToRegion(int i) {
        return generator.chunkToRegion(i);
    }

    @Override
    public void setListener(Disposable.Listener<Tile> listener) {
        generator.setListener(listener);
    }

    @Override
    public LazyCallable<Tile> getTile(int regionX, int regionZ) {
        return LazyCallable.callAsync(generator.getTile(regionX, regionZ), threadPool);
    }

    @Override
    public LazyCallable<Tile> getTile(float centerX, float centerZ, float zoom, boolean filter) {
        return LazyCallable.callAsync(generator.getTile(centerX, centerZ, zoom, filter), threadPool);
    }

    @Override
    public TileFactory async() {
        return this;
    }

    @Override
    public TileCache cached() {
        return new TileCache(generator, threadPool);
    }
}
