package com.terraforged.strathfall.world;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

import java.util.Arrays;

/**
 * Vector form of the drainage tree. Every node with enough discharge becomes a smooth curve from the midpoint of
 * its upstream link to the midpoint of its downstream link, so tributaries merge tangentially.
 *
 * <p>Water level is defined along each curve only, never across it, which keeps the surface flat perpendicular
 * to the flow. Levels start from the map heights and are only ever lowered to meet the water downstream, so
 * they never rise downstream.
 *
 * <p>Where the ground drops faster than a river can run, the river keeps its height to the brink and falls: the
 * level steps down between two consecutive pieces, and the reach below is cut back into the slope as a gorge.
 */
public final class RiverNetwork {
    /** Discharge (precipitation-weighted blocks squared) at which a stream always carries water. */
    private static final double WET_DISCHARGE = 16000.0;
    /**
     * Above this share of it a drainage line is a beck: a thread of water a block or two wide that runs
     * wherever the ground lets it. A beck never falls and never cuts down to keep running; where it would have
     * to, its line stays dry.
     */
    private static final double BECK_FRACTION = 0.4;
    /** Smaller drainage lines still cut a dry gully into the terrain. */
    private static final double GULLY_FRACTION = 0.37;
    private static final float BECK_HALF_WIDTH = 0.5f;
    /** How far below the ground a beck's water may have to be set before its line is left dry instead. */
    private static final double BECK_CUT = 1.0;
    /**
     * A channel under two blocks wide would break up where it runs diagonally. So it also fills every column
     * its centreline passes through, which joins its water edge to edge however the line runs. Terrain looks
     * rivers up through a warp, so a column is not a square here: {@link Sample#thread} asks for its shape.
     */
    private static final double THREAD_HALF_WIDTH = 1.0;
    /** Half a block, and a little over so a line along the edge of two columns is in both. */
    private static final double THREAD_SPAN = 0.53;
    private static final double THREAD_REACH = 1.6;
    /** Discharge of a stream as wide as SOURCE_HALF_WIDTH; streams carrying less are narrower. */
    private static final double WIDTH_DISCHARGE = 42000.0;
    /** The narrowest a stream is drawn: under two blocks wide, its water would break up on a diagonal. */
    private static final float MIN_STREAM_HALF_WIDTH = 1.0f;
    /** Reach of a sand bar onto the bank, in blocks plus this share of the channel's half width. */
    private static final double BAR_REACH = 4.0;
    private static final double WIDTH_EXPONENT = 0.45;
    private static final double SOURCE_HALF_WIDTH = 2.2;
    private static final double MAX_HALF_WIDTH = 34.0;
    /** Water level a river is brought down to by the time it crosses the shoreline. */
    private static final float MOUTH_LEVEL = 0.6f;
    /** Half width of the narrowest river mouth. */
    private static final float MOUTH_HALF_WIDTH = 1.4f;
    /** Channels narrower than this are treated as dry. */
    public static final double MIN_WET_HALF_WIDTH = 0.45;
    private static final int PIECES = 4;
    private static final int BUCKET_SHIFT = 5;
    /** How far above the water of the river it joins a stream may stand, where it comes down that river's valley side. */
    private static final double BANK_HEIGHT = 0.7;
    /**
     * Width of the shelf along each edge of a channel where its water is a block deep, so that a player can stand
     * on the bed and climb out onto the bank.
     */
    private static final double SHELF = 1.0;
    private static final double LEVEE_REACH = 2.5;
    /** How far a stream along the edge of a piece of an endless world's ground is bent off it, in cells. */
    private static final double EDGE_BEND = 1.1;
    /** The length in blocks of the bends. */
    private static final double EDGE_WAVE = 110.0;

    /** One for the two rows of nodes that meet at the edge of a piece, a half for the rows next to them. */
    private static double edge(final int node, final int cells) {
        final int within = Math.floorMod(node, cells);
        final int from = Math.min(within, cells - 1 - within);

        return from == 0 ? 1.0 : from == 1 ? 0.5 : 0.0;
    }

    /** How far past a brink the ground beside the lip holds the water going over it. */
    private static final double LIP_HOLD = 1.0;
    /**
     * How far out from the lip a fall's water comes down: this far at its edges, and further toward the middle of the
     * river by up to SPILL_MIDDLE as the drop grows to SPILL_DROP, and by SPILL_WIDE more on the greatest falls of a
     * wide river.
     */
    private static final double SPILL = 1.0;
    private static final double SPILL_MIDDLE = 1.0;
    private static final double SPILL_WIDE = 1.0;
    private static final double SPILL_DROP = 8.0;
    private static final double SPILL_GREAT_DROP = 24.0;
    /** How far downstream of a piece's end a brink is looked for, past which no bank could reach it. */
    private static final float BRINK_LOOKAHEAD = 64f;
    /**
     * Below a waterfall, how far in front of the cliff's line a valley comes in over, and the radius of the
     * horseshoe that line bends round, back from the lip at the middle and further downstream to either side. The
     * cliff holds out to the nearer distance from the lip and is gone by the further, against every valley that
     * lies at least so far under the brink.
     */
    private static final double FALL_CLIFF_EASE = 4.0;
    private static final double FALL_CLIFF_BEND = 40.0;
    private static final double FALL_CLIFF_NEAR = 40.0;
    private static final double FALL_CLIFF_FAR = 64.0;
    private static final double FALL_CLIFF_UNDER = 2.0;
    /**
     * How far back from a brink its lip may be moved, how far out to either side of the channel the land is looked
     * at, and how far under the water's level it may stand and still hold it.
     */
    private static final int MAX_RETREAT = 16;
    private static final double RETREAT_SIDE = 6.0;
    private static final double RETREAT_MARGIN = 0.5;
    /** How much more steeply a bank comes down past a piece's end than to its side. */
    private static final double END_SLOPE = 1.5;
    private static final double GULLY_DEPTH = 1.1;
    /** Below this height above sea level a river's top water block is the sea's. */
    public static final double TIDAL_LEVEL = 1.0;
    /** A reach this much too steep to grade out smoothly becomes a waterfall instead. */
    private static final double MIN_FALL = 3.0;
    /** Fall of the water surface between the foot of a waterfall and the next node downstream. */
    private static final float FOOT_RUN = 0.8f;
    private static final float LIP_RUN = 0.3f;
    /** Steepest fall of a stream's surface, in blocks per block, between one node and the next. */
    private static final double MAX_GRADE = 0.4;
    /** Share of a headwater's first link that lies above its waterfall. */
    private static final float LEAF_LIP = 0.12f;
    /** Half width of a stream at its very source. */
    private static final float SOURCE_TIP = 0.5f;
    /**
     * A river standing above a deeper valley beside it keeps the ground it runs through: out to this distance,
     * and below a surface falling away from the bank at this slope, no other river's valley is cut.
     */
    private static final double SHOULDER_SLOPE = 1.5;
    /** Over the last SHOULDER_EASE blocks of its reach, the ground so kept comes down by SHOULDER_FADE more. */
    private static final double SHOULDER_EASE = 6.0;
    private static final double SHOULDER_FADE = 30.0;
    /** How far back from where the water goes over a fall the ground beside the river above starts to give way. */
    private static final double SHOULDER_LIP = 12.0;
    private static final double SHOULDER_REACH = 16.0;
    /** Where the land itself is lower than the bank, earth is banked up against it at this slope. */
    private static final double EMBANKMENT_SLOPE = 1.5;
    /**
     * Where a river runs well below the ground beside it, the sides of its valley are walls. They lean back at
     * about this slope, in blocks up per block out, and by more in some places than in others.
     */
    private static final double WALL_SLOPE = 2.4;
    private static final double WALL_VARIETY = 0.45;
    /** Distance over which a valley side steepens from the edge of its floor into a wall. */
    private static final double WALL_EASE = 5.0;
    /** The least and the greatest distance a wall may lean back over. */
    private static final double MIN_WALL_RUN = 6.0;
    private static final double MAX_WALL_RUN = 48.0;
    /** A lake's surface stands at least this far above the sea. */
    private static final float MIN_LAKE_LEVEL = 5f;
    /** Share of the becks, and of the rivers at least LAKE_HALF_WIDTH wide, at which a lake is tried for. */
    private static final double TARN_CHANCE = 0.012;
    private static final double LAKE_CHANCE = 0.02;
    private static final float LAKE_HALF_WIDTH = 2.5f;
    /**
     * Country at least this warm and this wet has swamps: lakes too shallow to swim in. Most of the lakes there
     * are swamps, and they are tried for far more often than lakes are, on rivers too narrow for a lake as well.
     */
    private static final double SWAMP_TEMPERATURE = 10.0;
    private static final double SWAMP_PRECIPITATION = 0.7;
    private static final double SWAMP_SHARE = 0.8;
    private static final double SWAMP_CHANCE = 0.09;
    /**
     * Swamps are dug in the heart of marsh country too, where {@link Terrain#marshTract} runs at least this strong
     * and the country is at least this warm and moist, with this chance at each river node.
     */
    private static final double FEN_TRACT = 0.4;
    private static final double FEN_TEMPERATURE = 4.0;
    private static final double FEN_MOISTURE = 0.45;
    private static final double FEN_CHANCE = 0.2;
    /**
     * A lake is dug: ground standing less than its rim above the outlet's water is taken down below it. These
     * are the least rim, and the greatest for a tarn, for a lake along a river and for a swamp.
     */
    private static final double MIN_RIM = 1.2;
    private static final double TARN_RIM = 9.0;
    private static final double LAKE_RIM = 6.0;
    private static final double SWAMP_RIM = 5.0;
    /** Ground this far above the rim still belongs to the lake, as its shore. */
    private static final double SHORE_RISE = 5.0;
    /** Ground beside a lake stands at least this far above its water. */
    public static final double LAKE_BANK = 0.7;
    /** Above the shoreline the ground is eased down to the water over this much height. */
    private static final double SHORE_BLEND = 12.0;
    private static final int MAX_LAKE_CELLS = 6000;
    /**
     * A swamp's water reaches out to where {@link Sample#lakeCore} falls to somewhere between SWAMP_REACH and
     * SWAMP_LOBES more than that: a line that wanders in and out over a cell or two.
     */
    public static final double SWAMP_REACH = 0.5;
    public static final double SWAMP_LOBES = 0.3;
    /** A swamp whose water would cover fewer cells than this has no room for its trees, and is not dug. */
    private static final int MIN_SWAMP_CELLS = 25;
    /**
     * At least this share of a lake's flooded cells have flooded cells on four or more of their eight sides. A
     * narrow valley flooded to the rim is one cell across, and its water is the river's own course grown wider.
     */
    private static final double BROAD_SHARE = 0.5;
    /** A lake's water reaches no further out than where {@link Sample#lakeWeight} falls to this. */
    public static final double LAKE_SHORE = 0.5;
    private static final int LAKE_FIELDS = 7;
    /** {@link #waterDistance} is not worked out beyond this distance. */
    public static final double WATER_REACH = 96.0;
    /** Columns this close to the brink, along the channel, belong to the waterfall. */
    private static final double FALL_ZONE = 3.0;

