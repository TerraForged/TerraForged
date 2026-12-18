import com.terraforged.strathfall.tiles.Regions;
import com.terraforged.strathfall.world.World;

/** Follows the drainage down from a block and prints each node's river figures: {@code RiverTrace <seed> <x> <z> <steps>}. */
public final class RiverTrace {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final Regions regions = new Regions(seed, TileRender.settings());
        TileRender.calibrate(regions.tiles, seed);
        final int x = Integer.parseInt(args[1]);
        final int z = Integer.parseInt(args[2]);
        final World world = regions.window(regions.windowOf(x), regions.windowOf(z));
        final var map = world.map;
        final int n = map.size;
        int index = (int) Math.round(map.gridZ(z)) * n + (int) Math.round(map.gridX(x));
        final float[][] debug = world.rivers.debug;
        for (int step = 0; step < Integer.parseInt(args[3]) && index >= 0; step++) {
            System.out.printf("%.0f, %.0f height %.1f level %.1f half width %.1f fall %.1f exit %.1f lake %d discharge %.0f%n",
                    map.positionX(index % n), map.positionZ(index / n), map.height[index], debug[0][index], debug[1][index],
                    debug[2][index], debug[3][index], world.rivers.debugLake[index], map.discharge[index]);
            if (map.ice != null) System.out.printf("    ice flux %.0f%n", map.ice[index]);
            if (Boolean.getBoolean("up")) {
                // -Dup=true follows the largest donor upstream instead.
                int best = -1;
                for (int other = 0; other < map.receiver.length; other++) {
                    if (map.receiver[other] == index && (best < 0 || map.discharge[other] > map.discharge[best])) best = other;
                }
                index = best;
                continue;
            }
            index = map.receiver[index];
        }
    }
}
