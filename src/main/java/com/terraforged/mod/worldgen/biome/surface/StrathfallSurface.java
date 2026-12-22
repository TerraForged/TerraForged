package com.terraforged.mod.worldgen.biome.surface;

import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.strathfall.world.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;

/**
 * Lays the ground the simulation planned over what the biomes' own surface rules left: each column's soil on top,
 * the soil beneath it, and under that the bedded rock of its province, so that a desert is sand over sandstone, a
 * badland shows its bands of clay and a volcano is dark to the core. Ice on cold water and the lava of craters are
 * set here too.
 */
public final class StrathfallSurface {
    /** How far below the ground the rock is given its own stone. Deeper than any cliff in a chunk shows. */
    private static final int ROCK_DEPTH = 48;

    private static final BlockState[] SOIL = new BlockState[Soil.VALUES.length];
    private static final BlockState[] ROCK = new BlockState[Rock.values().length];
    private static final BlockState[] FROST = new BlockState[ChunkPlan.FROSTS];
    /** The same rock outside deserts, where sandstone and coloured clay would clash with the green. */
    private static final BlockState[] COOL_ROCK = new BlockState[Rock.values().length];

    static {
        soil(Blocks.GRASS_BLOCK, Soil.GRASS, Soil.GRASS_DRY, Soil.GRASS_SUNNY, Soil.GRASS_COLD, Soil.GRASS_WET, Soil.GRASS_DEEP);
        soil(Blocks.DIRT, Soil.DIRT, Soil.DIRT_COLD);
        soil(Blocks.COARSE_DIRT, Soil.DIRT_DRY);
        soil(Blocks.MUD, Soil.MUD);
        soil(Blocks.PACKED_MUD, Soil.MUD_DRY);
        soil(Blocks.SAND, Soil.SAND, Soil.SAND_WHITE, Soil.GRAVEL_SAND_WHITE);
        soil(Blocks.RED_SAND, Soil.SAND_RED);
        // Volcanic sands and gravels are laid as plain gravel: nothing black lies on a bar or a beach.
        soil(Blocks.GRAVEL, Soil.GRAVEL, Soil.GRAVEL_SAND, Soil.PEBBLES, Soil.PEBBLES_FROZEN, Soil.SAND_ASH, Soil.GRAVEL_VOLCANIC, Soil.GRAVEL_BASALT);
        soil(Blocks.MOSSY_COBBLESTONE, Soil.GRAVEL_MOSSY);
        soil(Blocks.SNOW_BLOCK, Soil.SNOW);
        soil(Blocks.PODZOL, Soil.NEEDLES);
        soil(Blocks.CLAY, Soil.CLAY_OCEAN, Soil.OOZE);
        soil(Blocks.TUFF, Soil.ASH);
        // Lava ground, cooled or with its crust still glowing, is dark rock. No magma blocks are placed anywhere.
        soil(Blocks.SMOOTH_BASALT, Soil.MAGMA, Soil.LAVA_CRUST);
        soil(Blocks.PACKED_ICE, Soil.ICE);
        soil(Blocks.BLUE_ICE, Soil.ICE_CLEAR);
        soil(Blocks.CALCITE, Soil.SALT);
        soil(Blocks.DIORITE, Soil.SALT_RIM);
        soil(Blocks.FIRE_CORAL_BLOCK, Soil.CORAL_RED, Soil.CORAL_ORANGE);
        soil(Blocks.HORN_CORAL_BLOCK, Soil.CORAL_YELLOW, Soil.CORAL_GREEN, Soil.CORAL_LIME);
        soil(Blocks.BRAIN_CORAL_BLOCK, Soil.CORAL_PINK);
        soil(Blocks.BUBBLE_CORAL_BLOCK, Soil.CORAL_PURPLE, Soil.CORAL_VIOLET);
        soil(Blocks.TUBE_CORAL_BLOCK, Soil.CORAL_BLUE, Soil.CORAL_CYAN);
        soil(Blocks.DEAD_BRAIN_CORAL_BLOCK, Soil.CORAL_WHITE, Soil.CORAL_DEAD);
        soil(Blocks.MOSS_BLOCK, Soil.MOSS);
        soil(Blocks.SMOOTH_BASALT, Soil.BASALT);
        // Scree and bare rock take the stone of the strata they lie on.

        rock(Blocks.STONE, Rock.STONE);
        rock(Blocks.DIORITE, Rock.QUARTZITE, Rock.MARBLE);
        rock(Blocks.DEEPSLATE, Rock.SLATE);
        rock(Blocks.SMOOTH_BASALT, Rock.BASALT);
        rock(Blocks.TUFF, Rock.VOLCANIC);
        rock(Blocks.CALCITE, Rock.CALCITE, Rock.CHALK);
        rock(Blocks.SANDSTONE, Rock.SANDSTONE);
        rock(Blocks.RED_SANDSTONE, Rock.SANDSTONE_RED);
        rock(Blocks.SMOOTH_SANDSTONE, Rock.SANDSTONE_WHITE);
        rock(Blocks.ANDESITE, Rock.SHALE);
        rock(Blocks.RED_TERRACOTTA, Rock.CLAY_RED);
        rock(Blocks.BROWN_TERRACOTTA, Rock.CLAY_BROWN);
        rock(Blocks.TERRACOTTA, Rock.CLAY_SCARLET);
        rock(Blocks.ORANGE_TERRACOTTA, Rock.CLAY_ORANGE);
        rock(Blocks.YELLOW_TERRACOTTA, Rock.CLAY_YELLOW);
        rock(Blocks.WHITE_TERRACOTTA, Rock.CLAY_WHITE);
        rock(Blocks.LIGHT_GRAY_TERRACOTTA, Rock.CLAY_GREY);
        rock(Blocks.PURPLE_TERRACOTTA, Rock.CLAY_PURPLE);

        System.arraycopy(ROCK, 0, COOL_ROCK, 0, ROCK.length);
        cool(Blocks.STONE, Rock.SANDSTONE, Rock.CLAY_YELLOW, Rock.CLAY_ORANGE);
        cool(Blocks.GRANITE, Rock.SANDSTONE_RED, Rock.CLAY_RED, Rock.CLAY_SCARLET, Rock.CLAY_BROWN);
        cool(Blocks.ANDESITE, Rock.SANDSTONE_WHITE, Rock.CLAY_WHITE, Rock.CLAY_GREY, Rock.CLAY_PURPLE);

        FROST[ChunkPlan.ICE] = Blocks.ICE.defaultBlockState();
        FROST[ChunkPlan.ICE_CLEAR] = Blocks.BLUE_ICE.defaultBlockState();
        FROST[ChunkPlan.ICE_SNOWY] = Blocks.SNOW_BLOCK.defaultBlockState();
        FROST[ChunkPlan.ICE_GLACIAL] = Blocks.PACKED_ICE.defaultBlockState();
    }

