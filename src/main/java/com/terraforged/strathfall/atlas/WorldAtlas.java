package com.terraforged.strathfall.atlas;

import com.terraforged.strathfall.world.MacroBuilder;
import com.terraforged.strathfall.world.Noise;
import com.terraforged.strathfall.world.Settings;
import com.terraforged.strathfall.world.World;

import java.util.Arrays;

/**
 * An endless grid of simulated worlds. Each region is one {@link World} of {@link Settings#worldSize} blocks,
 * ringed by its own ocean, so regions meet in open sea. A region is simulated the first time anything asks
 * for it and the least recently used are dropped beyond {@link #capacity}.
 *
 * <p>Temperature runs from one edge of a region to the other, so alternate rows of regions are turned round:
 * the cold edge of one row meets the cold edge of the next and the climate has no seam.
 */
public final class WorldAtlas {
    /** One simulated region and where it lies. */
    public static final class Region {
        public final int regionX;
        public final int regionZ;
        /** World coordinates of the region's centre, which is the origin of its own coordinates. */
        public final long originX;
        public final long originZ;
        private volatile World world;
        private volatile long used;

        private Region(final int regionX, final int regionZ, final int size) {
            this.regionX = regionX;
            this.regionZ = regionZ;
            this.originX = (long) regionX * size;
            this.originZ = (long) regionZ * size;
        }

        /** The region's world, if it has been simulated already. */
        public World peek() {
            return world;
        }
    }

    private static final Region[] NONE = {};

    private final int seed;
    private final Settings settings;
    private final int size;
    private final int half;
    private final int capacity;
    private final MacroBuilder.Progress progress;
    private final Object lock = new Object();
    private volatile Region[] regions = NONE;
    private long clock;

    public WorldAtlas(final int seed, final Settings settings, final int capacity) {
        this(seed, settings, capacity, MacroBuilder.Progress.NONE);
    }

    public WorldAtlas(final int seed, final Settings settings, final int capacity,
                      final MacroBuilder.Progress progress) {
        this.seed = seed;
        this.settings = settings.copy().validate();
        this.size = settings.worldSize;
        this.half = size / 2;
        this.capacity = Math.max(1, capacity);
        this.progress = progress;
    }

    public Settings settings() {
        return settings;
    }

    public int regionSize() {
        return size;
    }

    /** The region coordinate that holds a world X or Z. */
    public int regionOf(final int block) {
        return Math.floorDiv(block + half, size);
    }

    /** A world X or Z in the coordinates of the region that holds it. */
    public int local(final int block) {
        return Math.floorMod(block + half, size) - half;
    }

    /** The world at a block position, simulating its region first if need be. */
    public World at(final int blockX, final int blockZ) {
        return region(regionOf(blockX), regionOf(blockZ));
    }

    /** True when a region is in memory, so asking for it will not wait on a simulation. */
    public boolean ready(final int regionX, final int regionZ) {
        return find(regions, regionX, regionZ) != null;
    }

    public World region(final int regionX, final int regionZ) {
        final Region found = find(regions, regionX, regionZ);
        if (found != null) {
            found.used = ++clock;

            return found.world;
        }

        return holder(regionX, regionZ).world;
    }

    /** The seed of a region's world. The region at the origin keeps the atlas's own seed. */
    public int seedOf(final int regionX, final int regionZ) {
        return regionX == 0 && regionZ == 0 ? seed : Noise.hash(seed ^ 0x5bd1e995, regionX, regionZ);
    }

    /** True for a region whose cold edge is its southern (+Z) one. */
    public static boolean turned(final int regionZ) {
        return (regionZ & 1) != 0;
    }

    private Region holder(final int regionX, final int regionZ) {
        Region region = null;

        synchronized (lock) {
            // A region is listed before it is simulated, so a second thread waits for it and does not build it too.
            for (final Region listed : regions) {
                if (listed.regionX == regionX && listed.regionZ == regionZ) {
                    region = listed;
                    break;
                }
            }

            if (region == null) {
                region = new Region(regionX, regionZ, size);

                final Region[] before = regions.clone();
                Arrays.sort(before, (a, b) -> Long.compare(b.used, a.used));

                final int kept = Math.min(before.length, capacity - 1);
                final Region[] after = Arrays.copyOf(before, kept + 1);
                after[kept] = region;
                regions = after;
            }

            region.used = ++clock;
        }

        return awaited(region);
    }

    private Region awaited(final Region region) {
        if (region.world != null) return region;

        synchronized (region) {
            if (region.world == null) {
                final Settings local = settings.copy();
                if (turned(region.regionZ)) {
                    local.temperatureNorth = settings.temperatureSouth;
                    local.temperatureSouth = settings.temperatureNorth;
                }

                region.world = World.create(seedOf(region.regionX, region.regionZ), local, progress);
            }
        }

        return region;
    }

    private static Region find(final Region[] regions, final int regionX, final int regionZ) {
        for (final Region region : regions) {
            if (region.regionX == regionX && region.regionZ == regionZ && region.world != null) {
                return region;
            }
        }

        return null;
    }
}
