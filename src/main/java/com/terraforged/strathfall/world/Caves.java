package com.terraforged.strathfall.world;

import java.util.concurrent.ConcurrentHashMap;

import java.util.ArrayList;
import java.util.List;

/**
 * Natural caves: a network of winding tubes through the rock, a pure function of the seed and the block position,
 * so any section can carve its share without the others. See docs/caves.md.
 */
public final class Caves {
    /**
     * Each level's nodes lie at the centres of the triangles of a triangular lattice, whose rows are ROW of a cell's
     * width apart, each shifted half a cell from the one before. So each node has three neighbours across, as in a
     * honeycomb, and tunnels fork rather than cross. Every node is moved from its centre by up to half of JITTER of
     * a cell either way.
     */
    private static final double ROW = Math.sqrt(3.0) / 2.0;
    private static final double JITTER = 0.35;
    private static final int UP = 0;
    private static final int DOWN = 1;
    /** Share of the triangles of each level's lattice that hold a node, at CaveDensity 1. */
    private static final double NODE_SHARE = 0.6;
    /** Chance that a node in the bottom row of a level is joined to the nearest node of the level below. */
    private static final double LINK_DOWN = 0.5;
    /** The levels meet this far under sea level, and the high level begins this share of the relief above it. */
    private static final int DEEP_TOP = 50;
    private static final double HIGH_SHARE = 0.1;
    /** The narrowest and widest a tube may be, its own share and its swelling taken together. */
    private static final double MIN_RADIUS = 3.0;
    private static final double MAX_RADIUS = 24.0;
    /** How far a tube swells and pinches along its length, as a share of its radius, and over what distance. */
    private static final double SWELL = 0.3;
    private static final double SWELL_LENGTH = 22.0;
    /** How far a tube bends from its straight line, and over what distance. */
    private static final double BEND = 11.0;
    private static final double BEND_LENGTH = 48.0;
    /**
     * Blocks of rock a cave keeps over it, from the lowest ground within reach; more where water, ice or lava lies
     * within reach. A tube also narrows over the last NARROWING blocks under that limit, so it rounds off rather
     * than ending in a flat roof.
     */
    public static final int COVER = 5;
    public static final int WET_COVER = 10;
    public static final double NARROWING = 14.0;
    /**
     * Shaft volcanoes: the radius of the shaft down from the crater, how far under the summit its first cavern lies, the least radius of a
     * cavern, the radius of the tubes between them, the share of a cavern's radius its pool lies under its middle,
     * and how thick the rock round a pool is that no other cave cuts.
     */
    private static final double VENT_RADIUS = 3.5;
    private static final double SHAFT_DROP = 80.0;
    private static final double CAVERN_RADIUS = 22.0;
    private static final double LINK_RADIUS = 4.5;
    private static final double POOL_SHARE = 0.35;
    private static final double LINING = 1.5;
    /**
     * A cavern's nave: how far it runs to either side of its middle and its radius, as shares of the cavern's size;
     * how far its bays stand to either side of it. An island's radius at its top, how much wider it grows each block
     * down, and the radius and depth of the well of water let into its top.
     */
    private static final double NAVE_LENGTH = 0.85;
    private static final double NAVE_SHARE = 0.6;
    private static final double BAY_OFFSET = 0.5;
    private static final double ISLAND_RADIUS = 4.5;
    private static final double ISLAND_SPREAD = 0.15;
    private static final double WELL_RADIUS = 2.5;
    private static final int WELL_DEPTH = 3;
    /** Vanilla's lava line in its caves, and the height of the deep band it lies in, from its floor to 50. */
    private static final double VANILLA_FLOOD = 24.0;
    private static final double VANILLA_DEEP_BAND = 50.0;
    /** How much a tube narrows each whole block under the cover limit; none from NARROWING down. */
    private static final double[] NARROWED = new double[(int) NARROWING];

    static {
        for (int under = 0; under < NARROWED.length; under++) {
            NARROWED[under] = 0.45 + 0.55 * Noise.smoothstep(0.0, NARROWING, under);
        }
    }
    /** How far around a column the ground is looked at for its cover limit. */
    public static final int REACH = 9;
    /** Blocks a cave keeps from a dungeon's pieces and a structure's. */
    public static final int KEEP_OUT = 4;
    /** Caves in an area about this wide share one style of decoration, its edges warped by up to STYLE_WARP. */
    private static final double STYLE_AREA = 128.0;
    private static final double STYLE_WARP = 48.0;
    /** Caves in an area about this wide share one kind of cave on each level, its edges warped by up to REGION_WARP. */
    private static final double REGION_AREA = 384.0;
    private static final double REGION_WARP = 128.0;
    /** Entrances: the radius of an adit's tube, and of a decline's, which is wider so it shows from a distance. */
    private static final double MOUTH_RADIUS = 3.2;
    private static final double SHAFT_RADIUS = 4.0;
    private static final double ADIT_LENGTH = 36.0;
    /**
     * A decline runs this far into level ground, falling WALKABLE blocks for every block across, a slope a player
     * can walk down and back up; no way on from an entrance into the network falls more steeply.
     */
    private static final double DECLINE_LENGTH = 40.0;
    private static final double WALKABLE = 0.6;
    /** The way on from an entrance reaches this far across at most, to the nearest of this many nodes that will do. */
    private static final double MAX_CONNECT = 160.0;
    private static final int CONNECT_TRIES = 48;
    /** Share of the network's bend an entrance's mouth takes at its opening, easing to none at its inner end. */
    private static final double MOUTH_BEND = 0.5;
    /** How far beyond its mouth tube an entrance's mouth may open the ground, sideways, at most. */
    private static final double MOUTH_REACH = MAX_RADIUS * (1.0 + SWELL) + BEND + 2.0;
    private static final int NO_WAY = Integer.MIN_VALUE;
    /** Share of the entrance grid's cells that hold an entrance. */
    private static final double ENTRANCE_SHARE = 1.0;
    /**
     * Entrances are mostly adits: a cell tries ENTRANCE_TRIES spots for ground of at least FACE_SLOPE, in blocks per
     * block, to drive one into; where it finds none, it takes a decline on the first usable spot as often as the
     * settings say.
     */
    private static final int ENTRANCE_TRIES = 12;
    private static final double FACE_SLOPE = 0.55;
    private static final int SALT = 0x6ca7e5;

    private final int seed;
    private final Settings settings;
    private final Terrain terrain;
    private final Structures structures;
    private final double nodeShare;
    /** The levels of the network, from the highest down. */
    private final Level[] levels;
    /** No cell lies at the key the map reserves as its empty marker, cell (-2147483648, 0). */
    private final ConcurrentHashMap<Long, Entrance> entrances =
            new ConcurrentHashMap<>();
    private final MacroMap map;
    private volatile Lava lava;
    private final ThreadLocal<Terrain.Column> column = ThreadLocal.withInitial(Terrain.Column::new);

    /**
     * A tube from one point to another, its radius going from one end's to the other's. It bends with the network
     * by {@code bendFrom} of the network's own bend at its first end, going to {@code bendTo} at its second, so the
     * tubes of an entrance meet each other and the network where they join. {@code key} names the node whose theme
     * decorates it, and (siteX, siteY, siteZ) is where that node lies, alike for every tube of a key: the kind of
     * cave it is chosen there.
     */
    public record Tube(double ax, double ay, double az, double bx, double by, double bz, double ra, double rb,
                       boolean entrance, double bendFrom, double bendTo, int key, double siteX, double siteY,
                       double siteZ) {
        /** A tube named by the node at its first end. */
        Tube(final double ax, final double ay, final double az, final double bx, final double by, final double bz,
             final double ra, final double rb, final boolean entrance, final double bendFrom, final double bendTo,
             final int key) {
            this(ax, ay, az, bx, by, bz, ra, rb, entrance, bendFrom, bendTo, key, ax, ay, az);
        }

        private double margin() {
            return Math.max(ra, rb) * (1.0 + SWELL) + BEND * Math.max(bendFrom, bendTo);
        }

        double minX() {
            return Math.min(ax, bx) - margin();
        }

        double maxX() {
            return Math.max(ax, bx) + margin();
        }

        double minY() {
            return Math.min(ay, by) - margin();
        }

        double maxY() {
            return Math.max(ay, by) + margin();
        }

        double minZ() {
            return Math.min(az, bz) - margin();
        }

        double maxZ() {
            return Math.max(az, bz) + margin();
        }
    }

    /**
     * A way in from the surface: the tubes from outside the ground down to the network, and the point where they
     * meet the ground, round which nothing is planted.
     */
    public record Entrance(int x, int z, int ground, List<Tube> tubes) {
        static final Entrance NONE = new Entrance(0, 0, 0, List.of());
    }

