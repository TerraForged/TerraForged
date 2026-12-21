package com.terraforged.strathfall.tiles;

import com.terraforged.strathfall.world.MacroBuilder;
import com.terraforged.strathfall.world.MacroMap;
import com.terraforged.strathfall.world.Settings;
import com.terraforged.strathfall.world.World;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An endless world as the generator reads it: windows of the tiled simulation, each with a map, rivers and
 * terrain of its own. A window is {@link #CORE} map cells square with {@link #MARGIN} more on every side, put
 * together from the patches under it. Only the core is meant to be read; the margin is there so that rivers and
 * slopes at the core's edge are worked out from the same ground on both sides of it.
 *
 * <p>All of it is in world coordinates, with tile (0, 0) having its north-west corner at the origin. One caller at a
 * time: the simulation underneath is not safe to share between threads.
 */
public final class Regions {
    /** Cells across the part of a window that is read, and blocks across it. */
    public static final int CORE = 256;
    public static final int MARGIN = 64;
    /** Rivers are graded within squares of this many cells; the margin is two of them. */
    public static final int GRADE = 32;

    private static final int PATCHES = 200;
    /** Coarse tiles and seams kept at the least. A window may read more; see {@link #tilesAcross}. */
    private static final int TILES = 6;
    private static final int SEAMS = 24;
    /** Coarse tiles or patches simulated side by side when a window wants several: half the cores, and no more than eight. */
    private static final int BUILDERS = Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() / 2));

    public final int seed;
    public final Settings settings;
    public final Tiles tiles;
    /** Blocks across the core of a window. */
    public final int blocks;

    private final Map<Long, Tiles.Piece> patches = lru(PATCHES);
    private static final int WATER_PASSES = 3;
    @SuppressWarnings("unchecked")
    private final Map<Long, float[]>[] waters = new Map[WATER_PASSES];
    private static final int ICE_PASSES = 3;
    @SuppressWarnings("unchecked")
    private final Map<Long, float[]>[] iceCaches = new Map[ICE_PASSES];
    private final Map<Long, Tiles.Coarse> coarse;
    private final Map<Long, Tiles.Tile> joinable;
    private final Map<String, Tiles.Piece> seams;
    /** The most coarse tiles a window reads along either side. */
    private final int tilesAcross;
    private final Tiles.World world;
    private boolean calibrated;

    public Regions(final int seed, final Settings settings) {
        this.seed = seed;
        this.settings = settings.copy();
        this.tiles = new Tiles(seed, this.settings);
        this.tiles.seamLevel = 1;
        this.blocks = (int) Math.round(CORE * tiles.erosion.cell(0));

        // A window's patches, with the rings round them that its water and ice come in from, read a square of
        // coarse tiles: 4 by 4 in a world of 8192 blocks, fewer where tiles are larger. All of them are kept, and the
        // seams between them, so a window never makes one of its own tiles twice; a tile of 8192 blocks is about 13 MB.
        int across = 1;
        for (int w = 0; w < 8; w++) {
            final int[] range = tileRange(w * CORE - MARGIN, CORE + MARGIN * 2);
            across = Math.max(across, range[1] - range[0] + 1);
        }
        this.tilesAcross = across;
        this.coarse = lru(Math.max(TILES, across * across));
        this.joinable = lru(Math.max(TILES, across * across));
        this.seams = lru(Math.max(SEAMS, 4 * across * across));

        final Tiles.Source source = (tx, tz) -> {
            final Tiles.Tile tile = joinable.get(key(tx, tz));
            return tile != null ? tile : joined(tx, tz);
        };
        this.world = new Tiles.World() {
            public Tiles.Coarse coarse(final int tx, final int tz) {
                Tiles.Coarse tile = coarse.get(key(tx, tz));
                if (tile == null) {
                    tile = tiles.coarse(tx, tz);
                    coarse.put(key(tx, tz), tile);
                }
                return tile;
            }

            public Tiles.Piece west(final int tx, final int tz) {
                Tiles.Piece piece = seams.get("w" + tx + "," + tz);
                if (piece == null) {
                    piece = tiles.west(source, tx, tz);
                    seams.put("w" + tx + "," + tz, piece);
                }
                return piece;
            }

            public Tiles.Piece north(final int tx, final int tz) {
                Tiles.Piece piece = seams.get("n" + tx + "," + tz);
                if (piece == null) {
                    piece = tiles.north(source, tx, tz);
                    seams.put("n" + tx + "," + tz, piece);
                }
                return piece;
            }

            public Tiles.Piece corner(final int bx, final int bz) {
                Tiles.Piece piece = seams.get("c" + bx + "," + bz);
                if (piece == null) {
                    piece = tiles.corner(source, bx, bz, west(bx, bz - 1), west(bx, bz), north(bx - 1, bz), north(bx, bz));
                    seams.put("c" + bx + "," + bz, piece);
                }
                return piece;
            }
        };
    }

    private Tiles.Tile joined(final int tx, final int tz) {
        final Tiles.Tile tile = tiles.joinable(world.coarse(tx, tz));
        joinable.put(key(tx, tz), tile);

        return tile;
    }

    private Tiles.Piece patch(final int px, final int pz) {
        Tiles.Piece piece = patches.get(key(px, pz));
        if (piece == null) {
            piece = tiles.patch(world, px, pz);
            patches.put(key(px, pz), piece);
        }

        return piece;
    }

    /**
     * A patch's water, with what its neighbours send it: see {@link Tiles#water}. It is worked out three times over.
     * The first time each neighbour sends what it counted on its own; each later time, what it counted the time
     * before, so that a river which crosses a corner of one patch, or two, on its way to the next is not lost.
     */
    private float[] water(final int px, final int pz) {
        return water(px, pz, WATER_PASSES);
    }

    private float[] ice(final int px, final int pz, final int pass) {
        if (iceCaches[pass - 1] == null) iceCaches[pass - 1] = lru(PATCHES);

        final Map<Long, float[]> cache = iceCaches[pass - 1];
        float[] ice = cache.get(key(px, pz));
        if (ice == null) {
            final Tiles.Piece[] around = new Tiles.Piece[9];
            final float[][] sent = new float[9][];
            for (int k = 0; k < 9; k++) {
                around[k] = patch(px + k % 3 - 1, pz + k / 3 - 1);
                sent[k] = k == 4 ? null : pass > 1 ? ice(px + k % 3 - 1, pz + k / 3 - 1, pass - 1) : around[k].ice;
            }
            ice = tiles.ice(around, sent);
            cache.put(key(px, pz), ice);
        }

        return ice;
    }

    private float[] water(final int px, final int pz, final int pass) {
        if (waters[pass - 1] == null) waters[pass - 1] = lru(PATCHES);

        final Map<Long, float[]> cache = waters[pass - 1];
        float[] water = cache.get(key(px, pz));
        if (water == null) {
            final Tiles.Piece[] around = new Tiles.Piece[9];
            final float[][] sent = new float[9][];
            for (int k = 0; k < 9; k++) {
                around[k] = patch(px + k % 3 - 1, pz + k / 3 - 1);
                sent[k] = k == 4 ? null : pass > 1 ? water(px + k % 3 - 1, pz + k / 3 - 1, pass - 1) : around[k].discharge;
            }
            water = tiles.water(around, sent);
            cache.put(key(px, pz), water);
        }

        return water;
    }

    /** The window number that holds a block along one axis. */
    public int windowOf(final int block) {
        return Math.floorDiv(block, blocks);
    }

    /** The settings of a window's own map: its size and where its middle lies in the world. */
    public Settings settings(final int wx, final int wz) {
        final double cell = tiles.erosion.cell(0);
        final Settings window = settings.copy();
        window.mapResolution = CORE + MARGIN * 2;
        window.worldSize = (int) Math.round(window.mapResolution * cell);
        window.originX = (wx + 0.5) * blocks;
        window.originZ = (wz + 0.5) * blocks;
        window.climateSpan = settings.worldSize;
        window.gradeCells = GRADE;
        window.edgeCells = tiles.patch;
        window.spawnReach = blocks * 0.5;

        return window;
    }

    /** The map of a window, simulating whatever tiles, seams and patches under it are not in memory. */
    public synchronized MacroMap map(final int wx, final int wz) {
        if (!calibrated) {
            if (tiles.calibration == null) {
                tiles.calibrate(new int[][] {{0, 0}, {1, 0}, {0, 1}, {1, 1}});
            }
            calibrated = true;
        }

        final int n = CORE + MARGIN * 2;
        final int i0 = wx * CORE - MARGIN;
        final int j0 = wz * CORE - MARGIN;
        prefetch(i0, j0, n);
        patches(i0, j0, n);

        final float[] height = new float[n * n];
        final boolean[] ocean = new boolean[n * n];
        final float[] coast = new float[n * n];
        final float[] table = new float[n * n];
        final float[] hills = new float[n * n];
        final float[] downs = new float[n * n];
        final float[] rain = new float[n * n];
        final float[] discharge = new float[n * n];
        final float[] moisture = new float[n * n];
        final float[] glacial = new float[n * n];
        final float[] ice = new float[n * n];
        final int[] receiver = new int[n * n];
        Arrays.fill(receiver, MacroBuilder.UNROUTED);

        final int size = tiles.patch;
        for (int pz = Math.floorDiv(j0, size); pz <= Math.floorDiv(j0 + n - 1, size); pz++) {
            for (int px = Math.floorDiv(i0, size); px <= Math.floorDiv(i0 + n - 1, size); px++) {
                final Tiles.Piece piece = patch(px, pz);
                final float[] water = water(px, pz);
                final float[] flow = ice(px, pz, ICE_PASSES);

                final Grid grid = piece.grid;
                for (int j = 0; j < grid.nz; j++) {
                    final int z = grid.j0 + j - j0;
                    if (z < 0 || z >= n) continue;

                    for (int i = 0; i < grid.nx; i++) {
                        final int x = grid.i0 + i - i0;
                        if (x < 0 || x >= n) continue;

                        final int from = j * grid.nx + i;
                        final int to = z * n + x;
                        height[to] = grid.h[from];
                        ocean[to] = grid.ocean[from];
                        coast[to] = grid.coast[from];
                        table[to] = grid.table[from];
                        hills[to] = grid.hills[from];
                        downs[to] = grid.downs[from];
                        rain[to] = piece.rain[from];
                        discharge[to] = water[from];
                        ice[to] = flow[from];
                        moisture[to] = piece.moisture[from];
                        glacial[to] = piece.glacial[from];

                        // A receiver within the patch is kept; one beyond it, or beyond the window, is found again.
                        final int down = grid.rcv[from];
                        if (down >= 0) {
                            final int dx = grid.i0 + down % grid.nx - i0;
                            final int dz = grid.j0 + down / grid.nx - j0;
                            receiver[to] = dx >= 0 && dz >= 0 && dx < n && dz < n ? dz * n + dx : MacroMap.OUTLET;
                        } else if (piece.outI[from] != Tiles.NOWHERE) {
                            final int dx = piece.outI[from] - i0;
                            final int dz = piece.outJ[from] - j0;
                            receiver[to] = dx >= 0 && dz >= 0 && dx < n && dz < n ? dz * n + dx : MacroMap.OUTLET;
                        }
                    }
                }
            }
        }

        // The volcanoes that reach into the window, from the tiles their centres lie in.
        final double cell = tiles.erosion.cell(0);
        final double tile = tiles.size * cell;
        final double reach = 520.0;
        final List<MacroMap.Volcano> volcanoes = new ArrayList<>();
        for (int tz = (int) Math.floor((j0 * cell - reach) / tile); tz <= (int) Math.floor(((j0 + n) * cell + reach) / tile); tz++) {
            for (int tx = (int) Math.floor((i0 * cell - reach) / tile); tx <= (int) Math.floor(((i0 + n) * cell + reach) / tile); tx++) {
                for (final MacroMap.Volcano volcano : world.coarse(tx, tz).volcanoes) {
                    if (volcano.x() + reach > i0 * cell && volcano.x() - reach < (i0 + n) * cell
                            && volcano.z() + reach > j0 * cell && volcano.z() - reach < (j0 + n) * cell) {
                        volcanoes.add(volcano);
                    }
                }
            }
        }

        // Island volcanoes: those near enough to shape the window's sea floor, and the ground that is theirs.
        final byte[] isle = new byte[n * n];
        final float[] basalt = new float[n * n];
        final boolean[] cone = new boolean[n * n];
        final double wide = 2600.0;
        final java.util.List<MacroMap.Volcano> islands = tiles.erosion.islands(i0 * cell - wide, j0 * cell - wide,
                (i0 + n) * cell + wide, (j0 + n) * cell + wide);
        // A cone is no shelf, whichever island of the arc it belongs to.
        for (final MacroMap.Volcano island : islands) {
            final double span = island.radius();
            for (int j = Math.max(0, (int) ((island.z() - span) / cell) - j0); j <= Math.min(n - 1, (int) ((island.z() + span) / cell) - j0); j++) {
                for (int i = Math.max(0, (int) ((island.x() - span) / cell) - i0); i <= Math.min(n - 1, (int) ((island.x() + span) / cell) - i0); i++) {
                    cone[j * n + i] |= tiles.erosion.onCone(island, (i0 + i + 0.5) * cell, (j0 + j + 0.5) * cell) < 1.0;
                }
            }
        }

        for (int k = 0; k < islands.size() && volcanoes.size() < 127; k++) {
            final MacroMap.Volcano island = islands.get(k);
            volcanoes.add(island);
            final int number = volcanoes.size();
            final double span = island.radius() * 3.0;
            for (int j = Math.max(0, (int) ((island.z() - span) / cell) - j0); j <= Math.min(n - 1, (int) ((island.z() + span) / cell) - j0); j++) {
                for (int i = Math.max(0, (int) ((island.x() - span) / cell) - i0); i <= Math.min(n - 1, (int) ((island.x() + span) / cell) - i0); i++) {
                    final int index = j * n + i;
                    final double x = (i0 + i + 0.5) * cell;
                    final double z = (j0 + j + 0.5) * cell;
                    if (ocean[index] || Math.hypot(x - island.x(), z - island.z()) >= span
                            || tiles.erosion.tectonics.landness(x, z) >= tiles.erosion.seaThreshold
                            || tiles.erosion.inland(x, z)) continue;

                    if (isle[index] == 0 || tiles.erosion.onCone(island, x, z) < 1.0) {
                        isle[index] = (byte) number;
                    }
                    basalt[index] = cone[index] ? 0f : 1f;
                    if (basalt[index] > 0f) {
                        // Flat-lying rock, as on a finite world's shelves: without it no shelf is basalt columns.
                        table[index] = 1f;
                    }

                    // A hold stands to one level all over, which the coarser ground it was raised on blurs.
                    final double held = tiles.erosion.hold(x, z);
                    if (held > 0.0 && !cone[index]) {
                        basalt[index] = 2f;
                        height[index] = (float) held;
                    }
                    hills[index] = 0f;
                    downs[index] = 0f;
                }
            }
        }

        // The seamounts and canyons likewise, from the tiles that planned them.
        final double far = 1600.0;
        final java.util.List<MacroMap.Seamount> seamounts = new java.util.ArrayList<>();
        final java.util.List<MacroMap.Canyon> canyons = new java.util.ArrayList<>();
        final java.util.List<MacroMap.Trench> trenches = tiles.erosion.trenches(i0 * cell, j0 * cell, (i0 + n) * cell, (j0 + n) * cell);
        for (int tz = (int) Math.floor((j0 * cell - far) / tile); tz <= (int) Math.floor(((j0 + n) * cell + far) / tile); tz++) {
            for (int tx = (int) Math.floor((i0 * cell - far) / tile); tx <= (int) Math.floor(((i0 + n) * cell + far) / tile); tx++) {
                final MacroBuilder.SeaPlan sea = world.coarse(tx, tz).sea;
                for (final MacroMap.Seamount mount : sea.seamounts()) {
                    if (mount.x() > i0 * cell && mount.x() < (i0 + n) * cell && mount.z() > j0 * cell && mount.z() < (j0 + n) * cell) {
                        seamounts.add(mount);
                    }
                }
                for (final MacroMap.Canyon canyon : sea.canyons()) {
                    if (canyon.x(0) + far > i0 * cell && canyon.x(0) - far < (i0 + n) * cell
                            && canyon.z(0) + far > j0 * cell && canyon.z(0) - far < (j0 + n) * cell) {
                        canyons.add(canyon);
                    }
                }
            }
        }

        final MacroMap map = MacroBuilder.assemble(seed, settings(wx, wz), settings, tiles.erosion.tectonics, height, ocean, coast,
                table, hills, downs, receiver, rain, moisture, discharge, volcanoes, glacial,
                new MacroBuilder.SeaPlan(seamounts, canyons, trenches), isle, basalt);
        map.ice = ice;
        settleSummits(map);

        return map;
    }

    /**
     * Simulates side by side the coarse tiles a window will read that are not in memory. Each is simulated alone
     * from its place, so it comes out the same whichever thread makes it and in whatever order. The tiles are those
     * under the window's patches and the rings of patches round them, with three cells more round each patch and
     * a seam's width beyond, since a patch by a tile's border reads the seam there and the seam both its tiles.
     */
    private void prefetch(final int i0, final int j0, final int n) {
        final int[] xs = tileRange(i0, n);
        final int[] zs = tileRange(j0, n);
        final int tx0 = xs[0], tx1 = xs[1], tz0 = zs[0], tz1 = zs[1];
        if (tx1 - tx0 + 1 > tilesAcross || tz1 - tz0 + 1 > tilesAcross) return;

        // Those already in memory are read first, so the ones made now push out others and not them.
        final List<long[]> missing = new ArrayList<>();
        for (int tz = tz0; tz <= tz1; tz++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                if (coarse.get(key(tx, tz)) == null) missing.add(new long[] {tx, tz});
            }
        }
        if (missing.size() < 2) return;

        final List<Tiles.Coarse> made = side(missing, at -> tiles.coarse((int) at[0], (int) at[1]));
        for (int k = 0; k < missing.size(); k++) {
            coarse.put(key((int) missing.get(k)[0], (int) missing.get(k)[1]), made.get(k));
        }
    }

    /** The first and last coarse tile, along one axis, that a window starting at a cell and this many cells wide reads. */
    private int[] tileRange(final int start, final int n) {
        final int reach = Math.max(WATER_PASSES, ICE_PASSES);
        final int unit = tiles.size >> 1;
        final int cells = tiles.patch >> 1;
        final int beyond = 3 + (tiles.seam >> 1);

        return new int[] {
                Math.floorDiv((Math.floorDiv(start, tiles.patch) - reach) * cells - beyond, unit),
                Math.floorDiv((Math.floorDiv(start + n - 1, tiles.patch) + reach + 1) * cells + beyond - 1, unit)};
    }

    /**
     * Makes side by side the patches a window will read that are not in memory. The tiles and seams under them
     * are made first, one after another in the order the patches would ask for them; the patches then only read
     * them, through a lock since the caches are not safe to share. Each patch is made alone from its place, as
     * when made in turn.
     */
    private void patches(final int i0, final int j0, final int n) {
        final int reach = Math.max(WATER_PASSES, ICE_PASSES);
        final int size = tiles.patch;
        final List<long[]> missing = new ArrayList<>();
        for (int pz = Math.floorDiv(j0, size) - reach; pz <= Math.floorDiv(j0 + n - 1, size) + reach; pz++) {
            for (int px = Math.floorDiv(i0, size) - reach; px <= Math.floorDiv(i0 + n - 1, size) + reach; px++) {
                if (patches.get(key(px, pz)) == null) missing.add(new long[] {px, pz});
            }
        }
        if (missing.size() < 2 || missing.size() > PATCHES) return;

        for (final long[] at : missing) {
            tiles.gather(world, (int) at[0], (int) at[1]);
        }

        final Object lock = new Object();
        final Tiles.World shared = new Tiles.World() {
            public Tiles.Coarse coarse(final int tx, final int tz) {
                synchronized (lock) {
                    return world.coarse(tx, tz);
                }
            }

            public Tiles.Piece west(final int tx, final int tz) {
                synchronized (lock) {
                    return world.west(tx, tz);
                }
            }

            public Tiles.Piece north(final int tx, final int tz) {
                synchronized (lock) {
                    return world.north(tx, tz);
                }
            }

            public Tiles.Piece corner(final int bx, final int bz) {
                synchronized (lock) {
                    return world.corner(bx, bz);
                }
            }
        };
        final List<Tiles.Piece> made = side(missing, at -> tiles.patch(shared, (int) at[0], (int) at[1]));
        for (int k = 0; k < missing.size(); k++) {
            patches.put(key((int) missing.get(k)[0], (int) missing.get(k)[1]), made.get(k));
        }
    }

    /**
     * Makes one thing for each place, up to {@link #BUILDERS} at once, and gives them back in the same order. The
     * threads are their own: a pool worker waiting on the simulation's parallel streams could take up another
     * place's work, and these wait on nothing but their own.
     */
    private static <T> List<T> side(final List<long[]> places, final java.util.function.Function<long[], T> make) {
        final java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(
                Math.min(BUILDERS, places.size()), runnable -> {
                    final Thread thread = new Thread(runnable, "TerraForged-Tiles");
                    thread.setDaemon(true);
                    return thread;
                });
        try {
            final List<java.util.concurrent.Future<T>> futures = new ArrayList<>();
            for (final long[] at : places) {
                futures.add(pool.submit(() -> make.apply(at)));
            }
            final List<T> made = new ArrayList<>();
            for (final java.util.concurrent.Future<T> future : futures) {
                made.add(future.get());
            }
            return made;
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (final java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        } finally {
            pool.shutdownNow();
        }
    }

    /** Samples round a crater's rim, and the rim's distance from the centre in crater radii. */
    private static final int RIM_SAMPLES = 16;
    private static final double RIM_REACH = 1.3;

    /**
     * Sets each volcano's summit to the finished ground round its crater. A cone is raised on level 1, and the
     * finer levels wear it down from there, by a hundred blocks or more where it stands on a high peak, so the
     * height it was raised to would leave the crater standing as a column far above the cone. The ground is read
     * from the window's own heights, which neighbouring windows share, so they agree on every summit they both hold.
     */
    private static void settleSummits(final MacroMap map) {
        for (int k = 0; k < map.volcanoes.length; k++) {
            final MacroMap.Volcano volcano = map.volcanoes[k];
            if (volcano.crater() <= 0.0) continue;

            final double reach = volcano.crater() * RIM_REACH;
            final double gx = map.gridX(volcano.x());
            final double gz = map.gridZ(volcano.z());
            final double cells = reach / map.cell + 2.0;
            if (gx - cells < 0.0 || gz - cells < 0.0 || gx + cells > map.size - 1 || gz + cells > map.size - 1) continue;

            double sum = 0.0;
            for (int s = 0; s < RIM_SAMPLES; s++) {
                final double angle = 2.0 * Math.PI * s / RIM_SAMPLES;
                sum += map.bicubic(map.height, map.gridX(volcano.x() + Math.cos(angle) * reach),
                        map.gridZ(volcano.z() + Math.sin(angle) * reach));
            }
            map.volcanoes[k] = new MacroMap.Volcano(volcano.x(), volcano.z(), volcano.radius(), volcano.rise(),
                    volcano.island(), volcano.active(), volcano.seed(), sum / RIM_SAMPLES, volcano.crater());
        }
    }

    /** A window's world: its map with rivers, terrain and a planner over it. */
    public World window(final int wx, final int wz) {
        return World.window(seed, tiles.erosion.tectonics, tiles.erosion.geology, map(wx, wz));
    }

    /**
     * Where players start: the best ground of the nearest window to the origin whose middle is well inland. The
     * windows are tried in rings outward, by the land field alone, so only the one chosen is simulated.
     */
    public int[] spawn() {
        final double inland = tiles.erosion.seaThreshold + 0.015;
        for (int ring = 0; ring < 64; ring++) {
            for (int wz = -ring; wz <= ring; wz++) {
                for (int wx = -ring; wx <= ring; wx++) {
                    if (Math.max(Math.abs(wx), Math.abs(wz)) != ring) continue;

                    final double x = (wx + 0.5) * blocks;
                    final double z = (wz + 0.5) * blocks;
                    boolean land = true;
                    for (int k = 0; k < 9 && land; k++) {
                        land = tiles.erosion.tectonics.landness(x + (k % 3 - 1) * blocks * 0.2, z + (k / 3 - 1) * blocks * 0.2) >= inland;
                    }
                    if (!land) continue;

                    final var spawn = window(wx, wz).findSpawn();
                    if (Math.abs(spawn.x() - x) < blocks * 0.5 && Math.abs(spawn.z() - z) < blocks * 0.5) {
                        return new int[] {spawn.x(), spawn.z()};
                    }
                }
            }
        }

        return new int[] {0, 0};
    }

    private static long key(final int x, final int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    private static <K, V> Map<K, V> lru(final int capacity) {
        return new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(final Map.Entry<K, V> eldest) {
                return size() > capacity;
            }
        };
    }
}
