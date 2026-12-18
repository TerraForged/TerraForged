package com.terraforged.mod.worldgen.noise.strathfall;

import com.terraforged.engine.world.terrain.Terrain;
import com.terraforged.engine.world.terrain.TerrainType;
import com.terraforged.mod.worldgen.biome.StrathfallBiomes;
import com.terraforged.mod.worldgen.noise.IContinentNoise;
import com.terraforged.mod.worldgen.noise.INoiseGenerator;
import com.terraforged.mod.worldgen.noise.NoiseData;
import com.terraforged.mod.worldgen.noise.NoiseLevels;
import com.terraforged.mod.worldgen.noise.NoiseSample;
import com.terraforged.mod.worldgen.noise.continent.ContinentPoints;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import com.terraforged.strathfall.atlas.WorldAtlas;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.ChunkPlan.Habitat;
import com.terraforged.strathfall.world.Settings;

import java.util.function.Consumer;

/**
 * Terrain from the one simulated world of a seed: heights, water and the lie of the land all come from its plans. Nothing here is noise sampled per column, and no erosion pass
 * follows, since the simulated map is eroded already.
 */
public class StrathfallNoise implements INoiseGenerator {
    /** There is one simulated world to a seed. Beyond its edge the open ocean it ends in carries on for ever. */
    private static final int REGIONS = 1;
    /**
     * An endless world in place of the one finite one: the same simulation tiled for ever, read through windows
     * of 4096 blocks. Set when the game is started: -Dterraforged.endless=true, and -Dterraforged.land=0.42 for
     * the share of it that is land.
     */
    public static final boolean ENDLESS = Boolean.getBoolean("terraforged.endless");
    private static final double LAND = Double.parseDouble(System.getProperty("terraforged.land", "0.42"));
    /** Windows of an endless world kept in memory. */
    private static final int WINDOWS = 12;

    private final TerrainLevels levels;
    private final Settings settings;
    private final StrathfallContinent continent;
    private final ThreadLocal<NoiseData> localChunk = ThreadLocal.withInitial(NoiseData::new);
    private final ThreadLocal<NoiseSample> localSample = ThreadLocal.withInitial(NoiseSample::new);
    private final ThreadLocal<com.terraforged.strathfall.world.Terrain.Column> localColumn =
            ThreadLocal.withInitial(com.terraforged.strathfall.world.Terrain.Column::new);
    private volatile Seeded seeded;

    /**
     * How deep the gullies of the hillsides are cut, as a share of their usual depth; nothing is cut at zero. Set
     * when the game is started: -Dterraforged.gullies=1.0
     */
    private static final float GULLIES = Math.max(0F, Math.min(4F, Float.parseFloat(System.getProperty("terraforged.gullies", "1.0"))));
    /** Columns read round a chunk to find slopes and how near water is. */
    private static final int GULLY_MARGIN = 8;
    private static final int GULLY_LENGTH = 16 + GULLY_MARGIN * 2;
    /** Gullies leave the ground alone this near water, and come to their full depth over the fade beyond. */
    private static final float GULLY_CLEAR = 2F;
    private static final float GULLY_FADE = 6F;
    /** The spacing of gullies and the blocks they cut on a steep slope, for the broad set and the fine one. */
    private static final float[] GULLY_SPACING = {30F, 14F};
    private static final float[] GULLY_DEPTH = {3.5F, 1F};

    private final ThreadLocal<Gullying> localGullying = ThreadLocal.withInitial(Gullying::new);

    /** One thread's scratch for cutting a chunk's gullies. Never held across a wait. */
    private static final class Gullying {
        final float[] height = new float[GULLY_LENGTH * GULLY_LENGTH];
        final float[] distance = new float[GULLY_LENGTH * GULLY_LENGTH];
    }

    private record Seeded(int seed, WorldAtlas atlas) {}

    public StrathfallNoise(TerrainLevels levels) {
        this.levels = levels;
        this.settings = settings(levels);
        this.continent = new StrathfallContinent(this, levels);
    }

