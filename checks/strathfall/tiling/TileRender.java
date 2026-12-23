import com.terraforged.strathfall.tiles.Erosion;
import com.terraforged.strathfall.tiles.Grid;
import com.terraforged.strathfall.tiles.Tiles;
import com.terraforged.strathfall.world.Noise;
import com.terraforged.strathfall.world.Settings;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Plan of a block of adjacent tiles of an endless world, and how well they meet:
 * {@code TileRender <out.png> <seed> <tileX> <tileZ> <tilesAcross> <mode> [cellsPerPixel]}.
 * Mode {@code alone} simulates every tile on its own nested windows and lays the tiles side by side.
 */
public final class TileRender {
    static final int[] LAND_RAMP = {0x6f9a5a, 0x8fae62, 0xb9bd76, 0xb09a68, 0x94785a, 0x8a7f78, 0xb9b6b2, 0xf4f4f4};
    static final int[] SEA_RAMP = {0x8fc7d6, 0x4f9cc0, 0x2f6fa5, 0x1d4a80, 0x13325c};
    static final int[] RAIN_RAMP = {0xd8b46a, 0xe6dc9a, 0xa8d08a, 0x4fa77a, 0x2a7a8c, 0x23407c};
    static final int SEA = 0x1d2f4a;
    static final double RIVER = 40000.0;

    public static void main(final String[] args) throws Exception {
        final String out = args[0];
        final int seed = Integer.parseInt(args[1]);
        final int tx0 = Integer.parseInt(args[2]);
        final int tz0 = Integer.parseInt(args[3]);
        final int across = Integer.parseInt(args[4]);
        final String mode = args.length > 5 ? args[5] : "alone";
        final int per = args.length > 6 ? Integer.parseInt(args[6]) : 2;

        final Settings settings = settings();
        final Tiles tiles = new Tiles(seed, settings);
        configure(tiles);

        if (mode.equals("land")) {
            // Land and sea alone, with no simulation: quick to look at while the land field is tuned.
            final int pixels = 1024;
            final double span = across * (double) settings.worldSize;
            final int[] image = new int[pixels * pixels];
            int land = 0;
            for (int py = 0; py < pixels; py++) {
                for (int px = 0; px < pixels; px++) {
                    final double x = tx0 * (double) settings.worldSize + (px + 0.5) * span / pixels;
                    final double z = tz0 * (double) settings.worldSize + (py + 0.5) * span / pixels;
                    final double margin = tiles.erosion.tectonics.landness(x, z) - tiles.erosion.seaThreshold;
                    image[py * pixels + px] = margin >= 0.0 ? 0x8fae62 : ramp(SEA_RAMP, 0.25 - margin * 2.5);
                    land += margin >= 0.0 ? 1 : 0;
                }
            }
            System.out.printf("land %.1f%% of this plan%n", 100.0 * land / (pixels * pixels));
            write(frame(image, pixels, pixels, pixels / (double) across, across), out);
            return;
        }

        calibrate(tiles, seed);

        if (mode.equals("patches")) {
            patches(tiles, seed, tx0, tz0, across, per, settings, out);
            return;
        }

        final Tiles.Tile[][] built = new Tiles.Tile[across][across];
        long total = 0;
        for (int z = 0; z < across; z++) {
            for (int x = 0; x < across; x++) {
                built[z][x] = tiles.alone(tx0 + x, tz0 + z);
                total += built[z][x].millis;
                System.out.printf("tile %d,%d in %d ms%n", tx0 + x, tz0 + z, built[z][x].millis);
            }
        }
        System.out.printf("mean %d ms a tile on %d cores%n", total / (across * across), Runtime.getRuntime().availableProcessors());

        System.out.println(tiles.timings());
        System.out.printf("phases in ms: fill %d route %d order %d erode %d settle %d%n", Erosion.PHASE[0] / 1_000_000,
                Erosion.PHASE[1] / 1_000_000, Erosion.PHASE[2] / 1_000_000, Erosion.PHASE[3] / 1_000_000, Erosion.PHASE[4] / 1_000_000);
        seams(built, across);

        final Plan plan = new Plan(built, across, seed, tx0, tz0);
        plan.check("tiles alone");
        plan.paint(per, settings, out.replace(".png", "-alone.png"));
        plan.zoom(settings, out.replace(".png", "-alone-zoom.png"));

        if (mode.equals("stitched")) {
            final Tiles.Source source = (tx, tz) -> built[tz - tz0][tx - tx0];
            final long start = System.nanoTime();
            int pieces = 0;
            int stranded = 0;
            final Tiles.Piece[][] west = new Tiles.Piece[across][across];
            final Tiles.Piece[][] north = new Tiles.Piece[across][across];
            for (int z = 0; z < across; z++) {
                for (int x = 0; x < across; x++) {
                    if (x > 0) {
                        west[z][x] = tiles.west(source, tx0 + x, tz0 + z);
                        stranded += plan.lay(west[z][x]);
                        pieces++;
                    }
                    if (z > 0) {
                        north[z][x] = tiles.north(source, tx0 + x, tz0 + z);
                        stranded += plan.lay(north[z][x]);
                        pieces++;
                    }
                }
            }
            for (int z = 1; z < across; z++) {
                for (int x = 1; x < across; x++) {
                    stranded += plan.lay(tiles.corner(source, tx0 + x, tz0 + z, west[z - 1][x], west[z][x],
                            north[z][x - 1], north[z][x]));
                    pieces++;
                }
            }
            System.out.printf("%d seam pieces in %d ms, %d entries with no way down%n", pieces, (System.nanoTime() - start) / 1_000_000, stranded);

            plan.check("stitched");
            plan.paint(per, settings, out.replace(".png", "-stitched.png"));
            plan.zoom(settings, out.replace(".png", "-stitched-zoom.png"));
        }
    }