    private static final int[] NEAR_X = {1, 1, 0, -1, -1, -1, 0, 1};
    private static final int[] NEAR_Z = {0, 1, 1, 1, 0, -1, -1, -1};

    private final double half;
    /** World coordinates of the middle of the map. */
    private final double originX;
    private final double originZ;
    private final int buckets;
    private final int[] bucketStart;
    private final int[] bucketSegments;

    /**
     * Waterfalls and lakes, gathered while the network is built. They are read through a final field, so every
     * thread sees them complete.
     */
    private static final class Records {
        /** Per waterfall: x, z, level at the brink, level at the foot, half width. */
        float[] falls = new float[0];
        int fallCount;
        /** Per lake: x and z of its outlet, level, rim, cells below the rim, one for a tarn, one for a swamp. */
        float[] lakes = new float[0];
        int lakeCount;
    }

    private final float[] x0;
    private final float[] z0;
    private final float[] x1;
    private final float[] z1;
    private final float[] level0;
    private final float[] level1;
    private final float[] width0;
    private final float[] width1;
    /** Height of the waterfall a piece starts at the foot of, or zero. */
    private final float[] plunge;
    /** Height of the waterfall a piece ends at the brink of, or zero. */
    private final float[] brink;
    /**
     * The brink of the waterfall a piece's river goes over next, if near enough downstream for its banks to reach:
     * the lip's place and the way the water goes over it, or NaN where none is.
     */
    private final float[] lipX;
    private final float[] lipZ;
    private final float[] lipDX;
    private final float[] lipDZ;
    /** The piece whose end is that brink, or -1. */
    private final int[] lipPiece;
    /**
     * For each piece, the pieces ending at the brinks of the waterfalls whose cliffs its valley could reach and
     * which stand above it, whichever river they are on; null where there are none.
     */
    private final int[][] cliffs;
    /**
     * For a piece ending at a brink, how far upstream of it the water truly goes over, where the land on both sides
     * first stands up to it: worked out on first need, NaN until then.
     */
    private final float[] retreat;
    /** The height of the land before any river is cut into it, at a point of the rivers' own plane. */
    private volatile Land land;
    /** True on a thread working out a retreat, whose own look at the land must not ask for one. */
    private static final ThreadLocal<boolean[]> RETREATING = ThreadLocal.withInitial(() -> new boolean[1]);

    /** The land as it stands before rivers are cut into it, relative to the sea, at a point of the rivers' plane. */
    public interface Land {
        double at(double x, double z);
    }

    /** Sets what tells how high the land stands, by which a waterfall's lip is moved back to where it holds. */
    public void land(final Land land) {
        this.land = land;
    }
    /** How sharply the curve a piece belongs to bends, as the sine of its change of heading: positive toward +Z from +X. */
    private final float[] turn;
    /** How far beyond the floor of its valley a piece's walls may lean back. */
    private final float[] wall;
    /**
     * Rough distance in blocks from each map cell to the nearest river, beck or lake, up to
     * {@link #WATER_REACH}. The sea is not counted. It is a field of the map like any other, to be read with
     * {@link MacroMap#bilinear}.
     */
    public final float[] waterDistance;
    /** For checks that compare two windows of an endless world: each node's level, half width, fall and exit level, and its lake. */
    public final float[][] debug;
    public final short[] debugLake;
    private final int seed;
    private final int size;
    private final int count;
    /** The number of the lake each map cell belongs to, as water or as shore, or zero. */
    private final short[] lake;
    private final Records records = new Records();


    /** Result of a point query. Heights are in blocks relative to sea level. */
    public static final class Sample {
        /** True when the point lies inside a water-carrying channel. */
        public boolean channel;
        /** Water surface of that channel. */
        public double level;
        public double bed;
        public double halfWidth;
        /** Index of the piece that owns the channel here, or -1. */
        public int piece;
        /**
         * Distance beyond the nearest water's edge; zero inside a channel, large when no river is near. It is
         * only known as far out as a river's valley reaches, so nothing that shapes the ground at a greater
         * distance may depend on it: {@link RiverNetwork#waterDistance} is for that.
         */
        public double edge;
        /** Distance in from the nearest water's edge for a point in a channel; zero for one that is not. */
        public double inset;
        /** Lowest ground allowed here so that neighbouring water cannot spill sideways. */
        public double levee;
        /**
         * The height the ground right beside water must stand at to hold it, as {@link #levee} but for the banks
         * alone, without the slopes that blend them into the land beyond.
         */
        public double bank;
        /** Highest water level among the channels that levee holds back. */
        public double leveeWater;
        /** Height below which ground that was here before the valleys were cut is left standing. */
        public double shoulder;
        /**
         * Weight in [0, 1] of the sand bar a river lays down on the inside of a bend, where its water slows. It
         * sands the bank on that side; the bed under the water keeps its depth and its own gravel.
         */
        public double bar;
        /** Multiplier for surface detail: zero at the water and one away from any river. */
        public double detail;
        /** Height of the waterfall this channel point lies at the brink or foot of, or zero. */
        public double fall;
        /** True in the plunge pool right under a waterfall. */
        public boolean foot;
        /** Water level of the river above, where its water comes down onto this channel over a fall; else NaN. */
        public double spill;
        /** Direction the channel runs in, in radians from +X toward +Z. */
        public double flow;
        /** Blocks the water level falls per block along the channel here; zero over a waterfall's lip. */
        public double gradient;
        /**
         * True when a channel under two blocks wide passes so close that this column may carry it. Whether it
         * does depends on the column's shape, so the caller asks again with {@link #query(double, double,
         * double, double, double, double, Sample)}.
         */
        public boolean thread;
        /**
         * Set by {@link RiverNetwork#lake}. The weight is how far inside a lake's ground the point lies: zero
         * outside, one well within. The rim is how far above the lake's level its shoreline is dug into the land.
         */
        public double lakeWeight;
        public double lakeLevel;
        public double lakeRim;
        /** True where that lake is a swamp. */
        public boolean lakeSwamp;
        /**
         * For a swamp, the share of the map cells within two of the point that belong to it: one deep inside
         * and a half along a straight edge of its cells. Its cells lie in level country, which gives them
         * straight edges; this rounds them off.
         */
        public double lakeCore;

        private int candidates;
        private final double[] valley = new double[192];
        private final double[] weight = new double[192];

        /** Carves valley sides into {@code terrain} and returns the result. */
        public double carve(final double terrain) {
            double cut = 0.0;
            for (int i = 0; i < candidates; i++) {
                cut = Math.max(cut, weight[i] * (terrain - valley[i]));
            }

            return terrain - cut;
        }
    }