    /** The simulation's settings for a world of the given levels. */
    public static Settings settings(TerrainLevels levels) {
        var settings = new Settings();
        settings.seaLevel = levels.seaLevel;
        settings.bottom = levels.minY;
        settings.oceanDepth = Math.max(8, Math.min(settings.oceanDepth, levels.seaLevel - levels.minY - 8));
        // The highest peaks stand this far above the sea, 200 blocks unless set when the game is started:
        // -Dterraforged.mountainHeight=320 gives the tall mountains this was first built with.
        int mountains = Math.max(80, Math.min(400, Integer.getInteger("terraforged.mountainHeight", 200)));
        settings.maxHeight = Math.max(levels.seaLevel + settings.baseHeight + 32,
                Math.min(levels.maxY - 24, levels.seaLevel + mountains));
        // Rivers run wider than the simulation's own, and come down to sea level some way up their valleys.
        // Both can be set when the game is started: -Dterraforged.riverWidth=1.5 -Dterraforged.tidalReach=4
        settings.riverWidth = Math.max(0.1, Math.min(10.0, Double.parseDouble(System.getProperty("terraforged.riverWidth", "1.5"))));
        settings.tidalReach = Math.max(0.0, Math.min(32.0, Double.parseDouble(System.getProperty("terraforged.tidalReach", "4"))));
        // The fells of hill country stand taller than the simulation's own 30 blocks: -Dterraforged.hillHeight=55
        settings.hillHeight = Math.max(8, Math.min(120, Integer.getInteger("terraforged.hillHeight", 55)));
        // The game's own structures, caves and plants stand in for the simulation's.
        settings.minorStructureSpacing = 0;
        settings.structureSpacing = 0;
        settings.settlementSpacing = 0;
        settings.dungeonSpacing = 0;
        settings.caveDensity = 0.0;
        settings.caveEntranceSpacing = 0;
        return settings;
    }

    public WorldAtlas atlas(int seed) {
        var current = seeded;
        if (current != null && current.seed == seed) return current.atlas;

        synchronized (this) {
            current = seeded;
            if (current == null || current.seed != seed) {
                current = new Seeded(seed, ENDLESS ? WorldAtlas.endless(seed, settings, WINDOWS, LAND) : new WorldAtlas(seed, settings, REGIONS));
                seeded = current;
            }
            return current.atlas;
        }
    }

    /** Where players start in an endless world, as block {x, z}, or null where the game should choose. */
    public int[] spawn(int seed) {
        return ENDLESS ? atlas(seed).spawn() : null;
    }

    /**
     * The region a block stands in. This waits while a region is simulated for the first time, so it is always
     * called before any thread-local scratch is taken: a pool worker may run other chunks while it waits.
     */
    public WorldAtlas.Region region(int seed, int x, int z) {
        var atlas = atlas(seed);
        return ENDLESS ? atlas.region(atlas.regionOf(x), atlas.regionOf(z)) : atlas.region(0, 0);
    }

    /** A block's place along one axis of the simulated world; blocks beyond the edge take the edge's. */
    public int local(int block) {
        if (ENDLESS) return block;

        int half = settings.worldSize >> 1;
        return Math.max(-half, Math.min(half - 1, block));
    }

    /** Whether the region a block stands in has been simulated, so that asking about it will not wait. */
    public boolean ready(int seed, int x, int z) {
        var atlas = atlas(seed);
        return ENDLESS ? atlas.ready(atlas.regionOf(x), atlas.regionOf(z)) : atlas.ready(0, 0);
    }

    /** The plan holding a block, and never null. See {@link #region} for when it may be called. */
    public ChunkPlan plan(int seed, int x, int z) {
        return region(seed, x, z).plans().get(local(x) >> 5, local(z) >> 5);
    }

    /** The index within its plan of a block. */
    public int planIndex(int seed, int x, int z) {
        return ChunkPlan.index(local(x) & 31, local(z) & 31);
    }

    public Settings getSettings() {
        return settings;
    }

    @Override
    public NoiseLevels getLevels() {
        return levels.noiseLevels;
    }

    @Override
    public TerrainLevels getTerrainLevels() {
        return levels;
    }

    @Override
    public IContinentNoise getContinent() {
        return continent;
    }

