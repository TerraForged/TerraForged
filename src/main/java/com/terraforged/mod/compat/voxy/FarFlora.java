package com.terraforged.mod.compat.voxy;

import com.terraforged.mod.worldgen.biome.util.BiomeUtil;
import com.terraforged.mod.TerraForged;
import com.terraforged.mod.worldgen.Generator;
import com.terraforged.mod.worldgen.asset.VegetationConfig;
import com.terraforged.mod.worldgen.biome.decorator.PositionSampler;
import com.terraforged.mod.worldgen.biome.vegetation.VegetationFeatures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * What stands on the ground of one biome as it is shown from far off: its trees, as copies of trees the game itself
 * grew, and the plants of its turf, with how thickly each is set.
 *
 * <p>Nothing here is known beforehand of any biome. Each of the features that a biome grows its plants with, whoever
 * made it, is run a few times on a patch of ground that belongs to no world ({@link FarScratch}), and what it set
 * there is kept: a thing three blocks tall or more as a tree to be copied, a lower thing as plants of the turf. How
 * often a chunk is given each is found the same way, by running the feature's own rules of placement on the patch
 * and counting. So a biome of a mod is read as the game's own are, and a feature that cannot be run there, or that
 * grows nothing on open turf, is passed over.
 */
final class FarFlora {
    /** Columns a tree's blocks may reach out from its trunk, and blocks up from its foot. Past that they are cut off. */
    static final int REACH = 8;
    static final int HEIGHT = 48;
    /** A biome that grows nothing on the ground it was read for. */
    static final FarFlora NONE = new FarFlora(new Tree[0], new float[0], 0F, new BlockState[0][], new float[0], 0F, false, new boolean[0]);
    /** A biome whose plants could not be read at all, for which something plain is made up in their place. */
    static final FarFlora UNREAD = new FarFlora(new Tree[0], new float[0], 0F, new BlockState[0][], new float[0], 0F, false, new boolean[0]);

    /** The kinds of ground a biome is read on, since what grows on turf may not grow on snow or sand. */
    static final int TURF = 0, SNOW = 1, SAND = 2, GROUNDS = 3;
    private static final String[] GROUND_NAMES = {"turf", "snow", "sand"};

    private static final int STAGE = net.minecraft.world.level.levelgen.GenerationStep.Decoration.VEGETAL_DECORATION.ordinal();
    /** How many times a feature is grown, and how many chunks its placement is counted over. */
    private static final int GROWN = 8;
    private static final int COUNTED = 24;
    private static final int MAX_TREES = 32;
    private static final int MAX_PLANTS = 24;
    /** The far ground holds at most one tree to each square of four columns, sixteen to a chunk. */
    private static final float TREE_CELLS = 16F;
    /** The most of the turf that plants may stand on. */
    private static final float MAX_COVER = 0.6F;
    /**
     * Where the mod sets a biome's trees out itself it weighs each place by the ground there, which is not known
     * here. This stands for that weight on ordinary ground.
     */
    private static final float USUAL_VIABILITY = 0.5F;

    /** The trees, and for each the share of all trees that are it or come before it. */
    final Tree[] trees;
    final float[] treeUpTo;
    /** The chance that a square of four columns holds a tree. */
    final float treeChance;
    /** The plants, one or two blocks tall, and for each the share that are it or come before it. */
    final BlockState[][] plants;
    final float[] plantUpTo;
    /** The chance that a column of open turf holds a plant. */
    final float plantChance;
    /** Whether the mod keeps this biome's trees off steep ground. */
    final boolean shunsSlopes;
    /**
     * By the biome's features that the mod leaves to the game to place, as {@link VegetationFeatures#other} lists
     * them: whether it grows trees, so that it is grown too where the trees are grown as the game grows them.
     */
    final boolean[] growsTrees;

    private FarFlora(Tree[] trees, float[] treeUpTo, float treeChance, BlockState[][] plants, float[] plantUpTo,
                     float plantChance, boolean shunsSlopes, boolean[] growsTrees) {
        this.trees = trees;
        this.treeUpTo = treeUpTo;
        this.treeChance = treeChance;
        this.plants = plants;
        this.plantUpTo = plantUpTo;
        this.plantChance = plantChance;
        this.shunsSlopes = shunsSlopes;
        this.growsTrees = growsTrees;
    }

    /** The block a kind of ground is read on. */
    static BlockState turf(int ground) {
        return (ground == SNOW ? Blocks.SNOW_BLOCK : ground == SAND ? Blocks.SAND : Blocks.GRASS_BLOCK).defaultBlockState();
    }

