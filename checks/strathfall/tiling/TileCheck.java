import com.terraforged.strathfall.tiles.Tiles;
import com.terraforged.strathfall.world.Geology;
import com.terraforged.strathfall.world.MacroBuilder;
import com.terraforged.strathfall.world.Settings;
import com.terraforged.strathfall.world.Tectonics;

import java.util.Arrays;

/**
 * Checks that a tile and a seam come out the same whatever is generated first, and times a tile against one
 * finite world of the same size: {@code TileCheck <seed>}.
 */
public final class TileCheck {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final Settings settings = TileRender.settings();

        final long[] first = run(seed, settings, false);
        final long[] second = run(seed, settings, true);
        System.out.println("tile 0,0 / tile 1,0 / seam between them, built west first:  " + Arrays.toString(first));
        System.out.println("the same, built east first on a fresh instance:            " + Arrays.toString(second));
        System.out.println(Arrays.equals(first, second) ? "identical" : "DIFFERENT");

        for (int run = 0; run < 2; run++) {
            final long start = System.nanoTime();
            final Tectonics tectonics = new Tectonics(seed, settings);
            MacroBuilder.build(seed, settings, tectonics, new Geology(seed, settings, tectonics), MacroBuilder.Progress.NONE);
            System.out.printf("one finite world's map: %d ms%n", (System.nanoTime() - start) / 1_000_000);
        }
    }

    static long[] run(final int seed, final Settings settings, final boolean reversed) throws Exception {
        final Tiles tiles = new Tiles(seed, settings);
        TileRender.configure(tiles);
        TileRender.calibrate(tiles, seed);

        final Tiles.Tile[] pair = new Tiles.Tile[2];
        for (int step = 0; step < 2; step++) {
            final int x = reversed ? 1 - step : step;
            pair[x] = tiles.alone(x, 0);
        }

        final Tiles.Piece seam = tiles.west((tx, tz) -> pair[tx], 1, 0);

        return new long[] {hash(pair[0].grid.h) ^ hash(pair[0].discharge), hash(pair[1].grid.h) ^ hash(pair[1].discharge),
                hash(seam.grid.h) ^ hash(seam.discharge)};
    }

    static long hash(final float[] values) {
        long hash = 1125899906842597L;
        for (final float value : values) {
            hash = 31 * hash + Float.floatToIntBits(value);
        }

        return hash;
    }
}