    @Override
    public NoiseSample getNoiseSample(int seed, int x, int z) {
        var plan = plan(seed, x, z);
        var sample = localSample.get().reset();
        fill(plan, planIndex(seed, x, z), sample);
        return sample;
    }

    @Override
    public void sample(int seed, int x, int z, NoiseSample sample) {
        var plan = plan(seed, x, z);
        fill(plan, planIndex(seed, x, z), sample);
    }

    @Override
    public float getHeightNoise(int seed, int x, int z) {
        return toHeightNoise(plan(seed, x, z).ground[planIndex(seed, x, z)]);
    }

    @Override
    public long find(int seed, int x, int z, int minRadius, int maxRadius, Terrain terrain) {
        return 0L;
    }

    @Override
    public void generate(int seed, int chunkX, int chunkZ, Consumer<NoiseData> consumer) {
        int startX = chunkX << 4;
        int startZ = chunkZ << 4;

        // 1. Everything that can wait or take long comes first, before this thread's scratch is in use.
        var region = region(seed, startX, startZ);
        int half = settings.worldSize >> 1;
        boolean inside = ENDLESS || startX >= -half && startX + 16 <= half && startZ >= -half && startZ + 16 <= half;
        var plan = inside ? region.plans().get(startX >> 5, startZ >> 5) : null;
        if (!inside) {
            // Beyond the edge every column repeats the nearest of the edge's, which may lie in several plans.
            for (int dz = 0; dz < 16; dz += 15) {
                for (int dx = 0; dx < 16; dx += 15) {
                    plan(seed, startX + dx, startZ + dz);
                }
            }
        }

        if (GULLIES > 0F && inside) {
            generateGullied(seed, chunkX, chunkZ, plan, consumer);
            return;
        }

        // 2. The chunk's own columns come from its plan. The ring round them is only read for slopes, and is
        // sampled from the terrain alone.
        var noiseData = localChunk.get();
        var sample = noiseData.getSample();
        var column = localColumn.get();
        var terrain = region.world().terrain;

        for (int dz = -1; dz < 17; dz++) {
            for (int dx = -1; dx < 17; dx++) {
                sample.reset();

                int x = local(startX + dx);
                int z = local(startZ + dz);
                if (dx >= 0 && dx < 16 && dz >= 0 && dz < 16) {
                    var at = inside ? plan : region.plans().get(x >> 5, z >> 5);
                    fill(at, ChunkPlan.index(x & 31, z & 31), sample);
                } else {
                    terrain.sample(x, z, column);
                    sample.heightNoise = toHeightNoise(column.ground);
                }

                noiseData.setNoise(dx, dz, sample);
            }
        }

        consumer.accept(noiseData);
    }