    private StrathfallSurface() {}

    public static void apply(ChunkAccess chunk, int seed, StrathfallNoise noise) {
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();

        // The plan is found before anything is held, since finding it may wait on a region being simulated.
        var strata = new Geology.Strata();
        var pos = new BlockPos.MutableBlockPos();
        int bottom = chunk.getMinY() + 1;

        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int x = minX + dx;
                int z = minZ + dz;
                var plan = noise.plan(seed, x, z);
                int index = noise.planIndex(seed, x, z);

                int ground = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, dx, dz);
                if (ground < bottom) continue;

                plan.strata(index, strata);
                // Heights in the plan and in the chunk may sit a block apart; the strata are read at the plan's.
                int shift = plan.ground[index] - ground;

                BlockState[] rocks = hot(plan, index) ? ROCK : COOL_ROCK;
                boolean muddy = miry(plan, index);
                // A bank is mostly dirt, with gravel in patches a few blocks across.
                boolean gravelly = !muddy && (com.terraforged.strathfall.world.Noise.hash(7331, x >> 1, z >> 1) & 7) < 3;

                int depth = plan.soilDepth[index];
                int soilFloor = ground - depth;
                int rockFloor = Math.max(bottom, ground - ROCK_DEPTH);

                for (int y = ground; y >= rockFloor; y--) {
                    var current = chunk.getBlockState(pos.set(dx, y, dz));
                    if (current.isAir() || !current.getFluidState().isEmpty()) continue;

                    BlockState state = solid(plan, index, strata, rocks, muddy, gravelly, y > soilFloor, y == ground, y + shift);

                    if (state != current) {
                        chunk.setBlockState(pos, state);
                    }
                }

