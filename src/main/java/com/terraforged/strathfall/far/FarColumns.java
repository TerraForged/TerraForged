package com.terraforged.strathfall.far;

import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.World;

/**
 * What a view from far off needs of the 32 by 32 columns of one plan: the plan itself, which holds the ground, the
 * water and what lies on top, and how far down each column must be filled so that no gap shows in a slope. Nothing
 * here is the game's: it is read straight from the simulation, with no chunk made.
 *
 * <p>One is kept by each thread that reads plans and used over and over.
 */
public final class FarColumns {
    public static final int SIZE = ChunkPlan.SIZE;
    private static final int WIDTH = SIZE + 2;

    /** The plan last read. It is made for this reader alone and is not kept in the world's cache of plans. */
    public ChunkPlan plan;
    /** Y of the lowest block to fill in each column: under the ground of every column beside it. */
    public final int[] floor = new int[ChunkPlan.AREA];
    /** Y of the highest block of anything in each column: ground, water, ice or lava. */
    public final int[] top = new int[ChunkPlan.AREA];

    /**
     * How steep the ground is at each column: the fall in blocks across the two columns either side of it, west to
     * east and north to south taken together. It is measured as the generator measures it for a chunk, so that what is
     * kept off steep ground there, snow above all, can be kept off the same ground here.
     */
    public final float[] slope = new float[ChunkPlan.AREA];

    private final int[] around = new int[WIDTH * WIDTH];
    private int bottom;
    private final float[] height = new float[WIDTH * WIDTH];

    /** Reads the plan whose lowest corner is at block ({@code planX * 32}, {@code planZ * 32}) of a world. */
    public void read(final World world, final int planX, final int planZ) {
        plan = world.planner.far(planX, planZ);

        final int originX = planX << 5;
        final int originZ = planZ << 5;
        for (int z = -1; z <= SIZE; z++) {
            for (int x = -1; x <= SIZE; x++) {
                final int at = (z + 1) * WIDTH + x + 1;
                if (x >= 0 && z >= 0 && x < SIZE && z < SIZE) {
                    around[at] = plan.ground[ChunkPlan.index(x, z)];
                    height[at] = surface(around[at], plan.fraction[ChunkPlan.index(x, z)]);
                } else if ((x >= 0 && x < SIZE) || (z >= 0 && z < SIZE)) {
                    // The ring of columns round the plan, for the slopes that cross its edge, as the plan was made
                    // with them. Corners are not needed.
                    final double surface = plan.rimSurface[at];
                    around[at] = plan.rimGround[at];
                    height[at] = surface(around[at], (float) Math.min(0.999, surface - Math.floor(surface)));
                }
            }
        }

        bottom = world.settings.bottom + 1;
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                final int index = ChunkPlan.index(x, z);
                final int at = (z + 1) * WIDTH + x + 1;
                final int lowest = Math.min(Math.min(around[at - 1], around[at + 1]),
                        Math.min(around[at - WIDTH], around[at + WIDTH]));

                // A block under the lowest neighbour, since a plan's ground and the terrain's may sit a block apart.
                floor[index] = Math.max(bottom, Math.min(plan.ground[index], lowest - 1));
                top[index] = plan.top(index);

                final float dx = height[at + 1] - height[at - 1];
                final float dz = height[at + WIDTH] - height[at - WIDTH];
                slope[index] = (float) Math.sqrt(dx * dx + dz * dz);
            }
        }
    }

    /**
     * Works out again how far down each column must be filled, once the plan's ground has been lowered in places:
     * from the ground of the plan as it is now, and from the ring round it lowered by {@code ringDrop}, the most that
     * the plan beside it may have lowered its own ground by.
     */
    public void refill(final int ringDrop) {
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                final int lowest = Math.min(Math.min(ground(x - 1, z, ringDrop), ground(x + 1, z, ringDrop)),
                        Math.min(ground(x, z - 1, ringDrop), ground(x, z + 1, ringDrop)));
                final int index = ChunkPlan.index(x, z);
                floor[index] = Math.max(bottom, Math.min(plan.ground[index], lowest - 1));
            }
        }
    }

    private int ground(final int x, final int z, final int ringDrop) {
        if (x >= 0 && z >= 0 && x < SIZE && z < SIZE) return plan.ground[ChunkPlan.index(x, z)];
        return around[(z + 1) * WIDTH + x + 1] - ringDrop;
    }

    /**
     * The surface of a column of the plan last read, or of the ring round it but not its corners, as the generator
     * holds it: ground and fraction, and never quite at the bottom of the block.
     */
    public float surface(final int x, final int z) {
        return height[(z + 1) * WIDTH + x + 1];
    }

    /** The height of a column's surface as the generator holds it: never quite at the bottom of its block. */
    private static float surface(final int ground, final float fraction) {
        return ground + Math.max(0.02F, fraction);
    }
}