    /**
     * A chunk with gullies cut into its slopes: the look of the original generator's erosion, drawn instead of
     * simulated. Each column is lowered by a pattern of stripes that run straight down the slope it stands on, so
     * hillsides are fluted into ridges and gullies that lead to the simulated valleys. The pattern depends only on
     * where a column is and on the simulated ground, so chunks meet without a seam. Water is left alone: nothing is
     * cut in or beside rivers, lakes and the sea, nor on ground too level to run off.
     */
    private void generateGullied(int seed, int chunkX, int chunkZ, ChunkPlan centre, Consumer<NoiseData> consumer) {
        int startX = chunkX << 4;
        int startZ = chunkZ << 4;
        int min = -GULLY_MARGIN;
        int max = 16 + GULLY_MARGIN;

        // The plans under the tile are found first: building one takes time, and nothing thread-local is in use.
        int planMinX = local(startX + min) >> 5;
        int planMinZ = local(startZ + min) >> 5;
        int planSpanX = (local(startX + max - 1) >> 5) - planMinX + 1;
        int planSpanZ = (local(startZ + max - 1) >> 5) - planMinZ + 1;
        var plans = new ChunkPlan[planSpanX * planSpanZ];
        var cache = region(seed, startX, startZ).plans();
        for (int pz = 0; pz < planSpanZ; pz++) {
            for (int px = 0; px < planSpanX; px++) {
                plans[pz * planSpanX + px] = cache.get(planMinX + px, planMinZ + pz);
            }
        }

        var gullying = localGullying.get();
        float[] height = gullying.height;
        float[] distance = gullying.distance;

        for (int dz = min; dz < max; dz++) {
            for (int dx = min; dx < max; dx++) {
                int x = local(startX + dx);
                int z = local(startZ + dz);
                var plan = plans[((z >> 5) - planMinZ) * planSpanX + (x >> 5) - planMinX];
                int index = ChunkPlan.index(x & 31, z & 31);
                int tile = (dz - min) * GULLY_LENGTH + dx - min;
                boolean wet = plan.water[index] != com.terraforged.strathfall.world.Terrain.NO_WATER
                        || plan.lava[index] != com.terraforged.strathfall.world.Terrain.NO_WATER;
                height[tile] = plan.ground[index];
                distance[tile] = wet ? 0F : Float.MAX_VALUE;
            }
        }

        distanceToWater(distance, GULLY_LENGTH);

        var noiseData = localChunk.get();
        var sample = noiseData.getSample();
        for (int dz = -1; dz < 17; dz++) {
            for (int dx = -1; dx < 17; dx++) {
                sample.reset();

                int tile = (dz - min) * GULLY_LENGTH + dx - min;
                if (dx >= 0 && dx < 16 && dz >= 0 && dz < 16) {
                    fill(centre, ChunkPlan.index((startX + dx) & 31, (startZ + dz) & 31), sample);
                }

                float share = Math.max(0F, Math.min(1F, (distance[tile] - GULLY_CLEAR) / GULLY_FADE));
                float cut = 0F;
                if (share > 0F) {
                    // The slope is read across a dozen blocks and three rows each way, so that single steps of
                    // the ground do not turn it and neighbouring columns agree on which way is down.
                    float slopeX = 0F;
                    float slopeZ = 0F;
                    for (int side = -2; side <= 2; side += 2) {
                        slopeX += height[tile + 6 + side * GULLY_LENGTH] - height[tile - 6 + side * GULLY_LENGTH];
                        slopeZ += height[tile + 6 * GULLY_LENGTH + side] - height[tile - 6 * GULLY_LENGTH + side];
                    }
                    slopeX /= 36F;
                    slopeZ /= 36F;
                    float slope = (float) Math.sqrt(slopeX * slopeX + slopeZ * slopeZ);
                    float steep = Math.max(0F, Math.min(1F, (slope - 0.3F) / 0.9F));
                    steep = steep * steep * (3F - 2F * steep);
                    if (steep > 0F) {
                        share = share * share * (3F - 2F * share);
                        cut = gully(seed, startX + dx, startZ + dz, slopeX / slope, slopeZ / slope)
                                * steep * share * GULLIES;
                    }
                }

                sample.heightNoise = toHeightNoise(height[tile] - cut);
                noiseData.setNoise(dx, dz, sample);
            }
        }

        consumer.accept(noiseData);
    }

    /**
     * How many blocks a gully cuts at a column on a steep slope that falls along the given direction. Stripes are
     * laid across the slope from pivots scattered over a grid and blended between them, so the flutes run down
     * the slope, bend with it and fork where pivots disagree.
     */
    private static float gully(int seed, int x, int z, float downX, float downZ) {
        float cut = 0F;
        for (int octave = 0; octave < GULLY_SPACING.length; octave++) {
            float spacing = GULLY_SPACING[octave];
            float cell = spacing * 1.6F;
            float px = x / cell;
            float pz = z / cell;
            int cellX = (int) Math.floor(px);
            int cellZ = (int) Math.floor(pz);

            float sum = 0F;
            float weights = 0F;
            for (int cz = cellZ - 1; cz <= cellZ + 1; cz++) {
                for (int cx = cellX - 1; cx <= cellX + 1; cx++) {
                    int hash = com.terraforged.strathfall.world.Noise.hash(seed + 7919 * (octave + 1), cx, cz);
                    float pivotX = cx + ((hash & 1023) / 1023F);
                    float pivotZ = cz + (((hash >> 10) & 1023) / 1023F);
                    float offX = px - pivotX;
                    float offZ = pz - pivotZ;
                    float near = 1F - (offX * offX + offZ * offZ) / 2.25F;
                    if (near <= 0F) continue;

                    near *= near;
                    // Distance across the slope from the pivot, in gully spacings.
                    float across = (offX * -downZ + offZ * downX) * cell / spacing;
                    sum += near * (float) Math.cos(across * (Math.PI * 2.0));
                    weights += near;
                }
            }

            if (weights > 0F) {
                // Ridges keep the ground's own height and gullies are cut below it, rounded at top and bottom.
                float wave = 0.5F - 0.5F * sum / weights;
                cut += GULLY_DEPTH[octave] * wave * wave * (3F - 2F * wave);
            }
        }
        return cut;
    }

