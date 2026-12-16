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

package com.terraforged.engine.render;

import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.concurrent.cache.CacheEntry;
import com.terraforged.engine.concurrent.task.LazyCallable;
import com.terraforged.engine.concurrent.thread.ThreadPool;
import com.terraforged.engine.tile.Size;
import com.terraforged.engine.tile.Tile;
import com.terraforged.engine.tile.gen.TileGenerator;
import com.terraforged.engine.world.heightmap.HeightmapCache;

public class RenderWorld {

    private final int regionCount;
    private final Size regionSize;
    private final RenderAPI context;
    private final ThreadPool threadPool;
    private final RegionRenderer renderer;
    private final TileGenerator generator;
    private final RenderRegion[] view;
    private final LazyCallable<RenderRegion>[] queue;

    private final HeightmapCache heightmapCache;

    public RenderWorld(ThreadPool threadPool, TileGenerator generator, RenderAPI context, RenderSettings settings, int regionCount, int regionSize) {
        this.threadPool = threadPool;
        this.context = context;
        this.generator = generator;
        this.regionCount = regionCount;
        this.renderer = new RegionRenderer(context, settings);
        this.regionSize = Size.blocks(regionSize, 0);
        this.queue = new LazyCallable[regionCount * regionCount];
        this.view = new RenderRegion[regionCount * regionCount];
        this.heightmapCache = new HeightmapCache(generator.getGenerator().getHeightmap());
    }

    public int getResolution() {
        return regionSize.total;
    }

    public int getSize() {
        return regionSize.total * regionCount;
    }

    public boolean isRendering() {
        for (LazyCallable<?> entry : queue) {
            if (entry != null) {
                return true;
            }
        }
        return false;
    }

    public Cell getCenter() {
        float cx = regionCount / 2F;
        float cz = regionCount / 2F;

        int rx = (int) cx;
        int rz = (int) cz;
        int index = rx + regionCount * rz;
        RenderRegion renderRegion = view[index];
        if (renderRegion == null) {
            return Cell.empty();
        }

        float ox = cx - rx;
        float oz = cz - rz;
        Tile tile = renderRegion.getTile();
        int dx = (int) (tile.getBlockSize().size * ox);
        int dz = (int) (tile.getBlockSize().size * oz);
        return tile.getCell(dx, dz);
    }

    public void redraw() {
        for (RenderRegion region : view) {
            if (region != null) {
                renderer.render(region);
            }
        }
    }

    public void refresh() {
        for (LazyCallable<?> entry : queue) {
            if (entry != null && !entry.isDone()) {
                return;
            }
        }
        for (int i = 0; i < queue.length; i++) {
            LazyCallable<RenderRegion> entry = queue[i];
            if (entry == null) {
                continue;
            }
            if (entry.isDone()) {
                queue[i] = null;
                view[i] = entry.get();
            }
        }
    }

    public void update(float x, float y, float zoom, boolean filters) {
        renderer.getSettings().zoom = zoom;
        renderer.getSettings().resolution = getResolution();
        float factor = regionCount > 1 ? (regionCount - 1F) / regionCount : 0F;
        float offset = regionSize.size * zoom * factor;
        for (int rz = 0; rz < regionCount; rz++) {
            for (int rx = 0; rx < regionCount; rx++) {
                int index = rx + rz * regionCount;
                float px = x + (rx * regionSize.size * zoom) - offset;
                float py = y + (rz * regionSize.size * zoom) - offset;
                queue[index] = generator.getTile(px, py, zoom, filters).then(threadPool, renderer::render);
            }
        }
    }

    public void render() {
        int resolution = getResolution();
        float w = renderer.getSettings().width / (float) (resolution - 1);
        float h = renderer.getSettings().width / (float) (resolution - 1);
        float offsetX = (regionSize.size * regionCount * w) / 2F;
        float offsetY = (regionSize.size * regionCount * w) / 2F;

        context.pushMatrix();
        context.translate(-offsetX, -offsetY, 0F);
        for (int rz = 0; rz < regionCount; rz++) {
            for (int rx = 0; rx < regionCount; rx++) {
                int index = rx + rz * regionCount;
                RenderRegion region = view[index];
                if (region == null) {
                    continue;
                }

                context.pushMatrix();
                float x = rx * regionSize.size * w;
                float z = rz * regionSize.size * h;
                context.translate(x, z, 0);
                region.getMesh().draw();
                context.popMatrix();
            }
        }
        context.popMatrix();
    }

    private CacheEntry<Tile> getAsync(float x, float z, float zoom, boolean filters) {
        return new CacheEntry<>(CacheEntry.computeAsync(() -> {
            Tile tile = generator.createEmptyRegion(0, 0);
            tile.generate(heightmapCache, x, z, zoom);
            return tile;
        }, threadPool));
    }
}
