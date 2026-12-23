package com.terraforged.mod.compat.voxy;

import com.terraforged.mod.util.MathUtil;
import com.terraforged.mod.worldgen.Generator;
import com.terraforged.mod.worldgen.asset.VegetationConfig;
import com.terraforged.mod.worldgen.biome.StrathfallBiomeSampler;
import com.terraforged.mod.worldgen.biome.decorator.PositionSampler;
import com.terraforged.mod.worldgen.biome.util.BiomeUtil;
import com.terraforged.mod.worldgen.biome.vegetation.BiomeVegetation;
import com.terraforged.mod.worldgen.biome.vegetation.VegetationFeatures;
import com.terraforged.mod.worldgen.biome.viability.ViabilityContext;
import com.terraforged.mod.worldgen.noise.NoiseData;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.mod.worldgen.terrain.TerrainData;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import com.terraforged.strathfall.far.FarColumns;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.Terrain;
import com.terraforged.strathfall.world.World;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;

/**
 * Where the game will stand the trees of a plan, found without its chunks being made. The mod's decorator
 * ({@link PositionSampler}) is followed step for step for each chunk the plan's trees may reach into from: the same
 * seed for each chunk, the same biomes in the same order, the same lattice, offsets and tests. What it reads of a
 * chunk is read here from the plan, as the generator itself makes the chunk from it, and what lies beyond the plan's
 * edge is read from the plan's nearest column and the simulated terrain.
 *
 * <p>So the places differ from the game's where what is read here does: in biomes and ground beyond the edge, in
 * the gullies of slopes near it, and where something the game makes in a chunk before its trees, a lake or a
 * structure, takes the place of one. The trees the game sets out by its own rules follow one another on one random,
 * so that where one grows otherwise than in the chunk, those after it in the chunk stand elsewhere too: most often
 * where trees of a chunk beside it, which the game may have grown first, overhang a place.
 *
 * <p>One is kept by each thread that builds, and asked about one plan at a time.
 */
final class FarTrees {
    /** Blocks beyond the plan's edge that a tree may stand at and still reach into the plan. */
    private static final int REACH = FarFlora.REACH;
    /** The chunks whose trees may reach into the plan, each way, and the first of them, counted from the plan's own. */
    private static final int CHUNKS = 4;
    private static final int FIRST_CHUNK = -1;
    /** The biomes of the squares of four columns over those chunks and the one beside them that biomes blend with. */
    private static final int QUARTS = 18;
    private static final int FIRST_QUART = -5;

    /** What becomes of the places found. */
    interface Planter {
        /**
         * The trees of a chunk are about to be found, which is the plan's own where {@code inside}. Returns true
         * where the planter knows them already, and they are not looked for.
         */
        boolean begin(int chunkX, int chunkZ, boolean inside);

        /** The trees of the chunk last begun have all been found. */
        void end(int chunkX, int chunkZ, boolean inside);

        /**
         * The mod sets a tree at block ({@code x}, {@code z}) of the world, on ground whose highest block is at
         * {@code ground}. Its features are seeded from the chunk's seed and {@code offset} onwards, one each.
         */
        void tree(int x, int z, int ground, Holder<Biome> biome, BiomeVegetation vegetation, long seed, int offset, int hash);

        /**
         * The game sets out a biome's trees in a chunk by their own rules of placement, from the chunk's lowest
         * corner ({@code x}, {@code z}) at the height of its ground there.
         */
        void bySelf(int x, int z, int ground, Holder<Biome> biome, BiomeVegetation vegetation, long seed, int offset);

        /**
         * The game places the features of the biome at the chunk's lowest block ({@code x}, {@code y}, {@code z})
         * that the mod leaves to it ({@link VegetationFeatures#other}), each by its own rules, seeded from
         * {@code offset} onwards. Some of them grow trees.
         */
        void others(int x, int y, int z, Holder<Biome> biome, BiomeVegetation vegetation, long seed, int offset);
    }

    private final Generator generator;
    private final StrathfallNoise noise;
    private final StrathfallBiomeSampler sampler;
    private final TerrainLevels levels;
    private final WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
    private final NoiseData chunkNoise = new NoiseData();
    private final TerrainData terrain;
    private final ViabilityContext viability = new ViabilityContext();
    private final Terrain.Column column = new Terrain.Column();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    @SuppressWarnings("unchecked")
    private final Holder<Biome>[] quarts = new Holder[QUARTS * QUARTS];
    @SuppressWarnings("unchecked")
    private Holder<Biome>[] listed = new Holder[8];
    private int listedCount;
    private BiomeManager zoom;
    private long zoomFor;

