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

    private final TerrainLevels levels;
    private final Settings settings;
    private final StrathfallContinent continent;
    private final ThreadLocal<NoiseData> localChunk = ThreadLocal.withInitial(NoiseData::new);
    private final ThreadLocal<NoiseSample> localSample = ThreadLocal.withInitial(NoiseSample::new);
    private final ThreadLocal<com.terraforged.strathfall.world.Terrain.Column> localColumn =
            ThreadLocal.withInitial(com.terraforged.strathfall.world.Terrain.Column::new);
    private volatile Seeded seeded;

    /**
     * The droplet erosion of the original generator, run over the simulated ground. Off unless the game is started
     * with -Dterraforged.erosion=true; -Dterraforged.erosionDroplets sets how many droplets fall on a chunk.
     */
    private static final boolean EROSION = Boolean.getBoolean("terraforged.erosion");
    private static final int EROSION_DROPLETS = Integer.getInteger("terraforged.erosionDroplets", 350);
    /** Erosion leaves the ground alone this near water, and comes to its full strength over the fade beyond. */
    private static final float EROSION_CLEAR = 3F;
    private static final float EROSION_FADE = 14F;
    private static final com.terraforged.mod.worldgen.noise.erosion.NoiseTileSize TILE =
            new com.terraforged.mod.worldgen.noise.erosion.NoiseTileSize(2);

    private final com.terraforged.mod.worldgen.noise.erosion.ErosionFilter erosion = EROSION ? erosionFilter() : null;
    private final ThreadLocal<Eroding> localEroding = ThreadLocal.withInitial(Eroding::new);

    /** One thread's scratch for eroding a chunk. Never held across a wait. */
    private static final class Eroding {
        final float[] height = new float[TILE.regionSize];
        final float[] before = new float[TILE.regionSize];
        final float[] distance = new float[TILE.regionSize];
        final com.terraforged.mod.worldgen.noise.erosion.ErosionFilter.Resource resource =
                new com.terraforged.mod.worldgen.noise.erosion.ErosionFilter.Resource();
        final com.terraforged.engine.util.FastRandom random = new com.terraforged.engine.util.FastRandom();
    }

    private static com.terraforged.mod.worldgen.noise.erosion.ErosionFilter erosionFilter() {
        var settings = new com.terraforged.engine.settings.FilterSettings.Erosion();
        settings.dropletsPerChunk = EROSION_DROPLETS;
        return new com.terraforged.mod.worldgen.noise.erosion.ErosionFilter(TILE.regionLength, settings);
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
        settings.maxHeight = Math.max(levels.seaLevel + settings.baseHeight + 32,
                Math.min(levels.maxY - 24, levels.seaLevel + 320));
        // Rivers run wider than the simulation's own, and come down to sea level some way up their valleys.
        // Both can be set when the game is started: -Dterraforged.riverWidth=1.5 -Dterraforged.tidalReach=4
        settings.riverWidth = Math.max(0.1, Math.min(10.0, Double.parseDouble(System.getProperty("terraforged.riverWidth", "1.5"))));
        settings.tidalReach = Math.max(0.0, Math.min(32.0, Double.parseDouble(System.getProperty("terraforged.tidalReach", "4"))));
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
                current = new Seeded(seed, new WorldAtlas(seed, settings, REGIONS));
                seeded = current;
            }
            return current.atlas;
        }
    }

    /**
     * The region a block stands in. This waits while a region is simulated for the first time, so it is always
     * called before any thread-local scratch is taken: a pool worker may run other chunks while it waits.
     */
    public WorldAtlas.Region region(int seed, int x, int z) {
        return atlas(seed).region(0, 0);
    }

    /** A block's place along one axis of the simulated world; blocks beyond the edge take the edge's. */
    public int local(int block) {
        int half = settings.worldSize >> 1;
        return Math.max(-half, Math.min(half - 1, block));
    }

    /** Whether the region a block stands in has been simulated, so that asking about it will not wait. */
    public boolean ready(int seed, int x, int z) {
        return atlas(seed).ready(0, 0);
    }

    /** The plan holding a block, and never null. See {@link #region} for when it may be called. */
    public ChunkPlan plan(int seed, int x, int z) {
        return atlas(seed).region(0, 0).plans().get(local(x) >> 5, local(z) >> 5);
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
        var region = atlas(seed).region(0, 0);
        int half = settings.worldSize >> 1;
        boolean inside = startX >= -half && startX + 16 <= half && startZ >= -half && startZ + 16 <= half;
        var plan = inside ? region.plans().get(startX >> 5, startZ >> 5) : null;
        if (!inside) {
            // Beyond the edge every column repeats the nearest of the edge's, which may lie in several plans.
            for (int dz = 0; dz < 16; dz += 15) {
                for (int dx = 0; dx < 16; dx += 15) {
                    plan(seed, startX + dx, startZ + dz);
                }
            }
        }

        if (EROSION && inside) {
            generateEroded(seed, chunkX, chunkZ, plan, consumer);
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
     * A chunk with droplet erosion run over it. The droplets fall on the chunk and the two rings of chunks round
     * it, as in the original generator, so that gullies cross chunk borders. Water is not theirs to move: the
     * ground keeps its simulated height in and beside rivers, lakes and the sea, and takes the erosion in full only
     * well clear of them.
     */
    private void generateEroded(int seed, int chunkX, int chunkZ, ChunkPlan centre, Consumer<NoiseData> consumer) {
        int startX = chunkX << 4;
        int startZ = chunkZ << 4;

        // The plans under the tile are found first: building one takes time, and nothing thread-local is in use.
        int planMinX = local(startX + TILE.min) >> 5;
        int planMinZ = local(startZ + TILE.min) >> 5;
        int planSpanX = (local(startX + TILE.max - 1) >> 5) - planMinX + 1;
        int planSpanZ = (local(startZ + TILE.max - 1) >> 5) - planMinZ + 1;
        var plans = new ChunkPlan[planSpanX * planSpanZ];
        var cache = atlas(seed).region(0, 0).plans();
        for (int pz = 0; pz < planSpanZ; pz++) {
            for (int px = 0; px < planSpanX; px++) {
                plans[pz * planSpanX + px] = cache.get(planMinX + px, planMinZ + pz);
            }
        }

        var eroding = localEroding.get();
        float[] height = eroding.height;
        float[] before = eroding.before;
        float[] distance = eroding.distance;
        int length = TILE.regionLength;

        for (int dz = TILE.min; dz < TILE.max; dz++) {
            for (int dx = TILE.min; dx < TILE.max; dx++) {
                int x = local(startX + dx);
                int z = local(startZ + dz);
                var plan = plans[((z >> 5) - planMinZ) * planSpanX + (x >> 5) - planMinX];
                int index = ChunkPlan.index(x & 31, z & 31);
                int tile = TILE.indexOfRel(dx, dz);
                boolean wet = plan.water[index] != com.terraforged.strathfall.world.Terrain.NO_WATER
                        || plan.lava[index] != com.terraforged.strathfall.world.Terrain.NO_WATER;
                height[tile] = toHeightNoise(plan.ground[index]);
                distance[tile] = wet ? 0F : Float.MAX_VALUE;
            }
        }

        System.arraycopy(height, 0, before, 0, height.length);
        erosion.apply(seed, chunkX, chunkZ, TILE, eroding.resource, eroding.random, height);
        distanceToWater(distance, length);

        var noiseData = localChunk.get();
        var sample = noiseData.getSample();
        for (int dz = -1; dz < 17; dz++) {
            for (int dx = -1; dx < 17; dx++) {
                sample.reset();

                int tile = TILE.indexOfRel(dx, dz);
                float share = Math.max(0F, Math.min(1F, (distance[tile] - EROSION_CLEAR) / EROSION_FADE));
                share = share * share * (3F - 2F * share);
                float eroded = before[tile] + (height[tile] - before[tile]) * share;

                if (dx >= 0 && dx < 16 && dz >= 0 && dz < 16) {
                    fill(centre, ChunkPlan.index((startX + dx) & 31, (startZ + dz) & 31), sample);
                }
                sample.heightNoise = eroded;

                noiseData.setNoise(dx, dz, sample);
            }
        }

        consumer.accept(noiseData);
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

    private float toHeightNoise(int ground) {
        return (ground + 0.5F) / levels.maxY;
    }
}
