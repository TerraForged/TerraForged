package com.terraforged.strathfall.world;

/**
 * Procedural bedrock. Sedimentary cover is laid down as folded, tilted strata over a crystalline basement that
 * rises to the surface under mountain belts; the lava of volcanoes overprints both.
 */
public final class Geology {
    /**
     * Sedimentary suites, each as {main rock, close relative, seam}. The main rock makes most of a cliff, the
     * relative comes in as beds and whole formations, and the seam is a thin band of contrast. They are ordered
     * from grey through pale to red, and a province's suite comes from a smooth field, so neighbouring
     * country differs by one step along that order.
     */
    private static final Rock[][] SEDIMENTARY = {
            {Rock.SLATE, Rock.STONE, Rock.QUARTZITE},
            {Rock.STONE, Rock.SHALE, Rock.SLATE},
            {Rock.CALCITE, Rock.CHALK, Rock.SHALE},
            {Rock.SANDSTONE, Rock.SANDSTONE_WHITE, Rock.SANDSTONE_RED},
            {Rock.SANDSTONE_RED, Rock.SANDSTONE, Rock.SANDSTONE_WHITE},
    };
    /**
     * The sandstone of dry country, yellow and red. Each is one colour all through, so a cliff or slope cut into
     * it shows no stripes of the other.
     */
    private static final Rock[][] DESERT = {
            {Rock.SANDSTONE, Rock.SANDSTONE_WHITE, Rock.SANDSTONE_WHITE},
            {Rock.SANDSTONE_RED, Rock.SANDSTONE_RED, Rock.SANDSTONE_RED},
    };
    private static final Rock[][] BASEMENT = {
            {Rock.SLATE, Rock.STONE, Rock.QUARTZITE},
            {Rock.STONE, Rock.SLATE, Rock.QUARTZITE},
            {Rock.STONE, Rock.QUARTZITE, Rock.MARBLE},
            {Rock.QUARTZITE, Rock.MARBLE, Rock.STONE},
    };
    /** The two basements found under each sedimentary suite, chosen to sit well beside it. */
    private static final int[][] BASEMENT_UNDER = {{0, 1}, {1, 2}, {3, 2}, {2, 3}, {2, 1}};
    private static final Rock[] VOLCANIC = {Rock.BASALT, Rock.VOLCANIC, Rock.VOLCANIC};
    /**
     * The clays of badlands. Each formation is mostly one of the main clays, its beds broken now and then by
     * another of them or by a thin seam of pale, grey or purple clay. Purple is only ever a seam, so it never fills
     * a whole formation beside the reds.
     */
    private static final Rock[] BAND_MAIN = {Rock.CLAY_SCARLET, Rock.CLAY_RED, Rock.CLAY_ORANGE, Rock.CLAY_BROWN,
            Rock.CLAY_RED, Rock.CLAY_SCARLET};
    private static final Rock[] BAND_SEAM = {Rock.CLAY_WHITE, Rock.CLAY_YELLOW, Rock.CLAY_GREY, Rock.CLAY_BROWN,
            Rock.CLAY_PURPLE};
    /**
     * The rock of dry country is a set of shares, kept apart from the province, of eight bits each from these
     * up: how much of its sandstone is red, how much of the stack is banded clay, and how much desert sandstone.
     * The lowest bit is set on every dry column, so zero means none.
     */
    private static final int DRY_FLAG = 1;
    private static final int RED_SHIFT = 1;
    private static final int CLAY_SHIFT = 9;
    private static final int SAND_SHIFT = 17;
    private static final int SHARE_BITS = 0xff;
    /**
     * Thickness of the tongues in which the rocks of dry country interleave. Each is wholly one rock's, and the
     * share of tongues each rock takes follows the shares of the column, so one colour gives way to the next
     * bed by bed across a border rather than at a wall.
     */
    private static final double TONGUE_BED = 7.0;
    private static final double BAND_FORMATION = 9.0;
    private static final double BAND_BED = 2.6;
    /** Typical thickness of a formation: a run of beds laid down under the same conditions. */
    private static final double FORMATION_THICKNESS = 46.0;
    /** One thin seam of contrasting rock is tried for in every stretch of this thickness. */
    private static final double SEAM_SPACING = 31.0;
    /** Basement banding is this many times coarser than sedimentary bedding. */
    private static final double BASEMENT_COARSENESS = 3.2;
    /** Wavelength and height of the tight folds in mountain belts. */
    private static final double CRUMPLE_LENGTH = 400.0;
    private static final double CRUMPLE_HEIGHT = 46.0;
    private static final double FAULT_SPACING = 1800.0;
    private static final double FAULT_THROW = 22.0;
    /** Height of the broad rolls of the strata under dry country. */
    private static final double GENTLE_ROLL = 18.0;
    private static final int HARDNESS_SAMPLES = 10;
    private static final int VOLCANIC_FLAG = 1 << 6;
    /** Set where the sedimentary cover lies thick enough that the basement is never met. */
    private static final int COVER_FLAG = 1 << 7;
    /** Fifteen bits of a province from here up hold a number drawn from the world seed, so no two worlds share strata. */
    private static final int SALT_SHIFT = 8;
    private static final int SALT_MASK = 0x7fff;
    /** Six bits from here up say how far the column lies from its suite's border with the one before to the next. */
    private static final int FACIES_SHIFT = 23;
    private static final int FACIES_STEPS = 64;
    /** Share of the way across a suite over which its beds interleave with a neighbouring suite's. */
    private static final double FACIES_REACH = 0.06;
    private static final double FACIES_BED = 13.0;