    /** Tiles simulated to level 1 only, then finished patch by patch as a player nearby would have them. */
    static void patches(final Tiles tiles, final int seed, final int tx0, final int tz0, final int across, final int per,
                        final Settings settings, final String out) throws Exception {
        tiles.patch = Integer.getInteger("patch", tiles.patch);
        final Plan plan = new Plan(tiles.size, across, seed, tx0, tz0, tiles.erosion.cell(0));
        final int each = tiles.size / tiles.patch;
        long coarseTime = 0;
        long patchTime = 0;
        int count = 0;
        int stranded = 0;

        // Tiles and seams are made the first time a patch asks for them, as they would be in a world.
        final Map<String, Object> made = new HashMap<>();
        final long[] time = new long[2];
        final int[] counts = new int[2];
        tiles.seamLevel = 1;
        final Tiles.World[] self = new Tiles.World[1];
        final Tiles.Source source = (tx, tz) -> {
            Object tile = made.get("j" + tx + "," + tz);
            if (tile == null) {
                tile = tiles.joinable(self[0].coarse(tx, tz));
                made.put("j" + tx + "," + tz, tile);
            }
            return (Tiles.Tile) tile;
        };
        final Tiles.World world = new Tiles.World() {
            public Tiles.Coarse coarse(final int tx, final int tz) {
                Object tile = made.get("t" + tx + "," + tz);
                if (tile == null) {
                    tile = tiles.coarse(tx, tz);
                    made.put("t" + tx + "," + tz, tile);
                    time[0] += ((Tiles.Coarse) tile).millis;
                    counts[0]++;
                }
                return (Tiles.Coarse) tile;
            }

            public Tiles.Piece west(final int tx, final int tz) {
                Object piece = made.get("w" + tx + "," + tz);
                if (piece == null) {
                    source.tile(tx - 1, tz);
                    source.tile(tx, tz);
                    final long start = System.nanoTime();
                    piece = tiles.west(source, tx, tz);
                    made.put("w" + tx + "," + tz, piece);
                    time[1] += System.nanoTime() - start;
                    counts[1]++;
                }
                return (Tiles.Piece) piece;
            }

            public Tiles.Piece north(final int tx, final int tz) {
                Object piece = made.get("n" + tx + "," + tz);
                if (piece == null) {
                    source.tile(tx, tz - 1);
                    source.tile(tx, tz);
                    final long start = System.nanoTime();
                    piece = tiles.north(source, tx, tz);
                    made.put("n" + tx + "," + tz, piece);
                    time[1] += System.nanoTime() - start;
                    counts[1]++;
                }
                return (Tiles.Piece) piece;
            }

            public Tiles.Piece corner(final int bx, final int bz) {
                Object piece = made.get("c" + bx + "," + bz);
                if (piece == null) {
                    final Tiles.Piece a = west(bx, bz - 1);
                    final Tiles.Piece b = west(bx, bz);
                    final Tiles.Piece c = north(bx - 1, bz);
                    final Tiles.Piece d = north(bx, bz);
                    final long start = System.nanoTime();
                    piece = tiles.corner(source, bx, bz, a, b, c, d);
                    made.put("c" + bx + "," + bz, piece);
                    time[1] += System.nanoTime() - start;
                    counts[1]++;
                }
                return (Tiles.Piece) piece;
            }
        };
        self[0] = world;

        // Patches within reach of the plan's own edge would pull in tiles beyond it; they are made from their
        // tile alone, and the checks leave that strip out.
        final boolean joined = !Boolean.getBoolean("unjoined");
        for (int z = 0; z < across * each; z++) {
            for (int x = 0; x < across * each; x++) {
                final boolean edge = x == 0 || z == 0 || x == across * each - 1 || z == across * each - 1;
                final long start = System.nanoTime();
                final Tiles.Piece patch = joined && !edge
                        ? tiles.patch(world, tx0 * each + x, tz0 * each + z)
                        : tiles.patch(world.coarse(tx0 + x / each, tz0 + z / each), tx0 * each + x, tz0 * each + z);
                patchTime += System.nanoTime() - start;
                stranded += plan.lay(patch);
                count++;
            }
        }
        patchTime = (patchTime - time[0] * 1_000_000 - time[1]) / 1_000_000;
        coarseTime = time[0];
        int unjoined = 0;
        for (final Object value : made.values()) {
            if (value instanceof Tiles.Piece) {
                unjoined += ((Tiles.Piece) value).stranded;
            }
        }
        System.out.printf("%d seams at level 1: mean %.1f ms, %d entries with no way down%n", counts[1],
                counts[1] == 0 ? 0.0 : time[1] / 1e6 / counts[1], unjoined);

        System.out.printf("tile to level 1: mean %d ms; patch of %d blocks: mean %.1f ms over %d patches; %d entries with no way down%n",
                coarseTime / Math.max(1, counts[0]), (int) (tiles.patch * tiles.erosion.cell(0)), patchTime / (double) count, count, stranded);
        System.out.println(tiles.timings());
        plan.check("patches");
        plan.paint(per, settings, out.replace(".png", "-patches.png"));
        plan.zoom(settings, out.replace(".png", "-patches-zoom.png"));
    }

