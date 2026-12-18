import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.strathfall.world.ChunkPlan;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Draws the ground along lines from west to east as seen from the side, to show whether slopes are stepped:
 * out.png seed minX length z [z ...]. a pixel a block across and two up, each line under the one before. Prints
 * for each line the share of its sloping ground that lies in risers: two blocks or more of rise in one step.
 */
public final class HillProfile {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[1]);
        final int minX = Integer.parseInt(args[2]);
        final int length = Integer.parseInt(args[3]);
        final int rows = args.length - 4;
        final int band = 330;
        final StrathfallNoise noise = new StrathfallNoise(BlockRender.levels());
        final BufferedImage image = new BufferedImage(length, band * rows, BufferedImage.TYPE_INT_RGB);
        for (int row = 0; row < rows; row++) {
            final int z = Integer.parseInt(args[4 + row]);
            final float[] height = new float[length];
            float low = Float.MAX_VALUE;
            for (int i = 0; i < length; i++) {
                final ChunkPlan plan = noise.plan(seed, minX + i, z);
                final int index = noise.planIndex(seed, minX + i, z);
                height[i] = plan.ground[index] + plan.fraction[index];
                low = Math.min(low, height[i]);
            }
            int risers = 0, sloping = 0;
            for (int i = 1; i < length; i++) {
                final int step = Math.abs((int) Math.floor(height[i]) - (int) Math.floor(height[i - 1]));
                if (step >= 1) sloping += step;
                if (step >= 2) risers += step;
            }
            System.out.printf("z %d: lowest %.0f, %d blocks of rise and fall, %.1f%% of it in steps of two or more%n",
                    z, low, sloping, 100.0 * risers / Math.max(1, sloping));
            for (int i = 0; i < length; i++) {
                final int top = (int) Math.min(band - 1, (Math.floor(height[i]) - low + 2) * 2);
                for (int y = 0; y < band; y++) {
                    image.setRGB(i, row * band + band - 1 - y, y <= top ? 0x6f8f5a : y == band - 1 ? 0x000000 : 0xe8eef4);
                }
            }
        }
        ImageIO.write(image, "png", new File(args[0]));
    }
}