    private final int seed;
    private final Settings settings;
    private final Tectonics tectonics;
    private final double provinceLength;
    private final double foldLength;

    public Geology(final int seed, final Settings settings, final Tectonics tectonics) {
        this.seed = seed;
        this.settings = settings;
        this.tectonics = tectonics;
        this.provinceLength = settings.worldSize * 0.32;
        this.foldLength = 1000.0;
    }

    /**
     * Province identity of a column, packed for {@link #rock(int, int, float, float, int, int)}. Where lava is the
     * rock of the ground the caller marks it with {@link #volcanic(int)}.
     */
    public int province(final double x, final double z) {
        // Warm country leans toward the sandstones and cold country toward the grey rocks, so the red suites
        // gather where the deserts are.
        final double warmth = Noise.clamp(Climate.seaLevelTemperature(settings, z) / 30.0, 0.0, 1.0) - 0.5;
        final double a = Noise.fbm(seed + 51, x / provinceLength, z / provinceLength, 2, 0.5) * 0.7 + 0.6 * warmth;
        final double b = Noise.fbm(seed + 52, x / provinceLength, z / provinceLength, 2, 0.5);
        final double suite = Noise.clamp((a * 0.5 + 0.5) * 1.2 * SEDIMENTARY.length - 0.1 * SEDIMENTARY.length,
                0.0, SEDIMENTARY.length - 1e-6);
        final int sediment = (int) suite;
        final int facies = (int) ((suite - sediment) * FACIES_STEPS);
        final int basement = BASEMENT_UNDER[sediment][b > 0.0 ? 1 : 0];

        return sediment | (basement << 3) | ((Noise.hash(seed, 59, 0) & SALT_MASK) << SALT_SHIFT)
                | (facies << FACIES_SHIFT);
    }

    /**
     * The rock of dry country at a column, for {@link #rock}: how far it is desert sandstone, how far of that is
     * red rather than yellow, and how far it is the banded clay of badlands, each in [0, 1]. Where it is neither,
     * the rock is the province's own. Sandstone and clay are the same however deep they are cut. Badland clay is
     * red country's, so the sandstone between its tongues is red wherever there is clay.
     */
    public static int dry(final double sand, final double red, final double clay) {
        final double redder = Math.max(red, Noise.smoothstep(0.0, 0.25, clay));
        return DRY_FLAG | quantise(redder) << RED_SHIFT | quantise(clay) << CLAY_SHIFT | quantise(sand) << SAND_SHIFT;
    }

