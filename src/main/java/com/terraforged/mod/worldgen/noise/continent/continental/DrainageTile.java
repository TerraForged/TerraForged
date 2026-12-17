package com.terraforged.mod.worldgen.noise.continent.continental;

public final class DrainageTile {
    public static final int CORE = 32;
    public static final int HALO = 3;
    public static final int SIZE = CORE + HALO * 2;
    public static final int STEP = 96;
    private static final float DIAGONAL = (float) (STEP * 0.5 / Math.sqrt(2));
    private final int minX;
    private final int minZ;
    private final float[] height;
    private final int[] flow;
    private final byte[] directions;
    private final float[] widths;
    private final float[] lakeLevels;

    DrainageTile(int minX, int minZ, float[] height, int[] flow, byte[] directions, float[] lakeLevels) {
        this.minX = minX;
        this.minZ = minZ;
        this.height = height;
        this.flow = flow;
        this.directions = directions;
        this.lakeLevels = lakeLevels;
        this.widths = new float[height.length];
        for (int i = 0; i < widths.length; i++) widths[i] = Math.min(14, 2 + (float) Math.sqrt(flow[i]) * 0.25f);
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
    public float filled(int index) { return height[index]; }
    public int flow(int index) { return flow[index]; }
    public float width(int index) { return widths[index]; }
    public boolean ocean(int index) { return height[index] <= 63; }
    public double step() { return STEP; }
    public int parent(int index) {
        int direction = directions[index];
        if (direction == 4) return -1;
        return index(gridX(index) + direction % 3 - 1, gridZ(index) + direction / 3 - 1);
    }
    public float tangentX(int index) {
        int direction = directions[index];
        int dx = direction % 3 - 1;
        int dz = direction / 3 - 1;
        return direction == 4 ? 0 : dx * (dz == 0 ? STEP * 0.5f : DIAGONAL);
    }
    public float tangentZ(int index) {
        int direction = directions[index];
        int dx = direction % 3 - 1;
        int dz = direction / 3 - 1;
        return direction == 4 ? 0 : dz * (dx == 0 ? STEP * 0.5f : DIAGONAL);
    }
}
