package com.terraforged.strathfall.preview;

import com.terraforged.strathfall.world.Climate;
import com.terraforged.strathfall.world.Geology;
import com.terraforged.strathfall.world.MacroBuilder;
import com.terraforged.strathfall.world.MacroMap;
import com.terraforged.strathfall.world.Noise;
import com.terraforged.strathfall.world.RiverNetwork;
import com.terraforged.strathfall.world.Settings;
import com.terraforged.strathfall.world.Tectonics;

import java.util.stream.IntStream;

/**
 * A whole simulated world worked out coarsely and quickly, for drawing as a map while its settings are chosen. It
 * is the same simulation as a world is generated from, on a map of {@link #CELL} blocks to a cell in place of
 * sixteen: the continents, ranges and climate come out as they will be, the courses of the rivers nearly so. No
 * chunk is planned, so the country drawn is told from the climate and the ground the way a plan would tell it, but
 * without the block-by-block detail.
 *
 * <p>Nothing here needs the game. A preview does not change once built and may be drawn from any thread.
 */
public final class WorldPreview {
    /** Blocks to a cell of a preview's map: the coarsest the simulation takes. */
    public static final int CELL = 64;

    public enum Layer {
        /** The country as it will look from above: grass, woods, sand, rock, snow and water. */
        WORLD,
        /** Height alone, in the tints of a relief map and strongly shaded. */
        ELEVATION,
        /** The kinds of country by climate, in flat colours. */
        CLIMATE,
        TEMPERATURE,
        MOISTURE
    }

    // The kinds of country a column can be, in the order of the two palettes below.
    private static final int SHORE = 0, SNOW = 1, ROCK = 2, DESERT = 3, STEPPE = 4, SAVANNA = 5, SCRUB = 6, JUNGLE = 7,
            TAIGA = 8, TUNDRA = 9, FOREST = 10, PLAINS = 11, VOLCANIC = 12, ICE = 13;
    /** Close to the colour of the top block and the grass or leaves over it in each. */
    private static final int[] NATURAL = {0xdbcf9d, 0xf1f5f7, 0x8f8e88, 0xddd3a2, 0xb5b06b, 0xa9a550, 0xb8a36c,
            0x2d8a22, 0x3f6b4e, 0x97a488, 0x3f7c35, 0x86b558, 0x4b4543, 0xdde9f3};
    /** Told apart at a glance rather than true to the ground. */
    private static final int[] ZONES = {0xe8dc9c, 0xf4f4fb, 0x9b8f8f, 0xf0c060, 0xd9c98a, 0xc9b040, 0xd49a5a,
            0x1f9a4a, 0x3f7f8f, 0xa9c4d4, 0x4fae4a, 0xa4d468, 0xb04a3a, 0xc8e6ff};

    private static final int[] LAND_RAMP = {0x6f9a5a, 0x8fae62, 0xb9bd76, 0xb09a68, 0x94785a, 0x8a7f78, 0xb9b6b2, 0xf4f4f4};
    private static final int[] SEA_RAMP = {0x8fc7d6, 0x4f9cc0, 0x2f6fa5, 0x1d4a80, 0x13325c};
    private static final int[] RAIN_RAMP = {0xd8b46a, 0xe6dc9a, 0xa8d08a, 0x4fa77a, 0x2a7a8c, 0x23407c};
    private static final int[] HEAT_RAMP = {0xf2f2ff, 0x9cc2ea, 0x6fb0a0, 0xa9c66a, 0xe8c85a, 0xdb7a3c, 0xa8322a};
    private static final int DARK_SEA = 0x1d2f4a;
    private static final int BEYOND = 0x102a4e;
    private static final int RIVER = 0x2f6fb5;
    private static final int LAKE = 0x3f86c4;

    public final int seed;
    /** The settings of the world itself, at its full detail. */
    public final Settings settings;
    public final MacroMap map;
    public final RiverNetwork rivers;
    /** How long the preview took to work out. */
    public final long millis;

    private WorldPreview(final int seed, final Settings settings, final MacroMap map, final RiverNetwork rivers,
                         final long millis) {
        this.seed = seed;
        this.settings = settings;
        this.map = map;
        this.rivers = rivers;
        this.millis = millis;
    }

    /** The settings a world of the given settings is previewed with: the same but for the detail of the map. */
    public static Settings coarse(final Settings settings) {
        return coarse(settings, CELL);
    }

    private static Settings coarse(final Settings settings, final int cell) {
        final Settings coarse = settings.copy();
        coarse.mapResolution = Math.max(Settings.MIN_RESOLUTION, (coarse.worldSize / cell + 3) & ~3);

        return coarse;
    }

    /**
     * Works out the preview of a world. This takes a fraction of a second on several cores; it is not for the
     * thread that draws.
     */
    public static WorldPreview build(final int seed, final Settings settings) {
        return build(seed, settings, CELL);
    }