    /** The tiles laid side by side as one field, for painting and for checks that look across their borders. */
    static final class Plan {
        final int size;
        final int across;
        final int n;
        final int seed;
        final int i0;
        final int j0;
        final double cell;
        final float[] height;
        final float[] coast;
        final float[] rain;
        final boolean[] ocean;
        float[] water;

        Plan(final int size, final int across, final int seed, final int tx0, final int tz0, final double cell) {
            this.size = size;
            this.across = across;
            this.n = across * size;
            this.seed = seed;
            this.i0 = tx0 * size;
            this.j0 = tz0 * size;
            this.cell = cell;
            this.height = new float[n * n];
            this.coast = new float[n * n];
            this.rain = new float[n * n];
            this.ocean = new boolean[n * n];
        }

        Plan(final Tiles.Tile[][] built, final int across, final int seed, final int tx0, final int tz0) {
            this(built[0][0].size, across, seed, tx0, tz0, built[0][0].grid.dx);

            for (int z = 0; z < across; z++) {
                for (int x = 0; x < across; x++) {
                    final Tiles.Tile tile = built[z][x];
                    for (int j = 0; j < size; j++) {
                        for (int i = 0; i < size; i++) {
                            final int from = tile.index(i, j);
                            final int to = (z * size + j) * n + x * size + i;
                            height[to] = tile.grid.h[from];
                            coast[to] = tile.grid.coast[from];
                            rain[to] = tile.rain[from];
                            ocean[to] = tile.grid.ocean[from];
                        }
                    }
                }
            }
        }

