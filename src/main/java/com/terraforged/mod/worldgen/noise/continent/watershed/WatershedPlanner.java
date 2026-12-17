package com.terraforged.mod.worldgen.noise.continent.watershed;

import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.mod.util.MathUtil;
import com.terraforged.mod.worldgen.noise.continent.river.WatershedCache;
import com.terraforged.noise.Module;
import com.terraforged.noise.Source;

import java.util.Arrays;

import it.unimi.dsi.fastutil.ints.IntHeapPriorityQueue;

public final class WatershedPlanner {
    private static final int SIZE = Watershed.SIZE;
    private static final int COUNT = SIZE * SIZE;
    private final double spacing;
    private final Module shape = Source.builder().seed(71933).frequency(2.7).octaves(3).simplex();
    private final Module relief = Source.builder().seed(19139).frequency(4.3).octaves(3).simplex();
    private final WatershedCache<Watershed> cache = new WatershedCache<>(16);
    private final WatershedCache.Factory<Watershed> factory = this::create;

    public WatershedPlanner(double spacing) {
        if (!Double.isFinite(spacing) || spacing < 512) throw new IllegalArgumentException("Invalid continent spacing");
        this.spacing = spacing;
    }

    public double spacing() { return spacing; }

    public double anchorX(int seed, int cellX, int cellZ) {
        int hash = MathUtil.hash(seed, cellX, cellZ);
        return cellX * spacing + (MathUtil.rand(hash) - 0.5) * spacing * 0.7;
    }

    public double anchorZ(int seed, int cellX, int cellZ) {
        int hash = MathUtil.hash(seed, cellX, cellZ);
        return cellZ * spacing + (MathUtil.rand(hash + 1777) - 0.5) * spacing * 0.7;
    }

