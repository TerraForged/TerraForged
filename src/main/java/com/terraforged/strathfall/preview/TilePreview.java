package com.terraforged.strathfall.preview;

import com.terraforged.strathfall.tiles.Preview;
import com.terraforged.strathfall.world.Settings;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The map of an endless world: the tiles of {@link Preview}, each worked out coarsely the first time a drawing
 * wants it. A drawing never waits. It leaves what it does not have blank and notes the tile; {@link #extend} then
 * works out the noted tile nearest the middle of the last drawing, and the map is drawn again with it.
 *
 * <p>There is no moisture apart from rain in a tile yet, nor volcanoes, ice or the shape of the sea floor: the sea
 * is tinted by how far it is from land.
 */
public final class TilePreview extends WorldPreview {
    /** The level tiles are worked out to: cells eight times the simulation's own, 128 blocks as a rule. */
    private static final int LEVEL = 3;
    /** Blocks from the shore at which the sea is drawn at its deepest. */
    private static final double DEEP = 1800.0;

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
        Long nearest = null;
        double least = Double.MAX_VALUE;
        for (final Long key : wanted.keySet()) {
            final double dx = ((int) (key >> 32) + 0.5) * tile - middleX;
            final double dz = ((int) (long) key + 0.5) * tile - middleZ;
            final double distance = dx * dx + dz * dz;
            if (distance < least) {
                least = distance;
                nearest = key;
            }
        }

        if (nearest == null) return false;

        final int tx = (int) (nearest >> 32);
        final int tz = (int) (long) nearest;
        tiles.put(nearest, preview.tile(tx, tz));
        wanted.remove(nearest);

        return true;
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
