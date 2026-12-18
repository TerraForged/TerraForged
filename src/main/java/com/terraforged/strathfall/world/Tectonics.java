package com.terraforged.strathfall.world;

/** Analytic large-scale structure: where land sits, where the crust is being pushed up and where it is volcanic. */
public final class Tectonics {
    private final int seed;
    private final double half;
    private final double continentLength;
    private final double rangeLength;
    private final double warpLength;
    private final double warpAmount;
    private final double hillLength;
    /** Mountain belts and the massifs along them are laid out this much broader than the other landforms. */
    private static final double MOUNTAIN_BREADTH = 1.15;
    /** Uplift of hill country: enough to stand above the plains, far too little for mountains. */
    private static final double HILL_UPLIFT = 0.2;
    /** Uplift of rolling country outside the basins: it stands a little above the plains it borders. */
    private static final double DOWN_UPLIFT = 0.06;
    /** Share of the uneven uplift of ordinary uplands that rolling country goes without. */
    private static final double DOWN_EVENNESS = 0.35;
    /** Share of a mountain belt's uplift that is lost where it crosses a basin, which keeps the plains level. */
    private static final double BASIN_SHELTER = 0.8;

    /** In an endless world: how much broader the continents are than the coastal field, and the weight of each. */
    private static final double MACRO_BREADTH = Double.parseDouble(System.getProperty("macroBreadth", "4.5"));
    private static final double MACRO_WEIGHT = Double.parseDouble(System.getProperty("macroWeight", "1.0"));
    private static final double STRAIT_WEIGHT = Double.parseDouble(System.getProperty("straitWeight", "0.1"));
    private static final double COAST_WEIGHT = Double.parseDouble(System.getProperty("coastWeight", "0.3"));
    /** True when the land has no edge: the fields run on for ever and a world is a window onto them. */
    private final boolean unbounded;

    public Tectonics(final int seed, final Settings settings) {
        this(seed, settings, false);
    }

    public Tectonics(final int seed, final Settings settings, final boolean unbounded) {
        final double size = settings.worldSize;

        this.unbounded = unbounded;
        this.seed = seed;
        this.half = settings.halfSize();
        this.continentLength = size * 0.30 * settings.continentScale;
        this.rangeLength = size * 0.21 * settings.mountainScale;
        this.warpLength = size * 0.30;
        this.warpAmount = size * 0.07;
        this.hillLength = size * 0.045 * settings.mountainScale;
    }

    /** Unbounded land tendency; the map builder thresholds it to hit the requested land fraction. */
    public double landness(final double x, final double z) {
        final double u = Math.abs(x) / half;
        final double v = Math.abs(z) / half;
        final double edge = unbounded ? 0.0 : Math.sqrt(Math.sqrt(u * u * u * u + v * v * v * v));
        if (edge >= 0.97) return -10.0;

        final double wx = x + warpAmount * Noise.fbm(seed + 11, x / warpLength, z / warpLength, 3, 0.5);
        final double wz = z + warpAmount * Noise.fbm(seed + 12, x / warpLength, z / warpLength, 3, 0.5);
        final double continent = Noise.fbm(seed + 13, wx / continentLength, wz / continentLength, 6, 0.53);
        final double strait = 1.0 - Math.abs(Noise.simplex(seed + 14, wx / (continentLength * 1.6), wz / (continentLength * 1.6)));

        if (unbounded) {
            // A finite world gathers its land toward the middle. Without an edge to do that the same field makes
            // an archipelago, so a far broader one decides where the continents and the oceans are and the
            // first is left to shape their coasts.
            final double macroLength = continentLength * MACRO_BREADTH;
            final double macro = Noise.fbm(seed + 15, wx / macroLength, wz / macroLength, 3, 0.5);

            return MACRO_WEIGHT * macro + COAST_WEIGHT * continent - STRAIT_WEIGHT * Noise.smoothstep(0.8, 1.0, strait);
        }

        return continent - 0.28 * Noise.smoothstep(0.8, 1.0, strait) - 1.1 * Noise.smoothstep(0.7, 0.97, edge);
    }