    /** As above, on a map of the given blocks to a cell: sixteen is the map a world is generated from. */
    public static WorldPreview build(final int seed, final Settings settings, final int cell) {
        final long start = System.nanoTime();
        final Settings coarse = coarse(settings, cell).validate();
        final Tectonics tectonics = new Tectonics(seed, coarse);
        final Geology geology = new Geology(seed, coarse, tectonics);
        final MacroMap map = MacroBuilder.build(seed, coarse, tectonics, geology, MacroBuilder.Progress.NONE);
        final RiverNetwork rivers = new RiverNetwork(map);

        return new WorldPreview(seed, settings, map, rivers, (System.nanoTime() - start) / 1_000_000);
    }

    /**
     * Draws a layer of the map into {@code out} as opaque 0xAARRGGBB pixels, row by row from the north.
     *
     * @param west           the block along the west edge of the picture
     * @param north          the block along its north edge
     * @param blocksPerPixel the blocks along each side of a pixel
     */
    public void render(final Layer layer, final double west, final double north, final double blocksPerPixel,
                       final int width, final int height, final int[] out) {
        IntStream.range(0, height).parallel().forEach(py -> {
            final double z = north + (py + 0.5) * blocksPerPixel;
            for (int px = 0; px < width; px++) {
                final double x = west + (px + 0.5) * blocksPerPixel;
                out[py * width + px] = 0xff000000 | paint(layer, x, z, blocksPerPixel);
            }
        });
    }

    /** Height in blocks above the sea at a block, below zero under it. */
    public double height(final double x, final double z) {
        return map.bilinear(map.height, grid(x), grid(z));
    }

    /** Mean temperature at a block in deg C, at the height of its ground or of the sea over it. */
    public double temperature(final double x, final double z) {
        return Climate.temperature(map.settings, seed, x, z, Math.max(0.0, height(x, z)));
    }

    public double moisture(final double x, final double z) {
        return map.bilinear(map.moisture, grid(x), grid(z));
    }

    /** A block's place on the map in cells. A block beyond the world's edge takes the edge's. */
    private double grid(final double block) {
        return Noise.clamp(map.gridCoord(block), 0.0, map.size - 1.0);
    }

    private int paint(final Layer layer, final double x, final double z, final double step) {
        final Settings s = map.settings;
        // Beyond the world's edge the open ocean carries on for ever.
        if (Math.abs(x) > s.halfSize() || Math.abs(z) > s.halfSize()) return BEYOND;

        final double gx = grid(x);
        final double gz = grid(z);
        // Closer in than a cell to a pixel, the ground is rounded between the cells rather than creased at them.
        final boolean close = step < map.cell;
        final double h = close ? smooth(gx, gz) : map.bilinear(map.height, gx, gz);
        final boolean land = h > 0.0;
        double relief = land ? 1.0 : 0.25;
        int color;

        switch (layer) {
            case ELEVATION -> {
                color = land ? ramp(LAND_RAMP, Math.pow(h / s.relief(), 0.62)) : ramp(SEA_RAMP, -h / s.oceanDepth);
                relief = land ? 1.25 : 0.4;
            }
            case TEMPERATURE -> {
                final double t = Climate.temperature(s, seed, x, z, Math.max(0.0, h));
                color = ramp(HEAT_RAMP, (t + 15.0) / 47.0);
                if (!land) color = mix(color, DARK_SEA, 0.6);
                relief *= 0.6;
            }
            case MOISTURE -> {
                color = land ? ramp(RAIN_RAMP, map.bilinear(map.moisture, gx, gz) / 1.2) : DARK_SEA;
                relief *= 0.6;
            }
            case CLIMATE -> {
                color = land ? ZONES[country(x, z, gx, gz, h)] : DARK_SEA;
                relief *= 0.35;
            }
            default -> {
                if (land) {
                    color = NATURAL[country(x, z, gx, gz, h)];
                } else {
                    color = ramp(SEA_RAMP, -h / s.oceanDepth);
                    // Pack ice over the coldest seas.
                    final double t = Climate.temperature(s, seed, x, z, 0.0);
                    color = mix(color, 0xdfeaf2, 0.8 * Noise.smoothstep(-3.0, -7.0, t));
                }
            }
        }

        final double reach = close ? 0.5 : step / map.cell;
        final double east = close ? smooth(gx + reach, gz) - smooth(gx - reach, gz)
                : map.bilinear(map.height, gx + reach, gz) - map.bilinear(map.height, gx - reach, gz);
        final double south = close ? smooth(gx, gz + reach) - smooth(gx, gz - reach)
                : map.bilinear(map.height, gx, gz + reach) - map.bilinear(map.height, gx, gz - reach);
        final double run = 2.0 * reach * map.cell;
        color = shade(color, light(east / run, south / run, relief));

        if (land && (layer == Layer.WORLD || layer == Layer.ELEVATION || layer == Layer.CLIMATE)) {
            final double q = map.bilinear(map.discharge, gx, gz) * s.riverDensity;
            if (q > 40000.0) {
                color = mix(color, RIVER, Noise.clamp((Math.log10(q) - 4.6) / 2.2, 0.25, 1.0));
            }

            final int cell = map.index((int) Math.round(gx), (int) Math.round(gz));
            final int lake = rivers.lakeAt(cell);
            if (lake != 0) {
                final float[] fields = new float[4];
                rivers.lake(lake - 1, fields);
                if (h < fields[2] + fields[3]) color = LAKE;
            }
        }

        return color;
    }

