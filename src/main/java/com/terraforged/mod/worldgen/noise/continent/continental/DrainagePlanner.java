package com.terraforged.mod.worldgen.noise.continent.continental;

import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.mod.worldgen.noise.continent.river.WatershedCache;

import com.terraforged.noise.util.NoiseUtil;

import java.util.Arrays;

/**
 * Plans drainage for one tile from bounded, globally reproducible work.
 *
 * A coarse lattice (every fourth node) solves depression spilling over a long horizon. Its result seeds the
 * fine lattice, which refines water levels near coasts and small basins and chooses the channel directions.
 * Water levels and tie-break keys are fixed-point integers, so every comparison is exact and independently
 * built tiles agree bit-for-bit.
 *
 * Every node with a finite level has a neighbour that is strictly lower in (level, order). Following those
 * neighbours therefore ends, after finitely many steps, at sea-level water or at a designated inland sea.
 */
public final class DrainagePlanner {
    /** Upstream horizon, in nodes, of the flow estimate. */
    public static final int HORIZON = 40;
    /** Flow value at which the estimate saturates. Flow never decreases downstream. */
    public static final int FLOW_LIMIT = HORIZON * HORIZON / 2;
    /** Fixed-point units per block of {@link DrainageTile#level(int)}. */
    public static final int UNIT = 16384;
    /** Level of a node that no ocean or inland sea reaches within the planning horizon. It has no channels. */
    public static final int UNREACHED = Integer.MAX_VALUE;

    static final int COARSE = 4;
    static final int COARSE_STEPS = 64;
    static final int FINE_STEPS = 16;
    static final int LAKE_RADIUS = 8;
    static final int SEA_RADIUS = 20;
    static final int SINK_RADIUS = 5;
    static final float MAX_INCISION = 20;

    private static final int COARSE_UNIT = UNIT / (COARSE * COARSE);
    private static final int SEA = 63;
    private static final int BORDER = 61;
    private static final int FINE_BLOCK = 32;
    private static final int COARSE_BLOCK = 16;
    private static final int SIZE = DrainageTile.SIZE + BORDER * 2;
    private static final int COARSE_MARGIN = 72;
    private static final int COARSE_SIZE = SIZE / COARSE + 1 + COARSE_MARGIN * 2;
    private static final int[] AXIS_X = {0, -1, 1, 0};
    private static final int[] AXIS_Z = {-1, 0, 0, 1};

    static {
        if ((DrainageTile.HALO + BORDER) % COARSE != 0 || SIZE % COARSE != 0) throw new ExceptionInInitializerError("Fine window must align with the coarse lattice");
        if (BORDER < HORIZON + 2 + FINE_STEPS + 1 || HORIZON < SEA_RADIUS * 2 || COARSE_MARGIN < SINK_RADIUS + COARSE_STEPS) throw new ExceptionInInitializerError("Planning halo too small");
        if ((DrainageTile.HALO + BORDER) % FINE_BLOCK != 0 || SIZE % FINE_BLOCK != 0) throw new ExceptionInInitializerError("Fine window must align with its sample blocks");
    }

    private final ContinentalField field;
    private final WatershedCache<DrainageTile> cache = new WatershedCache<>(64);
    private final WatershedCache.Factory<DrainageTile> factory = this::create;

    private final HeightBlocks fineHeights;
    private final HeightBlocks coarseHeights;

    public DrainagePlanner(ContinentalField field) {
        this.field = field;
        // One tile reads 25 fine and at most 169 coarse blocks; the capacities keep a 2x2 group of tiles resident.
        this.fineHeights = new HeightBlocks(field, DrainageTile.STEP, FINE_BLOCK, 72);
        this.coarseHeights = new HeightBlocks(field, DrainageTile.STEP * COARSE, COARSE_BLOCK, 400);
    }

    public DrainageTile get(int seed, int gridX, int gridZ) {
        return cache.get(seed, PosUtil.pack(Math.floorDiv(gridX, DrainageTile.CORE), Math.floorDiv(gridZ, DrainageTile.CORE)), factory);
    }

