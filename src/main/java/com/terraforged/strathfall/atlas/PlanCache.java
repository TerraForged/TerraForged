package com.terraforged.strathfall.atlas;

import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.Noise;
import com.terraforged.strathfall.world.Planner;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Bounded cache of one world's chunk plans. Two generations are kept: when the current one fills, the older is
 * dropped. Plans hold no trees or boulders; the game's own biomes plant the ground.
 */
public final class PlanCache {
    private final Planner planner;
    private final int capacity;
    private final Object rotation = new Object();
    private volatile ConcurrentHashMap<Long, Entry> current = new ConcurrentHashMap<>();
    private volatile ConcurrentHashMap<Long, Entry> previous = new ConcurrentHashMap<>();

    public PlanCache(final Planner planner, final int capacity) {
        this.planner = planner;
        this.capacity = Math.max(16, capacity);
    }

    /** The plan of the 32 by 32 columns whose lowest corner is at ({@code planX * 32}, {@code planZ * 32}). */
    public ChunkPlan get(final int planX, final int planZ) {
        final Long key = Noise.key(planX, planZ);
        final ConcurrentHashMap<Long, Entry> map = current;
        Entry entry = map.get(key);

        if (entry == null) {
            // Threads racing for one plan all take the same retired entry, so it is computed only once.
            final Entry retired = previous.get(key);
            final Entry fresh = retired != null ? retired : new Entry();
            final Entry raced = map.putIfAbsent(key, fresh);
            entry = raced != null ? raced : fresh;

            if (map.size() > capacity) {
                rotate(map);
            }
        }

        return entry.get(planner, planX, planZ);
    }

    private void rotate(final ConcurrentHashMap<Long, Entry> full) {
        synchronized (rotation) {
            if (current != full) return;

            final ConcurrentHashMap<Long, Entry> empty = previous;
            empty.clear();

            previous = full;
            current = empty;
        }
    }

    private static final class Entry {
        private volatile ChunkPlan plan;

        ChunkPlan get(final Planner planner, final int planX, final int planZ) {
            ChunkPlan result = plan;
            if (result != null) return result;

            synchronized (this) {
                result = plan;
                if (result == null) {
                    result = planner.plan(planX, planZ, false);
                    plan = result;
                }
            }

            return result;
        }
    }
}
