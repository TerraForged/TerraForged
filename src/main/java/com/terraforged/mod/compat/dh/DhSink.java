package com.terraforged.mod.compat.dh;

import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;
import com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint;
import com.seibel.distanthorizons.api.objects.data.IDhApiFullDataSource;
import com.terraforged.mod.compat.voxy.FarGround;
import com.terraforged.mod.compat.voxy.FarSections;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Takes the sections of the plans under one square that Distant Horizons asked for, and hands it the square's
 * columns as it holds them: each column a list of spans of one block, from the top of the world down to the
 * lowest block made, the air over the ground lit by the sky. One is kept by each thread that builds.
 */
final class DhSink implements FarSections.Sink {
    private static final int BLOCK_SHIFT = 28;
    private static final int LIGHT_SHIFT = 56;
    private static final int MASK = (1 << BLOCK_SHIFT) - 1;
    private static final int COLUMNS = DhGenerator.TILE * DhGenerator.TILE;
    private static final int PLANS = DhGenerator.TILE / FarGround.PLAN;
    private static final BlockState SAND = Blocks.SAND.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    /** How deep the sea beyond the edge of a world that has one is shown. */
    private static final int SEA_DEPTH = 24;

    private final long[] data = new long[4096];
    private final Reference2IntOpenHashMap<BlockState> blockIds = new Reference2IntOpenHashMap<>();
    private final Reference2IntOpenHashMap<Holder<Biome>> biomeIds = new Reference2IntOpenHashMap<>();
    private final List<BlockState> blocks = new ArrayList<>();
    private final List<Holder<Biome>> biomes = new ArrayList<>();

    /** Each column's spans from the lowest up: the block's number, and the lowest and the one over the highest Y. */
    private final long[][] values = new long[COLUMNS][];
    private final int[][] bottoms = new int[COLUMNS][];
    private final int[][] tops = new int[COLUMNS][];
    private final int[] counts = new int[COLUMNS];
    private final List<DhApiTerrainDataPoint> column = new ArrayList<>();

    private DhGenerator generator;
    private int tileX;
    private int tileZ;

    DhSink() {
        blockIds.defaultReturnValue(-1);
        biomeIds.defaultReturnValue(-1);
        for (int i = 0; i < COLUMNS; i++) {
            values[i] = new long[8];
            bottoms[i] = new int[8];
            tops[i] = new int[8];
        }
    }

    /** Builds the square whose lowest corner is at block ({@code blockX}, {@code blockZ}) into the source. */
    void build(DhGenerator generator, int blockX, int blockZ, IDhApiFullDataSource source, EDhApiWorldGenerationStep step) throws Throwable {
        if (this.generator != generator) {
            this.generator = generator;
            blockIds.clear();
            biomeIds.clear();
            blocks.clear();
            biomes.clear();
            block(Blocks.AIR.defaultBlockState());
        }
        tileX = blockX;
        tileZ = blockZ;
        Arrays.fill(counts, 0);

        var ground = generator.ground;
        int planX = Math.floorDiv(blockX, FarGround.PLAN);
        int planZ = Math.floorDiv(blockZ, FarGround.PLAN);
        for (int z = 0; z < PLANS; z++) {
            for (int x = 0; x < PLANS; x++) {
                if (ground.inside(planX + x, planZ + z)) {
                    ground.build(this, planX + x, planZ + z);
                } else {
                    sea(x * FarGround.PLAN, z * FarGround.PLAN, ground.seaLevel);
                }
            }
        }

        for (int z = 0; z < DhGenerator.TILE; z++) {
            for (int x = 0; x < DhGenerator.TILE; x++) {
                if (fill(z * DhGenerator.TILE + x)) source.setApiDataPointColumn(x, z, step, column);
            }
        }
    }

