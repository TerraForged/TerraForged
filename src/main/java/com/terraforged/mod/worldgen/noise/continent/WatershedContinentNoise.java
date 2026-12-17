package com.terraforged.mod.worldgen.noise.continent;

import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.heightmap.ControlPoints;
import com.terraforged.engine.world.terrain.TerrainType;
import com.terraforged.mod.worldgen.noise.IContinentNoise;
import com.terraforged.mod.worldgen.noise.NoiseSample;
import com.terraforged.mod.worldgen.noise.continent.watershed.Watershed;
import com.terraforged.mod.worldgen.noise.continent.watershed.WatershedPlanner;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import com.terraforged.mod.util.MathUtil;

public final class WatershedContinentNoise implements IContinentNoise {
    public static final double SPACING = 8192;
    private static final double SHEAR_SCALE = SPACING * 1.3;
    private static final double SHEAR_STRENGTH = SPACING * 0.22;
    private final TerrainLevels levels;
    private final GeneratorContext context;
    private final ControlPoints controlPoints;
    private final WatershedPlanner planner = new WatershedPlanner(SPACING);
    private final ThreadLocal<Lookup> local = ThreadLocal.withInitial(Lookup::new);

    public WatershedContinentNoise(TerrainLevels levels, GeneratorContext context) {
        this.levels = levels;
        this.context = context;
        this.controlPoints = new ControlPoints(context.settings.world.controlPoints);
    }

    @Override
    public GeneratorContext getContext() {
        return context;
    }

    @Override
    public ControlPoints getControlPoints() {
        return controlPoints;
    }

    @Override
    public void sampleContinent(int seed, float x, float z, NoiseSample sample) {
        double u = forwardX(seed, x, z);
        double v = forwardZ(seed, u, z);
        sampleContinent(seed, u, v, sample);
    }

    private void sampleContinent(int seed, double x, double z, NoiseSample sample) {
        var lookup = lookup(seed, x, z);
        float elevation = lookup.plan.elevation(x, z);
        float lake = lookup.plan.lakeLevel(x, z);
        float relief = (Float.isFinite(lake) ? Math.max(elevation, lake) : elevation) - Watershed.SEA_LEVEL;
        sample.continentCentre = PosUtil.pack(lookup.x, lookup.z);
        sample.continentNoise = Math.max(0, Math.min(1, ContinentPoints.BEACH + relief / 80f));
        sample.baseNoise = Math.max(0, relief / levels.baseHeight);
        sample.terrainType = ContinentPoints.getTerrainType(sample.continentNoise);
    }

    @Override
    public void sampleRiver(int seed, float x, float z, NoiseSample sample) {
        double u = forwardX(seed, x, z);
        double v = forwardZ(seed, u, z);
        sampleRiver(seed, u, v, sample);
    }

    private void sampleRiver(int seed, double x, double z, NoiseSample sample) {
        sample.riverNoise = 1;
        var plan = lookup(seed, x, z).plan;
        if (!plan.contains(x, z)) return;
        float elevation = plan.elevation(x, z);
        float water = plan.lakeLevel(x, z);
        if (elevation <= Watershed.SEA_LEVEL && !Float.isFinite(water)) return;
        float height = sample.heightNoise * levels.maxY;
        float target = height;
        float waterTarget = Float.POSITIVE_INFINITY;
        float mask = 1;
        boolean lake = Float.isFinite(water);
        if (lake) {
            waterTarget = water + levels.seaLevel - Watershed.SEA_LEVEL;
            target = Math.min(target, Math.min(elevation + levels.seaLevel - Watershed.SEA_LEVEL, waterTarget - 2));
            sample.heightNoise = target / levels.maxY;
            sample.riverNoise = 0;
            sample.baseNoise = (waterTarget - levels.seaLevel) / levels.baseHeight;
            sample.terrainType = TerrainType.LAKE;
            return;
        }
        int gx = (int) Math.floor((x - plan.minX()) / plan.step());
        int gz = (int) Math.floor((z - plan.minZ()) / plan.step());
        for (int iz = Math.max(0, gz - 2); iz <= Math.min(plan.size() - 1, gz + 2); iz++) {
            for (int ix = Math.max(0, gx - 2); ix <= Math.min(plan.size() - 1, gx + 2); ix++) {
                int index = iz * plan.size() + ix;
                int parent = plan.parent(index);
                if (parent < 0 || plan.flow(index) < 8 || plan.ocean(index)) continue;
                double ax = plan.x(index);
                double az = plan.z(index);
                double bx = plan.x(parent);
                double bz = plan.z(parent);
                float startWidth = plan.width(index);
                float endWidth = plan.width(parent);
                double padding = Math.max(startWidth, endWidth) * 3 + plan.step() * (4.0 / 27.0);
                if (x < Math.min(ax, bx) - padding || x > Math.max(ax, bx) + padding
                        || z < Math.min(az, bz) - padding || z > Math.max(az, bz) + padding) continue;
                long nearest = projectCurve(plan, index, parent, x, z);
                float distanceSquared = Float.intBitsToFloat((int) (nearest >>> 32));
                float t = Float.intBitsToFloat((int) nearest);
                float width = startWidth + t * (endWidth - startWidth);
                float valley = width * 3;
                if (distanceSquared >= valley * valley) continue;
                float distance = (float) Math.sqrt(distanceSquared);
                float level = (float) (plan.filled(index) + t * (plan.filled(parent) - plan.filled(index)))
                        + levels.seaLevel - Watershed.SEA_LEVEL;
                float alpha = Math.max(0, (distance - width) / (valley - width));
                target = Math.min(target, level - 3 + alpha * Math.max(0, height - level + 3));
                mask = Math.min(mask, alpha);
                if (distance <= width) waterTarget = Math.min(waterTarget, level);
            }
        }
        sample.heightNoise = target / levels.maxY;
        sample.riverNoise = mask;
        if (Float.isFinite(waterTarget)) {
            sample.baseNoise = (waterTarget - levels.seaLevel) / levels.baseHeight;
            sample.terrainType = TerrainType.RIVER;
        }
    }

