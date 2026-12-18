package com.terraforged.mod.compat.voxy;

import com.terraforged.mod.worldgen.biome.StrathfallBiomeSampler;
import com.terraforged.mod.worldgen.biome.surface.StrathfallSurface;
import com.terraforged.strathfall.far.FarColumns;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.Geology;
import com.terraforged.strathfall.world.Noise;
import com.terraforged.strathfall.world.Soil;
import com.terraforged.strathfall.world.Terrain;
import com.terraforged.strathfall.world.World;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;

/**
 * Turns the columns of one plan into the sections Voxy keeps, and hands them over: the ground with the blocks the
 * game would lay on it, filled as far down as any slope beside it shows, the water, ice and lava on it, each
 * column's biome, and snow where the biome is cold enough for it. Woods are stood in for: where a biome grows
 * trees, plain ones of its kind are set about as thickly as it grows them, though not where the game will plant
 * its own. Caves, structures and whatever else the game adds to a chunk after its ground are not here.
 *
 * <p>One is kept by each thread that builds.
 */
final class FarSections {
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState LAVA = Blocks.LAVA.defaultBlockState();
    private static final BlockState ICE = Blocks.ICE.defaultBlockState();
    private static final BlockState SNOW = Blocks.SNOW.defaultBlockState();
    /** Biomes are named once for each square of this many columns, as the game itself keeps them. */
    private static final int BIOME_CELL = 4;
    private static final int BIOME_CELLS = FarColumns.SIZE / BIOME_CELL;
    private static final int TREE_CELL = 4;
    /** By soil: whether a tree may stand on it. */
    private static final boolean[] ROOTED = new boolean[Soil.VALUES.length];

    static {
        for (var soil : Soil.VALUES) {
            String name = soil.name();
            ROOTED[soil.ordinal()] = name.startsWith("GRASS") || name.startsWith("DIRT") || name.equals("NEEDLES")
                    || name.equals("MOSS") || name.equals("MUD");
        }
    }

    private final FarColumns columns = new FarColumns();
    private final Geology.Strata strata = new Geology.Strata();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final Reference2IntOpenHashMap<BlockState> blockIds = new Reference2IntOpenHashMap<>();
    private final Reference2IntOpenHashMap<Holder<Biome>> biomeIds = new Reference2IntOpenHashMap<>();
    private final int[] biome = new int[BIOME_CELLS * BIOME_CELLS];
    private final boolean[] cold = new boolean[ChunkPlan.AREA];
    private final Reference2ObjectOpenHashMap<Holder<Biome>, Wood> woods = new Reference2ObjectOpenHashMap<>();
    private final Wood[] wood = new Wood[BIOME_CELLS * BIOME_CELLS];
    /** For each column: the tree it holds leaves or the trunk of, the heights its leaves fill, and its trunk's top. */
    private final Wood[] tree = new Wood[ChunkPlan.AREA];
    private final int[] leafFrom = new int[ChunkPlan.AREA];
    private final int[] leafTo = new int[ChunkPlan.AREA];
    private final int[] trunkTo = new int[ChunkPlan.AREA];
    /** Y of the highest block of anything in each column, trees among it. */
    private final int[] cover = new int[ChunkPlan.AREA];
    private Object mapper;
    private Object section;
    private long[] data;
    private long air;

    FarSections() {
        blockIds.defaultReturnValue(-1);
        biomeIds.defaultReturnValue(-1);
    }

