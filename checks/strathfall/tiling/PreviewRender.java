import com.terraforged.strathfall.tiles.Preview;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/** Paints the coarse preview of an endless world: {@code PreviewRender <out.png> <seed> <tilesAcross> <level>}. */
public final class PreviewRender {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[1]);
        final int across = Integer.parseInt(args[2]);
        final int level = Integer.parseInt(args[3]);
        long start = System.nanoTime();
        final Preview preview = new Preview(seed, TileRender.settings(), level);
        System.out.printf("measured in %d ms%n", (System.nanoTime() - start) / 1_000_000);

        BufferedImage image = null;
        start = System.nanoTime();
        for (int tz = 0; tz < across; tz++) {
            for (int tx = 0; tx < across; tx++) {
                final Preview.Tile tile = preview.tile(tx - across / 2, tz - across / 2);
                final int n = tile.cells;
                if (image == null) {
                    image = new BufferedImage(n * across, n * across, BufferedImage.TYPE_INT_RGB);
                }
                for (int j = 0; j < n; j++) {
                    for (int i = 0; i < n; i++) {
                        final int index = j * n + i;
                        final float h = tile.height[index];
                        final float west = tile.height[j * n + Math.max(0, i - 1)];
                        final float north = tile.height[Math.max(0, j - 1) * n + i];
                        final double shade = Math.max(0.4, Math.min(1.4, 1.0 + (h - west + h - north) * 0.012));
                        int colour;
                        if (tile.ocean[index]) {
                            final int deep = (int) Math.min(60, tile.coast[index] / 40);
                            colour = ((0x40 - deep / 2) << 16) | ((0x80 - deep) << 8) | (0xc0 - deep);
                        } else if (tile.discharge[index] > 6e6) {
                            colour = 0x2f6fc5;
                        } else {
                            final double t = Math.min(1.0, h / 300.0);
                            final double wet = Math.min(1.0, tile.rain[index] / 1.2);
                            final int r = (int) (shade * (190 - 90 * wet + 50 * t));
                            final int g = (int) (shade * (170 + 10 * wet - 20 * t + 40 * t * t));
                            final int b = (int) (shade * (100 - 20 * wet + 120 * t * t));
                            colour = (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, b);
                        }
                        image.setRGB(tx * n + i, tz * n + j, colour);
                    }
                }
            }
        }
        System.out.printf("%d tiles, %d ms each%n", across * across, (System.nanoTime() - start) / 1_000_000 / (across * across));
        ImageIO.write(image, "png", new File(args[0]));
    }
}
