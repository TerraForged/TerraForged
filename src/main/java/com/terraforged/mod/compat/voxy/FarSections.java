package com.terraforged.mod.compat.voxy;

import com.terraforged.mod.TerraForged;
import com.terraforged.mod.worldgen.asset.VegetationConfig;
import com.terraforged.mod.worldgen.biome.StrathfallBiomeSampler;
import com.terraforged.mod.worldgen.biome.vegetation.BiomeVegetation;
import com.terraforged.mod.worldgen.biome.surface.StrathfallSurface;
import com.terraforged.mod.worldgen.biome.surface.Surface;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.strathfall.far.FarColumns;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.Geology;
import com.terraforged.strathfall.world.Noise;
import com.terraforged.strathfall.world.Soil;
import com.terraforged.strathfall.world.Terrain;
import com.terraforged.strathfall.world.World;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Turns the columns of one plan into sections of 16 blocks each way, and hands them to a {@link Sink}: the ground with the blocks the
 * game would lay on it, filled as far down as any slope beside it shows, the water, ice and lava on it, each
 * column's biome, and snow where the biome is cold enough for it. Trees stand where the game will grow its own,
 * grown as the game grows them ({@link FarTrees}), and grass and fern stand here and there on open turf. Caves,
 * structures and whatever else the game adds to a chunk after its ground are not here.
 *
 * <p>One is kept by each thread that builds.
 */
public final class FarSections implements FarTrees.Planter {
    /** The light of a block under the open sky with no lamp near. */
    public static final int SKY_LIGHT = 15;

    /**
     * Where the sections go, and what numbers their blocks are held as: Voxy's store, or the columns Distant
     * Horizons is handed. Block number 0 is air, and each section is handed over in the array {@link #data} gives.
     */
    public interface Sink {
        /** The array of 4096 numbers, y then z then x, that sections are filled in before each is handed over. */
        long[] data() throws Throwable;

        int block(BlockState state) throws Throwable;

        int biome(Holder<Biome> biome) throws Throwable;

        /** The number a block is held as, from its light and the numbers {@link #block} and {@link #biome} gave. */
        long compose(int light, int block, int biome) throws Throwable;

        /** Takes the filled section at a place counted in sections, of which {@code solid} blocks are not air. */
        void section(int x, int y, int z, int solid) throws Throwable;
    }

    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState LAVA = Blocks.LAVA.defaultBlockState();
    private static final BlockState ICE = Blocks.ICE.defaultBlockState();
    /** What a fall in blocks is multiplied by to give the gradient the game holds against its limits. */
    private float steepness;
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState SNOW = Blocks.SNOW_BLOCK.defaultBlockState();
    private static final BlockState GRASS = Blocks.SHORT_GRASS.defaultBlockState();
    private static final BlockState FERN = Blocks.FERN.defaultBlockState();
    /** Of 256 columns of open turf, how many have grass or fern standing on them. */
    private static final int TUFTS = 84;
    /** Biomes are named once for each square of this many columns, as the game itself keeps them. */
    private static final int BIOME_CELL = 4;
    private static final int BIOME_CELLS = FarColumns.SIZE / BIOME_CELL;
    private static final int TREE_CELL = 4;
    /** Where the mod sets a biome's trees out itself, none stand on ground steeper than this by the game's measure. */
    private static final float TREE_SLOPE = 0.55F;
    /** Columns a tree's leaves may reach out from its trunk. */
    private static final int REACH = 3;
    /** By soil: whether a tree may stand on it. */
    private static final boolean[] ROOTED = new boolean[Soil.VALUES.length];
    /** By soil: the kind of ground ({@link FarFlora#TURF} and the rest) that its trees and its plants are read on, or -1 for none. */
    private static final int[] WOODED = new int[Soil.VALUES.length];
    private static final int[] PLANTED = new int[Soil.VALUES.length];
    private static final boolean[] GRASSY = new boolean[Soil.VALUES.length];

    static {
        for (var soil : Soil.VALUES) {
            String name = soil.name();
            GRASSY[soil.ordinal()] = name.startsWith("GRASS");
            ROOTED[soil.ordinal()] = name.startsWith("GRASS") || name.startsWith("DIRT") || name.equals("NEEDLES")
                    || name.equals("MOSS") || name.equals("MUD");
            boolean sand = name.equals("SAND") || name.equals("SAND_RED") || name.equals("SAND_WHITE");
            boolean snow = name.equals("SNOW");
            WOODED[soil.ordinal()] = ROOTED[soil.ordinal()] ? FarFlora.TURF : snow ? FarFlora.SNOW : sand ? FarFlora.SAND : -1;
            PLANTED[soil.ordinal()] = GRASSY[soil.ordinal()] ? FarFlora.TURF : snow ? FarFlora.SNOW : sand ? FarFlora.SAND : -1;
        }
    }

