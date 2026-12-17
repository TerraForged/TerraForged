package com.terraforged.mod.worldgen.noise.continent.continental;

import com.terraforged.noise.util.NoiseUtil;
import com.terraforged.noise.util.Vec2f;

/**
 * Global elevation function shared by coastlines, relief and drainage.
 *
 * Coordinates are evaluated in double precision. The lattice arithmetic matches the library's legacy simplex
 * noise, so terrain near the origin is the same as the earlier single-precision modules, while distant terrain
 * no longer collapses onto the float grid.
 */
public final class ContinentalField {
    public static final float SEA_LEVEL = 63;
    public static final double SCALE = 8192;

    private static final double F2 = 0.366025403784439;
    private static final double G2 = 0.211324865405187;
    private static final double SIMPLEX_SCALE = 79.86948357042918;
    private static final double RANGE_2 = 0.810 * 1.5;
    private static final double RANGE_3 = 0.781 * 1.75;
    private static final double[] GRADIENT_X = new double[32];
    private static final double[] GRADIENT_Z = new double[32];

    private static final int CONTINENTS = 1376312589;
    private static final int REGIONS = 19349663;
    private static final int COAST = 83492791;
    private static final int WARP_X = 73428767;
    private static final int WARP_Z = 912931;
    private static final int RELIEF = 472882049;
    private static final double CONTINENT_FREQUENCY = (float) 0.38;
    private static final double REGION_FREQUENCY = (float) 1.3;
    private static final double COAST_FREQUENCY = (float) 5.2;
    private static final double WARP_FREQUENCY = (float) 0.65;
    private static final double RELIEF_FREQUENCY = (float) 3.7;

    static {
        for (int i = 0; i < 32; i++) {
            Vec2f gradient = NoiseUtil.GRAD_2D_24[i];
            GRADIENT_X[i] = gradient.x;
            GRADIENT_Z[i] = gradient.y;
        }
    }

    public float continentalness(int seed, double x, double z) {
        return clamp((float) (0.5 + land(seed, x / SCALE, z / SCALE) * 3.0));
    }

    public float elevation(int seed, double x, double z) {
        double nx = x / SCALE;
        double nz = z / SCALE;
        double land = land(seed, nx, nz);
        if (land <= 0) return (float) (SEA_LEVEL - Math.min(48, -land * 240));
        double inland = Math.min(1, land * 5);
        double mountain = fractal3(seed + RELIEF, nx * RELIEF_FREQUENCY, nz * RELIEF_FREQUENCY);
        return (float) (SEA_LEVEL + land * 180 + inland * inland * mountain * 125);
    }

    private static double land(int seed, double nx, double nz) {
        double px = nx + (fractal2(seed + WARP_X, nx * WARP_FREQUENCY, nz * WARP_FREQUENCY) - 0.5) * 0.8;
        double pz = nz + (fractal2(seed + WARP_Z, nx * WARP_FREQUENCY, nz * WARP_FREQUENCY) - 0.5) * 0.8;
        double parent = fractal2(seed + CONTINENTS, px * CONTINENT_FREQUENCY, pz * CONTINENT_FREQUENCY);
        double region = fractal2(seed + REGIONS, px * REGION_FREQUENCY, pz * REGION_FREQUENCY);
        double detail = fractal2(seed + COAST, px * COAST_FREQUENCY, pz * COAST_FREQUENCY);
        return parent * 0.62 + region * 0.30 + detail * 0.08 - 0.485;
    }

    private static double fractal2(int seed, double x, double z) {
        double sum = simplex(seed, x, z) + simplex(seed + 1, x * 2, z * 2) * 0.5;
        return clamp01((sum + RANGE_2) / (RANGE_2 * 2));
    }

    private static double fractal3(int seed, double x, double z) {
        double sum = simplex(seed, x, z) + simplex(seed + 1, x * 2, z * 2) * 0.5 + simplex(seed + 2, x * 4, z * 4) * 0.25;
        return clamp01((sum + RANGE_3) / (RANGE_3 * 2));
    }

    private static double simplex(int seed, double x, double z) {
        double skew = (x + z) * F2;
        long i = (long) Math.floor(x + skew);
        long j = (long) Math.floor(z + skew);
        double unskew = (i + j) * G2;
        double x0 = x - (i - unskew);
        double z0 = z - (j - unskew);
        int i1 = x0 > z0 ? 1 : 0;
        int j1 = 1 - i1;
        double x1 = x0 - i1 + G2;
        double z1 = z0 - j1 + G2;
        double x2 = x0 - 1 + 2 * G2;
        double z2 = z0 - 1 + 2 * G2;
        int ci = (int) i;
        int cj = (int) j;
        double sum = 0;
        double t = 0.5 - x0 * x0 - z0 * z0;
        if (t > 0) {
            t *= t;
            int g = gradient(seed, ci, cj);
            sum += t * t * (x0 * GRADIENT_X[g] + z0 * GRADIENT_Z[g]);
        }
        t = 0.5 - x1 * x1 - z1 * z1;
        if (t > 0) {
            t *= t;
            int g = gradient(seed, ci + i1, cj + j1);
            sum += t * t * (x1 * GRADIENT_X[g] + z1 * GRADIENT_Z[g]);
        }
        t = 0.5 - x2 * x2 - z2 * z2;
        if (t > 0) {
            t *= t;
            int g = gradient(seed, ci + 1, cj + 1);
            sum += t * t * (x2 * GRADIENT_X[g] + z2 * GRADIENT_Z[g]);
        }
        return SIMPLEX_SCALE * sum;
    }

    private static int gradient(int seed, int x, int z) {
        int hash = seed ^ NoiseUtil.X_PRIME * x ^ NoiseUtil.Y_PRIME * z;
        hash = hash * hash * hash * 60493;
        hash = (hash >> 13) ^ hash;
        return (int) ((hash & 0x3FFFFF) * 1.3333333333333333f) & 31;
    }

    private static double clamp01(double value) {
        return value < 0 ? 0 : value > 1 ? 1 : value;
    }

    private static float clamp(float value) {
        return Math.max(0, Math.min(1, value));
    }
}
