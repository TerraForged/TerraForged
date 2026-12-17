package com.terraforged.mod.worldgen.noise.continent.continental;

import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.mod.worldgen.noise.continent.river.WatershedCache;

/**
 * Bounded cache of elevation samples on a regular lattice, held in square blocks.
 *
 * Neighbouring drainage tiles plan over windows that overlap almost entirely. Sharing the samples means a tile
 * next to an existing one evaluates only the strip of elevation that is new. A block depends on nothing but the
 * seed and its own coordinates, so eviction and request order cannot change any result.
 */
final class HeightBlocks {
    private final ContinentalField field;
    private final int spacing;
    private final int block;
    private final WatershedCache<float[]> cache;
    private final WatershedCache.Factory<float[]> factory = this::create;

    HeightBlocks(ContinentalField field, int spacing, int block, int capacity) {
        this.field = field;
        this.spacing = spacing;
        this.block = block;
        this.cache = new WatershedCache<>(capacity);
    }

    /** Copies the samples at lattice coordinates [minX, minX + size) by [minZ, minZ + size) into {@code out}. */
    void fill(int seed, int minX, int minZ, int size, float[] out) {
        int firstX = Math.floorDiv(minX, block), lastX = Math.floorDiv(minX + size - 1, block);
        int firstZ = Math.floorDiv(minZ, block), lastZ = Math.floorDiv(minZ + size - 1, block);
        for (int bz = firstZ; bz <= lastZ; bz++) {
            int fromZ = Math.max(minZ, bz * block), toZ = Math.min(minZ + size, (bz + 1) * block);
            for (int bx = firstX; bx <= lastX; bx++) {
                float[] values = cache.get(seed, PosUtil.pack(bx, bz), factory);
                int fromX = Math.max(minX, bx * block), toX = Math.min(minX + size, (bx + 1) * block);
                for (int z = fromZ; z < toZ; z++) {
                    System.arraycopy(values, (z - bz * block) * block + fromX - bx * block, out, (z - minZ) * size + fromX - minX, toX - fromX);
                }
            }
        }
    }

    private float[] create(int seed, long key) {
        int originX = PosUtil.unpackLeft(key) * block;
        int originZ = PosUtil.unpackRight(key) * block;
        float[] values = new float[block * block];
        for (int z = 0; z < block; z++) {
            double wz = (double) (originZ + z) * spacing;
            for (int x = 0; x < block; x++) values[z * block + x] = field.elevation(seed, (double) (originX + x) * spacing, wz);
        }
        return values;
    }
}
