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

package com.terraforged.engine.tile;

import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.concurrent.Disposable;
import com.terraforged.engine.concurrent.Resource;
import com.terraforged.engine.concurrent.batch.Batcher;
import com.terraforged.engine.concurrent.cache.SafeCloseable;
import com.terraforged.engine.filter.Filterable;
import com.terraforged.engine.tile.chunk.ChunkBatchTask;
import com.terraforged.engine.tile.chunk.ChunkGenTask;
import com.terraforged.engine.tile.chunk.ChunkReader;
import com.terraforged.engine.tile.chunk.ChunkStripeBatchTask;
import com.terraforged.engine.tile.chunk.ChunkWriter;
import com.terraforged.engine.tile.gen.TileResources;
import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.engine.world.heightmap.Heightmap;
import com.terraforged.engine.world.heightmap.HeightmapCache;
import com.terraforged.engine.world.rivermap.Rivermap;
import com.terraforged.noise.util.NoiseUtil;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

// TODO: Store Cell[] blocks in chunk-strips for better cpu-cache performance
public class Tile implements Disposable, SafeCloseable {

    protected final int regionX;
    protected final int regionZ;
    protected final int chunkX;
    protected final int chunkZ;
    protected final int blockX;
    protected final int blockZ;
    protected final int border;
    protected final int chunkCount;
    protected final int size;
    protected final Size blockSize;
    protected final Size chunkSize;
    protected final Cell[] blocks;
    protected final GenChunk[] chunks;

    // keeps reference to the pooled resources so they can be released once the region has been disposed
    protected final Resource<Cell[]> blockResource;
    protected final Resource<GenChunk[]> chunkResource;

    // keeps track of 'open/active' chunks (ie chunks that are being read from)
    protected final AtomicInteger active = new AtomicInteger();

    // keeps track of 'disposed' chunks (ie chunks that we do not expect to read from again)
    // once all chunks have been disposed the disposal listener is notified
    protected final AtomicInteger disposed = new AtomicInteger();

    // basically the RegionCache
    protected final Disposable.Listener<Tile> listener;

    public Tile(int regionX, int regionZ, int size, int borderChunks, TileResources resources, Listener<Tile> listener) {
        this.size = size;
        this.regionX = regionX;
        this.regionZ = regionZ;
        this.listener = listener;
        this.chunkX = regionX << size;
        this.chunkZ = regionZ << size;
        this.blockX = Size.chunkToBlock(chunkX);
        this.blockZ = Size.chunkToBlock(chunkZ);
        this.border = borderChunks;
        this.chunkSize = Size.chunks(size, borderChunks);
        this.blockSize = Size.blocks(size, borderChunks);
        this.chunkCount = chunkSize.size * chunkSize.size;
        this.blockResource = resources.blocks.get(blockSize.arraySize);
        this.chunkResource = resources.chunks.get(chunkSize.arraySize);
        this.blocks = blockResource.get();
        this.chunks = chunkResource.get();
    }

    public int getGenerationSize() {
        return size;
    }

    /**
     * Called when a chunk from this region has been disposed
     */
    @Override
    public void dispose() {
        // should be called once per chunk (excluding border chunks).
        // once the chunk count has been hit we can dispose
        if (disposed.incrementAndGet() >= chunkCount) {
            listener.onDispose(this);
        }
    }

    /**
     * Called when removed from the region cache
     */
    @Override
    public void close() {
        // only dispose resources if there are no chunks actively being used
        if (active.compareAndSet(0, -1)) {
            if (blockResource.isOpen()) {
                // cells can be reused
                for (Cell cell : blocks) {
                    if (cell != null) {
                        cell.reset();
                    }
                }
                blockResource.close();
            }

            if (chunkResource.isOpen()) {
                // chunks must be null'd
                Arrays.fill(chunks, null);
                chunkResource.close();
            }
        }
    }

    public long getRegionId() {
        return getRegionId(getRegionX(), getRegionZ());
    }

    public int getRegionX() {
        return regionX;
    }

    public int getRegionZ() {
        return regionZ;
    }

    public int getBlockX() {
        return blockX;
    }

    public int getBlockZ() {
        return blockZ;
    }

    public int getOffsetChunks() {
        return border;
    }

    public int getChunkCount() {
        return chunks.length;
    }

    public int getBlockCount() {
        return blocks.length;
    }

    public Size getChunkSize() {
        return chunkSize;
    }