    public Caves(final int seed, final Settings settings, final Terrain terrain, final Structures structures,
                 final MacroMap map) {
        this.seed = seed;
        this.map = map;
        this.settings = settings;
        this.terrain = terrain;
        this.structures = structures;
        this.nodeShare = NODE_SHARE * Math.min(1.6, settings.caveDensity);

        // High in the terrain, short narrow runs between many junctions; lower down, longer and wider ones; the
        // deepest carries on below the world's bottom.
        final int deepTop = settings.seaLevel - DEEP_TOP;
        final int highBottom = settings.seaLevel + (int) Math.round(HIGH_SHARE * settings.relief());
        this.levels = new Level[]{
                Level.of(30, 10, highBottom, Integer.MAX_VALUE / 2, 4, 0.95, 0.1, 307),
                Level.of(50, 11, deepTop, highBottom, 5, 0.9, 0.1, 311),
                Level.of(100, 20, Integer.MIN_VALUE / 2, deepTop, 9, 0.85, 0.2, 313),
        };
    }

    /**
     * One level of the network: a band of heights with a lattice of its own, whose cells are {@code width} across
     * and {@code height} tall, each of its rows of cells wholly within the band. A tube joins a node to its
     * neighbour across a side with chance {@code across}, and to the one above with chance {@code up}; its radius is
     * about {@code radius}.
     */
    private record Level(int width, int height, int minRow, int maxRow, double radius, double across, double up,
                         int salt) {
        /** A level over the band of heights from {@code bottom} up to {@code top}, in the rows wholly inside it. */
        static Level of(final int width, final int height, final int bottom, final int top, final double radius,
                        final double across, final double up, final int salt) {
            final int minRow = bottom <= Integer.MIN_VALUE / 2 ? Integer.MIN_VALUE / 4
                    : Math.floorDiv(bottom + height - 1, height);
            final int maxRow = top >= Integer.MAX_VALUE / 2 ? Integer.MAX_VALUE / 4 : Math.floorDiv(top, height) - 1;
            return new Level(width, height, minRow, maxRow, radius, across, up, salt);
        }

        double reach() {
            return MAX_RADIUS * (1.0 + SWELL) + BEND;
        }
    }

    public boolean enabled() {
        return settings.caveDensity > 0.0;
    }

    /**
     * What the caves are at every height of one chunk's columns, which each section of the chunk carves its share
     * of: the cover limits, as {@link #limits} gives them; each column's {@link #bend}, indexed as
     * {@link ChunkPlan#index}, or null where no tube reaches the chunk; and the tubes that may reach the chunk's
     * columns between two heights, in the order {@link #tubes} gives them.
     */
    public record Column(int[] limits, double[] bendX, double[] bendY, double[] bendZ, double[] swell,
                         List<Tube> tubes, int flood, long[] dams) {
        /** True where a column holds back its neighbour's fluid: no cave is carved in it up to the flood's top. */
        boolean dam(final int index) {
            return dams != null && (dams[index >>> 6] & (1L << index)) != 0;
        }
    }

    /**
     * The highest Y the lowest caves are flooded to: vanilla's lava line, y 24, at the same depth in the deep band
     * as vanilla's is in its own.
     */
    public int floodTop() {
        if (settings.caveFlood != Integer.MIN_VALUE) return settings.caveFlood;

        final int band = settings.seaLevel - DEEP_TOP - settings.bottom;
        return settings.bottom + (int) Math.round(VANILLA_FLOOD * band / VANILLA_DEEP_BAND);
    }