    private static int quantise(final double share) {
        return (int) Math.round(Noise.clamp(share, 0.0, 1.0) * SHARE_BITS);
    }

    /** One of the shares of dry country, in [0, 1]. */
    private static double shareOf(final int dry, final int shift) {
        return ((dry >>> shift) & SHARE_BITS) / (double) SHARE_BITS;
    }

    /** A province whose rock is limestone however deep it is cut, as under a stone forest. */
    public static int limestone(final int province) {
        return (province & ~7) | 2 | COVER_FLAG;
    }

    /** A province overprinted by volcanic rock, as under the cone of a volcano and the lava fields round it. */
    public static int volcanic(final int province) {
        return province | VOLCANIC_FLAG;
    }

    /**
     * Vertical displacement of the strata at a column. Everywhere they tilt a little and roll in broad folds.
     * Mountain belts crumple them into tight folds as well, and faults break them into blocks that have slipped
     * past each other.
     */
    public float fold(final double x, final double z) {
        final double tiltAngle = Noise.simplex(seed + 53, x / (provinceLength * 2.0), z / (provinceLength * 2.0)) * Math.PI;
        final double tilt = 0.035 + 0.03 * Noise.simplex(seed + 54, x / provinceLength, z / provinceLength);
        final double regional = (x * Math.cos(tiltAngle) + z * Math.sin(tiltAngle)) * tilt;
        final double folding = 46.0 * Noise.fbm(seed + 55, x / foldLength, z / foldLength, 3, 0.45);

        final double belt = Noise.smoothstep(0.1, 0.55, tectonics.orogeny(x, z));
        final double crumpleAngle = Noise.simplex(seed + 58, x / (provinceLength * 1.5), z / (provinceLength * 1.5)) * Math.PI;
        final double across = (x * Math.cos(crumpleAngle) + z * Math.sin(crumpleAngle)) / CRUMPLE_LENGTH;
        final double wander = 0.7 * Noise.simplex(seed + 60, x / 520.0, z / 520.0);
        final double strength = 0.55 + 0.45 * Noise.simplex(seed + 61, x / 610.0, z / 610.0);
        final double crumpling = CRUMPLE_HEIGHT * belt * strength * Math.sin((across + wander) * 2.0 * Math.PI);

        // A fault runs wherever this noise crosses zero; the ground on one side stands a throw above the other.
        final double side = Noise.simplex(seed + 62, x / FAULT_SPACING, z / FAULT_SPACING);
        final double faulting = FAULT_THROW * (0.4 + 0.6 * belt) * (Noise.smoothstep(-0.003, 0.003, side) - 0.5);

        return (float) (regional * 0.5 + folding + crumpling + faulting);
    }

    /**
     * The strata's displacement under dry country, where the beds show in long bands across every slope: the same
     * regional tilt and faults as {@link #fold}, but only the broadest of its rolls and none of the tight folds of
     * mountain belts, which there would wind the bands into swirls.
     */
    public float gentleFold(final double x, final double z) {
        final double tiltAngle = Noise.simplex(seed + 53, x / (provinceLength * 2.0), z / (provinceLength * 2.0)) * Math.PI;
        final double tilt = 0.035 + 0.03 * Noise.simplex(seed + 54, x / provinceLength, z / provinceLength);
        final double regional = (x * Math.cos(tiltAngle) + z * Math.sin(tiltAngle)) * tilt;
        final double rolling = GENTLE_ROLL * Noise.simplex(seed + 55, x / (2.0 * foldLength), z / (2.0 * foldLength));
        final double side = Noise.simplex(seed + 62, x / FAULT_SPACING, z / FAULT_SPACING);
        final double faulting = 0.5 * FAULT_THROW * (Noise.smoothstep(-0.003, 0.003, side) - 0.5);

        return (float) (regional * 0.5 + rolling + faulting);
    }

