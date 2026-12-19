package com.terraforged.mod.worldgen.cave;

import com.terraforged.mod.worldgen.Generator;
import com.terraforged.mod.worldgen.biome.util.BiomeUtil;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.strathfall.world.Caves;
import com.terraforged.strathfall.world.ChunkPlan;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/**
 * The simulation's caves, carved into a chunk: a network of winding tubes on three levels, reached from the surface
 * through adits in hillsides and walkable declines, with lava in the deepest and caverns of lava under some
 * volcanoes. Each region of the caves takes a cave biome on each level of the network, as {@link CaveBiomes} chooses,
 * and is decorated with what that biome grows that the ground's own biome does not.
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
    /** The key of the tube that carved each voxel of {@link #scratch}; only read where that voxel is cave. */
    private final ThreadLocal<int[]> owners = ThreadLocal.withInitial(() -> new int[0]);
    private volatile CaveBiomes caveBiomes;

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
        int[] keys = owners.get();
        if (keys.length < layers * ChunkPlan.AREA) {
            keys = new int[layers * ChunkPlan.AREA];
            owners.set(keys);
        }

        if (!caves.carve(baseX, baseY, baseZ, layers, column, List.of(), bits, keys, tubes, startX, startZ,
                startX + 15, startZ + 15)) {
            return;
        }

        // A tube each key names, to choose its cave biome by. Every tube of a key has the same site: an entrance
        // shares the key of the node it leads to, whose own tubes start from it.
        var named = new Int2ObjectOpenHashMap<Caves.Tube>();
        for (var tube : tubes) {
            named.putIfAbsent(tube.key(), tube);
        }
        var choices = caveBiomes(generator.getBiomeSource().getRegistry());
        var picked = new Int2IntOpenHashMap();
        picked.defaultReturnValue(-1);
        List<Holder<Biome>> biomes = new ArrayList<>(2);

        // The chunk's quarts of biome, four blocks a side, each holding the place in biomes of its cave biome plus
        // one, or none.
        int quartBase = baseY >> 2;
        int quartsY = (topY >> 2) - quartBase + 1;
        byte[] quarts = new byte[quartsY * 16];

        // 3. Air where the caves run, and the fluid of the deepest ones; each quart of air takes the cave biome of
        // the first tube found in it. The air is plain air, as the game's own noise caves hold: features of cave
        // biomes that look for a floor or a roof start only from it.
        var air = Blocks.AIR.defaultBlockState();
        var lava = Blocks.LAVA.defaultBlockState();
        var water = Blocks.WATER.defaultBlockState();
        var fluid = column.flood() == WATER ? water : lava;
        var pos = new BlockPos.MutableBlockPos();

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
                chunk.setBlockState(pos, state);
                if (state != air) continue;

                int quart = (((y >> 2) - quartBase) * 4 + ((z & 15) >> 2)) * 4 + ((x & 15) >> 2);
                if (quarts[quart] != 0) continue;

                int key = keys[bit];
                int choice = picked.get(key);
                if (choice < 0) {
                    var tube = named.get(key);
                    var biome = tube == null ? null : choices.choose(caves.site(tube), caves.levels());
                    choice = 0;
                    if (biome != null) {
                        int index = biomes.indexOf(biome);
                        if (index < 0) {
                            index = biomes.size();
                            biomes.add(biome);
                        }
                        choice = index + 1;
                    }
                    picked.put(key, choice);
                }
                quarts[quart] = (byte) choice;
            }
        }
        if (biomes.isEmpty()) return;

        // 4. Each cave quart's biome spreads to the quarts round it, so that the floors and ceilings of a narrow tube
        // take it when features look for the biome at them.
        byte[] spread = quarts.clone();
        for (int qy = 0; qy < quartsY; qy++) {
            for (int qz = 0; qz < 4; qz++) {
                for (int qx = 0; qx < 4; qx++) {
                    int quart = (qy * 4 + qz) * 4 + qx;
                    if (quarts[quart] != 0) continue;

                    search:
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            for (int dx = -1; dx <= 1; dx++) {
                                int ny = qy + dy;
                                int nz = qz + dz;
                                int nx = qx + dx;
                                if (ny < 0 || ny >= quartsY || nz < 0 || nz > 3 || nx < 0 || nx > 3) continue;

                                byte near = quarts[(ny * 4 + nz) * 4 + nx];
                                if (near != 0) {
                                    spread[quart] = near;
                                    break search;
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. The cave biomes into the chunk, kept this far under the lowest ground of a quart's columns. Features
        // that are placed once a chunk ask for the biome at the bottom of its corner, snow among them, so the lowest
        // blocks keep the biome of the surface.
        for (int qz = 0; qz < 4; qz++) {
            for (int qx = 0; qx < 4; qx++) {
                int lowest = Integer.MAX_VALUE;
                for (int dz = 0; dz < 4; dz++) {
                    for (int dx = 0; dx < 4; dx++) {
                        int x = ((startX & 31) + qx * 4 + dx);
                        int z = ((startZ & 31) + qz * 4 + dz);
                        lowest = Math.min(lowest, plan.ground[ChunkPlan.index(x, z)]);
                    }
                }

                for (int qy = 0; qy < quartsY; qy++) {
                    byte choice = spread[(qy * 4 + qz) * 4 + qx];
                    int y = (quartBase + qy) << 2;
                    if (choice == 0 || y < baseY + 8 || y + 3 >= lowest - BIOME_DEPTH) continue;

                    @SuppressWarnings("unchecked")
                    var container = (PalettedContainer<Holder<Biome>>) chunk.getSection(chunk.getSectionIndex(y)).getBiomes();
                    container.set(qx, (y & 15) >> 2, qz, biomes.get(choice - 1));
                }
            }
        }
    }

    /**
     * Places what the cave biomes of a chunk's caves grow there and the biome of its ground does not, which has
     * already placed its own: their ores, springs and dungeons are the same features as the ground's, and are not
     * placed twice. The cave biomes are read from the chunk itself.
     */
    public void decorate(ChunkAccess chunk, WorldGenLevel region, Generator generator) {
        var choices = caveBiomes(generator.getBiomeSource().getRegistry());
        var found = new HashSet<Holder<Biome>>();
        for (var section : chunk.getSections()) {
            section.getBiomes().getAll(biome -> {
                if (choices.contains(biome)) found.add(biome);
            });
        }
        if (found.isEmpty()) return;

        var biomes = new ArrayList<>(found);
        biomes.sort(BiomeUtil.BIOME_SORTER);

        int startX = chunk.getPos().getMinBlockX();
        int startZ = chunk.getPos().getMinBlockZ();
        var ground = region.getBiome(new BlockPos(startX, region.getMinY(), startZ)).value().getGenerationSettings();
        var pos = new BlockPos(startX, generator.getMinY(), startZ);
        var random = new WorldgenRandom(new LegacyRandomSource(region.getSeed()));
        long seed = random.setDecorationSeed(region.getSeed(), startX, startZ);

        for (var biome : biomes) {
            var stages = biome.value().getGenerationSettings().features();
            for (int stage = GenerationStep.Decoration.LOCAL_MODIFICATIONS.ordinal(); stage < stages.size(); stage++) {
                var features = stages.get(stage);
                for (int index = 0; index < features.size(); index++) {
                    var feature = features.get(index).value();
                    if (ground.hasFeature(feature)) continue;

                    random.setFeatureSeed(seed, index, stage);
                    feature.placeWithBiomeCheck(region, generator, random, pos);
                }
            }
        }
    }

    /** The cave biomes of a registry, worked out on first use once its tags are bound. */
    private CaveBiomes caveBiomes(Registry<Biome> registry) {
        var known = caveBiomes;
        if (known != null && known.madeFrom(registry)) return known;

        known = CaveBiomes.of(registry);
        caveBiomes = known;
        return known;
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
