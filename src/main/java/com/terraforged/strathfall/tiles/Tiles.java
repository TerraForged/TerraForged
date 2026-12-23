package com.terraforged.strathfall.tiles;

import com.terraforged.strathfall.world.*;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

/**
 * An endless world cut into square tiles of {@link Settings#worldSize} blocks, each simulated on its own.
 * Prototype of how the tiles are made to agree with their neighbours.
 */
public final class Tiles {
    /** Coarsest level simulated: cells eight times the map's own. */
    public static final int TOP = 3;
    /** Tiles or patches simulated side by side: half the cores, and no more than eight. */
    private static final int BUILDERS = Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() / 2));
    /**
     * Threads of their own: a pool worker waiting on the simulation's parallel streams could take up another place's
     * work, and the game's workers may all be waiting for the window these are building.
     */
    private static final ExecutorService WORKERS = workers();

    /** What an endless world has to hold fixed that a finite one measures off itself. */
    public static final class Calibration {
        /** Simulated height only the top few cells in a thousand exceed, and that of the tallest. */
        public double highest;
        public double summit;
        /** Raw rain figures of land, sorted: where a figure falls among them is its rank. */
        public float[] rain;
        /** Spread rain figures of land, sorted, for ranking moisture the same way. */
        public float[] moist;

        public double rank(final double raw) {
            return rank(rain, raw);
        }

        public static double rank(final float[] rain, final double raw) {
            final int position = Arrays.binarySearch(rain, (float) raw);
            final int at = position < 0 ? -position - 1 : position;
            if (at <= 0) return 0.0;
            if (at >= rain.length) return 1.0;

            final double t = (raw - rain[at - 1]) / Math.max(1e-9, rain[at] - rain[at - 1]);

            return (at - 1 + Math.min(1.0, Math.max(0.0, t))) / (rain.length - 1);
        }
    }

    /** The windows of one tile at each level, in simulation units, before they are finished. */
    public static final class Raw {
        public final int tx;
        public final int tz;
        public final Grid[] levels = new Grid[TOP + 1];

        Raw(final int tx, final int tz) {
            this.tx = tx;
            this.tz = tz;
        }
    }

    /** A finished tile: its level 0 window in blocks above the sea, margin included, with its water. */
    public static final class Tile {
        public final int tx;
        public final int tz;
        /** Cells across the tile itself, and across the margin on each side of it. */
        public final int size;
        public final int margin;
        public final Grid grid;
        public final float[] rain;
        public final float[] discharge;
        /** The window's heights as simulated, before they were turned into blocks, and the level above them. */
        public float[] raw;
        public Grid parent;
        /** For a tile simulated to level 1 only: its ground in blocks, every node with a way down. */
        public Grid floor;
        public long millis;

        Tile(final int tx, final int tz, final int size, final int margin, final Grid grid, final float[] rain,
             final float[] discharge) {
            this.tx = tx;
            this.tz = tz;
            this.size = size;
            this.margin = margin;
            this.grid = grid;
            this.rain = rain;
            this.discharge = discharge;
        }

        /** Index in the window's fields of a cell of the tile, counted from the tile's own corner. */
        public int index(final int i, final int j) {
            return (j + margin) * grid.nx + i + margin;
        }
    }

    public final Erosion erosion;
    public int size;
    /** Margin simulated round a tile at each level, in blocks, finest level first. */
    public int[] halo = {1024, 2048, 4096, 8192};
    public int[] iterations = {14, 45, 50, 150};
    public double[] dt = {1.5, 2.0, 3.0, 3.0};
    public Calibration calibration;

    public Tiles(final int seed, final Settings settings) {
        this.erosion = new Erosion(seed, settings);
        this.size = settings.mapResolution;
    }

    /** Time spent, in nanoseconds: for each level its set-up then its simulation, and last the finishing. */
    public final long[] spent = new long[TOP * 2 + 3];

    public String timings() {
        final StringBuilder text = new StringBuilder("time in ms:");
        for (int level = TOP; level >= 0; level--) {
            text.append(String.format(" level %d set-up %d simulate %d;", level, spent[level * 2] / 1_000_000,
                    spent[level * 2 + 1] / 1_000_000));
        }

        return text.append(String.format(" finish %d", spent[TOP * 2 + 2] / 1_000_000)).toString();
    }

    /** Margin at a level in that level's cells, kept even so windows sit on whole cells of the level above. */
    public int margin(final int level) {
        final int cells = (int) Math.round(halo[level] / erosion.cell(level));

        return cells + (cells & 1);
    }

    /**
     * Simulates a tile from the coarsest level down, each level on a narrower margin and pinned at its edge to
     * the level above. The coarsest has nothing above it and lets its water out at its edge as if to sea.
     */
    public Raw nested(final int tx, final int tz, final double tableTop) {
        return nested(tx, tz, tableTop, 0);
    }

    /** As above, stopping at the level {@code finest}. */
    public Raw nested(final int tx, final int tz, final double tableTop, final int finest) {
        final Raw raw = new Raw(tx, tz);
        Grid parent = null;
        Object lattice = null;

        for (int level = TOP; level >= finest; level--) {
            final int cells = size >> level;
            final int margin = margin(level);
            final long start = System.nanoTime();
            if (level == 2) {
                // The smooth fields are read once, on this level's cells, and the finer levels read between them.
                lattice = erosion.lattice(new Grid(2, tx * cells - margin, tz * cells - margin, cells + margin * 2,
                        cells + margin * 2, erosion.cell(2)));
            }

            final Grid grid = erosion.create(level, tx * cells - margin, tz * cells - margin, cells + margin * 2,
                    cells + margin * 2, parent, parent == null, lattice);
            final long made = System.nanoTime();
            erosion.simulate(grid, iterations[level], dt[level], tableTop);
            synchronized (spent) {
                spent[level * 2] += made - start;
                spent[level * 2 + 1] += System.nanoTime() - made;
            }
            raw.levels[level] = grid;
            parent = grid;
        }

        return raw;
    }

    /** Measures the fixed figures off a few tiles simulated the way a finite world is, each on its own measure. */
    public Calibration calibrate(final int[][] tiles) {
        final Calibration result = new Calibration();
        float[] heights = new float[0];
        int count = 0;

        final var raws = side(tiles, Raw[]::new, tile -> nested(tile[0], tile[1], Double.NaN));

        for (int t = 0; t < tiles.length; t++) {
            final Grid grid = raws[t].levels[0];
            final int margin = margin(0);
            heights = Arrays.copyOf(heights, count + size * size);
            for (int j = 0; j < size; j++) {
                for (int i = 0; i < size; i++) {
                    final int index = (j + margin) * grid.nx + i + margin;
                    if (!grid.ocean[index]) {
                        heights[count++] = grid.h[index];
                    }
                }
            }
        }

        Arrays.sort(heights, 0, count);
        result.summit = heights[count - 1];
        result.highest = heights[(int) ((count - 1) * (1.0 - 0.0015))];

        float[] rain = new float[0];
        int fallen = 0;
        final float[][] wets = new float[raws.length][];
        int at = 0;
        for (final Raw raw : raws) {
            final Grid grid = raw.levels[2];
            final float[] wet = erosion.precipitation(grid, blocks(grid, result));
            wets[at++] = wet;
            final int margin = margin(2);
            final int cells = size >> 2;
            rain = Arrays.copyOf(rain, fallen + cells * cells);
            for (int j = 0; j < cells; j++) {
                for (int i = 0; i < cells; i++) {
                    final int index = (j + margin) * grid.nx + i + margin;
                    if (!grid.ocean[index]) {
                        rain[fallen++] = wet[index];
                    }
                }
            }
        }

        result.rain = Arrays.copyOf(rain, fallen);
        Arrays.sort(result.rain);

        float[] moist = new float[fallen];
        int spreadCount = 0;
        for (int t = 0; t < raws.length; t++) {
            final Grid grid = raws[t].levels[2];
            final float[] spread = erosion.spread(grid, ranked(wets[t], result));
            final int margin = margin(2);
            final int cells = size >> 2;
            for (int j = 0; j < cells; j++) {
                for (int i = 0; i < cells; i++) {
                    final int index = (j + margin) * grid.nx + i + margin;
                    if (!grid.ocean[index]) {
                        moist[spreadCount++] = spread[index];
                    }
                }
            }
        }
        result.moist = Arrays.copyOf(moist, spreadCount);
        Arrays.sort(result.moist);
        calibration = result;

        return result;
    }

    /**
     * Makes one thing for each place, up to {@link #BUILDERS} at once, and gives them back in the same order. If one
     * fails, the rest are waited for before the failure is passed on, since they may still be reading caches the
     * caller goes on to use. Never call it from inside {@code make}: the outer calls could hold every thread the
     * inner ones wait for.
     */
    static <P, T> T[] side(final P[] places, final IntFunction<T[]> array, final Function<P, T> make) {
        return side(places, places.length, array, make);
    }

    static <P, T> T[] side(final ObjectArrayList<P> places, final IntFunction<T[]> array, final Function<P, T> make) {
        return side(places.elements(), places.size(), array, make);
    }

    private static <P, T> T[] side(final P[] places, final int count, final IntFunction<T[]> array, final Function<P, T> make) {
        final var work = new CompletableFuture[count];
        final var results = array.apply(count);

        for (int i = 0; i < count; ++i) {
            final int index = i;
            work[i] = CompletableFuture.runAsync(() -> results[index] = make.apply(places[index]), WORKERS);
        }

        CompletableFuture.allOf(work).join();

        return results;
    }

    /** Threads that go once no window has been built for a while, and are made again when one is. */
    private static ExecutorService workers() {
        final AtomicInteger count = new AtomicInteger();
        final ThreadPoolExecutor pool = new ThreadPoolExecutor(BUILDERS, BUILDERS, 30, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(), task -> {
            final Thread thread = new Thread(task, "TerraForged-Tiles-" + count.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        pool.allowCoreThreadTimeOut(true);

        return pool;
    }

    /**
     * Carves the troughs of vanished glaciers into a tile's level 1 window, as the finite simulation does on its
     * finished map: ice gathers on cold high ground and runs down the drainage, and where enough has gathered it
     * presses a U-shaped cross-section into the ground. It is done here, in simulated heights, so that the finer
     * work and the drainage are made over the troughs. Returns how strongly ice shaped each node.
     */
    private float[] glaciate(final Grid grid) {
        final Calibration cal = calibration;
        final int nx = grid.nx;
        final int count = nx * grid.nz;
        final float[] blocks = blocks(grid, cal);
        final float[] ice = new float[count];
        final float[] shaped = new float[count];
        final float[] temperature = new float[count];
        final Settings climate = erosion.settings.copy();
        climate.climateSpan = climate.worldSize;
        final double relief = climate.relief();
        final float cellArea = (float) (grid.dx * grid.dx);

        erosion.route(grid);
        Erosion.order(grid);

        IntStream.range(0, grid.nz).parallel().forEach(j -> {
            for (int i = 0; i < nx; i++) {
                final int index = j * nx + i;
                if (grid.ocean[index]) continue;

                temperature[index] = (float) Climate.temperature(climate, erosion.seed, grid.x(i), grid.z(j), blocks[index]);
                if (temperature[index] < 2.0 && blocks[index] > relief * 0.2) {
                    ice[index] = cellArea;
                }
            }
        });

        for (int s = grid.stack.length - 1; s >= 0; s--) {
            final int index = grid.stack[s];
            final int receiver = grid.rcv[index];
            if (receiver >= 0 && temperature[index] < 6.0) {
                ice[receiver] += ice[index];
            }
        }

        final float[] carved = blocks.clone();
        final double wall = relief * 0.42;
        for (int index = 0; index < count; index++) {
            if (grid.ocean[index] || ice[index] < 3.0e4 || temperature[index] >= 6.0 || blocks[index] < relief * 0.07) continue;

            final double halfWidth = Noise.clamp(30.0 + 0.09 * Math.sqrt(ice[index]), 36.0, 112.0) / grid.dx;
            final int reach = (int) Math.ceil(halfWidth * 1.15);
            final int i = index % nx;
            final int j = index / nx;
            for (int dj = -reach; dj <= reach; dj++) {
                for (int di = -reach; di <= reach; di++) {
                    if (!grid.holds(i + di, j + dj)) continue;

                    final int neighbour = (j + dj) * nx + i + di;
                    final double across = Math.sqrt(di * di + dj * dj) / halfWidth;
                    if (grid.ocean[neighbour] || grid.pin[neighbour] || across > 1.15) continue;

                    carved[neighbour] = Math.min(carved[neighbour], (float) (blocks[index] + wall * Math.pow(across, 4.5)));
                    shaped[neighbour] = Math.max(shaped[neighbour], (float) (1.0 - Noise.smoothstep(0.8, 1.15, across)));
                }
            }
        }

        IntStream.range(0, count).parallel().forEach(index -> {
            if (carved[index] < blocks[index] - 0.01f) {
                grid.h[index] = (float) erosion.unblocks(carved[index], 0.0, grid.coast[index], grid.table[index],
                        cal.highest, cal.summit);
            }
        });

        return shaped;
    }

    /**
     * Raises the cones of the volcanoes over a tile's level 1 window, in its simulated heights, so that the finer
     * work and the drainage are done over them like any other ground. A cone is built where the finite simulation
     * would build it: where there is room for it under the highest summits. Returns those centred in the tile.
     */
    /** Sets the ground of island volcanoes, cone and shelf, to the heights they are to stand at. */
    private void raiseIslands(final Grid grid) {
        if (grid.isle == null) return;

        final Calibration cal = calibration;
        IntStream.range(0, grid.nz).parallel().forEach(j -> {
            for (int i = 0; i < grid.nx; i++) {
                final int index = j * grid.nx + i;
                if (!grid.isle[index] || grid.ocean[index] || grid.pin[index]) continue;

                // The land field is far below the sea's threshold wherever an island was raised, so any figure
                // under the strait's does for it here.
                final double wanted = erosion.island(grid.x(i), grid.z(j), -1.0);
                if (wanted > 0.0) {
                    grid.h[index] = (float) erosion.unblocks(wanted, grid.h[index], grid.coast[index], grid.table[index],
                            cal.highest, cal.summit);
                }
            }
        });
    }

    private List<MacroMap.Volcano> erupt(final Grid grid, final int tx, final int tz) {
        final Calibration cal = calibration;
        final List<MacroMap.Volcano> built = new ArrayList<>();
        final double ceiling = erosion.settings.summit() - 1.0;
        final double tile = size * erosion.cell(0);

        for (final MacroMap.Volcano site : erosion.sites(grid.x(0), grid.z(0), grid.x(grid.nx - 1), grid.z(grid.nz - 1))) {
            final int ci = (int) Math.floor(site.x() / grid.dx) - grid.i0;
            final int cj = (int) Math.floor(site.z() / grid.dx) - grid.j0;
            if (!grid.holds(ci, cj) || grid.ocean[cj * grid.nx + ci]) continue;

            final int centre = cj * grid.nx + ci;
            final double base = erosion.blocks(grid.h[centre], grid.coast[centre], grid.table[centre], cal.highest, cal.summit);
            final double rise = Math.min(site.rise(), ceiling - base);
            if (rise < Erosion.MIN_CONE) continue;

            final int reach = (int) Math.ceil(site.radius() / grid.dx) + 1;
            for (int j = Math.max(0, cj - reach); j <= Math.min(grid.nz - 1, cj + reach); j++) {
                for (int i = Math.max(0, ci - reach); i <= Math.min(grid.nx - 1, ci + reach); i++) {
                    final int index = j * grid.nx + i;
                    final double distance = erosion.onCone(site, grid.x(i), grid.z(j));
                    if (grid.ocean[index] || grid.pin[index] || distance >= 1.0) continue;

                    final double cone = Math.pow((1.0 - Math.max(distance, Erosion.SUMMIT_SHARE)) / (1.0 - Erosion.SUMMIT_SHARE),
                            Erosion.CONE_POWER);
                    final double footing = base * (1.0 - Noise.smoothstep(Erosion.FOOT_RUN, 1.0, distance));
                    final double wanted = footing + rise * cone;
                    if (wanted > erosion.blocks(grid.h[index], grid.coast[index], grid.table[index], cal.highest, cal.summit)) {
                        grid.h[index] = (float) erosion.unblocks(wanted, grid.h[index], grid.coast[index], grid.table[index],
                                cal.highest, cal.summit);
                    }
                }
            }

            if (Math.floor(site.x() / tile) == tx && Math.floor(site.z() / tile) == tz) {
                built.add(new MacroMap.Volcano(site.x(), site.z(), site.radius(), rise, false, site.active(), site.seed(),
                        base + rise, site.radius() * Erosion.SUMMIT_SHARE));
            }
        }

        return built;
    }

    private float[] ranked(final float[] wet, final Calibration cal) {
        final float[] rain = new float[wet.length];
        for (int index = 0; index < wet.length; index++) {
            rain[index] = (float) erosion.ranked(cal.rank(wet[index]));
        }

        return rain;
    }

    /** Moisture on a tile's rain grid: its ranked rain spread, then ranked again onto the rain's own shares. */
    private float[] moisture(final Grid grid, final float[] wet, final Calibration cal) {
        final float[] spread = erosion.spread(grid, ranked(wet, cal));
        if (cal.moist == null || cal.moist.length == 0) return spread;

        for (int index = 0; index < spread.length; index++) {
            spread[index] = (float) erosion.ranked(Calibration.rank(cal.moist, spread[index]));
        }

        return spread;
    }

    private float[] blocks(final Grid grid, final Calibration cal) {
        final float[] blocks = new float[grid.h.length];
        for (int index = 0; index < blocks.length; index++) {
            blocks[index] = grid.ocean[index] ? 0f
                    : (float) erosion.blocks(grid.h[index], grid.coast[index], grid.table[index], cal.highest, cal.summit);
        }

        return blocks;
    }

    /** A tile simulated on its own nested windows and finished, with nothing shared with its neighbours. */
    public Tile alone(final int tx, final int tz) {
        final long start = System.nanoTime();
        final Raw raw = nested(tx, tz, calibration.summit * erosion.tableShare());
        final long simulated = System.nanoTime();
        final Tile tile = finish(raw);
        spent[TOP * 2 + 2] += System.nanoTime() - simulated;
        tile.millis = (System.nanoTime() - start) / 1_000_000;

        return tile;
    }

    /** Heights to blocks, slopes relaxed, drainage settled, rain and rivers laid on. */
    public Tile finish(final Raw raw) {
        final Calibration cal = calibration;
        final Grid coarse = raw.levels[2];
        final float[] wet = erosion.precipitation(coarse, blocks(coarse, cal));

        final Grid grid = raw.levels[0];
        final float[] simulated = grid.h.clone();
        erosion.rescale(grid, cal.highest, cal.summit);
        Erosion.limitSlopes(grid, erosion.settings.steepness);
        erosion.settle(grid);

        final float[] rain = new float[grid.h.length];
        for (int j = 0; j < grid.nz; j++) {
            for (int i = 0; i < grid.nx; i++) {
                final double fallen = coarse.sample(wet, (grid.i0 + i + 0.5) * 0.25 - 0.5, (grid.j0 + j + 0.5) * 0.25 - 0.5);
                rain[j * grid.nx + i] = (float) erosion.ranked(cal.rank(fallen));
            }
        }

        final Tile tile = new Tile(raw.tx, raw.tz, size, margin(0), grid, rain, Erosion.discharge(grid, rain));
        tile.raw = simulated;
        tile.parent = raw.levels[1];

        return tile;
    }

    /** Cells across a patch of the finest level. */
    public int patch = 128;

    /** A tile simulated down to the level above the finest only, for {@link #patch} to finish piece by piece. */
    public static final class Coarse {
        public final int tx;
        public final int tz;
        /** The tile's window at level 1, in simulation units. */
        public Grid grid;
        /** Raw rain on the window at level 2. */
        public Grid rainGrid;
        public float[] wet;
        /** Moisture on the same grid, ranked; heat has not dried it yet. */
        public float[] moist;
        /** How strongly ice shaped each node of {@link #grid}, in [0, 1]. */
        public float[] glacial;
        /** The volcanoes built with their centres in this tile. */
        public List<MacroMap.Volcano> volcanoes = List.of();
        /** The seamount chains that start in this tile and the canyons that head in it. */
        public MacroBuilder.SeaPlan sea = MacroBuilder.SeaPlan.NONE;
        /** The window in blocks, every node with a way down. */
        public Grid floor;
        public long millis;

        Coarse(final int tx, final int tz) {
            this.tx = tx;
            this.tz = tz;
        }
    }

    public Coarse coarse(final int tx, final int tz) {
        final long start = System.nanoTime();
        final Raw raw = nested(tx, tz, calibration.summit * erosion.tableShare(), 1);
        final Coarse coarse = new Coarse(tx, tz);
        coarse.grid = raw.levels[1];
        coarse.glacial = glaciate(coarse.grid);
        coarse.volcanoes = erupt(coarse.grid, tx, tz);
        raiseIslands(coarse.grid);
        coarse.floor = erosion.floor(coarse.grid, calibration.highest, calibration.summit);
        coarse.rainGrid = raw.levels[2];
        coarse.wet = erosion.precipitation(raw.levels[2], blocks(raw.levels[2], calibration));
        coarse.moist = moisture(raw.levels[2], coarse.wet, calibration);
        coarse.sea = sea(coarse);
        coarse.millis = (System.nanoTime() - start) / 1_000_000;

        return coarse;
    }

    /**
     * The tile's seamounts and canyons, planned on its level 1 as it stands before any seam is made. A canyon
     * heads off a river mouth of this level, which the finer ground may move a little.
     */
    private MacroBuilder.SeaPlan sea(final Coarse coarse) {
        final Grid grid = coarse.floor;
        final Grid rainGrid = coarse.rainGrid;
        final float[] rain = new float[grid.h.length];
        for (int j = 0; j < grid.nz; j++) {
            for (int i = 0; i < grid.nx; i++) {
                final double fallen = rainGrid.sample(coarse.wet, (grid.i0 + i + 0.5) * 0.5 - 0.5, (grid.j0 + j + 0.5) * 0.5 - 0.5);
                rain[j * grid.nx + i] = (float) erosion.ranked(calibration.rank(fallen));
            }
        }

        final double tile = size * erosion.cell(0);

        final List<MacroMap.Volcano> islands = erosion.islands(grid.x(0), grid.z(0), grid.x(grid.nx - 1), grid.z(grid.nz - 1));

        return MacroBuilder.planSea(erosion.seed, erosion.settings, erosion.tectonics, grid.nx, grid.dx,
                (grid.i0 + grid.nx * 0.5) * grid.dx, (grid.j0 + grid.nz * 0.5) * grid.dx, tile,
                Noise.hash(erosion.seed + 505, coarse.tx, coarse.tz), grid.ocean, coarse.grid.coast,
                Erosion.discharge(grid, rain), islands,
                erosion.trenches(grid.x(0), grid.z(0), grid.x(grid.nx - 1), grid.z(grid.nz - 1)));
    }

    /**
     * One patch of a tile's finest level, made when it is wanted: {@link #patch} cells square, with no margin.
     * It starts from the tile's level 1 and its ring is pinned to it, so neighbouring patches, which pin their
     * rings to the same ground, meet exactly without either needing the other.
     */
    public Piece patch(final Coarse coarse, final int px, final int pz) {
        return patch(coarse.grid, coarse.floor, coarse, px, pz);
    }

    /** The ground at level 1 of a whole world: tiles simulated that far, and the seams made between them. */
    public interface World {
        Coarse coarse(int tx, int tz);

        Piece west(int tx, int tz);

        Piece north(int tx, int tz);

        Piece corner(int bx, int bz);
    }

    /** A tile simulated to level 1, in the form seams are made from. */
    public Tile joinable(final Coarse coarse) {
        final Tile tile = new Tile(coarse.tx, coarse.tz, size >> 1, margin(1), coarse.grid, null, null);
        tile.raw = coarse.grid.h;
        tile.floor = coarse.floor;

        return tile;
    }

    /**
     * A patch of the finest level anywhere in a world, over tile or seam. The level 1 ground under it and three
     * cells round it is gathered from whichever tile or seam holds each cell, so a patch well inside a tile needs
     * that tile alone, and one near a border needs the tiles across it too.
     */
    public Piece patch(final World world, final int px, final int pz) {
        final int cells = patch >> 1;
        final int i0 = px * cells - 3;
        final int j0 = pz * cells - 3;
        final int n = cells + 6;
        final Grid parent = new Grid(1, i0, j0, n, n, erosion.cell(1));
        final Grid floor = new Grid(1, i0, j0, n, n, erosion.cell(1));
        final Coarse home = world.coarse(Math.floorDiv(px * patch, size), Math.floorDiv(pz * patch, size));

        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                final int gi = i0 + i;
                final int gj = j0 + j;
                final Object source = source(world, gi, gj);
                final Grid from = source instanceof Piece piece ? piece.grid : ((Coarse) source).grid;
                final Grid under = source instanceof Piece piece ? piece.floor : ((Coarse) source).floor;

                final int at = (gj - from.j0) * from.nx + gi - from.i0;
                final int index = j * n + i;
                parent.h[index] = from.h[at];
                parent.ocean[index] = from.ocean[at];
                parent.coast[index] = from.coast[at];
                parent.area[index] = from.area[at];
                parent.rcv[index] = local(from, from.rcv[at], parent);
                floor.h[index] = under.h[at];
                floor.ocean[index] = under.ocean[at];
                floor.rcv[index] = local(under, under.rcv[at], floor);
            }
        }

        // Where tile and seam meet, a tile's own drainage may point at ground the seam has since changed, so the
        // floor is routed again as gathered. Three cells of margin make that the same for every patch that reads
        // a cell: a ring node looks one cell out, that cell's donors lie two out, and their routing needs three.
        erosion.route(floor);

        return patch(parent, floor, home, px, pz);
    }

    /** The tile or seam that holds a cell of level 1 for the patches: a seam within its width of a border, else the tile. */
    private Object source(final World world, final int gi, final int gj) {
        final int unit = size >> 1;
        final int band = seam >> 1;
        final int bx = Math.floorDiv(gi + unit / 2, unit);
        final int bz = Math.floorDiv(gj + unit / 2, unit);
        final boolean nearX = gi - bx * unit >= -band && gi - bx * unit < band;
        final boolean nearZ = gj - bz * unit >= -band && gj - bz * unit < band;
        if (nearX && nearZ) return world.corner(bx, bz);
        if (nearX) return world.west(bx, Math.floorDiv(gj, unit));
        if (nearZ) return world.north(Math.floorDiv(gi, unit), bz);

        return world.coarse(Math.floorDiv(gi, unit), Math.floorDiv(gj, unit));
    }

    /**
     * Asks a world for every tile and seam a patch will read, in the order the patch asks for them, so that they
     * are made now and the patch itself only reads them.
     */
    public void gather(final World world, final int px, final int pz) {
        final int cells = patch >> 1;
        final int i0 = px * cells - 3;
        final int j0 = pz * cells - 3;
        final int n = cells + 6;
        world.coarse(Math.floorDiv(px * patch, size), Math.floorDiv(pz * patch, size));
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                source(world, i0 + i, j0 + j);
            }
        }
    }

    /** A receiver of one window as an index into another, or the outlet mark if it lies beyond that one. */
    private static int local(final Grid from, final int receiver, final Grid to) {
        if (receiver < 0) return Erosion.OUTLET;

        final int i = receiver % from.nx + from.i0 - to.i0;
        final int j = receiver / from.nx + from.j0 - to.j0;

        return to.holds(i, j) ? j * to.nx + i : Erosion.OUTLET;
    }

    private Piece patch(final Grid parentGrid, final Grid parentFloor, final Coarse coarse, final int px, final int pz) {
        final Calibration cal = calibration;
        final int n = patch;
        final int i0 = px * n;
        final int j0 = pz * n;
        final Object lattice = erosion.lattice(new Grid(0, i0, j0, n, n, erosion.cell(0)));
        final Grid grid = erosion.create(0, i0, j0, n, n, parentGrid, false, lattice, true);

        // The ring, one node wide, and the ring nodes of the neighbouring patches just beyond it, as they will
        // be when finished. Each of this patch's ring nodes is then one of three things. If a neighbour's node or
        // the sea beside it is lower, water leaves by it. If only a node of its own ring is lower, it drains
        // along the ring. Otherwise its water has to go inside, and a way is cut for it there.
        final int wide = n + 2;
        final float[] frame = new float[wide * wide];
        for (int j = -1; j <= n; j++) {
            for (int i = -1; i <= n; i++) {
                if (i > 0 && j > 0 && i < n - 1 && j < n - 1) continue;

                frame[(j + 1) * wide + i + 1] = erosion.frozen(parentFloor, lattice, i0 + i, j0 + j);
            }
        }

        grid.entry = new boolean[n * n];
        grid.exit = new boolean[n * n];
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (!grid.pin[index]) continue;

                final float h = frame[(j + 1) * wide + i + 1];
                boolean leaves = false;
                boolean along = false;
                for (int dj = -1; dj <= 1; dj++) {
                    for (int di = -1; di <= 1; di++) {
                        final int ni = i + di;
                        final int nj = j + dj;
                        final boolean beyond = ni < 0 || nj < 0 || ni >= n || nj >= n;
                        final boolean ring = beyond || ni == 0 || nj == 0 || ni == n - 1 || nj == n - 1;
                        if (!ring || (di == 0 && dj == 0)) continue;

                        final float other = Math.max(0f, frame[(nj + 1) * wide + ni + 1]);
                        if (other < h) {
                            leaves |= beyond || frame[(nj + 1) * wide + ni + 1] < 0f;
                            along = true;
                        }
                    }
                }

                grid.exit[index] = leaves;
                grid.entry[index] = !leaves && !along;
            }
        }

        erosion.simulate(grid, iterations[0], dt[0], cal.summit * erosion.tableShare());
        final float[] simulated = grid.h.clone();
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                grid.h[index] = grid.ocean[index] ? 0f
                        : grid.pin[index] ? frame[(j + 1) * wide + i + 1]
                        : (float) erosion.blocks(grid.h[index], grid.coast[index], grid.table[index], cal.highest, cal.summit);
            }
        }

        Erosion.limitSlopes(grid, erosion.settings.steepness);
        final int stranded = erosion.settle(grid);

        final float[] rain = new float[grid.h.length];
        final float[] moisture = new float[grid.h.length];
        for (int j = 0; j < grid.nz; j++) {
            for (int i = 0; i < grid.nx; i++) {
                final double fallen = coarse.rainGrid.sample(coarse.wet, (grid.i0 + i + 0.5) * 0.25 - 0.5,
                        (grid.j0 + j + 0.5) * 0.25 - 0.5);
                rain[j * grid.nx + i] = (float) erosion.ranked(cal.rank(fallen));
                moisture[j * grid.nx + i] = (float) coarse.rainGrid.sample(coarse.moist, (grid.i0 + i + 0.5) * 0.25 - 0.5,
                        (grid.j0 + j + 0.5) * 0.25 - 0.5);
            }
        }

        final Piece piece = new Piece(grid, rain, Erosion.discharge(grid, rain));
        piece.moisture = moisture;

        final Settings climate = erosion.settings.copy();
        climate.climateSpan = climate.worldSize;
        piece.warmth = new float[n * n];
        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (grid.ocean[index]) continue;

                final double temperature = Climate.temperature(climate, erosion.seed, grid.x(i), grid.z(j), grid.h[index]);
                piece.warmth[index] = (float) Glaciers.warmth(climate, temperature, grid.h[index]);
            }
        });
        piece.outI = new int[0];
        piece.ice = ice(new Piece[] {null, null, null, null, piece, null, null, null, null}, new float[9][]);

        // Where each ring node with no way down inside sends its water: the steepest way down to the frozen
        // ground just beyond the ring, unless that is the sea.
        piece.outI = new int[n * n];
        piece.outJ = new int[n * n];
        Arrays.fill(piece.outI, NOWHERE);
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if ((i > 0 && j > 0 && i < n - 1 && j < n - 1) || grid.ocean[index] || grid.rcv[index] >= 0) continue;

                final int bias = Noise.hash(erosion.seed + 311, i0 + i, j0 + j);
                double bestSlope = 0.0;
                for (int k = 0; k < 8; k++) {
                    final int ni = i + Erosion.DX[k];
                    final int nj = j + Erosion.DZ[k];
                    if (ni >= 0 && nj >= 0 && ni < n && nj < n) continue;

                    final float beyond = frame[(nj + 1) * wide + ni + 1];
                    final double drop = grid.h[index] - Math.max(0f, beyond);
                    final double weight = 0.8 + 0.4 * ((bias >>> (k * 4)) & 15) / 15.0;
                    final double slope = drop * weight / ((k & 1) == 0 ? 1.0 : Math.sqrt(2.0));
                    if (slope > bestSlope) {
                        bestSlope = slope;
                        piece.outI[index] = beyond < 0f ? NOWHERE : i0 + ni;
                        piece.outJ[index] = j0 + nj;
                    }
                }
            }
        }

        piece.glacial = new float[grid.h.length];
        for (int j = 0; j < grid.nz; j++) {
            for (int i = 0; i < grid.nx; i++) {
                final double gi = (grid.i0 + i + 0.5) * 0.5 - 0.5;
                final double gj = (grid.j0 + j + 0.5) * 0.5 - 0.5;
                if (coarse.grid.holds((int) Math.floor(gi) - coarse.grid.i0, (int) Math.floor(gj) - coarse.grid.j0)) {
                    piece.glacial[j * grid.nx + i] = (float) coarse.grid.sample(coarse.glacial, gi, gj);
                }
            }
        }
        piece.stranded = stranded;
        piece.raw = simulated;

        return piece;
    }

    /** Where tiles come from when a seam needs them. */
    public interface Source {
        Tile tile(int tx, int tz);
    }

    /** A stretch of seam simulated again between the tiles it joins: its window in blocks, with its water. */
    public static final class Piece {
        public final Grid grid;
        public final float[] rain;
        public final float[] discharge;
        /** For a patch: moisture for what grows, before heat dries it. */
        public float[] moisture;
        /** For a patch: how strongly ice shaped each node. */
        public float[] glacial;
        /** Nodes the tiles send water in by that could not be given a way down. */
        public int stranded;
        /** The seam's heights as simulated, before they were turned into blocks. */
        public float[] raw;
        /** For a seam made at level 1: its ground in blocks, every node with a way down. */
        public Grid floor;
        /**
         * For a patch: where the water of each ring node that has no way down inside the patch goes, as the column
         * and row of a node of a neighbouring patch in the whole lattice; {@link #NOWHERE} for every other node.
         */
        public int[] outI;
        public int[] outJ;
        /** For a patch: how warm each node is for ice (see Glaciers.warmth), and the ice it passes on by itself. */
        public float[] warmth;
        public float[] ice;

        boolean holds(final int gi, final int gj) {
            return gi >= grid.i0 && gj >= grid.j0 && gi < grid.i0 + grid.nx && gj < grid.j0 + grid.nz;
        }

        int index(final int gi, final int gj) {
            return (gj - grid.j0) * grid.nx + gi - grid.i0;
        }

        Piece(final Grid grid, final float[] rain, final float[] discharge) {
            this.grid = grid;
            this.rain = rain;
            this.discharge = discharge;
        }
    }

    public static final int NOWHERE = Integer.MIN_VALUE;

    /**
     * The water of a patch as it truly arrives. A patch on its own counts the water its level 1 says comes in,
     * where that level says it comes in; but the finer ground of the patch upstream may bring its river to the
     * border somewhere else, and the river then stopped dead at the border. Here the patch takes instead what
     * each of its eight neighbours sends over, where they send it: {@code around} holds them row by row, the
     * patch itself in the middle, and {@code sent} the water of each as far as it is known.
     */
    public float[] water(final Piece[] around, final float[][] sent) {
        final Piece piece = around[4];
        final Grid grid = piece.grid;
        final float[] water = new float[grid.h.length];
        final float cellArea = (float) (grid.dx * grid.dx);
        for (int index = 0; index < water.length; index++) {
            water[index] = grid.ocean[index] ? 0f : cellArea * (0.06f + piece.rain[index]);
        }

        for (int k = 0; k < 9; k++) {
            if (k == 4) continue;

            final Piece other = around[k];
            for (int index = 0; index < other.outI.length; index++) {
                if (other.outI[index] == NOWHERE || !piece.holds(other.outI[index], other.outJ[index])) continue;

                water[piece.index(other.outI[index], other.outJ[index])] += sent[k][index];
            }
        }

        for (int s = grid.stack.length - 1; s >= 0; s--) {
            final int index = grid.stack[s];
            final int receiver = grid.rcv[index];
            if (receiver >= 0) {
                water[receiver] += water[index];
            }
        }

        return water;
    }

    /**
     * The ice that flows through each node of a patch in a year, gathered on its cold heights, wasted lower
     * down, and handed across patch borders as {@link #water} is. Neighbours may be null: then none comes in.
     */
    public float[] ice(final Piece[] around, final float[][] sent) {
        final Piece piece = around[4];
        final Grid grid = piece.grid;
        final float[] ice = new float[grid.h.length];
        for (int k = 0; k < 9; k++) {
            final Piece other = around[k];
            if (k == 4 || other == null) continue;

            for (int index = 0; index < other.outI.length; index++) {
                if (sent[k][index] <= 0f || other.outI[index] == NOWHERE || !piece.holds(other.outI[index], other.outJ[index])) continue;

                ice[piece.index(other.outI[index], other.outJ[index])] += sent[k][index];
            }
        }

        for (int s = grid.stack.length - 1; s >= 0; s--) {
            final int index = grid.stack[s];
            if (grid.ocean[index]) continue;

            ice[index] = (float) Glaciers.pass(ice[index], piece.warmth[index], piece.rain[index], grid.dx);
            final int receiver = grid.rcv[index];
            if (receiver >= 0 && !grid.ocean[receiver]) {
                ice[receiver] += ice[index];
            }
        }

        return ice;
    }

    /** Half the width of a seam in cells: the ground this far either side of a border is simulated again. */
    public int seam = 32;

    private interface Field {
        float at(Tile tile, int index);
    }

    /**
     * A value at a cell of the world, read from the tiles that have simulated it. Away from the borders that is
     * the one tile the cell lies in. Across a seam it passes evenly from the tile on one side to the tile on the
     * other, and the outermost nodes of the seam are wholly one tile's.
     */
    /**
     * The level seams are made at. At 0 they join finished tiles. At 1 they join tiles simulated only that far,
     * in simulation units, and the finest level is then made in patches over tiles and seams alike.
     */
    public int seamLevel;

    private int unit() {
        return size >> seamLevel;
    }

    private int band() {
        return seam >> seamLevel;
    }

    private float blend(final Source source, final int i, final int j, final Field field) {
        final int bx = Math.floorDiv(i + unit() / 2, unit());
        final int bz = Math.floorDiv(j + unit() / 2, unit());
        final double sx = share(i - bx * unit(), wander(bx, j, 0));
        final double sz = share(j - bz * unit(), wander(bz, i, 1));
        double sum = 0.0;

        for (int corner = 0; corner < 4; corner++) {
            final double weight = ((corner & 1) == 0 ? 1.0 - sx : sx) * ((corner & 2) == 0 ? 1.0 - sz : sz);
            if (weight <= 0.0) continue;

            final Tile tile = source.tile(bx - 1 + (corner & 1), bz - 1 + (corner >> 1));
            sum += weight * field.at(tile, (j - tile.grid.j0) * tile.grid.nx + i - tile.grid.i0);
        }

        return (float) sum;
    }

    /** Share of the tile beyond a border in the blend at a cell this many cells past it. */
    private double share(final int past, final double wander) {
        final double reach = band() - Erosion.RING;
        final double width = reach * Math.min(1.0, passWidth);
        final double t = (past + 0.5 - wander * (reach - width) + width) / (2.0 * width);

        return Math.max(0.0, Math.min(1.0, t));
    }

    /**
     * The ground passes from one tile to the other over this share of a seam's width, along a line that wanders
     * from side to side of the seam. Where the two tiles' valleys do not line up, the water crosses from one to
     * the other along that line: passed evenly across the whole seam, it ran dead straight down the border.
     */
    public double passWidth = 0.4;
    private static final double WANDER_LENGTH = 700.0;

    /** Where the line lies at a place along a border, from -1 to 1 across the seam: the same for every seam and corner there. */
    private double wander(final int border, final int along, final int axis) {
        if (passWidth >= 1.0) return 0.0;

        final double at = (along + 0.5) * erosion.cell(seamLevel) / WANDER_LENGTH;

        return Math.max(-1.0, Math.min(1.0, 1.6 * Noise.simplex(
                erosion.seed + 7001 + axis * 131, at, border * 37.7)));
    }

    /** The tile that has most say at a cell. */
    private Tile owner(final Source source, final int i, final int j) {
        return source.tile(Math.floorDiv(i, unit()), Math.floorDiv(j, unit()));
    }

    /**
     * The seam where four tiles meet at the lattice corner {@code bx, bz}, made after the four seams that run
     * into it and pinned to their ends, so it needs them: the western seams of the tiles above and below the
     * corner and the northern seams of the tiles left and right of it, in any order.
     */
    public Piece corner(final Source source, final int bx, final int bz, final Piece... seams) {
        return piece(source, bx * unit() - band() - Erosion.RING, bz * unit() - band() - Erosion.RING,
                (band() + Erosion.RING) * 2, (band() + Erosion.RING) * 2, true, true, seams);
    }

    /**
     * The seam along the western border of tile {@code tx, tz}, between the corners at its ends. Its long sides
     * are pinned to the two tiles; its ends are left free, and the corners are fitted to them afterwards.
     */
    public Piece west(final Source source, final int tx, final int tz) {
        return piece(source, tx * unit() - band(), tz * unit() + band(), band() * 2, unit() - band() * 2, true, false);
    }

    /** The seam along the northern border of tile {@code tx, tz}. */
    public Piece north(final Source source, final int tx, final int tz) {
        return piece(source, tx * unit() + band(), tz * unit() - band(), unit() - band() * 2, band() * 2, false, true);
    }

    /** Iterations of the finest level run over a seam to settle the two tiles' ground into one. */
    public int heal = 4;

    /**
     * Makes a seam: the two tiles' simulated ground passed evenly from one to the other, then run for a few more
     * iterations of the finest level so that valleys which did not line up are worn into one. Its outer ring is
     * pinned to the tiles' finished ground, so it meets them exactly. Where a tile drains into the seam through
     * the ring, that water comes in with the catchment the tile counted and is taken on down.
     */
    private Piece piece(final Source source, final int i0, final int j0, final int nx, final int nz,
                        final boolean pinX, final boolean pinZ, final Piece... seams) {
        final Calibration cal = calibration;
        final boolean coarse = seamLevel > 0;
        final Grid grid = new Grid(seamLevel, i0, j0, nx, nz, erosion.cell(seamLevel));
        final float[] area = new float[nx * nz];
        final float[] blocks = new float[nx * nz];
        final float[] rain = new float[nx * nz];
        final float[] water = new float[nx * nz];
        final boolean[] entry = new boolean[nx * nz];
        final boolean[] laid = new boolean[nx * nz];
        final Piece[] lies = new Piece[nx * nz];

        for (int j = 0; j < nz; j++) {
            for (int i = 0; i < nx; i++) {
                final int index = j * nx + i;
                final int gi = i0 + i;
                final int gj = j0 + j;
                final Tile owner = owner(source, gi, gj);
                grid.ocean[index] = owner.grid.ocean[(gj - owner.grid.j0) * owner.grid.nx + gi - owner.grid.i0];
                grid.coast[index] = blend(source, gi, gj, (tile, at) -> tile.grid.coast[at]);
                if (!coarse) {
                    rain[index] = blend(source, gi, gj, (tile, at) -> tile.rain[at]);
                }
            }
        }

        erosion.fields(grid);

        for (int j = 0; j < nz; j++) {
            for (int i = 0; i < nx; i++) {
                final int index = j * nx + i;
                if (grid.ocean[index]) continue;

                final int gi = i0 + i;
                final int gj = j0 + j;
                grid.h[index] = Math.max(0.3f, blend(source, gi, gj, (tile, at) -> tile.raw[at]));
                final boolean ring = (pinX && (i < Erosion.RING || i >= nx - Erosion.RING))
                        || (pinZ && (j < Erosion.RING || j >= nz - Erosion.RING));
                if (ring) {
                    grid.pin[index] = true;

                    // Where the ring lies on a seam already made, it is that seam's ground, and its water has
                    // a way down there, so it can leave by any such node.
                    Piece made = null;
                    for (final Piece candidate : seams) {
                        if (candidate.holds(gi, gj)) {
                            made = candidate;
                        }
                    }

                    lies[index] = made;
                    if (made != null) {
                        final int at = made.index(gi, gj);
                        grid.h[index] = made.raw[at];
                        area[index] = made.grid.area[at];
                        blocks[index] = made.grid.h[at];
                        water[index] = coarse ? 0f : made.discharge[at];
                        // Its water has a way down within that seam, unless the seam had it leave by this node.
                        laid[index] = made.grid.rcv[at] >= 0;
                        continue;
                    }

                    area[index] = blend(source, gi, gj, (tile, at) -> tile.grid.area[at]);
                    blocks[index] = blend(source, gi, gj, (tile, at) -> tile.grid.h[at]);
                    if (!coarse) {
                        water[index] = blend(source, gi, gj, (tile, at) -> tile.discharge[at]);
                    }

                }
            }
        }

        final boolean[] exit = new boolean[nx * nz];
        ways(grid, source, laid, exit, entry, false);

        grid.exit = exit;
        grid.given = area;
        grid.entry = entry;
        erosion.simulate(grid, heal, dt[seamLevel], cal.summit * erosion.tableShare());
        final float[] simulated = grid.h.clone();
        if (coarse) {
            // Left in simulation units: the patches made over it turn their own ground into blocks.
            final Piece piece = new Piece(grid, null, null);
            piece.stranded = erosion.settle(grid);
            piece.raw = grid.h;

            // The same ground in blocks, pinned to the tiles' own and given ways down in the same manner.
            final Grid floor = new Grid(seamLevel, i0, j0, nx, nz, erosion.cell(seamLevel));
            final boolean[] set = new boolean[nx * nz];
            floor.entry = new boolean[nx * nz];
            floor.exit = new boolean[nx * nz];
            for (int j = 0; j < nz; j++) {
                for (int i = 0; i < nx; i++) {
                    final int index = j * nx + i;
                    floor.ocean[index] = grid.ocean[index];
                    floor.pin[index] = grid.pin[index];
                    if (grid.ocean[index]) continue;

                    if (!grid.pin[index]) {
                        floor.h[index] = (float) erosion.blocks(grid.h[index], grid.coast[index], grid.table[index],
                                cal.highest, cal.summit);
                    } else if (lies[index] != null) {
                        final int at = lies[index].index(i0 + i, j0 + j);
                        floor.h[index] = lies[index].floor.h[at];
                        set[index] = lies[index].floor.rcv[at] >= 0;
                    } else {
                        floor.h[index] = blend(source, i0 + i, j0 + j, (tile, at) -> tile.floor.h[at]);
                    }
                }
            }

            ways(floor, source, set, floor.exit, floor.entry, true);
            piece.stranded += erosion.settle(floor);
            piece.floor = floor;

            return piece;
        }

        for (int index = 0; index < grid.h.length; index++) {
            grid.h[index] = grid.ocean[index] ? 0f
                    : grid.pin[index] ? blocks[index]
                    : (float) erosion.blocks(grid.h[index], grid.coast[index], grid.table[index], cal.highest, cal.summit);
        }

        Erosion.limitSlopes(grid, erosion.settings.steepness);
        final int stranded = erosion.settle(grid);

        final Piece piece = new Piece(grid, rain, Erosion.discharge(grid, rain, water));
        piece.stranded = stranded;
        piece.raw = simulated;

        return piece;
    }

    /**
     * Follows each ring node of a seam down the drainage of the tile it belongs to. If that leads into the
     * seam's inside, water comes in there: by this node if it is the last before the inside, by one below it
     * otherwise. If it leads away from the seam, or to the sea, water can leave by this node, as it can by a node
     * that lies on a seam already made and has its way down there.
     */
    private void ways(final Grid grid, final Source source, final boolean[] laid, final boolean[] exit,
                      final boolean[] entry, final boolean floor) {
        final int nx = grid.nx;
        final int nz = grid.nz;
        for (int j = 0; j < nz; j++) {
            for (int i = 0; i < nx; i++) {
                final int index = j * nx + i;
                if (!grid.pin[index]) continue;

                if (laid[index]) {
                    exit[index] = true;
                    continue;
                }

                final Tile owner = owner(source, grid.i0 + i, grid.j0 + j);
                final Grid own = floor ? owner.floor : owner.grid;
                int at = (grid.j0 + j - own.j0) * own.nx + grid.i0 + i - own.i0;
                for (int step = 0; step < 256; step++) {
                    final int receiver = own.rcv[at];
                    if (receiver < 0 || own.ocean[receiver]) {
                        exit[index] = true;
                        break;
                    }

                    final int ri = receiver % own.nx + own.i0 - grid.i0;
                    final int rj = receiver / own.nx + own.j0 - grid.j0;
                    if (ri < 0 || rj < 0 || ri >= nx || rj >= nz) {
                        exit[index] = true;
                        break;
                    }

                    if (!grid.pin[rj * nx + ri]) {
                        entry[index] = step == 0 && !grid.ocean[rj * nx + ri];
                        break;
                    }

                    at = receiver;
                }
            }
        }
    }
}
