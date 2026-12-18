package com.terraforged.mod.compat.voxy;

import com.terraforged.mod.worldgen.biome.StrathfallBiomeSampler;
import com.terraforged.mod.worldgen.biome.surface.StrathfallSurface;
import com.terraforged.strathfall.far.FarColumns;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.Geology;
import com.terraforged.strathfall.world.Soil;
import com.terraforged.strathfall.world.Terrain;
import com.terraforged.strathfall.world.World;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;

/**
 * Turns the columns of one plan into the sections Voxy keeps, and hands them over: the ground with the blocks the
 * game would lay on it, filled as far down as any slope beside it shows, the water, ice and lava on it, each
 * column's biome, and snow where the biome is cold enough for it. Trees, caves, structures and whatever else the
 * game adds to a chunk after its ground are not here.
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

    private final FarColumns columns = new FarColumns();
    private final Geology.Strata strata = new Geology.Strata();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final Reference2IntOpenHashMap<BlockState> blockIds = new Reference2IntOpenHashMap<>();
    private final Reference2IntOpenHashMap<Holder<Biome>> biomeIds = new Reference2IntOpenHashMap<>();
    private final int[] biome = new int[BIOME_CELLS * BIOME_CELLS];
    private final boolean[] cold = new boolean[ChunkPlan.AREA];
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

            for (int dz = 0; dz < BIOME_CELL; dz++) {
                for (int dx = 0; dx < BIOME_CELL; dx++) {
                    int index = ChunkPlan.index(x + dx, z + dz);
                    cold[index] = holder.value().coldEnoughToSnow(pos.set(originX + x + dx, columns.top[index] + 1, originZ + z + dz));
                }
            }
        }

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
                    high = Math.max(high, columns.top[index]);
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
                        int blockId = blockIds.getInt(state);
                        if (blockId == -1) {
                            blockId = VoxyBridge.blockId(mapper, state);
                            blockIds.put(state, blockId);
                        }
                        id = VoxyBridge.compose(VoxyBridge.SKY_LIGHT, blockId, biomeId);
                        last = state;
                    }

                    data[((y - base) << 8) | (dz << 4) | dx] = id;
                    solid++;
                }
            }
        }

        return solid;
    }
}