    public RiverNetwork(final MacroMap map) {
        final Settings settings = map.settings;
        final int size = map.size;
        final int nodes = size * size;
        this.seed = map.seed;
        this.size = size;
        this.lake = new short[nodes];

        final double wet = WET_DISCHARGE / settings.riverDensity;
        final double beck = wet * BECK_FRACTION;
        final double gully = wet * GULLY_FRACTION;
        final double sourceWidth = Noise.clamp(settings.riverWidth * SOURCE_HALF_WIDTH
                * Math.pow(WET_DISCHARGE / WIDTH_DISCHARGE, WIDTH_EXPONENT), MIN_STREAM_HALF_WIDTH, MAX_HALF_WIDTH);

        // 1. Classify nodes and give each a jittered position so curves do not follow the grid.
        final float[] px = new float[nodes];
        final float[] pz = new float[nodes];
        final float[] halfWidth = new float[nodes];
        final boolean[] river = new boolean[nodes];
        int riverNodes = 0;

        for (int index = 0; index < nodes; index++) {
            final int i = index % size;
            final int j = index / size;
            final boolean land = map.isLand(index);
            final double jitter = land ? 0.62 : 0.0;

            px[index] = (float) (map.positionX(i) + (Noise.hash01(map.seed + 101, map.baseI + i, map.baseJ + j) - 0.5) * jitter * map.cell);
            pz[index] = (float) (map.positionZ(j) + (Noise.hash01(map.seed + 102, map.baseI + i, map.baseJ + j) - 0.5) * jitter * map.cell);

            // The ground of an endless world is made in pieces whose edges keep to the coarser ground, and a
            // stream that follows an edge would run dead straight along it. The two rows of nodes that meet at
            // an edge are bent together across it, by where they lie along it, and the rows next to them by half.
            if (land && settings.edgeCells > 0) {
                final int gi = Noise.floor(map.positionX(i) / map.cell);
                final int gj = Noise.floor(map.positionZ(j) / map.cell);
                px[index] += (float) (EDGE_BEND * map.cell * edge(gi, settings.edgeCells)
                        * Noise.simplex(map.seed + 103, Math.floorDiv(gi + 2, settings.edgeCells) * 7.31, map.positionZ(j) / EDGE_WAVE));
                pz[index] += (float) (EDGE_BEND * map.cell * edge(gj, settings.edgeCells)
                        * Noise.simplex(map.seed + 104, map.positionX(i) / EDGE_WAVE, Math.floorDiv(gj + 2, settings.edgeCells) * 7.31));
            }

            if (!land || map.discharge[index] < gully) continue;

            river[index] = true;
            riverNodes++;
            if (map.discharge[index] >= wet) {
                final double width = settings.riverWidth * SOURCE_HALF_WIDTH
                        * Math.pow(map.discharge[index] * settings.riverDensity / WIDTH_DISCHARGE, WIDTH_EXPONENT);
                halfWidth[index] = (float) Noise.clamp(width, MIN_STREAM_HALF_WIDTH, MAX_HALF_WIDTH);
            } else if (map.discharge[index] >= beck) {
                // A beck widens from a thread at its source into the stream it becomes.
                final double grown = (map.discharge[index] - beck) / (wet - beck);
                halfWidth[index] = (float) Noise.lerp(BECK_HALF_WIDTH, sourceWidth, grown);
            }
        }

        // 2. Grade the long profile. A tributary is lowered to meet the floor of the valley it runs into, working
        // upstream from the sea, so it joins level with its receiver instead of hanging above it. One that
        // would have to be lowered a long way keeps its height and drops over a waterfall.
        final float[] level = new float[nodes];
        final float[] fall = new float[nodes];
        final long[] upstreamOrder = new long[riverNodes];
        int ordered = 0;
        for (int index = 0; index < nodes; index++) {
            if (river[index]) {
                upstreamOrder[ordered++] = ((long) Float.floatToIntBits(map.height[index]) << 32) | index;
            }
        }

        // A tarn is the source of its stream, so no water runs in the lines above one.
        final boolean[] parched = new boolean[nodes];
        final int[] found = new int[MAX_LAKE_CELLS];

        Arrays.sort(upstreamOrder);

        // A stream that runs beside a bigger river, down in whose valley the ground about it is cut away, is graded
        // twice: once as if alone, to find how deep each bigger river's valley lies, and again let down into it.
        final float[] alone = new float[nodes];
        grade(map, upstreamOrder, river, halfWidth.clone(), alone, new float[nodes], new boolean[nodes], found, wet,
                null, false, px, pz);
        final float[] beside = beside(map, river, halfWidth, alone, px, pz);
        grade(map, upstreamOrder, river, halfWidth, level, fall, parched, found, wet, beside, true, px, pz);

        // Water level where each node's own curve ends, halfway to its receiver.
        final float[] exit = new float[nodes];
        for (int index = 0; index < nodes; index++) {
            final int receiver = map.receiver[index];
            if (!river[index] || receiver < 0) continue;

            if (!map.isLand(receiver)) {
                exit[index] = fall[index] > 0f ? MOUTH_LEVEL : Math.min(MOUTH_LEVEL, level[index] * 0.5f);
            } else if (flooded(map, receiver)) {
                // Water that stood above a lake where it ran into it would have to be banked up inside the lake.
                exit[index] = level[receiver];
            } else if (fall[index] > 0f) {
                exit[index] = level[receiver] + FOOT_RUN;
            } else {
                // Tributaries run side by side just above their junction. Each arrives within the same small
                // height of the receiver, so the water in one never stands far above the water in the next.
                exit[index] = Math.min((level[index] + level[receiver]) * 0.5f, level[receiver] + 2f * FOOT_RUN);
            }
        }

        this.waterDistance = waterDistance(map, halfWidth);
        this.debug = new float[][] {level, halfWidth, fall, exit};
        this.debugLake = lake;

        // 3. Upstream river neighbours of each node.
        final int[] donorStart = new int[nodes + 1];
        for (int index = 0; index < nodes; index++) {
            if (river[index] && map.receiver[index] >= 0) {
                donorStart[map.receiver[index] + 1]++;
            }
        }

        for (int index = 0; index < nodes; index++) {
            donorStart[index + 1] += donorStart[index];
        }

        final int[] donors = new int[donorStart[nodes]];
        final int[] cursor = Arrays.copyOf(donorStart, nodes);
        for (int index = 0; index < nodes; index++) {
            if (river[index] && map.receiver[index] >= 0) {
                donors[cursor[map.receiver[index]]++] = index;
            }
        }

        // 4. Emit curve pieces.
        final int capacity = donors.length * PIECES + riverNodes * 3;
        this.x0 = new float[capacity];
        this.z0 = new float[capacity];
        this.x1 = new float[capacity];
        this.z1 = new float[capacity];
        this.level0 = new float[capacity];
        this.level1 = new float[capacity];
        this.width0 = new float[capacity];
        this.width1 = new float[capacity];
        this.plunge = new float[capacity];
        this.brink = new float[capacity];
        this.turn = new float[capacity];
        this.wall = new float[capacity];

        int emitted = 0;
        for (int b = 0; b < nodes; b++) {
            if (!river[b]) continue;

            final int c = map.receiver[b];
            if (c < 0) continue;

            final int first = emitted;
            final float levelB = level[b];
            final float midX = (px[b] + px[c]) * 0.5f;
            final float midZ = (pz[b] + pz[c]) * 0.5f;
            // A river entering the sea is already at sea level where it meets the shore, so its mouth is open water.
            final boolean mouth = !map.isLand(c);
            final float midLevel = exit[b];
            final float widthB = halfWidth[b];
            // The foot of this node's waterfall, or NaN when its water runs on without one.
            final float foot = fall[b] > 0f ? midLevel + FOOT_RUN : Float.NaN;

            if (donorStart[b] == donorStart[b + 1]) {
                // A stream is wide enough at its source to hold together; a dry gully tapers to nothing.
                final float tip = widthB >= MIN_WET_HALF_WIDTH ? Math.max(SOURCE_TIP, widthB * 0.6f) : widthB * 0.6f;

                if (Float.isNaN(foot)) {
                    emitted = line(emitted, px[b], pz[b], midX, midZ, levelB, midLevel, tip, widthB);
                } else {
                    final float lipX = px[b] + (midX - px[b]) * LEAF_LIP;
                    final float lipZ = pz[b] + (midZ - pz[b]) * LEAF_LIP;
                    final float lipWidth = Math.max(tip, widthB * (0.6f + 0.4f * LEAF_LIP));

                    emitted = line(emitted, px[b], pz[b], lipX, lipZ, levelB, levelB - LIP_RUN, tip, lipWidth);
                    emitted = line(emitted, lipX, lipZ, midX, midZ, foot, midLevel, lipWidth, widthB);
                    waterfall(emitted - 2, lipX, lipZ, levelB - LIP_RUN, foot, lipWidth);
                }
            }

            for (int d = donorStart[b]; d < donorStart[b + 1]; d++) {
                final int a = donors[d];
                final float fromX = (px[a] + px[b]) * 0.5f;
                final float fromZ = (pz[a] + pz[b]) * 0.5f;

                emitted = curve(emitted, fromX, fromZ, px[b], pz[b], midX, midZ, exit[a], levelB, midLevel,
                        halfWidth[a], widthB, foot);
            }

            if (mouth) {
                // A thread of water would be lost in the shallows, so even a beck opens out where it meets the sea.
                final float mouthWidth = widthB >= MIN_WET_HALF_WIDTH ? Math.max(widthB * 1.5f, MOUTH_HALF_WIDTH) : widthB * 1.5f;
                emitted = line(emitted, midX, midZ, px[c], pz[c], midLevel, 0f, widthB, mouthWidth);
            }

            // The higher the ground stands over a piece, the further its valley's walls have to lean back.
            final int i = b % size;
            final int j = b / size;
            float ground = map.height[b];
            for (int k = 0; k < 8; k++) {
                final int ni = i + NEAR_X[k];
                final int nj = j + NEAR_Z[k];
                if (ni >= 0 && nj >= 0 && ni < size && nj < size) {
                    ground = Math.max(ground, map.height[nj * size + ni]);
                }
            }

            for (int piece = first; piece < emitted; piece++) {
                final double above = ground - 0.5 * (level0[piece] + level1[piece]);
                wall[piece] = (float) Noise.clamp(MIN_WALL_RUN + above / WALL_SLOPE, MIN_WALL_RUN, MAX_WALL_RUN);
            }
        }

        this.count = emitted;

        // The brink each piece's river goes over next, along the pieces that carry on from it, looked for as far
        // as a bank could run past it.
        final Long2IntOpenHashMap starts = new Long2IntOpenHashMap(emitted * 2);
        starts.defaultReturnValue(-1);
        for (int s = 0; s < emitted; s++) {
            starts.put(point(x0[s], z0[s]), s);
        }
        this.lipX = new float[emitted];
        this.lipZ = new float[emitted];
        this.lipDX = new float[emitted];
        this.lipDZ = new float[emitted];
        this.lipPiece = new int[emitted];
        this.retreat = new float[emitted];
        Arrays.fill(retreat, Float.NaN);
        for (int s = 0; s < emitted; s++) {
            float run = 0f;
            int at = s;
            lipX[s] = Float.NaN;
            lipPiece[s] = -1;
            while (run <= BRINK_LOOKAHEAD) {
                if (brink[at] > 0f) {
                    final double length = Math.max(1e-6, Math.hypot(x1[at] - x0[at], z1[at] - z0[at]));
                    lipX[s] = x1[at];
                    lipZ[s] = z1[at];
                    lipDX[s] = (float) ((x1[at] - x0[at]) / length);
                    lipDZ[s] = (float) ((z1[at] - z0[at]) / length);
                    lipPiece[s] = at;
                    break;
                }

                final int next = starts.get(point(x1[at], z1[at]));
                if (next < 0 || next == at) break;

                at = next;
                run += (float) Math.hypot(x1[at] - x0[at], z1[at] - z0[at]);
            }
        }

        // The waterfalls each piece lies below and near enough for its valley to reach their cliffs: its own river's,
        // and those of the rivers it runs beside or meets.
        this.cliffs = new int[emitted][];
        for (int b = 0; b < emitted; b++) {
            if (brink[b] <= 0f) continue;

            for (int s = 0; s < emitted; s++) {
                if (Math.max(level0[s], level1[s]) > level1[b] - FALL_CLIFF_UNDER) continue;
                if (Math.abs(x0[s] - x1[b]) > 512f || Math.abs(z0[s] - z1[b]) > 512f) continue;

                final double range = FALL_CLIFF_FAR + MAX_RETREAT + valleyReach(Math.max(width0[s], width1[s])) + wall[s];
                final double dx = x1[s] - x0[s];
                final double dz = z1[s] - z0[s];
                final double lengthSq = dx * dx + dz * dz;
                final double t = lengthSq < 1e-9 ? 0.0
                        : Noise.clamp(((x1[b] - x0[s]) * dx + (z1[b] - z0[s]) * dz) / lengthSq, 0.0, 1.0);
                if (Math.hypot(x0[s] + dx * t - x1[b], z0[s] + dz * t - z1[b]) > range) continue;

                final int[] known = cliffs[s];
                cliffs[s] = known == null ? new int[1] : Arrays.copyOf(known, known.length + 1);
                cliffs[s][cliffs[s].length - 1] = b;
            }
        }

        // 5. Spatial index: each bucket lists the pieces whose influence can reach it.
        this.half = settings.halfSize();
        this.originX = settings.originX;
        this.originZ = settings.originZ;
        this.buckets = (settings.worldSize >> BUCKET_SHIFT) + 1;
        this.bucketStart = new int[buckets * buckets + 1];
        index(null, null);

        for (int b = 0; b < buckets * buckets; b++) {
            bucketStart[b + 1] += bucketStart[b];
        }

        this.bucketSegments = new int[bucketStart[buckets * buckets]];
        index(bucketSegments, Arrays.copyOf(bucketStart, buckets * buckets));
    }

