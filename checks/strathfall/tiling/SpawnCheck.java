import com.terraforged.strathfall.tiles.Regions;
import com.terraforged.strathfall.world.Terrain;

/** Prints where players start in an endless world: {@code SpawnCheck <seed>...}. */
public final class SpawnCheck {
    public static void main(final String[] args) throws Exception {
        for (final String arg : args) {
            final int seed = Integer.parseInt(arg);
            final Regions regions = new Regions(seed, TileRender.settings());
            TileRender.calibrate(regions.tiles, seed);
            final long start = System.nanoTime();
            final int[] spawn = regions.spawn();
            final var world = regions.window(regions.windowOf(spawn[0]), regions.windowOf(spawn[1]));
            final var column = new Terrain.Column();
            world.terrain.sample(spawn[0], spawn[1], column);
            System.out.printf("seed %d: spawn at %d, %d, ground %d above sea, water %b, found in %d ms%n", seed, spawn[0], spawn[1],
                    column.ground - regions.settings.seaLevel, column.water > column.ground, (System.nanoTime() - start) / 1_000_000);
        }
    }
}
