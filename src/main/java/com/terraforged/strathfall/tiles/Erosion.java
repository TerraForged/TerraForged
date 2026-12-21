package com.terraforged.strathfall.tiles;

import com.terraforged.strathfall.world.*;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

/**
 * The stream-power simulation of {@link com.terraforged.strathfall.world.MacroBuilder}, run on a window of an
 * endless world instead of on one whole finite one. Everything a cell starts from is read at its place in the
 * world, so two windows agree wherever nothing from beyond either has reached. What lies beyond a window comes in
 * through its pinned nodes: land whose height is given, which water may leave by or enter by.
 *
 * <p>Prototype: volcanoes, lava shelves, glacial troughs and the sculpted sea floor are left out.
 */
public final class Erosion {
    static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1};
    static final int[] DZ = {0, 1, 1, 1, 0, -1, -1, -1};
    private static final double DIAGONAL = Math.sqrt(2.0);

    private static final double AREA_EXPONENT = 0.45;
    private static final double ERODIBILITY = 0.085;
    private static final double MIN_GRADIENT = 6e-4;
    /**
     * Fall of a channel cut for water that comes in at a pinned node. Filled ground already lies at the least
     * gradient, so a channel across it that is any longer than the straight way has to fall more gently still.
     */
    private static final double CUT_GRADIENT = MIN_GRADIENT * 0.1;
    private static final int REFILL_INTERVAL = 20;
    private static final double HEIGHT_GAMMA = 0.86;
    private static final double SUMMIT_KNEE = 0.75;
    private static final double LOWLAND_GAMMA = 1.25;
    private static final int LIFT_LOOKAHEAD = 3;
    private static final double[] RAIN_RANKS = {0.0, 0.11, 0.30, 0.60, 0.87, 1.0};
    private static final double[] RAIN_LEVELS = {0.05, 0.20, 0.40, 0.62, 0.92, 1.25};
    private static final double TABLE_RISE = 0.03;
    private static final double CAPROCK_FROM = 1.2e5;
    private static final double CAPROCK_TO = 6.0e5;
    private static final double CAPROCK_RESISTANCE = 0.03;
    private static final double REPOSE = 0.87;
    private static final double HILL_SOFTENING = 0.5;
    private static final double DOWN_SOFTENING = 0.75;
    private static final double TABLE_CLIFF = 5.0;
    private static final double RIDGE_CONTRAST = 0.34;
    /** Enclosed water smaller than this, in blocks squared, is made land. */
    private static final double POND_AREA = 107_000.0;
    /**
     * Enclosed water narrower than this, in blocks, is land on the finest level too, where the land field leaves
     * scraps of sea a cell or two across beside the coast that would end a river short of it.
     */
    private static final double POND_SPAN = 320.0;
    /** Nodes in from a window's edge that are pinned to the level above. Two of them make one cell of that level. */
    public static final int RING = 2;
    public static final int OUTLET = -1;

    /**
     * Catchment raised to {@link #AREA_EXPONENT}, read from a table by the top bits of the catchment: its
     * exponent and eleven bits of its mantissa. Exact to a few parts in ten thousand, the same on every machine,
     * and many times quicker than the power itself, which the simulation asks for at every node of every step.
     */
    private static final int POWER_FROM = (127 + 6) << 11;
    private static final float[] POWER = new float[(44 - 6) << 11];

    static {
        for (int index = 0; index < POWER.length; index++) {
            final float low = Float.intBitsToFloat((index + POWER_FROM) << 12);
            final float high = Float.intBitsToFloat((index + POWER_FROM + 1) << 12);
            POWER[index] = (float) Math.pow((low + (double) high) * 0.5, AREA_EXPONENT);
        }
    }

    private static double power(final float area) {
        final int index = (Float.floatToRawIntBits(area) >>> 12) - POWER_FROM;

        return POWER[Math.max(0, Math.min(POWER.length - 1, index))];
    }

    /** Drainage is routed afresh on every this-many-th step, and kept between. */
    public static int ROUTE_EVERY = 2;

    /** Nanoseconds spent filling, routing, ordering, eroding and settling. */
    public static final long[] PHASE = new long[5];

    public final int seed;
    public final Settings settings;
    public final Tectonics tectonics;
    public final Geology geology;
    public final float seaThreshold;
    private final InlandSeas inland;
    private final InlandSeas ponds;

    public Erosion(final int seed, final Settings settings) {
        this.seed = seed;
        this.settings = settings;
        this.tectonics = new Tectonics(seed, settings, true);
        this.geology = new Geology(seed, settings, tectonics);
        this.seaThreshold = threshold();
        this.inland = new InlandSeas(tectonics, seaThreshold, cell(Tiles.TOP), settings.inlandSeaFill);
        // Islands and filled seas wall water in as the mainland does.
        this.ponds = new InlandSeas((x, z) -> {
            final double landness = tectonics.landness(x, z);
            return landness < seaThreshold && !raised(x, z, landness) && !inland.filled(x, z);
        }, cell(0), POND_SPAN);
    }

    /** True where the land field leaves sea but the water would be an enclosed basin small enough to fill. */
    public boolean inland(final double x, final double z) {
        return filled(x, z, 0);
    }

    /** As {@link #inland}, for a node of a level: on the coarser levels a scrap is too small to be seen. */
    private boolean filled(final double x, final double z, final int level) {
        return inland.filled(x, z) || (level <= 1 && ponds.filled(x, z));
    }

    /** Cell width of a level in blocks. */
    public double cell(final int level) {
        return settings.cellSize() * (1 << level);
    }

    /**
     * The landness below which there is sea, fixed for the whole world so that every window draws the same coast.
     * It is read off a spread of points wide enough to stand for land everywhere.
     */
    private float threshold() {
        final int n = 512;
        final double step = settings.worldSize * 24.0 / n;
        final float[] landness = new float[n * n];

        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                landness[j * n + i] = (float) tectonics.landness((i - n / 2 + 0.5) * step, (j - n / 2 + 0.5) * step);
            }
        });

        Arrays.sort(landness);

        return landness[(int) Math.min(landness.length - 1, (1.0 - settings.landFraction) * landness.length)];
    }

    /**
     * A window ready to simulate. With no parent it starts from a plain that slopes to the nearest coast, and
     * {@code edgeSea} then makes its edge open sea for water to leave by. With a parent, a window of the level
     * above that covers this one and a cell more, it starts from the parent's surface and its outer ring is
     * pinned to it.
     */
    public Grid create(final int level, final int i0, final int j0, final int nx, final int nz, final Grid parent,
                       final boolean edgeSea) {
        return create(level, i0, j0, nx, nz, parent, edgeSea, null);
    }

    /** The smooth fields over a window, for {@link #create} to share between the levels of one tile. */
    public Object lattice(final Grid window) {
        return new Lattice(window);
    }

    /** As above, reading the smooth fields from {@code shared} if it is given and the level is fine enough. */
    public Grid create(final int level, final int i0, final int j0, final int nx, final int nz, final Grid parent,
                       final boolean edgeSea, final Object shared) {
        return create(level, i0, j0, nx, nz, parent, edgeSea, shared, false);
    }

    /**
     * As above. A {@code patch} is a window with no margin, whose every node is kept: its distance to the coast is
     * read from the parent, since the window is too small to measure it, and its ring knows which of its nodes
     * the parent's water comes in by and which it leaves by, so that none of it is stranded at the ring.
     */
    public Grid create(final int level, final int i0, final int j0, final int nx, final int nz, final Grid parent,
                       final boolean edgeSea, final Object shared, final boolean patch) {
        final Grid grid = new Grid(level, i0, j0, nx, nz, cell(level));

        final Lattice lattice = level > Lattice.LEVEL ? null : shared != null ? (Lattice) shared
                : level < Lattice.LEVEL ? new Lattice(grid) : null;
        final boolean[] isle = new boolean[nx * nz];
        grid.isle = isle;
        IntStream.range(0, nz).parallel().forEach(j -> {
            for (int i = 0; i < nx; i++) {
                final boolean border = edgeSea && (i == 0 || j == 0 || i == nx - 1 || j == nz - 1);
                final double x = grid.x(i);
                final double z = grid.z(j);
                // Far from any coast the coarse figure is enough to tell land from sea; near one the field is read.
                double landness = lattice == null ? tectonics.landness(x, z) : lattice.sample(Lattice.LAND, x, z);
                if (lattice != null && level < Lattice.LEVEL && Math.abs(landness - seaThreshold) < COAST_BAND) {
                    landness = tectonics.landness(x, z);
                }

                boolean sea = landness < seaThreshold;
                if (sea && !border && raised(x, z, landness)) {
                    sea = false;
                    isle[j * nx + i] = true;
                }
                if (sea && !border && filled(x, z, level)) {
                    sea = false;
                }

                grid.ocean[j * nx + i] = border || sea;
            }
        });

        if (patch) {
            for (int j = 0; j < nz; j++) {
                for (int i = 0; i < nx; i++) {
                    grid.coast[j * nx + i] = (float) parent.sample(parent.coast, (i0 + i + 0.5) * 0.5 - 0.5,
                            (j0 + j + 0.5) * 0.5 - 0.5);
                }
            }
        } else {
            drainPonds(grid);
            coastDistance(grid);
        }

        fields(grid, lattice);

        IntStream.range(0, nz).parallel().forEach(j -> {
            for (int i = 0; i < nx; i++) {
                final int index = j * nx + i;
                if (grid.ocean[index]) continue;

                final double jitter = Noise.hash01(seed + 101 * level, i0 + i, j0 + j);
                if (parent == null) {
                    grid.h[index] = (float) (0.5 + jitter + grid.coast[index] * 0.004);
                    continue;
                }

                final double inherited = parent.sample(parent.h, (i0 + i + 0.5) * 0.5 - 0.5, (j0 + j + 0.5) * 0.5 - 0.5);
                final int ring = patch ? 1 : RING;
                if (i < ring || j < ring || i >= nx - ring || j >= nz - ring) {
                    grid.pin[index] = true;
                    grid.h[index] = patch ? ringHeight(parent, i0 + i, j0 + j) : (float) Math.max(0.3, inherited);
                } else {
                    final double rough = 1.0 + 0.06 * (jitter - 0.5) * (1.0 - grid.table[index]);
                    grid.h[index] = (float) Math.max(0.3, inherited * rough) + (float) (jitter * 0.4);
                }
            }
        });

        if (parent != null) {
            inflow(grid, parent);
        }

        return grid;
    }

    /** Landness this close to the sea threshold is read from the field itself, not from the coarse lattice. */
    private static final double COAST_BAND = 0.06;

    /**
     * The fields that drive the simulation on the cells of a coarse level of the world's lattice, over a window.
     * They change over kilometres, so the finer levels read them from here between cells; reading the noise
     * itself at every fine node costs as much as simulating the window.
     */
    private final class Lattice {
        static final int LEVEL = 2;
        static final int LAND = 0;
        static final int UPLIFT = 1;
        static final int TABLE = 2;
        static final int HILLS = 3;
        static final int DOWNS = 4;
        static final int HARDNESS = 5;

        final double spacing = cell(LEVEL);
        final int k0;
        final int l0;
        final int nx;
        final int nz;
        final float[][] fields = new float[6][];

        Lattice(final Grid grid) {
            this.k0 = (int) Math.floor(grid.x(0) / spacing - 0.5) - 1;
            this.l0 = (int) Math.floor(grid.z(0) / spacing - 0.5) - 1;
            this.nx = (int) Math.ceil(grid.x(grid.nx - 1) / spacing - 0.5) + 2 - k0;
            this.nz = (int) Math.ceil(grid.z(grid.nz - 1) / spacing - 0.5) + 2 - l0;
            for (int f = 0; f < fields.length; f++) {
                fields[f] = new float[nx * nz];
            }

            IntStream.range(0, nz).parallel().forEach(l -> {
                for (int k = 0; k < nx; k++) {
                    final double x = (k0 + k + 0.5) * spacing;
                    final double z = (l0 + l + 0.5) * spacing;
                    final int index = l * nx + k;
                    fields[LAND][index] = (float) tectonics.landness(x, z);
                    fields[UPLIFT][index] = (float) tectonics.uplift(x, z);
                    fields[TABLE][index] = (float) tectonics.tableland(x, z);
                    fields[HILLS][index] = (float) tectonics.hillCountry(x, z);
                    fields[DOWNS][index] = (float) tectonics.downland(x, z);
                    fields[HARDNESS][index] = (float) geology.hardness(x, z);
                }
            });
        }

        double sample(final int field, final double x, final double z) {
            final double gx = x / spacing - 0.5 - k0;
            final double gz = z / spacing - 0.5 - l0;
            final int a = Math.max(0, Math.min(nx - 2, (int) Math.floor(gx)));
            final int b = Math.max(0, Math.min(nz - 2, (int) Math.floor(gz)));
            final double tx = gx - a;
            final double tz = gz - b;
            final float[] values = fields[field];
            final int index = b * nx + a;
            final double top = values[index] + (values[index + 1] - values[index]) * tx;
            final double bottom = values[index + nx] + (values[index + nx + 1] - values[index + nx]) * tx;

            return top + (bottom - top) * tz;
        }
    }

    /** Land volcanoes stand one to a cell of this many blocks at most, where the crust is volcanic. */
    private static final double VOLCANO_SPACING = 760.0;
    /** As the finite simulation has them: the least cone built, the flat summit's share of the radius, and the cone's shape. */
    public static final double MIN_CONE = 40.0;
    public static final double SUMMIT_SHARE = 0.1;
    public static final double FOOT_RUN = 0.55;
    public static final double CONE_POWER = 1.8;

    /**
     * Where volcanoes may stand on land within a stretch of the world, largest reach included: one candidate to a
     * cell of a lattice over the whole world, kept where the crust is volcanic, exactly as a finite world places
     * them. Whether a cone is built there depends on the ground and is decided when a tile is made.
     */
    public List<MacroMap.Volcano> sites(final double x0, final double z0, final double x1, final double z1) {
        final List<MacroMap.Volcano> sites = new ArrayList<>();
        final double tallest = settings.volcanoRise();
        final double reach = 420.0;
        for (int cz = (int) Math.floor((z0 - reach) / VOLCANO_SPACING); cz <= (int) Math.floor((z1 + reach) / VOLCANO_SPACING); cz++) {
            for (int cx = (int) Math.floor((x0 - reach) / VOLCANO_SPACING); cx <= (int) Math.floor((x1 + reach) / VOLCANO_SPACING); cx++) {
                final double x = (cx + 0.15 + 0.7 * Noise.hash01(seed + 85, cx, cz)) * VOLCANO_SPACING;
                final double z = (cz + 0.15 + 0.7 * Noise.hash01(seed + 86, cx, cz)) * VOLCANO_SPACING;
                final double chance = Noise.hash01(seed + 87, cx, cz);
                if (chance > 0.4 || tectonics.volcanic(x, z) < 0.55 || tectonics.landness(x, z) < seaThreshold + 0.03) continue;

                final double size = Noise.hash01(seed + 88, cx, cz);
                final double radius = 210.0 + 190.0 * size;
                final double rise = Math.min(radius * 0.5, tallest * (0.4 + 0.45 * size));
                sites.add(new MacroMap.Volcano(x, z, radius, rise, false, chance < 0.16, Noise.hash(seed + 89, cx, cz), 0.0, 0.0));
            }
        }

        return sites;
    }

    /** The ragged foot of a cone: how far out it reaches toward a place. */
    public double foot(final MacroMap.Volcano site, final double x, final double z) {
        return site.radius() * (0.8 + 0.16 * Noise.simplex(seed + 90, x / 150.0, z / 150.0));
    }

    /** Island arcs start one to a cell of this many blocks, where there is open sea for one. */
    public static final double ARC_CELL = 8192.0;
    /** How far from where its arc starts an island's shelf can reach. */
    private static final double ARC_REACH = 4500.0;
    /** A lava shelf keeps this far short of the mainland, as a difference in landness, which leaves a strait. */
    private static final double STRAIT = 0.012;
    private static final double[] SHELF_LEVELS = {5.0, 12.0, 21.0};

    private final Map<Long, List<MacroMap.Volcano>> arcs = new ConcurrentHashMap<>();

    /**
     * The island volcanoes whose shelves could reach into a stretch of the world. They stand in arcs as a finite
     * world's do, one arc to a cell of a lattice over the whole world, placed by the land field alone, so every
     * tile, seam and patch finds the same ones.
     */
    public List<MacroMap.Volcano> islands(final double x0, final double z0, final double x1, final double z1) {
        final List<MacroMap.Volcano> found = new ArrayList<>();
        for (int cz = (int) Math.floor((z0 - ARC_REACH) / ARC_CELL); cz <= (int) Math.floor((z1 + ARC_REACH) / ARC_CELL); cz++) {
            for (int cx = (int) Math.floor((x0 - ARC_REACH) / ARC_CELL); cx <= (int) Math.floor((x1 + ARC_REACH) / ARC_CELL); cx++) {
                for (final MacroMap.Volcano site : arc(cx, cz)) {
                    final double reach = site.radius() * 3.0;
                    if (site.x() + reach > x0 && site.x() - reach < x1 && site.z() + reach > z0 && site.z() - reach < z1) {
                        found.add(site);
                    }
                }
            }
        }

        return found;
    }

    /** The cones of the island arc that starts in one cell of the lattice of arcs, in order along it; often none. */
    public List<MacroMap.Volcano> arc(final int cx, final int cz) {
        final long key = ((long) cx << 32) | (cz & 0xffffffffL);
        List<MacroMap.Volcano> made = arcs.get(key);
        if (made != null) return made;

        made = new ArrayList<>();
        final Settings climate = settings.copy();
        climate.climateSpan = climate.worldSize;
        final double tallest = settings.volcanoRise();
        final int salt = Noise.hash(seed + 81, cx, cz);
        for (int attempt = 0; attempt < 8 && made.isEmpty(); attempt++) {
            double x = (cx + Noise.hash01(salt, attempt, 0)) * ARC_CELL;
            double z = (cz + Noise.hash01(salt, attempt, 1)) * ARC_CELL;
            if (tectonics.landness(x, z) > seaThreshold - 0.1 || Climate.seaLevelTemperature(climate, z) < 4.0
                    || inland.filled(x, z)) continue;

            double heading = Noise.hash01(salt, attempt, 2) * Math.PI * 2.0;
            final double turn = (Noise.hash01(salt, attempt, 3) - 0.5) * 0.9;
            final int cones = 2 + (int) (Noise.hash01(salt, attempt, 4) * 3.0);
            for (int cone = 0; cone < cones; cone++) {
                final double size = 1.0 - 0.14 * cone + 0.25 * (Noise.hash01(salt + 1, attempt, cone) - 0.5);
                final double radius = Noise.clamp(430.0 * size, 180.0, 520.0);
                final double rise = Math.min(radius * 0.5, tallest * (0.45 + 0.55 * size));
                if (tectonics.landness(x, z) < seaThreshold - 0.04 && !inland.filled(x, z) && rise >= MIN_CONE) {
                    made.add(new MacroMap.Volcano(x, z, radius, rise, true, cone < 2, Noise.hash(salt + 2, attempt, cone),
                            rise, radius * SUMMIT_SHARE));
                }

                final double spacing = radius * (1.35 + 0.5 * Noise.hash01(salt + 3, attempt, cone));
                x += Math.cos(heading) * spacing;
                z += Math.sin(heading) * spacing;
                heading += turn;
            }
        }

        if (arcs.size() > 4096) {
            arcs.clear();
        }
        arcs.put(key, made);

        return made;
    }

    private final Map<Long, List<MacroMap.Trench>> trenchCells = new ConcurrentHashMap<>();

    /** The trenches beside the island arcs that start within reach of a stretch of the world. */
    public List<MacroMap.Trench> trenches(final double x0, final double z0, final double x1, final double z1) {
        final List<MacroMap.Trench> found = new ArrayList<>();
        final double reach = ARC_REACH + 1200.0;
        for (int cz = (int) Math.floor((z0 - reach) / ARC_CELL); cz <= (int) Math.floor((z1 + reach) / ARC_CELL); cz++) {
            for (int cx = (int) Math.floor((x0 - reach) / ARC_CELL); cx <= (int) Math.floor((x1 + reach) / ARC_CELL); cx++) {
                found.addAll(trench(cx, cz));
            }
        }

        return found;
    }

    /** The trench of the arc of one cell, if it has one, laid on a grid of its own round the arc. */
    private List<MacroMap.Trench> trench(final int cx, final int cz) {
        final long key = ((long) cx << 32) | (cz & 0xffffffffL);
        List<MacroMap.Trench> made = trenchCells.get(key);
        if (made != null) return made;

        made = List.of();
        final List<MacroMap.Volcano> cones = arc(cx, cz);
        if (cones.size() >= 2) {
            final List<double[]> line = new ArrayList<>();
            double x0 = Double.MAX_VALUE;
            double z0 = Double.MAX_VALUE;
            double x1 = -Double.MAX_VALUE;
            double z1 = -Double.MAX_VALUE;
            for (final MacroMap.Volcano cone : cones) {
                line.add(new double[] {cone.x(), cone.z(), cone.radius()});
                x0 = Math.min(x0, cone.x());
                z0 = Math.min(z0, cone.z());
                x1 = Math.max(x1, cone.x());
                z1 = Math.max(z1, cone.z());
            }

            // A square of level 1 cells round the arc, with room for the trench and the open sea it needs beyond.
            final double dx = cell(1);
            final double room = 3600.0;
            final int n = (int) Math.ceil((Math.max(x1 - x0, z1 - z0) + 2.0 * room) / dx);
            final int i0 = (int) Math.floor(((x0 + x1) * 0.5) / dx) - n / 2;
            final int j0 = (int) Math.floor(((z0 + z1) * 0.5) / dx) - n / 2;
            final Grid grid = new Grid(1, i0, j0, n, n, dx);
            IntStream.range(0, n).parallel().forEach(j -> {
                for (int i = 0; i < n; i++) {
                    final double landness = tectonics.landness(grid.x(i), grid.z(j));
                    grid.ocean[j * n + i] = landness < seaThreshold && !raised(grid.x(i), grid.z(j), landness)
                            && !inland.filled(grid.x(i), grid.z(j));
                }
            });
            coastDistance(grid);

            final MacroMap.Trench trench = MacroBuilder.planTrench(seed, settings, tectonics, n, dx, (i0 + n * 0.5) * dx,
                    (j0 + n * 0.5) * dx, grid.ocean, grid.coast, line);
            if (trench != null) {
                made = List.of(trench);
            }
        }

        if (trenchCells.size() > 4096) {
            trenchCells.clear();
        }
        trenchCells.put(key, made);

        return made;
    }

    /** True where sea, by the land field, is raised above the water as an island volcano's cone or shelf. */
    public boolean raised(final double x, final double z, final double landness) {
        return island(x, z, landness) > 0.0;
    }

    /**
     * The height in blocks above the sea of an island volcano's ground at a place the land field leaves as sea, or
     * zero where no island stands: the cone, or the terraces of its shelf, whichever is higher.
     */
    public double island(final double x, final double z, final double landness) {
        final double held = hold(x, z);
        if (held > 0.0) return held;

        double height = 0.0;
        for (int cz = (int) Math.floor((z - ARC_REACH) / ARC_CELL); cz <= (int) Math.floor((z + ARC_REACH) / ARC_CELL); cz++) {
            for (int cx = (int) Math.floor((x - ARC_REACH) / ARC_CELL); cx <= (int) Math.floor((x + ARC_REACH) / ARC_CELL); cx++) {
                for (final MacroMap.Volcano site : arc(cx, cz)) {
                    final double distance = Math.hypot(x - site.x(), z - site.z());
                    if (distance >= site.radius() * 3.0) continue;

                    final double out = distance / foot(site, x, z);
                    if (out < 1.0 && distance < site.radius() * 0.96) {
                        final double cone = Math.pow((1.0 - Math.max(out, SUMMIT_SHARE)) / (1.0 - SUMMIT_SHARE), CONE_POWER);
                        height = Math.max(height, Math.max(SHELF_LEVELS[0], site.rise() * cone));
                    }

                    final double within = shelf(site, x, z, distance);
                    if (within > 0.0 && landness < seaThreshold - STRAIT) {
                        height = Math.max(height, Math.max(1.0, terrace(site, x, z, within, distance)));
                    }
                }
            }
        }

        return height;
    }

    /** Where a place lies on an island's lava shelf: one at the cone's foot, zero at the shelf's ragged edge. */
    private double shelf(final MacroMap.Volcano site, final double x, final double z, final double distance) {
        if (distance < 1.0) return 1.0;

        final double dx = x - site.x();
        final double dz = z - site.z();
        final double lobe = Noise.simplex(site.seed() + 21, dx / distance * 1.25, dz / distance * 1.25);
        final double swell = Noise.fbm(seed + 94, x / 330.0, z / 330.0, 2, 0.5);
        final double ragged = 1.0 + 0.1 * Noise.simplex(seed + 92, x / 95.0, z / 95.0);
        final double edge = site.radius() * Math.max(1.0, (1.1 + 0.6 * Noise.smoothstep(-0.3, 0.45, lobe) + 0.45 * swell) * ragged);
        final double foot = site.radius() * 0.8;

        return Math.min(1.0, (edge - distance) / (edge - foot));
    }

    /** How far from its cone's middle a shelf reaches toward a place. */
    private double shelfEdge(final MacroMap.Volcano site, final double x, final double z) {
        final double dx = x - site.x();
        final double dz = z - site.z();
        final double distance = Math.max(1.0, Math.hypot(dx, dz));
        final double lobe = Noise.simplex(site.seed() + 21, dx / distance * 1.25, dz / distance * 1.25);
        final double swell = Noise.fbm(seed + 94, x / 330.0, z / 330.0, 2, 0.5);
        final double ragged = 1.0 + 0.1 * Noise.simplex(seed + 92, x / 95.0, z / 95.0);

        return site.radius() * Math.max(1.0, (1.1 + 0.6 * Noise.smoothstep(-0.3, 0.45, lobe) + 0.45 * swell) * ragged);
    }

    /** Each shelf has up to this many holds, wherever it is at least SHELF_ROOM wide; as in a finite world. */
    private static final int SHELF_HOLDS = 3;
    private static final double SHELF_ROOM = 130.0;

    private final Map<Long, List<double[]>> holdCells = new ConcurrentHashMap<>();

    /**
     * The holds of the shelves of the arc that starts in one cell of the lattice of arcs, each as {x, z, radius,
     * height above the sea}: rounds of unbroken level ground a block above the terrace around them, to build on.
     * Like the islands they are found from the land field alone, so everyone finds the same ones.
     */
    public List<double[]> holds(final int cx, final int cz) {
        final long key = ((long) cx << 32) | (cz & 0xffffffffL);
        List<double[]> found = holdCells.get(key);
        if (found != null) return found;

        found = new ArrayList<>();
        final List<MacroMap.Volcano> sites = arc(cx, cz);
        for (final MacroMap.Volcano site : sites) {
            final int before = found.size();
            final int places = 6 * SHELF_HOLDS;
            for (int place = 0; place < places && found.size() < before + SHELF_HOLDS; place++) {
                final double angle = (place * 7 % places + Noise.hash01(site.seed() + 31, place, 0)) * Math.PI * 2.0 / places;
                final double out = site.radius() * 1.3;
                final double edge = shelfEdge(site, site.x() + Math.cos(angle) * out, site.z() + Math.sin(angle) * out);
                if (edge - site.radius() * 0.8 < SHELF_ROOM) continue;

                boolean placed = false;
                for (double radius = 115.0; radius >= 48.0 && !placed; radius -= 22.0) {
                    for (double centre = site.radius() + 8.0 + radius; centre + radius + 12.0 <= edge && !placed; centre += 24.0) {
                        final double x = site.x() + Math.cos(angle) * centre;
                        final double z = site.z() + Math.sin(angle) * centre;
                        if (!whole(site, found, x, z, radius)) continue;

                        // The terrace it stands on is the one nearest in height to the ground at its middle.
                        final double ground = terrace(site, x, z, 0.5, centre);
                        double level = SHELF_LEVELS[0];
                        for (final double terrace : SHELF_LEVELS) {
                            if (Math.abs(terrace - ground) < Math.abs(level - ground)) {
                                level = terrace;
                            }
                        }

                        found.add(new double[] {x, z, radius, level + 1.0});
                        placed = true;
                    }
                }
            }
        }

        if (holdCells.size() > 4096) {
            holdCells.clear();
        }
        holdCells.put(key, found);

        return found;
    }

    /** True when a round of ground lies wholly on a shelf: clear of the sea, the strait, every cone and hold. */
    private boolean whole(final MacroMap.Volcano site, final List<double[]> found, final double x, final double z,
                          final double radius) {
        for (final double[] other : found) {
            if (Math.hypot(x - other[0], z - other[1]) <= other[2] + radius + 40.0) return false;
        }

        for (int spoke = 0; spoke < 16; spoke++) {
            final double reach = radius * (spoke < 8 ? 1.0 : 0.55);
            final double px = x + Math.cos(spoke * Math.PI / 4.0) * reach;
            final double pz = z + Math.sin(spoke * Math.PI / 4.0) * reach;
            if (shelf(site, px, pz, Math.hypot(px - site.x(), pz - site.z())) <= 0.05
                    || tectonics.landness(px, pz) >= seaThreshold - STRAIT) return false;

            for (final MacroMap.Volcano other : islands(px, pz, px, pz)) {
                if (Math.hypot(px - other.x(), pz - other.z()) <= other.radius() * 0.97) return false;
            }
        }

        return true;
    }

    /** The height above the sea of the hold a place lies on, or zero where it lies on none. */
    public double hold(final double x, final double z) {
        for (int cz = (int) Math.floor((z - ARC_REACH) / ARC_CELL); cz <= (int) Math.floor((z + ARC_REACH) / ARC_CELL); cz++) {
            for (int cx = (int) Math.floor((x - ARC_REACH) / ARC_CELL); cx <= (int) Math.floor((x + ARC_REACH) / ARC_CELL); cx++) {
                for (final double[] round : holds(cx, cz)) {
                    if (Math.hypot(x - round[0], z - round[1]) < round[2]) return round[3];
                }
            }
        }

        return 0.0;
    }

    /** Height above the sea of a shelf's ground: level terraces, the higher ones nearer the cone, with coves. */
    private double terrace(final MacroMap.Volcano site, final double x, final double z, final double within,
                           final double distance) {
        final double rough = Noise.fbm(seed + 93, x / 560.0, z / 560.0, 2, 0.4);
        final double step = Noise.clamp(0.22 * within + 0.42 + 0.55 * rough, 0.0, 0.999) * (SHELF_LEVELS.length - 1);
        final int lower = (int) step;
        final double height = Noise.lerp(SHELF_LEVELS[lower], SHELF_LEVELS[lower + 1], Noise.smoothstep(0.44, 0.56, step - lower));
        final double span = Math.max(1.0, distance);
        final double cove = Noise.simplex(site.seed() + 22, (x - site.x()) / span * 2.3, (z - site.z()) / span * 2.3);

        return cove > 0.45 ? height * Noise.smoothstep(0.0, 0.35, within) : height;
    }

    /** How far out a place lies on a cone, one at its foot; one or more off it. */
    public double onCone(final MacroMap.Volcano site, final double x, final double z) {
        final double dx = x - site.x();
        final double dz = z - site.z();
        if (Math.abs(dx) >= site.radius() || Math.abs(dz) >= site.radius()) return 1.0;

        return Math.sqrt(dx * dx + dz * dz) / foot(site, x, z);
    }

    /** The simulated height that comes out as a given height in blocks at a node; the inverse of {@link #blocks}. */
    public double unblocks(final double blocks, final double from, final double coast, final double tableWeight,
                           final double highest, final double summit) {
        double low = Math.min(from, 0.0);
        double high = Math.max(from, summit) * 1.5 + 1.0;
        if (from > 0.0 && blocks(from, coast, tableWeight, highest, summit) < blocks) {
            low = from;
        }
        for (int step = 0; step < 40; step++) {
            final double middle = (low + high) * 0.5;
            if (blocks(middle, coast, tableWeight, highest, summit) < blocks) {
                low = middle;
            } else {
                high = middle;
            }
        }

        return high;
    }

    /** The fields that drive the simulation, at each land node's place in the world. */
    public void fields(final Grid grid) {
        fields(grid, grid.level < Lattice.LEVEL ? new Lattice(grid) : null);
    }

    private void fields(final Grid grid, final Lattice lattice) {
        final int nx = grid.nx;
        final double ramp = settings.worldSize * 0.035;
        final double stripe = settings.cellSize() * 7.0;
        final boolean stripes = grid.dx <= settings.cellSize() * 2.0;
        final List<MacroMap.Volcano> cones = sites(grid.x(0), grid.z(0), grid.x(nx - 1), grid.z(grid.nz - 1));

        IntStream.range(0, grid.nz).parallel().forEach(j -> {
            for (int i = 0; i < nx; i++) {
                final int index = j * nx + i;
                if (grid.ocean[index]) continue;

                final double x = grid.x(i);
                final double z = grid.z(j);
                final boolean exact = lattice == null;
                final double inland = 1.0 - Math.exp(-grid.coast[index] / ramp);
                final double table = exact ? tectonics.tableland(x, z) : lattice.sample(Lattice.TABLE, x, z);
                final double ridged = stripes ? tectonics.ridged(x, z) * (1.0 - table) : 0.0;
                final double rock = exact ? geology.hardness(x, z) : lattice.sample(Lattice.HARDNESS, x, z);
                final double hardness = rock + (ridged > 0.0 ? RIDGE_CONTRAST * ridged * tectonics.ridge(x, z, stripe) : 0.0);
                final double uplift = exact ? tectonics.uplift(x, z) : lattice.sample(Lattice.UPLIFT, x, z);

                grid.uplift[index] = (float) (uplift * (0.1 + 0.9 * inland) * (1.0 - table));
                grid.hardness[index] = (float) Noise.clamp(hardness, 0.05, 1.0);
                grid.table[index] = (float) table;
                // A tableland's level goes in steps, which a reading between cells would smear into ramps.
                grid.tableHeight[index] = table > 0.0 ? (float) tectonics.tableHeight(x, z) : 0f;
                grid.hills[index] = (float) (exact ? tectonics.hillCountry(x, z) : lattice.sample(Lattice.HILLS, x, z));
                grid.downs[index] = (float) (exact ? tectonics.downland(x, z) : lattice.sample(Lattice.DOWNS, x, z));

                // Where a cone may stand the ground is its own lava: no tableland or rolling country under it, hard
                // rock, and nothing lifting it but the cone itself.
                if (grid.isle != null && grid.isle[index]) {
                    grid.uplift[index] = 0f;
                    grid.table[index] = 0f;
                    grid.tableHeight[index] = 0f;
                    grid.hills[index] = 0f;
                    grid.downs[index] = 0f;
                    grid.hardness[index] = 1f;
                }

                for (final MacroMap.Volcano cone : cones) {
                    if (onCone(cone, x, z) < 1.0) {
                        grid.table[index] = 0f;
                        grid.tableHeight[index] = 0f;
                        grid.hills[index] = 0f;
                        grid.downs[index] = 0f;
                        grid.hardness[index] = 1f;
                        break;
                    }
                }
            }
        });
    }

    /**
     * Gives the pinned ring the water that the parent sends into the window from outside. Each parent cell of the
     * ring takes the catchments of its parent-level donors that lie beyond the window, and hands them to the
     * lowest of its own four nodes.
     */
    private static void inflow(final Grid grid, final Grid parent) {
        final int nx = grid.nx;
        final int nz = grid.nz;

        for (int cj = 0; cj < nz; cj += 2) {
            for (int ci = 0; ci < nx; ci += 2) {
                if (ci >= RING && cj >= RING && ci < nx - RING && cj < nz - RING) continue;

                final int a = ((grid.i0 + ci) >> 1) - parent.i0;
                final int b = ((grid.j0 + cj) >> 1) - parent.j0;
                if (!parent.holds(a, b)) continue;

                final int cell = b * parent.nx + a;
                double entering = 0.0;
                for (int k = 0; k < 8; k++) {
                    final int qa = a + DX[k];
                    final int qb = b + DZ[k];
                    if (!parent.holds(qa, qb)) continue;

                    final int qi = ((qa + parent.i0) << 1) - grid.i0;
                    final int qj = ((qb + parent.j0) << 1) - grid.j0;
                    final boolean outside = qi < 0 || qj < 0 || qi >= nx || qj >= nz;
                    final int donor = qb * parent.nx + qa;
                    if (outside && !parent.ocean[donor] && parent.rcv[donor] == cell) {
                        entering += parent.area[donor];
                    }
                }

                if (entering <= 0.0) continue;

                int lowest = -1;
                for (int d = 0; d < 4; d++) {
                    final int index = (cj + (d >> 1)) * nx + ci + (d & 1);
                    if (!grid.ocean[index] && (lowest < 0 || grid.h[index] < grid.h[lowest])) {
                        lowest = index;
                    }
                }

                if (lowest >= 0) {
                    grid.inflow[lowest] += (float) entering;
                }
            }
        }
    }

    /**
     * The simulated height a patch's ring node takes from the parent. Read between the parent's cells, the floor
     * of a valley one cell wide comes out uneven: each node takes in some of the valley side nearer to it, and a
     * river can no longer run along it. So a node on the side of its cell that the parent's water leaves by, or
     * comes in by, is held to the fall of that water from one cell's middle to the next.
     */
    float ringHeight(final Grid parent, final int gi, final int gj) {
        final double between = Math.max(0.3, parent.sample(parent.h, (gi + 0.5) * 0.5 - 0.5, (gj + 0.5) * 0.5 - 0.5));
        final int a = (gi >> 1) - parent.i0;
        final int b = (gj >> 1) - parent.j0;
        if (!parent.holds(a, b)) return (float) between;

        final int cell = b * parent.nx + a;
        if (parent.ocean[cell]) return (float) between;

        final int sx = (gi & 1) == 0 ? -1 : 1;
        final int sz = (gj & 1) == 0 ? -1 : 1;
        final double own = parent.h[cell];
        double below = Double.NaN;
        double above = Double.NaN;

        for (int k = 0; k < 8; k++) {
            if ((DX[k] != 0 && DX[k] != sx) || (DZ[k] != 0 && DZ[k] != sz)) continue;

            final int na = a + DX[k];
            final int nb = b + DZ[k];
            if (!parent.holds(na, nb)) continue;

            final int neighbour = nb * parent.nx + na;
            final double line = 0.75 * own + 0.25 * (parent.ocean[neighbour] ? 0.0 : parent.h[neighbour]);
            if (parent.rcv[cell] == neighbour) {
                below = line;
            } else if (!parent.ocean[neighbour] && parent.rcv[neighbour] == cell) {
                above = Double.isNaN(above) ? line : Math.min(above, line);
            }
        }

        // On the water's line the node takes the line's height itself, not just no more than it: then each node
        // along the line is certain to stand above the next, whatever lies to either side.
        final double held = !Double.isNaN(below) ? below : !Double.isNaN(above) ? above : between;

        return (float) Math.max(0.3, held);
    }

    /**
     * The finished height in blocks of a node on the ring of a patch, or -1 where it is sea, read from the
     * parent's {@link #floor}. It depends only on the node's place and on the parent, never on the patch, so a patch can ask it of its neighbours' ring nodes
     * as well as its own and both get the same answer.
     */
    public float frozen(final Grid floor, final Object shared, final int gi, final int gj) {
        final Lattice lattice = (Lattice) shared;
        final double dx = cell(0);
        final double x = (gi + 0.5) * dx;
        final double z = (gj + 0.5) * dx;
        double landness = lattice.sample(Lattice.LAND, x, z);
        if (Math.abs(landness - seaThreshold) < COAST_BAND) {
            landness = tectonics.landness(x, z);
        }

        return landness < seaThreshold && !raised(x, z, landness) && !filled(x, z, 0) ? -1f
                : ringHeight(floor, gi, gj);
    }

    /**
     * A window's ground in blocks above the sea, with every node given a way down. Turning simulated heights
     * into blocks does not keep downhill downhill: where the weight of tableland changes along a river, the
     * river's bed can come out rising. This is the ground after that has been put right, which a patch's ring
     * takes its finished heights from.
     */
    public Grid floor(final Grid raw, final double highest, final double summit) {
        final Grid floor = new Grid(raw.level, raw.i0, raw.j0, raw.nx, raw.nz, raw.dx);
        for (int index = 0; index < floor.h.length; index++) {
            floor.ocean[index] = raw.ocean[index];
            floor.pin[index] = raw.pin[index];
            floor.h[index] = raw.ocean[index] ? 0f
                    : (float) blocks(raw.h[index], raw.coast[index], raw.table[index], highest, summit);
        }

        settle(floor);

        return floor;
    }

    /** Enclosed water too small to read as an inland sea becomes land. Water that reaches the window's edge stays. */
    private void drainPonds(final Grid grid) {
        final int nx = grid.nx;
        final int nz = grid.nz;
        final int minimum = Math.max(4, (int) (POND_AREA / (grid.dx * grid.dx)));
        final int[] component = new int[nx * nz];
        final int[] queue = new int[nx * nz];
        int label = 0;

        for (int start = 0; start < component.length; start++) {
            if (!grid.ocean[start] || component[start] != 0) continue;

            label++;
            int head = 0;
            int tail = 0;
            boolean open = false;
            queue[tail++] = start;
            component[start] = label;

            while (head < tail) {
                final int index = queue[head++];
                final int i = index % nx;
                final int j = index / nx;
                open |= i == 0 || j == 0 || i == nx - 1 || j == nz - 1;

                for (int k = 0; k < 8; k += 2) {
                    final int ni = i + DX[k];
                    final int nj = j + DZ[k];
                    if (!grid.holds(ni, nj)) continue;

                    final int neighbour = nj * nx + ni;
                    if (!grid.ocean[neighbour] || component[neighbour] != 0) continue;

                    component[neighbour] = label;
                    queue[tail++] = neighbour;
                }
            }

            if (open || tail >= minimum) continue;

            for (int q = 0; q < tail; q++) {
                grid.ocean[queue[q]] = false;
            }
        }
    }

    static void coastDistance(final Grid grid) {
        final int count = grid.nx * grid.nz;
        final float[] toOcean = new float[count];
        final float[] toLand = new float[count];

        for (int i = 0; i < count; i++) {
            toOcean[i] = grid.ocean[i] ? 0f : Float.MAX_VALUE;
            toLand[i] = grid.ocean[i] ? Float.MAX_VALUE : 0f;
        }

        chamfer(toOcean, grid.nx, grid.nz);
        chamfer(toLand, grid.nx, grid.nz);

        final float far = (float) (Math.max(grid.nx, grid.nz) * grid.dx);
        for (int i = 0; i < count; i++) {
            final float cells = grid.ocean[i] ? toLand[i] : toOcean[i];
            grid.coast[i] = cells >= Float.MAX_VALUE * 0.5f ? far : (float) (cells * grid.dx);
        }
    }

    private static void chamfer(final float[] distance, final int nx, final int nz) {
        final float diagonal = (float) DIAGONAL;

        for (int j = 0; j < nz; j++) {
            for (int i = 0; i < nx; i++) {
                final int index = j * nx + i;
                float best = distance[index];
                if (i > 0) best = Math.min(best, distance[index - 1] + 1f);
                if (j > 0) best = Math.min(best, distance[index - nx] + 1f);
                if (i > 0 && j > 0) best = Math.min(best, distance[index - nx - 1] + diagonal);
                if (i < nx - 1 && j > 0) best = Math.min(best, distance[index - nx + 1] + diagonal);
                distance[index] = best;
            }
        }

        for (int j = nz - 1; j >= 0; j--) {
            for (int i = nx - 1; i >= 0; i--) {
                final int index = j * nx + i;
                float best = distance[index];
                if (i < nx - 1) best = Math.min(best, distance[index + 1] + 1f);
                if (j < nz - 1) best = Math.min(best, distance[index + nx] + 1f);
                if (i < nx - 1 && j < nz - 1) best = Math.min(best, distance[index + nx + 1] + diagonal);
                if (i > 0 && j < nz - 1) best = Math.min(best, distance[index + nx - 1] + diagonal);
                distance[index] = best;
            }
        }
    }

    /**
     * Runs the simulation. {@code tableTop} is the height tablelands are lifted toward, in simulation units; NaN
     * takes it from the highest mountain in the window, as a finite world does.
     */
    public void simulate(final Grid grid, final int iterations, final double dt, final double tableTop) {
        for (int iteration = 0; iteration < iterations; iteration++) {
            long t = System.nanoTime();
            if (iteration % REFILL_INTERVAL == 0) {
                fill(grid);
            }
            PHASE[0] += System.nanoTime() - t; t = System.nanoTime();

            if (iteration % ROUTE_EVERY == 0 || iteration % REFILL_INTERVAL == 0) {
                route(grid);
                PHASE[1] += System.nanoTime() - t; t = System.nanoTime();
                order(grid);
                PHASE[2] += System.nanoTime() - t; t = System.nanoTime();
            }

            double top = tableTop;
            if (Double.isNaN(top)) {
                top = highest(grid) * tableShare();
            }

            erode(grid, dt, top);
            PHASE[3] += System.nanoTime() - t;
        }

        final long t = System.nanoTime();
        settle(grid);
        PHASE[4] += System.nanoTime() - t;
    }

    /** Leaves every land node with a way down and its catchment counted. */
    public int settle(final Grid grid) {
        final int stranded = fill(grid);
        route(grid);
        order(grid);

        return stranded;
    }

    /** The highest ground in a window that is not tableland. */
    public static double highest(final Grid grid) {
        double mountains = 0.0;
        for (int index = 0; index < grid.h.length; index++) {
            if (!grid.ocean[index] && grid.table[index] < 0.5f) {
                mountains = Math.max(mountains, grid.h[index]);
            }
        }

        return mountains;
    }

    public double tableShare() {
        final double target = settings.summit() - settings.baseHeight - 1.0;
        final double share = Noise.clamp((settings.plateauRise() - settings.baseHeight) / target, 0.0, 0.6);

        return Math.pow(share, 1.0 / HEIGHT_GAMMA);
    }

    /**
     * Priority-flood from the sea and from the pinned nodes, each at its own height. Pinned nodes are never
     * raised; a hollow with no way out but over them fills to the lowest of them.
     *
     * <p>Where a window says which pinned nodes water leaves by, only those are flooded from. The nodes water
     * comes in by then have to find lower ground inside: where they have none, a channel is cut from them along
     * the way the flood came, down to ground that is lower. Returns how many could not be given a way down,
     * because the only ways out are higher than they are.
     */
    static int fill(final Grid grid) {
        final int nx = grid.nx;
        final int count = nx * grid.nz;
        final boolean[] done = new boolean[count];
        final float[] keys = new float[count];
        final int[] values = new int[count];
        final int[] from = grid.entry == null ? null : new int[count];
        int size = 0;

        for (int index = 0; index < count; index++) {
            if (grid.ocean[index]) {
                done[index] = true;
                if (touchesLand(grid, index)) {
                    size = push(keys, values, size, 0f, index);
                }
            } else if (grid.pin[index]) {
                done[index] = true;
                if (grid.exit == null || grid.exit[index]) {
                    size = push(keys, values, size, grid.h[index], index);
                }
            }

            if (from != null) {
                from[index] = -1;
            }
        }

        while (size > 0) {
            final int index = values[0];
            final float level = keys[0];
            size = pop(keys, values, size);

            final int i = index % nx;
            final int j = index / nx;

            for (int k = 0; k < 8; k++) {
                final int ni = i + DX[k];
                final int nj = j + DZ[k];
                if (!grid.holds(ni, nj)) continue;

                final int neighbour = nj * nx + ni;
                if (done[neighbour]) continue;

                // The rise across filled ground varies from node to node, by each node's place in the world, so
                // that water crosses a filled hollow by a wandering, gathering path and not as straight spokes.
                final int jitter = Noise.hash(7919 + 977 * grid.level, grid.i0 + ni, grid.j0 + nj) & 255;
                final double step = grid.dx * ((k & 1) == 0 ? 1.0 : DIAGONAL) * (1.0 + 1.5 * jitter / 255.0);
                final float spill = (float) (level + MIN_GRADIENT * step);
                if (grid.h[neighbour] < spill) {
                    grid.h[neighbour] = spill;
                }

                done[neighbour] = true;
                if (from != null) {
                    from[neighbour] = index;
                }
                size = push(keys, values, size, grid.h[neighbour], neighbour);
            }
        }

        if (from == null) return 0;

        int stranded = 0;
        for (int index = 0; index < count; index++) {
            if (!grid.entry[index]) continue;

            final int i = index % nx;
            final int j = index / nx;
            boolean drains = false;
            for (int k = 0; k < 8 && !drains; k++) {
                final int ni = i + DX[k];
                final int nj = j + DZ[k];
                if (!grid.holds(ni, nj)) continue;

                final int neighbour = nj * nx + ni;
                drains = (grid.ocean[neighbour] ? 0f : grid.h[neighbour]) < grid.h[index];
            }

            if (!drains && !channel(grid, index)) {
                stranded++;
            }
        }

        return stranded;
    }

    /**
     * Cuts a channel from a pinned node that water comes in by to the nearest ground it can fall to: ground
     * inside already low enough, the sea, or a pinned node water leaves by. "Nearest" counts the rock that has to
     * be cut away, so the channel goes round high ground where it can. False if there is no such ground.
     */
    private static boolean channel(final Grid grid, final int source) {
        return channel(grid, source, false) || channel(grid, source, true);
    }

    /**
     * {@code slack}: the way out may lie lower than the source by less than the cut gradient asks over the way to
     * it, as across the level floor of a filled basin. The channel is then graded evenly from the source down to it.
     */
    private static boolean channel(final Grid grid, final int source, final boolean slack) {
        final int nx = grid.nx;
        final int count = nx * grid.nz;
        final double[] cost = new double[count];
        final double[] run = new double[count];
        final int[] back = new int[count];
        Arrays.fill(cost, Double.MAX_VALUE);
        Arrays.fill(back, -1);

        final PriorityQueue<double[]> open = new PriorityQueue<>((p, q) -> Double.compare(p[0], q[0]));
        cost[source] = 0.0;
        open.add(new double[] {0.0, source});
        int end = -1;
        // Under slack: the height the channel comes down to at its end, and its length to there.
        double bottom = Double.NaN;
        double length = 0.0;

        while (!open.isEmpty() && end < 0) {
            final double[] entry = open.poll();
            final int index = (int) entry[1];
            if (entry[0] > cost[index]) continue;

            final int i = index % nx;
            final int j = index / nx;
            for (int k = 0; k < 8; k++) {
                final int ni = i + DX[k];
                final int nj = j + DZ[k];
                if (!grid.holds(ni, nj)) continue;

                final int neighbour = nj * nx + ni;
                final double along = run[index] + grid.dx * ((k & 1) == 0 ? 1.0 : DIAGONAL);
                final double target = grid.h[source] - CUT_GRADIENT * along;
                final double height = grid.ocean[neighbour] ? 0.0 : grid.h[neighbour];
                final double low = slack ? grid.h[source] - 1e-3 : target;
                final boolean fixed = grid.ocean[neighbour] || grid.pin[neighbour];
                if (fixed) {
                    // Only the sea and nodes water leaves by will do, and only if they are low enough.
                    final boolean way = grid.ocean[neighbour] || (grid.exit != null && grid.exit[neighbour]);
                    if (way && height <= low && index != source) {
                        end = index;
                        bottom = height;
                        length = along;
                        break;
                    }
                    continue;
                }

                if (!slack && target <= 0.0) continue;

                if (height <= low) {
                    back[neighbour] = index;
                    run[neighbour] = along;
                    end = neighbour;
                    bottom = height;
                    length = along;
                    break;
                }

                final double total = cost[index] + (height - target) + 1e-3;
                if (total < cost[neighbour]) {
                    cost[neighbour] = total;
                    run[neighbour] = along;
                    back[neighbour] = index;
                    open.add(new double[] {total, neighbour});
                }
            }
        }

        if (end < 0) return false;

        for (int node = end; node != source && node >= 0; node = back[node]) {
            final double target = slack ? grid.h[source] - (grid.h[source] - bottom) * run[node] / length
                    : grid.h[source] - CUT_GRADIENT * run[node];
            if (run[node] > 0.0 && grid.h[node] > target) {
                grid.h[node] = (float) target;
            }
        }

        return true;
    }

    private static boolean touchesLand(final Grid grid, final int index) {
        final int i = index % grid.nx;
        final int j = index / grid.nx;

        for (int k = 0; k < 8; k++) {
            final int ni = i + DX[k];
            final int nj = j + DZ[k];
            if (grid.holds(ni, nj) && !grid.ocean[nj * grid.nx + ni]) return true;
        }

        return false;
    }

    private static int push(final float[] keys, final int[] values, final int size, final float key, final int value) {
        int child = size;

        while (child > 0) {
            final int parent = (child - 1) >> 1;
            if (keys[parent] <= key) break;

            keys[child] = keys[parent];
            values[child] = values[parent];
            child = parent;
        }

        keys[child] = key;
        values[child] = value;

        return size + 1;
    }

    private static int pop(final float[] keys, final int[] values, final int size) {
        final int last = size - 1;
        final float key = keys[last];
        final int value = values[last];
        int parent = 0;

        while (true) {
            int child = parent * 2 + 1;
            if (child >= last) break;
            if (child + 1 < last && keys[child + 1] < keys[child]) {
                child++;
            }
            if (keys[child] >= key) break;

            keys[parent] = keys[child];
            values[parent] = values[child];
            parent = child;
        }

        keys[parent] = key;
        values[parent] = value;

        return last;
    }

    /**
     * Steepest descent, with the fixed pseudo-random weights of the finite simulation taken from each node's place
     * in the world. A pinned node with nothing lower beside it is a way out of the window.
     */
    public void route(final Grid grid) {
        final int nx = grid.nx;

        IntStream.range(0, grid.nz).parallel().forEach(j -> {
            for (int i = 0; i < nx; i++) {
                final int index = j * nx + i;
                if (grid.ocean[index]) {
                    grid.rcv[index] = OUTLET;
                    continue;
                }

                final float h = grid.h[index];
                final int bias = Noise.hash(seed + 977 * grid.level, grid.i0 + i, grid.j0 + j);
                int best = OUTLET;
                double bestSlope = 0.0;

                for (int k = 0; k < 8; k++) {
                    final int ni = i + DX[k];
                    final int nj = j + DZ[k];
                    if (!grid.holds(ni, nj)) continue;

                    final int neighbour = nj * nx + ni;
                    final double drop = h - (grid.ocean[neighbour] ? 0f : grid.h[neighbour]);
                    if (drop <= 0.0) continue;

                    final double weight = 0.8 + 0.4 * ((bias >>> (k * 4)) & 15) / 15.0;
                    final double slope = drop * weight / ((k & 1) == 0 ? 1.0 : DIAGONAL);
                    if (slope > bestSlope) {
                        bestSlope = slope;
                        best = neighbour;
                    }
                }

                grid.rcv[index] = best;
            }
        });
    }

    /** Orders nodes outlet-first and accumulates upstream area, counting what enters at pinned nodes. */
    static void order(final Grid grid) {
        final int count = grid.h.length;
        final int[] start = new int[count + 1];
        final int[] donors = new int[count];

        for (int index = 0; index < count; index++) {
            final int receiver = grid.rcv[index];
            if (receiver >= 0) {
                start[receiver + 1]++;
            }
        }

        for (int index = 0; index < count; index++) {
            start[index + 1] += start[index];
        }

        final int[] cursor = Arrays.copyOf(start, count);
        for (int index = 0; index < count; index++) {
            final int receiver = grid.rcv[index];
            if (receiver >= 0) {
                donors[cursor[receiver]++] = index;
            }
        }

        int tail = 0;
        for (int index = 0; index < count; index++) {
            if (grid.rcv[index] < 0) {
                grid.stack[tail++] = index;
            }
        }

        for (int head = 0; head < tail; head++) {
            final int index = grid.stack[head];
            for (int d = start[index]; d < start[index + 1]; d++) {
                grid.stack[tail++] = donors[d];
            }
        }

        final float cellArea = (float) (grid.dx * grid.dx);
        for (int index = 0; index < count; index++) {
            grid.area[index] = grid.ocean[index] ? 0f
                    : grid.given != null && grid.pin[index] ? grid.given[index]
                    : cellArea + grid.inflow[index];
        }

        for (int s = count - 1; s >= 0; s--) {
            final int index = grid.stack[s];
            final int receiver = grid.rcv[index];
            if (receiver >= 0 && !(grid.given != null && grid.pin[receiver])) {
                grid.area[receiver] += grid.area[index];
            }
        }
    }

    private static void erode(final Grid grid, final double dt, final double tableTop) {
        final int nx = grid.nx;

        for (final int index : grid.stack) {
            if (grid.ocean[index] || grid.pin[index]) continue;

            final int receiver = grid.rcv[index];
            final double table = grid.table[index];
            double raised = grid.h[index] + grid.uplift[index] * dt;
            double erodibility = ERODIBILITY * (1.6 - 1.15 * grid.hardness[index]);
            if (table > 0.0) {
                final double remaining = tableTop * grid.tableHeight[index] - grid.h[index];
                final double caprock = 1.0 - Noise.smoothstep(CAPROCK_FROM, CAPROCK_TO, grid.area[index]);

                raised += table * Math.max(0.0, remaining) * Math.min(1.0, TABLE_RISE * dt);
                erodibility *= 1.0 - table * caprock * (1.0 - CAPROCK_RESISTANCE);
            }

            if (receiver < 0) {
                grid.h[index] = (float) raised;
                continue;
            }

            final boolean diagonal = index % nx != receiver % nx && index / nx != receiver / nx;
            final double length = grid.dx * (diagonal ? DIAGONAL : 1.0);
            final double base = grid.ocean[receiver] ? 0.0 : grid.h[receiver];
            final double factor = erodibility * dt * power(grid.area[index]) / length;
            final double eroded = (raised + factor * base) / (1.0 + factor);

            grid.h[index] = (float) Math.max(eroded, base + MIN_GRADIENT * length);
        }
    }

    /**
     * Height above the sea in blocks of ground at a simulated height. A finite world measures its own summits
     * for this; an endless one has to use the same measure everywhere, so it is given: {@code highest} is the
     * height only the top few cells in a thousand exceed and {@code summit} the height of the tallest.
     */
    public double blocks(final double h, final double coast, final double tableWeight, final double highest,
                         final double summit) {
        final double target = settings.summit() - settings.baseHeight - 1.0;
        final double ramp = settings.worldSize * 0.03;
        final double lowland = 1.0 + settings.baseHeight * (1.0 - Math.exp(-coast / ramp));
        final double top = Math.max(1.0001, summit / highest);
        final double raw = h / highest;
        final double share = raw <= SUMMIT_KNEE
                ? raw
                : SUMMIT_KNEE + (1.0 - SUMMIT_KNEE) * Math.pow(Math.min(1.0, (raw - SUMMIT_KNEE) / (top - SUMMIT_KNEE)), 0.8);
        final double table = Noise.smoothstep(0.5, 1.0, tableWeight);
        final double low = Math.min(1.0, h / summit);
        final double mountain = Math.max(table, Noise.smoothstep(0.03, 0.2, low));
        final double shaped = Noise.lerp(Math.pow(low, LOWLAND_GAMMA), Math.pow(share, HEIGHT_GAMMA), mountain);

        return lowland + target * shaped;
    }

    /** Turns a window's simulated heights into blocks above the sea. Pinned nodes are converted like the rest. */
    public void rescale(final Grid grid, final double highest, final double summit) {
        IntStream.range(0, grid.nz).parallel().forEach(j -> {
            for (int i = 0; i < grid.nx; i++) {
                final int index = j * grid.nx + i;
                grid.h[index] = grid.ocean[index] ? 0f
                        : (float) blocks(grid.h[index], grid.coast[index], grid.table[index], highest, summit);
            }
        });
    }

    /**
     * Relaxes slopes steeper than the rock can hold. Pinned nodes keep their height, which relaxing the ground
     * beside them would leave standing as a wall along the window's border; so under them the ground is given back
     * what relaxing took from it, up to a slope the rock can hold.
     */
    public static void limitSlopes(final Grid grid, final double steepness) {
        final int nx = grid.nx;
        final float[] unrelaxed = grid.h.clone();

        // 1. Down from every node.
        for (int pass = 0; pass < 4; pass++) {
            final boolean forward = (pass & 1) == 0;

            for (int step = 0; step < grid.h.length; step++) {
                final int index = forward ? step : grid.h.length - 1 - step;
                if (grid.ocean[index] || grid.pin[index]) continue;

                final int i = index % nx;
                final int j = index / nx;
                final double limit = limit(grid, index, steepness);
                float h = grid.h[index];

                for (int k = 0; k < 8; k++) {
                    final int ni = i + DX[k];
                    final int nj = j + DZ[k];
                    if (!grid.holds(ni, nj)) continue;

                    final int neighbour = nj * nx + ni;
                    final double length = grid.dx * ((k & 1) == 0 ? 1.0 : DIAGONAL);
                    final float ceiling = (float) ((grid.ocean[neighbour] ? 0f : grid.h[neighbour]) + limit * length);
                    if (h > ceiling) {
                        h = ceiling;
                    }
                }

                grid.h[index] = h;
            }
        }

        // 2. Under the pinned nodes: the lowest each node may stand, carried inward from them, and as much of its
        // own ground given back as reaches that.
        final float[] under = new float[grid.h.length];
        Arrays.fill(under, Float.NEGATIVE_INFINITY);
        for (int index = 0; index < under.length; index++) {
            if (grid.pin[index] && !grid.ocean[index]) under[index] = grid.h[index];
        }
        for (int pass = 0; pass < 4; pass++) {
            final boolean forward = (pass & 1) == 0;

            for (int step = 0; step < grid.h.length; step++) {
                final int index = forward ? step : grid.h.length - 1 - step;
                if (grid.ocean[index] || grid.pin[index]) continue;

                final int i = index % nx;
                final int j = index / nx;
                final double limit = limit(grid, index, steepness);
                float least = under[index];
                for (int k = 0; k < 8; k++) {
                    final int ni = i + DX[k];
                    final int nj = j + DZ[k];
                    if (!grid.holds(ni, nj)) continue;

                    final double length = grid.dx * ((k & 1) == 0 ? 1.0 : DIAGONAL);
                    least = Math.max(least, (float) (under[nj * nx + ni] - limit * length));
                }

                under[index] = least;
                final float given = Math.min(least, unrelaxed[index]);
                if (grid.h[index] < given) grid.h[index] = given;
            }
        }
    }

    /** The steepest slope the rock of a node holds: the most it may rise over a run of one unit. */
    private static double limit(final Grid grid, final int index, final double steepness) {
        final double softening = HILL_SOFTENING * grid.hills[index] + DOWN_SOFTENING * grid.downs[index];
        return (0.55 + 0.8 * grid.hardness[index]) * REPOSE * steepness * (1.0 - softening)
                + TABLE_CLIFF * grid.table[index];
    }

    /**
     * Sea-level temperature in an endless world. A finite world runs from its cold edge to its warm one; here the
     * same run is repeated mirrored, so the cold edge of one stretch is the cold edge of the next.
     */
    public double seaLevelTemperature(final double z) {
        final double u = z / settings.worldSize + 0.5;
        final double wrapped = u - 2.0 * Math.floor(u * 0.5);
        final double t = wrapped <= 1.0 ? wrapped : 2.0 - wrapped;

        return Noise.lerp(settings.temperatureNorth, settings.temperatureSouth, t);
    }

    /**
     * Rain before it is ranked: moisture carried along each row by the wind over ground whose heights in blocks
     * are {@code blocks}. The march starts saturated at the window's edge, so a window needs a margin upwind.
     */
    public float[] precipitation(final Grid grid, final float[] blocks) {
        final int nx = grid.nx;
        final int nz = grid.nz;
        final float[] rain = new float[nx * nz];
        final double scale = grid.dx / 16.0;
        final int look = Math.max(1, (int) Math.round(LIFT_LOOKAHEAD * 16.0 / grid.dx));

        IntStream.range(0, nz).parallel().forEach(j -> {
            final double z = grid.z(j);
            final double temperature = seaLevelTemperature(z)
                    + 3.0 * Noise.simplex(seed + 61, z / (settings.worldSize * 0.2), 0.5);
            final double westerly = 1.0 - Noise.smoothstep(15.0, 23.0, temperature);
            final double belt = Math.exp(-Math.pow((temperature - 21.5) / 4.5, 2.0));
            final double latitude = (0.82 + 0.4 * Noise.smoothstep(23.0, 30.0, temperature))
                    * (1.0 - 0.5 * belt)
                    * (0.7 + 0.3 * Noise.smoothstep(-8.0, 6.0, temperature));

            for (int pass = 0; pass < 2; pass++) {
                final double weight = pass == 0 ? westerly : 1.0 - westerly;
                if (weight <= 0.0) continue;

                final int direction = pass == 0 ? 1 : -1;
                double moisture = 1.0;

                for (int step = 0; step < nx; step++) {
                    final int i = pass == 0 ? step : nx - 1 - step;
                    final int index = j * nx + i;
                    double fall;
                    // Where the climate wanders, the dry belt and the wet tropics wander with it.
                    double share = latitude;
                    if (settings.climateWander > 0.0) {
                        final double local = temperature + com.terraforged.strathfall.world.Climate.wander(settings, seed, grid.x(i), z);
                        final double dry = Math.exp(-Math.pow((local - 21.5) / 4.5, 2.0));
                        share = (0.82 + 0.4 * Noise.smoothstep(23.0, 30.0, local)) * (1.0 - 0.5 * dry)
                                * (0.7 + 0.3 * Noise.smoothstep(-8.0, 6.0, local));
                    }

                    if (grid.ocean[index]) {
                        moisture += (1.0 - moisture) * Math.min(1.0, 0.05 * scale);
                        fall = 0.6 * moisture;
                    } else {
                        final int ahead = j * nx + Math.max(0, Math.min(nx - 1, i + direction * look));
                        final double lift = (grid.ocean[ahead] ? 0.0 : blocks[ahead]) - blocks[index];
                        final double rise = Math.max(0.0, lift) / (look * grid.dx);

                        fall = moisture * Math.min(1.5, 0.72 + 3.2 * rise);
                        moisture *= 1.0 - Math.min(0.6, (0.0018 + 0.06 * rise) * scale);
                        moisture += Math.max(0.0, 0.42 - moisture) * Math.min(1.0, 0.008 * scale);
                    }

                    rain[index] += (float) (fall * weight * share);
                }
            }
        });

        blur(rain, nx, nz, Math.max(1, (int) Math.round(56.0 / grid.dx)), 2);

        IntStream.range(0, nz).parallel().forEach(j -> {
            for (int i = 0; i < nx; i++) {
                final double variation = 1.0 + 0.22 * Noise.fbm(seed + 62, grid.x(i) / 1400.0, grid.z(j) / 1400.0, 3, 0.5);
                rain[j * nx + i] = (float) (rain[j * nx + i] * variation);
            }
        });

        return rain;
    }

    /** Rain as the finite world ranks it, given where a raw figure falls among all land: {@code rank} in [0, 1]. */
    public double ranked(final double rank) {
        int band = 0;
        while (band < RAIN_RANKS.length - 2 && rank > RAIN_RANKS[band + 1]) {
            band++;
        }

        final double t = (rank - RAIN_RANKS[band]) / (RAIN_RANKS[band + 1] - RAIN_RANKS[band]);

        return Noise.lerp(RAIN_LEVELS[band], RAIN_LEVELS[band + 1], t) * settings.rainfall;
    }

    /**
     * Rain as what grows feels it, before it is ranked: spread over the land round about and bent north and
     * south, as the finite simulation does it. {@code rain} is the ranked rain on the grid's nodes.
     */
    public float[] spread(final Grid grid, final float[] rain) {
        final int nx = grid.nx;
        final int nz = grid.nz;
        final float[] wet = new float[nx * nz];
        final float[] land = new float[nx * nz];
        for (int index = 0; index < wet.length; index++) {
            if (!grid.ocean[index]) {
                wet[index] = rain[index];
                land[index] = 1f;
            }
        }

        final int reach = Math.max(1, (int) Math.round(175.0 / grid.dx));
        blur(wet, nx, nz, reach, 3);
        blur(land, nx, nz, reach, 3);

        final float[] moisture = rain.clone();
        IntStream.range(0, nz).parallel().forEach(j -> {
            for (int i = 0; i < nx; i++) {
                final int index = j * nx + i;
                if (grid.ocean[index]) continue;

                final double bend = 350.0 * Noise.fbm(seed + 64, grid.x(i) / 2400.0, grid.z(j) / 2400.0, 3, 0.5);
                final double row = Noise.clamp(j + bend / grid.dx, 0.0, nz - 1.0);
                final int j0 = Math.min(nz - 2, (int) row);
                final double t = row - j0;
                final double share = Noise.lerp(land[j0 * nx + i], land[(j0 + 1) * nx + i], t);
                moisture[index] = (float) (share > 0.05 ? Noise.lerp(wet[j0 * nx + i], wet[(j0 + 1) * nx + i], t) / share
                        : land[index] > 0.05f ? wet[index] / land[index] : rain[index]);
            }
        });

        return moisture;
    }

    /** Water carried by each node: its own rain and all that drains to it, with what enters at pinned nodes. */
    public static float[] discharge(final Grid grid, final float[] precipitation) {
        return discharge(grid, precipitation, null);
    }

    /** As above; where {@code fixed} is given, a pinned node carries that much water and takes no more. */
    public static float[] discharge(final Grid grid, final float[] precipitation, final float[] fixed) {
        final float[] discharge = new float[grid.h.length];
        final float cellArea = (float) (grid.dx * grid.dx);

        for (int index = 0; index < discharge.length; index++) {
            discharge[index] = grid.ocean[index] ? 0f
                    : fixed != null && grid.pin[index] ? fixed[index]
                    : (cellArea + grid.inflow[index]) * (0.06f + precipitation[index]);
        }

        for (int s = grid.stack.length - 1; s >= 0; s--) {
            final int index = grid.stack[s];
            final int receiver = grid.rcv[index];
            if (receiver >= 0 && !(fixed != null && grid.pin[receiver])) {
                discharge[receiver] += discharge[index];
            }
        }

        return discharge;
    }

    static void blur(final float[] field, final int nx, final int nz, final int radius, final int passes) {
        final float[] scratch = new float[field.length];

        for (int pass = 0; pass < passes; pass++) {
            IntStream.range(0, nz).parallel().forEach(j -> {
                for (int i = 0; i < nx; i++) {
                    float sum = 0f;
                    for (int d = -radius; d <= radius; d++) {
                        sum += field[j * nx + Math.max(0, Math.min(nx - 1, i + d))];
                    }

                    scratch[j * nx + i] = sum / (radius * 2 + 1);
                }
            });

            IntStream.range(0, nz).parallel().forEach(j -> {
                for (int i = 0; i < nx; i++) {
                    float sum = 0f;
                    for (int d = -radius; d <= radius; d++) {
                        sum += scratch[Math.max(0, Math.min(nz - 1, j + d)) * nx + i];
                    }

                    field[j * nx + i] = sum / (radius * 2 + 1);
                }
            });
        }
    }
}