    private final FarColumns columns = new FarColumns();
    private final float[] heights = new float[ChunkPlan.AREA];
    private final float[] distance = new float[ChunkPlan.AREA];
    private final float[] cuts = new float[ChunkPlan.AREA];
    private final Geology.Strata strata = new Geology.Strata();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final int[] biome = new int[BIOME_CELLS * BIOME_CELLS];
    private final Holder<Biome>[] biomes = new Holder[BIOME_CELLS * BIOME_CELLS];
    private final boolean[] cold = new boolean[ChunkPlan.AREA];
    private final Reference2ObjectOpenHashMap<Holder<Biome>, Wood> woods = new Reference2ObjectOpenHashMap<>();
    private final Wood[] wood = new Wood[BIOME_CELLS * BIOME_CELLS];
    private final Reference2ObjectOpenHashMap<Holder<Biome>, FarFlora> floras = new Reference2ObjectOpenHashMap<>();
    /** What grows in each square of the plan, on each kind of ground. */
    private final FarFlora[][] flora = new FarFlora[FarFlora.GROUNDS][BIOME_CELLS * BIOME_CELLS];
    private final List<Reference2ObjectOpenHashMap<Holder<Biome>, FarFlora>> florasOn = List.of(floras, new Reference2ObjectOpenHashMap<>(), new Reference2ObjectOpenHashMap<>());
    private FarFlora.Source grown;
    /** The trees whose leaves reach into the plan, six numbers each: x and z in the plan, ground, trunk's top, cell, hash. */
    private int[] trees = new int[6 * 160];
    /** What each listed tree is: a tree the game grew ({@link FarFlora.Tree}), or a plain one made up here ({@link Wood}). */
    private Object[] kinds = new Object[160];
    private int treeCount;
    /**
     * Whether each tree is grown here, at the place the game will grow it and with the game's own seed for it, so
     * that it comes out as the game's will. Without, a tree of the same biome is copied there from those read for it.
     */
    private static final boolean GROWN_TREES = true;
    /** By square of the plan: whether the game sets its biome's trees out by its own rules, and not the mod. */
    private final boolean[] bySelf = new boolean[BIOME_CELLS * BIOME_CELLS];
    private FarTrees replay;
    private FarScratch scratch;
    /** Each column's highest block of ground, as trees grown on it find it, read as they ask for it. */
    private final BlockState[] tops = new BlockState[ChunkPlan.AREA];
    private final int[] bottom = new int[1];
    private int chunkFirst;
    private int seed;
    private int originX;
    private int originZ;
    private final Terrain.Column column = new Terrain.Column();
    /** Y of the highest block of anything in each column, trees among it. */
    private final int[] cover = new int[ChunkPlan.AREA];
    private Sink sink;
    private long[] data;
    private long air;
    /** Whether only the trees of the plan's own chunks are grown, for the plans beside it to show. */
    private boolean treesOnly;
    /** The trees kept from each of the plan's four chunks by the last build, by {@link #chunk}. */
    private final FarFlora.ChunkTrees[] keptHere = new FarFlora.ChunkTrees[4];
    /** Grows the trees of a plan beside this one where they are not kept, with what this build was given. */
    private FarSections beside;
    private StrathfallNoise noise;
    private StrathfallBiomeSampler sampler;
    private int minY;
    private int maxY;
    private int seaLevel;

    FarSections() {}

    /**
     * Builds and hands over the chunks of one plan, but for those of its four that {@code skip} marks, in the
     * order of {@link #chunk}. Returns how many sections went to the sink. The sections of one chunk are handed
     * over one after another from the lowest up.
     *
     * @param minY the lowest block of the world, and {@code maxY} the one above its highest
     * @param seaLevel the level's sea level, above which the air grows colder
     */
    int build(Sink sink, World world, StrathfallBiomeSampler sampler, FarFlora.Source source, StrathfallNoise noise, int seed, int planX, int planZ,
              boolean[] skip, int minY, int maxY, int seaLevel) throws Throwable {
        this.sink = sink;
        air = sink.compose(SKY_LIGHT, 0, 0);
        data = sink.data();
        prepare(world, sampler, source, noise, seed, planX, planZ, minY, maxY, seaLevel);
        var plan = columns.plan;
        int originX = planX << 5;
        int originZ = planZ << 5;
        for (int cell = 0; cell < biome.length; cell++) biome[cell] = sink.biome(biomes[cell]);

        int sections = 0;
        for (int chunk = 0; chunk < 4; chunk++) {
            if (skip[chunk]) continue;

            int startX = (chunk & 1) << 4;
            int startZ = (chunk >> 1) << 4;
            int low = Integer.MAX_VALUE;
            int high = Integer.MIN_VALUE;
            for (int z = startZ; z < startZ + 16; z++) {
                for (int x = startX; x < startX + 16; x++) {
                    int index = ChunkPlan.index(x, z);
                    low = Math.min(low, columns.floor[index]);
                    high = Math.max(high, cover[index]);
                }
            }

            // Up to the block over any snow, so that the top of the ground has lit air against it.
            int first = Math.max(minY, low) >> 4;
            int last = Math.min(maxY - 1, high + 2) >> 4;
            for (int sectionY = first; sectionY <= last; sectionY++) {
                int solid = fill(originX, originZ, startX, startZ, sectionY << 4);
                sink.section((originX + startX) >> 4, sectionY, (originZ + startZ) >> 4, solid);
                sections++;
            }
        }

        return sections;
    }