    public Size getBlockSize() {
        return blockSize;
    }

    public Filterable filterable() {
        return new FilterRegion();
    }

    public Cell getCell(int blockX, int blockZ) {
        int relBlockX = blockSize.border + blockSize.mask(blockX);
        int relBlockZ = blockSize.border + blockSize.mask(blockZ);
        int index = blockSize.indexOf(relBlockX, relBlockZ);
        return blocks[index];
    }

    public Cell getRawCell(int blockX, int blockZ) {
        int index = blockSize.indexOf(blockX, blockZ);
        return blocks[index];
    }

    public ChunkWriter getChunkWriter(int chunkX, int chunkZ) {
        int index = chunkSize.indexOf(chunkX, chunkZ);
        return computeChunk(index, chunkX, chunkZ);
    }

    public ChunkReader getChunk(int chunkX, int chunkZ) {
        int relChunkX = chunkSize.border + chunkSize.mask(chunkX);
        int relChunkZ = chunkSize.border + chunkSize.mask(chunkZ);
        int index = chunkSize.indexOf(relChunkX, relChunkZ);
        return chunks[index].open();
    }

    public void generate(Consumer<ChunkWriter> consumer) {
        for (int cz = 0; cz < chunkSize.total; cz++) {
            for (int cx = 0; cx < chunkSize.total; cx++) {
                int index = chunkSize.indexOf(cx, cz);
                GenChunk chunk = computeChunk(index, cx, cz);
                consumer.accept(chunk);
            }
        }
    }

    public void generate(Heightmap heightmap) {
        Rivermap riverMap = null;
        for (int cz = 0; cz < chunkSize.total; cz++) {
            for (int cx = 0; cx < chunkSize.total; cx++) {
                int index = chunkSize.indexOf(cx, cz);
                GenChunk chunk = computeChunk(index, cx, cz);
                for (int dz = 0; dz < 16; dz++) {
                    for (int dx = 0; dx < 16; dx++) {
                        float x = chunk.getBlockX() + dx;
                        float z = chunk.getBlockZ() + dz;
                        Cell cell = chunk.genCell(dx, dz);
                        heightmap.applyBase(cell, x, z);

                        riverMap = Rivermap.get(cell, riverMap, heightmap);
                        heightmap.applyRivers(cell, x, z, riverMap);

                        heightmap.applyClimate(cell, x, z);
                    }
                }
            }
        }
    }

    public void generate(HeightmapCache heightmap) {
        Rivermap riverMap = null;
        for (int cz = 0; cz < chunkSize.total; cz++) {
            for (int cx = 0; cx < chunkSize.total; cx++) {
                int index = chunkSize.indexOf(cx, cz);
                GenChunk chunk = computeChunk(index, cx, cz);
                for (int dz = 0; dz < 16; dz++) {
                    for (int dx = 0; dx < 16; dx++) {
                        int x = chunk.getBlockX() + dx;
                        int z = chunk.getBlockZ() + dz;
                        Cell cell = chunk.genCell(dx, dz);
                        riverMap = heightmap.generate(cell, x, z, riverMap);
                    }
                }
            }
        }
    }

    public void generate(Heightmap heightmap, Batcher batcher) {
        for (int cz = 0; cz < chunkSize.total; cz++) {
            for (int cx = 0; cx < chunkSize.total; cx++) {
                int index = chunkSize.indexOf(cx, cz);
                GenChunk chunk = computeChunk(index, cx, cz);
                batcher.submit(new ChunkGenTask(chunk, heightmap));
            }
        }
    }

    public void generate(Heightmap heightmap, float offsetX, float offsetZ, float zoom) {
        Rivermap riverMap = null;
        float translateX = offsetX - ((blockSize.size * zoom) / 2F);
        float translateZ = offsetZ - ((blockSize.size * zoom) / 2F);
        for (int cz = 0; cz < chunkSize.total; cz++) {
            for (int cx = 0; cx < chunkSize.total; cx++) {
                int index = chunkSize.indexOf(cx, cz);
                GenChunk chunk = computeChunk(index, cx, cz);
                for (int dz = 0; dz < 16; dz++) {
                    for (int dx = 0; dx < 16; dx++) {
                        float x = ((chunk.getBlockX() + dx) * zoom) + translateX;
                        float z = ((chunk.getBlockZ() + dz) * zoom) + translateZ;
                        Cell cell = chunk.genCell(dx, dz);

                        heightmap.applyBase(cell, x, z);

                        riverMap = Rivermap.get(cell, riverMap, heightmap);
                        heightmap.applyRivers(cell, x, z, riverMap);

                        heightmap.applyClimate(cell, x, z);
                    }
                }
            }
        }
    }