    /**
     * The kind of country at a place on land, by the rules a chunk's plan sorts its columns with, from the
     * climate and the lie of the land alone.
     */
    private int country(final double x, final double z, final double gx, final double gz, final double h) {
        final Settings s = map.settings;
        final double temperature = Climate.temperature(s, seed, x, z, h);
        final double moisture = map.bilinear(map.moisture, gx, gz);
        final double steep = map.bilinear(map.broadSlope, gx, gz);

        if (map.bilinear(map.volcanic, gx, gz) > 0.5) return VOLCANIC;
        if (temperature < -2.0) return map.bilinear(map.glacial, gx, gz) > 0.5 ? ICE : SNOW;
        if (h < 5.0 && map.bilinear(map.coast, gx, gz) < 40.0) return SHORE;
        if (steep > 0.45 || h > s.relief() * 0.45) return temperature < 2.0 ? SNOW : ROCK;
        if (moisture < 0.2 && temperature > 10.0) return DESERT;

        final double hardy = temperature - 9.0 * h / s.relief();
        final double woodland = Noise.fbm(seed + 203, x / 720.0, z / 720.0, 3, 0.5) * 0.85
                + (moisture - 0.55) + (s.forestCover - 1.0) * 0.35;
        final double wooded = Noise.smoothstep(0.24, 0.62, moisture) * Noise.smoothstep(-9.5, -4.0, hardy)
                * Noise.smoothstep(0.0, 0.28, woodland);

        if (temperature >= 7.0 && moisture <= 0.54 && wooded <= 0.35) {
            final double warmth = temperature + 3.0 * Noise.fbm(seed + 251, x / 900.0, z / 900.0, 2, 0.5);
            if (warmth >= 14.0 && moisture < 0.3) return SCRUB;
            if (warmth >= 18.0) {
                if (moisture < 0.5) return SAVANNA;
            } else if (warmth >= 7.0 && moisture < 0.4) {
                return STEPPE;
            }
        }

        if (temperature > 21.0 && moisture > 0.8) return JUNGLE;
        if (temperature < 4.0) return wooded > 0.3 ? TAIGA : TUNDRA;

        return wooded > 0.4 ? FOREST : PLAINS;
    }

    /** The height at a place on the map in cells, curved through the cells round it. */
    private double smooth(final double gx, final double gz) {
        final double x = Noise.clamp(gx, 1.0, map.size - 3.0);
        final double z = Noise.clamp(gz, 1.0, map.size - 3.0);
        final double flat = map.bilinear(map.height, x, z);
        final double curved = map.bicubic(map.height, x, z);

        // A curve can swing across the shore where a straight line would not; the shore stays where it is.
        return (flat > 0.0) == (curved > 0.0) ? curved : flat;
    }

    private static double light(final double gx, final double gz, final double strength) {
        final double nx = -gx * 1.6;
        final double nz = -gz * 1.6;
        final double length = Math.sqrt(nx * nx + nz * nz + 1.0);
        final double dot = (nx * -0.55 + nz * -0.55 + 0.63) / length;

        return Math.max(0.45, 1.0 + strength * (Noise.clamp(dot, 0.0, 1.0) / 0.63 - 1.0) * 0.85);
    }

    private static int ramp(final int[] colors, final double value) {
        final double scaled = Noise.clamp(value, 0.0, 1.0) * (colors.length - 1);
        final int index = Math.min(colors.length - 2, (int) scaled);

        return mix(colors[index], colors[index + 1], scaled - index);
    }

    private static int mix(final int a, final int b, final double t) {
        final int r = (int) Noise.lerp((a >> 16) & 255, (b >> 16) & 255, t);
        final int g = (int) Noise.lerp((a >> 8) & 255, (b >> 8) & 255, t);
        final int bl = (int) Noise.lerp(a & 255, b & 255, t);

        return (r << 16) | (g << 8) | bl;
    }

    private static int shade(final int color, final double brightness) {
        final int r = (int) Noise.clamp(((color >> 16) & 255) * brightness, 0.0, 255.0);
        final int g = (int) Noise.clamp(((color >> 8) & 255) * brightness, 0.0, 255.0);
        final int b = (int) Noise.clamp((color & 255) * brightness, 0.0, 255.0);

        return (r << 16) | (g << 8) | b;
    }
}