    // The plan in hand.
    private World world;
    private ChunkPlan plan;
    private FarColumns columns;
    private float[] heights;
    private float[] cuts;
    private int seed;
    private int originX;
    private int originZ;
    private int quartX;
    private int quartZ;

    // The chunk and biome in hand, for the lattice's callback.
    private Planter planter;
    private int chunkX;
    private int chunkZ;
    private boolean inside;
    private Holder<Biome> biome;
    private BiomeVegetation vegetation;

    FarTrees(Generator generator, StrathfallNoise noise, StrathfallBiomeSampler sampler) {
        this.generator = generator;
        this.noise = noise;
        this.sampler = sampler;
        this.levels = generator.getLevels();
        this.terrain = new TerrainData(levels);
        // The game's own context is given no seed when its trees are set out.
        viability.terrainData = CompletableFuture.completedFuture(terrain);
        viability.biomeSampler = sampler;
    }

    /** The random a tree's features are grown with: the one the game seeds for the feature at {@code offset}. */
    RandomSource seeded(long seed, int offset) {
        random.setFeatureSeed(seed, offset, VegetationFeatures.STAGE);
        return random;
    }

    /**
     * Finds the trees that the game sets out in the chunks whose trees may reach into a plan, and hands each to the
     * planter: those the mod sets on a lattice where each stands, and of those that the game sets out by its own
     * rules, the chunk to set them out from.
     *
     * @param plan    the plan, its ground lowered by gullies as the chunks' is
     * @param heights each column's ground with its fraction before gullies were cut, by {@link ChunkPlan#index}
     * @param cuts    how far gullies lowered each column, a row at a time
     */
    void replay(long levelSeed, int seed, World world, FarColumns columns, ChunkPlan plan, float[] heights, float[] cuts,
                int planX, int planZ, Planter planter) {
        this.world = world;
        this.columns = columns;
        this.plan = plan;
        this.heights = heights;
        this.cuts = cuts;
        this.seed = seed;
        this.planter = planter;
        originX = planX << 5;
        originZ = planZ << 5;
        quartX = (originX >> 2) + FIRST_QUART;
        quartZ = (originZ >> 2) + FIRST_QUART;
        Arrays.fill(quarts, null);
        if (zoom == null || zoomFor != levelSeed) {
            zoom = new BiomeManager((x, y, z) -> quart(x, z), BiomeManager.obfuscateSeed(levelSeed));
            zoomFor = levelSeed;
        }

        int firstX = (planX << 1) + FIRST_CHUNK;
        int firstZ = (planZ << 1) + FIRST_CHUNK;
        for (int cz = firstZ; cz < firstZ + CHUNKS; cz++) {
            for (int cx = firstX; cx < firstX + CHUNKS; cx++) {
                chunk(levelSeed, cx, cz);
            }
        }
        this.planter = null;
    }

