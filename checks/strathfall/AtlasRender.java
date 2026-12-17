import com.terraforged.strathfall.atlas.WorldAtlas;
import com.terraforged.strathfall.world.Climate;
import com.terraforged.strathfall.world.MacroMap;
import com.terraforged.strathfall.world.Noise;
import com.terraforged.strathfall.world.Settings;
import com.terraforged.strathfall.world.World;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.stream.IntStream;

/**
 * Paints the simulated map across regions: {@code AtlasRender <out.png> <seed> <centreX> <centreZ> <spanBlocks>
 * <layers> [pixels]}. Layers, comma separated, each written to its own file: terrain, precipitation, moisture, temperature, landform.
 */
public final class AtlasRender {
    private static final int[] LAND_RAMP = {0x6f9a5a, 0x8fae62, 0xb9bd76, 0xb09a68, 0x94785a, 0x8a7f78, 0xb9b6b2, 0xf4f4f4};
    private static final int[] SEA_RAMP = {0x8fc7d6, 0x4f9cc0, 0x2f6fa5, 0x1d4a80, 0x13325c};
    private static final int[] RAIN_RAMP = {0xd8b46a, 0xe6dc9a, 0xa8d08a, 0x4fa77a, 0x2a7a8c, 0x23407c};
    private static final int[] HEAT_RAMP = {0xf2f2ff, 0x9cc2ea, 0x6fb0a0, 0xa9c66a, 0xe8c85a, 0xdb7a3c, 0xa8322a};
    private static final int SEA = 0x1d2f4a;

