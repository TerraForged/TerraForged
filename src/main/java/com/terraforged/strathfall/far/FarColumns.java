package com.terraforged.strathfall.far;

import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.Terrain;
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
    private final float[] height = new float[WIDTH * WIDTH];
    private final Terrain.Column column = new Terrain.Column();

    /** Reads the plan whose lowest corner is at block ({@code planX * 32}, {@code planZ * 32}) of a world. */
    public void read(final World world, final int planX, final int planZ) {
        plan = world.planner.plan(planX, planZ, false);

        final int originX = planX << 5;
        final int originZ = planZ << 5;
        for (int z = -1; z <= SIZE; z++) {
            for (int x = -1; x <= SIZE; x++) {
                final int at = (z + 1) * WIDTH + x + 1;
                if (x >= 0 && z >= 0 && x < SIZE && z < SIZE) {
                    around[at] = plan.ground[ChunkPlan.index(x, z)];
                    height[at] = surface(around[at], plan.fraction[ChunkPlan.index(x, z)]);
                } else if ((x >= 0 && x < SIZE) || (z >= 0 && z < SIZE)) {
                    // The ring of columns round the plan, for the slopes that cross its edge. Corners are not needed.
                    world.terrain.sample(originX + x, originZ + z, column);
                    around[at] = column.ground;
                    height[at] = surface(column.ground, (float) Math.min(0.999, column.surface - Math.floor(column.surface)));
                }
            }
        }

        final int bottom = world.settings.bottom + 1;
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