                // Grass does not grow under water or under ice.
                int surface = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, dx, dz);
                if (surface > ground && chunk.getBlockState(pos.set(dx, ground, dz)).is(Blocks.GRASS_BLOCK)) {
                    chunk.setBlockState(pos, Blocks.DIRT.defaultBlockState());
                }

                freeze(chunk, plan, index, pos, dx, dz, ground, surface);
                lava(chunk, plan, index, pos, dx, dz, ground, shift);
                falls(chunk, seed, noise, pos, x, z, dx, dz);
            }
        }
    }

    private static final int[] SIDE_X = {1, 0, -1, 0};
    private static final int[] SIDE_Z = {0, 1, 0, -1};
    /** A river standing this far above the column beside it pours down onto it. */
    private static final int FALL_MIN = 2;
    /** The furthest a fall's water comes down from the river it runs off, in steps from one column to the next. */
    private static final int FALL_STEPS = 5;

    /**
     * Water going over a drop. A river keeps its level to the brink of a waterfall and takes it up again at the foot,
     * and water laid while a world is made never runs by itself, so the face between the two would stand dry. Each
     * column that a river stands well above, right beside it, is filled with falling water from its own top to the
     * river's level, and so is each that the plan has the river's water come down on further out from the lip. It is
     * worked out from the plans alone, so the two sides of a chunk border agree.
     */
    private static void falls(ChunkAccess chunk, int seed, StrathfallNoise noise, BlockPos.MutableBlockPos pos,
                              int x, int z, int dx, int dz) {
        int brink = Integer.MIN_VALUE;
        for (int side = 0; side < 4; side++) {
            brink = Math.max(brink, riverLevel(seed, noise, x + SIDE_X[side], z + SIDE_Z[side]));
        }

        brink = Math.max(brink, noise.plan(seed, x, z).spill[noise.planIndex(seed, x, z)]);

        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, dx, dz);
        if (brink < top + FALL_MIN) return;

        // As the game itself would leave them: water running off the river at the top, and falling below it.
        var falling = net.minecraft.world.level.material.Fluids.FLOWING_WATER.getFlowing(8, true).createLegacyBlock();
        int steps = stepsFromRiver(seed, noise, x, z, brink);
        var running = net.minecraft.world.level.material.Fluids.FLOWING_WATER.getFlowing(8 - steps, false).createLegacyBlock();
        for (int y = top + 1; y <= brink; y++) {
            chunk.setBlockState(pos.set(dx, y, dz), y == brink ? running : falling);
        }
    }

    /** The level of the river on a column, or the least of all numbers where none runs. */
    private static int riverLevel(int seed, StrathfallNoise noise, int x, int z) {
        var plan = noise.plan(seed, x, z);
        int index = noise.planIndex(seed, x, z);
        return plan.river[index] ? plan.water[index] : Integer.MIN_VALUE;
    }

    /**
     * How many columns water at the given level has run across to a column since it left the river. The game thins it
     * by one at each, and keeps it as it was laid only where it is as thin as that.
     */
    private static int stepsFromRiver(int seed, StrathfallNoise noise, int x, int z, int level) {
        for (int steps = 1; steps < FALL_STEPS; steps++) {
            for (int ox = -steps; ox <= steps; ox++) {
                int oz = steps - Math.abs(ox);
                if (riverLevel(seed, noise, x + ox, z + oz) >= level || riverLevel(seed, noise, x + ox, z - oz) >= level) {
                    return steps;
                }
            }
        }
        return FALL_STEPS;
    }

    /** The block of one height of a column's ground: its top, the soil under that, or the rock at {@code strataY}. */
    private static BlockState solid(ChunkPlan plan, int index, Geology.Strata strata, BlockState[] rocks, boolean muddy,
                                    boolean gravelly, boolean inSoil, boolean top, int strataY) {
        if (!inSoil) return rocks[strata.rock(strataY).ordinal()];

        byte soil = top ? plan.top[index] : plan.under[index];
        if (!muddy && (soil == Soil.MUD.ordinal() || soil == Soil.MUD_DRY.ordinal())) {
            return (gravelly ? Blocks.GRAVEL : soil == Soil.MUD.ordinal() ? Blocks.DIRT : Blocks.COARSE_DIRT).defaultBlockState();
        }

        return soil(strata, soil, strataY, rocks);
    }

    /**
     * The block at height {@code y} of the ground of a plan's column at ({@code x}, {@code z}), as {@link #apply}
     * lays it where the chunk's ground stands at the plan's own height: for whoever shows the ground with no chunk
     * made. {@code strata} must have been turned to the column with {@link ChunkPlan#strata}.
     */
    public static BlockState ground(ChunkPlan plan, int index, int x, int z, int y, Geology.Strata strata) {
        int ground = plan.ground[index];
        boolean muddy = miry(plan, index);
        boolean gravelly = !muddy && (com.terraforged.strathfall.world.Noise.hash(7331, x >> 1, z >> 1) & 7) < 3;
        var state = solid(plan, index, strata, hot(plan, index) ? ROCK : COOL_ROCK, muddy, gravelly,
                y > ground - plan.soilDepth[index], y == ground, y);

        // Grass does not grow under water or under ice.
        return y == ground && plan.top(index) > ground && state.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState() : state;
    }

    /**
     * The ice at height {@code y} of a column's water, as {@link #apply} freezes it, or null where the water is
     * open. Lips of ice that overhang open water are left out here as they are there.
     */
    public static BlockState ice(ChunkPlan plan, int index, int y) {
        int water = plan.water[index];
        int below = plan.iceBelow[index];
        if (water == Terrain.NO_WATER || below <= 0) return null;

        int top = water + plan.iceAbove[index];
        if (y > top || y < Math.max(plan.ground[index] + 1, water - below + 1)) return null;

        int frost = plan.frost[index];
        if (y == top) return FROST[frost];
        if (frost != ChunkPlan.ICE_GLACIAL) return Blocks.ICE.defaultBlockState();

        return Math.floorMod(y - water, ChunkPlan.GLACIAL_BANDS) == 2 ? Blocks.BLUE_ICE.defaultBlockState() : Blocks.PACKED_ICE.defaultBlockState();
    }

    private static void freeze(ChunkAccess chunk, ChunkPlan plan, int index, BlockPos.MutableBlockPos pos,
                               int dx, int dz, int ground, int water) {
        if (plan.water[index] == Terrain.NO_WATER || water <= ground) return;
        if (!chunk.getFluidState(pos.set(dx, water, dz)).is(Fluids.WATER)) return;

        // Lips of ice that overhang open water are left out: they need the blocks beside them.
        int below = plan.iceBelow[index];
        int above = plan.iceAbove[index];
        if (below <= 0) return;

        int frost = plan.frost[index];
        int from = Math.max(ground + 1, water - below + 1);
        int top = water + above;

        for (int y = from; y <= top; y++) {
            BlockState state;
            if (y == top) {
                state = FROST[frost];
            } else if (frost == ChunkPlan.ICE_GLACIAL) {
                state = Math.floorMod(y - water, ChunkPlan.GLACIAL_BANDS) == 2 ? Blocks.BLUE_ICE.defaultBlockState() : Blocks.PACKED_ICE.defaultBlockState();
            } else {
                state = Blocks.ICE.defaultBlockState();
            }
            chunk.setBlockState(pos.set(dx, y, dz), state);
        }
    }

    private static void lava(ChunkAccess chunk, ChunkPlan plan, int index, BlockPos.MutableBlockPos pos,
                             int dx, int dz, int ground, int shift) {
        int lava = plan.lava[index];
        if (lava == Terrain.NO_WATER) return;

        for (int y = ground + 1; y <= lava - shift; y++) {
            if (chunk.getBlockState(pos.set(dx, y, dz)).isAir()) {
                chunk.setBlockState(pos, Blocks.LAVA.defaultBlockState());
            }
        }
    }

    private static BlockState soil(Geology.Strata strata, byte soil, int y, BlockState[] rocks) {
        var state = SOIL[soil];
        if (state != null) return state;

        var rock = rocks[strata.rock(y).ordinal()];
        if (soil == Soil.SCREE.ordinal() && rock.is(Blocks.STONE)) return Blocks.COBBLESTONE.defaultBlockState();

        return rock;
    }

    private static void soil(Block block, Soil... soils) {
        for (var soil : soils) SOIL[soil.ordinal()] = block.defaultBlockState();
    }

    private static void cool(Block block, Rock... rocks) {
        for (var rock : rocks) COOL_ROCK[rock.ordinal()] = block.defaultBlockState();
    }

    /**
     * Desert alone, where sandstone and bands of clay belong: the desert's own ground, and the cliffs of its mesas
     * and badlands, which are too steep to count as anything but mountain. Savanna, scrub and every other country
     * take plain stone, whatever landform stands in them.
     */
    public static boolean hot(ChunkPlan plan, int index) {
        var habitat = ChunkPlan.Habitat.VALUES[plan.habitat[index]];
        if (habitat == ChunkPlan.Habitat.DESERT) return true;
        if (habitat != ChunkPlan.Habitat.MOUNTAIN) return false;

        byte form = plan.form[index];
        return form == ChunkPlan.FORM_BADLAND || form == ChunkPlan.FORM_MESA || form == ChunkPlan.FORM_DUNES;
    }

    /** Marsh and swamp, where mud belongs. Elsewhere, as on river banks, it is laid as dirt and gravel. */
    private static boolean miry(ChunkPlan plan, int index) {
        return plan.form[index] == ChunkPlan.FORM_MARSH || plan.habitat[index] == ChunkPlan.Habitat.SWAMP.ordinal();
    }

    private static void rock(Block block, Rock... rocks) {
        for (var rock : rocks) ROCK[rock.ordinal()] = block.defaultBlockState();
    }
}