    /**
     * Grades the long profile, working upstream from the sea. With {@code beside}, no node stands above it; with
     * {@code digging}, lakes are dug as the grading goes.
     */
    private void grade(final MacroMap map, final long[] upstreamOrder, final boolean[] river, final float[] halfWidth,
                       final float[] level, final float[] fall, final boolean[] parched, final int[] found,
                       final double wet, final float[] beside, final boolean digging, final float[] px,
                       final float[] pz) {
        final Settings settings = map.settings;
        for (final long entry : upstreamOrder) {
            final int index = (int) entry;
            final int receiver = map.receiver[index];
            level[index] = map.height[index];
            if (beside != null) {
                level[index] = Math.min(level[index], beside[index]);
            }
            // In an endless world a river that leaves its square of the grading is not graded to what it runs into,
            // and one that leaves the window is treated the same way: the window beyond sees it leave a square.
            final boolean edge = receiver < 0;
            if (edge && settings.gradeCells == 0) continue;

            final boolean cut = edge || settings.gradeCells > 0 && (
                    Math.floorDiv(map.baseI + index % size, settings.gradeCells) != Math.floorDiv(map.baseI + receiver % size, settings.gradeCells)
                    || Math.floorDiv(map.baseJ + index / size, settings.gradeCells) != Math.floorDiv(map.baseJ + receiver / size, settings.gradeCells));
            // Let down into a bigger river's valley, a stream still never stands below the water it runs into.
            if (!cut && river[receiver] && level[index] < level[receiver]) {
                level[index] = Math.min(map.height[index], level[receiver]);
            }

            // The tidal reach. A river is never set below the water it runs into, so one that feeds a low lake
            // keeps to the lake's level.
            final boolean tidal = settings.tidalReach > 0.0 && halfWidth[index] >= MIN_WET_HALF_WIDTH
                    && map.discharge[index] >= wet && level[index] < settings.tidalReach * 3.0;
            if (tidal) {
                final double eased = Math.max(0.0, level[index] - settings.tidalReach) * 1.5;
                level[index] = (float) Math.max(eased, !cut && river[receiver] ? level[receiver] : 0.0);
            }

            // A line that runs under a lake lies at the lake's level. One that crosses its shore comes down with
            // the ground there, which would otherwise be taken from under it and leave it standing on banks.
            final int under = lake[index];
            if (under != 0) {
                final double above = map.height[index] - lakeLevel(under) - lakeRim(under);
                if (above < 0.0) {
                    level[index] = lakeLevel(under);
                    continue;
                }

                level[index] -= (float) shoreDrop(lakeRim(under), above, isSwamp(under));

                // The shoreline is where the ground between two nodes crosses the rim. Where that is on this
                // node's side of halfway, its water is at the lake's level before it gets there. A lake's cells
                // all drain to its outlet, so a flooded receiver is under this same lake.
                if (!cut && flooded(map, receiver) && map.height[receiver] - lakeLevel(under) - lakeRim(under) < -above) {
                    level[index] = lakeLevel(under);
                }
            }

            if (cut && (edge || map.isLand(receiver))) continue;

            final boolean thread = halfWidth[index] > 0f && map.discharge[index] < wet;
            final boolean flowing = halfWidth[index] >= MIN_WET_HALF_WIDTH && !thread;
            if (!river[receiver]) {
                // Straight into the sea, over a cliff if the coast is one.
                final float drop = level[index] - MOUTH_LEVEL - FOOT_RUN;
                if (flowing && !map.isLand(receiver) && drop >= MIN_FALL + LIP_RUN) {
                    fall[index] = drop;
                } else if (thread && drop >= MIN_FALL) {
                    halfWidth[index] = 0f;
                }

                continue;
            }

            final double distance = Math.hypot(px[index] - px[receiver], pz[index] - pz[receiver]);
            // A stream may stand as high as the valley side it comes down, but no higher than it can run down
            // from without its water stepping by more than a block or two.
            final double floor = Math.min(
                    level[receiver] + BANK_HEIGHT + valleyRise(distance - halfWidth[receiver], halfWidth[receiver]),
                    level[receiver] + MAX_GRADE * distance);
            parched[index] = parched[receiver] || (lake[receiver] != 0 && isTarn(lake[receiver]));
            if (thread && (parched[index] || halfWidth[receiver] < MIN_WET_HALF_WIDTH || level[index] - floor > BECK_CUT)) {
                halfWidth[index] = 0f;
            }

            if (floor < level[index]) {
                // The drop is measured from brink to plunge pool, which stands a little above the receiver.
                final float drop = level[index] - level[receiver] - 2f * FOOT_RUN;
                if (flowing && level[index] - floor >= MIN_FALL && drop >= MIN_FALL + LIP_RUN) {
                    fall[index] = drop;
                } else {
                    level[index] = (float) floor;
                }
            }

            // Every node above this one is still to be graded, so a lake dug here sets their levels too.
            final boolean wide = halfWidth[index] >= LAKE_HALF_WIDTH;
            if (under != 0 || fall[index] > 0f || level[index] < MIN_LAKE_LEVEL || level[index] - level[receiver] > 3f
                    || halfWidth[index] < MIN_WET_HALF_WIDTH) {
                continue;
            }

            final double temperature = thread ? 0.0
                    : Climate.temperature(map.settings, map.seed, px[index], pz[index], level[index]);
            final boolean humid = map.precipitation[index] >= SWAMP_PRECIPITATION && temperature >= SWAMP_TEMPERATURE;
            final boolean fen = temperature >= FEN_TEMPERATURE && map.moisture[index] >= FEN_MOISTURE
                    && Terrain.marshTract(map.seed, px[index], pz[index]) >= FEN_TRACT;
            final boolean swamp = !thread && (humid || fen)
                    && Noise.hash01(map.seed + 183, map.baseI + index % size, map.baseJ + index / size) < SWAMP_SHARE;
            if (!wide && !thread && !swamp) continue;

            final double chance = swamp ? (humid ? SWAMP_CHANCE : FEN_CHANCE) : wide ? LAKE_CHANCE : TARN_CHANCE;
            if (digging && Noise.hash01(map.seed + 181, map.baseI + index % size, map.baseJ + index / size) < chance) {
                dig(map, index, receiver, level[index], !wide && !swamp, swamp, px[index], pz[index], found);
            }
        }
    }

    /** How far out, in map cells, a bigger river's valley is looked for. */
    private static final int BESIDE_REACH = 10;
    /** A river whose course meets a stream's this few links below it is the one the stream joins, not one beside it. */
    private static final int JOIN_LINKS = 3;

    /**
     * For each stream, the highest its water may stand so as not to stand above the valley of a bigger river beside
     * it: the height that valley's side is cut down to there, short of its bank. Only rivers in the stream's own
     * square of the grading count, so every window of an endless world finds the same. Infinity where none reach.
     */
    private float[] beside(final MacroMap map, final boolean[] river, final float[] halfWidth, final float[] level,
                           final float[] px, final float[] pz) {
        final int size = map.size;
        final int grade = map.settings.gradeCells;
        final float[] cap = new float[size * size];
        Arrays.fill(cap, Float.POSITIVE_INFINITY);
        final int[] below = new int[JOIN_LINKS];

        for (int p = 0; p < size * size; p++) {
            if (!river[p] || halfWidth[p] < MIN_WET_HALF_WIDTH) continue;

            final int pi = p % size;
            final int pj = p / size;
            int joins = 0;
            for (int at = map.receiver[p]; at >= 0 && joins < JOIN_LINKS; at = map.receiver[at]) {
                below[joins++] = at;
            }

            for (int qj = Math.max(0, pj - BESIDE_REACH); qj <= Math.min(size - 1, pj + BESIDE_REACH); qj++) {
                for (int qi = Math.max(0, pi - BESIDE_REACH); qi <= Math.min(size - 1, pi + BESIDE_REACH); qi++) {
                    final int q = qj * size + qi;
                    if (q == p || !river[q] || halfWidth[q] < MIN_WET_HALF_WIDTH) continue;
                    if (map.discharge[q] <= map.discharge[p]) continue;
                    if (grade > 0 && (Math.floorDiv(map.baseI + qi, grade) != Math.floorDiv(map.baseI + pi, grade)
                            || Math.floorDiv(map.baseJ + qj, grade) != Math.floorDiv(map.baseJ + pj, grade))) continue;

                    // Not the river the stream runs into, nor one meeting it at the junction just below.
                    boolean joined = false;
                    int steps = 0;
                    for (int at = q; at >= 0 && steps <= JOIN_LINKS && !joined; at = map.receiver[at], steps++) {
                        for (int k = 0; k < joins; k++) {
                            if (below[k] == at) {
                                joined = true;
                                break;
                            }
                        }
                    }
                    if (joined || downstream(map, p, q)) continue;

                    final int r = map.receiver[q];
                    final boolean link = r >= 0 && river[r] && map.isLand(r);
                    final double ax = px[q];
                    final double az = pz[q];
                    final double dx = link ? px[r] - ax : 0.0;
                    final double dz = link ? pz[r] - az : 0.0;
                    final double lengthSq = dx * dx + dz * dz;
                    final double t = lengthSq < 1e-6 ? 0.0
                            : Noise.clamp(((px[p] - ax) * dx + (pz[p] - az) * dz) / lengthSq, 0.0, 1.0);
                    final double width = link ? halfWidth[q] + (halfWidth[r] - halfWidth[q]) * t : halfWidth[q];
                    final double water = link ? level[q] + (level[r] - level[q]) * t : level[q];
                    final double away = Math.hypot(ax + dx * t - px[p], az + dz * t - pz[p]) - width;
                    if (away <= 0.0) continue;

                    // The valley side as the pieces cut it, out to where its walls start to give way to the land.
                    float ground = map.height[q];
                    for (int k = 0; k < 8; k++) {
                        final int ni = qi + NEAR_X[k];
                        final int nj = qj + NEAR_Z[k];
                        if (ni >= 0 && nj >= 0 && ni < size && nj < size) {
                            ground = Math.max(ground, map.height[nj * size + ni]);
                        }
                    }
                    final double reach = valleyReach(width);
                    final double walls = Noise.clamp(MIN_WALL_RUN + (ground - water) / WALL_SLOPE, MIN_WALL_RUN, MAX_WALL_RUN);
                    if (away >= reach + 0.6 * walls) continue;

                    double side = valleyRise(Math.min(away, reach), width);
                    if (away > reach) {
                        final double from = valleySlope(reach, width);
                        final double beyond = away - reach;
                        side += WALL_SLOPE * beyond - (WALL_SLOPE - from) * WALL_EASE * (1.0 - Math.exp(-beyond / WALL_EASE));
                    }
                    cap[p] = (float) Math.min(cap[p], water + side);
                }
            }
        }

        return cap;
    }

