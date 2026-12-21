package com.terraforged.mod.worldgen.noise.strathfall;

import com.mojang.serialization.Codec;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import com.terraforged.strathfall.world.Settings;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a player may change about a simulated world. It is kept with the generator, under "strathfall" in the world
 * preset of a data pack, as a map from each option's key to its value; a key left out takes what the built-in
 * preset of that kind of world, finite or endless, has (see {@link StrathfallPresets}), so the presets written
 * before there were any options still read as they did.
 *
 * <p>The values are held in the order of {@link #OPTIONS}. An instance is never changed once a generator holds it:
 * the settings screen works on a copy.
 */
public final class StrathfallOptions {
    /**
     * One thing that can be set.
     *
     * @param key   its name in a preset's json and, after "terraforged.option.", in the language file
     * @param group the heading it is listed under on the settings screen
     * @param step  the least change the slider makes
     * @param whole whether it is shown and stored as a whole number
     */
    public record Option(String key, String group, double min, double max, double step, boolean whole) {
        public double clamp(double value) {
            double stepped = Math.round((value - min) / step) * step + min;
            // Rounded so that a sum of steps reads 0.42 and not 0.42000000000000004.
            return Math.max(min, Math.min(max, whole ? Math.rint(stepped) : Math.rint(stepped * 1e6) / 1e6));
        }
    }

    /** Blocks to a cell of the simulated map. */
    public static final int CELL = 16;

    /**
     * One for an endless world, the simulation tiled for ever, and nothing for the one finite world. World size is
     * then the size of a tile, and the distance over which the climate runs from north to south and back.
     */
    public static final Option ENDLESS = new Option("endless", "continents", 0, 1, 1, false);
    public static final Option WORLD_SIZE = new Option("world_size", "continents", 8192, 32768, 1024, true);
    public static final Option LAND_FRACTION = new Option("land_fraction", "continents", 0.10, 0.80, 0.01, false);
    public static final Option CONTINENT_SCALE = new Option("continent_scale", "continents", 0.5, 2.0, 0.05, false);
    public static final Option MOUNTAIN_SCALE = new Option("mountain_scale", "continents", 0.5, 2.0, 0.05, false);
    public static final Option DETAIL_SCALE = new Option("detail_scale", "continents", 0.5, 2.0, 0.05, false);
    /**
     * Blocks across below which a sea shut in by land is made land, so the rivers that ran into it go on to the
     * open sea or end in a lake. Nothing keeps every such sea.
     */
    public static final Option INLAND_SEA_FILL = new Option("inland_sea_fill", "continents", 0, 32768, 512, true);
    /** What a built-in preset that does not give {@link #INLAND_SEA_FILL} takes. */
    private static final double INLAND_SEA_FILL_USUAL = 4096;

    /** Blocks from the sea to the highest peaks. Held below the top of the world when it is applied. */
    public static final Option MOUNTAIN_HEIGHT = new Option("mountain_height", "heights", 96, 512, 1, true);
    public static final Option MOUNTAIN_STEEPNESS = new Option("mountain_steepness", "heights", 0.3, 1.5, 0.05, false);
    public static final Option BASE_HEIGHT = new Option("base_height", "heights", 8, 64, 1, true);
    public static final Option PLATEAU_HEIGHT = new Option("plateau_height", "heights", 0, 160, 4, true);
    public static final Option HILL_HEIGHT = new Option("hill_height", "heights", 0, 120, 1, true);
    /** Blocks that the low hills scattered over level country rise. Nothing leaves the plains flat. */
    public static final Option PLAIN_HILLS = new Option("plain_hills", "heights", 0, 40, 1, true);
    /** About this share of the level country carries low hills; the rest stays flat. */
    public static final Option PLAIN_HILL_SHARE = new Option("plain_hill_share", "heights", 0.0, 1.0, 0.05, false);
    /** About this share of hill country carries hills; the rest of it lies open. */
    public static final Option HILL_SHARE = new Option("hill_share", "heights", 0.0, 1.0, 0.05, false);
    /** How far desert country is laid flat: nothing leaves its hills as anywhere else, one takes them all away. */
    public static final Option DESERT_FLATS = new Option("desert_flats", "heights", 0.0, 1.0, 0.05, false);
    /** How deep the gullies are cut into steep ground, as a share of the usual depth. Nothing leaves slopes smooth. */
    public static final Option EROSION = new Option("erosion", "heights", 0.0, 3.0, 0.05, false);
    public static final Option VOLCANO_HEIGHT = new Option("volcano_height", "heights", 0, 240, 4, true);
    public static final Option OCEAN_DEPTH = new Option("ocean_depth", "heights", 16, 112, 4, true);
    /** About this share of the coast has a beach of sand built out into the sea at the foot of the land. */
    public static final Option BEACH_FREQUENCY = new Option("beach_frequency", "heights", 0.0, 1.0, 0.05, false);
    /** How wide those beaches are, as a share of the usual. */
    public static final Option BEACH_WIDTH = new Option("beach_width", "heights", 0.25, 2.5, 0.05, false);

    public static final Option RIVER_DENSITY = new Option("river_density", "rivers", 0.25, 3.0, 0.05, false);
    public static final Option RIVER_WIDTH = new Option("river_width", "rivers", 0.5, 4.0, 0.1, false);
    public static final Option TIDAL_REACH = new Option("tidal_reach", "rivers", 0, 16, 1, true);

    public static final Option TEMPERATURE_NORTH = new Option("temperature_north", "climate", -30, 40, 1, true);
    public static final Option TEMPERATURE_SOUTH = new Option("temperature_south", "climate", -30, 40, 1, true);
    /**
     * Degrees that whole countries of an endless world run warmer or colder than their latitude, which bends its
     * bands of climate. A finite world keeps its plain run from north to south.
     */
    public static final Option CLIMATE_WANDER = new Option("climate_wander", "climate", 0, 14, 0.5, false);
    public static final Option RAINFALL = new Option("rainfall", "climate", 0.25, 3.0, 0.05, false);
    public static final Option FOREST_COVER = new Option("forest_cover", "climate", 0.0, 2.0, 0.05, false);

    /** How many caves there are, as a share of the usual. Nothing leaves the ground solid. */
    public static final Option CAVE_DENSITY = new Option("cave_density", "caves", 0.0, 1.6, 0.05, false);
    /** Blocks across the squares of ground that each hold at most one way down into the caves. */
    public static final Option CAVE_ENTRANCES = new Option("cave_entrances", "caves", 64, 400, 4, true);

    /**
     * How the common country is split between TerraForged's own choice of biomes and the biomes of mods: nothing
     * keeps mods' biomes out, a half gives each of them the weight of one of ours, one prefers them wherever they fit.
     */
    public static final Option MODDED_BIOMES = new Option("modded_biomes", "biomes", 0.0, 1.0, 0.05, false);
    /** The share of biome cells given to rare biomes, which all the rare biomes that fit a place share out. */
    public static final Option RARE_BIOMES = new Option("rare_biomes", "biomes", 0.0, 0.15, 0.01, false);

    public static final List<Option> OPTIONS = List.of(
            ENDLESS, WORLD_SIZE, LAND_FRACTION, CONTINENT_SCALE, MOUNTAIN_SCALE, DETAIL_SCALE, INLAND_SEA_FILL,
            MOUNTAIN_HEIGHT, MOUNTAIN_STEEPNESS, BASE_HEIGHT, PLATEAU_HEIGHT, HILL_HEIGHT, HILL_SHARE, PLAIN_HILLS, PLAIN_HILL_SHARE, DESERT_FLATS, EROSION, VOLCANO_HEIGHT, OCEAN_DEPTH,
            BEACH_FREQUENCY, BEACH_WIDTH,
            RIVER_DENSITY, RIVER_WIDTH, TIDAL_REACH,
            TEMPERATURE_NORTH, TEMPERATURE_SOUTH, CLIMATE_WANDER, RAINFALL, FOREST_COVER,
            CAVE_DENSITY, CAVE_ENTRANCES,
            MODDED_BIOMES, RARE_BIOMES);

    public static final Codec<StrathfallOptions> CODEC = Codec.unboundedMap(Codec.STRING, Codec.DOUBLE)
            .xmap(StrathfallOptions::fromMap, StrathfallOptions::asMap);

    /**
     * What a finite world and an endless one take where an option is not given: the built-in presets the index
     * names for each kind of world, which must give every option. An endless world's land is not ringed by sea,
     * and its continents are many and smaller.
     */
    private static final double[] FINITE_USUAL = usual(false);
    private static final double[] ENDLESS_USUAL = usual(true);

    private static double[] usual(boolean endless) {
        String id = endless ? StrathfallPresets.index().endless() : StrathfallPresets.index().finite();
        Map<String, Double> given = StrathfallPresets.builtInValues(id);
        double[] values = new double[OPTIONS.size()];
        for (int i = 0; i < values.length; i++) {
            Double value = given.get(OPTIONS.get(i).key);
            if (value == null && OPTIONS.get(i) == INLAND_SEA_FILL) value = INLAND_SEA_FILL_USUAL;
            if (value == null) {
                throw new IllegalStateException("The built-in preset '" + id + "' does not give " + OPTIONS.get(i).key);
            }
            values[i] = OPTIONS.get(i).clamp(value);
        }
        if (values[OPTIONS.indexOf(ENDLESS)] > 0.5 != endless) {
            throw new IllegalStateException("The built-in preset '" + id + "' is not " + (endless ? "endless" : "finite"));
        }
        return values;
    }

    /** What an option is where it is not given, in an endless world or in a finite one. */
    public static double usual(Option option, boolean endless) {
        return (endless ? ENDLESS_USUAL : FINITE_USUAL)[OPTIONS.indexOf(option)];
    }

    /** Every option as it usually is in an endless world, or in a finite one. */
    public static StrathfallOptions defaults(boolean endless) {
        var options = new StrathfallOptions();
        System.arraycopy(endless ? ENDLESS_USUAL : FINITE_USUAL, 0, options.values, 0, options.values.length);
        return options;
    }

    public static final StrathfallOptions DEFAULT = new StrathfallOptions();

    private final double[] values = new double[OPTIONS.size()];

    /** Every option as a finite world usually has it. */
    public StrathfallOptions() {
        System.arraycopy(FINITE_USUAL, 0, values, 0, values.length);
    }

    /**
     * The options a map of keys to values gives. One left out takes what its kind of world usually has, so a
     * preset that asks for an endless world and says no more has the rest as an endless world has it; a key that
     * is not an option is passed over.
     */
    public static StrathfallOptions fromMap(Map<String, Double> map) {
        Double endless = map.get(ENDLESS.key);
        var options = defaults(endless != null && endless > 0.5);
        for (int i = 0; i < options.values.length; i++) {
            Double value = map.get(OPTIONS.get(i).key);
            if (value != null) options.values[i] = OPTIONS.get(i).clamp(value);
        }
        return options;
    }

    public double get(Option option) {
        return values[OPTIONS.indexOf(option)];
    }

    public StrathfallOptions set(Option option, double value) {
        values[OPTIONS.indexOf(option)] = option.clamp(value);
        return this;
    }

    public boolean endless() {
        return get(ENDLESS) > 0.5;
    }

    public StrathfallOptions copy() {
        var copy = new StrathfallOptions();
        System.arraycopy(values, 0, copy.values, 0, values.length);
        return copy;
    }

    /** Every option by its key, in the order they are listed. */
    public Map<String, Double> asMap() {
        var map = new LinkedHashMap<String, Double>();
        for (int i = 0; i < values.length; i++) {
            map.put(OPTIONS.get(i).key, values[i]);
        }
        return map;
    }

    /** The simulation's settings for a world of the given levels with these options. */
    public Settings settings(TerrainLevels levels) {
        var settings = new Settings();
        settings.worldSize = (int) get(WORLD_SIZE);
        // A cell of the simulated map is always 16 blocks, so a world of any size is worked in the same detail.
        settings.mapResolution = settings.worldSize / CELL;
        settings.landFraction = get(LAND_FRACTION);
        settings.continentScale = get(CONTINENT_SCALE);
        settings.mountainScale = get(MOUNTAIN_SCALE);
        settings.steepness = get(MOUNTAIN_STEEPNESS);
        settings.detailScale = get(DETAIL_SCALE);
        settings.inlandSeaFill = get(INLAND_SEA_FILL);

        settings.seaLevel = levels.seaLevel;
        settings.bottom = levels.minY;
        settings.baseHeight = (int) get(BASE_HEIGHT);
        settings.oceanDepth = Math.max(8, Math.min((int) get(OCEAN_DEPTH), levels.seaLevel - levels.minY - 8));
        settings.maxHeight = Math.max(levels.seaLevel + settings.baseHeight + 32,
                Math.min(levels.maxY - 24, levels.seaLevel + (int) get(MOUNTAIN_HEIGHT)));
        settings.plateauHeight = (int) get(PLATEAU_HEIGHT);
        settings.hillHeight = (int) get(HILL_HEIGHT);
        settings.plainHills = (int) get(PLAIN_HILLS);
        settings.plainHillShare = get(PLAIN_HILL_SHARE);
        settings.hillShare = get(HILL_SHARE);
        settings.desertFlats = get(DESERT_FLATS);
        settings.volcanoHeight = (int) get(VOLCANO_HEIGHT);

        settings.riverDensity = get(RIVER_DENSITY);
        settings.riverWidth = get(RIVER_WIDTH);
        settings.tidalReach = get(TIDAL_REACH);
        settings.beachFrequency = get(BEACH_FREQUENCY);
        settings.beachWidth = get(BEACH_WIDTH);

        settings.temperatureNorth = get(TEMPERATURE_NORTH);
        settings.temperatureSouth = get(TEMPERATURE_SOUTH);
        settings.climateWander = endless() ? get(CLIMATE_WANDER) : 0.0;
        settings.rainfall = get(RAINFALL);
        settings.forestCover = get(FOREST_COVER);

        // The game's own structures, caves and plants stand in for the simulation's.
        settings.minorStructureSpacing = 0;
        settings.structureSpacing = 0;
        settings.settlementSpacing = 0;
        settings.dungeonSpacing = 0;
        settings.caveDensity = get(CAVE_DENSITY);
        settings.caveEntranceSpacing = get(CAVE_DENSITY) > 0 ? (int) get(CAVE_ENTRANCES) : 0;
        // The game's own lava line, ten blocks over the bottom of the world.
        settings.caveFlood = levels.minY + 10;
        return settings;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof StrathfallOptions options && Arrays.equals(values, options.values);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(values);
    }
}
