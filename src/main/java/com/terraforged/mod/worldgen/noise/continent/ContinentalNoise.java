package com.terraforged.mod.worldgen.noise.continent;

import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.heightmap.ControlPoints;
import com.terraforged.engine.world.terrain.TerrainType;
import com.terraforged.mod.worldgen.noise.IContinentNoise;
import com.terraforged.mod.worldgen.noise.NoiseSample;
import com.terraforged.mod.worldgen.noise.continent.continental.ContinentalField;
import com.terraforged.mod.worldgen.noise.continent.continental.DrainagePlanner;
import com.terraforged.mod.worldgen.noise.continent.continental.DrainageTile;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;

public final class ContinentalNoise implements IContinentNoise {
    private final TerrainLevels levels;
    private final GeneratorContext context;
    private final ControlPoints controlPoints;
    private final ContinentalField field = new ContinentalField();
    private final DrainagePlanner planner = new DrainagePlanner(field);
    private final ThreadLocal<Lookup> local = ThreadLocal.withInitial(Lookup::new);

    public ContinentalNoise(TerrainLevels levels, GeneratorContext context) {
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
        float relief = field.elevation(seed, x, z) - ContinentalField.SEA_LEVEL;
        sample.continentCentre = PosUtil.pack((int) Math.floor(x / 8192), (int) Math.floor(z / 8192));
        sample.continentNoise = Math.max(0, Math.min(1, ContinentPoints.BEACH + relief / 80f));
        sample.baseNoise = Math.max(0, relief / levels.baseHeight);
        sample.terrainType = ContinentPoints.getTerrainType(sample.continentNoise);
    }

    @Override
    public void sampleRiver(int seed, float x, float z, NoiseSample sample) {
        sample.riverNoise = 1;
        float ground = field.elevation(seed, x, z);
        if (ground <= ContinentalField.SEA_LEVEL) return;
        int gx = (int) Math.floor(x / 96.0);
        int gz = (int) Math.floor(z / 96.0);
        var plan = lookup(seed, gx, gz);
        float height = sample.heightNoise * levels.maxY;
        float lake = lakeLevel(plan, gx, gz, x, z, ground);
        if (Float.isFinite(lake)) {
            float water = lake + levels.seaLevel - ContinentalField.SEA_LEVEL;
            float bed = Math.min(ground + levels.seaLevel - ContinentalField.SEA_LEVEL, water - 2);
            sample.heightNoise = Math.min(height, bed) / levels.maxY;
            sample.baseNoise = (water - levels.seaLevel) / levels.baseHeight;
            sample.riverNoise = 0;
            sample.terrainType = TerrainType.LAKE;
            return;
        }
        float target = height;
        float waterTarget = Float.POSITIVE_INFINITY;
        float mask = 1;
        for (int iz = gz - 2; iz <= gz + 2; iz++) {
            for (int ix = gx - 2; ix <= gx + 2; ix++) {
                int index = plan.index(ix, iz);
                int parent = plan.parent(index);
                if (parent < 0 || plan.flow(index) < 8 || plan.ocean(index)) continue;
                double ax = plan.riverX(index);
                double az = plan.riverZ(index);
                double bx = plan.riverX(parent);
                double bz = plan.riverZ(parent);
                float startWidth = plan.width(index);
                float endWidth = plan.width(parent);
                double padding = Math.max(startWidth, endWidth) * 3 + plan.step() * (6.4 / 27.0);
                if (x < Math.min(ax, bx) - padding || x > Math.max(ax, bx) + padding
                        || z < Math.min(az, bz) - padding || z > Math.max(az, bz) + padding) continue;
                long nearest = projectCurve(plan, index, parent, x, z);
                float distanceSquared = Float.intBitsToFloat((int) (nearest >>> 32));
                float t = Float.intBitsToFloat((int) nearest);
                float width = startWidth + t * (endWidth - startWidth);
                float valley = width * 3;
                if (distanceSquared >= valley * valley) continue;
                float distance = (float) Math.sqrt(distanceSquared);
                float startLevel = waterLevel(plan, index);
                float endLevel = waterLevel(plan, parent);
                float progress = longitudinalProgress(t, startLevel - endLevel, plan.waterfallPosition(index), bx - ax, bz - az);
                float level = startLevel + progress * (endLevel - startLevel) + levels.seaLevel - ContinentalField.SEA_LEVEL;
                float alpha = Math.max(0, (distance - width) / (valley - width));
                alpha = alpha * alpha * (3 - 2 * alpha);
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

    private static float waterLevel(DrainageTile plan, int index) {
        float level = Math.max(ContinentalField.SEA_LEVEL, plan.filled(index));
        float lake = plan.lakeLevel(index);
        return Float.isFinite(lake) ? Math.max(level, lake) : level;
    }

    private static float longitudinalProgress(float t, float drop, float position, double dx, double dz) {
        if (drop < 12) return t;
        double length = Math.sqrt(dx * dx + dz * dz);
        double width = Math.min(0.12, Math.max(0.02, 6 / length));
        double fall = Math.max(0, Math.min(1, (t - position) / width + 0.5));
        fall = fall * fall * (3 - 2 * fall);
        return (float) (0.2 * t + 0.8 * fall);
    }

    private static float lakeLevel(DrainageTile plan, int gx, int gz, double x, double z, float ground) {
        double tx = x / plan.step() - gx;
        double tz = z / plan.step() - gz;
        float level = Float.POSITIVE_INFINITY;
        for (int dz = 0; dz <= 1; dz++) {
            for (int dx = 0; dx <= 1; dx++) {
                double weight = (dx == 0 ? 1 - tx : tx) * (dz == 0 ? 1 - tz : tz);
                if (weight <= 0) continue;
                float candidate = plan.lakeLevel(plan.index(gx + dx, gz + dz));
                if (Float.isFinite(candidate) && candidate > ground + 0.5f) level = Math.min(level, candidate);
            }
        }
        return Float.isFinite(level) ? level : Float.NaN;
    }

    private static long projectCurve(DrainageTile plan, int index, int parent, double x, double z) {
        double ax = plan.riverX(index);
        double az = plan.riverZ(index);
        double bx = plan.riverX(parent);
        double bz = plan.riverZ(parent);
        double tx0 = plan.tangentX(index);
        double tz0 = plan.tangentZ(index);
        double tx1 = plan.tangentX(parent);
        double tz1 = plan.tangentZ(parent);
        double chordX = bx - ax;
        double chordZ = bz - az;
        if (tx0 * chordX + tz0 * chordZ < 0) {
            tx0 = 0;
            tz0 = 0;
        }
        if (tx1 * chordX + tz1 * chordZ < 0) {
            tx1 = 0;
            tz1 = 0;
        }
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

    private DrainageTile lookup(int seed, int gx, int gz) {
        int tx = Math.floorDiv(gx, 32);
        int tz = Math.floorDiv(gz, 32);
        var result = local.get();
        if (result.plan == null || result.seed != seed || result.x != tx || result.z != tz) {
            result.plan = planner.get(seed, gx, gz);
            result.seed = seed;
            result.x = tx;
            result.z = tz;
        }
        return result.plan;
    }

    private static final class Lookup {
        private int seed;
        private int x;
        private int z;
        private DrainageTile plan;
    }
}
