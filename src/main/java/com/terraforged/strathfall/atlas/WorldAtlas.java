package com.terraforged.strathfall.atlas;

import com.terraforged.strathfall.tiles.Regions;
import com.terraforged.strathfall.world.MacroBuilder;
import com.terraforged.strathfall.world.Noise;
import com.terraforged.strathfall.world.Settings;
import com.terraforged.strathfall.world.World;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
        private final CompletableFuture<Region> pending = new CompletableFuture<>();
        private volatile World world;
        private volatile PlanCache plans;
        private volatile long used;

        private Region(final int regionX, final int regionZ, final int size) {
            this.regionX = regionX;
            this.regionZ = regionZ;
            this.originX = (long) regionX * size;
            this.originZ = (long) regionZ * size;
        }

        /** The region's world, or null until it has been simulated. */
        public World world() {
            return world;
        }

        /** The plans of the region's columns, in the region's own coordinates. */
        public PlanCache plans() {
            return plans;
        }
    }

    private static final Region[] NONE = {};
    /** Plans kept in each generation of a region's cache, about 40 KiB apiece. */
    private static final int PLANS = 512;
    /** The same for a window of an endless world, of which many more are held at once. */
    private static final int WINDOW_PLANS = 192;
    /**
     * Regions are simulated on one thread of their own, never on a caller's. The simulation runs parallel streams,
     * and a pool worker that started one would take other work of its pool while it waited on them.
     */
    private static final ExecutorService BUILDER = Executors.newSingleThreadExecutor(runnable -> {
        final Thread thread = new Thread(runnable, "TerraForged-Region");
        thread.setDaemon(true);

        return thread;
    });

    private final int seed;
    private final Settings settings;
    private final int size;
    private final int half;
    private final int capacity;
    private final MacroBuilder.Progress progress;
    /** The endless world the regions are windows of, or null when each region is a finite world of its own. */
    private final Regions endless;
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
        this.endless = null;
    }

    /**
     * An atlas over one endless world: every region is a window of the same simulated ground, in world coordinates,
     * and regions meet without a seam. {@code land} is the share of the world that is land.
     */
    public static WorldAtlas endless(final int seed, final Settings settings, final int capacity, final double land) {
        final Settings world = settings.copy().validate();
        world.landFraction = land;

        return new WorldAtlas(seed, world, capacity, new Regions(seed, world));
    }

    private WorldAtlas(final int seed, final Settings settings, final int capacity, final Regions endless) {
        this.seed = seed;
        this.settings = settings;
        this.size = endless.blocks;
        this.half = 0;
        this.capacity = Math.max(1, capacity);
        this.progress = MacroBuilder.Progress.NONE;
        this.endless = endless;
    }

    /** Where players start in an endless world, as block {x, z}; null in a grid of finite worlds. */
    public int[] spawn() {
        if (endless == null) return null;

        // On the builder's thread, like every simulation: see BUILDER.
        return CompletableFuture.supplyAsync(endless::spawn, BUILDER).join();
    }

    /** True when the regions are windows of one endless world, addressed in world coordinates. */
    public boolean endless() {
        return endless != null;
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
        if (endless != null) return block;

        return Math.floorMod(block + half, size) - half;
    }

    /** The world at a block position, simulating its region first if need be. */
    public World at(final int blockX, final int blockZ) {
        return region(regionOf(blockX), regionOf(blockZ)).world;
    }

    /** True when a region is in memory, so asking for it will not wait on a simulation. */
    public boolean ready(final int regionX, final int regionZ) {
        return find(regions, regionX, regionZ) != null;
    }

    /**
     * A region, simulated. The first call for a region waits while it is simulated on the atlas's own thread, so
     * a caller must not hold scratch state of its thread across this call: a pool worker may run other work
     * while it waits.
     */
    public Region region(final int regionX, final int regionZ) {
        final Region found = find(regions, regionX, regionZ);
        if (found != null) {
            found.used = ++clock;

            return found;
        }

        return holder(regionX, regionZ).pending.join();
    }

    /** Starts simulating a region if it is not in memory, without waiting for it. */
    public void prefetch(final int regionX, final int regionZ) {
        if (find(regions, regionX, regionZ) == null) {
            holder(regionX, regionZ);
        }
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
        synchronized (lock) {
            // A region is listed before it is simulated, so a second caller waits for it and does not build it too.
            for (final Region listed : regions) {
                if (listed.regionX == regionX && listed.regionZ == regionZ) {
                    listed.used = ++clock;

                    return listed;
                }
            }

            final Region region = new Region(regionX, regionZ, size);
            region.used = ++clock;

            final Region[] before = regions.clone();
            Arrays.sort(before, (a, b) -> Long.compare(b.used, a.used));

            final int kept = Math.min(before.length, capacity - 1);
            final Region[] after = Arrays.copyOf(before, kept + 1);
            after[kept] = region;
            regions = after;

            BUILDER.execute(() -> simulate(region));

            return region;
        }
    }

    private void simulate(final Region region) {
        try {
            if (endless != null) {
                final World world = endless.window(region.regionX, region.regionZ);
                region.plans = new PlanCache(world.planner, WINDOW_PLANS);
                region.world = world;
                region.pending.complete(region);

                return;
            }

            final Settings local = settings.copy();
            if (turned(region.regionZ)) {
                local.temperatureNorth = settings.temperatureSouth;
                local.temperatureSouth = settings.temperatureNorth;
            }

            final World world = World.create(seedOf(region.regionX, region.regionZ), local, progress);
            region.plans = new PlanCache(world.planner, PLANS);
            region.world = world;
            region.pending.complete(region);
        } catch (final Throwable failure) {
            region.pending.completeExceptionally(failure);
        }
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
