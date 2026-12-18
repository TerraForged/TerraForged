import com.terraforged.strathfall.tiles.Regions;
import com.terraforged.strathfall.world.Terrain;
import com.terraforged.strathfall.world.World;

/**
 * Prints the ground along a west to east line, as height above the sea every 4 blocks:
 * {@code Profile <seed> <z> <westBlock> <eastBlock>}; {@code -DmountainHeight} sets how high the peaks stand.
 */
public final class Profile {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final int z = Integer.parseInt(args[1]);
        final Regions regions = new Regions(seed, TileRender.settings());
        TileRender.calibrate(regions.tiles, seed);

        final Terrain.Column column = new Terrain.Column();
        World world = null;
        int held = Integer.MIN_VALUE;
        final StringBuilder line = new StringBuilder();
        for (int x = Integer.parseInt(args[2]); x < Integer.parseInt(args[3]); x += 4) {
            if (regions.windowOf(x) != held) {
                held = regions.windowOf(x);
                world = World.window(seed, regions.tiles.erosion.tectonics, regions.tiles.erosion.geology, regions.map(held, regions.windowOf(z)));
            }
            world.terrain.sample(x, z, column);
            line.append(String.format("%.1f ", column.surface));
        }
        System.out.println("profile " + line);
    }
}