    private static long projectCurve(Watershed plan, int index, int parent, double x, double z) {
        double ax = plan.x(index);
        double az = plan.z(index);
        double bx = plan.x(parent);
        double bz = plan.z(parent);
        double tx0 = plan.tangentX(index);
        double tz0 = plan.tangentZ(index);
        double tx1 = plan.tangentX(parent);
        double tz1 = plan.tangentZ(parent);
        double previousX = ax;
        double previousZ = az;
        double nearest = Double.POSITIVE_INFINITY;
        float projection = 0;
        for (int segment = 1; segment <= 8; segment++) {
            double t = segment / 8.0;
            double t2 = t * t;
            double t3 = t2 * t;
            double h00 = 2 * t3 - 3 * t2 + 1;
            double h10 = t3 - 2 * t2 + t;
            double h01 = -2 * t3 + 3 * t2;
            double h11 = t3 - t2;
            double nextX = h00 * ax + h10 * tx0 + h01 * bx + h11 * tx1;
            double nextZ = h00 * az + h10 * tz0 + h01 * bz + h11 * tz1;
            double dx = nextX - previousX;
            double dz = nextZ - previousZ;
            double length = dx * dx + dz * dz;
            double fraction = length == 0 ? 0 : Math.max(0, Math.min(1, ((x - previousX) * dx + (z - previousZ) * dz) / length));
            double px = x - previousX - fraction * dx;
            double pz = z - previousZ - fraction * dz;
            double distance = px * px + pz * pz;
            if (distance < nearest) {
                nearest = distance;
                projection = (float) ((segment - 1 + fraction) / 8.0);
            }
            previousX = nextX;
            previousZ = nextZ;
        }
        return (long) Float.floatToRawIntBits((float) nearest) << 32
                | Integer.toUnsignedLong(Float.floatToRawIntBits(projection));
    }

    public double forwardX(int seed, double x, double z) {
        return x + displacementX(seed, z);
    }

    public double forwardZ(int seed, double u, double z) {
        return z + displacementZ(seed, u);
    }

    public double inverseZ(int seed, double u, double v) {
        return v - displacementZ(seed, u);
    }

    public double inverseX(int seed, double u, double v) {
        return u - displacementX(seed, inverseZ(seed, u, v));
    }

    private double displacementX(int seed, double z) {
        return displacement(seed + 483781, z);
    }

    private double displacementZ(int seed, double u) {
        return displacement(seed + 907931, u);
    }

    private static double displacement(int seed, double coordinate) {
        double scaled = coordinate / SHEAR_SCALE;
        int lattice = (int) Math.floor(scaled);
        double t = scaled - lattice;
        double alpha = t * t * (3 - 2 * t);
        double a = MathUtil.rand(MathUtil.hash(seed, lattice, 0)) * 2.0 - 1.0;
        double b = MathUtil.rand(MathUtil.hash(seed, lattice + 1, 0)) * 2.0 - 1.0;
        return (a + alpha * (b - a)) * SHEAR_STRENGTH;
    }

    private Lookup lookup(int seed, double x, double z) {
        long domain = planner.nearestDomain(seed, x, z);
        int cx = PosUtil.unpackLeft(domain);
        int cz = PosUtil.unpackRight(domain);
        var result = local.get();
        if (result.plan == null || result.seed != seed || result.x != cx || result.z != cz) {
            result.plan = planner.get(seed, cx, cz);
            result.seed = seed;
            result.x = cx;
            result.z = cz;
        }
        return result;
    }

    private static final class Lookup {
        private int seed;
        private int x;
        private int z;
        private Watershed plan;
    }
}
