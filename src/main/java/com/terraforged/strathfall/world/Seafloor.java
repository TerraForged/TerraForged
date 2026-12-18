package com.terraforged.strathfall.world;

import com.terraforged.strathfall.world.MacroMap.Canyon;
import com.terraforged.strathfall.world.MacroMap.Seamount;
import com.terraforged.strathfall.world.MacroMap.Trench;
import com.terraforged.strathfall.world.MacroMap.Volcano;
import it.unimi.dsi.fastutil.longs.LongHeapPriorityQueue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

/**
 * The landforms of the sea floor at map scale, sculpted into the plain shelf, slope and abyss of
 * {@link #depth}: active and passive margins, abyssal hills, trenches, seamount chains and guyots, and submarine
 * canyons. Sea within KEPT blocks of land keeps the plain profile, because a land column of {@link Terrain} reads
 * heights through a bicubic stencil that its domain warp and cliff buttresses shift by up to three nodes either
 * way, as far as 68 blocks out across a diagonal; the sculpted floor comes in fully by FULL blocks.
 */
final class Seafloor {
    static final double KEPT = 72.0;
    static final double FULL = 136.0;

    /** The plain profile: shelf and slope widths as shares of the world size, and the shelf's greatest depth. */
    private static final double SHELF_WIDTH = 0.011;
    private static final double SLOPE_WIDTH = 0.028;
    private static final double SHELF_DEPTH = 16.0;

    /**
     * Margins. Where mountains meet the sea (Chile, California) the shelf is narrow and the slope steep; off
     * lowlands (the Atlantic coasts, Siberia) the shelf runs wide and the slope is gentle. Orogeny between these
     * values, a volcanic province or an island volcano nearby make a margin active.
     */
    private static final double ACTIVE_OROGENY_FROM = 0.25;
    private static final double ACTIVE_OROGENY_TO = 0.75;
    private static final double ACTIVE_VOLCANIC_FROM = 0.3;
    private static final double ACTIVE_VOLCANIC_TO = 0.8;
    /** Round an island volcano the margin is active out to the first share of its radius, fading by the second. */
    private static final double ISLAND_ACTIVE = 2.0;
    private static final double ISLAND_PASSIVE = 3.5;
    /**
     * The weight is found every CELL nodes and spread over ACTIVE_SPREAD blocks either side, so a province that
     * begins within a node still turns a margin from gentle to steep over a stretch of coast. It is then
     * sharpened again between ACTIVE_FROM and ACTIVE_TO so most margins are plainly one kind or the other.
     */
    private static final int CELL = 4;
    private static final double ACTIVE_SPREAD = 160.0;
    private static final double ACTIVE_FROM = 0.15;
    private static final double ACTIVE_TO = 0.55;
    private static final double PASSIVE_SHELF = 1.35;
    private static final double ACTIVE_SHELF = 0.25;
    private static final double PASSIVE_SLOPE = 1.15;
    private static final double ACTIVE_SLOPE = 0.32;
    /** Shelf widths wander by up to this share either way over this many blocks. */
    private static final double SHELF_WANDER = 0.15;
    private static final double SHELF_WANDER_LENGTH = 2400.0;
    /**
     * Room: the greatest distance offshore within ROOM_REACH blocks either way along each axis, a square window.
     * Straits, inlets and small seas, with less room than ROOM_NARROW, keep the plain profile; the margins and
     * hills come in fully by ROOM_OPEN.
     */
    private static final double ROOM_REACH = 400.0;
    private static final double ROOM_NARROW = 250.0;
    private static final double ROOM_OPEN = 550.0;
    /** Depths past this share of OceanDepth ease into it along a tanh. */
    private static final double FLOOR_KNEE = 0.85;
    /**
     * Depression fill. The floor deepens with distance offshore, so wherever a strait, inlet or channel widens
     * the sculpted floor sinks into a closed bowl. Water leaves a bowl over its lowest sill on the way to open
     * water: the edge of the world, or sea at least the margin reach offshore, past which depth no longer follows
     * the coast. Each bowl is made shallower in proportion, all of it alike, until no part lies more than
     * FILL_CLOSURE below its sill, or more than the plain profile's own bowl lay there where that is further. So it
     * keeps its shape as a shallow dish, and where the plain profile had a deeper bowl it takes that one's shape.
     */
    private static final double FILL_CLOSURE = 3.0;

    /**
     * Abyssal hills, the commonest landform on Earth: ridged swells drawn out along the grain of the old
     * spreading ridge, which turns slowly across the map. Blocks across the grain, how much longer they run along
     * it, and half the height from the deepest trough to the highest crest.
     */
    private static final double HILL_ACROSS = 250.0;
    private static final double HILL_STRETCH = 3.0;
    private static final double HILL_HEIGHT = 4.0;
    private static final double HILL_TURN_LENGTH = 7000.0;
    /** Mean of the ridged noise the hills are drawn from, so they swell above and below the floor alike. */
    private static final double HILL_MEAN = 0.28;

    /**
     * Seamount chains (the Emperor and Hawaiian chains): a hotspot builds each mount in turn as the plate slides
     * over it. Chains per 16384-block world, how far their origin lies from land, mounts per chain, radii and
     * spacing in radii. A chain is only built if its youngest mount and at least MOUNTS_MIN in all find room.
     */
    private static final double CHAINS = 7.0;
    private static final int CHAIN_ATTEMPTS = 80;
    private static final double CHAIN_OFFSHORE = 900.0;
    private static final int MOUNTS_MIN = 3;
    private static final int MOUNTS_MAX = 7;
    private static final double MOUNT_RADIUS_MIN = 110.0;
    private static final double MOUNT_RADIUS_MAX = 240.0;
    private static final double MOUNT_SPACING_MIN = 1.6;
    private static final double MOUNT_SPACING_MAX = 2.4;
    /** A mount's footprint keeps at least this far from land. */
    private static final double MOUNT_LAND_CLEAR = 160.0;
    /**
     * A summit stands at least MOUNT_RELIEF above the floor under the upper half of its mount. An old mount that
     * would have to be set more than MOUNT_LIFT higher than its age makes it to stand out so is left out.
     */
    private static final double MOUNT_RELIEF = 12.0;
    private static final double MOUNT_LIFT = 6.0;
    /**
     * A mount is left out where more than this share of its footprint already stands above its summit, as where
     * a continental slope climbs over its landward side: it would not read as a mount.
     */
    private static final double MOUNT_BURIED = 0.02;
    /** Mounts of different chains keep this share of their reaches apart. */
    private static final double CHAIN_APART = 1.0;
    /**
     * The youngest summit lies this many blocks under the sea; older ones have sunk toward OLD_SUMMIT of
     * OceanDepth. Those that sank no deeper than GUYOT_SUMMIT were planed flat by the waves first.
     */
    private static final double YOUNG_SUMMIT_MIN = 2.0;
    private static final double YOUNG_SUMMIT_MAX = 5.0;
    private static final double OLD_SUMMIT = 0.75;
    private static final double GUYOT_SUMMIT = 0.55;
    private static final double GUYOT_PLATEAU_MIN = 0.35;
    private static final double GUYOT_PLATEAU_MAX = 0.5;
    private static final double PEAK_PLATEAU = 0.08;

    /**
     * Submarine canyons (Monterey, the Congo canyon) off the mouths of rivers carrying at least CANYON_FLOW
     * (blocks squared of rain-weighted catchment, per 16384-block world), no two heads closer than
     * CANYON_SPACING. Each is walked from CANYON_HEAD blocks offshore until it is CANYON_FOOT of the way down the
     * slope, at least CANYON_FOOT_MIN offshore and at least CANYON_MIN_LENGTH long, and ends where it opens onto
     * the slope, at least CANYON_KEEP long. A walk that has not got there within CANYON_LENGTH blocks is dropped.
     */
    private static final double CANYON_FLOW = 1.2e5;
    private static final double CANYON_SPACING = 600.0;
    private static final double CANYON_CAP = 28.0;
    private static final double CANYON_STEP = 16.0;
    private static final double CANYON_HEAD = KEPT;
    private static final double CANYON_FOOT = 0.7;
    private static final double CANYON_FOOT_MIN = 240.0;
    private static final double CANYON_MIN_LENGTH = 480.0;
    private static final double CANYON_KEEP = 320.0;
    private static final double CANYON_LENGTH = 1200.0;
    /**
     * A walk must gain at least CANYON_PROGRESS of a step in distance offshore per step, over the last
     * CANYON_PROGRESS_STEPS steps, or it is following a strait, an inlet or a channel and is dropped.
     */
    private static final double CANYON_PROGRESS = 0.5;
    private static final int CANYON_PROGRESS_STEPS = 6;
    private static final double CANYON_MEANDER = 0.55;
    private static final double CANYON_MEANDER_LENGTH = 260.0;
    /** Deepest incision for the smallest and the largest rivers, and the half-widths at the head and foot. */
    private static final double CANYON_CUT_MIN = 14.0;
    private static final double CANYON_CUT_MAX = 26.0;
    private static final double CANYON_HEAD_WIDTH = 36.0;
    private static final double CANYON_FOOT_WIDTH = 70.0;

