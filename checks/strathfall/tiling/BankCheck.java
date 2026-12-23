import com.terraforged.strathfall.tiles.Regions;
import com.terraforged.strathfall.world.Settings;
import com.terraforged.strathfall.world.Terrain;
import com.terraforged.strathfall.world.World;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Measures how river banks meet the water, and dumps cross-sections through rivers of several widths:
 * {@code BankCheck <seed> <x0> <z0> <size> <sections.txt> [rob] [at=<sections.txt>] [dump=<fields.bin>]}. {@code rob}
 * takes the options of Rob's endless test world; {@code at} cuts the sections of an earlier dump again; {@code dump}
 * writes every column's ground and water for {@code BankCheck diff <a.bin> <b.bin>}. The bank figure is a dry column's top block less the
 * highest river water beside it: zero is flush with the water, one stands a block proud of it, and below zero
 * lets the water spill. The edge figure is how deep the water is in a river column beside dry ground.
 * {@code BankCheck render <before.txt> <after.txt> <out.png>} draws two dumps side by side.
 */
public final class BankCheck {
    private static final int SCALE = 7;
    private static final int BELOW = 10;
    private static final int ABOVE = 12;
    private static final double[] BINS = {1.0, 2.0, 4.0, 8.0, 16.0, 1e9};

