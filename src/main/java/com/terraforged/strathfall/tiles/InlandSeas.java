package com.terraforged.strathfall.tiles;

import com.terraforged.strathfall.world.Noise;
import com.terraforged.strathfall.world.Tectonics;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

/**
 * Which water of an endless world is an enclosed basin too small to keep, so is land instead. The water is read
 * on a fixed lattice in world coordinates, and the lattice is worked out in blocks of {@link #BLOCK}
 * cells, each with a margin as wide as the largest basin that is filled. A basin narrower than that, seen from any
 * of its cells, lies wholly inside the block and its margin; a wider one, or one that runs off the margin, is kept.
 * So every block that holds a cell of a basin decides it alike, and the answer depends on the place alone.
 */
final class InlandSeas {
    private static final int BLOCK = 64;
    private static final byte LAND = 0;
    private static final byte KEPT = 1;
    private static final byte FILLED = 2;
    private static final int CACHED = 1024;
    /** Squares of the water's own field kept, a block's worth of cells apiece; a block's margin reads its neighbours'. */
    private static final int WATERS = 4096;

    /** Whether the water's own field leaves a place as sea. */
    interface Sea {
        boolean at(double x, double z);
    }

    private final Sea sea;
    private final double cell;
    private final double fill;
    private final int margin;
    private final Map<Long, byte[]> blocks = new ConcurrentHashMap<>();
    private final Map<Long, boolean[]> waters = new ConcurrentHashMap<>();

    /** {@code fill} is the span in blocks below which an enclosed basin becomes land; zero fills none. */
    InlandSeas(final Tectonics tectonics, final float threshold, final double cell, final double fill) {
        this((x, z) -> tectonics.landness(x, z) < threshold, cell, fill);
    }

    InlandSeas(final Sea sea, final double cell, final double fill) {
        this.sea = sea;
        this.cell = cell;
        this.fill = fill;
        this.margin = (int) Math.ceil(fill / cell);
    }

    /**
     * True where the land field leaves sea but the place is land: water in a filled basin, or water too small for
     * the lattice to see that has no kept water beside it.
     */
    boolean filled(final double x, final double z) {
        if (fill <= 0.0) return false;

        final long k = (long) Math.floor(x / cell);
        final long l = (long) Math.floor(z / cell);
        final byte state = state(k, l);
        if (state != LAND) return state == FILLED;

        for (int dl = -1; dl <= 1; dl++) {
            for (int dk = -1; dk <= 1; dk++) {
                if (state(k + dk, l + dl) == KEPT) return false;
            }
        }

        return true;
    }

    private byte state(final long k, final long l) {
        final int bk = (int) Math.floorDiv(k, BLOCK);
        final int bl = (int) Math.floorDiv(l, BLOCK);
        final long key = Noise.key(bk, bl);
        byte[] block = blocks.get(key);
        if (block == null) {
            if (blocks.size() > CACHED) blocks.clear();
            // Not computeIfAbsent: the work inside is parallel, and a thread waiting on it may take up a task that
            // asks for this same block, which computeIfAbsent cannot take from the thread already in it.
            block = block(bk, bl);
            final byte[] other = blocks.putIfAbsent(key, block);
            if (other != null) block = other;
        }

        return block[(int) Math.floorMod(l, BLOCK) * BLOCK + (int) Math.floorMod(k, BLOCK)];
    }

    /** Where the water's own field leaves sea over one square of {@link #BLOCK} cells, row by row. */
    private boolean[] water(final int tk, final int tl) {
        final long key = Noise.key(tk, tl);
        boolean[] square = waters.get(key);
        if (square != null) return square;

        if (waters.size() > WATERS) waters.clear();
        final long k0 = (long) tk * BLOCK;
        final long l0 = (long) tl * BLOCK;
        final boolean[] made = new boolean[BLOCK * BLOCK];
        IntStream.range(0, BLOCK).parallel().forEach(j -> {
            for (int i = 0; i < BLOCK; i++) {
                made[j * BLOCK + i] = sea.at((k0 + i + 0.5) * cell, (l0 + j + 0.5) * cell);
            }
        });
        // As for blocks: not computeIfAbsent, since the work inside is parallel.
        square = waters.putIfAbsent(key, made);

        return square != null ? square : made;
    }

    private byte[] block(final int bk, final int bl) {
        // 1. The water over the block and its margin.
        final int m = BLOCK + 2 * margin;
        final long k0 = (long) bk * BLOCK - margin;
        final long l0 = (long) bl * BLOCK - margin;
        // The margins of neighbouring blocks overlap, so the field is read in squares of a block each, once apiece.
        final boolean[] water = new boolean[m * m];
        for (long tl = Math.floorDiv(l0, BLOCK); tl <= Math.floorDiv(l0 + m - 1, BLOCK); tl++) {
            for (long tk = Math.floorDiv(k0, BLOCK); tk <= Math.floorDiv(k0 + m - 1, BLOCK); tk++) {
                final boolean[] square = water((int) tk, (int) tl);
                final long sk = tk * BLOCK;
                final long sl = tl * BLOCK;
                for (int j = (int) Math.max(0, sl - l0); j < Math.min(m, sl + BLOCK - l0); j++) {
                    final int from = (int) (l0 + j - sl) * BLOCK;
                    final int i0 = (int) Math.max(0, sk - k0);
                    final int i1 = (int) Math.min(m, sk + BLOCK - k0);
                    System.arraycopy(square, from + (int) (k0 + i0 - sk), water, j * m + i0, i1 - i0);
                }
            }
        }

        // 2. Each body of water, joined side to side as the simulation joins it, kept if it runs off the margin
        // or spans the limit.
        final byte[] state = new byte[m * m];
        final int[] queue = new int[m * m];
        for (int start = 0; start < state.length; start++) {
            if (!water[start] || state[start] != LAND) continue;

            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            state[start] = FILLED;
            boolean open = false;
            int i0 = m, i1 = 0, j0 = m, j1 = 0;
            while (head < tail) {
                final int index = queue[head++];
                final int i = index % m;
                final int j = index / m;
                i0 = Math.min(i0, i);
                i1 = Math.max(i1, i);
                j0 = Math.min(j0, j);
                j1 = Math.max(j1, j);
                open |= i == 0 || j == 0 || i == m - 1 || j == m - 1;
                for (int k = 0; k < 8; k += 2) {
                    final int ni = i + Erosion.DX[k];
                    final int nj = j + Erosion.DZ[k];
                    if (ni < 0 || nj < 0 || ni >= m || nj >= m) continue;

                    final int next = nj * m + ni;
                    if (!water[next] || state[next] != LAND) continue;

                    state[next] = FILLED;
                    queue[tail++] = next;
                }
            }

            if (open || (Math.max(i1 - i0, j1 - j0) + 1) * cell >= fill) {
                for (int q = 0; q < tail; q++) {
                    state[queue[q]] = KEPT;
                }
            }
        }

        // 3. The block alone.
        final byte[] core = new byte[BLOCK * BLOCK];
        for (int j = 0; j < BLOCK; j++) {
            System.arraycopy(state, (j + margin) * m + margin, core, j * BLOCK, BLOCK);
        }

        return core;
    }
}