    /** Y of the top of the crystalline basement. */
    public int basementTop(final double x, final double z) {
        final double belt = Noise.smoothstep(0.08, 0.5, tectonics.orogeny(x, z));
        final double relief = 34.0 * Noise.fbm(seed + 56, x / 420.0, z / 420.0, 3, 0.5);

        return (int) (settings.seaLevel - 70 + relief + belt * settings.relief() * 1.4);
    }

    /**
     * Position of a column across the basement's foliation. Metamorphic banding dips steeply, so it is laid out
     * along a horizontal strike direction rather than in flat layers.
     */
    public float strike(final int province, final double x, final double z) {
        final double angle = 0.4 + ((province >> 3) & 7) * 0.9;
        // Rock that has flowed under heat and pressure is banded in swirls, not straight stripes.
        final double swirl = 100.0 * Noise.fbm(seed + 63, x / 320.0, z / 320.0, 2, 0.5);

        return (float) (x * Math.cos(angle) + z * Math.sin(angle) + swirl);
    }

    /**
     * The rock at a height in a column.
     *
     * @param dry the rock of dry country there, from {@link #dry}, or zero for none
     */
    public static Rock rock(final int province, final int dry, final float fold, final float strike,
                            final int basementTop, final int y) {
        final int salt = (province >>> SALT_SHIFT) & SALT_MASK;
        if ((province & VOLCANIC_FLAG) != 0) {
            return bed(VOLCANIC, Rock.BASALT, salt + 900, y + fold);
        }

        // Dry country's rock comes in tongues, each wholly clay, sandstone or the country's own, in the shares of
        // the column; so where the shares change, one rock gives way to the next bed by bed.
        if (dry != 0) {
            final int tongue = layer(salt + 30, (y + fold) / TONGUE_BED);
            if (Noise.hash01(salt + 32, tongue, 0) < shareOf(dry, CLAY_SHIFT)) return band(salt + 700, y + fold);

            if (Noise.hash01(salt + 33, tongue, 0) < shareOf(dry, SAND_SHIFT)) {
                final int id = Noise.hash01(salt + 34, tongue, 0) < shareOf(dry, RED_SHIFT) ? 1 : 0;
                return bed(DESERT[id], DESERT[id][0], salt + 60 + id * 20, y + fold);
            }
        }

        if (y <= basementTop && (province & COVER_FLAG) == 0) {
            final int id = (province >> 3) & 7;
            final Rock[] suite = BASEMENT[id];
            return bed(suite, suite[0], salt + 500 + id * 20, (strike + y * 0.4f + fold * 1.5f) / BASEMENT_COARSENESS);
        }

        // Where two suites meet their beds interleave, each tonguing out into the other, so the border between
        // them is never a wall.
        final double across = (((province >>> FACIES_SHIFT) & (FACIES_STEPS - 1)) + 0.5) / FACIES_STEPS;
        final int tongue = layer(salt + 30, (y + fold) / FACIES_BED);
        final double reach = FACIES_REACH * (2.0 * Noise.hash01(salt + 31, tongue, 0) - 1.0);
        final int own = province & 7;
        final int id = across + reach >= 1.0 ? Math.min(SEDIMENTARY.length - 1, own + 1)
                : across + reach < 0.0 ? Math.max(0, own - 1)
                : own;
        // Now and then a whole formation is the main rock of the next suite along, as it is in the next province.
        final int beside = (salt & 1) == 0 ? Math.max(0, id - 1) : Math.min(SEDIMENTARY.length - 1, id + 1);

        return bed(SEDIMENTARY[id], SEDIMENTARY[beside][0], salt + id * 20, y + fold);
    }