    /**
     * Builds and hands over the chunks of one plan, but for those of its four that {@code skip} marks, in the
     * order of {@link #chunk}. Returns how many sections went to Voxy.
     *
     * @param minY the lowest block of the world, and {@code maxY} the one above its highest
     */
    int build(Object engine, World world, StrathfallBiomeSampler sampler, int seed, int planX, int planZ,
              boolean[] skip, int minY, int maxY) throws Throwable {
        Object current = VoxyBridge.mapper(engine);
        if (current != mapper) {
            // Another world's store numbers blocks and biomes its own way.
            mapper = current;
            blockIds.clear();
            biomeIds.clear();
            air = VoxyBridge.compose(VoxyBridge.SKY_LIGHT, 0, 0);
        }
        if (section == null) {
            section = VoxyBridge.section();
            data = VoxyBridge.data(section);
        }

        columns.read(world, planX, planZ);
        var plan = columns.plan;
        int originX = planX << 5;
        int originZ = planZ << 5;

        for (int cell = 0; cell < biome.length; cell++) {
            int x = (cell % BIOME_CELLS) * BIOME_CELL;
            int z = (cell / BIOME_CELLS) * BIOME_CELL;
            int middle = ChunkPlan.index(x + BIOME_CELL / 2, z + BIOME_CELL / 2);
            var holder = sampler.sampleBiome(seed, originX + x + BIOME_CELL / 2, originZ + z + BIOME_CELL / 2, plan, middle);

            int id = biomeIds.getInt(holder);
            if (id == -1) {
                id = VoxyBridge.biomeId(mapper, holder);
                biomeIds.put(holder, id);
            }
            biome[cell] = id;

            var grown = woods.get(holder);
            if (grown == null) {
                grown = Wood.of(holder);
                woods.put(holder, grown);
            }
            wood[cell] = grown;

            for (int dz = 0; dz < BIOME_CELL; dz++) {
                for (int dx = 0; dx < BIOME_CELL; dx++) {
                    int index = ChunkPlan.index(x + dx, z + dz);
                    cold[index] = holder.value().coldEnoughToSnow(pos.set(originX + x + dx, columns.top[index] + 1, originZ + z + dz));
                }
            }
        }

        plant(seed, originX, originZ);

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
                VoxyBridge.insert(engine, mapper, section, (originX + startX) >> 4, sectionY, (originZ + startZ) >> 4, solid);
                sections++;
            }
        }

        return sections;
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
                // Snow lies on open ground, though not on ice.
                boolean snowy = cold[index] && bare && plan.top[index] != Soil.ICE.ordinal() && plan.top[index] != Soil.ICE_CLEAR.ordinal();
                boolean frozen = cold[index] && water != Terrain.NO_WATER && top == water;

                var grown = tree[index];
                if (grown != null) {
                    int biomeOf = biome[((startZ + dz) / BIOME_CELL) * BIOME_CELLS + (startX + dx) / BIOME_CELL];
                    int at = (dz << 4) | dx;
                    long leaves = id(grown.leaves, biomeOf);
                    for (int y = Math.max(leafFrom[index], base); y <= Math.min(leafTo[index], base + 15); y++) {
                        data[((y - base) << 8) | at] = leaves;
                        solid++;
                    }
                    long log = id(grown.log, biomeOf);
                    for (int y = Math.max(ground + 1, base); y <= Math.min(trunkTo[index], base + 15); y++) {
                        if (data[((y - base) << 8) | at] == air) solid++;
                        data[((y - base) << 8) | at] = log;
                    }
                }

                int from = Math.max(columns.floor[index], base);
                int to = Math.min(snowy ? top + 1 : top, base + 15);
                if (from > to) continue;

                int x = originX + startX + dx;
                int z = originZ + startZ + dz;
                int biomeId = biome[((startZ + dz) / BIOME_CELL) * BIOME_CELLS + (startX + dx) / BIOME_CELL];
                if (from <= ground) plan.strata(index, strata);

                BlockState last = null;
                long id = air;
                for (int y = from; y <= to; y++) {
                    BlockState state;
                    if (y <= ground) {
                        state = StrathfallSurface.ground(plan, index, x, z, y, strata);
                    } else if (y > top) {
                        state = SNOW;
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

        return solid;
    }

    private long id(BlockState state, int biomeId) throws Throwable {
        int blockId = blockIds.getInt(state);
        if (blockId == -1) {
            blockId = VoxyBridge.blockId(mapper, state);
            blockIds.put(state, blockId);
        }

        return VoxyBridge.compose(VoxyBridge.SKY_LIGHT, blockId, biomeId);
    }

    /**
     * Sets trees about the plan: at most one to each square of four columns, each kept two columns in from the
     * plan's edge so that all of its leaves lie in the plan. They stand only on open soil.
     */
    private void plant(int seed, int originX, int originZ) {
        var plan = columns.plan;
        Arrays.fill(tree, null);
        Arrays.fill(trunkTo, Integer.MIN_VALUE);
        System.arraycopy(columns.top, 0, cover, 0, cover.length);

        for (int cellZ = 0; cellZ < FarColumns.SIZE; cellZ += TREE_CELL) {
            for (int cellX = 0; cellX < FarColumns.SIZE; cellX += TREE_CELL) {
                int hash = Noise.hash(seed + 9151, originX + cellX, originZ + cellZ);
                int x = Math.max(2, Math.min(FarColumns.SIZE - 3, cellX + (hash & 3)));
                int z = Math.max(2, Math.min(FarColumns.SIZE - 3, cellZ + ((hash >> 2) & 3)));
                int index = ChunkPlan.index(x, z);

                var grown = wood[(z / BIOME_CELL) * BIOME_CELLS + x / BIOME_CELL];
                if (grown.chance <= 0F || ((hash >>> 8) & 0xffff) >= grown.chance * 65536F) continue;
                if (columns.top[index] != plan.ground[index] || !ROOTED[plan.top[index]] || trunkTo[index] != Integer.MIN_VALUE) continue;

                int height = grown.height + ((hash >>> 24) & 0x7f) % (grown.spread + 1);
                int crown = plan.ground[index] + height;
                trunkTo[index] = crown;
                if (tree[index] == null) {
                    tree[index] = grown;
                    leafFrom[index] = crown + 1;
                    leafTo[index] = crown;
                }

                for (int dz = -2; dz <= 2; dz++) {
                    for (int dx = -2; dx <= 2; dx++) {
                        boolean outer = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                        if (outer && Math.abs(dx) == Math.abs(dz)) continue;

                        // Broad leaves crown the trunk; a conifer's hang from near the ground, widest at the foot.
                        int from = grown.conifer ? plan.ground[index] + 2 : crown - 1;
                        int to = outer ? (grown.conifer ? from + Math.max(1, height / 3) : crown) : crown + 1;
                        leaves(ChunkPlan.index(x + dx, z + dz), grown, from, to);
                    }
                }
            }
        }
    }

    private void leaves(int index, Wood grown, int from, int to) {
        // Clear of the ground and of any snow on it.
        from = Math.max(from, columns.top[index] + 2);
        if (from > to) return;

        if (tree[index] == null || leafTo[index] < leafFrom[index]) {
            tree[index] = grown;
            leafFrom[index] = from;
            leafTo[index] = to;
        } else {
            leafFrom[index] = Math.min(leafFrom[index], from);
            leafTo[index] = Math.max(leafTo[index], to);
        }
        cover[index] = Math.max(cover[index], leafTo[index]);
    }

    /**
     * The trees that stand in for a biome's woods: their blocks, the share of squares of four columns that hold
     * one, the least height of a trunk and how much taller it may be.
     */
    private record Wood(BlockState log, BlockState leaves, float chance, int height, int spread, boolean conifer) {
        static final Wood NONE = new Wood(null, null, 0F, 0, 0, false);

        static Wood of(Holder<Biome> biome) {
            String name = biome.unwrapKey().map(key -> key.location().getPath()).orElse("");

            if (name.contains("birch")) return of(Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES, 0.7F, 5, 2, false);
            if (name.contains("dark_forest")) return of(Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_LEAVES, 0.95F, 5, 2, false);
            if (name.contains("bamboo_jungle")) return of(Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES, 0.35F, 7, 5, false);
            if (name.contains("sparse_jungle")) return of(Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES, 0.2F, 6, 4, false);
            if (name.contains("jungle")) return of(Blocks.JUNGLE_LOG, Blocks.JUNGLE_LEAVES, 0.9F, 7, 6, false);
            if (name.contains("mangrove")) return of(Blocks.MANGROVE_LOG, Blocks.MANGROVE_LEAVES, 0.6F, 5, 3, false);
            if (name.contains("cherry")) return of(Blocks.CHERRY_LOG, Blocks.CHERRY_LEAVES, 0.5F, 5, 2, false);
            if (name.contains("old_growth")) return of(Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, 0.7F, 10, 6, true);
            if (name.contains("taiga") || name.contains("grove")) return of(Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, 0.6F, 6, 3, true);
            if (name.contains("windswept_forest")) return of(Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES, 0.4F, 6, 3, true);
            if (name.contains("flower_forest")) return of(Blocks.OAK_LOG, Blocks.OAK_LEAVES, 0.45F, 4, 2, false);
            if (name.contains("wooded_badlands")) return of(Blocks.OAK_LOG, Blocks.OAK_LEAVES, 0.2F, 4, 2, false);
            if (name.contains("forest")) return of(Blocks.OAK_LOG, Blocks.OAK_LEAVES, 0.75F, 4, 2, false);
            if (name.contains("savanna")) return of(Blocks.ACACIA_LOG, Blocks.ACACIA_LEAVES, 0.1F, 5, 2, false);
            if (name.contains("swamp")) return of(Blocks.OAK_LOG, Blocks.OAK_LEAVES, 0.25F, 4, 2, false);
            if (name.contains("plains") || name.contains("meadow")) return of(Blocks.OAK_LOG, Blocks.OAK_LEAVES, 0.01F, 4, 2, false);

            return NONE;
        }

        private static Wood of(Block log, Block leaves, float chance, int height, int spread, boolean conifer) {
            return new Wood(log.defaultBlockState(), leaves.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true),
                    chance, height, spread, conifer);
        }
    }
}
