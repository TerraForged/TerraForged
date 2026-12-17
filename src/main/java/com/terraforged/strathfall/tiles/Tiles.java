package com.terraforged.strathfall.tiles;

import com.terraforged.strathfall.world.Settings;

import java.util.Arrays;

/**
 * An endless world cut into square tiles of {@link Settings#worldSize} blocks, each simulated on its own.
 * Prototype of how the tiles are made to agree with their neighbours.
 */
public final class Tiles {
    /** Coarsest level simulated: cells eight times the map's own. */
    public static final int TOP = 3;

    /** What an endless world has to hold fixed that a finite one measures off itself. */
    public static final class Calibration {
        /** Simulated height only the top few cells in a thousand exceed, and that of the tallest. */
        public double highest;
        public double summit;
        /** Raw rain figures of land, sorted: where a figure falls among them is its rank. */
        public float[] rain;

        public double rank(final double raw) {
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
        final Raw raw = new Raw(tx, tz);
        Grid parent = null;
        Object lattice = null;

        for (int level = TOP; level >= 0; level--) {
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
            spent[level * 2] += made - start;
            spent[level * 2 + 1] += System.nanoTime() - made;
            raw.levels[level] = grid;
            parent = grid;
        }

        return raw;
    }

    /** Measures the fixed figures off a few tiles simulated the way a finite world is, each on its own measure. */
    public Calibration calibrate(final int[][] tiles) {
        final Calibration result = new Calibration();
        final Raw[] raws = new Raw[tiles.length];
        float[] heights = new float[0];
        int count = 0;

        for (int t = 0; t < tiles.length; t++) {
            raws[t] = nested(tiles[t][0], tiles[t][1], Double.NaN);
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
        for (final Raw raw : raws) {
            final Grid grid = raw.levels[2];
            final float[] wet = erosion.precipitation(grid, blocks(grid, result));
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
        calibration = result;

        return result;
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
        Erosion.limitSlopes(grid);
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

    /** Where tiles come from when a seam needs them. */
    public interface Source {
        Tile tile(int tx, int tz);
    }

    /** A stretch of seam simulated again between the tiles it joins: its window in blocks, with its water. */
    public static final class Piece {
        public final Grid grid;
        public final float[] rain;
        public final float[] discharge;
        /** Nodes the tiles send water in by that could not be given a way down. */
        public int stranded;
        /** The seam's heights as simulated, before they were turned into blocks. */
        public float[] raw;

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
    private float blend(final Source source, final int i, final int j, final Field field) {
        final int bx = Math.floorDiv(i + size / 2, size);
        final int bz = Math.floorDiv(j + size / 2, size);
        final double sx = share(i - bx * size);
        final double sz = share(j - bz * size);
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
    private double share(final int past) {
        final double t = (past + 0.5 + seam - Erosion.RING) / (2.0 * (seam - Erosion.RING));

        return Math.max(0.0, Math.min(1.0, t));
    }

    /** The tile that has most say at a cell. */
    private Tile owner(final Source source, final int i, final int j) {
        return source.tile(Math.floorDiv(i, size), Math.floorDiv(j, size));
    }

    /**
     * The seam where four tiles meet at the lattice corner {@code bx, bz}, made after the four seams that run
     * into it and pinned to their ends, so it needs them: the western seams of the tiles above and below the
     * corner and the northern seams of the tiles left and right of it, in any order.
     */
    public Piece corner(final Source source, final int bx, final int bz, final Piece... seams) {
        return piece(source, bx * size - seam - Erosion.RING, bz * size - seam - Erosion.RING,
                (seam + Erosion.RING) * 2, (seam + Erosion.RING) * 2, true, true, seams);
    }

    /**
     * The seam along the western border of tile {@code tx, tz}, between the corners at its ends. Its long sides
     * are pinned to the two tiles; its ends are left free, and the corners are fitted to them afterwards.
     */
    public Piece west(final Source source, final int tx, final int tz) {
        return piece(source, tx * size - seam, tz * size + seam, seam * 2, size - seam * 2, true, false);
    }

    /** The seam along the northern border of tile {@code tx, tz}. */
    public Piece north(final Source source, final int tx, final int tz) {
        return piece(source, tx * size + seam, tz * size - seam, size - seam * 2, seam * 2, false, true);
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
        final Grid grid = new Grid(0, i0, j0, nx, nz, erosion.cell(0));
        final float[] area = new float[nx * nz];
        final float[] blocks = new float[nx * nz];
        final float[] rain = new float[nx * nz];
        final float[] water = new float[nx * nz];
        final boolean[] entry = new boolean[nx * nz];
        final boolean[] laid = new boolean[nx * nz];

        for (int j = 0; j < nz; j++) {
            for (int i = 0; i < nx; i++) {
                final int index = j * nx + i;
                final int gi = i0 + i;
                final int gj = j0 + j;
                final Tile owner = owner(source, gi, gj);
                grid.ocean[index] = owner.grid.ocean[(gj - owner.grid.j0) * owner.grid.nx + gi - owner.grid.i0];
                grid.coast[index] = blend(source, gi, gj, (tile, at) -> tile.grid.coast[at]);
                rain[index] = blend(source, gi, gj, (tile, at) -> tile.rain[at]);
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

                    if (made != null) {
                        final int at = made.index(gi, gj);
                        grid.h[index] = made.raw[at];
                        area[index] = made.grid.area[at];
                        blocks[index] = made.grid.h[at];
                        water[index] = made.discharge[at];
                        // Its water has a way down within that seam, unless the seam had it leave by this node.
                        laid[index] = made.grid.rcv[at] >= 0;
                        continue;
                    }

                    area[index] = blend(source, gi, gj, (tile, at) -> tile.grid.area[at]);
                    blocks[index] = blend(source, gi, gj, (tile, at) -> tile.grid.h[at]);
                    water[index] = blend(source, gi, gj, (tile, at) -> tile.discharge[at]);

                }
            }
        }

        // Each ring node is followed down the drainage of the tile it belongs to. If that leads into the seam's
        // inside, water comes in there: by this node if it is the last before the inside, by one below it
        // otherwise. If it leads away from the seam, or to the sea, water can leave by this node.
        final boolean[] exit = new boolean[nx * nz];
        for (int j = 0; j < nz; j++) {
            for (int i = 0; i < nx; i++) {
                final int index = j * nx + i;
                if (!grid.pin[index]) continue;

                if (laid[index]) {
                    exit[index] = true;
                    continue;
                }

                final Grid own = owner(source, i0 + i, j0 + j).grid;
                int at = (j0 + j - own.j0) * own.nx + i0 + i - own.i0;
                for (int step = 0; step < 256; step++) {
                    final int receiver = own.rcv[at];
                    if (receiver < 0 || own.ocean[receiver]) {
                        exit[index] = true;
                        break;
                    }

                    final int ri = receiver % own.nx + own.i0 - i0;
                    final int rj = receiver / own.nx + own.j0 - j0;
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

        grid.exit = exit;
        grid.given = area;
        grid.entry = entry;
        erosion.simulate(grid, heal, dt[0], cal.summit * erosion.tableShare());
        final float[] simulated = grid.h.clone();

        for (int index = 0; index < grid.h.length; index++) {
            grid.h[index] = grid.ocean[index] ? 0f
                    : grid.pin[index] ? blocks[index]
                    : (float) erosion.blocks(grid.h[index], grid.coast[index], grid.table[index], cal.highest, cal.summit);
        }

        Erosion.limitSlopes(grid);
        final int stranded = erosion.settle(grid);

        final Piece piece = new Piece(grid, rain, Erosion.discharge(grid, rain, water));
        piece.stranded = stranded;
        piece.raw = simulated;

        return piece;
    }
}
