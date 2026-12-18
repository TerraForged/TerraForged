package com.terraforged.strathfall.world;

import java.util.Arrays;

/**
 * Valley glaciers. Snow builds up on high ground colder than the temperature at which a year's snowfall just
 * melts, and the ice it turns into drains down the same lines the rivers take, wasting as it goes into warmer
 * and lower country. Where enough of it comes together there is a glacier: a body of ice lying in the valley,
 * thick where the valley is level and thin where it is steep, that ends at a snout once the melt has used it
 * up. What is kept of each is the height of its surface, which the ground then stands in like a shore.
 */
public final class Glaciers {
    /** Ice gains on ground colder than this (deg C) and wastes on ground warmer than it. */
    private static final double BALANCE_TEMPERATURE = -5.0;
    /**
     * Snow only builds into ice on ground above this share of the world's relief. Lower down, however cold it
     * is, ice wastes as if the ground were up to LOWLAND_WASTE degrees warmer, so a glacier ends on the low
     * ground and leaves its valley to the river.
     */
    private static final double GATHERING_HEIGHT = 0.28;
    private static final double LOWLAND_WASTE = 6.0;
    /** Ice melted per degree above the balance, against the ice gained per degree below it. */
    private static final double MELT = 1.6;
    /** Flow of ice, in blocks squared of snow-fed ground times degrees, that makes a glacier. */
    private static final double TRUNK_FLUX = 4.0e4;
    /** A glacier shorter than this many blocks is left as a snowfield. */
    private static final double MIN_LENGTH = 140.0;
    private static final double MIN_HALF_WIDTH = 26.0;
    private static final double MAX_HALF_WIDTH = 88.0;
    /** Ice is this thick, in blocks, on ground falling one in one; it thickens as the ground levels out. */
    private static final double DRIVING_THICKNESS = 2.4;
    private static final double MIN_THICKNESS = 5.0;
    private static final double MAX_THICKNESS = 26.0;
    /** Blocks over which the ice thins out to nothing at the snout, and builds up below the head. */
    private static final double SNOUT_RUN = 90.0;
    private static final double HEAD_RUN = 60.0;
    /** The share of its full depth that the ice has at its very head and snout. */
    private static final double END_ICE = 0.1;
    /** The least distance in map cells that ice reaches to either side of its line. */
    private static final double MIN_REACH = 1.6;
    /** How far the middle of a glacier runs ahead of its sides, in blocks; it bends everything that crosses it. */
    private static final double BOW = 14.0;
    /** How much lower the surface of the ice lies at its sides than along its middle, as a share of its depth. */
    private static final double CROWN = 0.3;
    private static final int FIELDS = 5;
    /** Glaciers cover little of a map, so their cells are kept in square tiles this many cells across. */
    private static final int TILE_SHIFT = 4;
    private static final int TILE = 1 << TILE_SHIFT;
    private static final int LEVEL = 0;
    private static final int WEIGHT = 1;
    private static final int ALONG = 2;
    private static final int ACROSS = 3;
    /** Distance in cells to the part of a glacier's line a cell took its place on the glacier from. */
    private static final int NEAREST = 4;
    private static final int VALUES = 5;

    private final int size;
    private final int tilesAcross;
    /** Per tile, or null: for each cell its surface level, weight, distance along, position across and line. */
    private final float[][] tiles;
    private final float[] records;
    private final int count;

    /** The ice at a point. Where the weight is zero there is none and nothing else is set. */
    public static final class Sample {
        /** How far inside the reach of a glacier the point lies: zero outside, one well within. */
        public double weight;
        /** Height of the surface of the ice above sea level. The ice is as thick as the ground lies below it. */
        public double level;
        /** Distance down the glacier to its snout, in blocks. */
        public double along;
        /** Position from the middle of the glacier to its edge, in [0, 1]. */
        public double across;
    }

