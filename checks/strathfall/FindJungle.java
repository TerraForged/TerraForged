import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.ChunkPlan.Habitat;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.stream.IntStream;

/**
 * Where the warm wet country lies and what the planner makes of it: seed [out.png]. Counts the habitats of land over
 * 21 C, and of land over 21 C that is wetter than 0.8, and draws temperature, moisture and habitat side by side.
 */
public final class FindJungle {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final int step = 64;
        final StrathfallNoise noise = new StrathfallNoise(BlockRender.levels());
        final int half = noise.getSettings().worldSize / 2;
        final int size = 2 * half / step;
        final int[] warm = new int[Habitat.VALUES.length];
        final int[] wet = new int[Habitat.VALUES.length];
        final int[] all = new int[Habitat.VALUES.length];
        final int[] moist = new int[10];
        int land = 0, warmLand = 0, wetLand = 0;
        final BufferedImage image = new BufferedImage(size * 3 + 16, size, BufferedImage.TYPE_INT_RGB);
        final float[] ts = new float[size * size], ms = new float[size * size];
        final int[] hs = new int[size * size];
        final boolean[] ds = new boolean[size * size];
        IntStream.range(0, size).parallel().forEach(row -> {
            for (int col = 0; col < size; col++) {
                final int x = -half + col * step, z = -half + row * step;
                final ChunkPlan plan = noise.plan(seed, x, z);
                final int index = noise.planIndex(seed, x, z);
                final int k = row * size + col;
                ts[k] = plan.temperature[index];
                ms[k] = plan.moisture[index];
                hs[k] = plan.habitat[index];
                ds[k] = plan.ground[index] >= noise.getSettings().seaLevel;
            }
        });
        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
                final int k = j * size + i;
                final boolean dry = ds[k];
                final float t = ts[k], m = ms[k];
                final int h = hs[k];
                if (dry) {
                    land++;
                    all[h]++;
                    if (t > 21F) {
                        warmLand++;
                        warm[h]++;
                        moist[Math.min(9, (int) (m * 10))]++;
                        if (m > 0.8F) { wetLand++; wet[h]++; }
                    }
                }
                final int tc = Math.max(0, Math.min(255, (int) ((t + 10) * 6)));
                image.setRGB(i, j, dry ? (tc << 16) | (40 << 8) | (255 - tc) : 0x101830);
                final int mc = Math.max(0, Math.min(255, (int) (m * 255)));
                image.setRGB(size + 8 + i, j, dry ? (255 - mc) << 16 | (200 << 8) | mc : 0x101830);
                image.setRGB(2 * size + 16 + i, j, dry ? colour(Habitat.VALUES[h]) : 0x101830);
            }
        }
        System.out.printf("seed %d: land %d, over 21 C %.1f%%, over 21 C and wetter than 0.8 %.1f%%%n", seed, land,
                100.0 * warmLand / land, 100.0 * wetLand / land);
        System.out.print("moisture of warm land by tenths:");
        for (int k = 0; k < 10; k++) System.out.printf(" %.0f%%", 100.0 * moist[k] / Math.max(1, warmLand));
        System.out.println();
        for (int h = 0; h < all.length; h++) {
            if (all[h] == 0) continue;
            System.out.printf("  %-14s all land %5.1f%%  warm land %5.1f%%  warm wet land %5.1f%%%n", Habitat.VALUES[h],
                    100.0 * all[h] / land, 100.0 * warm[h] / Math.max(1, warmLand), 100.0 * wet[h] / Math.max(1, wetLand));
        }
        if (args.length > 1) ImageIO.write(image, "png", new File(args[1]));
    }

    private static int colour(final Habitat habitat) {
        return switch (habitat) {
            case JUNGLE -> 0x0c8a1a;
            case ISLAND_FOREST -> 0x4cd04c;
            case FOREST -> 0x2f6b30;
            case TAIGA -> 0x2f5b50;
            case PLAINS -> 0x9ac060;
            case SAVANNA -> 0xc4b050;
            case STEPPE -> 0xc8c378;
            case SCRUB -> 0xb89060;
            case DESERT -> 0xe8d8a0;
            case SWAMP -> 0x4a6a40;
            case MOUNTAIN -> 0x909090;
            case TUNDRA -> 0xa0b0b0;
            case GLACIER -> 0xffffff;
            case VOLCANO, WASTES -> 0x502020;
            case SHORE, ISLAND_SHORE -> 0xf0e2a0;
            default -> 0x3050a0;
        };
    }
}
