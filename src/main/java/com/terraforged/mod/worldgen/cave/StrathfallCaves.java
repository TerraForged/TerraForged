package com.terraforged.mod.worldgen.cave;

import com.terraforged.mod.worldgen.Generator;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.strathfall.world.Caves;
import com.terraforged.strathfall.world.ChunkPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The simulation's caves, carved into a chunk: a network of winding tubes on three levels, reached from the surface
 * through adits in hillsides and walkable declines, with lava in the deepest and caverns of lava under some
 * volcanoes. The caves take a cave biome of the game where they run, and are decorated with its features.
 */
public class StrathfallCaves {
    /** Where in the plans round a chunk's own the ones north, west, east and south of it lie. */
    private static final int[] SIDES = {1, 3, 5, 7};
    /** Caves this far under the ground and deeper take a cave biome, as the mod's other caves do. */
    private static final int BIOME_DEPTH = 16;
    /** Blocks over a plan's highest ground that the mouth of an entrance may reach. */
    private static final int HEADROOM = 12;
    private static final int LAVA = 1;
    private static final int WATER = 2;

    private final ThreadLocal<long[]> scratch = ThreadLocal.withInitial(() -> new long[0]);
    /** The cave biomes found in each chunk that was carved, until it is decorated. */
    private final ConcurrentHashMap<ChunkPos, List<Holder<Biome>>> carved = new ConcurrentHashMap<>();

    public void carve(int seed, ChunkAccess chunk, Generator generator, StrathfallNoise noise) {
        var settings = noise.getSettings();
        if (settings.caveDensity <= 0.0) return;

        int startX = chunk.getPos().getMinBlockX();
        int startZ = chunk.getPos().getMinBlockZ();
        // Beyond the edge of a finite world there is only the sea, and at its edge the plans round a chunk run out.
        if (noise.local(startX - 64) != startX - 64 || noise.local(startX + 80) != startX + 80
                || noise.local(startZ - 64) != startZ - 64 || noise.local(startZ + 80) != startZ + 80) {
            return;
        }

        // 1. Everything that may wait for another thread comes first: the plans, and the caves of the plan's columns.
        var region = noise.region(seed, startX, startZ);
        var caves = region.world().caves;
        var plans = region.plans();
        var plan = plans.get(startX >> 5, startZ >> 5);
        var column = plan.caves;
        if (column == null) {
            var around = new ChunkPlan[9];
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    around[(dz + 1) * 3 + dx + 1] = dx == 0 && dz == 0 ? plan : plans.get(plan.chunkX + dx, plan.chunkZ + dz);
                }
            }

            // A column on an edge whose neighbour floods with the other fluid stays rock, so the two never meet.
            int flood = flood(plan);
            long[] dams = null;
            for (int side = 0; side < 4; side++) {
                if (flood(around[SIDES[side]]) == flood) continue;

                if (dams == null) dams = new long[ChunkPlan.AREA / 64];
                for (int along = 0; along < ChunkPlan.SIZE; along++) {
                    int index = switch (side) {
                        case 0 -> ChunkPlan.index(along, 0);
                        case 1 -> ChunkPlan.index(0, along);
                        case 2 -> ChunkPlan.index(ChunkPlan.SIZE - 1, along);
                        default -> ChunkPlan.index(along, ChunkPlan.SIZE - 1);
                    };
                    dams[index >>> 6] |= 1L << index;
                }
            }

