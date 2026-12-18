import com.terraforged.strathfall.tiles.Regions;

/** Finds the windows with most ice-shaped ground near the origin: {@code IceFind <seed> <tileX> <tileZ>}. */
public final class IceFind {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final Regions regions = new Regions(seed, TileRender.settings());
        TileRender.calibrate(regions.tiles, seed);
        final int tx = Integer.parseInt(args[1]);
        final int tz = Integer.parseInt(args[2]);
        for (int wz = tz * 4; wz < tz * 4 + 4; wz++) {
            for (int wx = tx * 4; wx < tx * 4 + 4; wx++) {
                final var map = regions.map(wx, wz);
                int count = 0;
                for (final float value : map.glacial) {
                    count += value > 0.5f ? 1 : 0;
                }
                System.out.printf("window %d,%d (blocks %d,%d): %d ice-shaped cells%n", wx, wz, wx * regions.blocks, wz * regions.blocks, count);
            }
        }
    }
}
