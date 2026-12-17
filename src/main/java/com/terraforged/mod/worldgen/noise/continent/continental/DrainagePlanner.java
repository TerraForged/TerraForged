package com.terraforged.mod.worldgen.noise.continent.continental;

import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.mod.worldgen.noise.continent.river.WatershedCache;

import java.util.Arrays;

public final class DrainagePlanner {
    public static final int HORIZON = 24;
    private static final int LAKE_RADIUS = 8;
    private static final int BORDER = HORIZON + DrainageTile.HALO + 3;
    private static final int SIZE = DrainageTile.CORE + BORDER * 2;
    private final ContinentalField field;
    private final WatershedCache<DrainageTile> cache = new WatershedCache<>(64);
    private final WatershedCache.Factory<DrainageTile> factory = this::create;

    public DrainagePlanner(ContinentalField field) { this.field = field; }

    public DrainageTile get(int seed, int gridX, int gridZ) {
        return cache.get(seed, PosUtil.pack(Math.floorDiv(gridX, DrainageTile.CORE), Math.floorDiv(gridZ, DrainageTile.CORE)), factory);
    }

    private DrainageTile create(int seed, long key) {
        int originX = PosUtil.unpackLeft(key) * DrainageTile.CORE;
        int originZ = PosUtil.unpackRight(key) * DrainageTile.CORE;
        int minX = originX - BORDER;
        int minZ = originZ - BORDER;
        float[] height = new float[SIZE * SIZE];
        byte[] directions = new byte[height.length];
        int[] current = new int[height.length];
        int[] next = new int[height.length];
        Arrays.fill(directions, (byte) 4);
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                int i = z * SIZE + x;
                height[i] = field.elevation(seed, (double) (minX + x) * DrainageTile.STEP, (double) (minZ + z) * DrainageTile.STEP);
                current[i] = height[i] > 63 ? 1 : 0;
            }
        }
        for (int z = 1; z < SIZE - 1; z++) {
            for (int x = 1; x < SIZE - 1; x++) {
                int i = z * SIZE + x;
                if (height[i] <= 63) continue;
                int best = i;
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int candidate = i + dz * SIZE + dx;
                        int comparison = Float.compare(height[candidate], height[best]);
                        if (comparison < 0 || comparison == 0 && candidate < best) best = candidate;
                    }
                }
                directions[i] = (byte) ((best / SIZE - z + 1) * 3 + best % SIZE - x + 1);
            }
        }
        for (int iteration = 0; iteration < HORIZON; iteration++) {
            for (int i = 0; i < next.length; i++) next[i] = height[i] > 63 ? 1 : 0;
            for (int z = 1; z < SIZE - 1; z++) {
                for (int x = 1; x < SIZE - 1; x++) {
                    int i = z * SIZE + x;
                    int direction = directions[i];
                    if (direction != 4) next[i + (direction / 3 - 1) * SIZE + direction % 3 - 1] += current[i];
                }
            }
            int[] swap = current;
            current = next;
            next = swap;
        }
        int count = DrainageTile.SIZE * DrainageTile.SIZE;
        float[] storedHeight = new float[count];
        int[] storedFlow = new int[count];
        byte[] storedDirections = new byte[count];
        for (int z = 0; z < DrainageTile.SIZE; z++) {
            int source = (z + BORDER - DrainageTile.HALO) * SIZE + BORDER - DrainageTile.HALO;
            int target = z * DrainageTile.SIZE;
            System.arraycopy(height, source, storedHeight, target, DrainageTile.SIZE);
            System.arraycopy(current, source, storedFlow, target, DrainageTile.SIZE);
            System.arraycopy(directions, source, storedDirections, target, DrainageTile.SIZE);
        }
        float[] lakeLevels = lakes(height, directions);
        return new DrainageTile(originX - DrainageTile.HALO, originZ - DrainageTile.HALO, storedHeight, storedFlow, storedDirections, lakeLevels);
    }
    private static float[] lakes(float[] height, byte[] directions) {
        float[] levels = new float[DrainageTile.SIZE * DrainageTile.SIZE];
        Arrays.fill(levels, Float.NaN);
        int[] visited = new int[height.length];
        int[] queue = new int[(LAKE_RADIUS * 2 + 1) * (LAKE_RADIUS * 2 + 1)];
        int marker = 0;
        int storedMin = BORDER - DrainageTile.HALO;
        int storedMax = storedMin + DrainageTile.SIZE;
        for (int z = storedMin - LAKE_RADIUS; z < storedMax + LAKE_RADIUS; z++) {
            for (int x = storedMin - LAKE_RADIUS; x < storedMax + LAKE_RADIUS; x++) {
                int root = z * SIZE + x;
                if (directions[root] != 4 || height[root] <= 63) continue;
                float level = height[root] + 4;
                int count = 1;
                queue[0] = root;
                visited[root] = ++marker;
                boolean valid = true;
                for (int cursor = 0; cursor < count && valid; cursor++) {
                    int index = queue[cursor];
                    int px = index % SIZE;
                    int pz = index / SIZE;
                    int comparison = Float.compare(height[index], height[root]);
                    if (Math.abs(px - x) == LAKE_RADIUS || Math.abs(pz - z) == LAKE_RADIUS
                            || comparison < 0 || comparison == 0 && index < root) {
                        valid = false;
                        break;
                    }
                    for (int dz = -1; dz <= 1; dz++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int next = index + dz * SIZE + dx;
                            if (visited[next] == marker || height[next] >= level) continue;
                            visited[next] = marker;
                            queue[count++] = next;
                        }
                    }
                }
                if (!valid) continue;
                for (int i = 0; i < count; i++) {
                    int index = queue[i];
                    int px = index % SIZE - storedMin;
                    int pz = index / SIZE - storedMin;
                    if (px < 0 || pz < 0 || px >= DrainageTile.SIZE || pz >= DrainageTile.SIZE) continue;
                    int target = pz * DrainageTile.SIZE + px;
                    if (!Float.isFinite(levels[target]) || level < levels[target]) levels[target] = level;
                }
            }
        }
        return levels;
    }

}
