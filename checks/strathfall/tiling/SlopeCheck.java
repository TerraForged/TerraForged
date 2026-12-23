import com.terraforged.strathfall.tiles.Regions;
import com.terraforged.strathfall.world.Terrain;
import com.terraforged.strathfall.world.World;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * How steep the high ground is: {@code SlopeCheck <seed> <westBlock> <northBlock> <windowsAcross>}. Samples every
 * 8 blocks and prints, for land and for ground over 80 blocks above the sea, the mean and the 90th percentile of
 * the rise over 8 blocks, as blocks per block.
 */
public final class SlopeCheck {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final int across = Integer.parseInt(args[3]);
        final Regions regions = new Regions(seed, TileRender.settings());
        TileRender.calibrate(regions.tiles, seed);

        final int wx0 = regions.windowOf(Integer.parseInt(args[1]));
        final int wz0 = regions.windowOf(Integer.parseInt(args[2]));
        final Terrain.Column column = new Terrain.Column();
        final List<Double> all = new ArrayList<>();
        final List<Double> high = new ArrayList<>();
        double top = 0.0;
        for (int wz = wz0; wz < wz0 + across; wz++) {
            for (int wx = wx0; wx < wx0 + across; wx++) {
                final World world = World.window(seed, regions.tiles.erosion.tectonics, regions.tiles.erosion.geology, regions.map(wx, wz));
                final int n = regions.blocks / 8;
                final double[] h = new double[(n + 1) * (n + 1)];
                for (int j = 0; j <= n; j++) {
                    for (int i = 0; i <= n; i++) {
                        world.terrain.sample(wx * regions.blocks + Math.min(i * 8, regions.blocks - 1), wz * regions.blocks + Math.min(j * 8, regions.blocks - 1), column);
                        h[j * (n + 1) + i] = column.surface;
                    }
                }
                for (int j = 0; j < n; j++) {
                    for (int i = 0; i < n; i++) {
                        final double here = h[j * (n + 1) + i];
                        if (here <= 1.0) continue;

                        final double slope = Math.hypot(h[j * (n + 1) + i + 1] - here, h[(j + 1) * (n + 1) + i] - here) / 8.0;
                        all.add(slope);
                        if (here > 80.0) high.add(slope);
                        top = Math.max(top, here);
                    }
                }
            }
        }
        Collections.sort(all);
        Collections.sort(high);
        System.out.printf("slope: land mean %.3f p90 %.3f; over 80 above the sea (%.1f%% of land) mean %.3f p50 %.3f p90 %.3f; highest %.0f above the sea%n",
                all.stream().mapToDouble(d -> d).average().orElse(0), all.get(all.size() * 9 / 10), 100.0 * high.size() / all.size(),
                high.stream().mapToDouble(d -> d).average().orElse(0), high.isEmpty() ? 0 : high.get(high.size() / 2),
                high.isEmpty() ? 0 : high.get(high.size() * 9 / 10), top);
    }
}