    /**
     * Trenches (Mariana, Tonga) on the ocean side of island arcs, this many cone radii plus TRENCH_GAP blocks
     * from each cone and at least TRENCH_CLEAR from land, running one cone spacing past either end and
     * shallowing out over TRENCH_TAPER. The arc wall is steeper than the ocean wall, and the ocean floor bulges
     * up a little beyond it before it bends down into the trench.
     */
    private static final double TRENCH_OFFSET = 1.6;
    private static final double TRENCH_GAP = 220.0;
    private static final double TRENCH_CLEAR = 250.0;
    /**
     * Open ocean on the trench's ocean side: every point out to TRENCH_OPEN blocks across from the axis lies
     * TRENCH_CLEAR from land and inside the world, sampled every TRENCH_OPEN_STEP blocks.
     */
    private static final double TRENCH_OPEN = 600.0;
    private static final double TRENCH_OPEN_STEP = 100.0;
    /**
     * A trench is pushed at most this much further out to find that clearance. Only its longest clear stretch is
     * kept, and none at all if that is shorter than TRENCH_MIN_LENGTH.
     */
    private static final double TRENCH_PUSH = 600.0;
    private static final double TRENCH_MIN_LENGTH = 600.0;
    private static final double TRENCH_TAPER = 300.0;
    /** How far the run past each end bends back toward the arc, as a share of its length. */
    private static final double TRENCH_BEND = 0.4;
    private static final double TRENCH_ARC_WIDTH = 80.0;
    private static final double TRENCH_OCEAN_WIDTH = 150.0;
    private static final double OUTER_RISE = 4.0;
    private static final double OUTER_RISE_OFFSET = 120.0;
    private static final double OUTER_RISE_WIDTH = 100.0;
    /** Trench floors lie this share of OceanDepth down, but never lower than TRENCH_FLOOR above the bottom. */
    private static final double TRENCH_DEPTH = 1.2;
    private static final double TRENCH_FLOOR = 14.0;
    /** The highest a seamount's summit or a trench's outer rise may stand, relative to the sea. */
    private static final double HIGHEST = -YOUNG_SUMMIT_MIN;
    /** In a tile of an endless world, no canyon heads this near the tile's border, where the coast is remade. */
    private static final double SEAM_CLEAR = 640.0;

    private final int seed;
    private final Settings settings;
    private final Tectonics tectonics;
    private final int n;
    private final double dx;
    /** Half the world's width, from its centre to its edge. */
    private final double half;
    /** Where the middle of the grid lies in the world: the origin, unless the grid is a piece of an endless world. */
    private final double cx;
    private final double cz;
    /**
     * Blocks across the middle of the grid that seamount chains start in and canyons head in, or zero for all of
     * it: set for a tile of an endless world, whose margin belongs to its neighbours.
     */
    private final double core;
    private final int chainSeed;
    private final float[] h;
    private final boolean[] ocean;
    /** Distance offshore in blocks: positive at sea, negative on land. */
    private final float[] offshore;
    private final float[] weight;
    /** Width in blocks of the shelf and of the slope beyond it, at each sea node. */
    private final float[] shelfWidth;
    private final float[] slopeWidth;
    /**
     * Share of a trench's trough cut at each node, from one on the axis to zero at its walls' tops. The floor may
     * go deeper than OceanDepth wherever it is above zero.
     */
    private final float[] trench;
    /** Spill level of each sea node, which the depression fill leaves as it was; see {@link #spillLevels}. */
    private float[] spill;

    private final List<Seamount> seamounts = new ArrayList<>();
    private final List<Trench> trenches = new ArrayList<>();
    private final List<Canyon> canyons = new ArrayList<>();

    Seafloor(final int seed, final Settings settings, final Tectonics tectonics, final int n, final double dx,
             final float[] h, final boolean[] ocean, final float[] coast) {
        this(seed, settings, tectonics, n, dx, h, ocean, coast, 0.0, 0.0, 0.0, seed);
    }

    /**
     * A piece of an endless world, with its middle at {@code cx, cz}. {@code settings} are the whole world's, for
     * the widths they give the shelf and slope.
     */
    Seafloor(final int seed, final Settings settings, final Tectonics tectonics, final int n, final double dx,
             final float[] h, final boolean[] ocean, final float[] coast, final double cx, final double cz,
             final double core, final int chainSeed) {
        this.cx = cx;
        this.cz = cz;
        this.core = core;
        this.chainSeed = chainSeed;
        this.seed = seed;
        this.settings = settings;
        this.tectonics = tectonics;
        this.n = n;
        this.dx = dx;
        this.half = n * dx * 0.5;
        this.h = h;
        this.ocean = ocean;
        this.offshore = new float[n * n];
        this.weight = new float[n * n];
        this.shelfWidth = new float[n * n];
        this.slopeWidth = new float[n * n];
        this.trench = new float[n * n];

        for (int index = 0; index < offshore.length; index++) {
            offshore[index] = ocean[index] ? coast[index] : -coast[index];
        }
    }

    /** The low noise the plain sea floor swells by at a point, as {@link #depth} takes it. */
    static double relief(final int seed, final double x, final double z) {
        return Noise.fbm(seed + 71, x / 600.0, z / 600.0, 4, 0.5);
    }

    /**
     * Depth of the plain sea floor {@code distance} blocks offshore, before any clamp: a shelf, a slope and the
     * abyssal plain, with a swell of the given {@link #relief}. The shelf and slope widths are scaled by the two
     * shares given.
     */
    static double depth(final Settings settings, final double distance, final double relief,
                        final double shelfScale, final double slopeScale) {
        final double shelfWidth = settings.worldSize * SHELF_WIDTH * shelfScale;
        final double slopeWidth = settings.worldSize * SLOPE_WIDTH * slopeScale;
        final double shelfDepth = Math.min(SHELF_DEPTH, settings.oceanDepth * 0.3);
        final double abyss = settings.oceanDepth - shelfDepth - 1.0;

        final double deep = Noise.smoothstep(shelfWidth, shelfWidth + slopeWidth, distance);
        final double shelf = Math.pow(Noise.smoothstep(0.0, shelfWidth, distance), 0.8);
        final double swell = relief * (2.0 + deep * settings.oceanDepth * 0.12);

        return 1.0 + shelfDepth * shelf + abyss * deep * 0.88 + swell;
    }

    List<Seamount> seamounts() {
        return List.copyOf(seamounts);
    }

    List<Trench> trenches() {
        return List.copyOf(trenches);
    }

    List<Canyon> canyons() {
        return List.copyOf(canyons);
    }

    /**
     * Sculpts the sea floor in place. The heights must hold the plain profile. Returns the share of the sculpted
     * floor each node took: zero on land and within KEPT blocks of it, one from FULL blocks out. The relief is
     * that of the plain profile at each sea node.
     */
    float[] sculpt(final float[] discharge, final Volcano[] volcanoes, final List<List<double[]>> arcs,
                   final double[] relief) {
        final double scale = settings.worldSize / 16384.0;
        final double oceanDepth = settings.oceanDepth;
        final double trenchDepth = Math.min(oceanDepth * TRENCH_DEPTH,
                settings.seaLevel - settings.bottom - TRENCH_FLOOR);
        final float[] plain = h.clone();
        final double marginReach = margins(volcanoes, relief);

        // 2. Trenches cut the floor; 3. seamount chains raise it clear of them; 4. the bowls left are filled to
        // near their sills; 5. canyons cut the filled floor.
        for (final List<double[]> arc : arcs) {
            trench(arc, -trenchDepth);
        }
        seamountChains(scale, oceanDepth);
        fill(plain, marginReach);
        canyons(discharge, scale, oceanDepth);
        clamp(oceanDepth, trenchDepth);

        return weight;
    }

