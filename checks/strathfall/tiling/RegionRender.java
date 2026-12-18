import com.terraforged.strathfall.tiles.Regions;
import com.terraforged.strathfall.world.Settings;
import com.terraforged.strathfall.world.Terrain;
import com.terraforged.strathfall.world.World;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.stream.IntStream;

/**
 * Paints block columns of an endless world as the generator would read them, window by window:
 * {@code RegionRender <out.png> <seed> <westBlock> <northBlock> <windowsAcross> [blocksPerPixel]}. Red ticks in
 * the frame mark window borders. Also compares every column along the borders as each of the two windows that
 * hold it (one in its core, one in its margin) makes it.
 */
public final class RegionRender {
    private static final int[] LAND = {0x6f9a5a, 0x8fae62, 0xb9bd76, 0xb09a68, 0x94785a, 0x8a7f78, 0xb9b6b2, 0xf4f4f4};

    private static final int[] RAIN = {0xd8b46a, 0xe6dc9a, 0xa8d08a, 0x4fa77a, 0x2a7a8c, 0x23407c};

    public static void main(final String[] args) throws Exception {
        final String out = args[0];
        final int seed = Integer.parseInt(args[1]);
        final int west = Integer.parseInt(args[2]);
        final int north = Integer.parseInt(args[3]);
        final int across = Integer.parseInt(args[4]);
        final int per = args.length > 5 ? Integer.parseInt(args[5]) : 4;

        final Settings settings = TileRender.settings();
        final Regions regions = new Regions(seed, settings);
        TileRender.calibrate(regions.tiles, seed);

        final int wx0 = regions.windowOf(west);
        final int wz0 = regions.windowOf(north);
        final World[] worlds = new World[across * across];
        long mapTime = 0;
        long worldTime = 0;
        for (int z = 0; z < across; z++) {
            for (int x = 0; x < across; x++) {
                final long start = System.nanoTime();
                final var map = regions.map(wx0 + x, wz0 + z);
                final long middle = System.nanoTime();
                worlds[z * across + x] = World.window(seed, regions.tiles.erosion.tectonics, regions.tiles.erosion.geology, map);
                mapTime += middle - start;
                worldTime += System.nanoTime() - middle;
            }
        }
        System.out.printf("%d windows of %d blocks: ground %d ms each (tiles, seams and patches included), rivers and terrain %d ms each%n",
                across * across, regions.blocks, mapTime / 1_000_000 / (across * across), worldTime / 1_000_000 / (across * across));

        // Rivers that lose their water from one node to the next: more than half of it gone, on land.
        int links = 0;
        int broken = 0;
        for (final World world : worlds) {
            final var map = world.map;
            for (int index = 0; index < map.receiver.length; index++) {
                final int receiver = map.receiver[index];
                final int i = index % map.size;
                final int j = index / map.size;
                final boolean core = i >= Regions.MARGIN && j >= Regions.MARGIN && i < map.size - Regions.MARGIN && j < map.size - Regions.MARGIN;
                if (!core || receiver < 0 || !map.isLand(index) || !map.isLand(receiver) || map.discharge[index] < 60000f) continue;

                links++;
                if (map.discharge[receiver] < map.discharge[index] * 0.5f) {
                    broken++;
                    if (Boolean.getBoolean("where")) {
                        System.out.printf("  water lost at %.0f, %.0f: %.0f to %.0f%n", map.positionX(i), map.positionZ(j), map.discharge[index], map.discharge[receiver]);
                    }
                }
            }
        }
        System.out.printf("river links (over 60,000 of water) %d, losing more than half their water %d%n", links, broken);

        // -Dcrop=centreX,centreZ,span paints only that square of the windows, in blocks.
        final String crop = System.getProperty("crop");
        final int ox = wx0 * regions.blocks;
        final int oz = wz0 * regions.blocks;
        final int span = crop == null ? across * regions.blocks : Integer.parseInt(crop.split(",")[2]);
        final int pixels = span / per;
        final float[] ground = new float[pixels * pixels];
        final byte[] wet = new byte[pixels * pixels];
        final boolean[] frozen = new boolean[pixels * pixels];
        final int x0 = crop == null ? ox : Integer.parseInt(crop.split(",")[0]) - span / 2;
        final int z0 = crop == null ? oz : Integer.parseInt(crop.split(",")[1]) - span / 2;
        // -Dforce=n reads every column from the nth window, to see what it makes of its margin.
        final int force = Integer.getInteger("force", -1);
        // -Dlayer=moisture or precipitation tints the land by that field of the windows' maps.
        final String layer = System.getProperty("layer");
        final float[] soak = new float[pixels * pixels];
        IntStream.range(0, pixels).parallel().forEach(py -> {
            final Terrain.Column column = new Terrain.Column();
            for (int px = 0; px < pixels; px++) {
                final int x = x0 + px * per;
                final int z = z0 + py * per;
                final World world = force >= 0 ? worlds[force] : worlds[((z - oz) / regions.blocks) * across + (x - ox) / regions.blocks];
                world.terrain.sample(x, z, column);
                ground[py * pixels + px] = (float) column.surface;
                if (layer != null) {
                    final var map = world.map;
                    final float[] field = layer.equals("moisture") ? map.moisture : map.precipitation;
                    soak[py * pixels + px] = map.bilinear(field, map.gridX(x), map.gridZ(z));
                }
                wet[py * pixels + px] = (byte) (column.water > column.ground ? (column.river ? 2 : column.lake ? 3 : 1) : 0);
                frozen[py * pixels + px] = column.ice > 0.0;
            }
        });

        final int sea = settings.seaLevel;
        final BufferedImage image = new BufferedImage(pixels + 16, pixels + 16, BufferedImage.TYPE_INT_RGB);
        for (int py = 0; py < pixels + 16; py++) {
            for (int px = 0; px < pixels + 16; px++) {
                image.setRGB(px, py, 0xffffff);
            }
        }
        for (int py = 0; py < pixels; py++) {
            for (int px = 0; px < pixels; px++) {
                final int index = py * pixels + px;
                final float h = ground[index];
                final float left = ground[py * pixels + Math.max(0, px - 1)];
                final float up = ground[Math.max(0, py - 1) * pixels + px];
                final double shade = Math.max(0.35, Math.min(1.35, 1.0 + ((h - left) + (h - up)) * 0.55 / per));
                int colour;
                if (wet[index] == 1) {
                    final double depth = Math.min(1.0, (sea - h) / 40.0);
                    colour = mix(0x8fc7d6, 0x13325c, depth);
                    // -Dsea=true shades the sea floor as relief, over the whole of its depth.
                    if (System.getProperty("sea") != null) {
                        final double deep = Math.min(1.0, (sea - h) / (settings.oceanDepth * 1.3));
                        colour = shade(mix(0x9fd4dc, 0x0b1838, Math.pow(deep, 0.8)), Math.max(0.55, Math.min(1.5, 1.0 + (shade - 1.0) * 2.5)));
                    }
                } else if (wet[index] != 0) {
                    colour = wet[index] == 2 ? 0x2f6fc5 : 0x4f9cc0;
                } else {
                    final double t = Math.max(0.0, Math.min(0.999, (h - sea) / (double) (settings.maxHeight - sea)));
                    final double at = Math.sqrt(t) * (LAND.length - 1);
                    colour = shade(mix(LAND[(int) at], LAND[Math.min(LAND.length - 1, (int) at + 1)], at - (int) at), shade);
                    // Glacier ice shows pale blue.
                    if (frozen[index]) {
                        colour = shade(0xd8ecf4, shade);
                    }
                    if (layer != null) {
                        final double wetness = Math.max(0.0, Math.min(0.999, soak[index] / 1.2)) * (RAIN.length - 1);
                        colour = shade(mix(RAIN[(int) wetness], RAIN[(int) wetness + 1], wetness - (int) wetness), 0.5 + 0.5 * shade);
                    }
                }
                image.setRGB(px + 8, py + 8, colour);
            }
        }
        for (int k = 0; k <= across; k++) {
            for (int axis = 0; axis < 2; axis++) {
                final int at = ((axis == 0 ? ox - x0 : oz - z0) + k * regions.blocks) / per;
                if (at < 0 || at > pixels) continue;

                for (int t = 0; t < 8; t++) {
                    for (int w = -1; w <= 1; w++) {
                        final int p = Math.max(0, Math.min(pixels + 15, at + 8 + w));
                        if (axis == 0) {
                            image.setRGB(p, t, 0xd02020);
                            image.setRGB(p, pixels + 8 + t, 0xd02020);
                        } else {
                            image.setRGB(t, p, 0xd02020);
                            image.setRGB(pixels + 8 + t, p, 0xd02020);
                        }
                    }
                }
            }
        }
        new File(out).getAbsoluteFile().getParentFile().mkdirs();
        ImageIO.write(image, "png", new File(out));
        System.out.println("wrote " + out);

        if (crop != null) return;

        // Each column beside a border, as its own window makes it and as the window across the border does.
        final Terrain.Column own = new Terrain.Column();
        final Terrain.Column other = new Terrain.Column();
        double sum = 0.0;
        double worst = 0.0;
        int count = 0;
        int rivers = 0;
        int riversAgree = 0;
        int over = 0;
        int icy = 0;
        int icyAgree = 0;
        for (int z = 0; z < across; z++) {
            for (int x = 0; x + 1 < across; x++) {
                for (int side = 0; side < 2; side++) {
                    final boolean flip = side == 1;
                    for (int b = 0; b < regions.blocks; b++) {
                        for (int d = 0; d < 2; d++) {
                            // side 0: the border between windows x and x+1 in row z; side 1: the same, transposed.
                            final int along = (flip ? x0 : z0) + (flip ? z : z) * regions.blocks + b;
                            final int cross = (flip ? z0 : x0) + (x + 1) * regions.blocks - 1 + d;
                            final int bx = flip ? along : cross;
                            final int bz = flip ? cross : along;
                            final World a = flip ? worlds[(x + d) * across + z] : worlds[z * across + x + d];
                            final World c = flip ? worlds[(x + 1 - d) * across + z] : worlds[z * across + x + 1 - d];
                            a.terrain.sample(bx, bz, own);
                            c.terrain.sample(bx, bz, other);
                            final double difference = Math.abs(own.surface - other.surface);
                            sum += difference;
                            worst = Math.max(worst, difference);
                            over += difference > 1.0 ? 1 : 0;
                            if (difference > 1.0 && Boolean.getBoolean("where") && over % 20 == 0) {
                                System.out.printf("  %d,%d: %.1f against %.1f, lake %b/%b river %b/%b water %d/%d%n", bx, bz, own.surface, other.surface,
                                        own.lake, other.lake, own.river, other.river, own.water, other.water);
                            }
                            count++;
                            if (own.ice > 0.0 || other.ice > 0.0) {
                                icy++;
                                icyAgree += Math.abs(own.ice - other.ice) <= 1.0 ? 1 : 0;
                            }
                            if (own.river || other.river) {
                                rivers++;
                                riversAgree += own.river && other.river ? 1 : 0;
                            }
                        }
                    }
                }
            }
        }
        System.out.printf("columns beside window borders, own window against the neighbour's margin: %d columns, mean difference %.3f blocks, max %.1f, %d over one block; river columns %d, in both %d; glacier columns %d, same ice within a block %d%n",
                count, sum / Math.max(1, count), worst, over, rivers, riversAgree, icy, icyAgree);
    }

    private static int mix(final int a, final int b, final double t) {
        final int r = (int) (((a >> 16) & 255) + ((((b >> 16) & 255) - ((a >> 16) & 255)) * t));
        final int g = (int) (((a >> 8) & 255) + ((((b >> 8) & 255) - ((a >> 8) & 255)) * t));
        final int bl = (int) ((a & 255) + (((b & 255) - (a & 255)) * t));
        return (r << 16) | (g << 8) | bl;
    }

    private static int shade(final int colour, final double by) {
        final int r = (int) Math.min(255, ((colour >> 16) & 255) * by);
        final int g = (int) Math.min(255, ((colour >> 8) & 255) * by);
        final int b = (int) Math.min(255, (colour & 255) * by);
        return (r << 16) | (g << 8) | b;
    }
}
