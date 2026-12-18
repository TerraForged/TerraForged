package com.terraforged.strathfall.tiles;

/**
 * A rectangular window onto the endless lattice of one level of the simulation. Level 0 has the map's own cells
 * and each level above has cells twice as wide; a cell is named by its place in the whole lattice, so two windows
 * that overlap hold the same cells there.
 */
public final class Grid {
    public final int level;
    /** Lattice column and row of the window's first cell. */
    public final int i0;
    public final int j0;
    public final int nx;
    public final int nz;
    public final double dx;
    public final float[] h;
    public final boolean[] ocean;
    /** Land that is an island volcano's cone or lava shelf, standing where the continents leave sea; null if none was looked for. */
    public boolean[] isle;
    /** Land whose height is given from outside and never changes: where the window meets what lies beyond it. */
    public final boolean[] pin;
    /** Catchment in blocks squared that drains into a pinned node from beyond the window. */
    public final float[] inflow;
    public final float[] coast;
    public final float[] uplift;
    public final float[] hardness;
    public final float[] table;
    public final float[] tableHeight;
    public final float[] hills;
    public final float[] downs;
    public final int[] rcv;
    public final int[] stack;
    public final float[] area;
    /**
     * Where set, the catchment of each pinned node is this figure and nothing is added to it: the node belongs to
     * ground already simulated elsewhere, which has counted its water.
     */
    public float[] given;
    /**
     * Where set, the pinned nodes that water comes in by: the ground they belong to drains through them into
     * this window, so the window has to take that water on down.
     */
    public boolean[] entry;
    /**
     * Set with {@link #entry}: the pinned nodes that water can leave by, because the ground they belong to
     * carries it away from this window. A pinned node that is neither drains to an entry.
     */
    public boolean[] exit;

    Grid(final int level, final int i0, final int j0, final int nx, final int nz, final double dx) {
        final int count = nx * nz;

        this.level = level;
        this.i0 = i0;
        this.j0 = j0;
        this.nx = nx;
        this.nz = nz;
        this.dx = dx;
        this.h = new float[count];
        this.ocean = new boolean[count];
        this.pin = new boolean[count];
        this.inflow = new float[count];
        this.coast = new float[count];
        this.uplift = new float[count];
        this.hardness = new float[count];
        this.table = new float[count];
        this.tableHeight = new float[count];
        this.hills = new float[count];
        this.downs = new float[count];
        this.rcv = new int[count];
        this.stack = new int[count];
        this.area = new float[count];
    }

    /** World X of the centre of the window's column {@code i}. */
    public double x(final int i) {
        return (i0 + i + 0.5) * dx;
    }

    public double z(final int j) {
        return (j0 + j + 0.5) * dx;
    }

    public boolean holds(final int i, final int j) {
        return i >= 0 && j >= 0 && i < nx && j < nz;
    }

    /** Bilinear read at a lattice coordinate of this level, held level beyond the window. */
    public double sample(final float[] field, final double gi, final double gj) {
        final double li = gi - i0;
        final double lj = gj - j0;
        final int a = Math.max(0, Math.min(nx - 2, (int) Math.floor(li)));
        final int b = Math.max(0, Math.min(nz - 2, (int) Math.floor(lj)));
        final double tx = Math.max(0.0, Math.min(1.0, li - a));
        final double tz = Math.max(0.0, Math.min(1.0, lj - b));
        final int index = b * nx + a;
        final double top = field[index] + (field[index + 1] - field[index]) * tx;
        final double bottom = field[index + nx] + (field[index + nx + 1] - field[index + nx]) * tx;

        return top + (bottom - top) * tz;
    }
}