    /** The tree that a number from nothing to one picks. */
    Tree tree(float pick) {
        for (int i = 0; i < trees.length - 1; i++) {
            if (pick < treeUpTo[i]) return trees[i];
        }
        return trees[trees.length - 1];
    }

    BlockState[] plant(float pick) {
        for (int i = 0; i < plants.length - 1; i++) {
            if (pick < plantUpTo[i]) return plants[i];
        }
        return plants[plants.length - 1];
    }

    /**
     * One tree as it was grown.
     *
     * @param at     where each of its blocks is from the foot of its trunk: {@code (dx + 16) | (dz + 16) << 5 | dy << 10}
     * @param states what each of those blocks is
     * @param top    blocks from its foot to its highest block
     * @param reach  columns from its trunk to its farthest block
     */
    record Tree(int[] at, BlockState[] states, int top, int reach) {}

    /**
     * What stands on a patch above its turf, as a tree whose trunk rises from column ({@code x}, {@code z}), or null
     * where nothing worth showing does.
     */
    static Tree grown(FarScratch patch, int x, int z) {
        int size = 0, top = 0, reach = 0;
        int[] at = new int[patch.set.size()];
        var states = new BlockState[at.length];
        for (var entry : patch.set.long2ObjectEntrySet()) {
            long key = entry.getLongKey();
            int dx = BlockPos.getX(key) - x, dz = BlockPos.getZ(key) - z, dy = BlockPos.getY(key) - FarScratch.GROUND - 1;
            if (dy < 0 || dy >= HEIGHT || Math.abs(dx) > REACH || Math.abs(dz) > REACH || !Reader.shown(entry.getValue())) continue;

            at[size] = (dx + 16) | (dz + 16) << 5 | dy << 10;
            states[size++] = entry.getValue();
            top = Math.max(top, dy);
            reach = Math.max(reach, Math.max(Math.abs(dx), Math.abs(dz)));
        }
        return size == 0 ? null : new Tree(Arrays.copyOf(at, size), Arrays.copyOf(states, size), top, reach);
    }

    /**
     * What a feature set on a patch laid as the world's ground since {@code from} of its changes, as a tree whose
     * trunk rises from column ({@code x}, {@code z}), or null where nothing worth showing was set. Its blocks are
     * counted up from its lowest, whose height is left in {@code bottom}.
     */
    static Tree grownSince(FarScratch patch, int from, int x, int z, int[] bottom) {
        // 1. What is shown, and the lowest of it.
        var changed = patch.changed;
        long[] kept = new long[changed.size() - from];
        var states = new BlockState[kept.length];
        int size = 0;
        int lowest = Integer.MAX_VALUE;
        for (int i = from; i < changed.size(); i++) {
            long key = changed.getLong(i);
            var state = patch.placed(key);
            if (Math.abs(BlockPos.getX(key) - x) > REACH || Math.abs(BlockPos.getZ(key) - z) > REACH || !Reader.shown(state)) continue;

            kept[size] = key;
            states[size++] = state;
            lowest = Math.min(lowest, BlockPos.getY(key));
        }
        if (size == 0) return null;

        // 2. Each counted up from the lowest.
        int count = 0, top = 0, reach = 0;
        int[] at = new int[size];
        for (int i = 0; i < size; i++) {
            long key = kept[i];
            int dx = BlockPos.getX(key) - x, dz = BlockPos.getZ(key) - z, dy = BlockPos.getY(key) - lowest;
            if (dy >= HEIGHT) continue;

            at[count] = (dx + 16) | (dz + 16) << 5 | dy << 10;
            states[count++] = states[i];
            top = Math.max(top, dy);
            reach = Math.max(reach, Math.max(Math.abs(dx), Math.abs(dz)));
        }
        bottom[0] = lowest;
        return new Tree(Arrays.copyOf(at, count), Arrays.copyOf(states, count), top, reach);
    }

    /**
     * The trees the game grows in a chunk that reach beyond the plan it lies in, as they were grown for that plan:
     * four numbers each in {@code where}, the block x and z of its trunk, the height under its lowest block, and a
     * number of its own.
     */
    record ChunkTrees(int[] where, Tree[] trees) {}

    /** The flora of the biomes of one world, read as each is first met, and the trees grown in its chunks. */
    static final class Source {
        /** Chunks whose trees are kept, enough for the plans being made at any one time and those beside them. */
        private static final int KEPT = 65536;
        private final Map<Long, ChunkTrees> grown = new ConcurrentHashMap<>();

