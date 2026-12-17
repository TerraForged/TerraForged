package com.terraforged.mod.worldgen.noise.continent.watershed;

public final class Watershed {
    public static final int SIZE = 129;
    public static final float SEA_LEVEL = 63;

    private final double centerX;
    private final double centerZ;
    private final double radius;
    private final double step;
    private final float[] height;
    private final float[] filled;
    private final int[] parent;
    private final int[] flow;
    private final int maxFlow;
    private final float[] tangentX;
    private final float[] tangentZ;
    private final float[] width;

    Watershed(double centerX, double centerZ, double radius, float[] height, float[] filled, int[] parent, int[] flow) {
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.radius = radius;
        this.step = radius * 2 / (SIZE - 1);
        this.height = height;
        this.filled = filled;
        this.parent = parent;
        this.flow = flow;
        int max = 0;
        for (int value : flow) max = Math.max(max, value);
        this.maxFlow = max;
        int[] dominantChild = new int[height.length];
        java.util.Arrays.fill(dominantChild, -1);
        this.tangentX = new float[height.length];
        this.tangentZ = new float[height.length];
        this.width = new float[height.length];
        for (int i = 0; i < parent.length; i++) {
            int target = parent[i];
            if (target < 0) continue;
            int previous = dominantChild[target];
            if (previous < 0 || flow[i] > flow[previous]) dominantChild[target] = i;
        }
        for (int i = 0; i < parent.length; i++) {
            int from = dominantChild[i] < 0 ? i : dominantChild[i];
            int to = parent[i] < 0 ? i : parent[i];
            double dx = x(to) - x(from);
            double dz = z(to) - z(from);
            double length = Math.hypot(dx, dz);
            if (length > 0) {
                tangentX[i] = (float) (dx * step * 0.5 / length);
                tangentZ[i] = (float) (dz * step * 0.5 / length);
            }
            width[i] = (float) Math.min(14, 2 + Math.sqrt(flow[i]) * 0.25);
        }
    }

    public float tangentX(int index) { return tangentX[index]; }
    public float tangentZ(int index) { return tangentZ[index]; }
    public float width(int index) { return width[index]; }
    public int maxFlow() { return maxFlow; }
    public boolean ocean(int index) { return parent[index] == -1; }
    public int size() { return SIZE; }
    public int count() { return height.length; }
    public double centerX() { return centerX; }
    public double centerZ() { return centerZ; }
    public double radius() { return radius; }
    public double step() { return step; }
    public double minX() { return centerX - radius; }
    public double minZ() { return centerZ - radius; }
    public double x(int index) { return minX() + index % SIZE * step; }
    public double z(int index) { return minZ() + index / SIZE * step; }
    public float height(int index) { return height[index]; }
    public float filled(int index) { return filled[index]; }
    public int parent(int index) { return parent[index]; }
    public int flow(int index) { return flow[index]; }

    public boolean contains(double x, double z) {
        return Math.abs(x - centerX) < radius && Math.abs(z - centerZ) < radius;
    }

    public float elevation(double x, double z) {
        return interpolate(height, x, z);
    }

    public float waterLevel(double x, double z) {
        return interpolate(filled, x, z);
    }

    public float lakeLevel(double x, double z) {
        if (!contains(x, z)) return Float.NaN;
        double gx = (x - minX()) / step;
        double gz = (z - minZ()) / step;
        int ix = Math.min(SIZE - 2, Math.max(0, (int) gx));
        int iz = Math.min(SIZE - 2, Math.max(0, (int) gz));
        double tx = gx - ix;
        double tz = gz - iz;
        float level = Float.POSITIVE_INFINITY;
        float ground = elevation(x, z);
        for (int dz = 0; dz <= 1; dz++) {
            for (int dx = 0; dx <= 1; dx++) {
                double weight = (dx == 0 ? 1 - tx : tx) * (dz == 0 ? 1 - tz : tz);
                if (weight <= 0) continue;
                int index = (iz + dz) * SIZE + ix + dx;
                if (ocean(index) || filled[index] - height[index] <= 0.5f) continue;
                if (filled[index] > ground + 0.5f) level = Math.min(level, filled[index]);
            }
        }
        return Float.isFinite(level) ? level : Float.NaN;
    }

    private float interpolate(float[] values, double x, double z) {
        if (!contains(x, z)) return SEA_LEVEL - 32;
        double gx = (x - minX()) / step;
        double gz = (z - minZ()) / step;
        int ix = Math.min(SIZE - 2, Math.max(0, (int) gx));
        int iz = Math.min(SIZE - 2, Math.max(0, (int) gz));
        float tx = (float) (gx - ix);
        float tz = (float) (gz - iz);
        int i = iz * SIZE + ix;
        float a = values[i] + tx * (values[i + 1] - values[i]);
        float b = values[i + SIZE] + tx * (values[i + SIZE + 1] - values[i + SIZE]);
        return a + tz * (b - a);
    }
}