        /** Lays a seam over the tiles it joins. */
        int lay(final Tiles.Piece piece) {
            final Grid grid = piece.grid;
            for (int j = 0; j < grid.nz; j++) {
                for (int i = 0; i < grid.nx; i++) {
                    final int x = grid.i0 + i - i0;
                    final int z = grid.j0 + j - j0;
                    if (x < 0 || z < 0 || x >= n || z >= n) continue;

                    final int from = j * grid.nx + i;
                    final int to = z * n + x;
                    height[to] = grid.h[from];
                    coast[to] = grid.coast[from];
                    rain[to] = piece.rain[from];
                    ocean[to] = grid.ocean[from];
                }
            }

            return piece.stranded;
        }

        /**
         * Routes water over the whole plan as one piece of ground and reports what a seam would show up as: land
         * with no way down, the step in height across tile borders against the step between any two neighbouring
         * cells, and how much of the land's water reaches the sea or the plan's edge.
         */
        void check(final String name) {
            final int[] rcv = new int[n * n];
            final int[] pits = new int[1];
            IntStream.range(0, n).parallel().forEach(j -> {
                int stuck = 0;
                for (int i = 0; i < n; i++) {
                    final int index = j * n + i;
                    rcv[index] = -1;
                    if (ocean[index]) continue;

                    final float h = height[index];
                    final int bias = Noise.hash(seed, i0 + i, j0 + j);
                    double bestSlope = 0.0;
                    for (int k = 0; k < 8; k++) {
                        final int ni = i + DX[k];
                        final int nj = j + DZ[k];
                        if (ni < 0 || nj < 0 || ni >= n || nj >= n) continue;

                        final int neighbour = nj * n + ni;
                        final double drop = h - (ocean[neighbour] ? 0f : height[neighbour]);
                        if (drop <= 0.0) continue;

                        final double weight = 0.8 + 0.4 * ((bias >>> (k * 4)) & 15) / 15.0;
                        final double slope = drop * weight / ((k & 1) == 0 ? 1.0 : Math.sqrt(2.0));
                        if (slope > bestSlope) {
                            bestSlope = slope;
                            rcv[index] = neighbour;
                        }
                    }

                    // The corners on the plan's own edge are not made, since they need tiles beyond it.
                    final int ox = Math.floorMod(i + size / 2, size) - size / 2;
                    final int oz = Math.floorMod(j + size / 2, size) - size / 2;
                    final int cx = Math.floorDiv(i + size / 2, size);
                    final int cz = Math.floorDiv(j + size / 2, size);
                    final boolean unmade = Math.abs(ox) <= 36 && Math.abs(oz) <= 36
                            && (cx == 0 || cz == 0 || cx == across || cz == across);
                    if (rcv[index] < 0 && !unmade && i > 1 && j > 1 && i < n - 2 && j < n - 2) {
                        if (Boolean.getBoolean("pits")) {
                            System.out.printf("pit at %d,%d: %d,%d from the nearest borders, height %.2f%n", i, j,
                                    Math.floorMod(i + size / 2, size) - size / 2, Math.floorMod(j + size / 2, size) - size / 2, h);
                        }
                        stuck++;
                    }
                }
                synchronized (pits) {
                    pits[0] += stuck;
                }
            });

            // Water: every cell's rain is passed down to its receiver, highest ground first.
            final int[] sorted = IntStream.range(0, n * n).filter(index -> !ocean[index]).boxed()
                    .sorted((p, q) -> Float.compare(height[q], height[p])).mapToInt(Integer::intValue).toArray();
            water = new float[n * n];
            final float cellArea = (float) (cell * cell);
            for (final int index : sorted) {
                water[index] += cellArea * (0.06f + rain[index]);
            }
            double lost = 0.0;
            double all = 0.0;
            for (final int index : sorted) {
                final int i = index % n;
                final int j = index / n;
                if (rcv[index] >= 0) {
                    water[rcv[index]] += water[index];
                } else if (i > 1 && j > 1 && i < n - 2 && j < n - 2 && !(Math.abs(Math.floorMod(i + size / 2, size) - size / 2) <= 36
                        && Math.abs(Math.floorMod(j + size / 2, size) - size / 2) <= 36
                        && (Math.floorDiv(i + size / 2, size) % across == 0 || Math.floorDiv(j + size / 2, size) % across == 0))) {
                    lost += water[index];
                }
                all += cellArea * (0.06f + rain[index]);
            }

            double seamStep = 0.0;
            int seamCount = 0;
            double anyStep = 0.0;
            int anyCount = 0;
            for (int j = 0; j < n; j++) {
                for (int i = 1; i < n; i++) {
                    final int index = j * n + i;
                    if (ocean[index] || ocean[index - 1]) continue;

                    final double step = Math.abs(height[index] - height[index - 1]);
                    if (i % size == 0) {
                        seamStep += step;
                        seamCount++;
                    } else {
                        anyStep += step;
                        anyCount++;
                    }
                }
            }
            for (int j = 1; j < n; j++) {
                for (int i = 0; i < n; i++) {
                    final int index = j * n + i;
                    if (ocean[index] || ocean[index - n]) continue;

                    final double step = Math.abs(height[index] - height[index - n]);
                    if (j % size == 0) {
                        seamStep += step;
                        seamCount++;
                    } else {
                        anyStep += step;
                        anyCount++;
                    }
                }
            }

            System.out.printf("%s: land cells with no way down %d; water stranded in them %.3f%% of all that falls; "
                            + "mean step across tile borders %.3f blocks against %.3f between any neighbours%n",
                    name, pits[0], all == 0.0 ? 0.0 : 100.0 * lost / all, seamCount == 0 ? 0.0 : seamStep / seamCount,
                    anyCount == 0 ? 0.0 : anyStep / anyCount);
        }

