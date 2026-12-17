package com.terraforged.mod.worldgen.noise.continent.continental;

import com.terraforged.mod.util.MathUtil;

public final class DrainageTile {
    public static final int CORE = 32;
    public static final int HALO = 3;
    public static final int SIZE = CORE + HALO * 2;
    public static final int STEP = 96;
    private final int minX;
    private final int minZ;
    private final float[] height;
    private final float[] routing;
    private final int[] flow;
    private final byte[] directions;
    private final float[] widths;
    private final float[] lakeLevels;
    private final float[] offsetX;
    private final float[] offsetZ;
    private final float[] tangentX;
    private final float[] tangentZ;
    private final float[] falls;

    DrainageTile(int minX, int minZ, float[] height, float[] routing, int[] flow, byte[] directions, float[] lakeLevels, int seed, int[] upstreamDirections) {
        this.minX = minX;
        this.minZ = minZ;
        this.height = height;
        this.routing = routing;
        this.flow = flow;
        this.directions = directions;
        this.lakeLevels = lakeLevels;
        this.widths = new float[height.length];
        this.offsetX = new float[height.length];
        this.offsetZ = new float[height.length];
        this.tangentX = new float[height.length];
        this.tangentZ = new float[height.length];
        this.falls = new float[height.length];
        for (int i = 0; i < widths.length; i++) {
            widths[i] = Math.min(14, 2 + (float) Math.sqrt(flow[i]) * 0.25f);
            int gx = gridX(i);
            int gz = gridZ(i);
            offsetX[i] = ocean(i) ? 0 : jitter(seed + 192731, gx, gz);
            offsetZ[i] = ocean(i) ? 0 : jitter(seed + 913733, gx, gz);
            falls[i] = 0.4f + 0.2f * MathUtil.rand(MathUtil.hash(seed + 371933, gx, gz));
            int upstream = upstreamDirections[i];
            int downstream = directions[i];
            int ax = gx + upstream % 3 - 1;
            int az = gz + upstream / 3 - 1;
            int bx = gx + downstream % 3 - 1;
            int bz = gz + downstream / 3 - 1;
            double dx = (bx - ax) * (double) STEP + jitter(seed + 192731, bx, bz) - jitter(seed + 192731, ax, az);
            double dz = (bz - az) * (double) STEP + jitter(seed + 913733, bx, bz) - jitter(seed + 913733, ax, az);
            double length = Math.sqrt(dx * dx + dz * dz);
            if (length > 0) {
                tangentX[i] = (float) (dx / length * STEP * 0.8);
                tangentZ[i] = (float) (dz / length * STEP * 0.8);
            }
        }
    }

    public int index(int gridX, int gridZ) {
        int x = gridX - minX;
        int z = gridZ - minZ;
        if (x < 0 || z < 0 || x >= SIZE || z >= SIZE) throw new IndexOutOfBoundsException();
        return z * SIZE + x;
    }

    public int gridX(int index) { return minX + index % SIZE; }
    public int gridZ(int index) { return minZ + index / SIZE; }
    public double x(int index) { return (double) gridX(index) * STEP; }
    public double z(int index) { return (double) gridZ(index) * STEP; }
    public float height(int index) { return height[index]; }
    public float lakeLevel(int index) { return lakeLevels[index]; }
    public float filled(int index) { return routing[index]; }
    public int flow(int index) { return flow[index]; }
    public float width(int index) { return widths[index]; }
    public boolean ocean(int index) { return height[index] <= 63; }
    public double step() { return STEP; }
    public int parent(int index) {
        int direction = directions[index];
        if (direction == 4) return -1;
        return index(gridX(index) + direction % 3 - 1, gridZ(index) + direction / 3 - 1);
    }
    public double riverX(int index) { return x(index) + offsetX[index]; }
    public double riverZ(int index) { return z(index) + offsetZ[index]; }
    public float tangentX(int index) { return tangentX[index]; }
    public float tangentZ(int index) { return tangentZ[index]; }
    public float waterfallPosition(int index) { return falls[index]; }

    private static float jitter(int seed, int x, int z) {
        return (MathUtil.rand(MathUtil.hash(seed, x, z)) * 2 - 1) * STEP * 0.18f;
    }
}