    public Glaciers(final MacroMap map, final RiverNetwork rivers) {
        final Settings settings = map.settings;
        final int nodes = map.size * map.size;
        final double cellArea = map.cell * map.cell;

        this.size = map.size;
        this.tilesAcross = (size + TILE - 1) >> TILE_SHIFT;
        this.tiles = new float[tilesAcross * tilesAcross][];

        // 1. Ice gathered and melted on the way down. Every node drains to a lower one, so highest first.
        final long[] order = new long[nodes];
        int land = 0;
        for (int index = 0; index < nodes; index++) {
            if (map.isLand(index)) {
                order[land++] = ((long) Float.floatToIntBits(map.height[index]) << 32) | index;
            }
        }

        Arrays.sort(order, 0, land);

        // In an endless world the ground is level in places and water may be handed uphill by a hair where two
        // pieces of ground meet, so height does not say which of two nodes is downstream. There the nodes are put
        // in the order of the drainage itself, each after the one it drains to, or a glacier would be lost at
        // every such place and start again below it.
        if (settings.gradeCells > 0) {
            final int[] waiting = new int[nodes];
            for (int index = 0; index < nodes; index++) {
                final int receiver = map.receiver[index];
                if (map.isLand(index) && receiver >= 0 && map.isLand(receiver)) {
                    waiting[receiver]++;
                }
            }

            final int[] sorted = new int[land];
            int made = 0;
            for (int k = land - 1; k >= 0; k--) {
                if (waiting[(int) order[k]] == 0) {
                    sorted[made++] = (int) order[k];
                }
            }
            for (int k = 0; k < made; k++) {
                final int receiver = map.receiver[sorted[k]];
                if (receiver >= 0 && map.isLand(receiver) && --waiting[receiver] == 0) {
                    sorted[made++] = receiver;
                }
            }

            // Whatever is left drains round in a ring, which should not happen; it keeps its place by height.
            if (made == land) {
                for (int k = 0; k < land; k++) {
                    order[k] = sorted[land - 1 - k];
                }
            }
        }

        final double[] flux = new double[nodes];
        for (int k = land - 1; k >= 0; k--) {
            final int index = (int) order[k];
            if (map.ice != null) {
                flux[index] = map.volcanic[index] > 0f || rivers.lakeAt(index) != 0 ? 0.0 : map.ice[index];
                continue;
            }

            // Ice that comes to a volcano or to a lake ends there.
            if (map.volcanic[index] > 0f || rivers.lakeAt(index) != 0) {
                flux[index] = 0.0;
                continue;
            }

            final double x = map.positionX(index % size);
            final double z = map.positionZ(index / size);
            final double temperature = Climate.temperature(settings, map.seed, x, z, map.height[index]);
            final double warmth = warmth(settings, temperature, map.height[index]);
            final double change = warmth < 0.0
                    ? -warmth * map.precipitation[index] * cellArea
                    : -warmth * MELT * cellArea * 2.0 * halfWidth(flux[index]) / map.cell;

            flux[index] = Math.max(0.0, flux[index] + change);
            final int receiver = map.receiver[index];
            if (receiver >= 0 && map.isLand(receiver)) {
                flux[receiver] += flux[index];
            }
        }

        // 2. Each glacier, from its snout up: how far every part of it is from the snout and from its head.
        final int[] glacier = new int[nodes];
        final int[] feeder = new int[nodes];
        final float[] toHead = new float[nodes];
        final float[] toSnout = new float[nodes];
        Arrays.fill(feeder, -1);
        for (int k = land - 1; k >= 0; k--) {
            final int index = (int) order[k];
            final int receiver = map.receiver[index];
            if (flux[index] < TRUNK_FLUX || receiver < 0 || flux[receiver] < TRUNK_FLUX) continue;

            toHead[receiver] = Math.max(toHead[receiver], toHead[index] + (float) distance(map, index, receiver));
            if (feeder[receiver] < 0 || flux[index] > flux[feeder[receiver]]) {
                feeder[receiver] = index;
            }
        }

        float[] found = new float[64 * FIELDS];
        int glaciers = 0;
        int trunks = 0;
        final int[] trunk = new int[land];
        for (int k = 0; k < land; k++) {
            final int index = (int) order[k];
            final int receiver = map.receiver[index];
            if (flux[index] < TRUNK_FLUX) continue;

            // In an endless world a glacier that runs out of the window is ice as far as the window goes: its
            // snout lies somewhere beyond, so it does not thin out toward the window's edge.
            if (receiver < 0) {
                if (settings.gradeCells > 0 && map.isLand(index)) {
                    if (glaciers * FIELDS == found.length) {
                        found = Arrays.copyOf(found, found.length * 2);
                    }

                    found[glaciers * FIELDS] = (float) map.positionX(index % size);
                    found[glaciers * FIELDS + 1] = (float) map.positionZ(index / size);
                    found[glaciers * FIELDS + 2] = toHead[index];
                    glacier[index] = ++glaciers;
                    toSnout[index] = (float) (4.0 * SNOUT_RUN);
                    trunk[trunks++] = index;
                }
                continue;
            }

            if (flux[receiver] >= TRUNK_FLUX && glacier[receiver] != 0) {
                glacier[index] = glacier[receiver];
                toSnout[index] = toSnout[receiver] + (float) distance(map, index, receiver);
            } else if (flux[receiver] < TRUNK_FLUX && toHead[index] >= MIN_LENGTH) {
                if (glaciers * FIELDS == found.length) {
                    found = Arrays.copyOf(found, found.length * 2);
                }

                found[glaciers * FIELDS] = (float) map.positionX(index % size);
                found[glaciers * FIELDS + 1] = (float) map.positionZ(index / size);
                found[glaciers * FIELDS + 2] = toHead[index];
                glacier[index] = ++glaciers;
            }

            if (glacier[index] != 0) {
                trunk[trunks++] = index;
            }
        }

        // 3. How deep the ice lies along each line. It is evened out along the line, so that it does not step
        // where the ground under it does, and its surface never rises downstream.
        final float[] deep = new float[nodes];
        final float[] surface = new float[nodes];
        for (int k = 0; k < trunks; k++) {
            final int index = trunk[k];
            final int receiver = map.receiver[index];
            final double fall = receiver < 0 ? 0.1
                    : Math.max(0.0, map.height[index] - map.height[receiver]) / distance(map, index, receiver);

            deep[index] = (float) Noise.clamp(DRIVING_THICKNESS / (fall + 0.05), MIN_THICKNESS, MAX_THICKNESS);
        }

        final float[] evened = new float[nodes];
        for (int pass = 0; pass < 3; pass++) {
            for (int k = 0; k < trunks; k++) {
                final int index = trunk[k];
                final int below = map.receiver[index] >= 0 && glacier[map.receiver[index]] != 0 ? map.receiver[index] : index;
                final int above = feeder[index] >= 0 && glacier[feeder[index]] != 0 ? feeder[index] : index;

                evened[index] = 0.5f * deep[index] + 0.25f * (deep[below] + deep[above]);
            }

            for (int k = 0; k < trunks; k++) {
                deep[trunk[k]] = evened[trunk[k]];
            }
        }

        for (int k = 0; k < trunks; k++) {
            final int index = trunk[k];
            final int receiver = map.receiver[index];
            // The ice thins to almost nothing at both ends, so that neither is a wall.
            final double ends = Noise.smoothstep(0.0, SNOUT_RUN, toSnout[index] + END_ICE * SNOUT_RUN)
                    * Noise.smoothstep(0.0, HEAD_RUN, toHead[index] + END_ICE * HEAD_RUN);

            deep[index] *= (float) ends;
            surface[index] = map.height[index] + deep[index];
            if (receiver >= 0 && glacier[receiver] != 0) {
                surface[index] = Math.max(surface[index], surface[receiver]);
            }
        }

        // 4. The ice itself: every cell within reach of a line takes its surface from the nearest part of it.
        // The surface is a little higher along the middle, so it is thick over the valley floor and pinches
        // out against the sides.
        for (int k = 0; k < trunks; k++) {
            final int index = trunk[k];
            final double ends = deep[index] <= 0f ? 0.0 : Noise.smoothstep(0.0, MIN_THICKNESS, deep[index]);
            // Never narrower than the map can draw round: under a cell and a half across, the ice of one node is
            // a square the size of a cell, and a narrow glacier began and ended in such squares.
            final double reach = Math.max(MIN_REACH, halfWidth(flux[index]) * (0.55 + 0.45 * ends) / map.cell);
            final int span = (int) Math.ceil(reach);
            final int i = index % size;
            final int j = index / size;

            for (int dj = -span; dj <= span; dj++) {
                for (int di = -span; di <= span; di++) {
                    final int ni = i + di;
                    final int nj = j + dj;
                    if (ni < 0 || nj < 0 || ni >= size || nj >= size) continue;

                    final int near = nj * size + ni;
                    final double off = Math.sqrt(di * di + dj * dj) / reach;
                    if (off >= 1.0 || !map.isLand(near) || map.volcanic[near] > 0f) continue;

                    // A cell well inside one line stays so, however near the edge of another it also lies.
                    final float[] tile = tile(ni, nj);
                    final int at = slot(ni, nj);
                    tile[at + WEIGHT] = Math.max(tile[at + WEIGHT], (float) (1.0 - Noise.smoothstep(0.7, 1.0, off)));
                    if (off * reach >= tile[at + NEAREST]) continue;

                    tile[at + NEAREST] = (float) (off * reach);
                    tile[at + LEVEL] = (float) (surface[index] - CROWN * deep[index] * off * off);
                    tile[at + ALONG] = toSnout[index] + (float) (BOW * off * off);
                    tile[at + ACROSS] = (float) off;
                }
            }
        }

        // 5. What each glacier came to.
        for (int index = 0; index < nodes; index++) {
            final float[] tile = tiles[((index / size) >> TILE_SHIFT) * tilesAcross + ((index % size) >> TILE_SHIFT)];
            if (tile == null) continue;

            final int at = slot(index % size, index / size);
            final double ice = (tile[at + LEVEL] - map.height[index]) * tile[at + WEIGHT];
            if (ice <= 0.5) continue;

            int owner = index;
            for (int step = 0; step < 16 && owner >= 0 && glacier[owner] == 0; step++) {
                owner = map.receiver[owner];
            }

            if (owner >= 0 && glacier[owner] != 0) {
                final int record = (glacier[owner] - 1) * FIELDS;
                found[record + 3] = Math.max(found[record + 3], (float) ice);
                found[record + 4]++;
            }
        }

        this.records = Arrays.copyOf(found, glaciers * FIELDS);
        this.count = glaciers;
    }