    /**
     * The caves of the middle chunk of {@code around}, for the tubes that may reach its columns, grown by
     * {@code reach} to every side, between two heights; with the fluid the chunk's lowest caves are flooded with
     * (0 for none) and its dam columns, a bit each in {@link ChunkPlan#index} order (null for none).
     */
    public Column column(final ChunkPlan[] around, final int minY, final int maxY, final int reach, final int flood,
                         final long[] dams) {
        final ChunkPlan plan = around[4];
        final int size = ChunkPlan.SIZE;
        final int minX = plan.chunkX * size;
        final int minZ = plan.chunkZ * size;
        final int[] limits = new int[ChunkPlan.AREA];
        limits(around, limits);
        final List<Tube> tubes = tubes(minX - reach, minY, minZ - reach, minX + size - 1 + reach, maxY,
                minZ + size - 1 + reach);
        if (tubes.isEmpty()) return new Column(limits, null, null, null, null, List.of(), flood, dams);

        final double[] shape = new double[4];
        final double[] bendX = new double[ChunkPlan.AREA];
        final double[] bendY = new double[ChunkPlan.AREA];
        final double[] bendZ = new double[ChunkPlan.AREA];
        final double[] swell = new double[ChunkPlan.AREA];
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                final int index = ChunkPlan.index(x, z);
                bend(minX + x, minZ + z, shape);
                bendX[index] = shape[0];
                bendY[index] = shape[1];
                bendZ[index] = shape[2];
                swell[index] = shape[3];
            }
        }

        return new Column(limits, bendX, bendY, bendZ, swell, List.copyOf(tubes), flood, dams);
    }

    /**
     * For each column of a 32x32 area, the highest Y a cave may reach without opening onto the surface: COVER
     * under the lowest ground within REACH of it, or WET_COVER under it where any of that ground holds water, ice
     * or lava.
     *
     * @param around the plans of the chunk and the eight round it, row by row from -x -z
     * @param out    the limits, indexed as {@link ChunkPlan#index}
     */
    public static void limits(final ChunkPlan[] around, final int[] out) {
        // 1. The ground and wetness of the area and a margin of REACH round it, from whichever plan holds each.
        final int span = ChunkPlan.SIZE + 2 * REACH;
        final int[] low = new int[span * span];
        final boolean[] wet = new boolean[span * span];
        for (int j = 0; j < span; j++) {
            for (int i = 0; i < span; i++) {
                final int x = i - REACH;
                final int z = j - REACH;
                final int cx = Math.floorDiv(x, ChunkPlan.SIZE);
                final int cz = Math.floorDiv(z, ChunkPlan.SIZE);
                final ChunkPlan plan = around[(cz + 1) * 3 + cx + 1];
                final int index = ChunkPlan.index(x - cx * ChunkPlan.SIZE, z - cz * ChunkPlan.SIZE);
                low[j * span + i] = plan.ground[index];
                wet[j * span + i] = plan.water[index] != Terrain.NO_WATER || plan.lava[index] != Terrain.NO_WATER
                        || plan.iceAbove[index] > 0 || plan.iceBelow[index] > 0;
            }
        }

        // 2. The lowest and the wettest within reach, along rows and then along columns.
        final int[] rowLow = new int[span * ChunkPlan.SIZE];
        final boolean[] rowWet = new boolean[span * ChunkPlan.SIZE];
        for (int j = 0; j < span; j++) {
            for (int x = 0; x < ChunkPlan.SIZE; x++) {
                int least = Integer.MAX_VALUE;
                boolean any = false;
                for (int i = x; i <= x + 2 * REACH; i++) {
                    least = Math.min(least, low[j * span + i]);
                    any |= wet[j * span + i];
                }
                rowLow[j * ChunkPlan.SIZE + x] = least;
                rowWet[j * ChunkPlan.SIZE + x] = any;
            }
        }

        for (int z = 0; z < ChunkPlan.SIZE; z++) {
            for (int x = 0; x < ChunkPlan.SIZE; x++) {
                int least = Integer.MAX_VALUE;
                boolean any = false;
                for (int j = z; j <= z + 2 * REACH; j++) {
                    least = Math.min(least, rowLow[j * ChunkPlan.SIZE + x]);
                    any |= rowWet[j * ChunkPlan.SIZE + x];
                }
                out[ChunkPlan.index(x, z)] = least - (any ? WET_COVER : COVER);
            }
        }
    }

    /**
     * The tubes that may reach a box: the network's, level by level, and the entrances'.
     */
    public List<Tube> tubes(final int minX, final int minY, final int minZ, final int maxX, final int maxY,
                            final int maxZ) {
        final List<Tube> found = network(minX, minY, minZ, maxX, maxY, maxZ);
        if (!enabled()) return found;

        entrances(minX, minY, minZ, maxX, maxY, maxZ, found);
        for (final Tube tube : lava().tubes()) {
            if (tube.maxX() < minX || tube.minX() > maxX + 1 || tube.maxY() < minY || tube.minY() > maxY + 1
                    || tube.maxZ() < minZ || tube.minZ() > maxZ + 1) {
                continue;
            }

            found.add(tube);
        }

        return found;
    }

    /** A capsule of a cavern, from {@code a} to {@code b}, of radius {@code r}. */
    public record Lobe(double ax, double ay, double az, double bx, double by, double bz, double r) {
        /** How far a block's middle lies from the capsule's line, squared. */
        double reach(final int x, final int y, final int z) {
            final double dx = bx - ax;
            final double dy = by - ay;
            final double dz = bz - az;
            final double px = x + 0.5 - ax;
            final double py = y + 0.5 - ay;
            final double pz = z + 0.5 - az;
            final double t = Noise.clamp((px * dx + py * dy + pz * dz) / Math.max(1e-9, dx * dx + dy * dy + dz * dz),
                    0.0, 1.0);
            final double ex = px - t * dx;
            final double ey = py - t * dy;
            final double ez = pz - t * dz;
            return ex * ex + ey * ey + ez * ez;
        }
    }

    /** A spike of rock left standing in a cavern: a cone from a base of radius {@code r} at {@code base} to a tip. */
    public record Spike(double x, double z, double base, double tip, double r) {
        boolean holds(final int bx, final int by, final int bz) {
            final double y = by + 0.5;
            final double share = (y - base) / (tip - base);
            if (share < 0.0 || share > 1.0) return false;

            final double radius = r * (1.0 - share);
            final double dx = bx + 0.5 - x;
            final double dz = bz + 0.5 - z;
            return dx * dx + dz * dz < radius * radius;
        }
    }

    /**
     * A cavern under a volcano: lobes of rock carved out, spikes of rock left standing in them, and a pool of lava in
     * every block of them at {@code level} or under it. Some hold an island of rock standing out of the lava, a
     * little pool of water let into its top. The rock round the lava, LINING thick, is never carved under its
     * level, so nothing opens beside the lava for it to flow into.
     */
    public record Pool(List<Lobe> lobes, List<Spike> spikes, int level, double x, double z, double island,
                       int islandTop, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        /** True for a block of the lava. */
        public boolean holds(final int bx, final int by, final int bz) {
            return by <= level && inside(bx, by, bz, 0.0) && !solid(bx, by, bz);
        }

        /** True for a block of the water let into the island's top. */
        public boolean watered(final int bx, final int by, final int bz) {
            return island > 0.0 && by <= islandTop && by > islandTop - WELL_DEPTH && near(bx, bz, WELL_RADIUS);
        }

        /** True for a block of rock left standing in the cavern: a spike, or the island but for its well. */
        public boolean solid(final int bx, final int by, final int bz) {
            if (bx < minX || bx > maxX || bz < minZ || bz > maxZ) return false;

            if (island > 0.0 && by <= islandTop && !watered(bx, by, bz)
                    && near(bx, bz, island + ISLAND_SPREAD * (islandTop - by))) {
                return true;
            }
            for (final Spike spike : spikes) {
                if (spike.holds(bx, by, bz)) return true;
            }

            return false;
        }

        /** True for a block of the rock round the lava. */
        boolean lines(final int bx, final int by, final int bz) {
            return by <= level && !inside(bx, by, bz, 0.0) && inside(bx, by, bz, LINING);
        }

        private boolean inside(final int bx, final int by, final int bz, final double margin) {
            for (final Lobe lobe : lobes) {
                final double r = lobe.r() + margin;
                if (lobe.reach(bx, by, bz) < r * r) return true;
            }

            return false;
        }

        private boolean near(final int bx, final int bz, final double radius) {
            final double dx = bx + 0.5 - x;
            final double dz = bz + 0.5 - z;
            return dx * dx + dz * dz < radius * radius;
        }

        boolean meets(final int x0, final int y0, final int z0, final int x1, final int y1, final int z1) {
            return maxX >= x0 && minX <= x1 && maxY >= y0 && minY <= y1 && maxZ >= z0 && minZ <= z1;
        }
    }

    private record Lava(List<Tube> tubes, List<Pool> pools) {
        static final Lava NONE = new Lava(List.of(), List.of());
    }

    /** The caverns under volcanoes that may reach a box, or whose lava's lining may. */
    public List<Pool> pools(final int minX, final int minY, final int minZ, final int maxX, final int maxY,
                            final int maxZ) {
        if (!enabled()) return List.of();

        List<Pool> found = List.of();
        for (final Pool pool : lava().pools()) {
            if (!pool.meets(minX, minY, minZ, maxX, maxY, maxZ)) continue;

            if (found.isEmpty()) {
                found = new ArrayList<>();
            }
            found.add(pool);
        }

        return found;
    }

    private static boolean lined(final List<Pool> pools, final int x, final int y, final int z) {
        for (final Pool pool : pools) {
            if (pool.lines(x, y, z) || pool.solid(x, y, z)) return true;
        }

        return false;
    }

    /** Every shaft volcano's tubes and caverns, worked out on first use; any racing thread works out the same. */
    private Lava lava() {
        final Lava known = lava;
        if (known != null) return known;

        final List<Tube> tubes = new ArrayList<>();
        final List<Pool> pools = new ArrayList<>();
        for (final MacroMap.Volcano volcano : map.volcanoes) {
            final Lava own = shaft(volcano);
            tubes.addAll(own.tubes());
            pools.addAll(own.pools());
        }

        final Lava all = new Lava(List.copyOf(tubes), List.copyOf(pools));
        lava = all;
        return all;
    }

    /**
     * The way down a shaft volcano: a shaft from its summit down to a chain of caverns, each lower and further out
     * than the one before and joined to it by a tube, each with a pool of lava over its floor. The first has an
     * island under the shaft, with a well of water in its top to break a fall down it. The caverns keep well above
     * the flooded caves and well under the cone.
     */
    private Lava shaft(final MacroMap.Volcano volcano) {
        if (!volcano.shaft()) return Lava.NONE;

        final int salt = volcano.seed();
        final double summit = settings.seaLevel + volcano.top();
        final int lowest = floodTop() + 12;
        final List<Tube> tubes = new ArrayList<>();
        final List<Pool> pools = new ArrayList<>();
        final int key = Noise.hash(seed + SALT + 41, salt, 0);

        double r = CAVERN_RADIUS + 10.0 * Noise.hash01(salt, 2, 0);
        double x = volcano.x();
        double z = volcano.z();
        double y = Math.max(summit - SHAFT_DROP - 25.0 * Noise.hash01(salt, 1, 0), lowest + r);
        tubes.add(new Tube(volcano.x() + 0.5, summit + 4.0, volcano.z() + 0.5, x, y, z, VENT_RADIUS,
                VENT_RADIUS + 0.5, true, 0.0, 0.0, key, x, y, z));
        final double[] site = {x, y, z};

        final int caverns = 2 + (Noise.hash01(salt, 3, 0) < 0.5 ? 1 : 0);
        for (int n = 0; n < caverns; n++) {
            pools.add(cavern(salt + 977 * n, x, y, z, r, n == 0 || Noise.hash01(salt, 60 + n, 0) < 0.5, key, site,
                    tubes));
            if (n + 1 == caverns) break;

            // The next, lower and further out, and the tube between their middles.
            final double away = 2.0 * Math.PI * Noise.hash01(salt, 20 + n, 0);
            final double across = 1.8 * r + 20.0 + 20.0 * Noise.hash01(salt, 30 + n, 0);
            final double next = CAVERN_RADIUS + 10.0 * Noise.hash01(salt, 40 + n, 0);
            final double nx = x + Math.cos(away) * across;
            final double nz = z + Math.sin(away) * across;
            final double ny = Math.max(lowest + next, y - 15.0 - 20.0 * Noise.hash01(salt, 50 + n, 0));
            tubes.add(new Tube(x, y, z, nx, ny, nz, LINK_RADIUS, LINK_RADIUS, false, 0.0, 0.0, key, site[0], site[1],
                    site[2]));
            x = nx;
            y = ny;
            z = nz;
            r = next;
        }

        return new Lava(List.copyOf(tubes), List.copyOf(pools));
    }

    /**
     * One cavern about (x, y, z), {@code r} its size: a nave lying across, and bays along it, each a pointed arch of
     * two lobes leaning in from its walls, so its roof is vaulted bay by bay with ribs of rock between; spikes of
     * rock hanging from the vaults
     * and rising out of the lava; and, where {@code island}, an island under its middle. Its lobes are added to
     * {@code tubes}.
     */
    private Pool cavern(final int salt, final double x, final double y, final double z, final double r,
                        final boolean island, final int key, final double[] site, final List<Tube> tubes) {
        // 1. The nave and its bays.
        final double turn = 2.0 * Math.PI * Noise.hash01(salt, 10, 0);
        final double ux = Math.cos(turn);
        final double uz = Math.sin(turn);
        final double half = NAVE_LENGTH * r;
        final double nave = NAVE_SHARE * r;
        final List<Lobe> lobes = new ArrayList<>();
        lobes.add(new Lobe(x - ux * half, y, z - uz * half, x + ux * half, y, z + uz * half, nave));
        // Each bay is a pointed arch: two lobes leaning in from either wall to meet at a peak over the nave.
        final int bays = 3 + (int) (3.0 * Noise.hash01(salt, 11, 0));
        for (int b = 0; b < bays; b++) {
            final double along = -half + 2.0 * half * (b + 0.5) / bays;
            final double cx = x + ux * along;
            final double cz = z + uz * along;
            final double radius = (0.24 + 0.08 * Noise.hash01(salt, 12 + b, 0)) * r;
            final double peak = y + (0.85 + 0.35 * Noise.hash01(salt, 20 + b, 0)) * r;
            for (final double side : new double[]{-BAY_OFFSET * r, BAY_OFFSET * r}) {
                lobes.add(new Lobe(cx - uz * side, y - 0.1 * r, cz + ux * side, cx, peak - radius, cz, radius));
            }
        }
        for (final Lobe lobe : lobes) {
            tubes.add(new Tube(lobe.ax(), lobe.ay(), lobe.az(), lobe.bx(), lobe.by(), lobe.bz(), lobe.r(), lobe.r(),
                    false, 0.0, 0.0, key, site[0], site[1], site[2]));
        }

        // 2. The lava over its floor, and the island under its middle.
        final int level = (int) Math.floor(y - POOL_SHARE * r - 1.0);
        final double islandRadius = island ? ISLAND_RADIUS + 2.0 * Noise.hash01(salt, 30, 0) : 0.0;
        final int islandTop = level + 3 + (int) (3.0 * Noise.hash01(salt, 31, 0));

        // 3. Spikes hanging from the vaults' ridges, down into the cavern, and rising out of the lava, clear of the
        // island and the way down.
        final List<Spike> spikes = new ArrayList<>();
        final int count = 18 + (int) (14.0 * Noise.hash01(salt, 40, 0));
        for (int s = 0; s < count; s++) {
            final boolean hanging = s % 3 != 0;
            final double along = (2.0 * Noise.hash01(salt, 41 + 3 * s, 0) - 1.0) * half;
            final double side = (2.0 * Noise.hash01(salt, 42 + 3 * s, 0) - 1.0) * nave * (hanging ? 0.35 : 0.85);
            final double sx = x + ux * along - uz * side;
            final double sz = z + uz * along + ux * side;
            if (Math.hypot(sx - x, sz - z) < islandRadius + VENT_RADIUS + 4.0) continue;

            final double size = Noise.hash01(salt, 43 + 3 * s, 0);
            if (hanging) {
                spikes.add(new Spike(sx, sz, y + 1.25 * r, y + (0.75 - 0.35 * size) * r, 2.5 + 2.5 * size));
            } else {
                spikes.add(new Spike(sx, sz, level - 2.0, level + (0.2 + 0.4 * size) * r, 2.5 + 2.0 * size));
            }
        }

        // 4. The box it all lies in, its lining and the roots of its spikes included.
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        double maxZ = -Double.MAX_VALUE;
        for (final Lobe lobe : lobes) {
            final double room = lobe.r() + LINING + 1.0;
            minX = Math.min(minX, Math.min(lobe.ax(), lobe.bx()) - room);
            minY = Math.min(minY, Math.min(lobe.ay(), lobe.by()) - room);
            minZ = Math.min(minZ, Math.min(lobe.az(), lobe.bz()) - room);
            maxX = Math.max(maxX, Math.max(lobe.ax(), lobe.bx()) + room);
            maxY = Math.max(maxY, Math.max(lobe.ay(), lobe.by()) + room);
            maxZ = Math.max(maxZ, Math.max(lobe.az(), lobe.bz()) + room);
        }

        return new Pool(List.copyOf(lobes), List.copyOf(spikes), level, x, z, islandRadius, islandTop,
                (int) Math.floor(minX), (int) Math.floor(minY), (int) Math.floor(minZ), (int) Math.ceil(maxX),
                (int) Math.ceil(maxY), (int) Math.ceil(maxZ));
    }

    /** Adds to {@code found} the tubes of the entrances that may reach a box. */
    private void entrances(final int minX, final int minY, final int minZ, final int maxX, final int maxY,
                           final int maxZ, final List<Tube> found) {
        final int spacing = settings.caveEntranceSpacing;
        if (spacing > 0) {
            final int far = (int) (Math.max(ADIT_LENGTH, DECLINE_LENGTH) + MAX_CONNECT + MAX_RADIUS + 8.0);
            for (int cz = Math.floorDiv(minZ - far, spacing); cz <= Math.floorDiv(maxZ + far, spacing); cz++) {
                for (int cx = Math.floorDiv(minX - far, spacing); cx <= Math.floorDiv(maxX + far, spacing); cx++) {
                    for (final Tube tube : entrance(cx, cz).tubes) {
                        if (tube.maxX() < minX || tube.minX() > maxX + 1 || tube.maxY() < minY
                                || tube.minY() > maxY + 1 || tube.maxZ() < minZ || tube.minZ() > maxZ + 1) {
                            continue;
                        }

                        found.add(tube);
                    }
                }
            }
        }
    }

    /**
     * Those of the tubes {@link #tubes} found for a box that may reach a box within it, in the same order, just as
     * {@link #tubes} would give them for the smaller box.
     */
    public static List<Tube> reaching(final List<Tube> tubes, final int minX, final int minY, final int minZ,
                                      final int maxX, final int maxY, final int maxZ) {
        final List<Tube> found = new ArrayList<>();
        for (final Tube tube : tubes) {
            if (tube.maxX() < minX || tube.minX() > maxX + 1 || tube.maxY() < minY || tube.minY() > maxY + 1
                    || tube.maxZ() < minZ || tube.minZ() > maxZ + 1) {
                continue;
            }

            found.add(tube);
        }

        return found;
    }

    /** The tubes of the network alone that may reach a box, without the entrances'. */
    private List<Tube> network(final int minX, final int minY, final int minZ, final int maxX, final int maxY,
                               final int maxZ) {
        final List<Tube> found = new ArrayList<>();
        if (!enabled()) return found;

        // 1. Each level: a tube runs from the node of an upward triangle to each of the three downward ones that
        // share its sides, and from any node to the one above it, so the cells to look in reach a cell further
        // round than the box does. A node of a level's bottom row may also run down to the level below, as far as a
        // couple of that level's cells away, so that row alone is looked at that much further round.
        final int[] box = {minX, minY, minZ, maxX, maxY, maxZ};
        final double[] a = new double[4];
        final double[] b = new double[4];
        for (int level = 0; level < levels.length; level++) {
            final Level at = levels[level];
            final Level below = level + 1 < levels.length ? levels[level + 1] : null;
            final int reach = (int) Math.ceil(at.reach());
            final int down = below == null ? 0 : 2 * below.width + (int) Math.ceil(below.reach());
            final int minJ = Math.max(at.minRow, Math.floorDiv(minY - reach, at.height) - 1);
            final int maxJ = Math.min(at.maxRow, Math.floorDiv(maxY + reach + down, at.height));
            final int maxNear = Math.floorDiv(maxY + reach, at.height);
            final double rowStep = at.width * ROW;
            for (int j = minJ; j <= maxJ; j++) {
                final boolean linksDown = below != null && j == at.minRow;
                if (!linksDown && j > maxNear) continue;

                // 2. The cells round the box, and for the bottom row the wider ring its runs down come from; the
                // runs across and up of that ring's outer cells are out of reach.
                final int far = linksDown ? down : 0;
                final boolean nearRow = j <= maxNear;
                final int minK = (int) Math.floor((minZ - reach - far) / rowStep) - 2;
                final int maxK = (int) Math.floor((maxZ + reach + far) / rowStep) + 1;
                final int minNearK = (int) Math.floor((minZ - reach) / rowStep) - 2;
                final int maxNearK = (int) Math.floor((maxZ + reach) / rowStep) + 1;
                for (int k = minK; k <= maxK; k++) {
                    final int minI = (int) Math.floor((double) (minX - reach - far) / at.width - 0.5 * k) - 2;
                    final int maxI = (int) Math.floor((double) (maxX + reach + far) / at.width - 0.5 * k) + 1;
                    final int minNearI = (int) Math.floor((double) (minX - reach) / at.width - 0.5 * k) - 2;
                    final int maxNearI = (int) Math.floor((double) (maxX + reach) / at.width - 0.5 * k) + 1;
                    for (int i = minI; i <= maxI; i++) {
                        final boolean near = nearRow && k >= minNearK && k <= maxNearK && i >= minNearI
                                && i <= maxNearI;
                        for (int side = UP; side <= DOWN; side++) {
                            if (!node(at, i, j, k, side, a)) continue;

                            // 3. Its runs, each kept if it reaches the box; the node's key is worked out once.
                            int key = NO_WAY;
                            if (near && side == UP) {
                                key = add(joins(at, i, j, k, UP, i, j, k, DOWN, at.across, 1, b), a, b, box, key, found);
                                key = add(joins(at, i, j, k, UP, i, j, k - 1, DOWN, at.across, 2, b), a, b, box, key,
                                        found);
                                key = add(joins(at, i, j, k, UP, i - 1, j, k, DOWN, at.across, 4, b), a, b, box, key,
                                        found);
                            }
                            if (near && j < at.maxRow) {
                                key = add(joins(at, i, j, k, side, i, j + 1, k, side, at.up, 3, b), a, b, box, key,
                                        found);
                            }
                            if (linksDown && mayReachDown(a, below, box)
                                    && Noise.hash01(cellSalt(at, j, side) + 44, i, k) < LINK_DOWN
                                    && nearestIn(below, a[0], below.maxRow * (double) below.height, a[2], b)) {
                                add(true, a, b, box, key, found);
                            }
                        }
                    }
                }
            }
        }

        return found;
    }

    /**
     * True when a node of a level is joined to its neighbour across a side or above with the chance given, and the
     * neighbour is there: its position and radius into {@code b}.
     */
    private boolean joins(final Level level, final int i, final int j, final int k, final int side, final int ni,
                          final int nj, final int nk, final int nside, final double chance, final int way,
                          final double[] b) {
        return Noise.hash01(cellSalt(level, j, side) + 11 * way, i, k) < chance && node(level, ni, nj, nk, nside, b);
    }

    /**
     * Adds the tube from node {@code a} to node {@code b} if they are joined and it reaches the box, naming it by
     * {@code a}'s key, worked out now unless {@code key} already holds it. Returns the key as it then stands.
     */
    private int add(final boolean joined, final double[] a, final double[] b, final int[] box, final int key,
                    final List<Tube> found) {
        if (!joined || !reaches(a, b, box)) return key;

        final int named = key == NO_WAY ? key(a) : key;
        found.add(new Tube(a[0], a[1], a[2], b[0], b[1], b[2], a[3], b[3], false, 1.0, 1.0, named));
        return named;
    }

    /**
     * False when no run down from node {@code a} to the level below could reach the box: the node it runs to lies
     * within the two top rows of that level and a few of its cells across, which {@link #nearestIn} looks among.
     */
    private static boolean mayReachDown(final double[] a, final Level below, final int[] box) {
        final double margin = MAX_RADIUS * (1.0 + SWELL) + BEND + 1.0;
        final double across = 4.0 * below.width + margin;
        final double bottom = (below.maxRow - 1) * (double) below.height - margin;
        return a[0] + across >= box[0] && a[0] - across <= box[3] + 1 && a[2] + across >= box[2]
                && a[2] - across <= box[5] + 1 && a[1] + margin >= box[1] && bottom <= box[4] + 1;
    }

    /**
     * True when the network's tube between two nodes may reach a box {minX, minY, minZ, maxX, maxY, maxZ}: the
     * bounds of {@link Tube} for a tube that bends fully, worked out before the tube and its key are made.
     */
    private static boolean reaches(final double[] a, final double[] b, final int[] box) {
        final double margin = Math.max(a[3], b[3]) * (1.0 + SWELL) + BEND * 1.0;
        return Math.max(a[0], b[0]) + margin >= box[0] && Math.min(a[0], b[0]) - margin <= box[3] + 1
                && Math.max(a[1], b[1]) + margin >= box[1] && Math.min(a[1], b[1]) - margin <= box[4] + 1
                && Math.max(a[2], b[2]) + margin >= box[2] && Math.min(a[2], b[2]) - margin <= box[5] + 1;
    }

    /**
     * The node at the centre of one of a cell's two triangles, upward or downward, if it holds one: its position and
     * radius, into {@code out}. The upward triangle of cell (i, k) has its corners at lattice points (i, k),
     * (i + 1, k) and (i, k + 1); the downward one at (i + 1, k), (i, k + 1) and (i + 1, k + 1).
     */
    private boolean node(final Level level, final int i, final int j, final int k, final int side,
                         final double[] out) {
        if (j < level.minRow || j > level.maxRow) return false;

        final int salt = cellSalt(level, j, side);
        if (Noise.hash01(salt, i, k) >= nodeShare) return false;

        final double across = side == UP ? 0.5 : 1.0;
        final double along = side == UP ? 1.0 / 3.0 : 2.0 / 3.0;
        out[0] = (i + 0.5 * k + across + JITTER * (Noise.hash01(salt + 1, i, k) - 0.5)) * level.width;
        out[1] = (j + 0.08 + 0.84 * Noise.hash01(salt + 2, i, k)) * level.height;
        out[2] = (k + along + JITTER * (Noise.hash01(salt + 3, i, k) - 0.5)) * level.width * ROW;
        out[3] = Noise.clamp(level.radius * (0.6 + 0.8 * Noise.hash01(salt + 4, i, k)), MIN_RADIUS, MAX_RADIUS);
        return true;
    }

    /**
     * The key of a node, which names the theme of the tubes that start from it: its high half names the area of
     * STYLE_AREA blocks or so the node lies in, whose caves share one style; its low half the node itself, which
     * picks among the style's variants.
     */
    private int key(final double[] node) {
        final double warpX = STYLE_WARP * Noise.simplex(seed + 921, node[0] / STYLE_AREA, node[2] / STYLE_AREA);
        final double warpZ = STYLE_WARP * Noise.simplex(seed + 923, node[0] / STYLE_AREA, node[2] / STYLE_AREA);
        final int area = Noise.hash(seed + 925, (int) Math.floor((node[0] + warpX) / STYLE_AREA),
                (int) Math.floor((node[2] + warpZ) / STYLE_AREA));
        final int own = Noise.hash(seed + 919, (int) Math.floor(node[0]),
                (int) Math.floor(node[1]) * 7919 + (int) Math.floor(node[2]));
        return (area & 0xffff0000) | (own & 0xffff);
    }

    /**
     * Where a tube lies, for choosing what kind of cave it is: the region and level of the node it belongs to, and
     * the country over that node. {@code moisture} is on the scale of {@link MacroMap#moisture}; {@code volcanic}
     * and {@code broadSlope} are the map's own.
     */
    public record Site(int region, int level, float moisture, float volcanic, float broadSlope) {
    }

    /** The site of a tube, alike for every tube of its key. */
    public Site site(final Tube tube) {
        final double x = tube.siteX;
        final double y = tube.siteY;
        final double z = tube.siteZ;
        final double warpX = REGION_WARP * Noise.simplex(seed + 931, x / REGION_AREA, z / REGION_AREA);
        final double warpZ = REGION_WARP * Noise.simplex(seed + 933, x / REGION_AREA, z / REGION_AREA);
        final int region = Noise.hash(seed + 935, (int) Math.floor((x + warpX) / REGION_AREA),
                (int) Math.floor((z + warpZ) / REGION_AREA));
        final double gx = map.gridX(x);
        final double gz = map.gridZ(z);
        return new Site(region, level(y), map.bilinear(map.moisture, gx, gz),
                map.bilinear(map.volcanic, gx, gz), map.bilinear(map.broadSlope, gx, gz));
    }

    /** How many levels the network has, the highest numbered 0. */
    public int levels() {
        return levels.length;
    }

    private int cellSalt(final Level level, final int j, final int side) {
        return Noise.hash(seed + SALT + level.salt, j, 0x5bd1e995) + 97 * side;
    }

    /**
     * Marks the voxels of a column of a section's width that are cave.
     *
     * @param height  how many layers of blocks, from {@code baseY} up, to mark
     * @param column  the caves of the chunk's columns, from {@link #column}
     * @param keepOut boxes no cave may enter, already grown by KEEP_OUT
     * @param out     a bit per voxel, set where it is cave, indexed {@code (y * 32 + z) * 32 + x} from the base
     * @param owners  the key of the tube that made each voxel cave, indexed as {@code out}; or null
     * @param tubes   the tubes that may reach the box, in the order {@link #tubes} gives them; any that miss it are
     *                passed over
     * @return true if any voxel is cave
     */
    public boolean carve(final int baseX, final int baseY, final int baseZ, final int height, final Column column,
                         final List<Structures.Box> keepOut, final long[] out, final int[] owners,
                         final List<Tube> tubes) {
        final int last = ChunkPlan.SIZE - 1;
        return carve(baseX, baseY, baseZ, height, column, keepOut, out, owners, tubes, baseX, baseZ, baseX + last,
                baseZ + last);
    }

    /**
     * The same, for the columns from (clipMinX, clipMinZ) to (clipMaxX, clipMaxZ) alone, which lie within the area:
     * a chunk of a game whose chunks are smaller than a plan carves only its own.
     */
    public boolean carve(final int baseX, final int baseY, final int baseZ, final int height, final Column column,
                         final List<Structures.Box> keepOut, final long[] out, final int[] owners,
                         final List<Tube> tubes, final int clipMinX, final int clipMinZ, final int clipMaxX,
                         final int clipMaxZ) {
        final int size = ChunkPlan.SIZE;
        final int topY = baseY + height - 1;
        if (tubes.isEmpty()) return false;

        // 1. How far each column is pushed, which bends every tube through it alike, and how far tubes swell there.
        final int[] limits = column.limits();
        final double[] bendX = column.bendX();
        final double[] bendY = column.bendY();
        final double[] bendZ = column.bendZ();
        final double[] swell = column.swell();
        final List<Structures.Box> near = new ArrayList<>();
        for (final Structures.Box box : keepOut) {
            if (box.maxX() >= baseX && box.minX() <= baseX + size - 1 && box.maxY() >= baseY && box.minY() <= topY
                    && box.maxZ() >= baseZ && box.minZ() <= baseZ + size - 1) {
                near.add(box);
            }
        }

        boolean any = false;
        final int bottom = settings.bottom + 1;
        final List<Pool> pools = pools(baseX, baseY, baseZ, baseX + size - 1, topY, baseZ + size - 1);
        for (final Tube tube : tubes) {
            final int x0 = Math.max(clipMinX, (int) Math.floor(tube.minX()));
            final int x1 = Math.min(clipMaxX, (int) Math.ceil(tube.maxX()));
            final int y0 = Math.max(Math.max(baseY, bottom), (int) Math.floor(tube.minY()));
            final int y1 = Math.min(topY, (int) Math.ceil(tube.maxY()));
            final int z0 = Math.max(clipMinZ, (int) Math.floor(tube.minZ()));
            final int z1 = Math.min(clipMaxZ, (int) Math.ceil(tube.maxZ()));
            if (x0 > x1 || y0 > y1 || z0 > z1) continue;

            final double dx = tube.bx - tube.ax;
            final double dy = tube.by - tube.ay;
            final double dz = tube.bz - tube.az;
            final double length2 = Math.max(1e-6, dx * dx + dy * dy + dz * dz);

            // 2. Every voxel of the tube's bounds within the box: inside the tube, under the cover limit unless the
            // tube is an entrance's, and out of everything kept out. A tube bends by a share of the network's bend
            // that runs along it from one end to the other.
            //
            // A tube that bends alike all along misses a column whose line, pushed as the tube is there, stays
            // further from the tube's line across the ground than its widest radius: no voxel of it is nearer. Where
            // the column comes nearer, only the part of the tube's length that does so can reach it, and only the
            // heights round that part need looking at.
            final boolean ramp = tube.bendFrom != tube.bendTo;
            final double across2 = Math.max(1e-6, dx * dx + dz * dz);
            final double widest = Math.max(tube.ra, tube.rb) + 0.01;
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    final int col = (z - baseZ) * size + (x - baseX);
                    int low = y0;
                    int high = y1;
                    if (!ramp) {
                        final double cx = x + 0.5 + tube.bendFrom * bendX[col] - tube.ax;
                        final double cz = z + 0.5 + tube.bendFrom * bendZ[col] - tube.az;
                        final double s = Noise.clamp((cx * dx + cz * dz) / across2, 0.0, 1.0);
                        final double fx = cx - s * dx;
                        final double fz = cz - s * dz;
                        final double room = widest * Math.max(1.0, 1.0 + tube.bendFrom * (swell[col] - 1.0));
                        if (fx * fx + fz * fz > room * room) continue;

                        // The share of the length, from t0 to t1, whose line across the ground is within room of
                        // the column; the tube there is within room of heights between its own ends' there.
                        double t0 = 0.0;
                        double t1 = 1.0;
                        if (dx * dx + dz * dz > 1e-6) {
                            final double half = (cx * dx + cz * dz) / across2;
                            final double spread = (cx * cx + cz * cz - room * room) / across2;
                            final double root = Math.sqrt(Math.max(0.0, half * half - spread));
                            t0 = Noise.clamp(half - root - 0.01, 0.0, 1.0);
                            t1 = Noise.clamp(half + root + 0.01, 0.0, 1.0);
                        }
                        final double base = tube.ay - 0.5 - tube.bendFrom * bendY[col];
                        low = Math.max(low, (int) Math.floor(base + Math.min(t0 * dy, t1 * dy) - room) - 1);
                        high = Math.min(high, (int) Math.ceil(base + Math.max(t0 * dy, t1 * dy) + room) + 1);
                    }

                    final int limit = limits[col];
                    if (column.dam(col)) {
                        low = Math.max(low, floodTop() + 1);
                    }
                    for (int y = low; y <= high; y++) {
                        if (!tube.entrance && y > limit) break;

                        final int bit = ((y - baseY) * size + (z - baseZ)) * size + (x - baseX);
                        if ((out[bit >>> 6] & (1L << bit)) != 0) continue;

                        double share = tube.bendFrom;
                        if (ramp) {
                            final double t0 = Noise.clamp(((x + 0.5 - tube.ax) * dx + (y + 0.5 - tube.ay) * dy
                                    + (z + 0.5 - tube.az) * dz) / length2, 0.0, 1.0);
                            share = tube.bendFrom + (tube.bendTo - tube.bendFrom) * t0;
                        }

                        final double px = x + 0.5 + share * bendX[col] - tube.ax;
                        final double py = y + 0.5 + share * bendY[col] - tube.ay;
                        final double pz = z + 0.5 + share * bendZ[col] - tube.az;
                        final double t = Noise.clamp((px * dx + py * dy + pz * dz) / length2, 0.0, 1.0);
                        final double ex = px - t * dx;
                        final double ey = py - t * dy;
                        final double ez = pz - t * dz;
                        double r = (tube.ra + (tube.rb - tube.ra) * t) * (1.0 + share * (swell[col] - 1.0));
                        if (!tube.entrance && limit - y < NARROWED.length) {
                            r *= NARROWED[limit - y];
                        }

                        if (ex * ex + ey * ey + ez * ez >= r * r || kept(near, x, y, z)) continue;
                        if (!pools.isEmpty() && lined(pools, x, y, z)) continue;

                        out[bit >>> 6] |= 1L << bit;
                        if (owners != null) {
                            owners[bit] = tube.key;
                        }
                        any = true;
                    }
                }
            }
        }

        return any;
    }

    /**
     * How far the network is pushed at a column, which bends every tube through it alike, and how far tubes swell or
     * pinch there: {x, y, z, swell} into {@code out}.
     */
    public void bend(final int x, final int z, final double[] out) {
        final double wx = x / BEND_LENGTH;
        final double wz = z / BEND_LENGTH;
        out[0] = BEND * Noise.simplex(seed + SALT + 5, wx, wz);
        out[1] = 0.6 * BEND * Noise.simplex(seed + SALT + 6, wx, wz);
        out[2] = BEND * Noise.simplex(seed + SALT + 7, wx, wz);
        out[3] = 1.0 + SWELL * Noise.simplex(seed + SALT + 8, x / SWELL_LENGTH, z / SWELL_LENGTH);
    }

    /**
     * True when a block lies within a tube of the network as it bends and swells, before the cover limit and what
     * is kept out are heeded.
     */
    public boolean inside(final Tube tube, final int x, final int y, final int z, final double[] shape) {
        bend(x, z, shape);
        return within(tube, x, y, z, shape);
    }

    /** The same, with {@code shape} already holding {@link #bend} of the column (x, z). */
    public static boolean within(final Tube tube, final int x, final int y, final int z, final double[] shape) {
        final double dx = tube.bx - tube.ax;
        final double dy = tube.by - tube.ay;
        final double dz = tube.bz - tube.az;
        final double length2 = Math.max(1e-6, dx * dx + dy * dy + dz * dz);
        final double t0 = Noise.clamp(((x + 0.5 - tube.ax) * dx + (y + 0.5 - tube.ay) * dy + (z + 0.5 - tube.az) * dz)
                / length2, 0.0, 1.0);
        final double share = tube.bendFrom + (tube.bendTo - tube.bendFrom) * t0;
        final double px = x + 0.5 + share * shape[0] - tube.ax;
        final double py = y + 0.5 + share * shape[1] - tube.ay;
        final double pz = z + 0.5 + share * shape[2] - tube.az;
        final double t = Noise.clamp((px * dx + py * dy + pz * dz) / length2, 0.0, 1.0);
        final double ex = px - t * dx;
        final double ey = py - t * dy;
        final double ez = pz - t * dz;
        final double r = (tube.ra + (tube.rb - tube.ra) * t) * (1.0 + share * (shape[3] - 1.0));
        return ex * ex + ey * ey + ez * ez < r * r;
    }

    /** The top of a level's band of heights under ground of the height given: the ground itself for the highest. */
    public int top(final int level, final int ground) {
        return level == 0 ? ground : Math.min(ground, levels[level - 1].minRow * levels[level - 1].height);
    }

    /** The bottom of a level's band of heights: the world's own for the deepest. */
    public int bottom(final int level) {
        return level == levels.length - 1 ? settings.bottom : levels[level].minRow * levels[level].height;
    }

    /** Which level of the network a height lies in: 0 for the highest, down to the deepest. */
    public int level(final double y) {
        for (int i = 0; i < levels.length - 1; i++) {
            if (y >= levels[i].minRow * (double) levels[i].height) return i;
        }

        return levels.length - 1;
    }

    private static boolean kept(final List<Structures.Box> keepOut, final int x, final int y, final int z) {
        for (final Structures.Box box : keepOut) {
            if (x >= box.minX() && x <= box.maxX() && y >= box.minY() && y <= box.maxY() && z >= box.minZ()
                    && z <= box.maxZ()) {
                return true;
            }
        }

        return false;
    }

    /**
     * The highest block of a column that is still solid once the caves are carved: its ground, unless an entrance
     * opens there, when it is the floor of the entrance's mouth.
     */
    public int floor(final int x, final int z, final int ground) {
        if (!enabled() || settings.caveEntranceSpacing <= 0) return ground;

        final List<Tube> mouths = new ArrayList<>();
        entrances(x, ground - (int) DECLINE_LENGTH, z, x, ground, z, mouths);

        final double[] shape = new double[4];
        int y = ground;
        while (y > ground - DECLINE_LENGTH && inMouth(mouths, x, y, z, shape)) {
            y--;
        }

        return y;
    }

    private boolean inMouth(final List<Tube> tubes, final int x, final int y, final int z, final double[] shape) {
        for (final Tube tube : tubes) {
            if (inside(tube, x, y, z, shape)) return true;
        }

        return false;
    }

    /**
     * True within reach of the mouth of an entrance, where nothing is planted on the ground: anywhere over the tube
     * an entrance opens the ground with, as wide as it may bend and swell, and a little beyond.
     */
    public boolean mouth(final int x, final int z) {
        final int spacing = settings.caveEntranceSpacing;
        if (!enabled() || spacing <= 0) return false;

        final int reach = (int) Math.ceil(Math.max(ADIT_LENGTH, DECLINE_LENGTH) + MOUTH_REACH);
        final double px = x + 0.5;
        final double pz = z + 0.5;
        for (int cz = Math.floorDiv(z - reach, spacing); cz <= Math.floorDiv(z + reach, spacing); cz++) {
            for (int cx = Math.floorDiv(x - reach, spacing); cx <= Math.floorDiv(x + reach, spacing); cx++) {
                final Entrance entrance = entrance(cx, cz);
                if (entrance.tubes.isEmpty()) continue;

                // The first tube is the one that meets the ground; how far the column lies from it, sideways.
                final Tube mouth = entrance.tubes.getFirst();
                final double dx = mouth.bx - mouth.ax;
                final double dz = mouth.bz - mouth.az;
                final double t = Noise.clamp(((px - mouth.ax) * dx + (pz - mouth.az) * dz)
                        / Math.max(1e-6, dx * dx + dz * dz), 0.0, 1.0);
                final double ex = px - (mouth.ax + t * dx);
                final double ez = pz - (mouth.az + t * dz);
                final double room = Math.max(mouth.ra, mouth.rb) * (1.0 + SWELL * MOUTH_BEND) + BEND * MOUTH_BEND + 2.0;
                if (ex * ex + ez * ez <= room * room) return true;
            }
        }

        return false;
    }

    /** The entrance of a cell of the entrance grid, found once. */
    Entrance entrance(final int cellX, final int cellZ) {
        final long key = ((long) cellX << 32) | (cellZ & 0xffffffffL);
        final Entrance known = entrances.get(key);
        if (known != null) return known;

        return entrances.computeIfAbsent(key, k -> findEntrance(cellX, cellZ));
    }

    private Entrance findEntrance(final int cellX, final int cellZ) {
        final int spacing = settings.caveEntranceSpacing;
        final int salt = seed + SALT + 101;
        if (Noise.hash01(salt, cellX, cellZ) >= ENTRANCE_SHARE) return Entrance.NONE;

        // 1. A few spots well inside the cell, on dry land away from water and structures: the first on a hillside
        // or face from which a way leads on into the network takes an adit into it; failing any, now and then the
        // first level one takes a decline.
        final int margin = spacing / 6;
        final Terrain.Column c = column.get();
        final double[] lie = new double[3];
        int level = -1;
        for (int attempt = 0; attempt < ENTRANCE_TRIES; attempt++) {
            final int x = cellX * spacing + margin
                    + (int) (Noise.hash01(salt + 1 + 7 * attempt, cellX, cellZ) * (spacing - 2 * margin));
            final int z = cellZ * spacing + margin
                    + (int) (Noise.hash01(salt + 2 + 7 * attempt, cellX, cellZ) * (spacing - 2 * margin));
            lie(x, z, c, lie);
            if (lie[2] < FACE_SLOPE && level >= 0) continue;
            if (!usable(x, z, c)) continue;

            if (lie[2] >= FACE_SLOPE) {
                final Entrance adit = adit(x, z, c.ground, lie);
                if (adit != null) return adit;

                continue;
            }
            if (level < 0) {
                level = attempt;
            }
        }
        if (level < 0 || Noise.hash01(salt + 3, cellX, cellZ) >= settings.caveDeclineChance) return Entrance.NONE;

        final int x = cellX * spacing + margin
                + (int) (Noise.hash01(salt + 1 + 7 * level, cellX, cellZ) * (spacing - 2 * margin));
        final int z = cellZ * spacing + margin
                + (int) (Noise.hash01(salt + 2 + 7 * level, cellX, cellZ) * (spacing - 2 * margin));
        terrain.sample(x, z, c, false);
        final Entrance decline = decline(x, z, c.ground, Noise.hash01(salt + 4, cellX, cellZ));
        return decline == null ? Entrance.NONE : decline;
    }

    /** Which way the ground at a spot rises, as a unit step {x, z}, and how steeply, into {@code out}. */
    private void lie(final int x, final int z, final Terrain.Column c, final double[] out) {
        final int step = 4;
        terrain.sample(x + step, z, c, false);
        final double east = c.ground;
        terrain.sample(x - step, z, c, false);
        final double west = c.ground;
        terrain.sample(x, z + step, c, false);
        final double south = c.ground;
        terrain.sample(x, z - step, c, false);
        final double north = c.ground;
        final double gx = (east - west) / (2.0 * step);
        final double gz = (south - north) / (2.0 * step);
        final double slope = Math.hypot(gx, gz);
        out[0] = slope > 0.0 ? gx / slope : 1.0;
        out[1] = slope > 0.0 ? gz / slope : 0.0;
        out[2] = slope;
    }

    /** True where an entrance may open: dry land a little above the sea, clear of every structure. */
    private boolean usable(final int x, final int z, final Terrain.Column c) {
        return dry(x, z, c) && c.ground >= settings.seaLevel + 3
                && structures.near(x - 1, z - 1, x + 1, z + 1, (int) ADIT_LENGTH).isEmpty();
    }

    /**
     * An adit: level into the hillside, uphill, from a little outside it, its floor a little under the ground where
     * it goes in, then on into the network; null where no way on can be found.
     */
    private Entrance adit(final int x, final int z, final int ground, final double[] lie) {
        final List<Tube> tubes = new ArrayList<>();
        final double y = ground + MOUTH_RADIUS - 1.5;
        final double sx = x + 0.5 - lie[0] * 4.0;
        final double sz = z + 0.5 - lie[1] * 4.0;
        final double ex = x + 0.5 + lie[0] * ADIT_LENGTH;
        final double ez = z + 0.5 + lie[1] * ADIT_LENGTH;
        if (!dryAlong(sx, sz, ex, ez, MOUTH_RADIUS + 0.4)) return null;

        final int key = connect(ex, y - 3.0, ez, MOUTH_RADIUS + 0.4, tubes);
        if (key == NO_WAY) return null;

        final Tube way = tubes.getLast();
        tubes.addFirst(new Tube(sx, y, sz, ex, y - 3.0, ez, MOUTH_RADIUS, MOUTH_RADIUS + 0.4, true, MOUTH_BEND, 0.0,
                key, way.siteX, way.siteY, way.siteZ));

        return new Entrance(x, z, ground, List.copyOf(tubes));
    }

    /**
     * A decline: a ramp from just above level ground down into it at a slope a player can walk, then on into the
     * network; null where no way on can be found.
     */
    private Entrance decline(final int x, final int z, final int ground, final double turn) {
        final List<Tube> tubes = new ArrayList<>();
        final double ux = Math.cos(2.0 * Math.PI * turn);
        final double uz = Math.sin(2.0 * Math.PI * turn);
        final double sx = x + 0.5 - ux * 7.0;
        final double sz = z + 0.5 - uz * 7.0;
        final double sy = ground + 1.0 + 7.0 * WALKABLE;
        final double ex = x + 0.5 + ux * DECLINE_LENGTH;
        final double ez = z + 0.5 + uz * DECLINE_LENGTH;
        final double ey = ground + 1.0 - DECLINE_LENGTH * WALKABLE;
        if (!dryAlong(sx, sz, ex, ez, SHAFT_RADIUS)) return null;

        final int key = connect(ex, ey, ez, SHAFT_RADIUS, tubes);
        if (key == NO_WAY) return null;

        final Tube way = tubes.getLast();
        tubes.addFirst(new Tube(sx, sy, sz, ex, ey, ez, SHAFT_RADIUS, SHAFT_RADIUS, true, MOUTH_BEND, 0.0, key,
                way.siteX, way.siteY, way.siteZ));

        return new Entrance(x, z, ground, List.copyOf(tubes));
    }

    /**
     * Adds the tube that leads from the inner end of an entrance to the network: to the nearest node of any level
     * that lies no more than a walkable slope below or a little above, and to the tube as it bends there rather than
     * the node's straight place. The way must keep under the ground the whole way, as the cover limit would have it,
     * since it is not held to the limit itself. It runs straight from the entrance and bends more and more toward
     * the network, so it meets both. Returns the key of the node it reaches, or NO_WAY where no node will do.
     */
    private int connect(final double x, final double y, final double z, final double radius, final List<Tube> tubes) {
        // 1. The nodes round the end, nearest first.
        final List<double[]> found = new ArrayList<>();
        final double[] node = new double[4];
        for (final Level level : levels) {
            final int ck = (int) Math.round(z / (level.width * ROW));
            final int ci = (int) Math.round(x / level.width - 0.5 * ck);
            final int cj = Math.floorDiv((int) Math.floor(y), level.height);
            final int reach = (int) Math.ceil(MAX_CONNECT / level.width) + 1;
            final int rows = (int) Math.ceil(MAX_CONNECT * WALKABLE / level.height) + 1;
            for (int j = Math.max(level.minRow, cj - rows); j <= Math.min(level.maxRow, cj + 1); j++) {
                for (int k = ck - reach; k <= ck + reach; k++) {
                    for (int i = ci - reach; i <= ci + reach; i++) {
                        for (int side = UP; side <= DOWN; side++) {
                            if (node(level, i, j, k, side, node)) {
                                found.add(node.clone());
                            }
                        }
                    }
                }
            }
        }
        found.sort(java.util.Comparator.comparingDouble(n -> (n[0] - x) * (n[0] - x) + (n[1] - y) * (n[1] - y)
                + (n[2] - z) * (n[2] - z)));

        // 2. The first that can be walked to, under the ground all the way.
        final double[] shape = new double[4];
        final Terrain.Column c = column.get();
        for (int n = 0; n < Math.min(CONNECT_TRIES, found.size()); n++) {
            final double[] at = found.get(n);
            bend((int) Math.floor(at[0]), (int) Math.floor(at[2]), shape);
            bend((int) Math.floor(at[0] - shape[0]), (int) Math.floor(at[2] - shape[2]), shape);
            final double tx = at[0] - shape[0];
            final double ty = at[1] - shape[1];
            final double tz = at[2] - shape[2];
            final double across = Math.hypot(tx - x, tz - z);
            final double rise = ty - y;
            if (across > MAX_CONNECT || rise > 4.0 || -rise > WALKABLE * across + 3.0) continue;
            if (!buried(x, y, z, tx, ty, tz, Math.max(radius, at[3]), c)
                    || !carved(tx, ty, tz, shape)
                    || !clear(x, y, z, tx, ty, tz, Math.max(radius, at[3]))) {
                continue;
            }

            final int key = key(at);
            tubes.add(new Tube(x, y, z, at[0], at[1], at[2], radius, at[3], true, 0.0, 1.0, key, at[0], at[1], at[2]));
            return key;
        }

        return NO_WAY;
    }

    /**
     * True when a way on, as wide as it may bend and swell, keeps out of everything that stands on a site, under the
     * ground or over it, by more than the caves keep out of it: otherwise the keep-out would cut the way short.
     */
    private boolean clear(final double x, final double y, final double z, final double tx, final double ty,
                          final double tz, final double radius) {
        final double room = radius * (1.0 + SWELL) + BEND + KEEP_OUT;
        final List<Structures.Site> sites = structures.reaching((int) Math.floor(Math.min(x, tx) - room),
                (int) Math.floor(Math.min(z, tz) - room), (int) Math.ceil(Math.max(x, tx) + room),
                (int) Math.ceil(Math.max(z, tz) + room));
        if (sites.isEmpty()) return true;

        final int steps = Math.max(1, (int) Math.ceil(Math.hypot(Math.hypot(tx - x, tz - z), ty - y) / 2.0));
        for (final Structures.Site site : sites) {
            for (final Structures.Box box : structures.volume(site)) {
                for (int step = 0; step <= steps; step++) {
                    final double t = step / (double) steps;
                    final double px = x + (tx - x) * t;
                    final double py = y + (ty - y) * t;
                    final double pz = z + (tz - z) * t;
                    if (px >= box.minX() - room && px <= box.maxX() + 1 + room && py >= box.minY() - room
                            && py <= box.maxY() + 1 + room && pz >= box.minZ() - room
                            && pz <= box.maxZ() + 1 + room) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    /**
     * True when no water, river, lake, ice or lava lies over the way an entrance's mouth runs or beside it, as wide
     * as it may bend and swell: the mouth is not held to the cover limit, so nothing else keeps it from a river bed.
     */
    private boolean dryAlong(final double ax, final double az, final double bx, final double bz, final double radius) {
        final Terrain.Column c = column.get();
        final double length = Math.max(1.0, Math.hypot(bx - ax, bz - az));
        final double px = -(bz - az) / length;
        final double pz = (bx - ax) / length;
        final double room = radius * (1.0 + SWELL * MOUTH_BEND) + BEND * MOUTH_BEND + 3.0;
        final int steps = (int) Math.ceil(length / 4.0);
        for (int s = 0; s <= steps; s++) {
            final double t = s / (double) steps;
            for (int side = -1; side <= 1; side++) {
                final int x = (int) Math.floor(ax + t * (bx - ax) + side * px * room);
                final int z = (int) Math.floor(az + t * (bz - az) + side * pz * room);
                terrain.sample(x, z, c, false);
                if (c.water != Terrain.NO_WATER || c.lava != Terrain.NO_WATER || c.river || c.lake || c.ice > 0.0
                        || c.riverEdge < 4.0) {
                    return false;
                }
            }
        }

        return true;
    }

    /**
     * True when a tube of the network is carved through a point: some tube passes through it as it bends, and the
     * ground round it lies high enough that the cover limit and the narrowing under it leave the tube whole there.
     */
    private boolean carved(final double x, final double y, final double z, final double[] shape) {
        final int bx = (int) Math.floor(x);
        final int by = (int) Math.floor(y);
        final int bz = (int) Math.floor(z);
        boolean inside = false;
        for (final Tube tube : network(bx, by, bz, bx, by, bz)) {
            if (inside(tube, bx, by, bz, shape)) {
                inside = true;
                break;
            }
        }
        if (!inside) return false;

        final Terrain.Column c = column.get();
        for (int dz = -REACH; dz <= REACH; dz += REACH) {
            for (int dx = -REACH; dx <= REACH; dx += REACH) {
                terrain.sample(bx + dx, bz + dz, c, false);
                if (by + COVER + NARROWING > c.ground) return false;
            }
        }

        return true;
    }

    /**
     * True when a way on from an entrance keeps COVER blocks of ground over it and beside it all along its way,
     * WET_COVER under water, ice or lava. It is straight at its start and bends and swells more and more toward its
     * end, so the room left for that grows along it.
     */
    private boolean buried(final double ax, final double ay, final double az, final double bx, final double by,
                           final double bz, final double radius, final Terrain.Column c) {
        final double length = Math.max(1.0, Math.hypot(bx - ax, bz - az));
        final double px = -(bz - az) / length;
        final double pz = (bx - ax) / length;
        final int steps = (int) Math.ceil(Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay)
                + (bz - az) * (bz - az)) / 5.0);
        for (int s = 0; s <= steps; s++) {
            final double t = s / (double) Math.max(1, steps);
            final double room = radius + t * (radius * SWELL + BEND);
            final double y = ay + t * (by - ay) + room;
            for (int side = -1; side <= 1; side++) {
                final int x = (int) Math.floor(ax + t * (bx - ax) + side * px * (room + REACH));
                final int z = (int) Math.floor(az + t * (bz - az) + side * pz * (room + REACH));
                terrain.sample(x, z, c, false);
                final boolean wet = c.water != Terrain.NO_WATER || c.lava != Terrain.NO_WATER || c.river || c.lake
                        || c.ice > 0.0;
                if (y + (wet ? WET_COVER : COVER) > c.ground) return false;
            }
        }

        return true;
    }

    /** True where a column and the ground round it are dry land: no water, ice, lava, river, lake or salt. */
    private boolean dry(final int x, final int z, final Terrain.Column c) {
        for (int dz = -8; dz <= 8; dz += 8) {
            for (int dx = -8; dx <= 8; dx += 8) {
                terrain.sample(x + dx, z + dz, c, false);
                if (c.water != Terrain.NO_WATER || c.lava != Terrain.NO_WATER || c.river || c.lake || c.ice > 0.0
                        || c.riverEdge < 12.0 || c.salt > 0.1) {
                    return false;
                }
            }
        }

        terrain.sample(x, z, c, false);
        return true;
    }

    /**
     * A level's node nearest a point, among the cells round it at the point's height and the row below, into
     * {@code out}; false if there is none.
     */
    private boolean nearestIn(final Level level, final double x, final double y, final double z, final double[] out) {
        final int ck = (int) Math.round(z / (level.width * ROW));
        final int ci = (int) Math.round(x / level.width - 0.5 * ck);
        final int cj = Math.min(level.maxRow, Math.floorDiv((int) Math.floor(y), level.height));
        if (cj < level.minRow) return false;

        final double[] node = new double[4];
        double best = Double.MAX_VALUE;
        for (int j = cj - 1; j <= cj; j++) {
            for (int k = ck - 1; k <= ck + 1; k++) {
                for (int i = ci - 1; i <= ci + 1; i++) {
                    for (int side = UP; side <= DOWN; side++) {
                        if (!node(level, i, j, k, side, node)) continue;

                        final double d = (node[0] - x) * (node[0] - x) + (node[1] - y) * (node[1] - y)
                                + (node[2] - z) * (node[2] - z);
                        if (d < best) {
                            best = d;
                            System.arraycopy(node, 0, out, 0, 4);
                        }
                    }
                }
            }
        }

        return best < Double.MAX_VALUE;
    }
}