    private DrainageTile create(int seed, long key) {
        int originX = PosUtil.unpackLeft(key) * DrainageTile.CORE;
        int originZ = PosUtil.unpackRight(key) * DrainageTile.CORE;
        int minX = originX - DrainageTile.HALO - BORDER;
        int minZ = originZ - DrainageTile.HALO - BORDER;

        // ---- Coarse lattice: long-range spill solution ----
        int cs = COARSE_SIZE;
        int coarseX = Math.floorDiv(minX, COARSE) - COARSE_MARGIN;
        int coarseZ = Math.floorDiv(minZ, COARSE) - COARSE_MARGIN;
        float[] coarseHeight = new float[cs * cs];
        coarseHeights.fill(seed, coarseX, coarseZ, cs, coarseHeight);
        float[] incision = new float[cs * cs];
        int[] coarseLower = new int[cs * cs];
        int[] coarseLevel = new int[cs * cs];
        int[] coarseOrder = new int[cs * cs];
        boolean[] fixed = new boolean[cs * cs];
        Arrays.fill(coarseLevel, UNREACHED);
        Arrays.fill(coarseOrder, Integer.MAX_VALUE);
        for (int z = 1; z < cs - 1; z++) {
            for (int x = 1; x < cs - 1; x++) {
                int i = z * cs + x;
                float h = coarseHeight[i];
                if (h <= SEA) {
                    coarseLevel[i] = SEA * COARSE_UNIT;
                    coarseOrder[i] = 0;
                    fixed[i] = true;
                    continue;
                }
                float low = h;
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) low = Math.min(low, coarseHeight[i + dz * cs + dx]);
                incision[i] = Math.min(MAX_INCISION, 0.5f * (h - Math.max(SEA, low)));
                coarseLower[i] = (int) Math.floor((double) (h - incision[i]) * COARSE_UNIT);
            }
        }
        for (int z = COARSE_MARGIN - COARSE_STEPS; z < cs - COARSE_MARGIN + COARSE_STEPS; z++) {
            for (int x = COARSE_MARGIN - COARSE_STEPS; x < cs - COARSE_MARGIN + COARSE_STEPS; x++) {
                int i = z * cs + x;
                if (fixed[i]) continue;
                float depth = inlandSeaDepth(seed, coarseX + x, coarseZ + z, coarseHeight, cs, i);
                if (depth <= 0) continue;
                coarseLevel[i] = (int) Math.floor((double) (coarseHeight[i] + depth) * COARSE_UNIT);
                coarseOrder[i] = 0;
                fixed[i] = true;
            }
        }
        int[] coarseCost = new int[cs * cs];
        for (int z = 0; z < cs; z++) for (int x = 0; x < cs; x++) {
            coarseCost[z * cs + x] = coarseCost(seed, coarseX + x, coarseZ + z);
        }
        int[] levelBuffer = coarseLevel.clone();
        int[] orderBuffer = coarseOrder.clone();
        // A pass that changes nothing would be repeated unchanged by every later pass over its shrinking range,
        // so stopping there gives the same result as running them all.
        boolean changed = true;
        for (int iteration = 1; iteration <= COARSE_STEPS && changed; iteration++) {
            int from = COARSE_MARGIN - COARSE_STEPS + iteration;
            int to = cs - from;
            changed = false;
            for (int z = from; z < to; z++) {
                for (int x = from; x < to; x++) {
                    int i = z * cs + x;
                    int level = coarseLevel[i];
                    int order = coarseOrder[i];
                    // A node already resting on its own ground cannot improve.
                    if (!fixed[i] && (level != coarseLower[i] || order != 0)) {
                        int bestLevel = UNREACHED;
                        int bestOrder = Integer.MAX_VALUE;
                        for (int n = 0; n < 4; n++) {
                            int j = i + AXIS_Z[n] * cs + AXIS_X[n];
                            int candidate = coarseLevel[j];
                            if (candidate == UNREACHED) continue;
                            int candidateOrder = coarseOrder[j] + coarseCost[i] + coarseCost[j];
                            if (candidate < bestLevel || candidate == bestLevel && candidateOrder < bestOrder) {
                                bestLevel = candidate;
                                bestOrder = candidateOrder;
                            }
                        }
                        if (bestLevel != UNREACHED) {
                            if (coarseLower[i] > bestLevel) {
                                bestLevel = coarseLower[i];
                                bestOrder = 0;
                            }
                            if (bestLevel < level || bestLevel == level && bestOrder < order) {
                                level = bestLevel;
                                order = bestOrder;
                                changed = true;
                            }
                        }
                    }
                    levelBuffer[i] = level;
                    orderBuffer[i] = order;
                }
            }
            int[] swap = coarseLevel;
            coarseLevel = levelBuffer;
            levelBuffer = swap;
            swap = coarseOrder;
            coarseOrder = orderBuffer;
            orderBuffer = swap;
        }
        // ---- Fine lattice ----
        int count = SIZE * SIZE;
        float[] height = new float[count];
        fineHeights.fill(seed, minX, minZ, SIZE, height);
        float[] resistance = new float[count];
        int[] lower = new int[count];
        int[] level = new int[count];
        long[] order = new long[count];
        boolean[] pinned = new boolean[count];
        for (int z = 0; z < SIZE; z++) {
            int gz = minZ + z;
            int cz = Math.floorDiv(gz, COARSE);
            int tz = gz - cz * COARSE;
            int rowA = (cz - coarseZ) * cs;
            int rowB = rowA + (tz == 0 ? 0 : cs);
            for (int x = 0; x < SIZE; x++) {
                int i = z * SIZE + x;
                int gx = minX + x;
                int cx = Math.floorDiv(gx, COARSE);
                int tx = gx - cx * COARSE;
                int a = rowA + cx - coarseX;
                int b = a + (tx == 0 ? 0 : 1);
                int c = rowB + cx - coarseX;
                int d = c + (tx == 0 ? 0 : 1);
                float h = height[i];
                int hash = NoiseUtil.hash(seed + 19377, NoiseUtil.hash(gx, gz));
                resistance[i] = 0.5f + (hash & 0x7fffffff) / (float) Integer.MAX_VALUE;
                if (h <= SEA) {
                    level[i] = SEA * UNIT;
                    pinned[i] = true;
                    continue;
                }
                float fx = tx / (float) COARSE;
                float fz = tz / (float) COARSE;
                float cut = (incision[a] * (1 - fx) + incision[b] * fx) * (1 - fz) + (incision[c] * (1 - fx) + incision[d] * fx) * fz;
                lower[i] = Math.max(SEA * UNIT, (int) Math.floor((double) (h - cut) * UNIT));
                if (tx == 0 && tz == 0 && fixed[a]) {
                    level[i] = coarseLevel[a] * (UNIT / COARSE_UNIT);
                    pinned[i] = true;
                    continue;
                }
                int la = coarseLevel[a], lb = coarseLevel[b], lc = coarseLevel[c], ld = coarseLevel[d];
                if (la == UNREACHED || lb == UNREACHED || lc == UNREACHED || ld == UNREACHED) {
                    level[i] = UNREACHED;
                    order[i] = Long.MAX_VALUE;
                    continue;
                }
                level[i] = (COARSE - tx) * (COARSE - tz) * la + tx * (COARSE - tz) * lb + (COARSE - tx) * tz * lc + tx * tz * ld;
                // Inside a coarse pool the fine lattice keeps the pool's level, so refinement cannot lower part
                // of one water body and leave a step across it.
                if (la == lb && la == lc && la == ld) lower[i] = Math.max(lower[i], level[i]);
                // Ties in level fall back to the interpolated coarse order, and exact ties in both to the
                // distance from the nearest coarse node. Together these leave no node without a lower neighbour.
                long distance = (long) (COARSE - tx) * (COARSE - tz) * coarseOrder[a] + (long) tx * (COARSE - tz) * coarseOrder[b]
                        + (long) (COARSE - tx) * tz * coarseOrder[c] + (long) tx * tz * coarseOrder[d];
                int local = Math.min(tx, COARSE - tx) + Math.min(tz, COARSE - tz);
                order[i] = distance * 64 + local;
            }
        }
        int[] cost = new int[count];
        // Scaled so that a fine step costs about as much order as the coarse solution assigns to the same distance.
        for (int i = 0; i < count; i++) cost[i] = (int) (resistance[i] * 8064);
        int[] fineLevelBuffer = level.clone();
        long[] fineOrderBuffer = order.clone();
        changed = true;
        for (int iteration = 1; iteration <= FINE_STEPS && changed; iteration++) {
            changed = false;
            for (int z = iteration; z < SIZE - iteration; z++) {
                for (int x = iteration; x < SIZE - iteration; x++) {
                    int i = z * SIZE + x;
                    int current = level[i];
                    long currentOrder = order[i];
                    if (!pinned[i] && (current != lower[i] || currentOrder != 0)) {
                        int bestLevel = UNREACHED;
                        long bestOrder = Long.MAX_VALUE;
                        for (int dz = -1; dz <= 1; dz++) {
                            for (int dx = -1; dx <= 1; dx++) {
                                if (dx == 0 && dz == 0) continue;
                                int j = i + dz * SIZE + dx;
                                int candidate = level[j];
                                if (candidate > bestLevel || candidate == UNREACHED) continue;
                                long candidateOrder = order[j] + edgeCost(cost[i], cost[j], dx != 0 && dz != 0);
                                if (candidate < bestLevel || candidateOrder < bestOrder) {
                                    bestLevel = candidate;
                                    bestOrder = candidateOrder;
                                }
                            }
                        }
                        if (bestLevel != UNREACHED) {
                            if (lower[i] > bestLevel) {
                                bestLevel = lower[i];
                                bestOrder = 0;
                            }
                            if (bestLevel < current || bestLevel == current && bestOrder < currentOrder) {
                                current = bestLevel;
                                currentOrder = bestOrder;
                                changed = true;
                            }
                        }
                    }
                    fineLevelBuffer[i] = current;
                    fineOrderBuffer[i] = currentOrder;
                }
            }
            int[] swap = level;
            level = fineLevelBuffer;
            fineLevelBuffer = swap;
            long[] swapOrder = order;
            order = fineOrderBuffer;
            fineOrderBuffer = swapOrder;
        }

