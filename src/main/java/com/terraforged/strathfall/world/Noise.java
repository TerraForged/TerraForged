package com.terraforged.strathfall.world;

/** Stateless hash and gradient noise. Kept separate from {@code math.*} so tuning here cannot move golden outputs. */
public final class Noise {
    private static final double F2 = 0.366025403784439;
    private static final double G2 = 0.211324865405187;
    private static final double SIMPLEX_SCALE = 99.83685446303647;
    /**
     * No value of {@link #simplex}, or of {@link #fbm}, which is a weighted mean of them, lies further from zero
     * than this. With every corner's gradient the one that serves it best, the three corners' terms sum to
     * 1.0043 at the most over the whole of a cell.
     */
    public static final double REACH = 1.01;
    private static final int HASH_X = 501125321;
    private static final int HASH_Y = 1136930381;
    private static final double[] GRAD = new double[32];

    static {
        for (int i = 0; i < 16; i++) {
            final double angle = (i + 0.5) * Math.PI / 8.0;
            GRAD[i << 1] = Math.cos(angle);
            GRAD[(i << 1) + 1] = Math.sin(angle);
        }
    }

    private Noise() {}

    /**
     * A map key for a cell of a lattice, unique to the cell. Packing the two coordinates into the halves of a long
     * is not enough: a long's hash folds its halves together, so every cell (x, x) would share one bucket, and a
     * concurrent map turns such buckets into trees that are slow to search. Multiplying by an odd number is
     * undone by its inverse, so no two cells share a key.
     */
    public static long key(final int x, final int z) {
        return (((long) x << 32) | (z & 0xffffffffL)) * 0x9e3779b97f4a7c15L;
    }

    /** The X of the cell a {@link #key} was made for. */
    public static int keyX(final long key) {
        return (int) ((key * 0xf1de83e19937733dL) >> 32);
    }

    /** The Z of the cell a {@link #key} was made for. */
    public static int keyZ(final long key) {
        return (int) (key * 0xf1de83e19937733dL);
    }

    public static int hash(final int seed, final int x, final int y) {
        return mix(seed ^ (x * HASH_X) ^ (y * HASH_Y));
    }

    /** The finish of {@link #hash}, for a key already mixed from the seed and the coordinates. */
    private static int mix(final int key) {
        int h = key;
        h *= 0x27d4eb2d;
        h ^= h >>> 15;
        h *= 0x85ebca6b;
        h ^= h >>> 13;

        return h;
    }

    /** Uniform value in [0, 1). */
    public static double hash01(final int seed, final int x, final int y) {
        return (hash(seed, x, y) >>> 8) * (1.0 / (1 << 24));
    }

    public static int floor(final double value) {
        final int i = (int) value;
        return value < i ? i - 1 : i;
    }

    public static double clamp(final double value, final double min, final double max) {
        return value < min ? min : Math.min(value, max);
    }

    public static double lerp(final double a, final double b, final double t) {
        return a + (b - a) * t;
    }