        final ServerLevel level;
        final Generator generator;
        private final List<Map<Holder<Biome>, FarFlora>> read = List.of(new ConcurrentHashMap<>(), new ConcurrentHashMap<>(), new ConcurrentHashMap<>());

        Source(ServerLevel level, Generator generator) {
            this.level = level;
            this.generator = generator;
        }

        /** The trees grown in a chunk for the plan it lies in, or null where that plan has not been made lately. */
        ChunkTrees trees(int chunkX, int chunkZ) {
            return grown.get(ChunkPos.asLong(chunkX, chunkZ));
        }

        void keep(int chunkX, int chunkZ, ChunkTrees trees) {
            // Plans are made outward from the player, so those kept longest are the least likely to be asked for.
            if (grown.size() >= KEPT) grown.clear();
            grown.put(ChunkPos.asLong(chunkX, chunkZ), trees);
        }

        FarFlora of(Holder<Biome> biome, int ground) {
            var known = read.get(ground);
            var flora = known.get(biome);
            if (flora != null) return flora;

            // One at a time: the features of two biomes may share what they are made of.
            synchronized (this) {
                flora = known.get(biome);
                if (flora == null) {
                    flora = FarFlora.read(biome, ground, level, generator);
                    known.put(biome, flora);
                }
                return flora;
            }
        }
    }

    private static FarFlora read(Holder<Biome> biome, int ground, ServerLevel level, Generator generator) {
        String name = biome.unwrapKey().map(key -> key.identifier().toString()).orElse("a biome without a name");
        try {
            long start = System.nanoTime();
            var reader = new Reader(biome, level, generator, turf(ground));
            var flora = reader.read();
            // A biome that grows nothing on snow or sand is the usual case and not worth a line.
            if (ground == TURF || flora != NONE) TerraForged.LOG.info("Distant ground: on {}, {} has {} trees at {} to a chunk and {} plants on {}% of the ground, read in {} ms{}",
                    GROUND_NAMES[ground], name, flora.trees.length, String.format("%.1f", reader.treesPerChunk), flora.plants.length,
                    Math.round(flora.plantChance * 100), (System.nanoTime() - start) / 1_000_000L,
                    reader.failed == 0 ? "" : " (" + reader.failed + " of its features could not be grown)");
            return flora;
        } catch (Throwable t) {
            TerraForged.LOG.warn("Distant ground: what grows in {} could not be read", name, t);
            return UNREAD;
        }
    }

    private static final class Reader {
        final Holder<Biome> biome;
        final Generator generator;
        final FarScratch patch;
        final List<Tree> trees = new ArrayList<>();
        final List<Float> treeWeights = new ArrayList<>();
        final Map<List<BlockState>, float[]> plants = new LinkedHashMap<>();
        float treesPerChunk;
        float plantsPerChunk;
        int failed;
        int grownCount;
        boolean grewTree;
        boolean[] growsTrees = new boolean[0];

        Reader(Holder<Biome> biome, ServerLevel level, Generator generator, BlockState turf) {
            this.biome = biome;
            this.generator = generator;
            this.patch = new FarScratch(level, biome, turf);
        }

        FarFlora read() {
            var vegetation = generator.getBiomeGenerator().getVegetation(biome);
            var config = vegetation.config;
            boolean custom = config != VegetationConfig.NONE;
            boolean river = BiomeUtil.has(biome, BiomeTags.IS_RIVER);

            if (!river) {
                // The mod sets these out on a lattice of its own, with the game's count of them left out, or
                // else once a chunk by the game's own rules.
                float places = 1F;
                if (custom) {
                    float lattice = 256F * config.frequency() * config.frequency() * PositionSampler.SQUASH_FACTOR;
                    float taken = config.density() >= 1F ? 1F : Math.min(1F, USUAL_VIABILITY / (1F - config.density()));
                    places = lattice * taken;
                }
                for (var feature : vegetation.features.trees()) grow(feature, places);
                // Grass is gone over twice or more where the mod sets a biome out.
                for (var feature : vegetation.features.grass()) grow(feature, custom ? 2F : 1F);
            }
            var other = vegetation.features.other();
            growsTrees = new boolean[other.length];
            for (int i = 0; i < other.length; i++) {
                grewTree = false;
                grow(other[i], 1F);
                growsTrees[i] = grewTree;
            }

            return build(custom);
        }

