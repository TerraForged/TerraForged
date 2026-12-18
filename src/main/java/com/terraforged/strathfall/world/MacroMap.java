package com.terraforged.strathfall.world;

import java.util.List;

/**
 * The simulated world at map-cell resolution. Heights are in blocks relative to sea level: land is positive and
 * strictly descends along {@link #receiver} links until it reaches the ocean.
 */
public final class MacroMap {
    public static final int OUTLET = -1;

    public final int seed;
    public final Settings settings;
    public final int size;
    public final double cell;
    /**
     * What to add to a node's column and row for its place among the nodes of the whole world: zero in a finite
     * world. Anything drawn by lot for a node is drawn by this place, so two maps that share ground agree on it.
     */
    public final int baseI;
    public final int baseJ;

    public final float[] height;
    /** Annual precipitation index, roughly 0 (hyper-arid) to 1.2 (rainforest). Rivers, lakes and ice follow it. */
    public final float[] precipitation;
    /**
     * How wet the climate is for what grows, on the scale of {@link #precipitation}: the rain spread across the
     * wind and dried by heat in warm country. Plants, soils, marsh and the landforms of dry and wet country
     * follow it.
     */
    public final float[] moisture;
    /** Precipitation-weighted upstream area in blocks squared. */
    public final float[] discharge;
    /**
     * In a window of an endless world, the ice that flows through each node in a year, counted over the whole
     * world's drainage and not the window's alone; null in a finite world, where {@link Glaciers} counts it.
     */
    public float[] ice;
    /** Distance to the coastline: positive inland, negative out to sea. */
    public final float[] coast;
    /** Smoothed terrain gradient magnitude, blocks per block. */
    public final float[] slope;
    /**
     * The slope averaged over a hundred blocks or so: how steep the country is rather than the ground. It changes
     * slowly enough across the map that an edge it sets is a broad one.
     */
    public final float[] broadSlope;
    public final int[] receiver;
    /** Ground level enough to build on, in [0, 1]: basin floors, tableland tops and glacial valley floors. */
    public final float[] calm;
    /** Hill country weight in [0, 1]: rounded, level-topped fells and wide valleys. */
    public final float[] hills;
    /** Rolling country weight in [0, 1]: long, low swells of open ground. */
    public final float[] downs;
    /** Tableland weight in [0, 1]: flat-lying strata that weather into benches and cliffs. */
    public final float[] strata;
    /** How strongly ice shaped the ground, in [0, 1]: one on the floor and walls of a trough. */
    public final float[] glacial;
    /** Volcanic ground in [0, 1]: lava fields and the flanks of cones. */
    public final float[] volcanic;
    /**
     * The volcanic weight blurred over a hundred blocks or so. The landforms of dry and wet country give way to
     * a volcanic province by it, across a broad belt where the weight itself would begin within a node or two.
     */
    public final float[] broadVolcanic;
    /**
     * Where the lava shelf of an island volcano lies: one on the shelf, two on the unbroken ground of its holds,
     * and from a half down to zero in the sea beyond its edge, where stacks of its rock still stand.
     */
    public final float[] basalt;
    public final Volcano[] volcanoes;
    /**
     * The holds of the island volcanoes' shelves, each as {x, z, radius, height above the sea}: rounds of unbroken
     * level ground wide enough for a town, with no lava in them.
     */
    public final List<double[]> holds;
    /** Seamounts and guyots of the hotspot chains, youngest first along each chain. */
    public final List<Seamount> seamounts;
    /** Trenches on the ocean side of the island arcs. */
    public final List<Trench> trenches;
    /** Submarine canyons cut across the shelf and down the slope off the mouths of the great rivers. */
    public final List<Canyon> canyons;
    /** For each node on a lava shelf, the place in {@link #volcanoes} of the volcano it lies round, plus one. */
    private final byte[] isle;

    /**
     * A volcano. {@code rise} is the height of the cone above its footing; {@code top} is its flat summit relative
     * to sea level and {@code crater} the radius of that summit, both zero until the cone has been built.
     */
    public record Volcano(double x, double z, double radius, double rise, boolean island, boolean active, int seed,
                          double top, double crater) {
        /** Share of active volcanoes whose lava lies down a shaft in caverns under the crater, not in it. */
        private static final double SHAFT_SHARE = 0.4;

        Volcano(final double x, final double z, final double radius, final double rise, final boolean island,
                final boolean active, final int seed) {
            this(x, z, radius, rise, island, active, seed, 0.0, 0.0);
        }

        /** True for an active volcano whose crater opens down a shaft into lava caverns, holding no lava itself. */
        public boolean shaft() {
            return active && Noise.hash01(seed, 0x5af7, 0) < SHAFT_SHARE;
        }
    }

