package com.terraforged.strathfall.world;

/** Temperature model: a north-south gradient cooled by altitude. Precipitation lives on the {@link MacroMap}. */
public final class Climate {
    /** Total cooling between sea level and the highest configured peaks, in deg C. */
    private static final double SUMMIT_COOLING = 30.0;
    /** Regions run this much warmer or colder than their latitude and height alone would make them, at most. */
    public static final double REGIONAL = 2.5;
    /** How far from the middle of a finite world, as a share of half its size, its land reaches north and south. */
    private static final double LAND_REACH = 0.72;

    private Climate() {}

    public static double seaLevelTemperature(final Settings settings, final double z) {
        if (settings.climateSpan > 0.0) {
            final double u = z / settings.climateSpan + 0.5;
            final double wrapped = u - 2.0 * Math.floor(u * 0.5);

            return Noise.lerp(settings.temperatureNorth, settings.temperatureSouth, wrapped <= 1.0 ? wrapped : 2.0 - wrapped);
        }

        // A finite world's land fades out well short of its edge, so the climate runs from one end of the land to
        // the other, not from edge to edge: the coldest and warmest settings then fall on land, not open sea.
        final double reach = settings.halfSize() * LAND_REACH;
        final double t = Noise.clamp((z + reach) / (2.0 * reach), 0.0, 1.0);
        return Noise.lerp(settings.temperatureNorth, settings.temperatureSouth, t);
    }

    /** The temperature latitude and height alone give a place; the real one lies within {@link #REGIONAL} of it. */
    public static double zonalTemperature(final Settings settings, final double z, final double heightAboveSea) {
        final double cooling = Math.max(0.0, heightAboveSea) * SUMMIT_COOLING / settings.relief();

        return seaLevelTemperature(settings, z) - cooling;
    }

    /** How much warmer or colder than its latitude and height a place runs, in deg C. */
    public static double regional(final int seed, final double x, final double z) {
        return REGIONAL * Noise.fbm(seed + 91, x / 1900.0, z / 1900.0, 3, 0.5);
    }

    /** Whole countries run warmer or colder over this many blocks, where the settings let the climate wander. */
    private static final double WANDER_LENGTH = 9000.0;

    /**
     * The same, with the wander of the settings: a far broader swing that bends the bands of climate out of their
     * straight lines from west to east.
     */
    public static double regional(final Settings settings, final int seed, final double x, final double z) {
        return regional(seed, x, z) + wander(settings, seed, x, z);
    }

    /** The broad swing alone: nothing where the settings keep the climate to its latitudes. */
    public static double wander(final Settings settings, final int seed, final double x, final double z) {
        if (settings.climateWander <= 0.0) return 0.0;

        return settings.climateWander * Noise.fbm(seed + 93, x / WANDER_LENGTH, z / WANDER_LENGTH, 2, 0.45);
    }

    /** The most a place may run warmer or colder than its latitude and height alone make it. */
    public static double reach(final Settings settings) {
        return (REGIONAL + settings.climateWander) * Noise.REACH;
    }

    /** Mean temperature in deg C at a position and height above sea level. */
    public static double temperature(final Settings settings, final int seed, final double x, final double z,
                                     final double heightAboveSea) {
        return temperature(settings, z, regional(settings, seed, x, z), heightAboveSea);
    }

    /** As above, for a caller that already has the place's {@link #regional} term. */
    public static double temperature(final Settings settings, final double z, final double regional,
                                     final double heightAboveSea) {
        final double cooling = Math.max(0.0, heightAboveSea) * SUMMIT_COOLING / settings.relief();

        return seaLevelTemperature(settings, z) + regional - cooling;
    }
}