    /**
     * Reads a plan's columns, lowers them by the gullies, works out what grows in each square and grows its trees:
     * all that its sections are made from.
     */
    private void prepare(World world, StrathfallBiomeSampler sampler, FarFlora.Source source, StrathfallNoise noise, int seed,
                         int planX, int planZ, int minY, int maxY, int seaLevel) {
        if (source != grown) {
            grown = source;
            for (var known : florasOn) known.clear();
        }
        this.noise = noise;
        this.sampler = sampler;
        this.minY = minY;
        this.maxY = maxY;
        this.seaLevel = seaLevel;
        // Heights reach the game as parts of the world's top, and their gradient is scaled by the world's depth.
        steepness = Surface.gradientNorm(maxY - minY) / maxY;

        columns.read(world, planX, planZ);
        var plan = columns.plan;
        int originX = planX << 5;
        int originZ = planZ << 5;
        cut(noise, seed, planX, planZ, maxY);

        for (int cell = 0; cell < biome.length; cell++) {
            int x = (cell % BIOME_CELLS) * BIOME_CELL;
            int z = (cell / BIOME_CELLS) * BIOME_CELL;
            int middle = ChunkPlan.index(x + BIOME_CELL / 2, z + BIOME_CELL / 2);
            var holder = sampler.sampleBiome(seed, originX + x + BIOME_CELL / 2, originZ + z + BIOME_CELL / 2, plan, middle);

            biomes[cell] = holder;

            var grown = woods.get(holder);
            if (grown == null) {
                grown = Wood.of(holder);
                woods.put(holder, grown);
            }
            wood[cell] = grown;
            bySelf[cell] = source.generator.getBiomeGenerator().getVegetation(holder).config == VegetationConfig.NONE;

            for (int ground = 0; ground < FarFlora.GROUNDS; ground++) {
                var known = florasOn.get(ground);
                var read = known.get(holder);
                if (read == null) {
                    read = source.of(holder, ground);
                    known.put(holder, read);
                }
                flora[ground][cell] = read;
            }

            for (int dz = 0; dz < BIOME_CELL; dz++) {
                for (int dx = 0; dx < BIOME_CELL; dx++) {
                    int index = ChunkPlan.index(x + dx, z + dz);
                    cold[index] = holder.value().coldEnoughToSnow(pos.set(originX + x + dx, columns.top[index] + 1, originZ + z + dz), seaLevel);
                }
            }
        }

        plant(world, noise, sampler, seed, originX, originZ);
    }

    /**
     * Grows the trees of a plan's own chunks, as its build would, and keeps those that reach over its edge for the
     * plans beside it.
     */
    private void growTrees(FarFlora.Source source, StrathfallNoise noise, StrathfallBiomeSampler sampler, int seed,
                           int planX, int planZ, int minY, int maxY, int seaLevel) {
        treesOnly = true;
        try {
            var world = noise.region(seed, planX << 5, planZ << 5).world();
            prepare(world, sampler, source, noise, seed, planX, planZ, minY, maxY, seaLevel);
        } finally {
            treesOnly = false;
        }
    }

    /**
     * Lowers the plan's ground to the ground of the game's own chunks, which have gullies cut into their slopes that
     * the simulation does not hold, so that what is seen from far off stands no higher than what is seen up close.
     * The heights are the generator's own for each chunk, which leaves only the cut to be worked out. The plan is
     * this reader's alone, so it may be changed.
     */
    private void cut(StrathfallNoise noise, int seed, int planX, int planZ, int maxY) {
        var plan = columns.plan;
        for (int index = 0; index < ChunkPlan.AREA; index++) {
            boolean wet = plan.water[index] != Terrain.NO_WATER || plan.lava[index] != Terrain.NO_WATER;
            heights[index] = plan.ground[index] + plan.fraction[index];
            distance[index] = wet ? 0F : 1F;
        }
        noise.gullies(seed, planX << 5, planZ << 5, FarColumns.SIZE, heights, distance, cuts);

        for (int z = 0; z < FarColumns.SIZE; z++) {
            for (int x = 0; x < FarColumns.SIZE; x++) {
                int index = ChunkPlan.index(x, z);
                int at = z * FarColumns.SIZE + x;
                if (cuts[at] <= 0F) continue;

                int ground = (int) Math.floor(plan.ground[index] + Math.max(0.02F, plan.fraction[index]) - cuts[at]);
                if (ground >= plan.ground[index]) continue;

                plan.ground[index] = ground;
                columns.top[index] = plan.top(index);
            }
        }
        // A column beside one lowered here, or beside the plan next door, which lowers its own, is filled down past
        // the lowered ground: else its side would stand open there, and the sky would show through it.
        columns.refill((int) Math.ceil(noise.deepestGully()));
    }

    /** Which of a plan's four chunks holds a chunk position: the number its place in {@code skip} has. */
    static int chunk(int chunkX, int chunkZ) {
        return (chunkX & 1) | ((chunkZ & 1) << 1);
    }