            column = caves.column(around, settings.bottom - 1, plan.maxSurface + HEADROOM + 1, 1, flood, dams);
            plan.caves = column;
        }

        int baseX = plan.chunkX << 5;
        int baseZ = plan.chunkZ << 5;
        int baseY = settings.bottom;
        int topY = Math.min(plan.maxSurface + HEADROOM, generator.getMinY() + generator.getGenDepth() - 1);
        int layers = topY - baseY + 1;
        var tubes = Caves.reaching(column.tubes(), startX, baseY, startZ, startX + 15, topY, startZ + 15);
        if (tubes.isEmpty()) return;

        var pools = caves.pools(startX, baseY, startZ, startX + 15, topY, startZ + 15);
        int floodTop = caves.floodTop();

        // 2. The chunk's share of its plan's caves, a bit to a block. Nothing waits from here on.
        int words = (layers * ChunkPlan.AREA + 63) >>> 6;
        long[] bits = scratch.get();
        if (bits.length < words) {
            bits = new long[words];
            scratch.set(bits);
        } else {
            Arrays.fill(bits, 0, words, 0L);
        }

        if (!caves.carve(baseX, baseY, baseZ, layers, column, List.of(), bits, null, tubes, startX, startZ,
                startX + 15, startZ + 15)) {
            return;
        }

        // 3. Air where the caves run, and the fluid of the deepest ones.
        var air = Blocks.CAVE_AIR.defaultBlockState();
        var lava = Blocks.LAVA.defaultBlockState();
        var water = Blocks.WATER.defaultBlockState();
        var fluid = column.flood() == WATER ? water : lava;
        var pos = new BlockPos.MutableBlockPos();
        List<Holder<Biome>> biomes = null;
        Holder<Biome> biome = null;
        int biomeCell = Integer.MIN_VALUE;

        for (int word = 0; word < words; word++) {
            for (long left = bits[word]; left != 0; left &= left - 1) {
                int bit = (word << 6) | Long.numberOfTrailingZeros(left);
                int x = baseX + (bit & 31);
                int z = baseZ + ((bit >>> 5) & 31);
                int y = baseY + (bit >>> 10);
                pos.set(x, y, z);

                BlockState old = chunk.getBlockState(pos);
                if (old.isAir() || !old.getFluidState().isEmpty() || old.is(Blocks.BEDROCK)) continue;

                BlockState state = air;
                if (y <= floodTop && column.flood() != 0) {
                    state = fluid;
                } else if (!pools.isEmpty()) {
                    if (holds(pools, x, y, z)) {
                        state = lava;
                    } else if (welled(pools, x, y, z)) {
                        state = water;
                    }
                }
                chunk.setBlockState(pos, state, false);

                int ground = plan.ground[ChunkPlan.index(x & 31, z & 31)];
                // Features that are placed once a chunk ask for the biome at the bottom of its corner, snow among
                // them, so the lowest blocks keep the biome of the surface.
                if (y >= ground - BIOME_DEPTH || y < baseY + 8) continue;

                int cell = ((z & 15) >> 2) << 2 | (x & 15) >> 2;
                if (cell != biomeCell) {
                    biomeCell = cell;
                    biome = generator.getBiomeSource().getUnderGroundBiome(seed, x & ~3, z & ~3, CaveType.GLOBAL);
                    if (biomes == null) biomes = new ArrayList<>(2);
                    if (!biomes.contains(biome)) biomes.add(biome);
                }

                @SuppressWarnings("unchecked")
                var container = (PalettedContainer<Holder<Biome>>) chunk.getSection(chunk.getSectionIndex(y)).getBiomes();
                container.set((x & 15) >> 2, (y & 15) >> 2, (z & 15) >> 2, biome);
            }
        }

        if (biomes != null) {
            carved.put(chunk.getPos(), biomes);
        }
    }

    /** Places what the cave biomes of a chunk's caves grow in them. */
    public void decorate(ChunkAccess chunk, WorldGenLevel region, Generator generator) {
        var biomes = carved.remove(chunk.getPos());
        if (biomes == null) return;

        var pos = new BlockPos(chunk.getPos().getMinBlockX(), generator.getMinY(), chunk.getPos().getMinBlockZ());
        var random = new WorldgenRandom(new LegacyRandomSource(region.getSeed()));
        for (var biome : biomes) {
            NoiseCaveDecorator.decorate(pos, region, generator, biome.value().getGenerationSettings(), random);
        }
    }

    /**
     * The fluid a plan's lowest caves are flooded with, by the country most of its columns lie in: water under cold
     * country, lava under the rest.
     */
    private static int flood(ChunkPlan plan) {
        int cold = 0;
        int all = 0;
        for (int z = 2; z < ChunkPlan.SIZE; z += 4) {
            for (int x = 2; x < ChunkPlan.SIZE; x += 4) {
                if (plan.zone[ChunkPlan.index(x, z)] == ChunkPlan.COLD) cold++;
                all++;
            }
        }
        return cold * 2 > all ? WATER : LAVA;
    }

    private static boolean holds(List<Caves.Pool> pools, int x, int y, int z) {
        for (var pool : pools) {
            if (pool.holds(x, y, z)) return true;
        }
        return false;
    }

    private static boolean welled(List<Caves.Pool> pools, int x, int y, int z) {
        for (var pool : pools) {
            if (pool.watered(x, y, z)) return true;
        }
        return false;
    }
}
