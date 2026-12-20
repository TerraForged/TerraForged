package com.terraforged.strathfall.tiles;

import com.terraforged.strathfall.world.Settings;

import java.util.Arrays;
import java.util.stream.IntStream;

/**
 * A coarse look at an endless world, for maps that show many tiles at once: each tile simulated only as far as
 * cells of 64 or 128 blocks, with no seams made between tiles. The land is the same land the game makes, since
 * both read the same fields; heights and rain are measured on the coarse levels alone, so they are close to the
 * game's but not the same figures.
 *
 * <p>Tiles may be asked for from several threads at once, and come out the same as one at a time. Making a
 * preview measures two tiles first, side by side, which takes about as long as making one.
 */
public final class Preview {
    /** One tile of the preview. Arrays hold {@link #cells} by {@link #cells} nodes, row by row from the north-west. */
    public static final class Tile {
        public final int tx;
        public final int tz;
        public final int cells;
        /** Blocks across a cell. The tile's north-west corner is at block (tx, tz) times cells times this. */
        public final double cell;
        public final boolean[] ocean;
        /** Blocks above the sea; zero on the sea. */
        public final float[] height;
        /** Blocks to the nearest coast, on land and sea alike. */
        public final float[] coast;
        /** Rain, about 0 to 1.2. There is no separate moisture yet: draw this for both. */
        public final float[] rain;
        /** Rain-weighted area upstream in blocks squared: large along rivers. */
        public final float[] discharge;

        Tile(final int tx, final int tz, final int cells, final double cell) {
            this.tx = tx;
            this.tz = tz;
            this.cells = cells;
            this.cell = cell;
            this.ocean = new boolean[cells * cells];
            this.height = new float[cells * cells];
            this.coast = new float[cells * cells];
            this.rain = new float[cells * cells];
            this.discharge = new float[cells * cells];
        }
    }

    private final Tiles tiles;
    private final int level;

    /** {@code level} is 2 for cells of a 64th of a tile's resolution times four (64 blocks by default), 3 for twice that. */
    public Preview(final int seed, final Settings settings, final int level) {
        this.tiles = new Tiles(seed, settings.copy());
        this.level = Math.max(2, Math.min(Tiles.TOP, level));

        final Tiles.Calibration cal = new Tiles.Calibration();
        final Tiles.Raw[] raws = IntStream.rangeClosed(0, 1).parallel()
                .mapToObj(t -> tiles.nested(t, t, Double.NaN, this.level)).toArray(Tiles.Raw[]::new);
        float[] heights = new float[0];
        int count = 0;
        for (final Tiles.Raw raw : raws) {
            final Grid grid = raw.levels[this.level];
            heights = Arrays.copyOf(heights, count + grid.h.length);
            for (int index = 0; index < grid.h.length; index++) {
                if (!grid.ocean[index]) {
                    heights[count++] = grid.h[index];
                }
            }
        }
        Arrays.sort(heights, 0, count);
        cal.summit = count == 0 ? 1.0 : heights[count - 1];
        cal.highest = count == 0 ? 1.0 : heights[(int) ((count - 1) * (1.0 - 0.0015))];

        float[] rain = new float[0];
        int fallen = 0;
        for (final Tiles.Raw raw : raws) {
            final Grid grid = raw.levels[this.level];
            final float[] wet = tiles.erosion.precipitation(grid, blocks(grid, cal));
            rain = Arrays.copyOf(rain, fallen + wet.length);
            for (int index = 0; index < wet.length; index++) {
                if (!grid.ocean[index]) {
                    rain[fallen++] = wet[index];
                }
            }
        }
        cal.rain = Arrays.copyOf(rain, Math.max(1, fallen));
        Arrays.sort(cal.rain);
        tiles.calibration = cal;
    }

    /** Sea-level temperature at a world Z, in the endless world's repeating climate. */
    public double seaLevelTemperature(final double z) {
        return tiles.erosion.seaLevelTemperature(z);
    }

    public Tile tile(final int tx, final int tz) {
        final Tiles.Calibration cal = tiles.calibration;
        final Tiles.Raw raw = tiles.nested(tx, tz, cal.summit * tiles.erosion.tableShare(), level);
        final Grid grid = raw.levels[level];
        final float[] blocks = blocks(grid, cal);
        final float[] wet = tiles.erosion.precipitation(grid, blocks);
        final float[] rain = new float[wet.length];
        for (int index = 0; index < wet.length; index++) {
            rain[index] = (float) tiles.erosion.ranked(cal.rank(wet[index]));
        }

        tiles.erosion.route(grid);
        Erosion.order(grid);
        final float[] discharge = Erosion.discharge(grid, rain);

        final int cells = tiles.size >> level;
        final int margin = tiles.margin(level);
        final Tile tile = new Tile(tx, tz, cells, tiles.erosion.cell(level));
        for (int j = 0; j < cells; j++) {
            for (int i = 0; i < cells; i++) {
                final int from = (j + margin) * grid.nx + i + margin;
                final int to = j * cells + i;
                tile.ocean[to] = grid.ocean[from];
                tile.height[to] = blocks[from];
                tile.coast[to] = grid.coast[from];
                tile.rain[to] = grid.ocean[from] ? 0f : rain[from];
                tile.discharge[to] = discharge[from];
            }
        }

        return tile;
    }

    private float[] blocks(final Grid grid, final Tiles.Calibration cal) {
        final float[] blocks = new float[grid.h.length];
        for (int index = 0; index < blocks.length; index++) {
            blocks[index] = grid.ocean[index] ? 0f : (float) tiles.erosion.blocks(grid.h[index], grid.coast[index],
                    grid.table[index], cal.highest, cal.summit);
        }

        return blocks;
    }
}