    /**
     * Plans a tile of an endless world: sculpts it as {@link #sculpt} would a whole world, with the trenches
     * given in place of those it would lay itself, so that its seamounts and canyons keep clear of them.
     */
    void plan(final float[] discharge, final Volcano[] volcanoes, final List<Trench> deeps, final double[] relief) {
        final double oceanDepth = settings.oceanDepth;
        final double trenchDepth = Math.min(oceanDepth * TRENCH_DEPTH, settings.seaLevel - settings.bottom - TRENCH_FLOOR);
        final float[] plain = h.clone();
        final double marginReach = margins(volcanoes, relief);
        for (final Trench deep : deeps) {
            trenches.add(deep);
            cut(deep, -trenchDepth);
        }
        seamountChains(settings.worldSize / 16384.0, oceanDepth);
        fill(plain, marginReach);
        canyons(discharge, settings.worldSize / 16384.0, oceanDepth);
    }

    /**
     * Sculpts a window of an endless world in place: its margins and abyssal hills, then the seamounts and canyons
     * given, which the tiles under the window planned, each in the same order whichever window is asked. Returns
     * the share of the sculpted floor each node took, as {@link #sculpt} does.
     */
    float[] sculpt(final Volcano[] volcanoes, final List<Trench> deeps, final List<Seamount> mounts,
                   final List<Canyon> cuts, final double[] relief) {
        final double trenchDepth = Math.min(settings.oceanDepth * TRENCH_DEPTH,
                settings.seaLevel - settings.bottom - TRENCH_FLOOR);
        margins(volcanoes, relief);
        for (final Trench deep : deeps) {
            trenches.add(deep);
            cut(deep, -trenchDepth);
        }
        for (final Seamount seamount : mounts) {
            seamounts.add(seamount);
            raise(seamount);
        }
        for (final Canyon canyon : cuts) {
            canyons.add(canyon);
            incise(canyon);
        }
        clamp(settings.oceanDepth, trenchDepth);

        return weight;
    }

    /** Clamps: under a block of water at least, and no deeper than the ocean or a trench floor. */
    private void clamp(final double oceanDepth, final double trenchDepth) {
        for (int index = 0; index < h.length; index++) {
            if (weight[index] <= 0f) continue;

            h[index] = (float) Noise.clamp(h[index], -limit(index, oceanDepth, trenchDepth), -1.0);
        }
    }