    /** Lays the plain sea that lies beyond the edge of a world over one plan's columns. */
    private void sea(int startX, int startZ, int seaLevel) {
        long sand = compose(FarSections.SKY_LIGHT, block(SAND), biome(generator.sea));
        long water = compose(FarSections.SKY_LIGHT, block(WATER), biome(generator.sea));
        for (int z = startZ; z < startZ + FarGround.PLAN; z++) {
            for (int x = startX; x < startX + FarGround.PLAN; x++) {
                int at = z * DhGenerator.TILE + x;
                add(at, sand, seaLevel - SEA_DEPTH - 1, seaLevel - SEA_DEPTH);
                add(at, water, seaLevel - SEA_DEPTH, seaLevel);
            }
        }
    }

    /**
     * Lists one column's spans for Distant Horizons, from the top of the world down, leaving out any air under the
     * lowest block. Returns false for a column with nothing in it.
     */
    private boolean fill(int at) {
        column.clear();
        int count = counts[at];
        long[] value = values[at];
        int first = 0;
        while (first < count && block(value[first]) == 0) first++;
        if (first == count) return false;

        int top = count - 1;
        while (block(value[top]) == 0) top--;
        // Air takes the biome of the highest block under it, which is what Distant Horizons tints it by.
        var biome = generator.biome(biomes.get(biome(value[top])));
        var air = generator.block(blocks.get(0));
        int minY = generator.levelMinY;

        int highest = tops[at][count - 1] - minY;
        if (highest < generator.levelHeight) {
            column.add(DhApiTerrainDataPoint.create((byte) 0, 0, FarSections.SKY_LIGHT, highest, generator.levelHeight, air, biome));
        }
        for (int i = count - 1; i >= first; i--) {
            long v = value[i];
            int bottom = Math.max(0, bottoms[at][i] - minY);
            int topY = Math.min(generator.levelHeight, tops[at][i] - minY);
            if (topY <= bottom) continue;

            int block = block(v);
            var state = blocks.get(block);
            column.add(DhApiTerrainDataPoint.create((byte) 0, state.getLightEmission(), light(v), bottom, topY,
                    block == 0 ? air : generator.block(state), block == 0 ? biome : generator.biome(biomes.get(biome(v)))));
        }
        return true;
    }

    @Override
    public long[] data() {
        return data;
    }

    @Override
    public int block(BlockState state) {
        int id = blockIds.getInt(state);
        if (id == -1) {
            id = blocks.size();
            blocks.add(state);
            blockIds.put(state, id);
        }
        return id;
    }

    @Override
    public int biome(Holder<Biome> biome) {
        int id = biomeIds.getInt(biome);
        if (id == -1) {
            id = biomes.size();
            biomes.add(biome);
            biomeIds.put(biome, id);
        }
        return id;
    }

    @Override
    public long compose(int light, int block, int biome) {
        return ((long) light << LIGHT_SHIFT) | ((long) block << BLOCK_SHIFT) | biome;
    }

    private static int light(long value) {
        return (int) (value >>> LIGHT_SHIFT);
    }

    private static int block(long value) {
        return (int) (value >>> BLOCK_SHIFT) & MASK;
    }

    private static int biome(long value) {
        return (int) value & MASK;
    }

    @Override
    public void section(int x, int y, int z, int solid) {
        int startX = (x << 4) - tileX;
        int startZ = (z << 4) - tileZ;
        int base = y << 4;
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int at = (startZ + dz) * DhGenerator.TILE + startX + dx;
                for (int dy = 0; dy < 16; dy++) {
                    add(at, data[(dy << 8) | (dz << 4) | dx], base + dy, base + dy + 1);
                }
            }
        }
    }

    /** Adds a span to the top of a column, joined to the one under it where that is of the same block and meets it. */
    private void add(int at, long value, int bottom, int top) {
        int count = counts[at];
        if (count > 0 && values[at][count - 1] == value && tops[at][count - 1] == bottom) {
            tops[at][count - 1] = top;
            return;
        }
        if (count == values[at].length) {
            values[at] = Arrays.copyOf(values[at], count * 2);
            bottoms[at] = Arrays.copyOf(bottoms[at], count * 2);
            tops[at] = Arrays.copyOf(tops[at], count * 2);
        }
        values[at][count] = value;
        bottoms[at][count] = bottom;
        tops[at][count] = top;
        counts[at] = count + 1;
    }
}