    /** True when {@code q} lies on the course below {@code p}. */
    private static boolean downstream(final MacroMap map, final int p, final int q) {
        int steps = 0;
        for (int at = map.receiver[p]; at >= 0 && steps < 4 * BESIDE_REACH; at = map.receiver[at], steps++) {
            if (at == q) return true;
        }
        return false;
    }

    /**
     * Tries to dig a lake above an outlet. The lake takes the lowest ground of the outlet's own catchment, so it
     * has that one way out; the ground just above it becomes its shore. Nothing is dug where the lake would
     * stand beside the sea, another lake or ground more than a block below its water.
     */
    /** How far from its outlet, in map cells, the catchment of a lake may run in an endless world. */
    private static final int LAKE_REACH = 24;

    private void dig(final MacroMap map, final int outlet, final int receiver, final float level, final boolean tarn,
                     final boolean swamp, final float x, final float z, final int[] found) {
        // An outlet cut well down into its ground would leave the lake in a pit.
        if (records.lakeCount == Short.MAX_VALUE || map.volcanic[outlet] > 0f || map.height[receiver] < level - 4f
                || map.height[outlet] > level + 1.5f) {
            return;
        }

        final short number = (short) (records.lakeCount + 1);
        final double deepest = swamp ? SWAMP_RIM : tarn ? TARN_RIM : LAKE_RIM;
        final double limit = level + deepest + SHORE_RISE;

        // 1. The catchment, as far up as the highest ground a lake here could reach.
        int cells = 0;
        boolean sound = true;
        found[cells++] = outlet;
        lake[outlet] = number;
        for (int next = 0; next < cells && sound; next++) {
            final int cell = found[next];
            for (int k = 0; k < 8; k++) {
                final int ni = cell % size + NEAR_X[k];
                final int nj = cell / size + NEAR_Z[k];
                if (ni < 0 || nj < 0 || ni >= size || nj >= size) continue;

                final int near = nj * size + ni;
                if (map.receiver[near] != cell || !map.isLand(near) || map.height[near] >= limit) continue;

                // In an endless world a catchment that runs far from its outlet has no lake, so that every window
                // holding the outlet comes to the same answer however much of the catchment it holds.
                final boolean far = map.settings.gradeCells > 0 && Math.max(Math.abs(ni - outlet % size),
                        Math.abs(nj - outlet / size)) > LAKE_REACH;
                if (cells == found.length || far || map.volcanic[near] > 0f) {
                    sound = false;
                    break;
                }

                lake[near] = number;
                found[cells++] = near;
            }
        }

        // 2. The rim that puts the wanted number of cells under water.
        final double size01 = Noise.hash01(seed + 182, map.baseI + outlet % size, map.baseJ + outlet / size);
        final int lakeCells = swamp ? (int) (150.0 * Math.pow(4.0, size01)) : (int) (30.0 * Math.pow(9.0, size01));
        final int wanted = tarn ? 3 + (int) (size01 * 6.0) : lakeCells;
        final float[] rise = new float[cells];
        for (int k = 0; k < cells; k++) {
            rise[k] = map.height[found[k]] - level;
        }

        Arrays.sort(rise);
        final double rim = Noise.clamp(rise[Math.min(wanted, cells) - 1] + 0.01, MIN_RIM, deepest);
        int flooded = 0;
        while (flooded < cells && rise[flooded] < rim) {
            flooded++;
        }

        // On level ground even the least rim can take in far more than was wanted.
        sound &= flooded >= (tarn ? 2 : 12) && flooded <= 3 * wanted + 4;

        if (sound && !tarn && !swamp) {
            int broad = 0;
            for (int k = 0; k < cells; k++) {
                final int cell = found[k];
                if (map.height[cell] - level >= rim) continue;

                int wet = 0;
                for (int n = 0; n < 8; n++) {
                    final int ni = cell % size + NEAR_X[n];
                    final int nj = cell / size + NEAR_Z[n];
                    if (ni < 0 || nj < 0 || ni >= size || nj >= size) continue;

                    final int near = nj * size + ni;
                    wet += lake[near] == number && map.height[near] - level < rim ? 1 : 0;
                }
                broad += wet >= 4 ? 1 : 0;
            }

            sound = broad >= BROAD_SHARE * flooded;
        }

        // 3. Ground too high to be shore is given back.
        for (int k = 0; k < cells; k++) {
            if (map.height[found[k]] - level >= rim + SHORE_RISE) {
                lake[found[k]] = 0;
            }
        }

        // A swamp's water keeps back from the edge of its cells, so a narrow one would be all shore.
        if (swamp && sound) {
            int wet = 0;
            for (int k = 0; k < cells; k++) {
                final int cell = found[k];
                final boolean low = lake[cell] == number && map.height[cell] - level < rim;
                wet += low && core(number, cell % size, cell / size) >= SWAMP_REACH + 0.5 * SWAMP_LOBES ? 1 : 0;
            }

            sound = wet >= MIN_SWAMP_CELLS;
        }

        // 4. What the lake would stand beside.
        for (int k = 0; k < cells && sound; k++) {
            final int cell = found[k];
            if (lake[cell] != number) continue;

            for (int dj = -2; dj <= 2 && sound; dj++) {
                for (int di = -2; di <= 2; di++) {
                    final int ni = cell % size + di;
                    final int nj = cell / size + dj;
                    if (ni < 0 || nj < 0 || ni >= size || nj >= size) continue;

                    final int near = nj * size + ni;
                    if (lake[near] == number) continue;

                    final boolean beside = Math.abs(di) <= 1 && Math.abs(dj) <= 1;
                    final boolean lower = !map.isLand(near) || (near != receiver && map.height[near] < level - 1f);
                    if (lake[near] != 0 || (beside && lower)) {
                        sound = false;
                        break;
                    }
                }
            }
        }

        if (!sound) {
            for (int k = 0; k < cells; k++) {
                lake[found[k]] = 0;
            }

            return;
        }

        if (records.lakeCount * LAKE_FIELDS == records.lakes.length) {
            records.lakes = Arrays.copyOf(records.lakes, Math.max(32 * LAKE_FIELDS, records.lakes.length * 2));
        }

        final int at = records.lakeCount++ * LAKE_FIELDS;
        records.lakes[at] = x;
        records.lakes[at + 1] = z;
        records.lakes[at + 2] = level;
        records.lakes[at + 3] = (float) rim;
        records.lakes[at + 4] = flooded;
        records.lakes[at + 5] = tarn ? 1f : 0f;
        records.lakes[at + 6] = swamp ? 1f : 0f;
    }

    /**
     * How far the ground of a lake's shore is taken down where it stood {@code above} the lake's rim: all the
     * way to the water's edge at the shoreline, and by less the higher the ground. A swamp's shore is back at
     * its own height by the top of the ground that belongs to the swamp, so it meets the land beyond without
     * a step.
     */
    public static double shoreDrop(final double rim, final double above, final boolean swamp) {
        return (rim - LAKE_BANK) * (1.0 - Noise.smoothstep(0.0, swamp ? SHORE_RISE : SHORE_BLEND, above));
    }

    /** True for a map cell whose ground lay below a lake's rim: it is under the lake wherever its water reaches. */
    private boolean flooded(final MacroMap map, final int cell) {
        final int under = lake[cell];
        return under != 0 && map.height[cell] < lakeLevel(under) + lakeRim(under);
    }

    private float lakeLevel(final int number) {
        return records.lakes[(number - 1) * LAKE_FIELDS + 2];
    }

    private float lakeRim(final int number) {
        return records.lakes[(number - 1) * LAKE_FIELDS + 3];
    }

    private boolean isTarn(final int number) {
        return records.lakes[(number - 1) * LAKE_FIELDS + 5] > 0f;
    }

    public int lakeCount() {
        return records.lakeCount;
    }

    private boolean isSwamp(final int number) {
        return records.lakes[(number - 1) * LAKE_FIELDS + 6] > 0f;
    }

    /**
     * Copies lake {@code index} as {x and z of its outlet, level, rim, map cells below the rim, one for a tarn,
     * one for a swamp}, or as many of those as {@code out} has room for.
     */
    public void lake(final int index, final float[] out) {
        System.arraycopy(records.lakes, index * LAKE_FIELDS, out, 0, Math.min(out.length, LAKE_FIELDS));
    }

    /** The number of the lake a map cell belongs to, as water or as shore, or zero. */
    public int lakeAt(final int cell) {
        return lake[cell];
    }