    /**
     * The rock at a position in a stack of strata. The stack is built at three scales, each with its own uneven
     * spacing so that nothing repeats: formations tens of blocks thick, the beds inside each, and thin seams.
     *
     * @param suite    {main rock, close relative, seam}
     * @param beside   the rock of the formations that belong to another suite
     * @param position height in the stack, in blocks
     */
    private static Rock bed(final Rock[] suite, final Rock beside, final int salt, final double position) {
        // 1. Seams: one to three blocks of contrast, at an uneven spacing.
        final double seamCell = position / SEAM_SPACING;
        final int seam = Noise.floor(seamCell);
        final double seamAt = seam + 0.2 + 0.6 * Noise.hash01(salt + 1, seam, 0);
        final double seamHalf = (0.5 + 1.1 * Noise.hash01(salt + 2, seam, 0)) / SEAM_SPACING;
        if (Noise.hash01(salt + 3, seam, 0) < 0.7 && Math.abs(seamCell - seamAt) < seamHalf) return suite[2];

        // 2. Formations: massive main rock, massive relative, thin alternating beds, or the suite next door.
        final int formation = layer(salt + 4, position / FORMATION_THICKNESS);
        final double kind = Noise.hash01(salt + 5, formation, 0);
        final boolean thinBedded = kind >= 0.72 && kind < 0.87;
        final double thickness = thinBedded
                ? 2.0 + 2.5 * Noise.hash01(salt + 6, formation, 0)
                : 5.0 + 11.0 * Noise.hash01(salt + 6, formation, 0);

        // 3. Beds: most belong to the formation's own rock, and a share to the other.
        final double pick = Noise.hash01(salt + 8, layer(salt + 7, position / thickness), formation);
        if (kind < 0.5) return pick < 0.12 ? suite[1] : suite[0];
        if (kind < 0.72) return pick < 0.2 ? suite[0] : suite[1];
        if (thinBedded) return pick < 0.5 ? suite[0] : suite[1];

        return pick < 0.15 ? suite[0] : beside;
    }

    /** The clay at a position in the banded stack of badlands. */
    private static Rock band(final int salt, final double position) {
        final int formation = layer(salt, position / BAND_FORMATION);
        final Rock main = BAND_MAIN[(int) (Noise.hash01(salt + 1, formation, 0) * BAND_MAIN.length)];
        final int bed = layer(salt + 2, position / BAND_BED);
        final double pick = Noise.hash01(salt + 3, bed, formation);
        if (pick < 0.26) return BAND_SEAM[(int) (Noise.hash01(salt + 4, bed, 0) * BAND_SEAM.length)];
        if (pick < 0.46) return BAND_MAIN[(int) (Noise.hash01(salt + 5, bed, 0) * BAND_MAIN.length)];

        return main;
    }

    /** Index of the layer holding {@code position} in a stack of layers about one unit thick, none the same. */
    private static int layer(final int salt, final double position) {
        final int cell = Noise.floor(position);
        final double base = cell + 0.7 * Noise.hash01(salt, cell, 1);

        return position < base ? cell - 1 : cell;
    }

