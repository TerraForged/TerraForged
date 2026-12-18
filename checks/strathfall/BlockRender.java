import com.terraforged.mod.worldgen.biome.StrathfallBiomes;
import com.terraforged.mod.worldgen.noise.NoiseLevels;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.Soil;
import com.terraforged.strathfall.world.Terrain;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;

/**
 * Paints the world as chunks will have it, through the generator's own plans: {@code BlockRender <out.png> <seed>
 * <centreX> <centreZ> <spanBlocks> <layers> [pixels]}. Layers, comma separated: biome (the biome each column is
 * named), surface (the simulation's own soils and tints), height.
 */
public final class BlockRender {
    private static final Map<String, Integer> BIOMES = new HashMap<>();

    static {
        put(0x101a48, "deep_frozen_ocean"); put(0x16245c, "deep_cold_ocean"); put(0x13325c, "deep_ocean");
        put(0x173f6e, "deep_lukewarm_ocean"); put(0x8fa8c8, "frozen_ocean"); put(0x2a5a9a, "cold_ocean");
        put(0x2f6fa5, "ocean"); put(0x3a8fb5, "lukewarm_ocean"); put(0x45b5c4, "warm_ocean");
        put(0x3f86c4, "river"); put(0xa8c8e8, "frozen_river");
        put(0xe8dca0, "beach"); put(0xf0f0e0, "snowy_beach"); put(0x9a9a94, "stony_shore");
        put(0xdfe8f0, "frozen_peaks"); put(0xc8d0dc, "jagged_peaks"); put(0xf4f8fb, "snowy_slopes");
        put(0xb8d0c0, "grove"); put(0xb0e0f4, "ice_spikes"); put(0xffffff, "snowy_plains");
        put(0x8a8a84, "windswept_gravelly_hills"); put(0x7a9a72, "windswept_hills"); put(0x5a8a5c, "windswept_forest");
        put(0xb0a060, "windswept_savanna"); put(0xa09a94, "stony_peaks"); put(0x8fc474, "meadow");
        put(0x9c7a5a, "tundra"); put(0x6a7a52, "cold_marsh"); put(0x4a7a5a, "marsh");
        put(0x8fb8a0, "snowy_taiga"); put(0x3a6a4a, "taiga"); put(0x2a5238, "old_growth_spruce_taiga");
        put(0x34583a, "old_growth_pine_taiga");
        put(0x4a9a3c, "forest"); put(0x6ab85a, "flower_forest"); put(0x7fae58, "birch_forest");
        put(0x8fbe68, "old_growth_birch_forest"); put(0x2a5a2a, "dark_forest");
        put(0x1f8a30, "jungle"); put(0x4aa83a, "bamboo_jungle"); put(0x5aa84a, "sparse_jungle");
        put(0x3a6a4c, "swamp"); put(0x2a6a5a, "mangrove_swamp");
        put(0xe8d48a, "desert"); put(0xc8683a, "badlands"); put(0xd87a3c, "eroded_badlands");
        put(0xa8704a, "wooded_badlands");
        put(0xb8b04a, "savanna"); put(0xa8a04a, "savanna_plateau");
        put(0xc8c078, "steppe"); put(0xb89a5a, "scrubland"); put(0x4a4244, "volcanic_wastes");
        put(0x8fc050, "plains"); put(0xa8cc50, "sunflower_plains");
    }

    private static void put(final int color, final String name) {
        BIOMES.put(name, color);
    }