    /** Looks up the lake at a position given in map cells, as {@link MacroMap#gridCoord} returns them. */
    public void lake(final double gx, final double gz, final Sample out) {
        out.lakeWeight = 0.0;
        out.lakeSwamp = false;
        out.lakeCore = 1.0;
        if (records.lakeCount == 0) return;

        final int i = Noise.floor(gx);
        final int j = Noise.floor(gz);
        if (i < 0 || j < 0 || i >= size - 1 || j >= size - 1) return;

        final int a = lake[j * size + i];
        final int b = lake[j * size + i + 1];
        final int c = lake[(j + 1) * size + i];
        final int d = lake[(j + 1) * size + i + 1];
        final int number = Math.max(Math.max(a, b), Math.max(c, d));
        if (number == 0) return;

        final double fx = gx - i;
        final double fz = gz - j;
        out.lakeWeight = (a == number ? (1.0 - fx) * (1.0 - fz) : 0.0) + (b == number ? fx * (1.0 - fz) : 0.0)
                + (c == number ? (1.0 - fx) * fz : 0.0) + (d == number ? fx * fz : 0.0);
        out.lakeLevel = lakeLevel(number);
        out.lakeRim = lakeRim(number);
        out.lakeSwamp = isSwamp(number);
        out.lakeCore = out.lakeSwamp ? Noise.lerp(Noise.lerp(core(number, i, j), core(number, i + 1, j), fx),
                Noise.lerp(core(number, i, j + 1), core(number, i + 1, j + 1), fx), fz) : 1.0;
    }

    /** The share of the five by five map cells around one that belong to a lake. */
    private double core(final int number, final int i, final int j) {
        int own = 0;
        for (int dj = -2; dj <= 2; dj++) {
            for (int di = -2; di <= 2; di++) {
                final int ni = i + di;
                final int nj = j + dj;
                own += ni >= 0 && nj >= 0 && ni < size && nj < size && lake[nj * size + ni] == number ? 1 : 0;
            }
        }

        return own / 25.0;
    }

    /** Distance from every cell to the nearest wet channel's edge or lake, spread outward from the wet cells. */
    private float[] waterDistance(final MacroMap map, final float[] halfWidth) {
        final float[] distance = new float[size * size];
        for (int index = 0; index < distance.length; index++) {
            if (halfWidth[index] >= MIN_WET_HALF_WIDTH) {
                distance[index] = -halfWidth[index];
            } else if (flooded(map, index)) {
                distance[index] = 0f;
            } else {
                distance[index] = (float) WATER_REACH;
            }
        }

        final float straight = (float) map.cell;
        final float diagonal = (float) (map.cell * Math.sqrt(2.0));
        for (int pass = 0; pass < 2; pass++) {
            final int step = pass == 0 ? 1 : -1;
            for (int n = 0; n < distance.length; n++) {
                final int index = pass == 0 ? n : distance.length - 1 - n;
                final int i = index % size;
                final int j = index / size;
                float least = distance[index];

                // The cells already passed over: the row behind, and the one cell behind in this row.
                if (j - step >= 0 && j - step < size) {
                    final int row = (j - step) * size;
                    least = Math.min(least, distance[row + i] + straight);
                    least = Math.min(least, distance[row + Math.max(0, i - 1)] + diagonal);
                    least = Math.min(least, distance[row + Math.min(size - 1, i + 1)] + diagonal);
                }

                if (i - step >= 0 && i - step < size) {
                    least = Math.min(least, distance[index - step] + straight);
                }

                distance[index] = least;
            }
        }

        return distance;
    }

    /**
     * How far upstream of the brink a piece ends at the water truly goes over: the first place, stepping back from
     * the brink against the flow, where the land under the channel and out to RETREAT_SIDE on either side of it
     * stands within RETREAT_MARGIN of the water. The network places its brinks from the map, whose cliffs are
     * coarser than the land's; a fall wears its way back into the land, so it goes over where the land drops.
     */
    private double retreat(final int piece) {
        final float known = retreat[piece];
        if (!Float.isNaN(known)) return known;

        final Land ground = land;
        final boolean[] busy = RETREATING.get();
        if (ground == null || busy[0]) return 0.0;

        busy[0] = true;
        try {
            final double length = Math.max(1e-6, Math.hypot(x1[piece] - x0[piece], z1[piece] - z0[piece]));
            final double dx = (x1[piece] - x0[piece]) / length;
            final double dz = (z1[piece] - z0[piece]) / length;
            final double side = width1[piece] + RETREAT_SIDE;
            final double low = level1[piece] - RETREAT_MARGIN;
            int back = 0;
            while (back < MAX_RETREAT) {
                final double cx = x1[piece] - dx * back;
                final double cz = z1[piece] - dz * back;
                if (ground.at(cx, cz) >= low && ground.at(cx - dz * side, cz + dx * side) >= low
                        && ground.at(cx + dz * side, cz - dx * side) >= low) {
                    break;
                }

                back++;
            }

            retreat[piece] = back;
            return back;
        } finally {
            busy[0] = false;
        }
    }

    /** How far past the line of the brink a piece's river truly goes over a point lies; negative short of it. */
    private double pastLip(final int s, final double x, final double z) {
        if (Float.isNaN(lipX[s])) return Double.NEGATIVE_INFINITY;

        return (x - lipX[s]) * lipDX[s] + (z - lipZ[s]) * lipDZ[s] + retreat(lipPiece[s]);
    }

    /** How far upstream of waterfall {@code index}'s brink the water truly goes over. */
    public double fallRetreat(final int index) {
        return retreat((int) records.falls[index * FALL_RECORD + 7]);
    }

    /** How far out from the lip a fall's water comes down, at a share of the way from mid river to its edge. */
    private static double spill(final double drop, final double halfWidth, final double aside) {
        final double great = Noise.smoothstep(SPILL_DROP, SPILL_GREAT_DROP, drop) * Noise.smoothstep(1.5, 4.0, halfWidth);
        final double most = SPILL_MIDDLE * Noise.smoothstep(MIN_FALL, SPILL_DROP, drop) + SPILL_WIDE * great;
        return SPILL + most * (1.0 - aside * aside);
    }

    private static long point(final float x, final float z) {
        return ((long) Float.floatToIntBits(x) << 32) | (Float.floatToIntBits(z) & 0xffffffffL);
    }

    /** Counts pieces per bucket when {@code segments} is null, otherwise writes them at {@code cursor}. */
    private void index(final int[] segments, final int[] cursor) {
        for (int s = 0; s < count; s++) {
            final double widest = Math.max(width0[s], width1[s]);
            final double reach = widest + valleyReach(widest) + wall[s] + 1.0;
            final int minX = bucket(Math.min(x0[s], x1[s]) - reach - originX);
            final int maxX = bucket(Math.max(x0[s], x1[s]) + reach - originX);
            final int minZ = bucket(Math.min(z0[s], z1[s]) - reach - originZ);
            final int maxZ = bucket(Math.max(z0[s], z1[s]) + reach - originZ);

            for (int bz = minZ; bz <= maxZ; bz++) {
                for (int bx = minX; bx <= maxX; bx++) {
                    if (segments == null) {
                        bucketStart[bz * buckets + bx + 1]++;
                    } else {
                        segments[cursor[bz * buckets + bx]++] = s;
                    }
                }
            }
        }
    }

    public int segmentCount() {
        return count;
    }

    public int fallCount() {
        return records.fallCount;
    }

    /**
     * The length of a waterfall's record: {x, z, level at the brink, level at the foot, halfWidth, way x, way z,
     * brink piece}.
     */
    public static final int FALL_RECORD = 8;

    /**
     * Copies waterfall {@code index} as {x, z, level at the brink, level at the foot, halfWidth, way x, way z, brink
     * piece}, the way being the unit step the water takes over the brink.
     */
    public void fall(final int index, final float[] out) {
        System.arraycopy(records.falls, index * FALL_RECORD, out, 0, FALL_RECORD);
    }

    /** Records a waterfall between piece {@code upper} and the piece emitted right after it. */
    private void waterfall(final int upper, final float x, final float z, final float top, final float bottom,
                           final float halfWidth) {
        brink[upper] = top - bottom;
        plunge[upper + 1] = top - bottom;

        // Dry gullies drop over the same steps, but only a fall that carries water is a waterfall.
        if (halfWidth < MIN_WET_HALF_WIDTH) return;

        if (records.fallCount * FALL_RECORD == records.falls.length) {
            records.falls = Arrays.copyOf(records.falls, Math.max(64 * FALL_RECORD, records.falls.length * 2));
        }

        final double run = Math.max(1e-6, Math.hypot(x - x0[upper], z - z0[upper]));
        final int at = records.fallCount++ * FALL_RECORD;
        records.falls[at] = x;
        records.falls[at + 1] = z;
        records.falls[at + 2] = top;
        records.falls[at + 3] = bottom;
        records.falls[at + 4] = halfWidth;
        records.falls[at + 5] = (float) ((x - x0[upper]) / run);
        records.falls[at + 6] = (float) ((z - z0[upper]) / run);
        records.falls[at + 7] = upper;
    }

    /** Copies piece {@code index} as {x0, z0, x1, z1, level0, level1, halfWidth0, halfWidth1}. */
    public void segment(final int index, final float[] out) {
        out[0] = x0[index];
        out[1] = z0[index];
        out[2] = x1[index];
        out[3] = z1[index];
        out[4] = level0[index];
        out[5] = level1[index];
        out[6] = width0[index];
        out[7] = width1[index];
    }

    private int line(final int index, final float ax, final float az, final float bx, final float bz,
                     final float levelA, final float levelB, final float widthA, final float widthB) {
        x0[index] = ax;
        z0[index] = az;
        x1[index] = bx;
        z1[index] = bz;
        level0[index] = levelA;
        level1[index] = levelB;
        width0[index] = widthA;
        width1[index] = widthB;

        return index + 1;
    }