    /** Mountain-building intensity in [0, 1]: long sinuous belts that are only active in some regions. */
    public double orogeny(final double x, final double z) {
        final double wx = x + warpAmount * Noise.fbm(seed + 21, x / warpLength, z / warpLength, 3, 0.5);
        final double wz = z + warpAmount * Noise.fbm(seed + 22, x / warpLength, z / warpLength, 3, 0.5);

        final double beltLength = rangeLength * MOUNTAIN_BREADTH;
        final double primary = 1.0 - Math.abs(Noise.simplex(seed + 23, wx / beltLength, wz / beltLength));
        final double secondary = 1.0 - Math.abs(Noise.simplex(seed + 24, wx / (beltLength * 0.45), wz / (beltLength * 0.45)));
        final double active = Noise.smoothstep(-0.3, 0.15, Noise.fbm(seed + 25, x / (rangeLength * 2.2), z / (rangeLength * 2.2), 2, 0.5));

        final double breadth = 0.16 * Noise.fbm(seed + 26, x / (rangeLength * 0.6), z / (rangeLength * 0.6), 2, 0.5);
        final double belt = Noise.smoothstep(0.36 + breadth, 0.96, primary);
        final double spur = Noise.smoothstep(0.58, 0.97, secondary) * 0.7;

        return Noise.clamp(Math.max(belt, spur) * active + belt * 0.12, 0.0, 1.0);
    }

    /**
     * Rock uplift rate in roughly [0.03, 1.3], before the coastal ramp applied by the map builder. Broad basins
     * with almost no uplift erode down to plains; belts stand as mountains; the rest is hill and plateau country.
     */
    public double uplift(final double x, final double z) {
        final double belt = orogeny(x, z);
        final double hills = Noise.smoothstep(-0.25, 0.65, Noise.fbm(seed + 31, x / hillLength, z / hillLength, 3, 0.5));
        final double massifLength = hillLength * 1.7 * MOUNTAIN_BREADTH;
        final double massif = 0.65 + 0.35 * Noise.ridged(seed + 32, x / massifLength, z / massifLength, 3, 0.5);
        final double plateau = Noise.smoothstep(0.35, 0.7, Noise.fbm(seed + 33, x / (rangeLength * 1.3), z / (rangeLength * 1.3), 2, 0.5));

        final double basin = 1.0 - lowland(x, z);

        // Ranges differ in vigour: young belts stand tall and sharp, old ones are worn down to long low ridges.
        final double vigour = 0.55 + 0.45 * Noise.smoothstep(-0.35, 0.25, Noise.fbm(seed + 37, x / (rangeLength * 1.9), z / (rangeLength * 1.9), 2, 0.5));

        final double downs = downland(x, z);

        return 0.03 + (0.17 * hills + 0.24 * plateau) * (0.12 + 0.88 * basin) * (1.0 - DOWN_EVENNESS * downs)
                + 1.1 * Math.pow(belt, 1.15) * massif * vigour * (1.0 - BASIN_SHELTER * (1.0 - basin))
                + HILL_UPLIFT * hillCountry(x, z) + DOWN_UPLIFT * downs * basin;
    }

    /**
     * Weight in [0, 1] of hill country: broad uplands of rounded, level-topped fells with wide valleys between,
     * broken here and there by a line of crags or a single higher peak. It keeps clear of mountain belts,
     * tablelands and the floors of the great basins.
     */
    public double hillCountry(final double x, final double z) {
        final double low = lowland(x, z);

        return hillRegion(x, z) * (1.0 - basinEdge(low)) * (1.0 - Noise.smoothstep(0.12, 0.4, orogeny(x, z)))
                * (1.0 - tableland(x, z)) * (1.0 - 0.8 * low);
    }

    /**
     * Weight in [0, 1] of rolling country: long, low swells of open ground, gentler than hill country and less
     * level than a plain. It is what a basin is wherever its floor is not level, so it lies between the plains
     * and the hills, and it takes the uplands that hill country leaves.
     */
    public double downland(final double x, final double z) {
        final double low = lowland(x, z);
        final double open = Math.max(1.0 - hillRegion(x, z), basinEdge(low));

        return open * (1.0 - Noise.smoothstep(0.12, 0.4, orogeny(x, z))) * (1.0 - tableland(x, z));
    }