    /**
     * A seamount on the abyssal plain, one of a hotspot chain (the Emperor and Hawaiian seamounts). {@code top} is
     * its summit relative to sea level, always under the water; {@code plateau} is the share of its radius taken by
     * the summit. Old mounts that sank after the waves planed them are guyots (Great Meteor), with wide flat tops
     * and a rounded rim. Their flanks are broad and gently concave, swelling out along three rift zones and cut by
     * gullies running down them (Bowie seamount).
     */
    public record Seamount(double x, double z, double radius, double top, double plateau, int seed) {
        /** Three rift-zone ridges swell the footprint by this share of the radius, and noise by up to RAGGED. */
        private static final double RIFT_SWELL = 0.11;
        private static final double RAGGED = 0.07;
        /** Exponent of the concave flanks between the summit and the foot. */
        private static final double FLANK = 1.6;
        /** Share of the flank over which the summit rounds over into it, on a guyot and on a pointed mount. */
        private static final double GUYOT_SHOULDER = 0.14;
        private static final double PEAK_SHOULDER = 0.35;
        /** Gullies take up to this share off the rise at the middle of the flanks. */
        private static final double GULLY = 0.18;
        /** The footprint never reaches further than this share of the radius. */
        public static final double REACH = 1.0 + RIFT_SWELL + RAGGED;

        /** True for a flat-topped guyot. */
        public boolean guyot() {
            return plateau > 0.2;
        }

        /**
         * Share of the way from the floor up to the summit at a point: one at the centre, level across a guyot's
         * plateau, rounding over at its rim and falling along concave flanks to zero at the foot and beyond.
         */
        public double rise(final double px, final double pz) {
            final double dx = px - x;
            final double dz = pz - z;
            final double reach = radius * REACH;
            if (Math.abs(dx) >= reach || Math.abs(dz) >= reach) return 0.0;

            final double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance >= reach) return 0.0;

            // 1. The footprint: a rounded three-armed star, its lobes fading in toward the summit so a guyot's
            // plateau stays nearly round.
            final double out = distance / radius;
            final double ux = distance > 1e-6 ? dx / distance : 1.0;
            final double uz = distance > 1e-6 ? dz / distance : 0.0;
            final double phase = Noise.hash01(seed, 1, 0) * Math.PI * 2.0;
            final double lobes = RIFT_SWELL * Math.sin(3.0 * Math.atan2(dz, dx) + phase)
                    + RAGGED * Noise.fbm(seed, ux * 1.3, uz * 1.3, 2, 0.5);
            final double s = out / (1.0 + lobes * Noise.smoothstep(0.0, 1.0, out));
            if (s >= 1.0) return 0.0;

            // 2. The profile: level on the plateau, an eased shoulder, then concave flanks.
            final double shoulder = guyot() ? GUYOT_SHOULDER : PEAK_SHOULDER;
            final double t = Noise.clamp((s - plateau) / (1.0 - plateau), 0.0, 1.0);
            final double eased = t < shoulder ? t * t / (2.0 * shoulder) : t - shoulder * 0.5;
            final double down = eased / (1.0 - shoulder * 0.5);
            final double profile = Math.pow(1.0 - down, FLANK);

            // 3. Gullies down the flanks: narrow grooves along the zero lines of noise wrapped round the mount,
            // wandering a little as they go down.
            final double groove = 1.0 - Math.abs(Noise.simplex(seed + 1, ux * 2.6 + out * 0.7, uz * 2.6));
            final double gullies = GULLY * 4.0 * down * (1.0 - down) * Math.pow(groove, 6.0);