    /** Fills the section with one chunk's blocks from {@code base} to 15 above it. Returns how many are not air. */
    private int fill(int originX, int originZ, int startX, int startZ, int base) throws Throwable {
        var plan = columns.plan;
        Arrays.fill(data, 0, 4096, air);

        int solid = 0;
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int index = ChunkPlan.index(startX + dx, startZ + dz);
                int ground = plan.ground[index];
                int top = columns.top[index];
                int water = plan.water[index];
                int lava = plan.lava[index];
                boolean bare = top == ground;
                // Snow lies on open ground, though not on ice. From far off a thin layer of it shimmers against the ground
                // below, so the top block of the ground is shown as snow instead, which also keeps the height the same.
                // On steep ground the game clears the snow away and leaves stone where soil or snow was under it,
                // by the same measure of steepness as is used here.
                boolean scoured = cold[index] && bare && columns.slope[index] * steepness >= Surface.SNOW_SLOPE;
                boolean snowy = !scoured && cold[index] && bare && plan.top[index] != Soil.ICE.ordinal() && plan.top[index] != Soil.ICE_CLEAR.ordinal();
                boolean frozen = cold[index] && water != Terrain.NO_WATER && top == water;

                int x = originX + startX + dx;
                int z = originZ + startZ + dz;
                // Grass or fern stands on about a third of the open turf, which is less than the game grows but
                // enough to break up the flat green of it from far off.
                // Where the biome's own plants could be read they stand as thickly as the game sets them, each kind in its share.
                int place = ((startZ + dz) / BIOME_CELL) * BIOME_CELLS + (startX + dx) / BIOME_CELL;
                int soil = plan.top[index];
                BlockState[] plant = null;
                boolean tufted = false;
                if (bare && !snowy && !scoured && PLANTED[soil] >= 0) {
                    var plants = flora[PLANTED[soil]][place];
                    int hash = Noise.hash(4409, x, z);
                    if (plants == FarFlora.UNREAD) {
                        tufted = GRASSY[soil] && (hash & 0xff) < TUFTS;
                    } else if (plants.plants.length > 0 && (hash & 0xffff) < plants.plantChance * 65536F) {
                        plant = plants.plant((hash >>> 16) / 65536F);
                    }
                }

                int from = Math.max(columns.floor[index], base);
                int to = Math.min(plant != null ? top + plant.length : tufted ? top + 1 : top, base + 15);
                if (from > to) continue;

                int biomeId = biome[((startZ + dz) / BIOME_CELL) * BIOME_CELLS + (startX + dx) / BIOME_CELL];
                if (from <= ground) plan.strata(index, strata);

                BlockState last = null;
                long id = air;
                for (int y = from; y <= to; y++) {
                    BlockState state;
                    if (snowy && y == ground) {
                        state = SNOW;
                    } else if (y <= ground) {
                        state = StrathfallSurface.ground(plan, index, x, z, y, strata);
                        if (scoured && y > ground - Surface.SNOW_SCOUR && Surface.isErodible(state)) state = STONE;
                    } else if (y > top) {
                        state = plant != null ? plant[y - top - 1] : wood[place].shape == Shape.CONE ? FERN : GRASS;
                    } else {
                        state = StrathfallSurface.ice(plan, index, y);
                        if (state == null) {
                            state = lava != Terrain.NO_WATER && y <= lava ? LAVA
                                    : water != Terrain.NO_WATER && y <= water ? (frozen && y == water ? ICE : WATER)
                                    : null;
                        }
                    }
                    if (state == null) continue;

                    if (state != last) {
                        id = id(state, biomeId);
                        last = state;
                    }

                    int at = ((y - base) << 8) | (dz << 4) | dx;
                    if (data[at] == air) solid++;
                    data[at] = id;
                }
            }
        }

        return solid + trees(startX, startZ, base);
    }

    private long id(BlockState state, int biomeId) throws Throwable {
        return sink.compose(SKY_LIGHT, sink.block(state), biomeId);
    }

    /**
     * Lists the trees whose leaves reach into the plan, of its own chunks and of the chunks round it, each grown
     * where and as the game will grow it ({@link FarTrees}). The trees of a chunk round it are taken as the plan they
     * lie in grew them, where that was made lately, so that both show the same trees along the edge they share.
     *
     * <p>Without {@link #GROWN_TREES}, a tree read for the biome is copied to each place the mod sets one at; where
     * the game sets a biome's trees out by its own rules, which cannot be followed without growing them, plain ones
     * stand in for them: at most one to each square of four columns, at a place that depends on the square alone,
     * judged by the column of the plan nearest it, and only on open soil.
     */
    private void plant(World world, StrathfallNoise noise, StrathfallBiomeSampler sampler, int seed, int originX, int originZ) {
        var plan = columns.plan;
        treeCount = 0;
        System.arraycopy(columns.top, 0, cover, 0, cover.length);
        this.seed = seed;
        this.originX = originX;
        this.originZ = originZ;

        if (replay == null) replay = new FarTrees(grown.generator, noise, sampler);
        Arrays.fill(tops, null);
        replay.replay(grown.level.getSeed(), seed, world, columns, plan, heights, cuts, originX >> 5, originZ >> 5, this);

        for (int cellZ = -2 * TREE_CELL; cellZ < FarColumns.SIZE + 2 * TREE_CELL; cellZ += TREE_CELL) {
            for (int cellX = -2 * TREE_CELL; cellX < FarColumns.SIZE + 2 * TREE_CELL; cellX += TREE_CELL) {
                int hash = Noise.hash(seed + 9151, originX + cellX, originZ + cellZ);
                int x = cellX + (hash & 3);
                int z = cellZ + ((hash >> 2) & 3);
                int nearX = Math.max(0, Math.min(FarColumns.SIZE - 1, x));
                int nearZ = Math.max(0, Math.min(FarColumns.SIZE - 1, z));
                int near = ChunkPlan.index(nearX, nearZ);
                int cell = (nearZ / BIOME_CELL) * BIOME_CELLS + nearX / BIOME_CELL;
                if (!bySelf[cell] || GROWN_TREES) continue;

                // A tree the game grew for this biome where one could be read, and a plain one made up here where not.
                int on = WOODED[plan.top[near]];
                if (on < 0) continue;
                var read = flora[on][cell];
                var kind = read == FarFlora.UNREAD && on == FarFlora.TURF ? wood[cell] : Wood.NONE;
                float chance = read.trees.length > 0 ? read.treeChance : kind.chance;
                if (chance <= 0F || ((hash >>> 8) & 0xffff) >= chance * 65536F) continue;
                if (read.shunsSlopes && columns.slope[near] * steepness >= TREE_SLOPE) continue;

                var tree = read.trees.length > 0 ? read.tree((Noise.hash(seed + 771, originX + cellX, originZ + cellZ) & 0xffff) / 65536F) : null;
                int reach = tree != null ? tree.reach() : REACH;
                // Too far outside to reach in.
                if (x < -reach || z < -reach || x >= FarColumns.SIZE + reach || z >= FarColumns.SIZE + reach) continue;

                int ground;
                if (x == nearX && z == nearZ) {
                    if (columns.top[near] != plan.ground[near]) continue;
                    ground = plan.ground[near];
                } else {
                    world.terrain.sample(originX + x, originZ + z, column);
                    if (column.water != Terrain.NO_WATER || column.lava != Terrain.NO_WATER) continue;
                    ground = column.ground;
                }

                // The block under a tree's highest, whichever kind it is.
                int crown = tree != null ? ground + tree.top() : ground + kind.height + ((hash >>> 24) & 0x7f) % (kind.spread + 1);
                list(x, z, ground, crown, cell, hash, tree != null ? tree : kind, reach);
            }
        }
    }

    @Override
    public boolean begin(int chunkX, int chunkZ, boolean inside) {
        chunkFirst = treeCount;
        if (!GROWN_TREES) return false;

        if (!inside) {
            // A chunk beside the plan shows the trees its own plan grows there. Grown here on the patch, they would
            // stand on ground and biomes taken from this plan's edge, and differ with the order plans are made in.
            if (treesOnly) return true;
            var known = grown.trees(chunkX, chunkZ);
            if (known == null) {
                // Beyond the edge of a world that has one there is only sea.
                int blockX = chunkX << 4, blockZ = chunkZ << 4;
                if (noise.local(blockX) != blockX || noise.local(blockZ) != blockZ) return true;
                if (beside == null) beside = new FarSections();
                beside.growTrees(grown, noise, sampler, seed, chunkX >> 1, chunkZ >> 1, minY, maxY, seaLevel);
                // Taken from what it grew, as another thread may have emptied the kept trees since.
                known = beside.keptHere[chunk(chunkX, chunkZ)];
            }
            if (known != null) {
                for (int i = 0; i < known.trees().length; i++) {
                    int at = i * 4;
                    int[] where = known.where();
                    place(where[at] - originX, where[at + 1] - originZ, where[at + 2], where[at + 3], known.trees()[i]);
                }
                return true;
            }
        }
        if (scratch == null) scratch = new FarScratch(grown.level, null, FarFlora.turf(FarFlora.TURF));
        scratch.clear(land, (chunkX << 4) - (FarScratch.SPAN - 16) / 2, (chunkZ << 4) - (FarScratch.SPAN - 16) / 2);
        return false;
    }

    @Override
    public void end(int chunkX, int chunkZ, boolean inside) {
        if (!GROWN_TREES || !inside) return;

        // Kept for the plans beside this one: only the trees that reach over to them.
        int count = 0;
        int[] where = new int[(treeCount - chunkFirst) * 4];
        var grownHere = new FarFlora.Tree[treeCount - chunkFirst];
        for (int tree = chunkFirst; tree < treeCount; tree++) {
            int at = tree * 6;
            var kind = (FarFlora.Tree) kinds[tree];
            int x = trees[at], z = trees[at + 1], reach = kind.reach();
            if (x >= reach && z >= reach && x < FarColumns.SIZE - reach && z < FarColumns.SIZE - reach) continue;

            where[count * 4] = x + originX;
            where[count * 4 + 1] = z + originZ;
            where[count * 4 + 2] = trees[at + 2];
            where[count * 4 + 3] = trees[at + 5];
            grownHere[count++] = kind;
        }
        var kept = new FarFlora.ChunkTrees(Arrays.copyOf(where, count * 4), Arrays.copyOf(grownHere, count));
        keptHere[chunk(chunkX, chunkZ)] = kept;
        grown.keep(chunkX, chunkZ, kept);
    }

    @Override
    public void tree(int x, int z, int ground, Holder<Biome> biome, BiomeVegetation vegetation, long chunkSeed, int offset, int hash) {
        if (GROWN_TREES) {
            var features = vegetation.features.trees();
            for (int i = 0; i < features.length; i++) {
                int mark = scratch.changed.size();
                try {
                    features[i].placeWithBiomeCheck(scratch, grown.generator, replay.seeded(chunkSeed, offset + i), pos.set(x, ground, z));
                } catch (RuntimeException failed) {
                    unGrown(features[i], failed);
                }
                keep(mark, x, z, hash);
            }
            return;
        }

        var plan = columns.plan;
        int px = x - originX;
        int pz = z - originZ;
        int nearX = Math.max(0, Math.min(FarColumns.SIZE - 1, px));
        int nearZ = Math.max(0, Math.min(FarColumns.SIZE - 1, pz));
        int near = ChunkPlan.index(nearX, nearZ);
        // Water or ice over the ground, where the game's trees find no footing.
        if (px == nearX && pz == nearZ && columns.top[near] != plan.ground[near]) return;

        int on = WOODED[plan.top[near]];
        if (on < 0) return;
        int cell = (nearZ / BIOME_CELL) * BIOME_CELLS + nearX / BIOME_CELL;
        var read = flora(biome, on);
        var kind = read == FarFlora.UNREAD && on == FarFlora.TURF ? wood(biome) : Wood.NONE;
        if (read.trees.length == 0 && kind == Wood.NONE) return;

        var tree = read.trees.length > 0 ? read.tree((Noise.hash(seed + 771, x, z) & 0xffff) / 65536F) : null;
        int reach = tree != null ? tree.reach() : REACH;
        if (!reaches(px, pz, reach)) return;

        int crown = tree != null ? ground + tree.top() : ground + kind.height + ((hash >>> 24) & 0x7f) % (kind.spread + 1);
        list(px, pz, ground, crown, cell, hash, tree != null ? tree : kind, reach);
    }

    @Override
    public void bySelf(int x, int z, int ground, Holder<Biome> biome, BiomeVegetation vegetation, long chunkSeed, int offset) {
        if (!GROWN_TREES) return;

        var features = vegetation.features.trees();
        for (int i = 0; i < features.length; i++) {
            place(features[i], replay.seeded(chunkSeed, offset + i), new BlockPos(x, ground, z));
        }
    }

    @Override
    public void others(int x, int y, int z, Holder<Biome> biome, BiomeVegetation vegetation, long chunkSeed, int offset) {
        if (!GROWN_TREES) return;

        // Each is seeded for itself, so those that grow no trees are passed over.
        var growsTrees = flora(biome, FarFlora.TURF).growsTrees;
        var features = vegetation.features.other();
        for (int i = 0; i < features.length && i < growsTrees.length; i++) {
            if (growsTrees[i]) place(features[i], replay.seeded(chunkSeed, offset + i), new BlockPos(x, y, z));
        }
    }

    /**
     * Places a feature as the game does: its rules find the places, which are read on the patch laid as the chunk's
     * ground, and the feature is grown at each in turn with the one random running on. Each tree grown is listed.
     */
    private void place(PlacedFeature placed, RandomSource random, BlockPos origin) {
        var generator = grown.generator;
        try {
            var context = new PlacementContext(scratch, generator, Optional.of(placed));
            Stream<BlockPos> places = Stream.of(origin);
            for (var modifier : placed.placement()) {
                places = places.flatMap(at -> modifier.getPositions(context, random, at));
            }
            places.forEach(at -> {
                int mark = scratch.changed.size();
                placed.feature().value().place(scratch, generator, random, at);
                keep(mark, at.getX(), at.getZ(), Noise.hash(seed + 9151, at.getX(), at.getZ()));
            });
        } catch (RuntimeException failed) {
            unGrown(placed, failed);
        }
    }

    /** A feature that could not be grown on the patch, which is left out of far ground. */
    private static void unGrown(PlacedFeature placed, RuntimeException failed) {
        TerraForged.LOG.debug("Distant ground: a tree could not be grown by {}", placed.feature().unwrapKey().orElse(null), failed);
    }

    /** Lists what was grown on the patch since {@code mark} as a tree rooted at block ({@code x}, {@code z}). */
    private void keep(int mark, int x, int z, int hash) {
        var tree = FarFlora.grownSince(scratch, mark, x, z, bottom);
        if (tree != null) place(x - originX, z - originZ, bottom[0] - 1, hash, tree);
    }

    /** Lists a tree the game grew, rooted at a column of the plan or beyond it, where it reaches into the plan. */
    private void place(int x, int z, int ground, int hash, FarFlora.Tree tree) {
        if (!reaches(x, z, tree.reach())) return;

        int nearX = Math.max(0, Math.min(FarColumns.SIZE - 1, x));
        int nearZ = Math.max(0, Math.min(FarColumns.SIZE - 1, z));
        int cell = (nearZ / BIOME_CELL) * BIOME_CELLS + nearX / BIOME_CELL;
        list(x, z, ground, ground + tree.top(), cell, hash, tree, tree.reach());
    }

    /** Whether a tree rooted at a column of the plan, or beyond it, reaches as far as the plan. */
    private static boolean reaches(int x, int z, int reach) {
        return x >= -reach && z >= -reach && x < FarColumns.SIZE + reach && z < FarColumns.SIZE + reach;
    }

    /**
     * The plan's ground as the game's chunks have it when their trees are set out, for trees to be grown on: each
     * column's ground, water and highest block, read from the plan's nearest column where it lies beyond the plan.
     */
    private final FarScratch.Land land = new FarScratch.Land() {
        @Override
        public int ground(int x, int z) {
            return columns.plan.ground[near(x, z)];
        }

        @Override
        public int water(int x, int z) {
            int index = near(x, z);
            int top = columns.top[index];
            return top > columns.plan.ground[index] ? top : Integer.MIN_VALUE;
        }

        @Override
        public BlockState top(int x, int z) {
            int index = near(x, z);
            var known = tops[index];
            if (known == null) {
                var plan = columns.plan;
                plan.strata(index, strata);
                known = StrathfallSurface.ground(plan, index, originX + (index & 31), originZ + (index >> 5), plan.ground[index], strata);
                tops[index] = known;
            }
            return known;
        }

        @Override
        public Holder<Biome> biome(int x, int y, int z) {
            return replay.biome(x, y, z);
        }

        private int near(int x, int z) {
            return ChunkPlan.index(Math.max(0, Math.min(FarColumns.SIZE - 1, x - originX)), Math.max(0, Math.min(FarColumns.SIZE - 1, z - originZ)));
        }
    };

    private FarFlora flora(Holder<Biome> biome, int ground) {
        var known = florasOn.get(ground);
        var read = known.get(biome);
        if (read == null) {
            read = grown.of(biome, ground);
            known.put(biome, read);
        }
        return read;
    }

    private Wood wood(Holder<Biome> biome) {
        var made = woods.get(biome);
        if (made == null) {
            made = Wood.of(biome);
            woods.put(biome, made);
        }
        return made;
    }

    /** Adds a tree to the list, and raises what covers the columns it may reach over. */
    private void list(int x, int z, int ground, int crown, int cell, int hash, Object kind, int reach) {
        if (treeCount == kinds.length) {
            kinds = Arrays.copyOf(kinds, treeCount * 2);
            trees = Arrays.copyOf(trees, treeCount * 12);
        }
        int at = treeCount * 6;
        trees[at] = x;
        trees[at + 1] = z;
        trees[at + 2] = ground;
        trees[at + 3] = crown;
        trees[at + 4] = cell;
        trees[at + 5] = hash;
        kinds[treeCount++] = kind;

        for (int tz = Math.max(0, z - reach); tz <= Math.min(FarColumns.SIZE - 1, z + reach); tz++) {
            for (int tx = Math.max(0, x - reach); tx <= Math.min(FarColumns.SIZE - 1, x + reach); tx++) {
                int index = ChunkPlan.index(tx, tz);
                cover[index] = Math.max(cover[index], crown + 1);
            }
        }
    }

    /** Sets what the listed trees have of leaves and trunk in one chunk's section. Returns how many blocks it set. */
    private int trees(int startX, int startZ, int base) throws Throwable {
        int set = 0;
        for (int tree = 0; tree < treeCount; tree++) {
            int at = tree * 6;
            int x = trees[at] - startX;
            int z = trees[at + 1] - startZ;
            int ground = trees[at + 2];
            int crown = trees[at + 3];
            int biomeId = biome[trees[at + 4]];
            if (kinds[tree] instanceof FarFlora.Tree copy) {
                int reach = copy.reach();
                if (x < -reach || z < -reach || x > 15 + reach || z > 15 + reach || crown + 1 < base || ground > base + 15) continue;

                int[] where = copy.at();
                var states = copy.states();
                BlockState last = null;
                long id = air;
                for (int i = 0; i < where.length; i++) {
                    int y = ground + 1 + (where[i] >> 10);
                    int cx = x + (where[i] & 31) - 16;
                    int cz = z + ((where[i] >> 5) & 31) - 16;
                    if (y < base || y > base + 15 || cx < 0 || cz < 0 || cx > 15 || cz > 15) continue;
                    // Clear of ground that stands higher beside the tree than under it.
                    if (y <= columns.top[ChunkPlan.index(startX + cx, startZ + cz)]) continue;

                    int cell = ((y - base) << 8) | (cz << 4) | cx;
                    if (data[cell] != air) continue;
                    if (states[i] != last) {
                        last = states[i];
                        id = id(last, biomeId);
                    }
                    data[cell] = id;
                    set++;
                }
                continue;
            }

            if (x < -REACH || z < -REACH || x > 15 + REACH || z > 15 + REACH || crown + 1 < base || ground > base + 15) continue;

            var kind = (Wood) kinds[tree];
            long leaves = id(kind.leaves, biomeId);
            int hash = trees[at + 5];

            for (int y = Math.max(base, ground + 2); y <= Math.min(base + 15, crown + 1); y++) {
                int width = kind.shape.width(crown + 1 - y, y - ground);
                if (width < 0) continue;

                for (int dz = Math.max(-width, -z); dz <= Math.min(width, 15 - z); dz++) {
                    for (int dx = Math.max(-width, -x); dx <= Math.min(width, 15 - x); dx++) {
                        if (!kind.shape.leafy(width, Math.abs(dx), Math.abs(dz), hash + y * 31 + dx * 7 + dz * 13)) continue;

                        int index = ChunkPlan.index(startX + x + dx, startZ + z + dz);
                        // Clear of the ground and of any snow on it.
                        if (y <= columns.top[index] + 1) continue;

                        int cell = ((y - base) << 8) | ((z + dz) << 4) | (x + dx);
                        if (data[cell] == air) {
                            data[cell] = leaves;
                            set++;
                        }
                    }
                }
            }

            if (x < 0 || z < 0 || x > 15 || z > 15) continue;

            long log = id(kind.log, biomeId);
            for (int y = Math.max(base, ground + 1); y <= Math.min(base + 15, crown); y++) {
                int cell = ((y - base) << 8) | (z << 4) | x;
                if (data[cell] == air) set++;
                data[cell] = log;
            }
        }

        return set;
    }

    /** How a tree's leaves are laid, a level at a time from the top down. */
    private enum Shape {
        /** A round crown on a bare trunk: two wide levels under two narrow ones. */
        ROUND,
        /** A lighter crown of the same height, its levels cut to diamonds. */
        SLIM,
        /** A cone of tiers that widen and draw in by turns down to near the ground. */
        CONE,
        /** A flat spreading top. */
        FLAT;

        /** How many columns out from the trunk the leaves reach {@code down} blocks under the top, or -1 for none. */
        int width(int down, int up) {
            return switch (this) {
                case ROUND, SLIM -> down < 2 ? 1 : down < 4 ? 2 : -1;
                case FLAT -> down == 0 ? 1 : down == 1 ? 2 : -1;
                case CONE -> {
                    if (up < 2) yield -1;
                    if (down == 0) yield 0;

                    // Wider every third level down, and drawn in a column on every other level, which makes the tiers.
                    int wide = Math.min(3, 1 + (down - 1) / 3);
                    yield (down & 1) == 0 ? wide - 1 : wide;
                }
            };
        }

        boolean leafy(int width, int dx, int dz, int hash) {
            return switch (this) {
                case ROUND, FLAT -> width < 2 || dx + dz < 4 && (dx + dz < 3 || (Noise.hash(77, hash, width) & 3) != 0) || dx < 2 && dz < 2;
                case SLIM -> dx + dz <= width && (width < 2 || dx + dz < 2 || (Noise.hash(77, hash, width) & 3) != 0);
                case CONE -> dx + dz <= width;
            };
        }
    }

    /**
     * The trees that stand in for a biome's woods: their blocks, the share of squares of four columns that hold
     * one, the least height of a trunk and how much taller it may be.
     */
    private record Wood(BlockState log, BlockState leaves, float chance, int height, int spread, Shape shape) {
        static final Wood NONE = new Wood(null, null, 0F, 0, 0, Shape.ROUND);

        static Wood of(Holder<Biome> biome) {
            String name = biome.unwrapKey().map(key -> key.identifier().getPath()).orElse("");

            if (name.contains("birch")) return of(Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 0.7F, 5, 2, Shape.ROUND);
            if (name.contains("dark_forest")) return of(Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_LEAVES, 0.9F, 6, 2, Shape.ROUND);
            if (name.contains("bamboo_jungle")) return of(Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES, 0.3F, 8, 6, Shape.ROUND);
            if (name.contains("sparse_jungle")) return of(Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES, 0.2F, 6, 4, Shape.ROUND);
            if (name.contains("jungle")) return of(Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES, 0.85F, 8, 8, Shape.ROUND);
            if (name.contains("mangrove")) return of(Blocks.MANGROVE_LOG, Blocks.MANGROVE_LEAVES, 0.6F, 6, 3, Shape.ROUND);
            if (name.contains("cherry")) return of(Blocks.CHERRY_LOG, Blocks.CHERRY_LEAVES, 0.4F, 6, 2, Shape.FLAT);
            if (name.contains("old_growth")) return of(Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, 0.5F, 12, 8, Shape.CONE);
            if (name.contains("taiga") || name.contains("grove")) return of(Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, 0.5F, 7, 3, Shape.CONE);
            if (name.contains("windswept_forest")) return of(Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, 0.35F, 7, 3, Shape.CONE);
            if (name.contains("flower_forest")) return of(Blocks.OAK_LOG, Blocks.OAK_LEAVES, 0.4F, 5, 2, Shape.ROUND);
            if (name.contains("wooded_badlands")) return of(Blocks.OAK_LOG, Blocks.OAK_LEAVES, 0.2F, 5, 2, Shape.ROUND);
            if (name.contains("forest")) return of(Blocks.OAK_LOG, Blocks.OAK_LEAVES, 0.6F, 5, 2, Shape.ROUND);
            if (name.contains("savanna")) return of(Blocks.ACACIA_LOG, Blocks.ACACIA_LEAVES, 0.1F, 5, 2, Shape.FLAT);
            if (name.contains("swamp")) return of(Blocks.OAK_LOG, Blocks.OAK_LEAVES, 0.25F, 5, 2, Shape.ROUND);
            if (name.contains("plains") || name.contains("meadow")) return of(Blocks.OAK_LOG, Blocks.OAK_LEAVES, 0.01F, 5, 2, Shape.ROUND);

            return NONE;
        }

        private static Wood of(Block log, Block leaves, float chance, int height, int spread, Shape shape) {
            return new Wood(log.defaultBlockState(), leaves.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true),
                    chance, height, spread, shape);
        }
    }
}
