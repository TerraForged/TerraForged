package com.terraforged.mod.worldgen.noise.continent.continental;

import com.terraforged.mod.util.MathUtil;

public final class DrainageTile {
    public static final int CORE = 32;
    public static final int HALO = 3;
    public static final int SIZE = CORE + HALO * 2;
    public static final int STEP = 96;
    public static final int RIVER_FLOW = 14;
    private final int minX;
    private final int minZ;
    private final float[] height;
    private final int[] level;
    private final long[] order;
    private final int[] flow;
    private final boolean[] pinned;
    private final float[] fill;
    private final int anomalies;
    private final byte[] directions;
    private final float[] widths;
    private final float[] lakeLevels;
    private final float[] offsetX;
    private final float[] offsetZ;
    private final float[] tangentX;
    private final float[] tangentZ;
    private final float[] falls;
    private final byte[] upstream;
    private final boolean[] nearRiver;

    DrainageTile(int minX, int minZ, float[] height, int[] level, long[] order, int[] flow, byte[] directions, boolean[] pinned,
                 float[] lakeLevels, float[] fill, int seed, int[] upstreamDirections, int anomalies) {
        this.minX = minX;
        this.minZ = minZ;
        this.height = height;
        this.level = level;
        this.order = order;
        this.pinned = pinned;
        this.fill = fill;
        this.anomalies = anomalies;
        this.flow = flow;
        this.directions = directions;
        this.lakeLevels = lakeLevels;
        this.widths = new float[height.length];
        this.offsetX = new float[height.length];
        this.offsetZ = new float[height.length];
        this.tangentX = new float[height.length];
        this.tangentZ = new float[height.length];
        this.falls = new float[height.length];
        this.upstream = new byte[height.length];
        for (int i = 0; i < widths.length; i++) {
            // Flow never decreases and water level never increases downstream, so neither does width.
            float lowland = Math.max(0, Math.min(1, (79 - waterLevel(i)) / 16f));
            widths[i] = (1.2f + 5.8f * (float) Math.sqrt(flow[i] / (double) DrainagePlanner.FLOW_LIMIT)) * (1 + 0.5f * lowland);
            int gx = gridX(i);
            int gz = gridZ(i);
            offsetX[i] = ocean(i) ? 0 : jitter(seed + 192731, gx, gz);
            offsetZ[i] = ocean(i) ? 0 : jitter(seed + 913733, gx, gz);
            falls[i] = 0.4f + 0.2f * MathUtil.rand(MathUtil.hash(seed + 371933, gx, gz));
            int upstream = upstreamDirections[i];
            this.upstream[i] = (byte) upstream;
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
        this.nearRiver = new boolean[height.length];
        for (int z = 2; z < SIZE - 2; z++) {
            for (int x = 2; x < SIZE - 2; x++) {
                boolean near = false;
                for (int dz = -2; dz <= 2 && !near; dz++) {
                    for (int dx = -2; dx <= 2; dx++) {
                        int j = (z + dz) * SIZE + x + dx;
                        if (river(j) && !ocean(j)) {
                            near = true;
                            break;
                        }
                    }
                }
                nearRiver[z * SIZE + x] = near;
            }
        }
    }

    /** Whether any channel starts within two nodes of this one: the only channels that can affect its cell. */
    public boolean nearRiver(int index) { return nearRiver[index]; }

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
    /** Water surface in blocks; positive infinity where the planning horizon reaches no ocean or inland sea. */
    public float waterLevel(int index) { return level[index] == DrainagePlanner.UNREACHED ? Float.POSITIVE_INFINITY : level[index] / (float) DrainagePlanner.UNIT; }
    /** Exact water surface in 1/{@link DrainagePlanner#UNIT} blocks. A parent is strictly lower in (level, order). */
    public int level(int index) { return level[index]; }
    public long order(int index) { return order[index]; }
    /** Bounded upstream estimate that never decreases downstream. */
    public int flow(int index) { return flow[index]; }
    public boolean river(int index) { return flow[index] >= RIVER_FLOW && directions[index] != 4; }
    /** True for sea-level water and for the fixed node of an inland sea, where drainage ends. */
    public boolean terminal(int index) { return pinned[index]; }
    public boolean inlandSea(int index) { return pinned[index] && height[index] > 63; }
    /** Depth by which a basin that is not a lake is filled with ground up to its water level. */
    public float fill(int index) { return fill[index]; }

    /**
     * Surface a column's ground is raised to where it lies lower: the solved water level, or the node's own
     * ground where that is ocean or lake, which are not filled.
     */
    public float basinLevel(int index) {
        if (ocean(index) || level[index] == DrainagePlanner.UNREACHED || Float.isFinite(lakeLevels[index])) return height[index];
        return waterLevel(index);
    }

    /** Highest water table, in field blocks, at which a filled basin floor is marsh rather than dry plain. */
    public static final float WETLAND_LIMIT = 100;

    /** Whether the four nodes of the cell with this lowest corner are wetland at one shared water level. */
    public boolean marshCell(int corner) {
        int x = corner % SIZE;
        if (x + 1 >= SIZE || corner + SIZE >= level.length) return false;
        return wetland(corner) && wetland(corner + 1) && wetland(corner + SIZE) && wetland(corner + SIZE + 1)
                && level[corner] == level[corner + 1] && level[corner] == level[corner + SIZE] && level[corner] == level[corner + SIZE + 1];
    }

    /** A node on the filled floor of a lowland basin: wet ground at the water table. */
    public boolean wetland(int index) {
        return fill[index] > 0.5f && !ocean(index) && !pinned[index] && level[index] != DrainagePlanner.UNREACHED
                && !Float.isFinite(lakeLevels[index]) && waterLevel(index) <= WETLAND_LIMIT;
    }
    /** Land nodes that should have a downstream neighbour but do not. Expected to be zero. */
    public int anomalies() { return anomalies; }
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
    /** True when this node is the largest tributary of its parent; that channel alone merges tangentially. */
    public boolean mainTributary(int index) {
        int direction = directions[index];
        if (direction == 4) return false;
        int parent = index + (direction / 3 - 1) * SIZE + direction % 3 - 1;
        return upstream[parent] == 8 - direction;
    }
    public float waterfallPosition(int index) { return falls[index]; }

    private static float jitter(int seed, int x, int z) {
        return (MathUtil.rand(MathUtil.hash(seed, x, z)) * 2 - 1) * STEP * 0.18f;
    }
}