    public void generate(HeightmapCache heightmap, float offsetX, float offsetZ, float zoom) {
        Rivermap riverMap = null;
        float translateX = offsetX - ((blockSize.size * zoom) / 2F);
        float translateZ = offsetZ - ((blockSize.size * zoom) / 2F);
        for (int cz = 0; cz < chunkSize.total; cz++) {
            for (int cx = 0; cx < chunkSize.total; cx++) {
                int index = chunkSize.indexOf(cx, cz);
                GenChunk chunk = computeChunk(index, cx, cz);
                for (int dz = 0; dz < 16; dz++) {
                    for (int dx = 0; dx < 16; dx++) {
                        float x = ((chunk.getBlockX() + dx) * zoom) + translateX;
                        float z = ((chunk.getBlockZ() + dz) * zoom) + translateZ;
                        int px = NoiseUtil.floor(x);
                        int pz = NoiseUtil.floor(z);
                        Cell cell = chunk.genCell(dx, dz);
                        riverMap = heightmap.generate(cell, px, pz, riverMap);
                    }
                }
            }
        }
    }

    public void generate(Heightmap heightmap, Batcher batcher, float offsetX, float offsetZ, float zoom) {
        float translateX = offsetX - ((blockSize.size * zoom) / 2F);
        float translateZ = offsetZ - ((blockSize.size * zoom) / 2F);
        batcher.size(chunkSize.total * chunkSize.total);
        for (int cz = 0; cz < chunkSize.total; cz++) {
            for (int cx = 0; cx < chunkSize.total; cx++) {
                int index = chunkSize.indexOf(cx, cz);
                GenChunk chunk = computeChunk(index, cx, cz);
                batcher.submit(new ChunkGenTask.Zoom(chunk, heightmap, translateX, translateZ, zoom));
            }
        }
    }

    public void generateArea(Heightmap heightmap, Batcher batcher, int batchCount) {
        batcher.size(batchCount * batchCount);

        int batchSize = getBatchSize(batchCount, chunkSize);
        for (int dz = 0; dz < batchCount; dz++) {
            int cz = dz * batchSize;
            for (int dx = 0; dx < batchCount; dx++) {
                int cx = dx * batchSize;
                batcher.submit(new ChunkBatchTask(cx, cz, batchSize, this, heightmap));
            }
        }
    }

    public void generateArea(Heightmap heightmap, Batcher batcher, int batchCount, float offsetX, float offsetZ, float zoom) {
        batcher.size(batchCount * batchCount);

        int batchSize = getBatchSize(batchCount, chunkSize);
        float translateX = offsetX - ((blockSize.size * zoom) / 2F);
        float translateZ = offsetZ - ((blockSize.size * zoom) / 2F);
        for (int dz = 0; dz < batchCount; dz++) {
            int cz = dz * batchSize;
            for (int dx = 0; dx < batchCount; dx++) {
                int cx = dx * batchSize;
                batcher.submit(new ChunkBatchTask.Zoom(cx, cz, batchSize, this, heightmap, translateX, translateZ, zoom));
            }
        }
    }

    public void generateAreaStriped(Heightmap heightmap, Batcher batcher, int sections) {
        batcher.size(chunkSize.total * sections);

        int sectionLength = getBatchSize(sections, chunkSize);

        for (int cz = 0; cz < chunkSize.total; cz++) {
            for (int s = 0; s < sections; s++) {
                int cx = s * sectionLength;
                batcher.submit(new ChunkStripeBatchTask(cx, cz, sectionLength, this, heightmap));
            }
        }
    }

    public void generateAreaStriped(Heightmap heightmap, Batcher batcher, int sections, float offsetX, float offsetZ, float zoom) {
        batcher.size(chunkSize.total * sections);

        int sectionLength = getBatchSize(sections, chunkSize);
        float translateX = offsetX - ((blockSize.size * zoom) / 2F);
        float translateZ = offsetZ - ((blockSize.size * zoom) / 2F);

        for (int cz = 0; cz < chunkSize.total; cz++) {
            for (int s = 0; s < sections; s++) {
                int cx = s * sectionLength;
                batcher.submit(new ChunkStripeBatchTask.Zoom(cx, cz, sectionLength, this, heightmap, translateX, translateZ, zoom));
            }
        }
    }

