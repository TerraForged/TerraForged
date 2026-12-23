import com.terraforged.strathfall.tiles.Erosion;
import com.terraforged.strathfall.tiles.Regions;
import com.terraforged.strathfall.world.Terrain;
import com.terraforged.strathfall.world.World;

import java.util.TreeMap;

/**
 * Measures the building rounds ("holds") on island shelves near a place: {@code HoldCheck <seed> <x> <z>}. For each
 * hold of the arcs round the place that lies in the place's window, prints the lowest and highest ground on it.
 */
public final class HoldCheck {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final int x = Integer.parseInt(args[1]);
        final int z = Integer.parseInt(args[2]);
        final Regions regions = new Regions(seed, TileRender.settings());
        TileRender.calibrate(regions.tiles, seed);

        final int wx = regions.windowOf(x);
        final int wz = regions.windowOf(z);
        final World world = World.window(seed, regions.tiles.erosion.tectonics, regions.tiles.erosion.geology, regions.map(wx, wz));
        final Terrain.Column sample = new Terrain.Column();
        for (int cz = (int) Math.floor(z / Erosion.ARC_CELL) - 1; cz <= (int) Math.floor(z / Erosion.ARC_CELL) + 1; cz++) {
            for (int cx = (int) Math.floor(x / Erosion.ARC_CELL) - 1; cx <= (int) Math.floor(x / Erosion.ARC_CELL) + 1; cx++) {
                for (final double[] hold : regions.tiles.erosion.holds(cx, cz)) {
                    if (regions.windowOf((int) hold[0]) != wx || regions.windowOf((int) hold[1]) != wz) continue;

                    double low = Double.MAX_VALUE;
                    double high = -Double.MAX_VALUE;
                    int columns = 0;
                    int level = 0;
                    int columnar = 0;
                    final TreeMap<Integer, Integer> steps = new TreeMap<>();
                    final int reach = (int) hold[2] - 20;
                    for (int dz = -reach; dz <= reach; dz++) {
                        for (int dx = -reach; dx <= reach; dx++) {
                            if (dx * dx + dz * dz > reach * reach) continue;

                            world.terrain.sample((int) hold[0] + dx, (int) hold[1] + dz, sample);
                            low = Math.min(low, sample.surface);
                            high = Math.max(high, sample.surface);
                            columns++;
                            columnar += sample.columnar ? 1 : 0;
                            steps.merge((int) Math.floor(sample.surface), 1, Integer::sum);
                            level += Math.abs(Math.floor(sample.surface) - Math.floor(hold[3])) < 0.5 ? 1 : 0;
                        }
                    }
                    System.out.printf("hold %.0f, %.0f radius %.0f at %.0f above the sea: ground %.1f to %.1f, %d of %d columns on its level%n",
                            hold[0], hold[1], hold[2], hold[3], low, high, level, columns);
                    System.out.printf("  basalt columns %d, columns by height %s%n", columnar, steps);
                }
            }
        }
    }
}
