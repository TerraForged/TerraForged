import com.terraforged.strathfall.tiles.Regions;
import com.terraforged.strathfall.world.Terrain;
import com.terraforged.strathfall.world.World;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;

/**
 * Draws the beds of rivers and lakes as depth of water, block by block, to show ridges and troughs under the water:
 * {@code BedRender <out.png> <seed> <centreX> <centreZ> <span> [pixelsPerBlock]}. Pale is shallow, dark is deep (one
 * shade per block of depth); land is grey by height.
 */
public final class BedRender {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[1]);
        final int span = Integer.parseInt(args[4]);
        final int west = Integer.parseInt(args[2]) - span / 2;
        final int north = Integer.parseInt(args[3]) - span / 2;
        final int scale = args.length > 5 ? Integer.parseInt(args[5]) : 2;
        final Regions regions = new Regions(seed, TileRender.settings());
        TileRender.calibrate(regions.tiles, seed);

        final BufferedImage image = new BufferedImage(span * scale, span * scale, BufferedImage.TYPE_INT_RGB);
        final Terrain.Column column = new Terrain.Column();
        World world = null;
        int heldX = Integer.MIN_VALUE;
        int heldZ = Integer.MIN_VALUE;
        final int[] depths = new int[16];
        for (int z = north; z < north + span; z++) {
            for (int x = west; x < west + span; x++) {
                if (regions.windowOf(x) != heldX || regions.windowOf(z) != heldZ) {
                    heldX = regions.windowOf(x);
                    heldZ = regions.windowOf(z);
                    world = World.window(seed, regions.tiles.erosion.tectonics, regions.tiles.erosion.geology, regions.map(heldX, heldZ));
                }
                world.terrain.sample(x, z, column);
                final int rgb;
                if (column.water != Terrain.NO_WATER && column.water > column.ground) {
                    final int depth = column.water - column.ground;
                    depths[Math.min(15, depth)]++;
                    final int shade = Math.max(0, 230 - depth * 28);
                    rgb = shade / 3 << 16 | shade * 3 / 4 << 8 | Math.min(255, shade + 40);
                } else {
                    final int grey = 110 + Math.floorMod(column.ground * 6, 120);
                    rgb = grey * 0x010100 + grey * 3 / 4;
                }
                for (int j = 0; j < scale; j++) {
                    for (int i = 0; i < scale; i++) image.setRGB((x - west) * scale + i, (z - north) * scale + j, rgb);
                }
            }
        }
        ImageIO.write(image, "png", new File(args[0]));
        System.out.println("water columns by depth " + Arrays.toString(depths));
    }
}