    public static void main(final String[] args) throws Exception {
        final File out = new File(args[0]);
        final int seed = Integer.parseInt(args[1]);
        final int centreX = Integer.parseInt(args[2]);
        final int centreZ = Integer.parseInt(args[3]);
        final int span = Integer.parseInt(args[4]);
        final String layer = args.length > 5 ? args[5] : "terrain";
        final int pixels = args.length > 6 ? Integer.parseInt(args[6]) : 1024;

        final Settings settings = Worlds.settings();
        final WorldAtlas atlas = new WorldAtlas(seed, settings, 16);
        final double step = (double) span / pixels;
        final int[] image = new int[pixels * pixels];

        // Regions are simulated one at a time up front; each simulation is already parallel inside.
        final long start = System.nanoTime();
        for (int rz = atlas.regionOf(centreZ - span / 2); rz <= atlas.regionOf(centreZ + span / 2 - 1); rz++) {
            for (int rx = atlas.regionOf(centreX - span / 2); rx <= atlas.regionOf(centreX + span / 2 - 1); rx++) {
                atlas.region(rx, rz);
            }
        }
        System.out.printf("regions built in %d ms%n", (System.nanoTime() - start) / 1_000_000);

        for (final String name : layer.split(",")) {
            IntStream.range(0, pixels).parallel().forEach(py -> {
                for (int px = 0; px < pixels; px++) {
                    final int x = (int) Math.floor(centreX - span * 0.5 + (px + 0.5) * step);
                    final int z = (int) Math.floor(centreZ - span * 0.5 + (py + 0.5) * step);
                    final World world = atlas.at(x, z);
                    image[py * pixels + px] = paint(world, atlas.local(x), atlas.local(z), name, step);
                }
            });

            final BufferedImage result = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_RGB);
            result.setRGB(0, 0, pixels, pixels, image, 0, pixels);
            final File file = new File(out.getPath().replace(".png", "-" + name + ".png"));
            file.getAbsoluteFile().getParentFile().mkdirs();
            ImageIO.write(result, "png", file);
            System.out.println("wrote " + file);
        }
    }

    private static int paint(final World world, final double x, final double z, final String layer, final double step) {
        final MacroMap map = world.map;
        final double gx = map.gridCoord(x);
        final double gz = map.gridCoord(z);
        final double h = map.bilinear(map.height, gx, gz);
        final boolean land = h > 0.0;
        int color;

        switch (layer) {
            case "precipitation" -> color = land ? ramp(RAIN_RAMP, map.bilinear(map.precipitation, gx, gz) / 1.2) : SEA;
            case "moisture" -> color = land ? ramp(RAIN_RAMP, map.bilinear(map.moisture, gx, gz) / 1.2) : SEA;
            case "temperature" -> {
                final double t = Climate.temperature(world.settings, world.seed, x, z, Math.max(0.0, h));
                color = ramp(HEAT_RAMP, (t + 15.0) / 47.0);
                if (!land) {
                    color = mix(color, SEA, 0.6);
                }
            }
            case "landform" -> {
                int tone = 0x7d8a72;
                tone = mix(tone, 0xd9903c, map.bilinear(map.strata, gx, gz));
                tone = mix(tone, 0x9ccb3b, map.bilinear(map.hills, gx, gz));
                tone = mix(tone, 0xd8c24a, map.bilinear(map.downs, gx, gz) * (1f - map.bilinear(map.calm, gx, gz)));
                tone = mix(tone, 0x58c4d6, map.bilinear(map.glacial, gx, gz));
                tone = mix(tone, 0xc0392b, map.bilinear(map.volcanic, gx, gz));
                color = land ? mix(tone, 0xffffff, 0.45 * map.bilinear(map.calm, gx, gz)) : SEA;
            }
            default -> color = land
                    ? ramp(LAND_RAMP, Math.pow(h / world.settings.relief(), 0.62))
                    : ramp(SEA_RAMP, -h / world.settings.oceanDepth);
        }

        final double reach = Math.max(map.cell, step) / map.cell;
        final double east = map.bilinear(map.height, gx + reach, gz) - map.bilinear(map.height, gx - reach, gz);
        final double south = map.bilinear(map.height, gx, gz + reach) - map.bilinear(map.height, gx, gz - reach);
        final double run = 2.0 * reach * map.cell;
        color = shade(color, light(east / run, south / run, land ? 1.0 : 0.25));

        if (layer.equals("terrain") && land) {
            final double q = map.bilinear(map.discharge, gx, gz);
            if (q > 40000.0) {
                color = mix(color, 0x2f6fb5, Noise.clamp((Math.log10(q) - 4.6) / 2.2, 0.25, 1.0));
            }

            final int cell = map.index((int) Noise.clamp(Math.round(gx), 0, map.size - 1),
                    (int) Noise.clamp(Math.round(gz), 0, map.size - 1));
            final int lake = world.rivers.lakeAt(cell);
            if (lake != 0) {
                final float[] fields = new float[6];
                world.rivers.lake(lake - 1, fields);
                if (h < fields[2] + fields[3]) {
                    color = 0x3f86c4;
                }
            }
        }

        return color;
    }

    static double light(final double gx, final double gz, final double strength) {
        final double nx = -gx * 1.6;
        final double nz = -gz * 1.6;
        final double length = Math.sqrt(nx * nx + nz * nz + 1.0);
        final double dot = (nx * -0.55 + nz * -0.55 + 0.63) / length;

        return 1.0 + strength * (Noise.clamp(dot, 0.0, 1.0) / 0.63 - 1.0) * 0.85;
    }

    static int ramp(final int[] colors, final double value) {
        final double scaled = Noise.clamp(value, 0.0, 1.0) * (colors.length - 1);
        final int index = Math.min(colors.length - 2, (int) scaled);

        return mix(colors[index], colors[index + 1], scaled - index);
    }

    static int mix(final int a, final int b, final double t) {
        final int r = (int) Noise.lerp((a >> 16) & 255, (b >> 16) & 255, t);
        final int g = (int) Noise.lerp((a >> 8) & 255, (b >> 8) & 255, t);
        final int bl = (int) Noise.lerp(a & 255, b & 255, t);

        return (r << 16) | (g << 8) | bl;
    }

    static int shade(final int color, final double brightness) {
        final int r = (int) Noise.clamp(((color >> 16) & 255) * brightness, 0.0, 255.0);
        final int g = (int) Noise.clamp(((color >> 8) & 255) * brightness, 0.0, 255.0);
        final int b = (int) Noise.clamp((color & 255) * brightness, 0.0, 255.0);

        return (r << 16) | (g << 8) | b;
    }
}