    /** Where the uplands outside the mountain belts are hill country, in [0, 1]; elsewhere they are rolling. */
    private double hillRegion(final double x, final double z) {
        final double length = rangeLength * 0.9;
        return Noise.smoothstep(-0.42, -0.26, Noise.fbm(seed + 47, x / length, z / length, 2, 0.5));
    }

    /** Weight in [0, 1] of the margin of a basin, given its {@link #lowland} weight there. */
    private static double basinEdge(final double lowland) {
        return Noise.smoothstep(0.1, 0.45, lowland);
    }

    /** Weight in [0, 1] of broad basins that erode down to plains and steppe. */
    public double lowland(final double x, final double z) {
        return 1.0 - Noise.smoothstep(-0.3, 0.3, Noise.fbm(seed + 34, x / (rangeLength * 1.7), z / (rangeLength * 1.7), 2, 0.5));
    }

    /**
     * Weight in [0, 1] of tableland: crust lifted as one flat block, which rivers then cut into plateaus, mesas
     * and canyons. Never overlaps an active mountain belt.
     */
    public double tableland(final double x, final double z) {
        final double length = rangeLength * 0.8;
        final double region = Noise.fbm(seed + 36, x / length, z / length, 2, 0.5);

        return Noise.smoothstep(0.2, 0.32, region) * (1.0 - Noise.smoothstep(0.12, 0.4, orogeny(x, z)));
    }

    /**
     * Height of a tableland's surface as a share of the tallest tablelands. Neighbouring blocks sit at different
     * levels, so escarpments also run through the interior.
     */
    public double tableHeight(final double x, final double z) {
        final double length = rangeLength * 0.6;
        final double level = Noise.fbm(seed + 38, x / length, z / length, 2, 0.5) * 0.5 + 0.5;

        return 0.4 + 0.3 * Math.min(2.0, Math.floor(Noise.clamp(level * 1.6 - 0.3, 0.0, 0.999) * 3.0));
    }

    /**
     * Weight in [0, 1] of ridge-and-valley country, where hard and soft beds alternate in long parallel stripes.
     * {@link #ridge} gives the stripe a point lies on.
     */
    public double ridged(final double x, final double z) {
        final double length = rangeLength * 1.1;
        return Noise.smoothstep(0.12, 0.32, Noise.fbm(seed + 39, x / length, z / length, 2, 0.5));
    }

    /** Hardness offset in [-1, 1] across the stripes of ridge-and-valley country. */
    public double ridge(final double x, final double z, final double wavelength) {
        final double angle = Noise.simplex(seed + 40, x / (rangeLength * 2.4), z / (rangeLength * 2.4)) * Math.PI;
        final double bend = 0.9 * Noise.simplex(seed + 43, x / (wavelength * 9.0), z / (wavelength * 9.0));
        final double across = (x * Math.cos(angle) + z * Math.sin(angle)) / wavelength;

        return Math.sin((across + bend) * 2.0 * Math.PI);
    }

    /** Volcanic province intensity in [0, 1]; mostly zero. */
    public double volcanic(final double x, final double z) {
        final double length = rangeLength * 0.55;

        // The peaks of smooth noise are ovals. Bending the field and roughening it gives each province the
        // lobes and tongues of ground that lava has run across.
        final double bend = length * 0.3;
        final double bx = x + bend * Noise.fbm(seed + 44, x / (length * 0.4), z / (length * 0.4), 3, 0.5);
        final double bz = z + bend * Noise.fbm(seed + 45, x / (length * 0.4), z / (length * 0.4), 3, 0.5);
        final double blob = Noise.fbm(seed + 41, bx / length, bz / length, 2, 0.5);
        final double rough = 0.09 * Noise.fbm(seed + 46, x / (length * 0.12), z / (length * 0.12), 3, 0.5);

        return Noise.smoothstep(0.42, 0.62, blob + rough);
    }
}