    public static void main(final String[] args) throws Exception {
        final File out = new File(args[0]);
        final int seed = Integer.parseInt(args[1]);
        final int centreX = Integer.parseInt(args[2]);
        final int centreZ = Integer.parseInt(args[3]);
        final int span = Integer.parseInt(args[4]);
        final String layers = args.length > 5 ? args[5] : "biome";
        final int pixels = args.length > 6 ? Integer.parseInt(args[6]) : 1024;

        final TerrainLevels levels = levels();
        final StrathfallNoise noise = new StrathfallNoise(levels);
        final float relief = (float) noise.getSettings().relief();
        final double step = (double) span / pixels;

        final long start = System.nanoTime();
        noise.region(seed, centreX, centreZ);
        System.out.printf("first region ready in %d ms%n", (System.nanoTime() - start) / 1_000_000);

        // One pass gathers what every layer needs.
        final int[] ground = new int[pixels * pixels];
        final int[] water = new int[pixels * pixels];
        final int[] surface = new int[pixels * pixels];
        final String[] biome = new String[pixels * pixels];
        final long began = System.nanoTime();
        IntStream.range(0, pixels).parallel().forEach(py -> {
            for (int px = 0; px < pixels; px++) {
                final int x = (int) Math.floor(centreX - span * 0.5 + (px + 0.5) * step);
                final int z = (int) Math.floor(centreZ - span * 0.5 + (py + 0.5) * step);
                final ChunkPlan plan = noise.plan(seed, x, z);
                final int index = noise.planIndex(seed, x, z);
                final int at = py * pixels + px;
                final Soil soil = Soil.VALUES[plan.top[index]];

                ground[at] = plan.ground[index];
                water[at] = plan.water[index];
                surface[at] = soil.tinted ? plan.tint[index] : soil.color;
                // The cell's draw is left out here: a quarter of the way through each family reads clearly enough.
                biome[at] = StrathfallBiomes.pick(plan, index, cell(x, z), levels.seaLevel, relief).location().getPath();
            }
        });
        System.out.printf("%d columns planned in %d ms%n", pixels * pixels, (System.nanoTime() - began) / 1_000_000);

        final Map<String, Integer> counts = new TreeMap<>();
        for (final String name : biome) {
            counts.merge(name, 1, Integer::sum);
        }
        counts.forEach((name, count) -> System.out.printf("  %-28s %5.1f%%%n", name, 100.0 * count / biome.length));

        for (final String layer : layers.split(",")) {
            final int[] image = new int[pixels * pixels];
            for (int py = 0; py < pixels; py++) {
                for (int px = 0; px < pixels; px++) {
                    final int at = py * pixels + px;
                    final boolean wet = water[at] != Terrain.NO_WATER;
                    final int depth = wet ? water[at] - ground[at] : 0;
                    int color;

                    switch (layer) {
                        case "surface" -> color = wet ? mix(0x3f86c4, 0x13325c, clamp(depth / 60.0)) : surface[at];
                        case "height" -> {
                            final int v = (int) (255 * clamp((ground[at] - levels.seaLevel) / (double) relief));
                            color = wet ? mix(0x3f86c4, 0x13325c, clamp(depth / 60.0)) : (v << 16) | (v << 8) | v;
                        }
                        default -> {
                            final Integer known = BIOMES.get(biome[at]);
                            if (known == null) throw new IllegalStateException("no colour for " + biome[at]);
                            color = known;
                        }
                    }

                    final int west = ground[py * pixels + Math.max(0, px - 1)];
                    final int east = ground[py * pixels + Math.min(pixels - 1, px + 1)];
                    final int north = ground[Math.max(0, py - 1) * pixels + px];
                    final int south = ground[Math.min(pixels - 1, py + 1) * pixels + px];
                    final double shade = wet ? 1.0 : light((east - west) / (2.0 * step), (south - north) / (2.0 * step));
                    image[at] = shade(color, shade);
                }
            }

            final BufferedImage result = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_RGB);
            result.setRGB(0, 0, pixels, pixels, image, 0, pixels);
            final File file = new File(out.getPath().replace(".png", "-" + layer + ".png"));
            file.getAbsoluteFile().getParentFile().mkdirs();
            ImageIO.write(result, "png", file);
            System.out.println("wrote " + file);
        }
    }

    /** A stand-in for the biome cells: squares 256 blocks across, each with one draw. */
    /** The colour a biome of the game or of TerraForged is drawn in. */
    static int color(final String name) {
        return BIOMES.getOrDefault(name, 0xff00ff);
    }

    static float cell(final int x, final int z) {
        int hash = (x >> 8) * 73428767 ^ (z >> 8) * 912931;
        hash = (hash ^ (hash >>> 15)) * 0x2c1b3c6d;
        hash ^= hash >>> 12;

        return (hash & 0xffff) / 65536F;
    }

    static TerrainLevels levels() throws Exception {
        final TerrainLevels levels = new TerrainLevels();
        final var field = TerrainLevels.class.getDeclaredField("noiseLevels");
        field.setAccessible(true);
        field.set(levels, new NoiseLevels(true, 1, 62, 22, 480, 128));

        return levels;
    }

    private static double clamp(final double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private static double light(final double gx, final double gz) {
        final double nx = -gx * 1.6;
        final double nz = -gz * 1.6;
        final double length = Math.sqrt(nx * nx + nz * nz + 1.0);
        final double dot = (nx * -0.55 + nz * -0.55 + 0.63) / length;

        return 1.0 + (clamp(dot) / 0.63 - 1.0) * 0.85;
    }

    private static int mix(final int a, final int b, final double t) {
        final int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        final int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        final int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);

        return (r << 16) | (g << 8) | bl;
    }

    private static int shade(final int color, final double brightness) {
        final int r = (int) Math.max(0, Math.min(255, ((color >> 16) & 255) * brightness));
        final int g = (int) Math.max(0, Math.min(255, ((color >> 8) & 255) * brightness));
        final int b = (int) Math.max(0, Math.min(255, (color & 255) * brightness));

        return (r << 16) | (g << 8) | b;
    }
}