    public static double smoothstep(final double edge0, final double edge1, final double value) {
        final double t = clamp((value - edge0) / (edge1 - edge0), 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    /** A staircase with treads {@code size} apart; {@code riser} is the share of each step taken by the rise. */
    static double step(final double height, final double size, final double riser) {
        final double scaled = height / size;
        final double tread = Math.floor(scaled);

        return (tread + smoothstep(0.5 - riser, 0.5 + riser, scaled - tread)) * size;
    }

    /**
     * Simplex noise in [-1, 1]: the same as the form with a gradient, to the last bit, with its corners written out.
     * The two must be changed together.
     */
    public static double simplex(final int seed, final double x, final double y) {
        final double skew = (x + y) * F2;
        final int i = floor(x + skew);
        final int j = floor(y + skew);

        final double unskew = (i + j) * G2;
        final double x0 = x - (i - unskew);
        final double y0 = y - (j - unskew);

        final int i1 = x0 > y0 ? 1 : 0;
        final int j1 = 1 - i1;

        final double x1 = x0 - i1 + G2;
        final double y1 = y0 - j1 + G2;
        final double x2 = x0 - 1.0 + 2.0 * G2;
        final double y2 = y0 - 1.0 + 2.0 * G2;

        // (i + 1) * HASH_X wraps to i * HASH_X + HASH_X, so these give the corners' hashes as hash() would.
        final int hx0 = i * HASH_X;
        final int hy0 = j * HASH_Y;
        final int hx1 = hx0 + HASH_X;
        final int hy1 = hy0 + HASH_Y;

        // Summed from zero in corner order, as the other form sums them, so a NaN or a negative zero comes out alike.
        double value = 0.0;
        final double near0 = 0.5 - x0 * x0 - y0 * y0;
        if (!(near0 <= 0.0)) {
            value += falloff(near0) * dot(mix(seed ^ hx0 ^ hy0), x0, y0);
        }

        final double near1 = 0.5 - x1 * x1 - y1 * y1;
        if (!(near1 <= 0.0)) {
            value += falloff(near1) * dot(mix(seed ^ (i1 == 0 ? hx0 : hx1) ^ (i1 == 0 ? hy1 : hy0)), x1, y1);
        }

        final double near2 = 0.5 - x2 * x2 - y2 * y2;
        if (!(near2 <= 0.0)) {
            value += falloff(near2) * dot(mix(seed ^ hx1 ^ hy1), x2, y2);
        }

        return value * SIMPLEX_SCALE;
    }

    /** t to the fourth, squared twice as the other form squares it. */
    private static double falloff(final double t) {
        final double t2 = t * t;
        return t2 * t2;
    }

    /** The corner's gradient, picked by its hash, dotted with the offset from the corner. */
    private static double dot(final int hash, final double cx, final double cy) {
        final int index = (hash >>> 27) & 30;
        return GRAD[index] * cx + GRAD[index + 1] * cy;
    }

    /** Simplex noise in [-1, 1]; when {@code gradient} is non-null it receives d/dx and d/dy. */
    public static double simplex(final int seed, final double x, final double y, final double[] gradient) {
        final double skew = (x + y) * F2;
        final int i = floor(x + skew);
        final int j = floor(y + skew);

        final double unskew = (i + j) * G2;
        final double x0 = x - (i - unskew);
        final double y0 = y - (j - unskew);

        final int i1 = x0 > y0 ? 1 : 0;
        final int j1 = 1 - i1;

        final double x1 = x0 - i1 + G2;
        final double y1 = y0 - j1 + G2;
        final double x2 = x0 - 1.0 + 2.0 * G2;
        final double y2 = y0 - 1.0 + 2.0 * G2;

        double value = 0.0;
        double dx = 0.0;
        double dy = 0.0;

        for (int corner = 0; corner < 3; corner++) {
            final double cx = corner == 0 ? x0 : corner == 1 ? x1 : x2;
            final double cy = corner == 0 ? y0 : corner == 1 ? y1 : y2;
            final double t = 0.5 - cx * cx - cy * cy;
            if (t <= 0.0) continue;

            final int ci = corner == 0 ? i : corner == 1 ? i + i1 : i + 1;
            final int cj = corner == 0 ? j : corner == 1 ? j + j1 : j + 1;
            final int index = (hash(seed, ci, cj) >>> 27) & 30;
            final double gx = GRAD[index];
            final double gy = GRAD[index + 1];

            final double t2 = t * t;
            final double t4 = t2 * t2;
            final double dot = gx * cx + gy * cy;
            value += t4 * dot;

            if (gradient != null) {
                final double falloff = -8.0 * t2 * t * dot;
                dx += t4 * gx + falloff * cx;
                dy += t4 * gy + falloff * cy;
            }
        }

        if (gradient != null) {
            gradient[0] = dx * SIMPLEX_SCALE;
            gradient[1] = dy * SIMPLEX_SCALE;
        }

        return value * SIMPLEX_SCALE;
    }

    /** Fractal simplex noise normalised to roughly [-1, 1]. */
    public static double fbm(final int seed, double x, double y, final int octaves, final double gain) {
        double sum = 0.0;
        double amplitude = 1.0;
        double total = 0.0;

        for (int octave = 0; octave < octaves; octave++) {
            sum += amplitude * simplex(seed + octave * 7919, x, y);
            total += amplitude;
            amplitude *= gain;
            x *= 2.03;
            y *= 2.03;
        }

        return sum / total;
    }

    /** Ridged fractal noise in [0, 1] with sharp crests at 1. */
    public static double ridged(final int seed, double x, double y, final int octaves, final double gain) {
        double sum = 0.0;
        double amplitude = 1.0;
        double total = 0.0;
        double weight = 1.0;

        for (int octave = 0; octave < octaves; octave++) {
            double ridge = 1.0 - Math.abs(simplex(seed + octave * 7919, x, y));
            ridge *= ridge;
            sum += amplitude * ridge * weight;
            total += amplitude;
            weight = clamp(ridge * 1.6, 0.0, 1.0);
            amplitude *= gain;
            x *= 2.07;
            y *= 2.07;
        }

        return sum / total;
    }

    /**
     * Fractal noise whose octaves are damped where the accumulated slope is already steep. This mimics fluvial
     * erosion: crests stay sharp while flanks and valley floors are smoothed. Returns roughly [-1, 1].
     */
    public static double eroded(final int seed, double x, double y, final int octaves, final double gain,
                                final double damping, final double[] scratch) {
        double sum = 0.0;
        double amplitude = 1.0;
        double total = 0.0;
        double slopeX = 0.0;
        double slopeY = 0.0;
        double frequency = 1.0;

        for (int octave = 0; octave < octaves; octave++) {
            final double value = simplex(seed + octave * 7919, x, y, scratch);
            slopeX += scratch[0] * amplitude * frequency;
            slopeY += scratch[1] * amplitude * frequency;

            sum += amplitude * value / (1.0 + damping * (slopeX * slopeX + slopeY * slopeY));
            total += amplitude;
            amplitude *= gain;
            frequency *= 2.03;
            x *= 2.03;
            y *= 2.03;
        }

        return sum / total;
    }
}