        void paint(final int per, final Settings settings, final String out) throws Exception {
            final int pixels = n / per;
            for (final String layer : new String[] {"terrain", "rain"}) {
                final int[] image = new int[pixels * pixels];
                IntStream.range(0, pixels).parallel().forEach(py -> {
                    for (int px = 0; px < pixels; px++) {
                        image[py * pixels + px] = color(px * per, py * per, per, layer, settings);
                    }
                });

                write(frame(image, pixels, pixels, size / (double) per, across), out.replace(".png", "-" + layer + ".png"));
            }
        }

        /** A close-up at one pixel a cell, enlarged: -Dzoom=centreCellX,centreCellZ,cellsAcross within the plan. */
        void zoom(final Settings settings, final String out) throws Exception {
            final String zoom = System.getProperty("zoom");
            if (zoom == null) return;

            final int[] at = Arrays.stream(zoom.split(",")).mapToInt(Integer::parseInt).toArray();
            final int span = at[2];
            final int scale = Math.max(1, 1024 / span);
            final int[] image = new int[span * scale * span * scale];
            IntStream.range(0, span).parallel().forEach(py -> {
                for (int px = 0; px < span; px++) {
                    final int x = Math.max(0, Math.min(n - 1, at[0] - span / 2 + px));
                    final int z = Math.max(0, Math.min(n - 1, at[1] - span / 2 + py));
                    final int color = color(x, z, 1, "terrain", settings);
                    for (int dy = 0; dy < scale; dy++) {
                        for (int dx = 0; dx < scale; dx++) {
                            image[(py * scale + dy) * span * scale + px * scale + dx] = color;
                        }
                    }
                }
            });

            final BufferedImage result = new BufferedImage(span * scale, span * scale, BufferedImage.TYPE_INT_RGB);
            result.setRGB(0, 0, span * scale, span * scale, image, 0, span * scale);
            write(result, out);
        }

        int color(final int x, final int z, final int per, final String layer, final Settings settings) {
            double h = 0.0;
            double q = 0.0;
            double wet = 0.0;
            double shore = 0.0;
            int sea = 0;
            for (int dj = 0; dj < per; dj++) {
                for (int di = 0; di < per; di++) {
                    final int index = (z + dj) * n + x + di;
                    h += height[index];
                    wet += rain[index];
                    shore += coast[index];
                    q = Math.max(q, water[index]);
                    sea += ocean[index] ? 1 : 0;
                }
            }
            final int block = per * per;
            h /= block;
            final boolean land = sea * 2 < block;
            int color;
            if (!land) {
                color = layer.equals("rain") ? SEA : ramp(SEA_RAMP, shore / block * 0.05 / settings.oceanDepth);
            } else if (layer.equals("rain")) {
                color = ramp(RAIN_RAMP, wet / block / 1.2);
            } else {
                color = ramp(LAND_RAMP, Math.pow(h / settings.relief(), 0.62));
            }

            final int ci = Math.min(n - 1 - per, Math.max(per, x));
            final int cj = Math.min(n - 1 - per, Math.max(per, z));
            final double east = height[cj * n + ci + per] - height[cj * n + ci - per];
            final double south = height[(cj + per) * n + ci] - height[(cj - per) * n + ci];
            final double run = 2.0 * per * cell;
            color = shade(color, light(east / run, south / run, land ? 1.0 : 0.0));

            if (layer.equals("terrain") && land && q > RIVER) {
                color = mix(color, 0x2f6fb5, Noise.clamp((Math.log10(q) - 4.6) / 2.2, 0.25, 1.0));
            }

            return color;
        }
    }