    /**
     * Quadratic curve through control point B. The second half uses only downstream values, so tributaries
     * entering the same node end at one point with one level and width. They approach it along different paths,
     * so where the channels overlap just upstream their levels can differ by a fraction of a block.
     *
     * <p>When {@code foot} is a level rather than NaN, the water falls to it a quarter of the way along, before
     * the curve reaches the node. The ground is still at its full height there, so the rest of the curve is a
     * gorge cut back into the slope with the fall at its head.
     */
    private int curve(int index, final float ax, final float az, final float bx, final float bz,
                      final float cx, final float cz, final float levelA, final float levelB, final float levelC,
                      final float widthA, final float widthB, final float foot) {
        final boolean falls = !Float.isNaN(foot);
        final double inLength = Math.hypot(bx - ax, bz - az);
        final double outLength = Math.hypot(cx - bx, cz - bz);
        final float bend = inLength < 1e-3 || outLength < 1e-3
                ? 0f
                : (float) (((bx - ax) * (cz - bz) - (bz - az) * (cx - bx)) / (inLength * outLength));
        float lastX = ax;
        float lastZ = az;
        float lastLevel = levelA;
        float lastWidth = widthA;

        for (int piece = 1; piece <= PIECES; piece++) {
            final float t = (float) piece / PIECES;
            final float s = 1f - t;
            final float x = s * s * ax + 2f * s * t * bx + t * t * cx;
            final float z = s * s * az + 2f * s * t * bz + t * t * cz;
            final float width = t <= 0.5f ? widthA + (widthB - widthA) * (t * 2f) : widthB;
            final float level;
            if (falls) {
                level = piece == 1 ? levelA + (levelB - levelA) * 0.5f : foot + (levelC - foot) * (piece - 1f) / (PIECES - 1f);
            } else {
                level = t <= 0.5f ? levelA + (levelB - levelA) * (t * 2f) : levelB + (levelC - levelB) * (t * 2f - 1f);
            }

            if (falls && piece == 2) {
                waterfall(index - 1, lastX, lastZ, lastLevel, foot, lastWidth);
                lastLevel = foot;
            }

            turn[index] = falls ? 0f : bend;
            index = line(index, lastX, lastZ, x, z, lastLevel, level, lastWidth, width);
            lastX = x;
            lastZ = z;
            lastLevel = level;
            lastWidth = width;
        }

        return index;
    }

    private int bucket(final double world) {
        final int b = Noise.floor(world + half) >> BUCKET_SHIFT;
        return b < 0 ? 0 : Math.min(b, buckets - 1);
    }

    private static double valleyReach(final double halfWidth) {
        return 16.0 + 2.5 * halfWidth;
    }

    /** Height of a valley side above its bank at a distance from the water's edge; wider rivers have broader floors. */
    private static double valleyRise(final double away, final double halfWidth) {
        final double f = Math.max(0.0, away) / (6.0 + 2.0 * halfWidth);
        return 0.9 * f + 2.2 * f * f;
    }

    /** Slope of {@link #valleyRise} at a distance from the water's edge. */
    private static double valleySlope(final double away, final double halfWidth) {
        final double span = 6.0 + 2.0 * halfWidth;
        return (0.9 + 4.4 * away / span) / span;
    }

    private static double depth(final double halfWidth) {
        return Math.min(9.0, 0.8 + 0.42 * halfWidth);
    }

    /**
     * The least distance along either axis of a column, whichever is greater, from its centre to piece
     * {@code s}. The four factors turn an offset in river space into one measured along the column's own axes.
     */
    private double span(final int s, final double x, final double z, final double xx, final double xz,
                        final double zx, final double zz) {
        final double ax = xx * (x0[s] - x) + xz * (z0[s] - z);
        final double az = zx * (x0[s] - x) + zz * (z0[s] - z);
        final double dx = xx * (x1[s] - x0[s]) + xz * (z1[s] - z0[s]);
        final double dz = zx * (x1[s] - x0[s]) + zz * (z1[s] - z0[s]);

        // The greater of two straight-line distances is least at an end or where one of them turns or they cross.
        double least = Math.min(Math.max(Math.abs(ax), Math.abs(az)), Math.max(Math.abs(ax + dx), Math.abs(az + dz)));
        least = Math.min(least, spanAt(ax, az, dx, dz, dx == 0.0 ? 0.0 : -ax / dx));
        least = Math.min(least, spanAt(ax, az, dx, dz, dz == 0.0 ? 0.0 : -az / dz));
        least = Math.min(least, spanAt(ax, az, dx, dz, dx == dz ? 0.0 : (az - ax) / (dx - dz)));
        least = Math.min(least, spanAt(ax, az, dx, dz, dx == -dz ? 0.0 : -(ax + az) / (dx + dz)));

        return least;
    }

    private static double spanAt(final double ax, final double az, final double dx, final double dz, final double along) {
        final double t = Noise.clamp(along, 0.0, 1.0);
        return Math.max(Math.abs(ax + dx * t), Math.abs(az + dz * t));
    }

    /**
     * Looks up the rivers at a point. Whoever wants lakes taken into account calls {@link #lake} on the sample
     * first; a sample that never has is treated as lying outside every lake.
     */
    public void query(final double x, final double z, final Sample out) {
        query(x, z, false, 1.0, 0.0, 0.0, 1.0, out);
    }

    /**
     * As {@link #query(double, double, Sample)}, for a column that is not a unit square in river space. The
     * factors are the inverse of its shape: they turn an offset in river space into blocks along its axes.
     */
    public void query(final double x, final double z, final double xx, final double xz, final double zx,
                      final double zz, final Sample out) {
        query(x, z, true, xx, xz, zx, zz, out);
    }