    /**
     * Reads the rock of one column after another, block by block, giving exactly what {@link #rock} gives. A
     * formation, a bed and a seam each run for many blocks, and all they are drawn from is remembered until
     * the block asked for lies in another, so a run of blocks up a column costs a fraction of asking afresh for
     * each. What is remembered depends only on the strata's salt and the layer, never on the column, so it
     * carries from one column to the next. Each reading also tells how far up the column the same rock runs
     * ({@link #same}), so a reader going up need only ask again past that. Not for sharing between threads.
     */
    public static final class Strata {
        /** No reading counts the rock the same further up than this many blocks. */
        private static final double SAME_REACH = 4096.0;
        /**
         * Share of a block by which {@link #same} stops short of a change. A height in the stack is worked out in
         * floats from the column's fold and strike, so the heights of blocks one above the next fall short of
         * evenly spaced by the rounding of numbers as large as the strike, which is about the width of the world:
         * a few thousandths of a block, and under a tenth of one in the largest world the settings allow.
         */
        private static final double SAME_MARGIN = 0.25;
        /** Strike past which float rounding outgrows {@link #SAME_MARGIN}; far outside any world the settings allow. */
        private static final float STRIKE_REACH = 1 << 19;
        private int province;
        private int dry;
        private float fold;
        private float strike;
        private int basementTop;
        private final Layer formations = new Layer();
        private final Layer beds = new Layer();
        private final Layer tongues = new Layer();
        private final Layer bandFormations = new Layer();
        private final Layer bandBeds = new Layer();
        private boolean seamKnown;
        private int seamSalt;
        private int seam;
        private double seamAt;
        private double seamHalf;
        private boolean seamLaid;
        private boolean formationKnown;
        private int formationSalt;
        private int formation;
        private double kind;
        private double thickness;
        private boolean bedKnown;
        private int bedSalt;
        private int bed;
        private int bedFormation;
        private double pick;
        private boolean tongueKnown;
        private int tongueSalt;
        private int tongue;
        private double reach;
        private boolean dryKnown;
        private int drySalt;
        private int dryTongue;
        private double dryClay;
        private double drySand;
        private double dryRed;
        private boolean bandKnown;
        private int bandSalt;
        private int bandFormation;
        private Rock bandMain;
        private boolean bandBedKnown;
        private int bandBedSalt;
        private int bandBed;
        private int bandBedFormation;
        private double bandPick;
        private Rock bandSeam;
        private Rock bandOther;
        /** What the column's rock draws on that is the same at every height, worked out as the column is turned to. */
        private int columnSalt;
        private Rock[] basementSuite;
        private int basementSalt;
        private double across;
        private boolean settled;
        private Rock[] ownSuite;
        private Rock ownBeside;
        private int ownSalt;
        private double clayShare;
        private double sandShare;
        private double redShare;
        /**
         * The height last read, how many blocks up from it nothing the rock there was drawn from changes, and the
         * height above which the rock is not counted the same whatever that comes to.
         */
        private int read;
        private double clear;
        private int cap;

        /** Turns to the column with these strata, as a {@link ChunkPlan} holds them. */
        public void column(final int province, final int dry, final float fold, final float strike,
                           final int basementTop) {
            this.province = province;
            this.dry = dry;
            this.fold = fold;
            this.strike = strike;
            this.basementTop = basementTop;

            final int salt = (province >>> SALT_SHIFT) & SALT_MASK;
            final int basement = (province >> 3) & 7;
            final int own = province & 7;
            columnSalt = salt;
            basementSuite = BASEMENT[basement];
            basementSalt = salt + 500 + basement * 20;
            across = (((province >>> FACIES_SHIFT) & (FACIES_STEPS - 1)) + 0.5) / FACIES_STEPS;
            // A tongue never reaches further than FACIES_REACH either way, so a column this far inside its suite
            // keeps the suite's own rock whichever tongue it is in.
            settled = across - FACIES_REACH >= 0.0 && across + FACIES_REACH < 1.0;
            ownSuite = SEDIMENTARY[own];
            ownBeside = SEDIMENTARY[(salt & 1) == 0 ? Math.max(0, own - 1)
                    : Math.min(SEDIMENTARY.length - 1, own + 1)][0];
            ownSalt = salt + own * 20;
            if (dry != 0) {
                clayShare = shareOf(dry, CLAY_SHIFT);
                sandShare = shareOf(dry, SAND_SHIFT);
                redShare = shareOf(dry, RED_SHIFT);
            }
        }

