import com.terraforged.strathfall.tiles.Regions;
import com.terraforged.strathfall.world.RiverNetwork;
import com.terraforged.strathfall.world.World;

/** Lists the widest waterfalls of some windows of an endless world: {@code FallFind <seed> <westBlock> <northBlock> <windowsAcross>}. */
public final class FallFind {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final Regions regions = new Regions(seed, TileRender.settings());
        TileRender.calibrate(regions.tiles, seed);
        final int wx0 = regions.windowOf(Integer.parseInt(args[1]));
        final int wz0 = regions.windowOf(Integer.parseInt(args[2]));
        final int across = Integer.parseInt(args[3]);
        final float[] fall = new float[RiverNetwork.FALL_RECORD];
        for (int z = 0; z < across; z++) {
            for (int x = 0; x < across; x++) {
                final World world = regions.window(wx0 + x, wz0 + z);
                for (int k = 0; k < world.rivers.fallCount(); k++) {
                    world.rivers.fall(k, fall);
                    final boolean core = regions.windowOf((int) fall[0]) == wx0 + x && regions.windowOf((int) fall[1]) == wz0 + z;
                    if (core && fall[4] >= Double.parseDouble(System.getProperty("width", "6"))) {
                        System.out.printf("fall %.0f, %.0f from %.1f to %.1f half width %.1f%n", fall[0], fall[1], fall[2], fall[3], fall[4]);
                    }
                }
            }
        }
    }
}