    /**
     * How many degrees too warm a place is for ice to last: below zero it gains each year, above zero it
     * wastes. {@code height} is in blocks above sea level.
     */
    /** The ice leaving a node in a year, given what comes into it, how warm it is and what falls on it. */
    public static double pass(final double flux, final double warmth, final double precipitation, final double cell) {
        final double change = warmth < 0.0
                ? -warmth * precipitation * cell * cell
                : -warmth * MELT * cell * cell * 2.0 * halfWidth(flux) / cell;

        return Math.max(0.0, flux + change);
    }

    public static double warmth(final Settings settings, final double temperature, final double height) {
        final double low = Noise.clamp(1.0 - height / (settings.relief() * GATHERING_HEIGHT), 0.0, 1.0);
        if (low <= 0.0) return temperature - BALANCE_TEMPERATURE;

        return Math.max(0.0, temperature - BALANCE_TEMPERATURE) + LOWLAND_WASTE * low;
    }

    /** The tile a cell is kept in, made on first use. */
    private float[] tile(final int i, final int j) {
        final int index = (j >> TILE_SHIFT) * tilesAcross + (i >> TILE_SHIFT);
        if (tiles[index] == null) {
            tiles[index] = new float[TILE * TILE * VALUES];
            for (int at = NEAREST; at < tiles[index].length; at += VALUES) {
                tiles[index][at] = Float.MAX_VALUE;
            }
        }

        return tiles[index];
    }

