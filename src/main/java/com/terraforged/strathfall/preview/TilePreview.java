package com.terraforged.strathfall.preview;

import com.terraforged.strathfall.tiles.Preview;
import com.terraforged.strathfall.world.Settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The map of an endless world: the tiles of {@link Preview}, each worked out coarsely the first time a drawing
 * wants it. A drawing never waits. It leaves what it does not have blank and notes the tile; {@link #extend} then
 * works out the noted tiles nearest the middle of the last drawing, {@link #BATCH} of them at once, and the map is
 * drawn again with them.
 *
 * <p>There is no moisture apart from rain in a tile yet, nor volcanoes, ice or the shape of the sea floor: the sea
 * is tinted by how far it is from land.
 */
public final class TilePreview extends WorldPreview {
    /** The level tiles are worked out to: cells eight times the simulation's own, 128 blocks as a rule. */
    private static final int LEVEL = 3;
    /** Blocks from the shore at which the sea is drawn at its deepest. */
    private static final double DEEP = 1800.0;
    /**
     * Tiles worked out at once. Each already spreads its work over every core, so past eight more at once gains
     * little; on 24 cores eight at once take a fifth of the time of one after another.
     */
    private static final int BATCH = Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() / 2));
    private static final ExecutorService WORKERS = workers();

    private final Preview preview;
    private final double tile;
    private final Map<Long, Preview.Tile> tiles = new ConcurrentHashMap<>();
    private final Map<Long, Boolean> wanted = new ConcurrentHashMap<>();
    private volatile double middleX, middleZ;

    private TilePreview(final int seed, final Settings settings, final Settings coarse, final Preview preview) {
        super(seed, settings, coarse, (double) settings.worldSize / (settings.mapResolution >> LEVEL));
        this.preview = preview;
        this.tile = settings.worldSize;
    }

    /**
     * Sets up the map of an endless world, which measures two of its tiles: about a second. {@code settings} are
     * the world's own, with the share of land it is to have.
     */
    public static TilePreview build(final int seed, final Settings settings) {
        final Settings climate = settings.copy();
        // The climate of an endless world runs from north to south over one tile and back over the next.
        climate.climateSpan = settings.worldSize;

        return new TilePreview(seed, settings, climate, new Preview(seed, settings, LEVEL));
    }

    @Override
    public boolean endless() {
        return true;
    }

    /** How many tiles have been worked out, and how many more the last drawings wanted. */
    public int ready() {
        return tiles.size();
    }

    public int waiting() {
        return wanted.size();
    }

    @Override
    public void render(final Layer layer, final double west, final double north, final double blocksPerPixel,
                       final int width, final int height, final int[] out) {
        // Tiles wanted by an earlier drawing and since moved out of sight are let go.
        wanted.clear();
        middleX = west + width * blocksPerPixel * 0.5;
        middleZ = north + height * blocksPerPixel * 0.5;
        super.render(layer, west, north, blocksPerPixel, width, height, out);
    }

    @Override
    public boolean extend() {
        final List<Long> nearest = new ArrayList<>(wanted.keySet());
        if (nearest.isEmpty()) return false;

        nearest.sort((a, b) -> Double.compare(away(a), away(b)));
        final List<CompletableFuture<Void>> work = new ArrayList<>();
        for (final Long key : nearest.subList(0, Math.min(BATCH, nearest.size()))) {
            work.add(CompletableFuture.runAsync(() -> {
                tiles.put(key, preview.tile((int) (key >> 32), (int) (long) key));
                wanted.remove(key);
            }, WORKERS));
        }
        CompletableFuture.allOf(work.toArray(CompletableFuture[]::new)).join();

        return true;
    }

    /** How far the middle of a tile lies from the middle of the last drawing, squared. */
    private double away(final long key) {
        final double dx = ((int) (key >> 32) + 0.5) * tile - middleX;
        final double dz = ((int) key + 0.5) * tile - middleZ;

        return dx * dx + dz * dz;
    }

    /** Threads that go once the map has been left alone for a while, so that none stay after the screen closes. */
    private static ExecutorService workers() {
        final AtomicInteger count = new AtomicInteger();
        final ThreadPoolExecutor pool = new ThreadPoolExecutor(BATCH, BATCH, 30, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(), task -> {
            final Thread thread = new Thread(task, "TerraForged-Preview-Tile-" + count.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        pool.allowCoreThreadTimeOut(true);

        return pool;
    }

    private static long key(final int tx, final int tz) {
        return ((long) tx << 32) | (tz & 0xffffffffL);
    }

    /** The tile a node of the world's endless lattice lies in, or null and noted as wanted. */
    private Preview.Tile tileOf(final long nodeX, final long nodeZ, final int cells) {
        final long key = key((int) Math.floorDiv(nodeX, cells), (int) Math.floorDiv(nodeZ, cells));
        final Preview.Tile found = tiles.get(key);
        if (found == null) wanted.put(key, Boolean.TRUE);

        return found;
    }

    @Override
    protected void sample(final double x, final double z, final Sample out) {
        final int cells = settings.mapResolution >> LEVEL;
        final double gx = x / cell;
        final double gz = z / cell;
        final long i = (long) Math.floor(gx);
        final long j = (long) Math.floor(gz);
        final Preview.Tile home = tileOf(i, j, cells);
        out.known = home != null;
        if (home == null) return;

        // The four nodes round the place; one over a tile's edge is read from the next tile, or failing that
        // from the edge itself.
        final int i0 = (int) Math.floorMod(i, cells);
        final int j0 = (int) Math.floorMod(j, cells);
        final Preview.Tile east = i0 + 1 < cells ? home : tileOf(i + 1, j, cells);
        final Preview.Tile south = j0 + 1 < cells ? home : tileOf(i, j + 1, cells);
        final Preview.Tile across = i0 + 1 < cells ? south : j0 + 1 < cells ? east : tileOf(i + 1, j + 1, cells);
        final int i1 = (i0 + 1) % cells;
        final int j1 = (j0 + 1) % cells;

        final int a = j0 * cells + i0;
        final Preview.Tile tb = east != null ? east : home;
        final int b = east != null ? j0 * cells + i1 : a;
        final Preview.Tile tc = south != null ? south : home;
        final int c = south != null ? j1 * cells + i0 : a;
        final Preview.Tile td = across != null ? across : home;
        final int d = across != null ? j1 * cells + i1 : a;

        final double tx = gx - i;
        final double tz = gz - j;
        final double wa = (1 - tx) * (1 - tz), wb = tx * (1 - tz), wc = (1 - tx) * tz, wd = tx * tz;

        // Sea nodes hold no height; land a little above nothing next to them puts the shore between the two.
        final double height = wa * land(home, a) + wb * land(tb, b) + wc * land(tc, c) + wd * land(td, d);
        final double coast = wa * home.coast[a] + wb * tb.coast[b] + wc * tc.coast[c] + wd * td.coast[d];
        out.height = height;
        out.coast = coast;
        out.depth = Math.min(1.0, coast / DEEP);
        out.moisture = wa * home.rain[a] + wb * tb.rain[b] + wc * tc.rain[c] + wd * td.rain[d];
        out.discharge = wa * home.discharge[a] + wb * tb.discharge[b] + wc * tc.discharge[c] + wd * td.discharge[d];
        out.steep = 0.0;
        out.volcanic = 0.0;
        out.glacial = 0.0;
        out.lake = false;
    }

    private static double land(final Preview.Tile tile, final int index) {
        return tile.ocean[index] ? -1.0 : Math.max(0.5, tile.height[index]);
    }

    @Override
    protected double relief(final double x, final double z, final boolean close) {
        final Sample sample = new Sample();
        sample(x, z, sample);

        return sample.known ? Math.max(0.0, sample.height) : 0.0;
    }
}