    static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1};
    static final int[] DZ = {0, 1, 1, 1, 0, -1, -1, -1};

    /** Ticks in a white frame mark where tiles meet, so the plan itself is left clean to look for seams in. */
    static BufferedImage frame(final int[] image, final int width, final int height, final double every, final int across) {
        final int frame = 12;
        final BufferedImage result = new BufferedImage(width + frame * 2, height + frame * 2, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < result.getHeight(); y++) {
            for (int x = 0; x < result.getWidth(); x++) {
                result.setRGB(x, y, 0xffffff);
            }
        }
        result.setRGB(frame, frame, width, height, image, 0, width);
        for (int t = 0; t <= across; t++) {
            final int at = frame + (int) Math.min(width - 1, Math.round(t * every));
            for (int d = 0; d < frame; d++) {
                for (int w = -1; w <= 1; w++) {
                    final int p = Math.max(0, Math.min(result.getWidth() - 1, at + w));
                    result.setRGB(p, d, 0xd0202a);
                    result.setRGB(p, result.getHeight() - 1 - d, 0xd0202a);
                    result.setRGB(d, p, 0xd0202a);
                    result.setRGB(result.getWidth() - 1 - d, p, 0xd0202a);
                }
            }
        }

        return result;
    }

    static void write(final BufferedImage image, final String out) throws Exception {
        final File file = new File(out);
        file.getAbsoluteFile().getParentFile().mkdirs();
        ImageIO.write(image, "png", file);
        System.out.println("wrote " + file);
    }

    static Settings settings() {
        final Settings settings = new Settings();
        settings.landFraction = Double.parseDouble(System.getProperty("land", "0.42"));
        settings.seaLevel = 63;
        settings.maxHeight = settings.seaLevel + Integer.getInteger("mountainHeight", 275);
        settings.mountainScale = Double.parseDouble(System.getProperty("mountainScale", "1.0"));
        settings.steepness = Double.parseDouble(System.getProperty("steepness", "0.6"));
        settings.inlandSeaFill = Double.parseDouble(System.getProperty("inlandSeaFill", "4096"));
        settings.bottom = -64;
        // As the game sets them: its own structures and caves stand in for the simulation's.
        settings.minorStructureSpacing = 0;
        settings.structureSpacing = 0;
        settings.settlementSpacing = 0;
        settings.dungeonSpacing = 0;
        settings.caveDensity = 0.0;
        settings.caveEntranceSpacing = 0;

        return settings;
    }

    /** Margins and iterations can be set from system properties, finest level first: -Dhalo=1024,2048,4096,8192. */
    static void configure(final Tiles tiles) {
        final String halo = System.getProperty("halo");
        if (halo != null) {
            tiles.halo = Arrays.stream(halo.split(",")).mapToInt(Integer::parseInt).toArray();
        }

        tiles.size = Integer.getInteger("tileCells", tiles.size);
        tiles.heal = Integer.getInteger("heal", tiles.heal);
        tiles.seam = Integer.getInteger("seam", tiles.seam);

        final String iterations = System.getProperty("iterations");
        if (iterations != null) {
            tiles.iterations = Arrays.stream(iterations.split(",")).mapToInt(Integer::parseInt).toArray();
        }
    }

    /** The fixed figures are measured once for a seed and kept beside the renders. */
    static void calibrate(final Tiles tiles, final int seed) throws Exception {
        final File file = new File(System.getProperty("calibration", "build/tiling") + "/calibration2-" + seed + "-" + tiles.size + ".bin");
        if (file.exists()) {
            try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
                final Tiles.Calibration cal = new Tiles.Calibration();
                cal.highest = in.readDouble();
                cal.summit = in.readDouble();
                cal.rain = new float[in.readInt()];
                for (int i = 0; i < cal.rain.length; i++) {
                    cal.rain[i] = in.readFloat();
                }
                cal.moist = new float[in.readInt()];
                for (int i = 0; i < cal.moist.length; i++) {
                    cal.moist[i] = in.readFloat();
                }
                tiles.calibration = cal;
            }
        } else {
            final long start = System.nanoTime();
            final Tiles.Calibration cal = tiles.calibrate(new int[][] {{0, 0}, {1, 0}, {0, 1}, {1, 1}});
            System.out.printf("calibrated in %d ms%n", (System.nanoTime() - start) / 1_000_000);
            file.getAbsoluteFile().getParentFile().mkdirs();
            try (DataOutputStream data = new DataOutputStream(new FileOutputStream(file))) {
                data.writeDouble(cal.highest);
                data.writeDouble(cal.summit);
                data.writeInt(cal.rain.length);
                for (final float value : cal.rain) {
                    data.writeFloat(value);
                }
                data.writeInt(cal.moist.length);
                for (final float value : cal.moist) {
                    data.writeFloat(value);
                }
            }
        }
        System.out.printf("highest %.2f summit %.2f rain samples %d%n", tiles.calibration.highest,
                tiles.calibration.summit, tiles.calibration.rain.length);
    }

    /**
     * Compares each tile with its eastern and southern neighbour along the border they share: the neighbour's own
     * first line of cells against the same cells in this tile's margin.
     */
    static void seams(final Tiles.Tile[][] built, final int across) {
        for (final int depth : new int[] {0, 16, 40}) {
            final double[] differences = new double[across * across * 2 * built[0][0].size];
            int count = 0;
            int here = 0;
            int there = 0;
            int matched = 0;

            for (int z = 0; z < across; z++) {
                for (int x = 0; x < across; x++) {
                    for (int side = 0; side < 2; side++) {
                        final int nx = x + (side == 0 ? 1 : 0);
                        final int nz = z + (side == 0 ? 0 : 1);
                        if (nx >= across || nz >= across) continue;

                        final Tiles.Tile a = built[z][x];
                        final Tiles.Tile b = built[nz][nx];
                        final int size = a.size;
                        final boolean[] riverA = new boolean[size];
                        final boolean[] riverB = new boolean[size];

                        for (int s = 0; s < size; s++) {
                            final int ia = side == 0 ? a.index(size + depth, s) : a.index(s, size + depth);
                            final int ib = side == 0 ? b.index(depth, s) : b.index(s, depth);
                            if (a.grid.ocean[ia] != b.grid.ocean[ib]) continue;
                            if (a.grid.ocean[ia]) continue;

                            differences[count++] = Math.abs(a.grid.h[ia] - b.grid.h[ib]);
                            riverA[s] = a.discharge[ia] > RIVER;
                            riverB[s] = b.discharge[ib] > RIVER;
                        }

                        for (int s = 0; s < size; s++) {
                            if (riverA[s]) here++;
                            if (!riverB[s]) continue;

                            there++;
                            for (int d = -2; d <= 2; d++) {
                                if (s + d >= 0 && s + d < size && riverA[s + d]) {
                                    matched++;
                                    break;
                                }
                            }
                        }
                    }
                }
            }

            Arrays.sort(differences, 0, count);
            double sum = 0.0;
            for (int i = 0; i < count; i++) {
                sum += differences[i];
            }
            System.out.printf("seam %3d cells in: land cells %d, height difference mean %.2f median %.2f p95 %.2f max %.1f blocks; "
                            + "river cells %d in the tile, %d in its neighbour's margin, %d meet%n",
                    depth, count, count == 0 ? 0.0 : sum / count, count == 0 ? 0.0 : differences[count / 2],
                    count == 0 ? 0.0 : differences[(int) (count * 0.95)], count == 0 ? 0.0 : differences[count - 1],
                    there, here, matched);
        }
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
