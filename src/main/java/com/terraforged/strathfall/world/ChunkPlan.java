package com.terraforged.strathfall.world;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything needed to build any vertical slice of one 32x32 chunk column: surface heights, water, materials,
 * bedrock structure and the trees and boulders rooted in it. Immutable once returned by {@link Planner}.
 */
public final class ChunkPlan {
    public static final int SIZE = 32;
    public static final int AREA = SIZE * SIZE;
    public static final byte NO_COVER = -1;
    public static final byte ICE = 0;
    /** Ice newly formed at the edge of open water, still dark and clear. */
    public static final byte ICE_CLEAR = 1;
    /** Old ice hidden under snow, which is all that shows of it. */
    public static final byte ICE_SNOWY = 2;
    /** The glacial ice of a berg or an ice shelf: snow over its top, with bands of blue ice in its sides. */
    public static final byte ICE_GLACIAL = 3;
    public static final int FROSTS = 4;
    /** Glacial ice is snow over its top FIRN blocks, with a band of blue ice every GLACIAL_BANDS blocks below. */
    public static final int FIRN = 2;
    public static final int GLACIAL_BANDS = 4;

    /** Coarse climate class of a column: picks the ambient environment and marks shores for planting. */
    public static final byte TEMPERATE = 0;
    public static final byte HOT = 1;
    public static final byte COLD = 2;
    public static final byte VOLCANIC = 3;

    /** Landforms of {@link #form}: none of note, badlands, marsh, sand sea, karst, mesa and lava. */
    public static final byte FORM_NONE = 0;
    public static final byte FORM_BADLAND = 1;
    public static final byte FORM_MARSH = 2;
    public static final byte FORM_DUNES = 3;
    public static final byte FORM_KARST = 5;
    public static final byte FORM_MESA = 6;
    public static final byte FORM_LAVA = 7;

    public enum Habitat {
        OCEAN,
        SHORE,
        PLAINS,
        FOREST,
        MOUNTAIN,
        DESERT,
        SAVANNA,
        TUNDRA,
        TAIGA,
        JUNGLE,
        SWAMP,
        GLACIER,
        /** The bare upper slopes of an active volcano, and the ash and lava around it. */
        VOLCANO,
        WASTES,
        /** Shores and woods of volcanic islands. */
        ISLAND_SHORE,
        ISLAND_FOREST,
        /** Warm dry open country: steppe where it is mild, xeric scrub beside the deserts. Savanna is above. */
        STEPPE,
        SCRUB,
        /** The sea past the shelf, where the open ocean's beasts swim. The shallows are {@link #OCEAN}. */
        OPEN_OCEAN;

        public static final Habitat[] VALUES = values();
    }

    /**
     * A prefab to place with its base at ({@code x}, {@code y}, {@code z}). Exactly one of plant and boulder is set.
     * For a {@link Plant.Form#SEA} plant, {@code maturity} picks the colours of its water: cold, temperate or tropical
     * by thirds.
     */
    public record Feature(int x, int y, int z, Plant plant, Rock boulder, float maturity, int seed) {}

    /** Rock this far below the lowest top of solid rock anywhere near it is counted as out of sight. */
    private static final int OUT_OF_SIGHT = 6;

    public final int chunkX;
    public final int chunkZ;

    /** Y of the highest solid block. */
    public final int[] ground = new int[AREA];
    /** Y of the highest water block, or {@link Terrain#NO_WATER}. */
    public final int[] water = new int[AREA];
    public final boolean[] river = new boolean[AREA];
    /** True in the plunge pool right under a waterfall. */
    public final boolean[] foot = new boolean[AREA];
    /** Y of the highest block of the water coming down onto a river column over a fall, or {@link Terrain#NO_WATER}. */
    public final int[] spill = new int[AREA];
    /** True where a steep reach of river breaks white over rapids. */
    public final boolean[] rapids = new boolean[AREA];
    /** Direction a river column's water runs in: -128..127 for -pi..pi radians from +X toward +Z. */
    public final byte[] flow = new byte[AREA];
    /** Y of the highest lava block in a crater, or {@link Terrain#NO_WATER}. */
    public final int[] lava = new int[AREA];
    /**
     * Ice on water: how many of the topmost water blocks are frozen, and how many blocks stand above them. Where
     * iceBelow is negative the ice is a lip overhanging open water, its underside that many blocks clear of the water.
     */
    public final byte[] iceBelow = new byte[AREA];
    public final byte[] iceAbove = new byte[AREA];
    /** What frozen water looks like: {@link #ICE}, {@link #ICE_CLEAR}, {@link #ICE_SNOWY} or {@link #ICE_GLACIAL}. */
    public final byte[] frost = new byte[AREA];
    /** {@link Soil} ordinal of the surface block and of the soil beneath it. */
    public final byte[] top = new byte[AREA];
    public final byte[] under = new byte[AREA];
    /** Soil thickness including the surface block; zero means bare rock. */
    public final byte[] soilDepth = new byte[AREA];
    /** {@link Plant} ordinal of the ground cover standing on the surface, or {@link #NO_COVER}. */
    public final byte[] cover = new byte[AREA];
    /**
     * How many blocks tall the cover stands, as a column of its block from the ground up: kelp's height, or zero for
     * a cover of one block.
     */
    public final byte[] kelp = new byte[AREA];
    /** {@link Plant} ordinal of the plant floating on the water, in the block above it, or {@link #NO_COVER}. */
    public final byte[] afloat = new byte[AREA];
    public final byte[] habitat = new byte[AREA];
    /** Mean temperature in deg C and the moisture what grows there feels, see {@link MacroMap#moisture}. */
    /** How far the surface stands above the bottom of its top block, in [0, 1): what snow lying on it fills up. */
    public final float[] fraction = new float[AREA];
    public final float[] temperature = new float[AREA];
    public final float[] moisture = new float[AREA];
    /** The landform a column is part of, one of the FORM constants, for whoever names the country it lies in. */
    public final byte[] form = new byte[AREA];
    /** The climate of each column's country: one of the ZONE constants, which chooses its weather and sounds. */
    public final byte[] zone = new byte[AREA];
    public final int[] tint = new int[AREA];

