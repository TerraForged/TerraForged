import com.terraforged.strathfall.tiles.Tiles;

/** Lists the seamounts and canyons planned in the tiles round the origin: {@code SeaFind <seed> <tilesEachWay>}. */
public final class SeaFind {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final Tiles tiles = new Tiles(seed, TileRender.settings());
        TileRender.calibrate(tiles, seed);
        final int reach = Integer.parseInt(args[1]);
        for (int tz = -reach; tz <= reach; tz++) {
            for (int tx = -reach; tx <= reach; tx++) {
                final long start = System.nanoTime();
                final var sea = tiles.coarse(tx, tz).sea;
                System.out.printf("tile %d,%d: %d seamounts, %d canyons%n", tx, tz, sea.seamounts().size(), sea.canyons().size());
                for (final var mount : sea.seamounts()) {
                    System.out.printf("  seamount %.0f, %.0f radius %.0f top %.0f%n", mount.x(), mount.z(), mount.radius(), mount.top());
                }
                for (final var canyon : sea.canyons()) {
                    System.out.printf("  canyon %.0f, %.0f to %.0f, %.0f floor %.0f to %.0f%n", canyon.x(0), canyon.z(0),
                            canyon.x(canyon.size() - 1), canyon.z(canyon.size() - 1), canyon.thalweg(0), canyon.thalweg(canyon.size() - 1));
                }
            }
        }
    }
}