    /**
     * Margins and abyssal hills, blended in from the plain profile between KEPT and FULL. Returns how far
     * offshore the widest margin reaches.
     */
    private double margins(final Volcano[] volcanoes, final double[] relief) {
        final double oceanDepth = settings.oceanDepth;

        // 1. Margins and abyssal hills, blended in from the plain profile between KEPT and FULL, and only where
        // the sea has room for them.
        final float[] active = activeMargins(volcanoes);
        final float[] room = room();
        final double nominalShelf = settings.worldSize * SHELF_WIDTH;
        final double nominalSlope = settings.worldSize * SLOPE_WIDTH;
        final double marginReach = nominalShelf * PASSIVE_SHELF * (1.0 + SHELF_WANDER) + nominalSlope * PASSIVE_SLOPE;
        final double knee = oceanDepth * FLOOR_KNEE;
        final double give = oceanDepth - knee;

        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (!ocean[index]) continue;

                final double distance = offshore[index];
                final double x = positionX(i);
                final double z = positionZ(j);
                final double open = Noise.smoothstep(ROOM_NARROW, ROOM_OPEN, sampleCoarse(room, x, z));
                double shelfScale = PASSIVE_SHELF;
                double slopeScale = PASSIVE_SLOPE;
                if (distance < marginReach) {
                    final double margin = Noise.smoothstep(ACTIVE_FROM, ACTIVE_TO, sampleCoarse(active, x, z));
                    final double wander = Noise.clamp(
                            Noise.fbm(seed + 500, x / SHELF_WANDER_LENGTH, z / SHELF_WANDER_LENGTH, 2, 0.5) * 0.3,
                            -SHELF_WANDER, SHELF_WANDER);
                    shelfScale = Noise.lerp(PASSIVE_SHELF, ACTIVE_SHELF, margin) * (1.0 + wander);
                    slopeScale = Noise.lerp(PASSIVE_SLOPE, ACTIVE_SLOPE, margin);
                }
                shelfScale = Noise.lerp(1.0, shelfScale, open);
                slopeScale = Noise.lerp(1.0, slopeScale, open);

                shelfWidth[index] = (float) (nominalShelf * shelfScale);
                slopeWidth[index] = (float) (nominalSlope * slopeScale);
                if (distance <= KEPT) continue;

                final double deep = Noise.smoothstep(shelfWidth[index], shelfWidth[index] + slopeWidth[index],
                        distance);
                double depth = depth(settings, distance, relief[index], shelfScale, slopeScale);
                if (deep > 0.0) {
                    depth -= open * deep * HILL_HEIGHT * 2.0 * (hills(x, z) - HILL_MEAN);
                }
                if (depth > knee) {
                    depth = knee + give * Math.tanh((depth - knee) / give);
                }

                weight[index] = (float) Noise.smoothstep(KEPT, FULL, distance);
                h[index] += (float) ((-Math.max(1.0, depth) - h[index]) * weight[index]);
            }
        });

        return marginReach;
    }

    private double limit(final int index, final double oceanDepth, final double trenchDepth) {
        return trench[index] > 0f ? Math.max(oceanDepth, trenchDepth) : oceanDepth;
    }

    /**
     * Fills the closed bowls of the sculpted floor (see FILL_CLOSURE), given the plain profile and how far
     * offshore the open water begins. Trench troughs keep their depth, and sea within KEPT of land is left as it
     * is, though water still drains across it.
     */
    private void fill(final float[] plain, final double outlet) {
        spill = spillLevels(h, outlet);
        final float[] plainSpill = spillLevels(plain, outlet);
        final boolean[] seen = new boolean[n * n];
        final int[] members = new int[n * n];

        for (int start = 0; start < n * n; start++) {
            if (!ocean[start] || seen[start] || h[start] >= spill[start]) continue;

            // 1. The bowl: the nodes joined to this one under the same spill level.
            int count = 0;
            members[count++] = start;
            seen[start] = true;
            for (int head = 0; head < count; head++) {
                for (int side = 0; side < 4; side++) {
                    final int next = neighbour(members[head], side);
                    if (next < 0 || !ocean[next] || seen[next]) continue;
                    if (spill[next] != spill[start] || h[next] >= spill[next]) continue;

                    seen[next] = true;
                    members[count++] = next;
                }
            }

            // 2. How far the whole bowl must be made shallower for every sculpted node to keep within its
            // allowance. Trench troughs are left out.
            double shallower = 1.0;
            for (int k = 0; k < count; k++) {
                final int index = members[k];
                if (weight[index] <= 0f || trench[index] > 0f) continue;

                final double closure = spill[index] - h[index];
                final double allowed = Math.max(FILL_CLOSURE, plainSpill[index] - plain[index]);
                shallower = Math.min(shallower, allowed / closure);
            }
            if (shallower >= 1.0) continue;

            // 3. Raise it, never shallower than the plain profile's own bowl there.
            for (int k = 0; k < count; k++) {
                final int index = members[k];
                if (weight[index] <= 0f) continue;

                final double closure = spill[index] - h[index];
                final double plainClosure = plainSpill[index] - plain[index];
                final double raised = spill[index] - Math.max(closure * shallower, plainClosure);
                if (raised > h[index]) {
                    h[index] += (float) ((raised - h[index]) * (1.0 - trench[index]));
                }
            }
        }
    }

    /**
     * The spill level of every sea node, by a priority flood (Barnes, Lehman and Mulla) over the four neighbours:
     * the lowest height any path from the node to open water must climb to. Open water is the sea on the edge of
     * the world and every node at least {@code outlet} blocks offshore; a sea that reaches neither spills over its
     * shore. The heap orders nodes by level, then index; a node at or below the level it is reached at takes that
     * level straight away.
     */
    private float[] spillLevels(final float[] field, final double outlet) {
        final float[] levels = new float[n * n];
        final boolean[] done = new boolean[n * n];
        final int[] pending = new int[n * n];
        final LongHeapPriorityQueue heap = new LongHeapPriorityQueue(n * 16);

        // 1. Open water, flooding outward from its rim.
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (!ocean[index]) continue;
                if (i > 0 && j > 0 && i < n - 1 && j < n - 1 && offshore[index] < outlet) continue;

                levels[index] = field[index];
                done[index] = true;
            }
        }
        for (int index = 0; index < n * n; index++) {
            if (done[index] && rim(index, done)) {
                heap.enqueue(key(levels[index], index));
            }
        }
        flood(field, levels, done, heap, pending);

        // 2. A sea that reaches neither is closed by its own shores, so it would spill at the sea level.
        for (int index = 0; index < n * n; index++) {
            if (ocean[index] && !done[index]) {
                levels[index] = 0f;
            }
        }

        return levels;
    }

    /** True if a node has a sea node beside it that the flood has not reached. */
    private boolean rim(final int index, final boolean[] done) {
        for (int side = 0; side < 4; side++) {
            final int next = neighbour(index, side);
            if (next >= 0 && ocean[next] && !done[next]) return true;
        }

        return false;
    }

    private void flood(final float[] field, final float[] levels, final boolean[] done,
                       final LongHeapPriorityQueue heap, final int[] pending) {
        int waiting = 0;

        while (waiting > 0 || !heap.isEmpty()) {
            final int index = waiting > 0 ? pending[--waiting] : (int) heap.dequeueLong();
            for (int side = 0; side < 4; side++) {
                final int next = neighbour(index, side);
                if (next < 0 || !ocean[next] || done[next]) continue;

                done[next] = true;
                if (field[next] <= levels[index]) {
                    levels[next] = levels[index];
                    pending[waiting++] = next;
                } else {
                    levels[next] = field[next];
                    heap.enqueue(key(levels[next], next));
                }
            }
        }
    }

    /** The node beside one: 0 west, 1 east, 2 north, 3 south, or -1 off the edge of the world. */
    private int neighbour(final int index, final int side) {
        final int i = index % n;
        final int j = index / n;

        return switch (side) {
            case 0 -> i > 0 ? index - 1 : -1;
            case 1 -> i < n - 1 ? index + 1 : -1;
            case 2 -> j > 0 ? index - n : -1;
            default -> j < n - 1 ? index + n : -1;
        };
    }

    /** A heap key that orders by height, then by index: a float's bits made to sort as a signed int. */
    private static long key(final float height, final int index) {
        final int bits = Float.floatToIntBits(height);
        final int sortable = bits >= 0 ? bits : bits ^ 0x7fffffff;

        return ((long) sortable << 32) | index;
    }

    /**
     * How active the margin is, on a lattice of CELL nodes: from the mountain belts, the volcanic provinces and
     * the island volcanoes, spread over ACTIVE_SPREAD blocks.
     */
    private float[] activeMargins(final Volcano[] volcanoes) {
        final int m = n / CELL;
        final double cell = dx * CELL;
        final float[] active = new float[m * m];

        // 1. Mountain belts and volcanic provinces.
        IntStream.range(0, m).parallel().forEach(j -> {
            for (int i = 0; i < m; i++) {
                final double x = MacroBuilder.centre(i, cell, half) + cx;
                final double z = MacroBuilder.centre(j, cell, half) + cz;
                active[j * m + i] = (float) Math.max(
                        Noise.smoothstep(ACTIVE_OROGENY_FROM, ACTIVE_OROGENY_TO, tectonics.orogeny(x, z)),
                        Noise.smoothstep(ACTIVE_VOLCANIC_FROM, ACTIVE_VOLCANIC_TO, tectonics.volcanic(x, z)));
            }
        });

        // 2. The seas round island volcanoes.
        for (final Volcano volcano : volcanoes) {
            if (!volcano.island()) continue;

            final double reach = volcano.radius() * ISLAND_PASSIVE;
            final int i0 = Math.max(0, (int) Math.floor((volcano.x() - cx - reach + half) / cell));
            final int j0 = Math.max(0, (int) Math.floor((volcano.z() - cz - reach + half) / cell));
            final int i1 = Math.min(m - 1, (int) Math.ceil((volcano.x() - cx + reach + half) / cell));
            final int j1 = Math.min(m - 1, (int) Math.ceil((volcano.z() - cz + reach + half) / cell));
            for (int j = j0; j <= j1; j++) {
                for (int i = i0; i <= i1; i++) {
                    final double x = MacroBuilder.centre(i, cell, half) + cx;
                    final double z = MacroBuilder.centre(j, cell, half) + cz;
                    final double distance = Math.hypot(x - volcano.x(), z - volcano.z()) / volcano.radius();
                    final float island = (float) (1.0 - Noise.smoothstep(ISLAND_ACTIVE, ISLAND_PASSIVE, distance));
                    active[j * m + i] = Math.max(active[j * m + i], island);
                }
            }
        }

        // 3. Spread it, twice over.
        MacroBuilder.blur(active, m, Math.max(1, (int) Math.round(ACTIVE_SPREAD / cell)), 2);

        return active;
    }

    /**
     * Room on a lattice of CELL nodes: the greatest distance offshore within ROOM_REACH blocks either way along
     * each axis, softened over a cell either side.
     */
    private float[] room() {
        final int m = n / CELL;
        final float[] room = new float[m * m];
        final float[] scratch = new float[m * m];
        Arrays.fill(room, -Float.MAX_VALUE);

        // 1. The furthest offshore in each cell.
        for (int index = 0; index < offshore.length; index++) {
            final int cell = Math.min(m - 1, (index / n) / CELL) * m + Math.min(m - 1, (index % n) / CELL);
            room[cell] = Math.max(room[cell], offshore[index]);
        }

        // 2. Dilated over the reach, along rows and then columns.
        final int reach = Math.max(1, (int) Math.round(ROOM_REACH / (dx * CELL)));
        for (int j = 0; j < m; j++) {
            for (int i = 0; i < m; i++) {
                float most = -Float.MAX_VALUE;
                for (int d = Math.max(0, i - reach); d <= Math.min(m - 1, i + reach); d++) {
                    most = Math.max(most, room[j * m + d]);
                }
                scratch[j * m + i] = most;
            }
        }
        for (int j = 0; j < m; j++) {
            for (int i = 0; i < m; i++) {
                float most = -Float.MAX_VALUE;
                for (int d = Math.max(0, j - reach); d <= Math.min(m - 1, j + reach); d++) {
                    most = Math.max(most, scratch[d * m + i]);
                }
                room[j * m + i] = most;
            }
        }

        // 3. Softened.
        MacroBuilder.blur(room, m, 1, 1);

        return room;
    }

    /** A field on the lattice of CELL nodes, sampled at a world position. */
    private double sampleCoarse(final float[] field, final double x, final double z) {
        final double cell = dx * CELL;

        return MacroBuilder.bilinear(field, n / CELL, MacroBuilder.gridCoord(x - cx, cell, half),
                MacroBuilder.gridCoord(z - cz, cell, half));
    }

    /** Ridged noise in [0, 1] drawn out along a grain that turns slowly across the map. */
    private double hills(final double x, final double z) {
        final double turn = Math.PI * Noise.fbm(seed + 501, x / HILL_TURN_LENGTH, z / HILL_TURN_LENGTH, 2, 0.5);
        double sum = 0.0;
        double total = 0.0;

        // Three fixed grains a sixth of a turn apart, each weighted by how near it lies to the local direction, so
        // the grain turns without the noise ever being sheared.
        for (int k = 0; k < 3; k++) {
            final double grain = k * Math.PI / 3.0;
            final double share = Math.pow(Math.max(0.0, Math.cos(2.0 * (turn - grain))), 3.0);
            if (share < 1e-3) continue;

            final double cos = Math.cos(grain);
            final double sin = Math.sin(grain);
            final double along = (x * cos + z * sin) / (HILL_ACROSS * HILL_STRETCH);
            final double across = (z * cos - x * sin) / HILL_ACROSS;
            sum += share * Noise.ridged(seed + 502 + k, along, across, 3, 0.5);
            total += share;
        }

        return sum / total;
    }

    /**
     * Hotspot chains. Each starts from an origin in open ocean with its youngest, tallest mount and runs along a
     * gently curving line, each mount older and sunk deeper than the last. The whole chain is laid out first and
     * only built if its youngest mount and at least MOUNTS_MIN in all find room.
     */
    private void seamountChains(final double scale, final double oceanDepth) {
        final int chains = Math.max(1, (int) Math.round(CHAINS * scale * scale));
        final double half = settings.halfSize();
        final List<double[]> planned = new ArrayList<>();

        for (int chain = 0, attempt = 0; chain < chains && attempt < chains * CHAIN_ATTEMPTS; attempt++) {
            double x = (Noise.hash01(chainSeed + 505, attempt, 0) - 0.5) * 1.7 * half;
            double z = (Noise.hash01(chainSeed + 505, attempt, 1) - 0.5) * 1.7 * half;
            if (core > 0.0) {
                x = cx + (Noise.hash01(chainSeed + 505, attempt, 0) - 0.5) * core;
                z = cz + (Noise.hash01(chainSeed + 505, attempt, 1) - 0.5) * core;
            }
            if (sample(offshore, x, z) < CHAIN_OFFSHORE) continue;

            // 1. Lay the chain out, keeping the mounts that have room.
            double heading = Noise.hash01(chainSeed + 505, attempt, 2) * Math.PI * 2.0;
            final double turn = (Noise.hash01(chainSeed + 505, attempt, 3) - 0.5) * 0.3;
            final int mounts = MOUNTS_MIN
                    + (int) (Noise.hash01(chainSeed + 505, attempt, 4) * (MOUNTS_MAX - MOUNTS_MIN + 1));
            final double young = Noise.lerp(YOUNG_SUMMIT_MIN, YOUNG_SUMMIT_MAX, Noise.hash01(chainSeed + 505, attempt, 5));
            double radius = Noise.lerp(MOUNT_RADIUS_MIN, MOUNT_RADIUS_MAX, Noise.hash01(chainSeed + 506, attempt, 0));
            planned.clear();
            for (int mount = 0; mount < mounts; mount++) {
                final double next = Noise.lerp(MOUNT_RADIUS_MIN, MOUNT_RADIUS_MAX,
                        Noise.hash01(chainSeed + 506, attempt, mount + 1));
                final double age = mount / (mounts - 1.0);
                final double jitter = mount == 0
                        ? 0.0
                        : (Noise.hash01(chainSeed + 507, attempt, mount) - 0.5) * 0.08 * oceanDepth;
                final double summit = Math.max(YOUNG_SUMMIT_MIN,
                        Noise.lerp(young, OLD_SUMMIT * oceanDepth, Math.pow(age, 0.85)) + jitter);
                final double top = Math.max(-summit, floorUnder(x, z, radius) + MOUNT_RELIEF);
                if (hasRoom(x, z, radius * Seamount.REACH) && (mount == 0 || top <= -summit + MOUNT_LIFT)
                        && buried(x, z, radius, Math.min(HIGHEST, top)) <= MOUNT_BURIED) {
                    planned.add(new double[] {x, z, radius, summit, mount});
                }

                final double apart = Noise.hash01(chainSeed + 506, attempt, mount + 64);
                final double spacing = (radius + next) * 0.5 * Noise.lerp(MOUNT_SPACING_MIN, MOUNT_SPACING_MAX, apart);
                x += Math.cos(heading) * spacing;
                z += Math.sin(heading) * spacing;
                heading += turn;
                radius = next;
            }
            if (planned.size() < MOUNTS_MIN || planned.getFirst()[4] != 0.0) continue;

            // 2. Build it. A summit that would barely stand above the floor round it is set a little higher, and
            // an old mount that the younger ones' flanks have lifted too far is left out after all.
            final int[] box = footprints(planned);
            final float[] saved = copyBox(box);
            final int before = seamounts.size();
            for (final double[] plan : planned) {
                final int mount = (int) plan[4];
                final double floor = floorUnder(plan[0], plan[1], plan[2]);
                if (mount > 0 && floor + MOUNT_RELIEF > -plan[3] + MOUNT_LIFT) continue;

                final double top = Math.min(HIGHEST, Math.max(-plan[3], floor + MOUNT_RELIEF));
                final boolean guyot = mount > 0 && -top < GUYOT_SUMMIT * oceanDepth;
                final double flat = Noise.hash01(chainSeed + 507, attempt, mount + 64);
                final double plateau = guyot ? Noise.lerp(GUYOT_PLATEAU_MIN, GUYOT_PLATEAU_MAX, flat) : PEAK_PLATEAU;
                final Seamount seamount = new Seamount(plan[0], plan[1], plan[2], top, plateau,
                        Noise.hash(chainSeed + 507, attempt, mount + 128));
                seamounts.add(seamount);
                raise(seamount);
            }

            // 3. A chain left with too few mounts is taken down again.
            if (seamounts.size() - before < MOUNTS_MIN) {
                pasteBox(box, saved);
                seamounts.subList(before, seamounts.size()).clear();
                continue;
            }

            chain++;
        }
    }

    /**
     * True if a mount reaching this far from its centre lies inside the world, clear of land, of trenches and of
     * the mounts of the chains already built.
     */
    private boolean hasRoom(final double x, final double z, final double reach) {
        final double half = core > 0.0 ? this.half - 4.0 * dx : settings.halfSize() * 0.94;
        if (Math.max(Math.abs(x - cx), Math.abs(z - cz)) >= half - reach) return false;
        if (sample(offshore, x, z) <= reach + MOUNT_LAND_CLEAR) return false;

        final double[] near = new double[3];
        for (final Trench made : trenches) {
            nearest(made.xs(), made.zs(), x, z, near);
            if (Math.abs(near[0]) < reach + TRENCH_OCEAN_WIDTH) return false;
        }
        for (final Seamount other : seamounts) {
            final double apart = (reach + other.radius() * Seamount.REACH) * CHAIN_APART;
            if (Math.hypot(x - other.x(), z - other.z()) < apart) return false;
        }

        return true;
    }

    /** The highest of the floor at a mount's centre and round it halfway to its foot. */
    private double floorUnder(final double x, final double z, final double radius) {
        double floor = sample(h, x, z);

        for (int k = 0; k < 8; k++) {
            final double angle = k * Math.PI / 4.0;
            floor = Math.max(floor, sample(h, x + Math.cos(angle) * radius * 0.5, z + Math.sin(angle) * radius * 0.5));
        }

        return floor;
    }

    /** Share of the sea nodes within a mount's reach where the floor stands above {@code top}. */
    private double buried(final double x, final double z, final double radius, final double top) {
        final double reach = radius * Seamount.REACH;
        final int[] counts = new int[2];

        forBox(x - reach, z - reach, x + reach, z + reach, (index, px, pz) -> {
            if (Math.hypot(px - x, pz - z) > reach) return;

            counts[0]++;
            if (h[index] > top) {
                counts[1]++;
            }
        });

        return counts[0] == 0 ? 0.0 : counts[1] / (double) counts[0];
    }

    /** The node box {i0, j0, i1, j1} round the reaches of planned mounts {x, z, radius, ...}. */
    private int[] footprints(final List<double[]> planned) {
        final int[] box = {n - 1, n - 1, 0, 0};

        for (final double[] plan : planned) {
            final double reach = plan[2] * Seamount.REACH;
            box[0] = Math.min(box[0], Math.max(0, (int) Math.floor(gridX(plan[0] - reach))));
            box[1] = Math.min(box[1], Math.max(0, (int) Math.floor(gridZ(plan[1] - reach))));
            box[2] = Math.max(box[2], Math.min(n - 1, (int) Math.ceil(gridX(plan[0] + reach))));
            box[3] = Math.max(box[3], Math.min(n - 1, (int) Math.ceil(gridZ(plan[1] + reach))));
        }

        return box;
    }

    private float[] copyBox(final int[] box) {
        final int width = box[2] - box[0] + 1;
        final float[] copy = new float[width * (box[3] - box[1] + 1)];

        for (int j = box[1]; j <= box[3]; j++) {
            System.arraycopy(h, j * n + box[0], copy, (j - box[1]) * width, width);
        }

        return copy;
    }

    private void pasteBox(final int[] box, final float[] copy) {
        final int width = box[2] - box[0] + 1;

        for (int j = box[1]; j <= box[3]; j++) {
            System.arraycopy(copy, (j - box[1]) * width, h, j * n + box[0], width);
        }
    }

    private void raise(final Seamount seamount) {
        final double reach = seamount.radius() * Seamount.REACH;

        final double x0 = seamount.x() - reach;
        final double z0 = seamount.z() - reach;
        forBox(x0, z0, seamount.x() + reach, seamount.z() + reach, (index, x, z) -> {
            if (weight[index] <= 0f || h[index] >= seamount.top()) return;

            final double rise = seamount.rise(x, z);
            h[index] += (float) ((seamount.top() - h[index]) * rise * weight[index]);
        });
    }

    /**
     * Canyons off the largest river mouths: each traced seaward from the mouth across the rising distance
     * offshore, with a gentle meander, and cut as a parabolic gorge whose floor never rises seaward.
     */
    private void canyons(final float[] discharge, final double scale, final double oceanDepth) {
        final double flow = CANYON_FLOW * scale * scale;
        final int cap = Math.max(1, (int) Math.round(CANYON_CAP * scale * scale));

        // Mouths by discharge, largest first; ties fall to the lower index so the order is fixed.
        final List<Integer> mouths = new ArrayList<>();
        for (int index = 0; index < discharge.length; index++) {
            if (ocean[index] && discharge[index] >= flow && (core <= 0.0 || Math.max(
                    Math.abs(positionX(index % n) - cx), Math.abs(positionZ(index / n) - cz)) < core * 0.5 - SEAM_CLEAR)) {
                mouths.add(index);
            }
        }
        mouths.sort((a, b) -> discharge[a] != discharge[b]
                ? Float.compare(discharge[b], discharge[a])
                : Integer.compare(a, b));
        final double largest = mouths.isEmpty() ? flow : discharge[mouths.get(0)];

        final List<double[]> heads = new ArrayList<>();
        for (final int mouth : mouths) {
            if (canyons.size() >= cap) break;

            final double x = positionX(mouth % n);
            final double z = positionZ(mouth / n);
            boolean crowded = false;
            for (final double[] head : heads) {
                crowded |= Math.hypot(head[0] - x, head[1] - z) < CANYON_SPACING;
            }
            if (crowded) continue;

            final double size = Noise.smoothstep(Math.log(flow), Math.log(Math.max(largest, flow * 1.01)),
                    Math.log(discharge[mouth]));
            final double cut = Noise.lerp(CANYON_CUT_MIN, CANYON_CUT_MAX, size);
            final Canyon canyon = traceCanyon(x, z, cut, canyons.size(), oceanDepth);
            if (canyon == null) continue;

            heads.add(new double[] {x, z});
            canyons.add(canyon);
            incise(canyon);
        }
    }

    /**
     * Traces one canyon from a river mouth, or returns null if its walk never gets down the slope (it falls back
     * toward land, stops gaining distance offshore, runs into an earlier canyon or a seamount, or runs too long)
     * or if it opens onto the slope too soon.
     */
    private Canyon traceCanyon(final double mouthX, final double mouthZ, final double cut, final int number,
                               final double oceanDepth) {
        final List<double[]> path = new ArrayList<>();
        final int steps = (int) (2.0 * CANYON_LENGTH / CANYON_STEP);
        final double[] reached = new double[steps];
        double x = mouthX;
        double z = mouthZ;
        double heading = Double.NaN;
        double furthest = 0.0;
        boolean footed = false;

        // 1. Walk down the gradient of the distance offshore. The path starts at the head and ends at the foot.
        for (int step = 0; step < steps; step++) {
            final double distance = sample(offshore, x, z);
            if (distance < furthest - 2.0 * CANYON_STEP) return null;

            reached[step] = distance;
            final int back = step - CANYON_PROGRESS_STEPS;
            if (back >= 0 && distance - reached[back] < CANYON_PROGRESS * CANYON_STEP * CANYON_PROGRESS_STEPS) {
                return null;
            }

            furthest = Math.max(furthest, distance);
            if (distance >= CANYON_HEAD) {
                if (blocked(x, z)) return null;

                path.add(new double[] {x, z});
            }

            final int node = node(x, z);
            final double length = Math.max(0, path.size() - 1) * CANYON_STEP;
            final double foot = Math.max(CANYON_FOOT_MIN, shelfWidth[node] + CANYON_FOOT * slopeWidth[node]);
            if (distance >= foot && length >= CANYON_MIN_LENGTH) {
                footed = true;
                break;
            }
            if (length >= CANYON_LENGTH) return null;

            final double gx = sample(offshore, x + 8.0, z) - sample(offshore, x - 8.0, z);
            final double gz = sample(offshore, x, z + 8.0) - sample(offshore, x, z - 8.0);
            if (Math.hypot(gx, gz) < 16.0 * 0.3) return null;

            final double meander = CANYON_MEANDER
                    * Noise.simplex(seed + 508, step * CANYON_STEP / CANYON_MEANDER_LENGTH, number * 3.7);
            final double want = Math.atan2(gz, gx) + meander;
            heading = Double.isNaN(heading) ? want : heading + 0.5 * Math.IEEEremainder(want - heading, Math.PI * 2.0);
            x += Math.cos(heading) * CANYON_STEP;
            z += Math.sin(heading) * CANYON_STEP;
        }

        if (!footed) return null;

        // 2. The thalweg: the incision, faded in by the blend weight, grows from the head and fades out toward the
        // foot. It stops at OceanDepth, never rises seaward, and never lies below the floor at the foot, so the
        // canyon opens out onto the slope there or sooner, as at a trench's wall.
        final int count = path.size();
        final double[] xs = new double[count];
        final double[] zs = new double[count];
        final double[] floor = new double[count];
        final double[] thalweg = new double[count];
        final double[] halfWidths = new double[count];
        for (int k = 0; k < count; k++) {
            final double u = k / (count - 1.0);
            final double incision = cut * Noise.smoothstep(0.0, 0.3, u) * (1.0 - Noise.smoothstep(0.75, 1.0, u));
            xs[k] = path.get(k)[0];
            zs[k] = path.get(k)[1];
            floor[k] = sample(h, xs[k], zs[k]);
            thalweg[k] = Math.max(-oceanDepth, floor[k] - incision * sample(weight, xs[k], zs[k]));
            if (k > 0) {
                thalweg[k] = Math.min(thalweg[k], thalweg[k - 1]);
            }
            halfWidths[k] = Noise.lerp(CANYON_HEAD_WIDTH, CANYON_FOOT_WIDTH, u);
        }

        for (int k = 0; k < count; k++) {
            thalweg[k] = Math.max(thalweg[k], floor[count - 1]);
        }

        // 3. It ends where it opens onto the slope. One that runs down into a closed bowl instead stays within
        // FILL_CLOSURE of the bowl's sill, down to its last point, and ends where it opens onto the bowl's side.
        // One that ends too soon would be a pit, not a gorge.
        int end = opening(floor, thalweg);
        final double sill = sample(spill, xs[end], zs[end]) - FILL_CLOSURE;
        if (floor[end] < sill) {
            for (int k = 0; k < count; k++) {
                thalweg[k] = Math.max(thalweg[k], sill);
            }
            end = opening(floor, thalweg);
        }
        if (end * CANYON_STEP < CANYON_KEEP) return null;

        thalweg[end] = Math.max(floor[end], Math.min(sill, thalweg[end - 1]));

        return new Canyon(Arrays.copyOf(xs, end + 1), Arrays.copyOf(zs, end + 1), Arrays.copyOf(thalweg, end + 1),
                Arrays.copyOf(halfWidths, end + 1));
    }

    /**
     * Where a canyon opens onto the slope: the first point, once the incision fades, where the floor ahead lies
     * no higher than the canyon's own, or sooner where the floor falls away below it; else its last point.
     */
    private static int opening(final double[] floor, final double[] thalweg) {
        final int count = floor.length;

        for (int k = 1; k < count; k++) {
            if ((k / (count - 1.0) >= 0.75 && floor[k] <= thalweg[k - 1]) || floor[k] < thalweg[k]) return k;
        }

        return count - 1;
    }

    /** True if a point lies within an earlier canyon's walls or near a seamount's foot. */
    private boolean blocked(final double x, final double z) {
        final double[] near = new double[3];

        for (final Canyon earlier : canyons) {
            nearest(earlier.xs(), earlier.zs(), x, z, near);
            final int segment = (int) near[1];
            final double halfWidth = Noise.lerp(earlier.halfWidth(segment), earlier.halfWidth(segment + 1), near[2]);
            if (Math.abs(near[0]) < halfWidth + CANYON_HEAD_WIDTH) return true;
        }
        for (final Seamount seamount : seamounts) {
            final double reach = seamount.radius() * Seamount.REACH + CANYON_FOOT_WIDTH;
            if (Math.hypot(x - seamount.x(), z - seamount.z()) < reach) return true;
        }

        return false;
    }

    /** Cuts a canyon: a parabola from the thalweg up to the floor at its walls. The blend is in the thalweg. */
    private void incise(final Canyon canyon) {
        final double[] xs = canyon.xs();
        final double[] zs = canyon.zs();
        final double reach = CANYON_FOOT_WIDTH + dx;

        forBoxParallel(min(xs) - reach, min(zs) - reach, max(xs) + reach, max(zs) + reach, (index, x, z, near) -> {
            if (weight[index] <= 0f) return;

            nearest(xs, zs, x, z, near);
            final int segment = (int) near[1];
            final double t = near[2];
            final double floor = Noise.lerp(canyon.thalweg(segment), canyon.thalweg(segment + 1), t);
            final double halfWidth = Noise.lerp(canyon.halfWidth(segment), canyon.halfWidth(segment + 1), t);
            final double across = Math.abs(near[0]) / halfWidth;
            if (across >= 1.0 || floor >= h[index]) return;

            h[index] = (float) (floor + (h[index] - floor) * across * across);
        });
    }

    /**
     * The trench beside one island arc, given as its cones {x, z, radius} in order. It runs parallel to the arc
     * on whichever side lies further from land, and only where open ocean lies beyond it.
     */
    private void trench(final List<double[]> arc, final double floor) {
        final Trench made = lay(arc);
        if (made != null) {
            trenches.add(made);
            cut(made, floor);
        }
    }

    /** Where the trench beside an arc runs, or null if there is no room for one. Only the distances offshore are read. */
    Trench lay(final List<double[]> arc) {
        final int cones = arc.size();
        if (cones < 2) return null;

        // 1. A normal at each cone, square to the arc there.
        final double[][] normals = new double[cones][2];
        for (int k = 0; k < cones; k++) {
            final double[] from = arc.get(Math.max(0, k - 1));
            final double[] to = arc.get(Math.min(cones - 1, k + 1));
            final double length = Math.max(1e-6, Math.hypot(to[0] - from[0], to[1] - from[1]));
            normals[k][0] = -(to[1] - from[1]) / length;
            normals[k][1] = (to[0] - from[0]) / length;
        }

        // 2. The side away from land.
        final int middle = cones / 2;
        double side = 1.0;
        double best = Double.NEGATIVE_INFINITY;
        final int before = middle - 1 + cones % 2;
        for (int s = -1; s <= 1; s += 2) {
            final double mx = (offset(arc, normals, before, s, 0.0, 0) + offset(arc, normals, middle, s, 0.0, 0)) * 0.5;
            final double mz = (offset(arc, normals, before, s, 0.0, 1) + offset(arc, normals, middle, s, 0.0, 1)) * 0.5;
            final double distance = sample(offshore, mx, mz);
            if (distance > best) {
                best = distance;
                side = s;
            }
        }

        // 3. The axis, kept to its longest stretch clear of land with open ocean beyond. Where the arc lies in a
        // narrow sea that stretch grows as the axis is pushed further out, up to TRENCH_PUSH.
        List<double[]> kept = List.of();
        for (double extra = 0.0; extra <= TRENCH_PUSH; extra += 40.0) {
            final List<double[]> axis = axis(arc, normals, side, extra);
            final List<double[]> clear = clearStretch(axis);
            if (length(clear) > length(kept)) {
                kept = clear;
            }
            if (clear.size() == axis.size()) break;
        }
        if (length(kept) < TRENCH_MIN_LENGTH) return null;

        final double[] xs = new double[kept.size()];
        final double[] zs = new double[kept.size()];
        for (int k = 0; k < xs.length; k++) {
            xs[k] = kept.get(k)[0];
            zs[k] = kept.get(k)[1];
        }

        return new Trench(xs, zs);
    }

    /** Cuts a trench: an asymmetric trough, and the outer rise on the ocean side, which lifts nothing above HIGHEST. */
    private void cut(final Trench made, final double floor) {
        final double[] xs = made.xs();
        final double[] zs = made.zs();
        final double[] along = new double[xs.length];
        for (int k = 1; k < xs.length; k++) {
            along[k] = along[k - 1] + Math.hypot(xs[k] - xs[k - 1], zs[k] - zs[k - 1]);
        }
        final double length = along[xs.length - 1];
        final double reach = TRENCH_OCEAN_WIDTH + OUTER_RISE_OFFSET + 2.0 * OUTER_RISE_WIDTH;

        forBoxParallel(min(xs) - reach, min(zs) - reach, max(xs) + reach, max(zs) + reach, (index, x, z, near) -> {
            if (weight[index] <= 0f) return;

            nearest(xs, zs, x, z, near);
            final int segment = (int) near[1];
            final double position = Noise.lerp(along[segment], along[segment + 1], near[2]);
            final double taper = Noise.smoothstep(0.0, TRENCH_TAPER, Math.min(position, length - position));
            if (taper <= 0.0) return;

            final double across = near[0];
            final double trough = across < 0.0
                    ? 1.0 - Noise.smoothstep(0.0, TRENCH_ARC_WIDTH, -across)
                    : 1.0 - Noise.smoothstep(0.0, TRENCH_OCEAN_WIDTH, across);
            final double bulge = (across - TRENCH_OCEAN_WIDTH - OUTER_RISE_OFFSET) / OUTER_RISE_WIDTH;
            final double rise = across > 0.0 ? OUTER_RISE * Math.exp(-bulge * bulge) : 0.0;

            final double was = h[index];
            final double cut = floor < was ? (floor - was) * trough * taper : 0.0;
            final double lifted = was + (cut + rise * taper) * weight[index];
            h[index] = (float) Math.min(lifted, Math.max(was, HIGHEST));
            if (trough * taper > 1e-3) {
                trench[index] = Math.max(trench[index], (float) (trough * taper));
            }
        });
    }

    /**
     * The axis of a trench pushed {@code extra} further out than the cones' offset: through the offset points, run
     * on past either end, rounded off and set with points no more than two nodes apart, with the ocean on the side
     * of each segment's normal {@code (-dz, dx)}.
     */
    private List<double[]> axis(final List<double[]> arc, final double[][] normals, final double side,
                                final double extra) {
        final int cones = arc.size();
        final List<double[]> axis = new ArrayList<>();
        for (int k = 0; k < cones; k++) {
            axis.add(new double[] {offset(arc, normals, k, side, extra, 0), offset(arc, normals, k, side, extra, 1)});
        }

        final double[] first = beyond(axis.get(0), axis.get(1), arc.get(0), arc.get(1), normals[0], side);
        final double[] last = beyond(axis.get(cones - 1), axis.get(cones - 2), arc.get(cones - 1), arc.get(cones - 2),
                normals[cones - 1], side);
        if (first != null) {
            axis.addFirst(first);
        }
        if (last != null) {
            axis.addLast(last);
        }

        final List<double[]> smooth = chaikin(chaikin(side < 0.0 ? axis.reversed() : axis));
        final List<double[]> dense = new ArrayList<>();
        for (int k = 0; k < smooth.size() - 1; k++) {
            final double[] a = smooth.get(k);
            final double[] b = smooth.get(k + 1);
            final int steps = Math.max(1, (int) Math.ceil(Math.hypot(b[0] - a[0], b[1] - a[1]) / (2.0 * dx)));
            for (int step = 0; step < steps; step++) {
                final double t = step / (double) steps;
                dense.add(new double[] {Noise.lerp(a[0], b[0], t), Noise.lerp(a[1], b[1], t)});
            }
        }
        dense.add(smooth.getLast());

        return dense;
    }

    /**
     * The longest run of an axis's points that all lie at least TRENCH_CLEAR offshore, with open ocean inside the
     * world on their ocean side out to TRENCH_OPEN.
     */
    private List<double[]> clearStretch(final List<double[]> line) {
        int bestFrom = 0;
        int bestTo = 0;
        int from = 0;

        for (int k = 0; k <= line.size(); k++) {
            if (k < line.size() && clear(line, k)) continue;

            if (k - from > bestTo - bestFrom) {
                bestFrom = from;
                bestTo = k;
            }
            from = k + 1;
        }

        return line.subList(bestFrom, bestTo);
    }

    private boolean clear(final List<double[]> line, final int k) {
        final double[] point = line.get(k);
        final double[] from = line.get(Math.max(0, k - 1));
        final double[] to = line.get(Math.min(line.size() - 1, k + 1));
        final double length = Math.max(1e-6, Math.hypot(to[0] - from[0], to[1] - from[1]));
        final double nx = -(to[1] - from[1]) / length;
        final double nz = (to[0] - from[0]) / length;
        final double edge = core > 0.0 ? half - 4.0 * dx : settings.halfSize() * 0.97;

        for (double out = 0.0; out <= TRENCH_OPEN; out += TRENCH_OPEN_STEP) {
            final double x = point[0] + nx * out;
            final double z = point[1] + nz * out;
            if (Math.max(Math.abs(x - cx), Math.abs(z - cz)) > edge || sample(offshore, x, z) < TRENCH_CLEAR) return false;
        }

        return true;
    }

    private static double length(final List<double[]> line) {
        double length = 0.0;
        for (int k = 1; k < line.size(); k++) {
            length += Math.hypot(line.get(k)[0] - line.get(k - 1)[0], line.get(k)[1] - line.get(k - 1)[1]);
        }

        return length;
    }

    /** Coordinate {@code axis} (0 for X, 1 for Z) of cone {@code k} offset out to the trench on {@code side}. */
    private static double offset(final List<double[]> arc, final double[][] normals, final int k, final double side,
                                 final double extra, final int axis) {
        final double[] cone = arc.get(k);
        return cone[axis] + side * normals[k][axis] * (cone[2] * TRENCH_OFFSET + TRENCH_GAP + extra);
    }

    /**
     * The point up to one cone spacing beyond an end of the axis, carrying on the line of the last stretch but
     * bending back toward the arc, as trenches curve round the ends of theirs. It is cut short where it would
     * come within TRENCH_CLEAR of land or near the edge of the world, and is null if too little of it is clear.
     */
    private double[] beyond(final double[] end, final double[] before, final double[] lastCone,
                            final double[] previousCone, final double[] normal, final double side) {
        final double spacing = Math.hypot(lastCone[0] - previousCone[0], lastCone[1] - previousCone[1]);
        final double length = Math.max(1e-6, Math.hypot(end[0] - before[0], end[1] - before[1]));
        final double bx = (end[0] - before[0]) / length - TRENCH_BEND * side * normal[0];
        final double bz = (end[1] - before[1]) / length - TRENCH_BEND * side * normal[1];
        final double ux = bx / Math.hypot(bx, bz);
        final double uz = bz / Math.hypot(bx, bz);
        final double edge = (core > 0.0 ? half - 4.0 * dx : settings.halfSize() * 0.94) - TRENCH_OCEAN_WIDTH;

        final double step = spacing / 8.0;
        double reach = 0.0;
        while (reach < spacing - 1e-6) {
            final double x = end[0] + ux * (reach + step);
            final double z = end[1] + uz * (reach + step);
            if (Math.max(Math.abs(x), Math.abs(z)) > edge || sample(offshore, x, z) < TRENCH_CLEAR) break;

            reach += step;
        }

        return reach < spacing * 0.25 ? null : new double[] {end[0] + ux * reach, end[1] + uz * reach};
    }

    /** One round of Chaikin corner cutting, keeping both ends. */
    private static List<double[]> chaikin(final List<double[]> line) {
        final List<double[]> cut = new ArrayList<>();
        cut.add(line.get(0));
        for (int k = 0; k < line.size() - 1; k++) {
            final double[] a = line.get(k);
            final double[] b = line.get(k + 1);
            cut.add(new double[] {a[0] * 0.75 + b[0] * 0.25, a[1] * 0.75 + b[1] * 0.25});
            cut.add(new double[] {a[0] * 0.25 + b[0] * 0.75, a[1] * 0.25 + b[1] * 0.75});
        }
        cut.add(line.get(line.size() - 1));

        return cut;
    }

    /**
     * The point of a polyline nearest a position: {signed distance, segment, share along the segment}. The
     * distance is positive on the side of the segment's normal {@code (-dz, dx)}.
     */
    private static void nearest(final double[] xs, final double[] zs, final double x, final double z,
                                final double[] out) {
        double best = Double.POSITIVE_INFINITY;

        for (int k = 0; k < xs.length - 1; k++) {
            final double sx = xs[k + 1] - xs[k];
            final double sz = zs[k + 1] - zs[k];
            final double length = Math.max(1e-9, sx * sx + sz * sz);
            final double t = Noise.clamp(((x - xs[k]) * sx + (z - zs[k]) * sz) / length, 0.0, 1.0);
            final double px = x - (xs[k] + sx * t);
            final double pz = z - (zs[k] + sz * t);
            final double distance = px * px + pz * pz;
            if (distance < best) {
                best = distance;
                final double sign = -sz * px + sx * pz >= 0.0 ? 1.0 : -1.0;
                out[0] = sign * Math.sqrt(distance);
                out[1] = k;
                out[2] = t;
            }
        }
    }

    private interface NodeAction {
        void apply(int index, double x, double z);
    }

    /** A node action with its own scratch for {@link #nearest(double[], double[], double, double, double[])}. */
    private interface NearAction {
        void apply(int index, double x, double z, double[] near);
    }

    /** Visits every sea node whose centre lies in a box of world coordinates. */
    private void forBox(final double x0, final double z0, final double x1, final double z1, final NodeAction action) {
        final int i0 = Math.max(0, (int) Math.floor(gridX(x0)));
        final int j0 = Math.max(0, (int) Math.floor(gridZ(z0)));
        final int i1 = Math.min(n - 1, (int) Math.ceil(gridX(x1)));
        final int j1 = Math.min(n - 1, (int) Math.ceil(gridZ(z1)));

        for (int j = j0; j <= j1; j++) {
            for (int i = i0; i <= i1; i++) {
                final int index = j * n + i;
                if (ocean[index]) {
                    action.apply(index, positionX(i), positionZ(j));
                }
            }
        }
    }

    /**
     * Visits every sea node whose centre lies in a box of world coordinates, rows in parallel. Each visit may
     * change only its own node.
     */
    private void forBoxParallel(final double x0, final double z0, final double x1, final double z1,
                                final NearAction action) {
        final int i0 = Math.max(0, (int) Math.floor(gridX(x0)));
        final int j0 = Math.max(0, (int) Math.floor(gridZ(z0)));
        final int i1 = Math.min(n - 1, (int) Math.ceil(gridX(x1)));
        final int j1 = Math.min(n - 1, (int) Math.ceil(gridZ(z1)));

        IntStream.rangeClosed(j0, j1).parallel().forEach(j -> {
            final double[] near = new double[3];
            for (int i = i0; i <= i1; i++) {
                final int index = j * n + i;
                if (ocean[index]) {
                    action.apply(index, positionX(i), positionZ(j), near);
                }
            }
        });
    }

    private double positionX(final int i) {
        return MacroBuilder.centre(i, dx, half) + cx;
    }

    private double positionZ(final int j) {
        return MacroBuilder.centre(j, dx, half) + cz;
    }

    private double gridX(final double world) {
        return MacroBuilder.gridCoord(world - cx, dx, half);
    }

    private double gridZ(final double world) {
        return MacroBuilder.gridCoord(world - cz, dx, half);
    }

    /** Index of the node nearest a position. */
    private int node(final double x, final double z) {
        final int i = (int) Noise.clamp(Math.round(gridX(x)), 0, n - 1);
        final int j = (int) Noise.clamp(Math.round(gridZ(z)), 0, n - 1);

        return j * n + i;
    }

    private double sample(final float[] field, final double x, final double z) {
        return MacroBuilder.bilinear(field, n, gridX(x), gridZ(z));
    }

    private static double min(final double[] values) {
        return Arrays.stream(values).min().orElse(0.0);
    }

    private static double max(final double[] values) {
        return Arrays.stream(values).max().orElse(0.0);
    }
}