            return profile * (1.0 - gullies);
        }
    }

    /**
     * An ocean trench beside an island arc (the Mariana and Tonga trenches): its axis as a polyline, with the
     * ocean on the side of each segment's normal {@code (-dz, dx)} and the arc on the other. It shallows out over
     * the last stretch at either end.
     */
    public static final class Trench {
        private final double[] xs;
        private final double[] zs;

        Trench(final double[] xs, final double[] zs) {
            this.xs = xs.clone();
            this.zs = zs.clone();
        }

        /** Number of points on the axis. */
        public int size() {
            return xs.length;
        }

        public double x(final int k) {
            return xs[k];
        }

        public double z(final int k) {
            return zs[k];
        }

        /** The axis's X coordinates, shared rather than copied: callers must not change them. */
        double[] xs() {
            return xs;
        }

        double[] zs() {
            return zs;
        }
    }

    /**
     * A submarine canyon (Monterey, the Congo canyon), from its head on the shelf off a river mouth to where it
     * opens onto the slope. {@link #thalweg} is the height of its floor relative to sea level at each point, as
     * the map carries it there, never rising seaward; {@link #halfWidth} is how far either side the walls reach
     * the surrounding floor.
     */
    public static final class Canyon {
        private final double[] xs;
        private final double[] zs;
        private final double[] thalweg;
        private final double[] halfWidths;

        Canyon(final double[] xs, final double[] zs, final double[] thalweg, final double[] halfWidths) {
            this.xs = xs.clone();
            this.zs = zs.clone();
            this.thalweg = thalweg.clone();
            this.halfWidths = halfWidths.clone();
        }

        /** Number of points from the head to the foot. */
        public int size() {
            return xs.length;
        }

        public double x(final int k) {
            return xs[k];
        }

        public double z(final int k) {
            return zs[k];
        }

        public double thalweg(final int k) {
            return thalweg[k];
        }

        public double halfWidth(final int k) {
            return halfWidths[k];
        }

        /** The path's X coordinates, shared rather than copied: callers must not change them. */
        double[] xs() {
            return xs;
        }

        double[] zs() {
            return zs;
        }
    }

    MacroMap(final int seed, final Settings settings, final float[] height, final float[] precipitation,
             final float[] moisture, final float[] discharge, final float[] coast, final float[] slope,
             final float[] broadSlope, final int[] receiver,
             final float[] calm, final float[] strata, final float[] hills, final float[] downs,
             final float[] glacial, final float[] volcanic, final float[] broadVolcanic, final float[] basalt,
             final byte[] isle,
             final Volcano[] volcanoes, final List<double[]> holds, final List<Seamount> seamounts,
             final List<Trench> trenches, final List<Canyon> canyons) {
        this.seed = seed;
        this.settings = settings;
        this.size = settings.mapResolution;
        this.cell = settings.cellSize();
        this.baseI = (int) Math.round(settings.originX / cell);
        this.baseJ = (int) Math.round(settings.originZ / cell);
        this.height = height;
        this.precipitation = precipitation;
        this.moisture = moisture;
        this.discharge = discharge;
        this.coast = coast;
        this.slope = slope;
        this.broadSlope = broadSlope;
        this.receiver = receiver;
        this.calm = calm;
        this.strata = strata;
        this.hills = hills;
        this.downs = downs;
        this.glacial = glacial;
        this.volcanic = volcanic;
        this.broadVolcanic = broadVolcanic;
        this.basalt = basalt;
        this.isle = isle;
        this.volcanoes = volcanoes;
        this.holds = holds;
        this.seamounts = seamounts;
        this.trenches = trenches;
        this.canyons = canyons;
    }

    /**
     * The island volcano whose lava shelf a position lies on, or null. The position is given in map cells, as
     * {@link #gridCoord} returns them.
     */
    public Volcano isle(final double gx, final double gz) {
        final int i = (int) Math.round(gx);
        final int j = (int) Math.round(gz);
        if (i < 0 || j < 0 || i >= size || j >= size) return null;

        final int number = isle[j * size + i];

        return number == 0 ? null : volcanoes[number - 1];
    }

    /** The volcano whose cone covers a point, or null. Where cones overlap the nearest summit wins. */
    public Volcano volcano(final double x, final double z) {
        Volcano nearest = null;
        double best = 1.0;

        for (final Volcano volcano : volcanoes) {
            final double dx = x - volcano.x();
            final double dz = z - volcano.z();
            if (Math.abs(dx) >= volcano.radius() || Math.abs(dz) >= volcano.radius()) continue;

            final double distance = Math.sqrt(dx * dx + dz * dz) / volcano.radius();
            if (distance < best) {
                best = distance;
                nearest = volcano;
            }
        }

        return nearest;
    }

    public int index(final int i, final int j) {
        return j * size + i;
    }

    /** World X (or Z) of the centre of node column (or row) {@code i}. */
    public double position(final int i) {
        return (i + 0.5) * cell - settings.halfSize();
    }

    /** Continuous node-space coordinate of a world X (or Z); integer values sit on node centres. */
    public double gridCoord(final double world) {
        return (world + settings.halfSize()) / cell - 0.5;
    }

    /** World X of the centre of node column {@code i}, wherever the map lies in the world. */
    public double positionX(final int i) {
        return position(i) + settings.originX;
    }

    /** World Z of the centre of node row {@code j}. */
    public double positionZ(final int j) {
        return position(j) + settings.originZ;
    }

    /** Node-space coordinate of a world X. */
    public double gridX(final double world) {
        return gridCoord(world - settings.originX);
    }

    /** Node-space coordinate of a world Z. */
    public double gridZ(final double world) {
        return gridCoord(world - settings.originZ);
    }

    public boolean isLand(final int index) {
        return height[index] > 0f;
    }

    public float bilinear(final float[] field, final double gx, final double gz) {
        final int i0 = Noise.floor(gx);
        final int j0 = Noise.floor(gz);
        final float tx = (float) (gx - i0);
        final float tz = (float) (gz - j0);

        final float a = at(field, i0, j0);
        final float b = at(field, i0 + 1, j0);
        final float c = at(field, i0, j0 + 1);
        final float d = at(field, i0 + 1, j0 + 1);

        return (a + (b - a) * tx) * (1f - tz) + (c + (d - c) * tx) * tz;
    }

    /**
     * The four nodes round a position and how far it lies between them, for reading many fields there: each
     * reading is {@link #bilinear} of the field at that position.
     */
    public static final class Cell {
        private int near;
        private int east;
        private int south;
        private int far;
        private float tx;
        private float tz;

        public float bilinear(final float[] field) {
            final float a = field[near];
            final float b = field[east];
            final float c = field[south];
            final float d = field[far];

            return (a + (b - a) * tx) * (1f - tz) + (c + (d - c) * tx) * tz;
        }
    }

    /** Turns a cell to a position given in map cells, as {@link #gridCoord} returns them. */
    public void cell(final double gx, final double gz, final Cell cell) {
        final int i0 = Noise.floor(gx);
        final int j0 = Noise.floor(gz);
        final int west = i0 < 0 ? 0 : Math.min(i0, size - 1);
        final int east = i0 + 1 < 0 ? 0 : Math.min(i0 + 1, size - 1);
        final int north = (j0 < 0 ? 0 : Math.min(j0, size - 1)) * size;
        final int south = (j0 + 1 < 0 ? 0 : Math.min(j0 + 1, size - 1)) * size;

        cell.near = north + west;
        cell.east = north + east;
        cell.south = south + west;
        cell.far = south + east;
        cell.tx = (float) (gx - i0);
        cell.tz = (float) (gz - j0);
    }

    /** Catmull-Rom interpolation; smooth across nodes with only slight overshoot. */
    public float bicubic(final float[] field, final double gx, final double gz) {
        final int i0 = Noise.floor(gx);
        final int j0 = Noise.floor(gz);
        final float tx = (float) (gx - i0);
        final float tz = (float) (gz - j0);

        final float r0 = cubic(at(field, i0 - 1, j0 - 1), at(field, i0, j0 - 1), at(field, i0 + 1, j0 - 1), at(field, i0 + 2, j0 - 1), tx);
        final float r1 = cubic(at(field, i0 - 1, j0), at(field, i0, j0), at(field, i0 + 1, j0), at(field, i0 + 2, j0), tx);
        final float r2 = cubic(at(field, i0 - 1, j0 + 1), at(field, i0, j0 + 1), at(field, i0 + 1, j0 + 1), at(field, i0 + 2, j0 + 1), tx);
        final float r3 = cubic(at(field, i0 - 1, j0 + 2), at(field, i0, j0 + 2), at(field, i0 + 1, j0 + 2), at(field, i0 + 2, j0 + 2), tx);

        return cubic(r0, r1, r2, r3, tz);
    }

    private float at(final float[] field, final int i, final int j) {
        final int ci = i < 0 ? 0 : Math.min(i, size - 1);
        final int cj = j < 0 ? 0 : Math.min(j, size - 1);

        return field[cj * size + ci];
    }

    private static float cubic(final float p0, final float p1, final float p2, final float p3, final float t) {
        final float a = -0.5f * p0 + 1.5f * p1 - 1.5f * p2 + 0.5f * p3;
        final float b = p0 - 2.5f * p1 + 2f * p2 - 0.5f * p3;
        final float c = -0.5f * p0 + 0.5f * p2;

        return ((a * t + b) * t + c) * t + p1;
    }
}