    /** Turns a map of zero on water and a great number elsewhere into each column's distance from water. */
    private static void distanceToWater(float[] distance, int length) {
        final float diagonal = 1.4142F;
        for (int z = 0; z < length; z++) {
            for (int x = 0; x < length; x++) {
                int i = z * length + x;
                float d = distance[i];
                if (x > 0) d = Math.min(d, distance[i - 1] + 1F);
                if (z > 0) d = Math.min(d, distance[i - length] + 1F);
                if (x > 0 && z > 0) d = Math.min(d, distance[i - length - 1] + diagonal);
                if (x < length - 1 && z > 0) d = Math.min(d, distance[i - length + 1] + diagonal);
                distance[i] = d;
            }
        }
        for (int z = length - 1; z >= 0; z--) {
            for (int x = length - 1; x >= 0; x--) {
                int i = z * length + x;
                float d = distance[i];
                if (x < length - 1) d = Math.min(d, distance[i + 1] + 1F);
                if (z < length - 1) d = Math.min(d, distance[i + length] + 1F);
                if (x < length - 1 && z < length - 1) d = Math.min(d, distance[i + length + 1] + diagonal);
                if (x > 0 && z < length - 1) d = Math.min(d, distance[i + length - 1] + diagonal);
                distance[i] = d;
            }
        }
    }

    /** Fills a sample from one column of a plan. Takes no time to speak of and never waits. */
    public void fill(ChunkPlan plan, int index, NoiseSample sample) {
        int ground = plan.ground[index];
        int water = plan.water[index];
        var habitat = Habitat.VALUES[plan.habitat[index]];
        boolean wet = water != com.terraforged.strathfall.world.Terrain.NO_WATER;
        boolean sea = StrathfallBiomes.sea(plan, index, levels.seaLevel);

        sample.heightNoise = toHeightNoise(ground);
        sample.baseNoise = 0F;
        sample.riverNoise = 1F;

        if (sea) {
            boolean deep = habitat == Habitat.OPEN_OCEAN || levels.seaLevel - ground > StrathfallBiomes.DEEP_SEA;
            sample.terrainType = deep ? TerrainType.DEEP_OCEAN : TerrainType.SHALLOW_OCEAN;
            sample.continentNoise = deep ? ContinentPoints.DEEP_OCEAN : (ContinentPoints.SHALLOW_OCEAN + ContinentPoints.BEACH) * 0.5F;
            return;
        }

        sample.continentNoise = habitat == Habitat.SHORE || habitat == Habitat.ISLAND_SHORE
                ? ContinentPoints.BEACH + 0.0025F
                : 1F;

        if (wet) {
            // Inland water stands at a level of its own, which the base noise carries to the chunk filler.
            sample.baseNoise = (water + 0.5F - levels.seaLevel) / levels.baseHeight;
            sample.riverNoise = 0F;
            sample.terrainType = plan.river[index] ? TerrainType.RIVER
                    : habitat == Habitat.SWAMP ? TerrainType.WETLAND
                    : TerrainType.LAKE;
            return;
        }

        sample.terrainType = switch (habitat) {
            case MOUNTAIN, GLACIER -> TerrainType.MOUNTAINS;
            case VOLCANO, WASTES -> TerrainType.VOLCANO;
            case SWAMP -> TerrainType.WETLAND;
            case SHORE, ISLAND_SHORE -> TerrainType.BEACH;
            default -> TerrainType.FLATS;
        };
    }

    private float toHeightNoise(float ground) {
        return (ground + 0.5F) / levels.maxY;
    }
}