    /** Bedrock structure, see {@link Geology#rock(int, int, float, float, int, int)}. */
    public final int[] province = new int[AREA];
    /** The rock of dry country at each column, from {@link Geology#dry}, or zero for none. */
    public final int[] dry = new int[AREA];
    public final float[] fold = new float[AREA];
    public final float[] strike = new float[AREA];
    public final int[] basementTop = new int[AREA];

    public final List<Feature> features = new ArrayList<>();
    /**
     * In a plan for far ground only, the ground and surface of each column of the plan and the ring round it,
     * a row of {@code SIZE + 2} at a time from the ring's lowest corner; null in any other plan.
     */
    public int[] rimGround;
    public double[] rimSurface;

    public int minGround = Integer.MAX_VALUE;
    public int maxGround = Integer.MIN_VALUE;
    /** Y of the lowest top of solid rock in the chunk: the ground less the soil on it. */
    public int minRock = Integer.MAX_VALUE;
    /** Highest block of ground or water anywhere in the chunk. */
    public int maxSurface = Integer.MIN_VALUE;
    /** The caves of the chunk's columns, once a section of it has carved them. */
    public volatile Caves.Column caves;

    ChunkPlan(final int chunkX, final int chunkZ) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
    }

    public static int index(final int x, final int z) {
        return (z << 5) | x;
    }

    /** Y of the highest block of anything in a column: ground, water, ice or lava. */
    public int top(final int index) {
        int top = ground[index];
        if (water[index] != Terrain.NO_WATER) {
            top = Math.max(top, water[index] + iceAbove[index]);
        }

        return lava[index] == Terrain.NO_WATER ? top : Math.max(top, lava[index]);
    }

    /**
     * The corners of the level under which this chunk's rock is out of sight, for {@link #outOfSight}. Each is
     * the lowest top of solid rock in the four chunks that meet at that corner, less a margin, so chunks that
     * share a corner agree on it and the level has no step where they meet.
     *
     * @param around  the nine chunks centred on this one, row by row from the lowest Z and X
     * @param corners receives the corner at the lowest X and Z, then highest X, then the two at the highest Z
     */
    public static void sightCorners(final ChunkPlan[] around, final int[] corners) {
        for (int corner = 0; corner < 4; corner++) {
            final int first = (corner >> 1) * 3 + (corner & 1);
            final int lowest = Math.min(Math.min(around[first].minRock, around[first + 1].minRock),
                    Math.min(around[first + 3].minRock, around[first + 4].minRock));

            corners[corner] = lowest - OUT_OF_SIGHT;
        }
    }

    /**
     * Y below which the rock of a column cannot be seen from the surface: it lies under the top of the solid
     * rock of the column and of every column beside it, in this chunk or the next.
     */
    public static int outOfSight(final int[] corners, final int x, final int z) {
        final double tx = x / (SIZE - 1.0);
        final double tz = z / (SIZE - 1.0);
        final double low = corners[0] + (corners[1] - corners[0]) * tx;
        final double high = corners[2] + (corners[3] - corners[2]) * tx;

        return (int) Math.floor(low + (high - low) * tz);
    }

    /** Turns a reader of strata to a column of this chunk, for reading its rock block by block. */
    public void strata(final int index, final Geology.Strata into) {
        into.column(province[index], dry[index], fold[index], strike[index], basementTop[index]);
    }

    public Rock rock(final int index, final int y) {
        return Geology.rock(province[index], dry[index], fold[index], strike[index], basementTop[index], y);
    }
}