        /** Grows one feature and keeps what came of it, weighted by how often a chunk is given it. */
        void grow(PlacedFeature feature, float places) {
            try {
                float times = places * count(feature);
                if (times < 0.005F) return;

                var grown = feature.feature().value();
                var random = RandomSource.create(0L);
                var origin = new BlockPos(0, FarScratch.GROUND + 1, 0);
                for (int i = 0; i < GROWN; i++) {
                    patch.clear();
                    random.setSeed(1009L * i + 17L);
                    grown.place(patch, generator, random, origin);
                    keep(times / GROWN);
                }
                grownCount++;
            } catch (Throwable t) {
                failed++;
                TerraForged.LOG.debug("Distant ground: a feature of {} could not be grown", biome.unwrapKey().orElse(null), t);
            }
        }

        /** How many places a chunk gives the feature, by its own rules of placement, taken over a number of chunks. */
        float count(PlacedFeature feature) {
            var context = new PlacementContext(patch, generator, Optional.of(feature));
            var random = RandomSource.create(0L);
            long total = 0L;
            for (int i = 0; i < COUNTED; i++) {
                patch.clear();
                random.setSeed(7919L * i + 3L);
                // Far apart, since some features come and go over hundreds of blocks.
                var origin = new BlockPos(i * 1808, patch.getMinY(), i * 1264 - 9040);
                Stream<BlockPos> stream = Stream.of(origin);
                for (var modifier : feature.placement()) {
                    stream = stream.flatMap(pos -> modifier.getPositions(context, random, pos));
                }
                total += stream.count();
            }
            return total / (float) COUNTED;
        }

        /** Sorts what stands on the patch into a tree or into plants of the turf. */
        void keep(float weight) {
            int count = 0, top = -1;
            for (var entry : patch.set.long2ObjectEntrySet()) {
                int dy = BlockPos.getY(entry.getLongKey()) - FarScratch.GROUND - 1;
                if (dy < 0 || !shown(entry.getValue())) continue;
                count++;
                top = Math.max(top, dy);
            }
            if (count == 0) return;

            if (top >= 2) {
                keepTree(weight);
            } else {
                keepPlants(weight);
            }
        }

        void keepTree(float weight) {
            var tree = grown(patch, 0, 0);
            if (tree == null) return;
            grewTree = true;

            treesPerChunk += weight;
            if (trees.size() < MAX_TREES) {
                trees.add(tree);
                treeWeights.add(weight);
            } else {
                // No room for another shape: its share goes to one already kept.
                int to = trees.size() - 1;
                treeWeights.set(to, treeWeights.get(to) + weight);
            }
        }

        void keepPlants(float weight) {
            for (var entry : patch.set.long2ObjectEntrySet()) {
                long key = entry.getLongKey();
                if (BlockPos.getY(key) != FarScratch.GROUND + 1 || !shown(entry.getValue())) continue;

                var above = patch.set.get(BlockPos.offset(key, 0, 1, 0));
                var plant = above != null && shown(above) ? List.of(entry.getValue(), above) : List.of(entry.getValue());
                plantsPerChunk += weight;
                var share = plants.get(plant);
                if (share != null) {
                    share[0] += weight;
                } else if (plants.size() < MAX_PLANTS) {
                    plants.put(plant, new float[]{weight});
                }
            }
        }

        FarFlora build(boolean custom) {
            if (trees.isEmpty() && plants.isEmpty()) return failed > 0 && grownCount == 0 ? UNREAD : NONE;

            float[] treeUpTo = new float[trees.size()];
            float sum = 0F, total = 0F;
            for (float weight : treeWeights) total += weight;
            for (int i = 0; i < treeUpTo.length; i++) {
                sum += treeWeights.get(i);
                treeUpTo[i] = sum / total;
            }

            var stacks = new BlockState[plants.size()][];
            float[] plantUpTo = new float[stacks.length];
            sum = 0F;
            total = 0F;
            for (float[] share : plants.values()) total += share[0];
            int i = 0;
            for (var entry : plants.entrySet()) {
                sum += entry.getValue()[0];
                stacks[i] = entry.getKey().toArray(BlockState[]::new);
                plantUpTo[i++] = sum / total;
            }

            return new FarFlora(trees.toArray(Tree[]::new), treeUpTo, Math.min(1F, treesPerChunk / TREE_CELLS),
                    stacks, plantUpTo, Math.min(MAX_COVER, plantsPerChunk / 256F), custom, growsTrees);
        }

        /** Whether a block is worth showing from far off: not air, water or a thing with no body such as a vine. */
        static boolean shown(BlockState state) {
            if (state.isAir() || !state.getFluidState().isEmpty()) return false;
            if (state.getBlock() instanceof LeavesBlock) return true;
            if (state.is(Blocks.VINE) || state.is(Blocks.SNOW) || state.is(Blocks.COCOA)) return false;
            return true;
        }
    }
}