        /** The rock at a height in the column, the same as {@link Geology#rock} gives for it. */
        public Rock rock(final int y) {
            final int salt = columnSalt;
            read = y;
            clear = SAME_REACH;
            cap = Integer.MAX_VALUE;
            if ((province & VOLCANIC_FLAG) != 0) {
                return bed(VOLCANIC, Rock.BASALT, salt + 900, y + fold, 1.0);
            }

            if (dry != 0) {
                final int layer = tongues.of(salt + 30, (y + fold) / TONGUE_BED);
                clear = Math.min(clear, tongues.room * TONGUE_BED);
                if (!dryKnown || drySalt != salt || dryTongue != layer) {
                    dryKnown = true;
                    drySalt = salt;
                    dryTongue = layer;
                    dryClay = Noise.hash01(salt + 32, layer, 0);
                    drySand = Noise.hash01(salt + 33, layer, 0);
                    dryRed = Noise.hash01(salt + 34, layer, 0);
                }

                if (dryClay < clayShare) return band(salt + 700, y + fold);

                if (drySand < sandShare) {
                    final int id = dryRed < redShare ? 1 : 0;
                    return bed(DESERT[id], DESERT[id][0], salt + 60 + id * 20, y + fold, 1.0);
                }
            }

            if (y <= basementTop && (province & COVER_FLAG) == 0) {
                final double position = (strike + y * 0.4f + fold * 1.5f) / BASEMENT_COARSENESS;
                cap = basementTop;

                return bed(basementSuite, basementSuite[0], basementSalt, position, 0.4 / BASEMENT_COARSENESS);
            }

            if (settled) return bed(ownSuite, ownBeside, ownSalt, y + fold, 1.0);

            final int layer = tongues.of(salt + 30, (y + fold) / FACIES_BED);
            clear = Math.min(clear, tongues.room * FACIES_BED);
            if (!tongueKnown || tongueSalt != salt || tongue != layer) {
                tongueKnown = true;
                tongueSalt = salt;
                tongue = layer;
                reach = FACIES_REACH * (2.0 * Noise.hash01(salt + 31, layer, 0) - 1.0);
            }

            final int own = province & 7;
            final int id = across + reach >= 1.0 ? Math.min(SEDIMENTARY.length - 1, own + 1)
                    : across + reach < 0.0 ? Math.max(0, own - 1)
                    : own;
            final int beside = (salt & 1) == 0 ? Math.max(0, id - 1) : Math.min(SEDIMENTARY.length - 1, id + 1);

            return bed(SEDIMENTARY[id], SEDIMENTARY[beside][0], salt + id * 20, y + fold, 1.0);
        }

        /**
         * Y up to which the column's rock is the same as the last read, from the height it was read at, which is the
         * least this gives. It stops short of the first height at which anything that rock was drawn from changes
         * by {@link #SAME_MARGIN}.
         */
        public int same() {
            if (Math.abs(strike) >= STRIKE_REACH) return read;

            return Math.min(cap, read + Math.max(0, (int) Math.floor(clear - SAME_MARGIN)));
        }

        /**
         * @param rate how far up the stack a block up the column goes
         */
        private Rock bed(final Rock[] suite, final Rock beside, final int salt, final double position,
                         final double rate) {
            // 1. Seams.
            final double seamCell = position / SEAM_SPACING;
            final int cell = Noise.floor(seamCell);
            if (!seamKnown || seamSalt != salt || seam != cell) {
                seamKnown = true;
                seamSalt = salt;
                seam = cell;
                seamAt = cell + 0.2 + 0.6 * Noise.hash01(salt + 1, cell, 0);
                seamHalf = (0.5 + 1.1 * Noise.hash01(salt + 2, cell, 0)) / SEAM_SPACING;
                seamLaid = Noise.hash01(salt + 3, cell, 0) < 0.7;
            }

            // A seam runs to its top; under one the rock runs to its foot, and over it to the next stretch.
            final boolean seamed = seamLaid && Math.abs(seamCell - seamAt) < seamHalf;
            final double seamEnd = seamed ? seamAt + seamHalf
                    : seamLaid && seamCell < seamAt ? seamAt - seamHalf
                    : cell + 1.0;
            clear = Math.min(clear, (seamEnd - seamCell) * SEAM_SPACING / rate);
            if (seamed) return suite[2];

            // 2. Formations.
            final int layer = formations.of(salt + 4, position / FORMATION_THICKNESS);
            clear = Math.min(clear, formations.room * FORMATION_THICKNESS / rate);
            if (!formationKnown || formationSalt != salt || formation != layer) {
                formationKnown = true;
                formationSalt = salt;
                formation = layer;
                kind = Noise.hash01(salt + 5, layer, 0);
                thickness = kind >= 0.72 && kind < 0.87
                        ? 2.0 + 2.5 * Noise.hash01(salt + 6, layer, 0)
                        : 5.0 + 11.0 * Noise.hash01(salt + 6, layer, 0);
            }

            // 3. Beds.
            final int within = beds.of(salt + 7, position / thickness);
            clear = Math.min(clear, beds.room * thickness / rate);
            if (!bedKnown || bedSalt != salt || bed != within || bedFormation != layer) {
                bedKnown = true;
                bedSalt = salt;
                bed = within;
                bedFormation = layer;
                pick = Noise.hash01(salt + 8, within, layer);
            }

            if (kind < 0.5) return pick < 0.12 ? suite[1] : suite[0];
            if (kind < 0.72) return pick < 0.2 ? suite[0] : suite[1];
            if (kind < 0.87) return pick < 0.5 ? suite[0] : suite[1];

            return pick < 0.15 ? suite[0] : beside;
        }