    public static void main(final String[] args) throws Exception {
        if (args[0].equals("render")) {
            render(args[1], args[2], args[3]);
            return;
        }
        if (args[0].equals("diff")) {
            diff(args[1], args[2]);
            return;
        }
        boolean rob = false;
        String at = null;
        String dump = null;
        for (int a = 5; a < args.length; a++) {
            if (args[a].equals("rob")) rob = true;
            if (args[a].startsWith("at=")) at = args[a].substring(3);
            if (args[a].startsWith("dump=")) dump = args[a].substring(5);
        }

        final int seed = Integer.parseInt(args[0]);
        final int x0 = Integer.parseInt(args[1]);
        final int z0 = Integer.parseInt(args[2]);
        final int size = Integer.parseInt(args[3]);
        final Regions regions = new Regions(seed, rob ? robSettings() : TileRender.settings());
        TileRender.calibrate(regions.tiles, seed);
        final Sampler sampler = new Sampler(regions);

        // 1. Sample the area.
        final int n = size * size;
        final int[] ground = new int[n];
        final int[] water = new int[n];
        final boolean[] river = new boolean[n];
        final float[] halfWidth = new float[n];
        final float[] inset = new float[n];
        final float[] flow = new float[n];
        final float[] gradient = new float[n];
        final float[] fall = new float[n];
        final Terrain.Column column = new Terrain.Column();
        for (int dz = 0; dz < size; dz++) {
            for (int dx = 0; dx < size; dx++) {
                sampler.sample(x0 + dx, z0 + dz, column);
                final int i = dz * size + dx;
                ground[i] = column.ground;
                water[i] = column.water;
                river[i] = column.river;
                halfWidth[i] = (float) column.riverHalfWidth;
                inset[i] = (float) column.riverInset;
                flow[i] = (float) column.flow;
                gradient[i] = (float) column.riverGradient;
                fall[i] = (float) column.fall;
            }
        }

        if (dump != null) {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                    new FileOutputStream(dump)))) {
                out.writeInt(x0);
                out.writeInt(z0);
                out.writeInt(size);
                for (int i = 0; i < n; i++) {
                    out.writeInt(ground[i]);
                    out.writeInt(water[i]);
                    out.writeBoolean(river[i]);
                }
            }
        }

        // 2. Banks and edges.
        final long[] bank = new long[6];
        final long[] edge = new long[5];
        final long[][] bankByWidth = new long[BINS.length][3];
        for (int z = 1; z < size - 1; z++) {
            for (int x = 1; x < size - 1; x++) {
                final int i = z * size + x;
                final int[] near = {i - 1, i + 1, i - size, i + size};
                if (water[i] == Terrain.NO_WATER) {
                    int highest = Integer.MIN_VALUE;
                    float width = 0f;
                    for (final int j : near) {
                        if (river[j] && water[j] > highest) {
                            highest = water[j];
                            width = halfWidth[j];
                        }
                    }
                    if (highest == Integer.MIN_VALUE) continue;
                    final int d = ground[i] - highest;
                    bank[d < 0 ? 0 : Math.min(5, d + 1)]++;
                    final int bin = bin(width);
                    bankByWidth[bin][d < 0 ? 0 : Math.min(2, d + 1)]++;
                } else if (river[i]) {
                    boolean dry = false;
                    for (final int j : near) dry |= water[j] == Terrain.NO_WATER;
                    if (!dry) continue;
                    edge[Math.min(4, water[i] - ground[i])]++;
                }
            }
        }

        final long banks = bank[0] + bank[1] + bank[2] + bank[3] + bank[4] + bank[5];
        final long edges = edge[1] + edge[2] + edge[3] + edge[4];
        System.out.printf("bank columns %d: spill %.2f%%, flush %.1f%%, +1 %.1f%%, +2 %.1f%%, +3 %.1f%%, +4 or more %.1f%%%n",
                banks, pct(bank[0], banks), pct(bank[1], banks), pct(bank[2], banks), pct(bank[3], banks),
                pct(bank[4], banks), pct(bank[5], banks));
        for (int b = 0; b < BINS.length; b++) {
            final long total = bankByWidth[b][0] + bankByWidth[b][1] + bankByWidth[b][2];
            System.out.printf("  half width < %-5s %7d banks: spill %.2f%%, flush %.1f%%, +1 or more %.1f%%%n",
                    BINS[b] > 1e8 ? "any" : String.valueOf(BINS[b]), total, pct(bankByWidth[b][0], total),
                    pct(bankByWidth[b][1], total), pct(bankByWidth[b][2], total));
        }
        System.out.printf("edge water columns %d: 1 deep %.1f%%, 2 deep %.1f%%, 3 deep %.1f%%, 4 or more %.1f%%%n",
                edges, pct(edge[1], edges), pct(edge[2], edges), pct(edge[3], edges), pct(edge[4], edges));

        // 3. Sections: the first centreline column in each width class, square across the river's axis, or the
        // places an earlier dump cut them.
        if (at != null) {
            try (PrintWriter out = new PrintWriter(args[4])) {
                for (final String earlier : lines(at)) {
                    final String[] parts = earlier.split(" ");
                    final int x = Integer.parseInt(parts[0]);
                    final int z = Integer.parseInt(parts[1]);
                    final boolean alongX = parts[2].equals("z");
                    final int span = (parts.length - 6) / 2;
                    sampler.sample(x, z, column);
                    final StringBuilder line = new StringBuilder();
                    line.append(parts[0]).append(' ').append(parts[1]).append(' ').append(parts[2]).append(' ')
                            .append(parts[3]).append(' ').append(column.water == Terrain.NO_WATER ? parts[4] : column.water);
                    for (int o = -span; o <= span; o++) {
                        sampler.sample(x + (alongX ? 0 : o), z + (alongX ? o : 0), column);
                        line.append(' ').append(column.ground).append(',').append(column.water);
                    }
                    out.println(line);
                }
            }
            return;
        }
        try (PrintWriter out = new PrintWriter(args[4])) {
            final List<int[]> taken = new ArrayList<>();
            // Width classes, then the steepest reaches, then the brinks and feet of falls.
            for (int b = 0; b < BINS.length + 1; b++) {
                int found = 0;
                for (int z = 64; z < size - 64 && found < 2; z += 7) {
                    for (int x = 64; x < size - 64 && found < 2; x += 7) {
                        final int i = z * size + x;
                        if (!river[i] || inset[i] < halfWidth[i] - (b < BINS.length ? 0.7 : 1.5)) continue;
                        if (b < BINS.length - 1 ? bin(halfWidth[i]) != b
                                : b == BINS.length - 1 ? gradient[i] < 0.12f || fall[i] > 0f : fall[i] <= 0f) continue;
                        if (b < BINS.length && Math.abs(Math.cos(flow[i])) > 0.93 == Math.abs(Math.sin(flow[i])) > 0.93) continue;
                        boolean far = true;
                        for (final int[] t : taken) far &= Math.hypot(t[0] - x, t[1] - z) > 600;
                        if (!far) continue;
                        taken.add(new int[] {x, z});
                        found++;

                        final boolean alongX = Math.abs(Math.cos(flow[i])) > Math.abs(Math.sin(flow[i]));
                        final int span = (int) Math.ceil(halfWidth[i]) + 14;
                        final StringBuilder line = new StringBuilder();
                        line.append(x0 + x).append(' ').append(z0 + z).append(' ').append(alongX ? 'z' : 'x')
                                .append(' ').append(String.format("%.1f", halfWidth[i])).append(' ').append(water[i]);
                        for (int o = -span; o <= span; o++) {
                            sampler.sample(x0 + x + (alongX ? 0 : o), z0 + z + (alongX ? o : 0), column);
                            line.append(' ').append(column.ground).append(',').append(column.water);
                        }
                        out.println(line);
                    }
                }
            }
        }
    }

    /** The options of Rob's endless test world, mapped as StrathfallOptions maps them, but without caves. */
    private static Settings robSettings() {
        final Settings settings = TileRender.settings();
        settings.worldSize = 8192;
        settings.mapResolution = 8192 / 16;
        settings.landFraction = 0.55;
        settings.continentScale = 1.0;
        settings.seaLevel = 62;
        settings.bottom = -64;
        settings.baseHeight = 30;
        settings.oceanDepth = 60;
        settings.maxHeight = Math.max(62 + 30 + 32, Math.min(480 - 24, 62 + 300));
        settings.plateauHeight = 60;
        settings.hillHeight = 40;
        settings.plainHills = 15;
        settings.plainHillShare = 0.6;
        settings.hillShare = 0.65;
        settings.volcanoHeight = 100;
        settings.tidalReach = 14.0;
        settings.temperatureNorth = -9.0;
        settings.temperatureSouth = 31.0;
        settings.climateWander = 9.0;
        settings.forestCover = 0.9;
        return settings;
    }

    /** Counts the columns whose ground or water differs between two dumps of the same area. */
    private static void diff(final String a, final String b) throws Exception {
        try (DataInputStream one = new DataInputStream(new BufferedInputStream(new FileInputStream(a)));
             DataInputStream two = new DataInputStream(new BufferedInputStream(new FileInputStream(b)))) {
            final int x0 = one.readInt();
            final int z0 = one.readInt();
            final int size = one.readInt();
            two.readInt();
            two.readInt();
            two.readInt();
            final int n = size * size;
            final int[] g1 = new int[n], w1 = new int[n], g2 = new int[n], w2 = new int[n];
            final boolean[] r1 = new boolean[n];
            for (int i = 0; i < n; i++) {
                g1[i] = one.readInt();
                w1[i] = one.readInt();
                r1[i] = one.readBoolean();
                g2[i] = two.readInt();
                w2[i] = two.readInt();
                two.readBoolean();
            }

            // Distance from each column to the nearest river water before, out to 64 blocks, by repeated spreading.
            final int[] near = new int[n];
            Arrays.fill(near, 99);
            for (int i = 0; i < n; i++) if (r1[i]) near[i] = 0;
            for (int pass = 0; pass < 64; pass++) {
                for (int z = 1; z < size - 1; z++) {
                    for (int x = 1; x < size - 1; x++) {
                        final int i = z * size + x;
                        near[i] = Math.min(near[i], 1 + Math.min(Math.min(near[i - 1], near[i + 1]), Math.min(near[i - size], near[i + size])));
                    }
                }
            }

            long changed = 0, flooded = 0, drained = 0, raised = 0, lowered = 0, far = 0;
            final TreeMap<Integer, Long> byDistance = new TreeMap<>();
            for (int i = 0; i < n; i++) {
                if (g1[i] == g2[i] && w1[i] == w2[i]) continue;
                changed++;
                if (w1[i] == Terrain.NO_WATER && w2[i] != Terrain.NO_WATER) {
                    flooded++;
                    System.out.printf("  flooded at %d %d: ground %d to %d, water %d%n", x0 + i % size, z0 + i / size, g1[i], g2[i], w2[i]);
                }
                if (w1[i] != Terrain.NO_WATER && w2[i] == Terrain.NO_WATER) drained++;
                if (g2[i] > g1[i]) raised++;
                if (g2[i] < g1[i]) lowered++;
                if (near[i] > 48) far++;
                byDistance.merge(Math.min(near[i], 64), 1L, Long::sum);
            }
            System.out.printf("columns %d, changed %d: flooded %d, drained %d, ground raised %d, lowered %d, more than 48 from a river %d%n",
                    n, changed, flooded, drained, raised, lowered, far);
            System.out.println("changed by distance from river water: " + byDistance);
        }
    }

    private static int bin(final double halfWidth) {
        int b = 0;
        while (halfWidth >= BINS[b]) b++;
        return b;
    }

    private static double pct(final long part, final long total) {
        return total == 0 ? 0.0 : 100.0 * part / total;
    }

    private static void render(final String before, final String after, final String out) throws Exception {
        final List<String> a = lines(before);
        final List<String> b = lines(after);
        int widest = 0;
        for (final String line : a) widest = Math.max(widest, line.split(" ").length - 5);
        final int panelW = widest * SCALE + 20;
        final int panelH = (BELOW + ABOVE) * SCALE + 26;
        final BufferedImage image = new BufferedImage(panelW * 2, panelH * a.size() + 24, BufferedImage.TYPE_INT_RGB);
        final Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        g.setColor(Color.BLACK);
        g.drawString("before", 10, 17);
        g.drawString("after", panelW + 10, 17);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        for (int row = 0; row < a.size(); row++) {
            panel(g, a.get(row), 0, 24 + row * panelH);
            if (row < b.size()) panel(g, b.get(row), panelW, 24 + row * panelH);
        }
        TileRender.write(image, out);
    }

    private static void panel(final Graphics2D g, final String line, final int left, final int top) {
        final String[] parts = line.split(" ");
        final int level = Integer.parseInt(parts[4]);
        g.setColor(Color.DARK_GRAY);
        g.drawString("x " + parts[0] + " z " + parts[1] + ", across " + parts[2] + ", half width " + parts[3]
                + ", water y " + level, left + 10, top + 14);
        final int base = top + 20;
        for (int c = 5; c < parts.length; c++) {
            final String[] gw = parts[c].split(",");
            final int ground = Integer.parseInt(gw[0]);
            final int water = Integer.parseInt(gw[1]);
            final int px = left + 10 + (c - 5) * SCALE;
            for (int y = level + ABOVE - 1; y >= level - BELOW; y--) {
                final int py = base + (level + ABOVE - 1 - y) * SCALE;
                final Color color;
                if (y <= ground) {
                    color = y == ground ? new Color(96, 160, 64) : new Color(134, 96, 67);
                } else if (water != Terrain.NO_WATER && y <= water) {
                    color = new Color(64, 110, 230);
                } else {
                    color = y == level ? new Color(225, 232, 248) : new Color(245, 245, 245);
                }
                g.setColor(color);
                g.fillRect(px, py, SCALE, SCALE);
                g.setColor(new Color(0, 0, 0, 30));
                g.drawRect(px, py, SCALE, SCALE);
            }
        }
    }

    private static List<String> lines(final String file) throws Exception {
        final List<String> lines = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new FileReader(file))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                if (!line.isBlank()) lines.add(line);
            }
        }
        return lines;
    }

    /** Keeps one world per window, as building one is slow. */
    private static final class Sampler {
        private final Regions regions;
        private final Map<Long, World> worlds = new HashMap<>();

        Sampler(final Regions regions) {
            this.regions = regions;
        }

        void sample(final int x, final int z, final Terrain.Column out) {
            final int wx = regions.windowOf(x);
            final int wz = regions.windowOf(z);
            final World world = worlds.computeIfAbsent(((long) wx << 32) ^ (wz & 0xffffffffL), key -> regions.window(wx, wz));
            world.terrain.sample(x, z, out);
        }
    }
}