    /** Follows the decorator through one chunk, as {@link PositionSampler#placeTreesAndGrass} does. */
    private void chunk(long levelSeed, int cx, int cz) {
        chunkX = cx;
        chunkZ = cz;
        int startX = cx << 4;
        int startZ = cz << 4;
        inside = startX >= originX && startZ >= originZ && startX < originX + FarColumns.SIZE && startZ < originZ + FarColumns.SIZE;
        if (planter.begin(cx, cz, inside)) return;

        long chunkSeed = random.setDecorationSeed(levelSeed, startX, startZ);
        if (inside) readChunk(startX, startZ);

        // 1. The biomes of the chunk's columns, in the order they are first met.
        listedCount = 0;
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                var found = biome(startX + dx, nearGround(startX + dx, startZ + dz), startZ + dz);
                list(found);
            }
        }

        // 2. Each biome's trees, with the offsets that seed them counted as the decorator counts them.
        int offset = 0;
        for (int i = 0; i < listedCount; i++) {
            var holder = listed[i];
            if (BiomeUtil.has(holder, BiomeTags.IS_RIVER)) continue;

            var growing = generator.getBiomeGenerator().getVegetation(holder);
            var config = growing.config;
            var features = growing.features;
            if (config == VegetationConfig.NONE) {
                int ground = ground(startX, startZ);
                if (ground > levels.seaLevel) planter.bySelf(startX, startZ, ground, holder, growing, chunkSeed, offset + i);
                offset = offset + i + features.trees().length + features.grass().length;
                continue;
            }

            biome = holder;
            vegetation = growing;
            offset = PositionSampler.sample(chunkSeed, offset + i, startX, startZ, config.frequency(), config.jitter(), this, FarTrees::candidate);
            offset = offset + i + grassPasses(startX, startZ) * features.grass().length;
        }
        biome = null;
        vegetation = null;

        // 3. What the mod leaves to the game in the biome of the chunk's lowest block, as placeOther places it.
        var lowest = biome(startX, levels.minY, startZ);
        var growing = generator.getBiomeGenerator().getVegetation(lowest);
        if (growing.features != VegetationFeatures.NONE) planter.others(startX, levels.minY, startZ, lowest, growing, chunkSeed, offset);
        planter.end(cx, cz, inside);
    }

    /** One place of a biome's lattice, as {@link PositionSampler}'s tree placing judges it. Returns the next offset. */
    private static int candidate(long seed, int offset, int hash, int x, int z, FarTrees trees) {
        return trees.candidate(seed, offset, hash, x, z);
    }

    private int candidate(long seed, int offset, int hash, int x, int z) {
        if (x >> 4 != chunkX || z >> 4 != chunkZ) return offset;

        int next = offset + vegetation.features.trees().length;
        if (x < originX - REACH || z < originZ - REACH || x >= originX + FarColumns.SIZE + REACH || z >= originZ + FarColumns.SIZE + REACH) {
            return next;
        }

        int ground = inside ? plan.ground[ChunkPlan.index(x - originX, z - originZ)] : spot(x, z);
        if (ground == Integer.MIN_VALUE || ground <= levels.seaLevel) return next;
        if (biome(x, ground, z) != biome) return next;

        float fitness = vegetation.config.viability().getFitness(x, z, viability);
        if (fitness < (1 - vegetation.config.density()) * MathUtil.rand(hash)) return next;

        planter.tree(x, z, ground, biome, vegetation, seed, offset, hash);
        return next;
    }

    /** How many times the decorator goes over a chunk's grass, which moves the offsets of the biomes after. */
    private int grassPasses(int startX, int startZ) {
        float river;
        int height;
        if (inside) {
            river = terrain.getRiver().get(8, 8);
            height = terrain.getHeight(8, 8);
        } else {
            // Only a chunk on the sea's floor goes over it more than twice.
            river = 1F;
            height = ground(startX + 8, startZ + 8);
        }
        int passes = 2;
        passes += (int) Math.floor(4 * river);
        passes -= 5 * height;
        return Math.max(2, passes);
    }

    private void list(Holder<Biome> found) {
        for (int i = 0; i < listedCount; i++) {
            if (listed[i] == found) return;
        }
        if (listedCount == listed.length) listed = Arrays.copyOf(listed, listedCount * 2);
        listed[listedCount++] = found;
    }

    /**
     * Reads a chunk of the plan as the generator reads it for the chunk itself, for its trees to be judged on: the
     * columns from the plan with the gullies cut into them, and the ring round them, for slopes, from beside the plan.
     */
    private void readChunk(int startX, int startZ) {
        var sample = chunkNoise.getSample();
        for (int dz = -1; dz <= 16; dz++) {
            for (int dx = -1; dx <= 16; dx++) {
                boolean ring = dx < 0 || dz < 0 || dx > 15 || dz > 15;
                if (ring && (dx < 0 || dx > 15) && (dz < 0 || dz > 15)) continue;

                int x = startX + dx - originX;
                int z = startZ + dz - originZ;
                sample.reset();
                if (x >= 0 && z >= 0 && x < FarColumns.SIZE && z < FarColumns.SIZE) {
                    int index = ChunkPlan.index(x, z);
                    noise.fill(plan, index, sample);
                    sample.heightNoise = heightNoise(heights[index] - cuts[z * FarColumns.SIZE + x]);
                } else {
                    sample.heightNoise = columns.surface(x, z) / levels.maxY;
                }
                chunkNoise.setNoise(dx, dz, sample);
            }
        }
        terrain.accept(chunkNoise);
    }

    /**
     * Reads a column beyond the plan, and what its slope is read from, for its tree to be judged on. Returns its
     * ground, or {@link Integer#MIN_VALUE} where it is under water.
     */
    private int spot(int x, int z) {
        world.terrain.sample(x, z, column);
        if (column.water != Terrain.NO_WATER || column.lava != Terrain.NO_WATER) return Integer.MIN_VALUE;
        int ground = column.ground;

        var sample = chunkNoise.getSample();
        int lx = x & 15;
        int lz = z & 15;
        sample.reset();
        sample.heightNoise = heightNoise(ground + (float) Math.min(0.999, column.surface - Math.floor(column.surface)));
        chunkNoise.setNoise(lx, lz, sample);
        for (int side = 0; side < 4; side++) {
            int sx = side == 0 ? -1 : side == 1 ? 1 : 0;
            int sz = side == 2 ? -1 : side == 3 ? 1 : 0;
            sample.reset();
            sample.heightNoise = surface(x + sx, z + sz) / levels.maxY;
            chunkNoise.setNoise(lx + sx, lz + sz, sample);
        }
        terrain.accept(chunkNoise);
        return ground;
    }

    /** A column's surface as the generator holds it, from the plan where it lies in the plan. */
    private float surface(int x, int z) {
        int px = x - originX;
        int pz = z - originZ;
        if (px >= 0 && pz >= 0 && px < FarColumns.SIZE && pz < FarColumns.SIZE) {
            int index = ChunkPlan.index(px, pz);
            return heightNoise(heights[index] - cuts[pz * FarColumns.SIZE + px]) * levels.maxY;
        }
        world.terrain.sample(x, z, column);
        return column.ground + Math.max(0.02F, (float) Math.min(0.999, column.surface - Math.floor(column.surface)));
    }

    /** The ground of a column, read as {@link #spot} reads it where it lies beyond the plan. */
    private int ground(int x, int z) {
        int px = x - originX;
        int pz = z - originZ;
        if (px >= 0 && pz >= 0 && px < FarColumns.SIZE && pz < FarColumns.SIZE) return plan.ground[ChunkPlan.index(px, pz)];

        world.terrain.sample(x, z, column);
        return column.ground;
    }

    /** The ground of the plan's column nearest to one, which is near enough for biomes to be blended at. */
    private int nearGround(int x, int z) {
        int px = Math.max(0, Math.min(FarColumns.SIZE - 1, x - originX));
        int pz = Math.max(0, Math.min(FarColumns.SIZE - 1, z - originZ));
        return plan.ground[ChunkPlan.index(px, pz)];
    }

    /** The biome of a block as the game reads it in a chunk, blended between the squares of four columns about it. */
    Holder<Biome> biome(int x, int y, int z) {
        // Where the squares it is blended from are all of one biome, the blending can only give that one.
        int qx = (x - 2) >> 2;
        int qz = (z - 2) >> 2;
        var one = quart(qx, qz);
        if (quart(qx + 1, qz) == one && quart(qx, qz + 1) == one && quart(qx + 1, qz + 1) == one) return one;

        return zoom.getBiome(pos.set(x, y, z));
    }

    /**
     * The biome of a square of four columns, as the game's chunks are given it: sampled at its lowest corner. Beyond
     * the plan the simulation's fields are taken from the plan's nearest column.
     */
    private Holder<Biome> quart(int qx, int qz) {
        int gx = Math.max(0, Math.min(QUARTS - 1, qx - quartX));
        int gz = Math.max(0, Math.min(QUARTS - 1, qz - quartZ));
        int at = gz * QUARTS + gx;
        var known = quarts[at];
        if (known != null) return known;

        int x = (quartX + gx) << 2;
        int z = (quartZ + gz) << 2;
        int px = Math.max(0, Math.min(FarColumns.SIZE - 1, x - originX));
        int pz = Math.max(0, Math.min(FarColumns.SIZE - 1, z - originZ));
        known = sampler.sampleBiome(seed, x, z, plan, ChunkPlan.index(px, pz));
        quarts[at] = known;
        return known;
    }

    /** A surface as the generator turns it into the noise a chunk is made from. */
    private float heightNoise(float surface) {
        return (float) ((Math.floor(surface) + Math.max(0.02, surface - Math.floor(surface))) / levels.maxY);
    }
}