    public long nearestDomain(int seed, double x, double z) {
        int cx = (int) Math.floor(x / spacing + 0.5);
        int cz = (int) Math.floor(z / spacing + 0.5);
        double distance = Double.POSITIVE_INFINITY;
        long nearest = 0;
        for (int dz = -2; dz <= 2; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                double px = anchorX(seed, cx + dx, cz + dz) - x;
                double pz = anchorZ(seed, cx + dx, cz + dz) - z;
                double candidate = px * px + pz * pz;
                long key = PosUtil.pack(cx + dx, cz + dz);
                if (candidate < distance || candidate == distance && key < nearest) {
                    distance = candidate;
                    nearest = key;
                }
            }
        }
        return nearest;
    }

    public Watershed get(int seed, int cellX, int cellZ) {
        return cache.get(seed, PosUtil.pack(cellX, cellZ), factory);
    }

    private Watershed create(int seed, long key) {
        int cx = PosUtil.unpackLeft(key);
        int cz = PosUtil.unpackRight(key);
        int hash = MathUtil.hash(seed, cx, cz);
        double centerX = anchorX(seed, cx, cz);
        double centerZ = anchorZ(seed, cx, cz);
        double radius = spacing * (0.65 + MathUtil.rand(hash + 1009) * 0.25);
        double[] bisectorX = new double[48];
        double[] bisectorZ = new double[48];
        double[] bisectorDistance = new double[48];
        int neighbor = 0;
        for (int dz = -3; dz <= 3; dz++) {
            for (int dx = -3; dx <= 3; dx++) {
                if (dx == 0 && dz == 0) continue;
                double px = anchorX(seed, cx + dx, cz + dz) - centerX;
                double pz = anchorZ(seed, cx + dx, cz + dz) - centerZ;
                double distance = Math.hypot(px, pz);
                bisectorX[neighbor] = px / distance;
                bisectorZ[neighbor] = pz / distance;
                bisectorDistance[neighbor++] = distance * 0.5;
            }
        }
        double angle = MathUtil.rand(hash + 311) * Math.PI * 2;
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        int lobes = 7;
        double[] lobeX = new double[lobes];
        double[] lobeZ = new double[lobes];
        double[] lobeCos = new double[lobes];
        double[] lobeSin = new double[lobes];
        double[] lobeMajor = new double[lobes];
        double[] lobeMinor = new double[lobes];
        double bend = (MathUtil.rand(hash + 919) - 0.5) * 0.65;
        double length = spacing * (0.70 + MathUtil.rand(hash + 821) * 0.35);
        for (int lobe = 0; lobe < lobes; lobe++) {
            double t = lobe / (double) (lobes - 1) * 2 - 1;
            double along = t * length * 0.5;
            double across = spacing * (bend * Math.sin(t * 2.4) + (MathUtil.rand(hash + 823 + lobe * 79) - 0.5) * 0.12);
            double lx = along * cos - across * sin;
            double lz = along * sin + across * cos;
            double positionScale = 1;
            for (int n = 0; n < neighbor; n++) {
                double projection = lx * bisectorX[n] + lz * bisectorZ[n];
                if (projection > 0) positionScale = Math.min(positionScale, Math.max(0, bisectorDistance[n] - spacing * 0.14) / projection);
            }
            positionScale = Math.min(positionScale, radius * 0.7 / Math.max(Math.abs(lx), Math.abs(lz)));
            lx *= positionScale;
            lz *= positionScale;
            double direction = angle + (MathUtil.rand(hash + 827 + lobe * 71) - 0.5) * 1.5;
            double lc = Math.cos(direction);
            double ls = Math.sin(direction);
            double major = spacing * (0.24 + MathUtil.rand(hash + 829 + lobe * 67) * 0.14);
            double minor = major * (0.65 + MathUtil.rand(hash + 839 + lobe * 61) * 0.30);
            double scale = 1;
            for (int n = 0; n < neighbor; n++) {
                double clearance = bisectorDistance[n] - lx * bisectorX[n] - lz * bisectorZ[n] - spacing * 0.075;
                double ax = major * (lc * bisectorX[n] + ls * bisectorZ[n]);
                double az = minor * (-ls * bisectorX[n] + lc * bisectorZ[n]);
                scale = Math.min(scale, Math.max(0, clearance) / Math.hypot(ax, az));
            }
            double extentX = Math.hypot(major * lc, minor * ls);
            double extentZ = Math.hypot(major * ls, minor * lc);
            scale = Math.min(scale, (radius * 0.85 - Math.abs(lx)) / extentX);
            scale = Math.min(scale, (radius * 0.85 - Math.abs(lz)) / extentZ);
            lobeX[lobe] = lx;
            lobeZ[lobe] = lz;
            lobeCos[lobe] = lc;
            lobeSin[lobe] = ls;
            lobeMajor[lobe] = Math.max(spacing * 0.001, major * scale);
            lobeMinor[lobe] = Math.max(spacing * 0.001, minor * scale);
        }
        float[] height = new float[COUNT];
        float[] filled = new float[COUNT];
        int[] parent = new int[COUNT];
        int[] flow = new int[COUNT];
        int[] order = new int[COUNT];
        boolean[] seen = new boolean[COUNT];
        Arrays.fill(parent, -1);
        IntHeapPriorityQueue heap = new IntHeapPriorityQueue(COUNT, (a, b) -> {
            int comparison = Float.compare(filled[a], filled[b]);
            return comparison == 0 ? Integer.compare(a, b) : comparison;
        });
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                int i = z * SIZE + x;
                double nx = x * 2.0 / (SIZE - 1) - 1;
                double nz = z * 2.0 / (SIZE - 1) - 1;
                double envelope = Double.POSITIVE_INFINITY;
                for (int lobe = 0; lobe < lobes; lobe++) {
                    double dx = nx * radius - lobeX[lobe];
                    double dz = nz * radius - lobeZ[lobe];
                    double px = (dx * lobeCos[lobe] + dz * lobeSin[lobe]) / lobeMajor[lobe];
                    double pz = (dz * lobeCos[lobe] - dx * lobeSin[lobe]) / lobeMinor[lobe];
                    envelope = Math.min(envelope, Math.hypot(px, pz));
                }
                float coast = shape.getValue(hash, (float) nx * 2.5f, (float) nz * 2.5f);
                float bays = shape.getValue(hash + 4729, (float) nx * 0.55f, (float) nz * 0.55f);
                double erosion = 0.04 + coast * 0.22 + Math.max(0, bays - 0.48) * 1.3;
                double land = 1 - envelope - erosion;
                double boundary = Math.max(Math.abs(nx), Math.abs(nz));
                land = Math.min(land, (0.94 - boundary) * 4);
                float terrain = relief.getValue(hash, (float) nx, (float) nz);
                height[i] = Watershed.SEA_LEVEL + (float) Math.max(-32, land * (96 + terrain * 140));
                double fade = Math.max(0, Math.min(1, (boundary - 0.88) / 0.08));
                fade = fade * fade * (3 - 2 * fade);
                height[i] += (float) (fade * (Watershed.SEA_LEVEL - 32 - height[i]));
                if (boundary >= 0.96) height[i] = Watershed.SEA_LEVEL - 32;
                double ownership = Double.POSITIVE_INFINITY;
                for (int n = 0; n < neighbor; n++) {
                    double inset = bisectorDistance[n] - nx * radius * bisectorX[n] - nz * radius * bisectorZ[n];
                    ownership = Math.min(ownership, inset);
                }
                double coastFade = Math.max(0, Math.min(1, (ownership / spacing - 0.04) / 0.025));
                coastFade = coastFade * coastFade * (3 - 2 * coastFade);
                height[i] = Watershed.SEA_LEVEL - 32 + (float) ((height[i] - Watershed.SEA_LEVEL + 32) * coastFade);
                filled[i] = Math.max(Watershed.SEA_LEVEL, height[i]);
                flow[i] = 1;
            }
        }
        int oceanCount = 0;
        for (int i = 0; i < COUNT; i++) {
            int x = i % SIZE;
            int z = i / SIZE;
            if (x == 0 || z == 0 || x == SIZE - 1 || z == SIZE - 1) {
                seen[i] = true;
                order[oceanCount++] = i;
            }
        }
        for (int cursor = 0; cursor < oceanCount; cursor++) {
            int index = order[cursor];
            flow[index] = 0;
            heap.enqueue(index);
            int x = index % SIZE;
            int z = index / SIZE;
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int bx = x + dx;
                    int bz = z + dz;
                    if (bx < 0 || bz < 0 || bx >= SIZE || bz >= SIZE) continue;
                    int next = bz * SIZE + bx;
                    if (seen[next] || height[next] > Watershed.SEA_LEVEL) continue;
                    seen[next] = true;
                    order[oceanCount++] = next;
                }
            }
        }
        int count = 0;
        while (!heap.isEmpty()) {
            int index = heap.dequeueInt();
            order[count++] = index;
            int x = index % SIZE;
            int z = index / SIZE;
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int bx = x + dx;
                    int bz = z + dz;
                    if ((dx == 0 && dz == 0) || bx < 0 || bz < 0 || bx >= SIZE || bz >= SIZE) continue;
                    int next = bz * SIZE + bx;
                    if (seen[next]) continue;
                    seen[next] = true;
                    parent[next] = index;
                    filled[next] = Math.max(height[next], filled[index]);
                    heap.enqueue(next);
                }
            }
        }
        for (int i = count - 1; i >= 0; i--) {
            int index = order[i];
            if (parent[index] >= 0) flow[parent[index]] += flow[index];
        }
        return new Watershed(centerX, centerZ, radius, height, filled, parent, flow);
    }

}