    private void query(final double x, final double z, final boolean shaped, final double xx, final double xz,
                       final double zx, final double zz, final Sample out) {
        out.channel = false;
        out.thread = false;
        out.level = 0.0;
        out.bed = 0.0;
        out.halfWidth = 0.0;
        out.piece = -1;
        out.edge = 1e6;
        out.inset = 0.0;
        out.levee = -1e6;
        out.bank = -1e6;
        out.leveeWater = -1e6;
        out.shoulder = -1e6;
        out.bar = 0.0;
        out.detail = 1.0;
        out.fall = 0.0;
        out.foot = false;
        out.spill = Double.NaN;
        out.flow = 0.0;
        out.gradient = 0.0;
        out.candidates = 0;

        if (x - originX < -half || z - originZ < -half || x - originX >= half || z - originZ >= half) return;

        final int bucket = bucket(z - originZ) * buckets + bucket(x - originX);
        double nearest = Double.MAX_VALUE;
        double nearFall = 0.0;
        double nearestBank = Double.MAX_VALUE;
        double lean = Double.NaN;
        double deepest = Double.MAX_VALUE;
        final double drowned = out.lakeWeight > LAKE_SHORE ? out.lakeLevel + 0.01 : -1e9;

        for (int b = bucketStart[bucket]; b < bucketStart[bucket + 1]; b++) {
            final int s = bucketSegments[b];

            // 1. Closest point on the piece.
            final double dx = x1[s] - x0[s];
            final double dz = z1[s] - z0[s];
            final double lengthSq = dx * dx + dz * dz;
            final double along = lengthSq < 1e-6 ? 0.0 : ((x - x0[s]) * dx + (z - z0[s]) * dz) / lengthSq;

            // On a bend the brink is not square to every piece around it, so anything within the channel's
            // width of the point where the water goes over counts as part of the fall.
            if (plunge[s] > 0f || brink[s] > 0f) {
                final double lipX = plunge[s] > 0f ? x0[s] : x1[s];
                final double lipZ = plunge[s] > 0f ? z0[s] : z1[s];
                final double lipWidth = plunge[s] > 0f ? width0[s] : width1[s];
                if (Math.hypot(x - lipX, z - lipZ) < lipWidth + FALL_ZONE) {
                    nearFall = Math.max(nearFall, Math.max(plunge[s], brink[s]));
                }
            }

            // The gorge below a waterfall reaches back to where the water truly goes over, and ends square there;
            // it must not hollow out the ground behind it.
            if (plunge[s] > 0f && along < 0.0 && -along * Math.sqrt(lengthSq) > retreat(s - 1)) continue;

            final double t = Noise.clamp(along, 0.0, 1.0);
            final double cx = x0[s] + dx * t - x;
            final double cz = z0[s] + dz * t - z;
            final double distance = Math.sqrt(cx * cx + cz * cz);

            final double halfWidth = width0[s] + (width1[s] - width0[s]) * t;
            final double reach = valleyReach(halfWidth);
            final boolean wet = halfWidth >= MIN_WET_HALF_WIDTH;
            double outside = distance - halfWidth;
            if (outside >= reach + wall[s]) continue;

            if (wet && halfWidth < THREAD_HALF_WIDTH && outside >= 0.0 && distance < THREAD_REACH) {
                if (!shaped) {
                    out.thread = true;
                } else if (span(s, x, z, xx, xz, zx, zz) <= THREAD_SPAN) {
                    outside = -1e-3;
                }
            }

            final double level = level0[s] + (level1[s] - level0[s]) * t;

            // 2. Channel: the piece whose centreline is relatively nearest owns the water level. The reach above
            // a waterfall stops square at the brink, like the gorge below it.
            if (wet && outside < 0.0 && !(brink[s] > 0f && along > 1.0) && pastLip(s, x, z) <= 0.0) {
                // Where channels meet, the bank that counts is the one furthest off.
                out.inset = Math.max(out.inset, -outside);

                final double relative = Math.min(1.0, distance / halfWidth);
                final double deep = Math.min(1.0, distance / Math.max(1e-3, halfWidth - SHELF));
                // Where channels meet, the bed is the deepest that any of them makes it. Were it the bed of the
                // one that owns the water, a stream would carry its own shallow bed and the rise to its banks out
                // over the floor of the river it joins, as a trough between two ridges under the water.
                deepest = Math.min(deepest, level - 1.0 - depth(halfWidth) * Math.pow(1.0 - deep * deep, 0.8));
                if (relative < nearest) {
                    final double length = Math.sqrt(lengthSq);
                    final double fromFoot = plunge[s] > 0f ? t * length + retreat(s - 1) : Double.MAX_VALUE;
                    final double toBrink = lipPiece[s] < 0 ? Double.MAX_VALUE : -pastLip(s, x, z);
                    final double pool = Math.max(0.0, 1.0 - fromFoot / (5.0 + halfWidth));

                    nearest = relative;
                    out.channel = true;
                    out.level = level;
                    out.halfWidth = halfWidth;
                    out.piece = s;
                    out.bed = level - 1.0 - depth(halfWidth) * Math.pow(1.0 - deep * deep, 0.8)
                            - pool * Math.min(4.0, plunge[s] * 0.3);
                    out.foot = fromFoot < FALL_ZONE;
                    out.flow = Math.atan2(dz, dx);
                    out.gradient = length > 1e-6 ? Math.max(0.0, (level0[s] - level1[s]) / length) : 0.0;
                    out.fall = fromFoot < FALL_ZONE ? plunge[s] : toBrink < FALL_ZONE ? brink[lipPiece[s]] : 0.0;
                }
            }

            // The river below a fall begins right under where the water truly goes over: from there to the brink on
            // the map, and as far out as the water comes down, the course of the river above is the lower river's.
            final int brinkPiece = lipPiece[s];
            final double past = brinkPiece < 0 ? 0.0 : pastLip(s, x, z);
            if (wet && past > 0.0) {
                final double run = Math.sqrt(lengthSq);
                final double across = s == brinkPiece && along > 1.0
                        ? Math.abs(dx * (z - z1[s]) - dz * (x - x1[s])) / run : outside + halfWidth;
                final double relative = across / halfWidth;
                final double back = retreat(brinkPiece);
                final double foot = level0[brinkPiece + 1];
                final double spill = relative < 1.0 ? spill(brink[brinkPiece], halfWidth, relative) : 0.0;
                if (relative < 1.0 && past <= back + spill
                        && Math.hypot(x - lipX[s], z - lipZ[s]) < back + spill + halfWidth) {
                    final double deep = Math.min(1.0, across / Math.max(1e-3, halfWidth - SHELF));
                    final double bed = foot - 1.0 - depth(halfWidth) * Math.pow(1.0 - deep * deep, 0.8);

                    if (past <= spill) out.spill = Math.max(level1[brinkPiece], Double.isNaN(out.spill) ? -1e6 : out.spill);
                    out.inset = Math.max(out.inset, halfWidth - across);
                    deepest = Math.min(deepest, bed);
                    if (relative < nearest) {
                        final double pool = Math.max(0.0, 1.0 - past / (5.0 + halfWidth));

                        nearest = relative;
                        out.channel = true;
                        out.level = foot;
                        out.halfWidth = halfWidth;
                        out.piece = brinkPiece + 1;
                        out.bed = bed - pool * Math.min(4.0, brink[brinkPiece] * 0.3);
                        out.foot = past < FALL_ZONE;
                        out.flow = Math.atan2(dz, dx);
                        out.gradient = 0.0;
                        out.fall = out.foot ? brink[brinkPiece] : 0.0;
                    }
                } else if (relative >= 1.0 && across - halfWidth < LEVEE_REACH && past <= back
                        && Math.hypot(x - lipX[s], z - lipZ[s]) < back + halfWidth + LEVEE_REACH
                        && foot >= TIDAL_LEVEL && foot > drowned) {
                    // Its banks hold it where the land beside it is lower.
                    out.levee = Math.max(out.levee, Math.floor(foot));
                    out.bank = Math.max(out.bank, Math.floor(foot));
                    out.leveeWater = Math.max(out.leveeWater, foot);
                }
            }

            // 3. Levee: ground right beside water must stand at least as high as the water just upstream. The
            // distance is taken to the wet part of the piece, which may end partway along it at a stream's source.
            final double widest = Math.max(width0[s], width1[s]);
            if (widest >= MIN_WET_HALF_WIDTH && lengthSq >= 1e-6) {
                double wetFrom = 0.0;
                double wetTo = 1.0;
                if (width0[s] < MIN_WET_HALF_WIDTH) {
                    wetFrom = (MIN_WET_HALF_WIDTH - width0[s]) / (width1[s] - width0[s]);
                } else if (width1[s] < MIN_WET_HALF_WIDTH) {
                    wetTo = (width0[s] - MIN_WET_HALF_WIDTH) / (width0[s] - width1[s]);
                }

                final double wetT = Noise.clamp(t, wetFrom, wetTo);
                final double wx = x0[s] + dx * wetT - x;
                final double wz = z0[s] + dz * wetT - z;
                final double wetWidth = Math.max(THREAD_HALF_WIDTH, width0[s] + (width1[s] - width0[s]) * wetT);
                final double beyond = Math.sqrt(wx * wx + wz * wz) - wetWidth;
                // A piece banks up the ground alongside its water at full height, and only a bank's width past
                // either end, where the next piece carries on; further past an end its bank comes down steeply to
                // the land. Past the line of the brink of a waterfall, at this piece's end or further on, the water
                // has gone over the fall: only the ground beside the lip holds it as it goes, and the reach below
                // shapes the rest, as low as its own water lies.
                final double length = Math.sqrt(lengthSq);
                final double ends = Math.max(0.0, Math.max(-along, along - 1.0) * length - LEVEE_REACH);
                final boolean over = pastLip(s, x, z) > LIP_HOLD;
                if (beyond < SHOULDER_REACH && !over) {
                    final double wetLevel = level0[s] + (level1[s] - level0[s]) * wetT;
                    final double upstream = wetLevel + 2.0 * Math.abs(level0[s] - level1[s]) / length;
                    // The ground kept beside the river tops out level with the block its water stands in.
                    final double top = Math.floor(upstream) + 0.5 - END_SLOPE * ends;
                    final double lateral = Math.max(0.0, beyond - LEVEE_REACH);

                    // Water whose top block is the sea's cannot spill onto land, so tidal reaches get no bank.
                    if (upstream >= TIDAL_LEVEL) {
                        // It falls away from the river, and more steeply toward its reach, so it ends as a slope.
                        // Nor is it kept near where the water goes over a fall, round which the gorge below wears
                        // its way back into the land.
                        final double lip = pastLip(s, x, z);
                        final double fade = SHOULDER_FADE * Math.max(Noise.smoothstep(SHOULDER_REACH - SHOULDER_EASE,
                                SHOULDER_REACH, beyond), Noise.smoothstep(-SHOULDER_LIP, -LIP_HOLD, lip));
                        out.shoulder = Math.max(out.shoulder, top - SHOULDER_SLOPE * lateral - fade);

                        // Ground holds water in from the block the water is in, so that is as high as a bank is
                        // built up; the valley floor beyond it is left to the ground that was there.
                        final double held = Math.floor(upstream) - EMBANKMENT_SLOPE * lateral - END_SLOPE * ends;

                        // Nor does a channel that lies in a lake and stands no higher than it anywhere near.
                        if (upstream > drowned && (beyond < LEVEE_REACH || held >= TIDAL_LEVEL)) {
                            out.levee = Math.max(out.levee, held);
                            if (beyond < LEVEE_REACH && ends == 0.0) {
                                out.bank = Math.max(out.bank, held);
                            }
                            out.leveeWater = Math.max(out.leveeWater, wetLevel);
                        }
                    }
                }
            }

            // 4. Valley side rising away from the bank; dry gullies cut a shallow notch instead.
            final double away = Math.max(0.0, outside);
            // The floor starts level with the water, so a player can climb out onto it. A gully's notch shallows to
            // that height where it starts to carry water.
            final double floor = wet ? level : level - GULLY_DEPTH * (1.0 - halfWidth / MIN_WET_HALF_WIDTH);

            // No valley lying below a waterfall is cut back behind the cliff the water comes over, whether it is the
            // valley of the river that fell or of one it meets: the land the river above runs through stands to
            // either side of the lip. The cliff's line runs across the river through the lip and bends downstream to
            // either side; a valley comes in over a few blocks in front of it, and far from the fall is cut as
            // anywhere.
            double cliff = 1.0;
            if (cliffs[s] != null) {
                for (final int over : cliffs[s]) {
                    final double run = Math.max(1e-6, Math.hypot(x1[over] - x0[over], z1[over] - z0[over]));
                    final double wayX = (x1[over] - x0[over]) / run;
                    final double wayZ = (z1[over] - z0[over]) / run;
                    final double fx = x - x1[over];
                    final double fz = z - z1[over];
                    final double far = Math.sqrt(fx * fx + fz * fz);
                    if (far >= FALL_CLIFF_FAR) continue;

                    final double aside = fz * wayX - fx * wayZ;
                    final double ahead = fx * wayX + fz * wayZ + retreat(over) - aside * aside / (2.0 * FALL_CLIFF_BEND);
                    final double behind = 1.0 - Noise.smoothstep(0.0, FALL_CLIFF_EASE, ahead);
                    cliff = Math.min(cliff, 1.0 - behind * (1.0 - Noise.smoothstep(FALL_CLIFF_NEAR, FALL_CLIFF_FAR, far)));
                }
            }
            if (out.candidates < out.valley.length && cliff > 0.0) {
                double side = valleyRise(Math.min(away, reach), halfWidth);
                if (away > reach) {
                    if (Double.isNaN(lean)) {
                        lean = WALL_SLOPE * (1.0 + WALL_VARIETY * Noise.simplex(seed + 171, x / 37.0, z / 37.0));
                    }

                    // The side steepens from the slope it has at the edge of the floor into the wall's.
                    final double from = valleySlope(reach, halfWidth);
                    final double beyond = away - reach;
                    side += lean * beyond - (lean - from) * WALL_EASE * (1.0 - Math.exp(-beyond / WALL_EASE));
                }

                out.valley[out.candidates] = floor + side;
                out.weight[out.candidates] = cliff * (1.0 - Noise.smoothstep(reach + 0.6 * wall[s], reach + wall[s], away));
                out.candidates++;
            }

            if (wet) {
                out.edge = Math.min(out.edge, away);
            }

            // Sand bar: on the side of the nearest channel that its bend turns toward.
            final double barReach = BAR_REACH + 0.9 * halfWidth;
            if (wet && outside < barReach && Math.abs(outside) < nearestBank) {
                nearestBank = Math.abs(outside);

                final boolean inside = (dx * (z - z0[s]) - dz * (x - x0[s])) * turn[s] > 0.0;
                final double across = outside < 0.0
                        ? Noise.smoothstep(0.3, 0.7, distance / halfWidth)
                        : 1.0 - Noise.smoothstep(0.5 * barReach, barReach, outside);
                out.bar = inside
                        ? across * Noise.smoothstep(0.18, 0.5, Math.abs(turn[s])) * Noise.smoothstep(1.2, 2.2, halfWidth)
                        : 0.0;
            }

            // Detail fades out completely at open water, but only by half beside a dry gully.
            final double calm = Noise.smoothstep(0.0, 10.0 + 2.0 * halfWidth, away);
            out.detail = Math.min(out.detail, wet ? calm : 0.5 + 0.5 * calm);
        }

        if (out.channel) {
            out.bed = Math.min(out.bed, deepest);
            out.fall = Math.max(out.fall, nearFall);
        }
    }
}