        private Rock band(final int salt, final double position) {
            final int layer = bandFormations.of(salt, position / BAND_FORMATION);
            clear = Math.min(clear, bandFormations.room * BAND_FORMATION);
            if (!bandKnown || bandSalt != salt || bandFormation != layer) {
                bandKnown = true;
                bandSalt = salt;
                bandFormation = layer;
                bandMain = BAND_MAIN[(int) (Noise.hash01(salt + 1, layer, 0) * BAND_MAIN.length)];
            }

            final int within = bandBeds.of(salt + 2, position / BAND_BED);
            clear = Math.min(clear, bandBeds.room * BAND_BED);
            if (!bandBedKnown || bandBedSalt != salt || bandBed != within || bandBedFormation != layer) {
                bandBedKnown = true;
                bandBedSalt = salt;
                bandBed = within;
                bandBedFormation = layer;
                bandPick = Noise.hash01(salt + 3, within, layer);
                bandSeam = BAND_SEAM[(int) (Noise.hash01(salt + 4, within, 0) * BAND_SEAM.length)];
                bandOther = BAND_MAIN[(int) (Noise.hash01(salt + 5, within, 0) * BAND_MAIN.length)];
            }

            if (bandPick < 0.26) return bandSeam;
            if (bandPick < 0.46) return bandOther;

            return bandMain;
        }

        /**
         * {@link Geology#layer} with the uneven base of the last cell it looked in remembered, and that of the cell
         * above, which is where the layer over that base ends.
         */
        private static final class Layer {
            private boolean known;
            private int salt;
            private int cell;
            private double base;
            private double above;
            /** How far above the position last asked for its layer runs. */
            private double room;

            int of(final int salt, final double position) {
                final int at = Noise.floor(position);
                if (!known || this.salt != salt || cell != at) {
                    known = true;
                    this.salt = salt;
                    cell = at;
                    base = at + 0.7 * Noise.hash01(salt, at, 1);
                    above = at + 1 + 0.7 * Noise.hash01(salt, at + 1, 1);
                }

                if (position < base) {
                    room = base - position;
                    return at - 1;
                }

                room = above - position;
                return at;
            }
        }
    }

    /** The rock at a position; {@code lava} says whether a volcano's lava is the rock of the ground there. */
    public Rock rockAt(final double x, final int y, final double z, final boolean lava) {
        final int province = lava ? volcanic(province(x, z)) : province(x, z);
        return rock(province, 0, fold(x, z), strike(province, x, z), basementTop(x, z), y);
    }

    /** Representative near-surface hardness used to set erodibility before the terrain exists. */
    public double hardness(final double x, final double z) {
        // A lava province wears down as lava across all of it, buried or not.
        final int province = tectonics.volcanic(x, z) > 0.5 ? volcanic(province(x, z)) : province(x, z);
        final float fold = fold(x, z);
        final int basementTop = basementTop(x, z);
        final float strike = strike(province, x, z);
        final int reference = settings.seaLevel + 30;

        double sum = 0.0;
        for (int i = 0; i < HARDNESS_SAMPLES; i++) {
            sum += rock(province, 0, fold, strike, basementTop, reference + i * 5).hardness;
        }

        return sum / HARDNESS_SAMPLES;
    }
}
