import com.terraforged.strathfall.tiles.Regions;
import com.terraforged.strathfall.world.MacroMap;
import com.terraforged.strathfall.world.Terrain;
import com.terraforged.strathfall.world.World;

/**
 * Compares two neighbouring windows of an endless world over the ground both hold: first their maps field by
 * field, then block columns in a band across their border: {@code OverlapCheck <seed> <windowX> <windowZ>}.
 */
public final class OverlapCheck {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final int wx = Integer.parseInt(args[1]);
        final int wz = Integer.parseInt(args[2]);
        final Regions regions = new Regions(seed, TileRender.settings());
        TileRender.calibrate(regions.tiles, seed);

        final MacroMap a = regions.map(wx, wz);
        final MacroMap b = regions.map(wx + 1, wz);
        final String[] names = {"height", "precipitation", "moisture", "discharge", "coast", "slope", "broadSlope", "calm", "strata", "hills", "downs"};
        final float[][] as = {a.height, a.precipitation, a.moisture, a.discharge, a.coast, a.slope, a.broadSlope, a.calm, a.strata, a.hills, a.downs};
        final float[][] bs = {b.height, b.precipitation, b.moisture, b.discharge, b.coast, b.slope, b.broadSlope, b.calm, b.strata, b.hills, b.downs};
        final int n = a.size;
        final int shift = Regions.CORE;
        for (int f = 0; f < names.length; f++) {
            int differ = 0;
            double worst = 0.0;
            for (int j = 0; j < n; j++) {
                for (int i = shift; i < n; i++) {
                    final double d = Math.abs(as[f][j * n + i] - bs[f][j * n + i - shift]);
                    differ += d > 1e-6 ? 1 : 0;
                    worst = Math.max(worst, d);
                }
            }
            System.out.printf("%-13s %d nodes differ, worst %.4f%n", names[f], differ, worst);
        }
        int receivers = 0;
        for (int j = 0; j < n; j++) {
            for (int i = shift; i < n; i++) {
                final int ra = a.receiver[j * n + i];
                final int rb = b.receiver[j * n + i - shift];
                final boolean same = ra < 0 || rb < 0 ? (ra < 0) == (rb < 0) : ra % n - shift == rb % n && ra / n == rb / n;
                receivers += same ? 0 : 1;
            }
        }
        System.out.printf("receiver      %d nodes differ%n", receivers);

        final World first = World.window(seed, regions.tiles.erosion.tectonics, regions.tiles.erosion.geology, a);
        final World second = World.window(seed, regions.tiles.erosion.tectonics, regions.tiles.erosion.geology, b);
        final String[] what = {"level", "halfWidth", "fall", "exit"};
        for (int inner = 0; inner <= 48; inner += 16) {
            for (int f = 0; f < 4; f++) {
                int differ = 0;
                double worst = 0.0;
                for (int j = inner; j < n - inner; j++) {
                    for (int i = shift + inner; i < n - inner; i++) {
                        final double d = Math.abs(first.rivers.debug[f][j * n + i] - second.rivers.debug[f][j * n + i - shift]);
                        differ += d > 1e-4 ? 1 : 0;
                        worst = Math.max(worst, d);
                    }
                }
                System.out.printf("river %-9s %d cells in from the windows' edges: %d nodes differ, worst %.3f%n", what[f], inner, differ, worst);
            }
            int lakes = 0;
            for (int j = inner; j < n - inner; j++) {
                for (int i = shift + inner; i < n - inner; i++) {
                    lakes += (first.rivers.debugLake[j * n + i] != 0) != (second.rivers.debugLake[j * n + i - shift] != 0) ? 1 : 0;
                }
            }
            System.out.printf("lake cells in one window only: %d%n", lakes);
        }
        final Terrain.Column one = new Terrain.Column();
        final Terrain.Column two = new Terrain.Column();
        final int border = (wx + 1) * regions.blocks;
        for (int off = -192; off <= 192; off += 32) {
            double sum = 0.0;
            double worst = 0.0;
            int over = 0;
            int rivers = 0;
            int both = 0;
            for (int z = wz * regions.blocks; z < (wz + 1) * regions.blocks; z++) {
                first.terrain.sample(border + off, z, one);
                second.terrain.sample(border + off, z, two);
                final double d = Math.abs(one.surface - two.surface);
                sum += d;
                worst = Math.max(worst, d);
                over += d > 1.0 ? 1 : 0;
                if (one.river || two.river) {
                    rivers++;
                    both += one.river && two.river ? 1 : 0;
                }
            }
            System.out.printf("%5d blocks from the border: mean %.3f max %.1f, %d of %d over a block; river columns %d, in both %d%n",
                    off, sum / regions.blocks, worst, over, regions.blocks, rivers, both);
        }
    }
}
