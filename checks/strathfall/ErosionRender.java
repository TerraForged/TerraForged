import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Draws the heights chunks are generated with, a pixel a block and shaded by slope, and times the chunks.
 * Arguments: out.png seed centreX centreZ spanBlocks. Run with -Dterraforged.erosion=true to see erosion.
 */
public final class ErosionRender {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[1]);
        final int span = Integer.parseInt(args[4]) & ~15;
        final int minX = (Integer.parseInt(args[2]) - span / 2) & ~15;
        final int minZ = (Integer.parseInt(args[3]) - span / 2) & ~15;

        final var levels = BlockRender.levels();
        final StrathfallNoise noise = new StrathfallNoise(levels);
        noise.region(seed, minX, minZ);

        final float[] height = new float[span * span];
        final boolean[] water = new boolean[span * span];
        long time = 0;
        for (int pass = 0; pass < 2; pass++) {
            final long start = System.nanoTime();
            for (int cz = 0; cz < span >> 4; cz++) {
                for (int cx = 0; cx < span >> 4; cx++) {
                    final int ox = cx << 4;
                    final int oz = cz << 4;
                    noise.generate(seed, (minX >> 4) + cx, (minZ >> 4) + cz, data -> {
                        for (int dz = 0; dz < 16; dz++) {
                            for (int dx = 0; dx < 16; dx++) {
                                final int i = (oz + dz) * span + ox + dx;
                                height[i] = data.getHeight().get(dx, dz) * levels.maxY;
                                water[i] = data.getRiver().get(dx, dz) == 0F || height[i] < levels.seaLevel;
                            }
                        }
                    });
                }
            }
            time = System.nanoTime() - start;
        }

        final int chunks = (span >> 4) * (span >> 4);
        System.out.printf("%d chunks, %.3f ms a chunk with plans built%n", chunks, time / 1e6 / chunks);

        final BufferedImage image = new BufferedImage(span, span, BufferedImage.TYPE_INT_RGB);
        for (int z = 0; z < span; z++) {
            for (int x = 0; x < span; x++) {
                final int i = z * span + x;
                if (water[i]) {
                    image.setRGB(x, z, 0x3a6fb5);
                    continue;
                }
                final float west = height[z * span + Math.max(0, x - 1)];
                final float north = height[Math.max(0, z - 1) * span + x];
                final float shade = Math.max(0.25F, Math.min(1.45F, 1F + ((height[i] - west) + (height[i] - north)) * 0.16F));
                final float tone = Math.min(1F, (height[i] - levels.seaLevel) / 260F);
                final int r = (int) Math.min(255, (120 + 110 * tone) * shade);
                final int g = (int) Math.min(255, (150 + 60 * tone) * shade);
                final int b = (int) Math.min(255, (95 + 130 * tone) * shade);
                image.setRGB(x, z, (r << 16) | (g << 8) | b);
            }
        }
        ImageIO.write(image, "png", new File(args[0]));
        System.out.println("wrote " + args[0]);
    }
}
