package com.terraforged.engine.world.heightmap;

import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.concurrent.cache.map.LoadBalanceLongMap;
import com.terraforged.engine.concurrent.cache.map.LongMap;
import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.engine.world.rivermap.Rivermap;
import com.terraforged.engine.world.terrain.TerrainType;

import java.util.function.LongFunction;

public class HeightmapCache {
    public static final int CACHE_SIZE = 4096;

    private final float waterLevel;
    private final float beachLevel;
    private final Heightmap heightmap;
    private final LongMap<Cell> cache;
    private final LongFunction<Cell> compute = this::compute;
    private final LongFunction<Cell> contextCompute = this::contextCompute;
    private final ThreadLocal<CachedContext> contextLocal = ThreadLocal.withInitial(CachedContext::new);

    public HeightmapCache(Heightmap heightmap) {
        this(heightmap, CACHE_SIZE);
    }

    public HeightmapCache(Heightmap heightmap, int size) {
        this.heightmap = heightmap;
        this.waterLevel = heightmap.getLevels().water;
        this.beachLevel = heightmap.getLevels().water(5);
        this.cache = new LoadBalanceLongMap<>(Runtime.getRuntime().availableProcessors(), size);
    }

    public Cell get(int x, int z) {
        long index = PosUtil.pack(x, z);
        return cache.computeIfAbsent(index, compute);
    }

    public Rivermap generate(Cell cell, int x, int z, Rivermap rivermap) {
        CachedContext context = contextLocal.get();

        try {
            context.cell = cell;
            context.rivermap = rivermap;

            long index = PosUtil.pack(x, z);
            Cell value = cache.computeIfAbsent(index, contextCompute);

            if (value != cell) {
                cell.copyFrom(value);
            }

            return context.rivermap;
        } finally {
            context.rivermap = null;
        }
    }

    private Cell compute(long index) {
        int x = PosUtil.unpackLeft(index);
        int z = PosUtil.unpackRight(index);

        Cell cell = new Cell();
        heightmap.apply(cell, x, z);

        if (cell.terrain == TerrainType.COAST && cell.value > waterLevel && cell.value <= beachLevel) {
            cell.terrain = TerrainType.BEACH;
        }

        return cell;
    }

    private Cell contextCompute(long index) {
        CachedContext context = contextLocal.get();

        int x = PosUtil.unpackLeft(index);
        int z = PosUtil.unpackRight(index);

        heightmap.applyBase(context.cell, x, z);
        context.rivermap = Rivermap.get(context.cell, context.rivermap, heightmap);
        heightmap.applyRivers(context.cell, x, z, context.rivermap);
        heightmap.applyClimate(context.cell, x, z);

        return context.cell;
    }

    private static class CachedContext {

        private Cell cell;
        private Rivermap rivermap;
    }
}