        // ---- Directions ----
        byte[] directions = new byte[count];
        Arrays.fill(directions, (byte) 4);
        int anomalies = 0;
        int routed = FINE_STEPS + 1;
        for (int z = routed; z < SIZE - routed; z++) {
            for (int x = routed; x < SIZE - routed; x++) {
                int i = z * SIZE + x;
                if (pinned[i] || level[i] == UNREACHED) continue;
                int best = -1;
                float bestScore = Float.POSITIVE_INFINITY;
                long bestOrder = Long.MAX_VALUE;
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx == 0 && dz == 0) continue;
                        int j = i + dz * SIZE + dx;
                        if (!below(level, order, j, i)) continue;
                        boolean diagonal = dx != 0 && dz != 0;
                        // A diagonal is used only towards the lowest corner of its cell, so channels never cross.
                        if (diagonal && (!below(level, order, j, i + dx) || !below(level, order, j, i + dz * SIZE))) continue;
                        // Among the neighbours that are lower, follow the lowest ground.
                        float score = height[j] + 0.05f * (diagonal ? 1.41421356f : 1) * (resistance[i] + resistance[j]);
                        long candidateOrder = order[j] + edgeCost(cost[i], cost[j], diagonal);
                        if (score < bestScore || score == bestScore && candidateOrder < bestOrder) {
                            best = j;
                            bestScore = score;
                            bestOrder = candidateOrder;
                        }
                    }
                }
                if (best < 0) {
                    anomalies++;
                    continue;
                }
                directions[i] = (byte) ((best / SIZE - z + 1) * 3 + best % SIZE - x + 1);
            }
        }

        // ---- Flow estimate: upstream node count and longest upstream chain within the horizon ----
        int[] current = new int[count];
        int[] next = new int[count];
        byte[] depth = new byte[count];
        byte[] nextDepth = new byte[count];
        byte[] rain = new byte[count];
        for (int i = 0; i < count; i++) rain[i] = (byte) (height[i] > SEA && level[i] != UNREACHED ? 1 : 0);
        for (int i = 0; i < count; i++) current[i] = rain[i];
        for (int iteration = 0; iteration < HORIZON; iteration++) {
            for (int i = 0; i < count; i++) next[i] = rain[i];
            Arrays.fill(nextDepth, (byte) 0);
            for (int z = routed; z < SIZE - routed; z++) {
                for (int x = routed; x < SIZE - routed; x++) {
                    int i = z * SIZE + x;
                    int direction = directions[i];
                    if (direction == 4) continue;
                    int target = i + (direction / 3 - 1) * SIZE + direction % 3 - 1;
                    next[target] += current[i];
                    if (depth[i] >= nextDepth[target]) nextDepth[target] = (byte) (depth[i] + 1);
                }
            }
            int[] swap = current;
            current = next;
            next = swap;
            byte[] swapDepth = depth;
            depth = nextDepth;
            nextDepth = swapDepth;
        }
        for (int i = 0; i < count; i++) {
            int d = depth[i];
            current[i] = d >= HORIZON ? FLOW_LIMIT : Math.min(FLOW_LIMIT, Math.max(current[i], (int) ((long) FLOW_LIMIT * d * d * d / (HORIZON * HORIZON * HORIZON))));
        }

        // ---- Stored tile ----
        int stored = DrainageTile.SIZE * DrainageTile.SIZE;
        float[] storedHeight = new float[stored];
        int[] storedLevel = new int[stored];
        long[] storedOrder = new long[stored];
        int[] storedFlow = new int[stored];
        byte[] storedDirections = new byte[stored];
        boolean[] storedPinned = new boolean[stored];
        for (int z = 0; z < DrainageTile.SIZE; z++) {
            int source = (z + BORDER) * SIZE + BORDER;
            int target = z * DrainageTile.SIZE;
            System.arraycopy(height, source, storedHeight, target, DrainageTile.SIZE);
            System.arraycopy(level, source, storedLevel, target, DrainageTile.SIZE);
            System.arraycopy(order, source, storedOrder, target, DrainageTile.SIZE);
            System.arraycopy(current, source, storedFlow, target, DrainageTile.SIZE);
            System.arraycopy(directions, source, storedDirections, target, DrainageTile.SIZE);
            System.arraycopy(pinned, source, storedPinned, target, DrainageTile.SIZE);
        }
        int[] upstreamDirections = new int[stored];
        Arrays.fill(upstreamDirections, 4);
        for (int z = 0; z < DrainageTile.SIZE; z++) {
            for (int x = 0; x < DrainageTile.SIZE; x++) {
                int index = (z + BORDER) * SIZE + x + BORDER;
                int best = -1;
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx == 0 && dz == 0) continue;
                        int candidate = index + dz * SIZE + dx;
                        int direction = directions[candidate];
                        if (direction == 4 || candidate + (direction / 3 - 1) * SIZE + direction % 3 - 1 != index) continue;
                        if (best < 0 || current[candidate] > current[best]
                                || current[candidate] == current[best] && candidate < best) best = candidate;
                    }
                }
                if (best >= 0) upstreamDirections[z * DrainageTile.SIZE + x] =
                        (best / SIZE - index / SIZE + 1) * 3 + best % SIZE - index % SIZE + 1;
            }
        }
        float[] lakeLevels = new float[stored];
        float[] fill = new float[stored];
        lakes(seed, minX, minZ, height, level, pinned, SIZE, BORDER, lakeLevels, fill);
        return new DrainageTile(originX - DrainageTile.HALO, originZ - DrainageTile.HALO, storedHeight, storedLevel, storedOrder,
                storedFlow, storedDirections, storedPinned, lakeLevels, fill, seed, upstreamDirections, anomalies);
    }

    /**
     * Routing cost of a coarse node. It varies smoothly over several nodes, so routes across level ground wander
     * around costly patches rather than running straight along the lattice.
     */
    private static int coarseCost(int seed, int x, int z) {
        int cx = Math.floorDiv(x, 3), cz = Math.floorDiv(z, 3);
        float tx = (x - cx * 3) / 3f, tz = (z - cz * 3) / 3f;
        float a = patch(seed, cx, cz), b = patch(seed, cx + 1, cz), c = patch(seed, cx, cz + 1), d = patch(seed, cx + 1, cz + 1);
        float value = (a * (1 - tx) + b * tx) * (1 - tz) + (c * (1 - tx) + d * tx) * tz;
        return 8 + (int) (value * value * 56) + (NoiseUtil.hash(seed + 40507, NoiseUtil.hash(x, z)) & 7);
    }

    private static float patch(int seed, int x, int z) {
        return (NoiseUtil.hash(seed + 51713, NoiseUtil.hash(x, z)) & 0xffff) / 65535f;
    }

    private static boolean below(int[] level, long[] order, int a, int b) {
        return level[a] < level[b] || level[a] == level[b] && order[a] < order[b];
    }

    private static int edgeCost(int a, int b, boolean diagonal) {
        int cost = a + b;
        return diagonal ? cost * 181 >> 7 : cost;
    }

    /**
     * Depth of the inland sea that terminates drainage at a coarse node, or 0 when it is not one. A node qualifies
     * when it is the lowest land within {@link #SINK_RADIUS} coarse steps, no ocean lies within that radius, the
     * surrounding ring stands well above it, and its seeded hash selects it.
     */
    private static float inlandSeaDepth(int seed, int gx, int gz, float[] height, int size, int index) {
        int hash = NoiseUtil.hash(seed + 77003, NoiseUtil.hash(gx, gz));
        if ((hash & 3) != 0) return 0;
        float h = height[index];
        float ring = Float.POSITIVE_INFINITY;
        for (int dz = -SINK_RADIUS; dz <= SINK_RADIUS; dz++) {
            for (int dx = -SINK_RADIUS; dx <= SINK_RADIUS; dx++) {
                if (dx == 0 && dz == 0) continue;
                float other = height[index + dz * size + dx];
                if (other <= SEA || other < h || other == h && (dz < 0 || dz == 0 && dx < 0)) return 0;
                if (Math.max(Math.abs(dx), Math.abs(dz)) == SINK_RADIUS) ring = Math.min(ring, other);
            }
        }
        if (ring - h < 10) return 0;
        return Math.min(ring - h - 4, 5 + ((hash >>> 8) & 7));
    }

    /**
     * Publishes flat water bodies and filled basins for the stored nodes.
     *
     * A basin is every node below one water level that is connected to its lowest node. It is published as a lake
     * only when the whole basin lies within the search radius and every node in it carries exactly that level;
     * otherwise, and for basins that the seeded hash assigns to wetland, {@code fill} receives the depth by which
     * the ground is raised to the water level instead. Inland seas use a larger radius and are always water.
     */
    static void lakes(int seed, int minX, int minZ, float[] height, int[] level, boolean[] pinned, int size, int border,
                      float[] lakeLevels, float[] fill) {
        Arrays.fill(lakeLevels, Float.NaN);
        int storedSize = size - border * 2;
        int[] visited = new int[height.length];
        int[] queue = new int[(SEA_RADIUS * 2 + 1) * (SEA_RADIUS * 2 + 1)];
        int marker = 0;
        for (int z = border - SEA_RADIUS; z < size - border + SEA_RADIUS; z++) {
            for (int x = border - SEA_RADIUS; x < size - border + SEA_RADIUS; x++) {
                int root = z * size + x;
                if (level[root] == UNREACHED || height[root] <= SEA) continue;
                float water = level[root] / (float) UNIT;
                boolean sea = pinned[root];
                if (!sea) {
                    if (water < height[root] + 1) continue;
                    if (Math.abs(x - border - storedSize / 2) > storedSize / 2 + LAKE_RADIUS
                            || Math.abs(z - border - storedSize / 2) > storedSize / 2 + LAKE_RADIUS) continue;
                    boolean lowest = true;
                    for (int dz = -1; dz <= 1 && lowest; dz++) for (int dx = -1; dx <= 1; dx++) {
                        int other = root + dz * size + dx;
                        if (other != root && lowerGround(height, other, root)) { lowest = false; break; }
                    }
                    if (!lowest) continue;
                    if ((NoiseUtil.hash(seed + 60013, NoiseUtil.hash(minX + x, minZ + z)) & 7) < 3) continue;
                }
                int radius = sea ? SEA_RADIUS : LAKE_RADIUS;
                int count = 1;
                queue[0] = root;
                visited[root] = ++marker;
                boolean valid = true;
                for (int cursor = 0; cursor < count && valid; cursor++) {
                    int index = queue[cursor];
                    int px = index % size;
                    int pz = index / size;
                    if (Math.abs(px - x) == radius || Math.abs(pz - z) == radius || level[index] != level[root]
                            || !sea && index != root && lowerGround(height, index, root)) {
                        valid = false;
                        break;
                    }
                    for (int dz = -1; dz <= 1; dz++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int next = index + dz * size + dx;
                            if (visited[next] == marker || height[next] >= water) continue;
                            visited[next] = marker;
                            queue[count++] = next;
                        }
                    }
                }
                if (!valid) count = sea ? 1 : 0;
                for (int i = 0; i < count; i++) {
                    int index = queue[i];
                    int px = index % size - border;
                    int pz = index / size - border;
                    if (px < 0 || pz < 0 || px >= storedSize || pz >= storedSize) continue;
                    lakeLevels[pz * storedSize + px] = water;
                }
            }
        }
        for (int z = 0; z < storedSize; z++) {
            for (int x = 0; x < storedSize; x++) {
                int source = (z + border) * size + x + border;
                int target = z * storedSize + x;
                if (level[source] == UNREACHED || height[source] <= SEA || Float.isFinite(lakeLevels[target])) continue;
                fill[target] = Math.max(0, level[source] / (float) UNIT - height[source]);
            }
        }
    }

    private static boolean lowerGround(float[] height, int a, int b) {
        return height[a] < height[b] || height[a] == height[b] && a < b;
    }
}
