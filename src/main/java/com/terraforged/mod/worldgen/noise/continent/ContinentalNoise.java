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
import com.terraforged.mod.util.MathUtil;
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
        sampleContinentExact(seed, x, z, sample);
    }

    @Override
    public void sampleContinentExact(int seed, double x, double z, NoiseSample sample) {
        float ground = field.elevation(seed, x, z);
        sample.fieldX = x;
        sample.fieldZ = z;
        sample.fieldHeight = ground;
        float relief = ground - ContinentalField.SEA_LEVEL;
        sample.continentCentre = PosUtil.pack((int) Math.floor(x / 8192), (int) Math.floor(z / 8192));
        sample.continentNoise = Math.max(0, Math.min(1, ContinentPoints.BEACH + relief / 80f));
        sample.baseNoise = Math.max(0, relief / levels.baseHeight);
        sample.terrainType = ContinentPoints.getTerrainType(sample.continentNoise);
    }

    @Override
    public void sampleRiver(int seed, float x, float z, NoiseSample sample) {
        sampleRiver(seed, (double) x, (double) z, sample);
    }

    /**
     * Applies planned drainage to one column. Coordinates are in noise units.
     *
     * Order of effects: basins that are not lakes are filled with flattened ground up to their water level; lakes
     * are flat water; channels cut a bed below a water surface that never rises downstream, shape the valley
     * beside it, and keep a bank above the water wherever the surrounding ground would otherwise be lower.
     */
    @Override
    public void sampleRiverExact(int seed, double x, double z, NoiseSample sample) {
        sampleRiver(seed, x, z, sample);
    }

    public void sampleRiver(int seed, double x, double z, NoiseSample sample) {
        sample.riverNoise = 1;
        float ground = sample.fieldX == x && sample.fieldZ == z ? sample.fieldHeight : field.elevation(seed, x, z);
        if (ground <= ContinentalField.SEA_LEVEL) return;
        int gx = (int) Math.floor(x / DrainageTile.STEP);
        int gz = (int) Math.floor(z / DrainageTile.STEP);
        var plan = lookup(seed, gx, gz);
        float shift = levels.seaLevel - ContinentalField.SEA_LEVEL;
        float height = sample.heightNoise * levels.maxY;

        float tx = (float) (x / DrainageTile.STEP - gx);
        float tz = (float) (z / DrainageTile.STEP - gz);
        int corner = plan.index(gx, gz);
        // The basin surface is interpolated between nodes and compared with the continuous ground, so a
        // basin's shore follows the terrain contour instead of the node grid.
        float basin = (plan.basinLevel(corner) * (1 - tx) + plan.basinLevel(corner + 1) * tx) * (1 - tz)
                + (plan.basinLevel(corner + DrainageTile.SIZE) * (1 - tx) + plan.basinLevel(corner + DrainageTile.SIZE + 1) * tx) * tz;
        float fill = Math.max(0, basin - ground);
        if (fill > 0) {
            // Sediment-filled basin: raise the ground to the water table and flatten local detail.
            float flat = Math.min(1, fill * 0.125f);
            flat = flat * flat * (3 - 2 * flat);
            float base = ground + shift;
            height = base + fill + (height - base) * (1 - 0.85f * flat);
            ground += fill;
        }

        float lake = lakeLevel(plan, corner, tx, tz, ground);
        if (Float.isFinite(lake)) {
            float water = lake + shift;
            float bed = Math.min(ground + shift, water - 2);
            sample.heightNoise = Math.min(height, bed) / levels.maxY;
            sample.baseNoise = (water - levels.seaLevel) / levels.baseHeight;
            sample.riverNoise = 0;
            sample.terrainType = TerrainType.LAKE;
            return;
        }

        // Wetland: the lowland floor of a sediment-filled basin becomes a mosaic of low hummocks and shallow
        // pools at the water table. It depends only on the plan and the column position, never on the
        // terrain height passed in, so biome sampling sees the same wetland as terrain generation.
        float wet = 0;
        float table = 0;
        boolean flat = true;
        for (int dz = 0; dz <= 1; dz++) {
            for (int dx = 0; dx <= 1; dx++) {
                int node = corner + dz * DrainageTile.SIZE + dx;
                if (!plan.wetland(node)) {
                    flat = false;
                    continue;
                }
                float weight = (dx == 0 ? 1 - tx : tx) * (dz == 0 ? 1 - tz : tz);
                wet += weight;
                table += weight * plan.waterLevel(node);
                if (plan.level(node) != plan.level(corner)) flat = false;
            }
        }
        boolean pool = false;
        float poolBed = 0;
        if (wet > 0 && fill > 0) {
            table = table / wet + shift;
            // The marsh occupies the part of the basin floor that lay below the water table.
            float inside = Math.min(1, fill / 3f);
            float blend = wet * wet * (3 - 2 * wet) * inside * inside * (3 - 2 * inside);
            float marsh = marshNoise(seed, x, z);
            // Broad dry rises stand a few blocks above the water table between the wet hollows, and a share
            // of the terrain's own relief is kept, so the floor is not a single level.
            float broad = Math.max(0, (valueNoise(seed + 30011, x / 48.0, z / 48.0) - 0.5f) / 0.5f);
            float rise = 6 * broad * broad * (3 - 2 * broad);
            float surface = table + 0.3f + 2.2f * Math.max(0, marsh - POOL_SHARE) + rise;
            surface += 0.3f * Math.max(0, height - surface);
            height += blend * (surface - height);
            // Never below the water table near pools, so they are enclosed wherever the marsh ends.
            float guard = Math.min(1, wet * 4) * Math.min(1, fill * 2);
            height += guard * (Math.max(height, table + 0.3f) - height);
            if (flat && inside >= 1 && rise == 0) {
                // Pools thin out toward any side where the level marsh floor ends.
                float share = POOL_SHARE * poolTaper(plan, corner, tx, tz);
                if (marsh < share) {
                    pool = true;
                    poolBed = table - 1.1f - 1.4f * (share - marsh) / POOL_SHARE;
                }
            }
            if (blend > 0.5f || pool) sample.terrainType = TerrainType.WETLAND;
        }

        if (!plan.nearRiver(corner)) {
            finish(sample, height, 1, pool, table, poolBed);
            return;
        }
        float frequency = levels.noiseLevels.frequency;
        float carved = height;
        float bank = Float.NEGATIVE_INFINITY;
        float waterTarget = Float.POSITIVE_INFINITY;
        float bedTarget = Float.POSITIVE_INFINITY;
        float mask = 1;
        for (int iz = gz - 2; iz <= gz + 2; iz++) {
            for (int ix = gx - 2; ix <= gx + 2; ix++) {
                int index = plan.index(ix, iz);
                if (!plan.river(index) || plan.ocean(index)) continue;
                int parent = plan.parent(index);
                double ax = plan.riverX(index);
                double az = plan.riverZ(index);
                double bx = plan.riverX(parent);
                double bz = plan.riverZ(parent);
                boolean main = plan.mainTributary(index);
                float startWidth = plan.width(index);
                // Only the largest tributary widens into its parent; the others join at their own width.
                float endWidth = main ? plan.width(parent) : startWidth;
                double padding = MAX_REACH + DrainageTile.STEP * (6.4 / 27.0);
                if (x < Math.min(ax, bx) - padding || x > Math.max(ax, bx) + padding
                        || z < Math.min(az, bz) - padding || z > Math.max(az, bz) + padding) continue;
                long nearest = projectCurve(plan, index, parent, main, x, z);
                float distanceSquared = Float.intBitsToFloat((int) (nearest >>> 32));
                if (distanceSquared >= MAX_REACH * MAX_REACH) continue;
                float t = Float.intBitsToFloat((int) nearest);
                float width = startWidth + t * (endWidth - startWidth);
                float distance = (float) Math.sqrt(distanceSquared);
                float startLevel = plan.waterLevel(index);
                float endLevel = plan.ocean(parent) ? ContinentalField.SEA_LEVEL : plan.waterLevel(parent);
                float drop = startLevel - endLevel;
                float length = (float) Math.sqrt((bx - ax) * (bx - ax) + (bz - az) * (bz - az));
                long profile = longitudinalProfile(t, drop, plan.waterfallPosition(index), length, startWidth, plan.width(parent), main);
                float progress = Float.intBitsToFloat((int) (profile >>> 32));
                float level = startLevel - progress * drop + shift;
                // Blocks of descent per world block. The bed stays below the next column's surface, so the
                // water columns of neighbouring blocks always share a face, however steep the drop.
                float gradient = drop * Float.intBitsToFloat((int) profile) / length * frequency;
                float depth = Math.max(3, 1.5f * gradient + 2);

                float valley = Math.min(MAX_REACH - width, width * 4 + 10);
                float edge = distance - width;
                if (edge <= 0) {
                    if (level < waterTarget) {
                        waterTarget = level;
                        float across = distance / width;
                        bedTarget = level - 1 - (depth - 1) * (1 - across * across * across);
                    }
                    mask = 0;
                    continue;
                }
                if (edge >= valley) continue;
                // Valley side: a gentle floodplain beside larger, flatter reaches, then a wall whose slope
                // steepens where the channel is cut deep below the surrounding ground.
                float incision = Math.max(0, ground + shift - level);
                float canyon = Math.max(0, Math.min(1, (incision - 8) / 16f));
                float gentle = Math.max(0, 1 - drop * 0.25f);
                float plainWidth = width * (0.4f + 2.2f * gentle) * (1 - canyon);
                float beyond = Math.max(0, edge - plainWidth);
                float cap = level + 0.75f + 0.06f * Math.min(edge, plainWidth) + beyond * (0.35f + 2.4f * canyon) + beyond * beyond * 0.012f;
                float fade = edge / valley;
                fade = fade * fade * (3 - 2 * fade);
                if (height > cap) carved = Math.min(carved, cap + (height - cap) * fade);
                bank = Math.max(bank, level + 0.75f - 0.3f * edge);
                mask = Math.min(mask, fade);
            }
        }
        if (Float.isFinite(waterTarget)) {
            sample.heightNoise = Math.min(carved, bedTarget) / levels.maxY;
            sample.riverNoise = 0;
            sample.baseNoise = (waterTarget - levels.seaLevel) / levels.baseHeight;
            sample.terrainType = TerrainType.RIVER;
            return;
        }
        finish(sample, Math.max(carved, bank), mask, pool, table, poolBed);
    }

    /** Writes a column that holds no channel or lake water. Marsh pools stay clear of every river valley. */
    private void finish(NoiseSample sample, float height, float mask, boolean pool, float table, float poolBed) {
        if (pool && mask >= 1) {
            sample.heightNoise = Math.min(height, poolBed) / levels.maxY;
            sample.baseNoise = (table - levels.seaLevel) / levels.baseHeight;
            sample.riverNoise = 0;
            return;
        }
        sample.heightNoise = height / levels.maxY;
        sample.riverNoise = mask;
    }

    private static float poolTaper(DrainageTile plan, int corner, float tx, float tz) {
        float nearest = 1;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if ((dx | dz) == 0 || plan.marshCell(corner + dz * DrainageTile.SIZE + dx)) continue;
                float ex = dx < 0 ? tx : dx > 0 ? 1 - tx : 0;
                float ez = dz < 0 ? tz : dz > 0 ? 1 - tz : 0;
                nearest = Math.min(nearest, (float) Math.sqrt(ex * ex + ez * ez) / 0.35f);
            }
        }
        return nearest * nearest * (3 - 2 * nearest);
    }

    /** Share of a level marsh floor that is open water. */
    private static final float POOL_SHARE = 0.38f;

    /** Smooth 0..1 noise with features of roughly 20 and 7 noise units, for marsh pools and hummocks. */
    private static float marshNoise(int seed, double x, double z) {
        return 0.7f * valueNoise(seed + 55217, x / 20.0, z / 20.0) + 0.3f * valueNoise(seed + 90173, x / 7.0, z / 7.0);
    }

    private static float valueNoise(int seed, double x, double z) {
        double fx = Math.floor(x);
        double fz = Math.floor(z);
        int ix = (int) (long) fx;
        int iz = (int) (long) fz;
        float tx = (float) (x - fx);
        float tz = (float) (z - fz);
        tx = tx * tx * (3 - 2 * tx);
        tz = tz * tz * (3 - 2 * tz);
        float a = MathUtil.rand(MathUtil.hash(seed, ix, iz));
        float b = MathUtil.rand(MathUtil.hash(seed, ix + 1, iz));
        float c = MathUtil.rand(MathUtil.hash(seed, ix, iz + 1));
        float d = MathUtil.rand(MathUtil.hash(seed, ix + 1, iz + 1));
        return (a + (b - a) * tx) * (1 - tz) + (c + (d - c) * tx) * tz;
    }

    /** Largest distance, in noise units, at which a channel affects a column. Bounded by the 5x5 node scan. */
    private static final float MAX_REACH = 50;

    /**
     * Fraction of an edge's descent completed at curve parameter t, and its derivative, packed as two floats.
     *
     * The surface is level near both ends, over a distance scaled to the channel width, so every channel
     * meeting at a node has the node's water level throughout their overlap. Curve tangents have a fixed
     * length, so a fixed share of the parameter covers a known distance along the channel. Drops of 12 blocks or more
     * concentrate most of their descent into a short fall.
     */
    private static long longitudinalProfile(float t, float drop, float position, float length, float startWidth, float endWidth, boolean main) {
        float speed = 0.8f * DrainageTile.STEP;
        // A curve end without a tangent leaves its node slowly: distance grows with the square of the
        // parameter. Either end may be of that kind, so each level stretch covers both cases.
        float slow = (float) Math.sqrt(2.5f / length);
        float head = Math.max(0.1f, Math.min(0.35f, Math.max(3 * startWidth / speed, slow * (float) Math.sqrt(startWidth))));
        float tail = Math.max(0.1f, Math.min(main ? 0.45f : 0.5f, Math.max(main ? 4 * endWidth / speed : 0, slow * (float) Math.sqrt(endWidth))));
        float span = 1 - head - tail;
        float u = (t - head) / span;
        if (u <= 0) return pack(0, 0);
        if (u >= 1) return pack(1, 0);
        if (drop < 12) return pack(u, 1 / span);
        float fallWidth = Math.max(0.03f, Math.min(0.16f, 6 / (length * span)));
        float centre = 0.25f + 0.5f * position;
        float f = Math.max(0, Math.min(1, (u - centre) / fallWidth + 0.5f));
        float smooth = f * f * (3 - 2 * f);
        float slope = f <= 0 || f >= 1 ? 0 : 6 * f * (1 - f) / fallWidth;
        return pack(0.2f * u + 0.8f * smooth, (0.2f + 0.8f * slope) / span);
    }

    private static long pack(float a, float b) {
        return (long) Float.floatToRawIntBits(a) << 32 | Integer.toUnsignedLong(Float.floatToRawIntBits(b));
    }

    private static float lakeLevel(DrainageTile plan, int corner, float tx, float tz, float ground) {
        float level = Float.POSITIVE_INFINITY;
        for (int dz = 0; dz <= 1; dz++) {
            for (int dx = 0; dx <= 1; dx++) {
                float weight = (dx == 0 ? 1 - tx : tx) * (dz == 0 ? 1 - tz : tz);
                if (weight <= 0) continue;
                float candidate = plan.lakeLevel(corner + dz * DrainageTile.SIZE + dx);
                if (Float.isFinite(candidate) && candidate > ground + 0.5f) level = Math.min(level, candidate);
            }
        }
        return Float.isFinite(level) ? level : Float.NaN;
    }

    private static long projectCurve(DrainageTile plan, int index, int parent, boolean main, double x, double z) {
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
        if (!main || tx1 * chordX + tz1 * chordZ < 0) {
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