    private static int slot(final int i, final int j) {
        return (((j & (TILE - 1)) << TILE_SHIFT) | (i & (TILE - 1))) * VALUES;
    }

    private static double halfWidth(final double flux) {
        return Noise.clamp(14.0 + 0.085 * Math.sqrt(flux), MIN_HALF_WIDTH, MAX_HALF_WIDTH);
    }

    private static double distance(final MacroMap map, final int from, final int to) {
        final int size = map.size;
        return Math.hypot(from % size - to % size, from / size - to / size) * map.cell;
    }

    /** Looks up the ice at a position given in map cells, as {@link MacroMap#gridCoord} returns them. */
    public void sample(final double gx, final double gz, final Sample out) {
        out.weight = 0.0;

        final int i = Noise.floor(gx);
        final int j = Noise.floor(gz);
        if (i < 0 || j < 0 || i >= size - 1 || j >= size - 1) return;

        // Nearly every lookup is nowhere near a glacier, and ends here.
        final boolean oneTile = (i & (TILE - 1)) != TILE - 1 && (j & (TILE - 1)) != TILE - 1;
        if (oneTile && tiles[(j >> TILE_SHIFT) * tilesAcross + (i >> TILE_SHIFT)] == null) return;

        final double fx = gx - i;
        final double fz = gz - j;
        double total = 0.0;
        double iced = 0.0;
        double level = 0.0;
        double along = 0.0;
        double across = 0.0;
        for (int corner = 0; corner < 4; corner++) {
            final int ci = i + (corner & 1);
            final int cj = j + (corner >> 1);
            final float[] tile = tiles[(cj >> TILE_SHIFT) * tilesAcross + (ci >> TILE_SHIFT)];
            if (tile == null) continue;

            final int at = slot(ci, cj);
            if (tile[at + WEIGHT] <= 0f) continue;

            // Where along and across the glacier a point lies is only known in cells that have ice.
            final double share = ((corner & 1) == 0 ? 1.0 - fx : fx) * ((corner >> 1) == 0 ? 1.0 - fz : fz);
            total += share * tile[at + WEIGHT];
            iced += share;
            level += share * tile[at + LEVEL];
            along += share * tile[at + ALONG];
            across += share * tile[at + ACROSS];
        }

        if (iced <= 0.0) return;

        out.weight = total;
        out.level = level / iced;
        out.along = along / iced;
        out.across = across / iced;
    }

    public int count() {
        return count;
    }

    /** Copies glacier {@code index} as {x and z of its snout, length, greatest thickness, map cells under ice}. */
    public void glacier(final int index, final float[] out) {
        System.arraycopy(records, index * FIELDS, out, 0, FIELDS);
    }
}