    public void iterate(Cell.Visitor visitor) {
        for (int dz = 0; dz < blockSize.size; dz++) {
            int z = blockSize.border + dz;
            for (int dx = 0; dx < blockSize.size; dx++) {
                int x = blockSize.border + dx;
                int index = blockSize.indexOf(x, z);
                Cell cell = blocks[index];
                visitor.visit(cell, dx, dz);
            }
        }
    }

    public void generate(Cell.Visitor visitor) {
        for (int dz = 0; dz < blockSize.size; dz++) {
            int z = blockSize.border + dz;
            for (int dx = 0; dx < blockSize.size; dx++) {
                int x = blockSize.border + dx;
                int index = blockSize.indexOf(x, z);
                Cell cell = computeCell(index);
                visitor.visit(cell, dx, dz);
            }
        }
    }

    protected GenChunk computeChunk(int index, int chunkX, int chunkZ) {
        GenChunk chunk = chunks[index];
        if (chunk == null) {
            chunk = new GenChunk(chunkX, chunkZ);
            chunks[index] = chunk;
        }
        return chunk;
    }

    protected Cell computeCell(int index) {
        Cell cell = blocks[index];
        if (cell == null) {
            cell = new Cell();
            blocks[index] = cell;
        }
        return cell;
    }

    protected static int getBatchSize(int batchCount, Size chunkSize) {
        int batchSize = chunkSize.total / batchCount;
        if (batchSize * batchCount < chunkSize.total) {
            batchSize++;
        }
        return batchSize;
    }

    public static long getRegionId(int regionX, int regionZ) {
        return PosUtil.pack(regionX, regionZ);
    }

    public static int getRegionX(long id) {
        return PosUtil.unpackLeft(id);
    }

    public static int getRegionZ(long id) {
        return PosUtil.unpackRight(id);
    }

    public class GenChunk implements ChunkReader, ChunkWriter {

        private final int chunkX;
        private final int chunkZ;
        private final int blockX;
        private final int blockZ;
        private final int regionBlockX;
        private final int regionBlockZ;

        // the coordinate of the chunk within this region (relative to 0,0)
        protected GenChunk(int regionChunkX, int regionChunkZ) {
            // the block coordinate of this chunk within this region (relative 0,0)
            this.regionBlockX = regionChunkX << 4;
            this.regionBlockZ = regionChunkZ << 4;
            // the real coordinate of this chunk within the world
            this.chunkX = Tile.this.chunkX + regionChunkX - getOffsetChunks();
            this.chunkZ = Tile.this.chunkZ + regionChunkZ - getOffsetChunks();
            // the real block coordinate of this chunk within the world
            this.blockX = chunkX << 4;
            this.blockZ = chunkZ << 4;
        }

        public GenChunk open() {
            active.getAndIncrement();
            return this;
        }

        @Override
        public void close() {
            active.decrementAndGet();
        }

        @Override
        public void dispose() {
            Tile.this.dispose();
        }

        @Override
        public int getChunkX() {
            return chunkX;
        }

        @Override
        public int getChunkZ() {
            return chunkZ;
        }

        @Override
        public int getBlockX() {
            return blockX;
        }

        @Override
        public int getBlockZ() {
            return blockZ;
        }

        @Override
        public Cell getCell(int blockX, int blockZ) {
            int relX = regionBlockX + (blockX & 15);
            int relZ = regionBlockZ + (blockZ & 15);
            int index = blockSize.indexOf(relX, relZ);
            return blocks[index];
        }

        @Override
        public Cell genCell(int blockX, int blockZ) {
            int relX = regionBlockX + (blockX & 15);
            int relZ = regionBlockZ + (blockZ & 15);
            int index = blockSize.indexOf(relX, relZ);
            return computeCell(index);
        }
    }

    protected class FilterRegion implements Filterable {

        @Override
        public int getBlockX() {
            return blockX;
        }

        @Override
        public int getBlockZ() {
            return blockZ;
        }

        @Override
        public Size getSize() {
            return blockSize;
        }

        @Override
        public Cell[] getBacking() {
            return blocks;
        }

        @Override
        public Cell getCellRaw(int x, int z) {
            int index = blockSize.indexOf(x, z);
            if (index < 0 || index >= blockSize.arraySize) {
                return Cell.empty();
            }
            return blocks[index];
        }
    }
}
