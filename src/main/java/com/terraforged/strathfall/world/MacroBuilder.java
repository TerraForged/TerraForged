package com.terraforged.strathfall.world;

import com.terraforged.strathfall.world.MacroMap.Canyon;
import com.terraforged.strathfall.world.MacroMap.Seamount;
import com.terraforged.strathfall.world.MacroMap.Trench;
import com.terraforged.strathfall.world.MacroMap.Volcano;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.stream.IntStream;

/**
 * Builds a {@link MacroMap} by simulating tectonic uplift against stream-power river incision. Rivers, ridgelines
 * and valleys all emerge from the same drainage tree, so water can only ever run downhill to the sea.
 */
public final class MacroBuilder {
    private static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1};
    private static final int[] DZ = {0, 1, 1, 1, 0, -1, -1, -1};
    private static final double DIAGONAL = Math.sqrt(2.0);

    /** Exponent on drainage area in the stream-power law; slope exponent is 1 so the update is linear. */
    private static final double AREA_EXPONENT = 0.45;
    private static final double ERODIBILITY = 0.085;
    /** Minimum downstream gradient (blocks per block) so every land node keeps a strictly lower receiver. */
    private static final double MIN_GRADIENT = 6e-4;
    private static final int REFILL_INTERVAL = 20;
    /** Below 1 this lifts mid elevations, giving mountains more bulk without changing which way water runs. */
    private static final double HEIGHT_GAMMA = 0.86;
    /** Share of the land that stands above the height the relief is measured against. */
    private static final double SUMMIT_SHARE_OF_LAND = 0.0015;
    /** Share of that height above which the tallest ground is compressed to fit under the limit. */
    private static final double SUMMIT_KNEE = 0.75;
    /** Above 1 this presses low ground down toward base level, so lowlands come out as plains. */
    private static final double LOWLAND_GAMMA = 1.25;
    private static final int SUMMIT_ATTEMPTS = 3;
    private static final int LIFT_LOOKAHEAD = 3;
    /** Share of land (cumulative) and the precipitation index reached at that share. */
    private static final double[] RAIN_RANKS = {0.0, 0.11, 0.30, 0.60, 0.87, 1.0};
    private static final double[] RAIN_LEVELS = {0.05, 0.20, 0.40, 0.62, 0.92, 1.25};
    /**
     * Air spreads sideways as the wind carries it, which the march along each row leaves out. What grows feels the
     * rain spread this far north and south, in blocks, and a little way along the wind, then bent by a meander
     * of this reach and length.
     */
    private static final double MOISTURE_SPREAD = 250.0;
    private static final double MOISTURE_SPREAD_ALONG = 100.0;
    private static final double MOISTURE_MEANDER = 350.0;
    private static final double MOISTURE_MEANDER_LENGTH = 2400.0;
    /**
     * In warm country heat takes back up to this share of the moisture of dry ground, so hot deserts spread wider
     * than the rain alone would make them. It comes in between HEAT_FROM and HEAT_FULL degrees, wears mostly off
     * toward the wet tropics, and takes less the wetter the ground, none from ground wetter than HEAT_SPARES.
     */
    private static final double HEAT_DRYING = 0.3;
    private static final double HEAT_FROM = 9.0;
    private static final double HEAT_FULL = 16.0;
    private static final double HEAT_SPARES = 0.6;
    /** The broad slope and volcanic weight are blurred twice over these many blocks either side. */
    private static final double BROAD_SLOPE = 48.0;
    private static final double BROAD_VOLCANIC = 96.0;

    /** Fraction of the remaining rise a tableland gains per unit time. */
    private static final double TABLE_RISE = 0.03;
    /**
     * Caprock: catchments smaller than the first area (blocks squared) barely erode a tableland, so its top stays
     * flat; rivers draining more than the second cut through it at full strength and leave canyons.
     */
    private static final double CAPROCK_FROM = 1.2e5;
    private static final double CAPROCK_TO = 6.0e5;
    private static final double CAPROCK_RESISTANCE = 0.03;
    /** Scales the steepest slope rock holds. Below 1, mountains of the same height spread over more ground. */
    private static final double REPOSE = 0.87;
    /** Share by which hill country lowers the steepest slope its rock holds. */
    private static final double HILL_SOFTENING = 0.5;
    /** Share by which rolling country lowers it. */
    private static final double DOWN_SOFTENING = 0.75;
    /** Extra slope a tableland cliff can hold, in blocks per block. */
    private static final double TABLE_CLIFF = 5.0;
    private static final double RIDGE_CONTRAST = 0.34;

    /** Ice gathers on ground colder than this (deg C) and higher than this share of the relief. */
    private static final double ICE_TEMPERATURE = 2.0;
    private static final double ICE_ELEVATION = 0.2;
    /** A glacier reaches down its valley until the air is this warm. */
    private static final double ICE_TERMINUS = 6.0;
    /** Ice catchment (blocks squared) needed to cut a trough. */
    private static final double TROUGH_AREA = 3.0e4;
    private static final double TROUGH_WALL_POWER = 4.5;
    /** Troughs stop where the valley floor comes down to this share of the relief. */
    private static final double TROUGH_FLOOR = 0.07;

    private static final int MAX_VOLCANOES = 96;
    /**
     * An island volcano stands on a shelf of old lava: level ground in a few terraces, at these heights above
     * the sea, that ends in cliffs. The shelf keeps this far short of the mainland, as a difference in
     * {@link Tectonics#landness}, so a strait is left between them.
     */
    private static final double[] SHELF_LEVELS = {5.0, 12.0, 21.0};
    /** Width in blocks of the strait a shelf leaves between itself and the mainland. */
    private static final double SHELF_STRAIT = 48.0;
    /**
     * A shelf ends in cliffs over the sea. Where it runs up against lower land it comes down to it instead,
     * rising from that land by no more than this for each block away.
     */
    private static final double SHELF_FALL = 0.3;
    /**
     * Each shelf has up to this many holds: rounds of unbroken ground a block above the terrace around them,
     * wide enough for a castle or a village and with no lava in them. They are looked for all the way round,
     * wherever the shelf is at least SHELF_ROOM wide and the whole round lies on it.
     */
    private static final int SHELF_HOLDS = 3;
    private static final double SHELF_ROOM = 130.0;
    /** A cone lower than this is not built, and has no shelf. */
    private static final double MIN_CONE = 40.0;
    /** Share of the rain on a volcanic island that runs off over the ground. */
    private static final float ISLE_RUNOFF = 0.2f;
    /** Sea this far beyond a shelf, as a share of its width, still has stacks of its rock standing in it. */
    private static final double SHELF_FRINGE = 0.35;
    /** Share of a volcano radius taken by its flat summit, where the crater sits. */
    private static final double SUMMIT_SHARE = 0.1;
    /**
     * From this share of the way out to a cone's foot, the ground the cone stands on comes down to what lies
     * round the foot: sea level, or the shelf of an island volcano.
     */
    private static final double FOOT_RUN = 0.55;
    private static final double CONE_POWER = 1.8;

    public interface Progress {
        Progress NONE = stage -> {};

        void stage(String stage);
    }

    private final int seed;
    private final Settings settings;
    private final Tectonics tectonics;
    private final Geology geology;
    private final Progress progress;
    /** The holds of the island volcanoes' shelves, found while they erupt; see {@link MacroMap#holds}. */
    private List<double[]> holds = List.of();
    /** The island arcs of two cones or more, each as its cones {x, z, radius} in order along it. */
    private List<List<double[]>> arcs = List.of();

    private MacroBuilder(final int seed, final Settings settings, final Tectonics tectonics, final Geology geology,
                         final Progress progress) {
        this.seed = seed;
        this.settings = settings;
        this.tectonics = tectonics;
        this.geology = geology;
        this.progress = progress;
    }

    public static MacroMap build(final int seed, final Settings settings, final Tectonics tectonics,
                                 final Geology geology, final Progress progress) {
        return new MacroBuilder(seed, settings, tectonics, geology, progress).build();
    }

    /**
     * A map of one window of an endless world, from ground that was simulated elsewhere. {@code window} is the
     * window's own settings: its size, resolution and origin. {@code world} is the settings of the whole world,
     * which {@code tectonics} was made with. Heights are blocks above the sea on land; the sea floor is laid here.
     * A land node whose receiver is {@code UNROUTED} is sent down the steepest way within the window; one whose
     * water leaves the window has {@link MacroMap#OUTLET}.
     *
     * <p>Only what can be told from the window itself is filled in, so that two windows agree where they overlap:
     * the volcanoes are given, already raised in the heights; there are no island volcanoes,
     * glacial troughs or sculpted sea floor. {@code spread} is the rain spread and ranked as
     * moisture; heat dries it here.
     */
    public static final int UNROUTED = -2;

    public static MacroMap assemble(final int seed, final Settings window, final Settings world,
                                    final Tectonics tectonics, final float[] height, final boolean[] ocean,
                                    final float[] coastDistance, final float[] table, final float[] hills,
                                    final float[] downs, final int[] receiver, final float[] precipitation,
                                    final float[] spread, final float[] discharge,
                                    final List<Volcano> volcanoes, final float[] glacial, final SeaPlan sea,
                                    final byte[] isle, final float[] basalt) {
        final int n = window.mapResolution;
        final double[] relief = new double[n * n];
        final Grid grid = new Grid(n, window.cellSize());
        final int baseI = (int) Math.round(window.originX / grid.dx);
        final int baseJ = (int) Math.round(window.originZ / grid.dx);
        final float[] coast = new float[n * n];
        final float[] moisture = spread.clone();
        final float[] calm = new float[n * n];

        System.arraycopy(ocean, 0, grid.ocean, 0, n * n);
        System.arraycopy(coastDistance, 0, grid.coast, 0, n * n);
        System.arraycopy(table, 0, grid.table, 0, n * n);
        for (int index = 0; index < n * n; index++) {
            grid.h[index] = ocean[index] ? 0f : Math.max(0.05f, height[index]);
            coast[index] = ocean[index] ? -coastDistance[index] : coastDistance[index];
        }

        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (ocean[index]) {
                    receiver[index] = MacroMap.OUTLET;
                    continue;
                }
                if (receiver[index] != UNROUTED) continue;

                final float h = grid.h[index];
                final int bias = Noise.hash(seed, baseI + i, baseJ + j);
                int best = MacroMap.OUTLET;
                double bestSlope = 0.0;
                for (int k = 0; k < 8; k++) {
                    final int ni = i + DX[k];
                    final int nj = j + DZ[k];
                    if (ni < 0 || nj < 0 || ni >= n || nj >= n) continue;

                    final int neighbour = nj * n + ni;
                    final double drop = h - grid.h[neighbour];
                    if (drop <= 0.0) continue;

                    final double weight = 0.8 + 0.4 * ((bias >>> (k * 4)) & 15) / 15.0;
                    final double slope = drop * weight / ((k & 1) == 0 ? 1.0 : DIAGONAL);
                    if (slope > bestSlope) {
                        bestSlope = slope;
                        best = neighbour;
                    }
                }

                receiver[index] = best;
            }
        });

        final float[] slope = slope(grid);
        final float[] broadSlope = slope.clone();
        blur(broadSlope, n, Math.max(1, (int) Math.round(BROAD_SLOPE / grid.dx)), 2);

        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                final double x = grid.position(i) + window.originX;
                final double z = grid.position(j) + window.originZ;
                if (ocean[index]) {
                    relief[index] = Seafloor.relief(seed, x, z);
                    final double depth = Seafloor.depth(world, coastDistance[index], relief[index], 1.0, 1.0);
                    grid.h[index] = (float) -Noise.clamp(depth, 0.6, world.oceanDepth);
                    continue;
                }

                final double level = 1.0 - Noise.smoothstep(0.05, 0.22, slope[index]);
                calm[index] = (float) (Math.max(Math.max(tectonics.lowland(x, z), table[index]),
                        Noise.smoothstep(0.55, 1.0, glacial[index])) * level);

                final double temperature = Climate.temperature(window, seed, x, z, grid.h[index]);
                final double heat = HEAT_DRYING * Noise.smoothstep(HEAT_FROM, HEAT_FULL, temperature)
                        * (1.0 - 0.8 * Noise.smoothstep(23.0, 28.0, temperature));
                final double rain = spread[index];
                moisture[index] = (float) (rain * (1.0 - heat * (1.0 - Noise.smoothstep(HEAT_SPARES - 0.3, HEAT_SPARES, rain))));
            }
        });
        blur(calm, n, 1, 1);

        // Volcanic ground: the cones built over this window, and the old lava fields of the volcanic provinces.
        final float[] volcanic = new float[n * n];
        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (ocean[index]) continue;

                final double x = grid.position(i) + window.originX;
                final double z = grid.position(j) + window.originZ;
                float weight = isle[index] != 0 ? 1f : (float) tectonics.volcanic(x, z);
                for (final Volcano volcano : volcanoes) {
                    final double dx = x - volcano.x();
                    final double dz = z - volcano.z();
                    if (Math.abs(dx) >= volcano.radius() || Math.abs(dz) >= volcano.radius()) continue;

                    final double foot = volcano.radius() * (0.8 + 0.16 * Noise.simplex(seed + 90, x / 150.0, z / 150.0));
                    if (dx * dx + dz * dz < foot * foot) {
                        weight = 1f;
                    }
                }
                volcanic[index] = weight;
            }
        });
        final float[] broadVolcanic = volcanic.clone();
        blur(broadVolcanic, n, Math.max(1, (int) Math.round(BROAD_VOLCANIC / grid.dx)), 2);

        final float[] none = new float[n * n];

        // The sea floor's own landforms, as the tiles planned them. A seamount is left out where the sea it was
        // planned in has since been remade as land or shallows; both it and its ground lie in every window it
        // could reach the middle of, so they all leave it out together.
        final double half = n * grid.dx * 0.5;
        final List<Seamount> mounts = new ArrayList<>();
        for (final Seamount mount : sea.seamounts()) {
            final int i = (int) Math.floor((mount.x() - window.originX + half) / grid.dx);
            final int j = (int) Math.floor((mount.z() - window.originZ + half) / grid.dx);
            if (i < 0 || j < 0 || i >= n || j >= n) continue;
            if (ocean[j * n + i] && coastDistance[j * n + i] > mount.radius() * Seamount.REACH) {
                mounts.add(mount);
            }
        }
        mounts.sort(Comparator.comparingDouble(Seamount::x).thenComparingDouble(Seamount::z));
        final List<Canyon> canyons = new ArrayList<>(sea.canyons());
        canyons.sort(Comparator.comparingDouble((Canyon canyon) -> canyon.x(0)).thenComparingDouble(canyon -> canyon.z(0)));

        final Seafloor seafloor = new Seafloor(seed, world, tectonics, n, grid.dx, grid.h, ocean, coastDistance,
                window.originX, window.originZ, 0.0, seed);
        final List<Trench> trenches = new ArrayList<>(sea.trenches());
        trenches.sort(Comparator.comparingDouble((Trench trench) -> trench.x(0)).thenComparingDouble(trench -> trench.z(0)));
        final float[] weight = seafloor.sculpt(volcanoes.toArray(new Volcano[0]), trenches, mounts, canyons, relief);
        final float[] seaSlope = slope(grid);
        final float[] seaBroadSlope = seaSlope.clone();
        blur(seaBroadSlope, n, Math.max(1, (int) Math.round(BROAD_SLOPE / grid.dx)), 2);
        for (int index = 0; index < weight.length; index++) {
            if (weight[index] <= 0f) continue;

            slope[index] += (seaSlope[index] - slope[index]) * weight[index];
            broadSlope[index] += (seaBroadSlope[index] - broadSlope[index]) * weight[index];
        }

        return new MacroMap(seed, window, grid.h, precipitation, moisture, discharge, coast, slope, broadSlope,
                receiver, calm, table, hills, downs, glacial, volcanic, broadVolcanic, basalt, isle,
                volcanoes.toArray(new Volcano[0]),
                List.of(), seafloor.seamounts(), seafloor.trenches(), seafloor.canyons());
    }

    /** The seamounts and canyons of a stretch of sea floor, for {@link #assemble} to build. */
    public record SeaPlan(List<Seamount> seamounts, List<Canyon> canyons, List<Trench> trenches) {
        public static final SeaPlan NONE = new SeaPlan(List.of(), List.of(), List.of());
    }

    /**
     * Plans the seamount chains and canyons of one tile of an endless world, on a square grid of {@code n} nodes
     * with its middle at {@code cx, cz}: the chains that start, and the canyons that head, within the middle
     * {@code core} blocks of it. The plan is drawn on the plain sea floor the distances offshore give, sculpted
     * as a whole world's would be.
     */
    public static SeaPlan planSea(final int seed, final Settings world, final Tectonics tectonics, final int n,
                                  final double dx, final double cx, final double cz, final double core,
                                  final int salt, final boolean[] ocean, final float[] coastDistance,
                                  final float[] discharge, final List<Volcano> islands,
                                  final List<Trench> trenches) {
        final float[] h = new float[n * n];
        final double[] relief = new double[n * n];
        final double half = n * dx * 0.5;
        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (!ocean[index]) {
                    h[index] = 1f;
                    continue;
                }

                relief[index] = Seafloor.relief(seed, centre(i, dx, half) + cx, centre(j, dx, half) + cz);
                final double depth = Seafloor.depth(world, coastDistance[index], relief[index], 1.0, 1.0);
                h[index] = (float) -Noise.clamp(depth, 0.6, world.oceanDepth);
            }
        });

        final Seafloor seafloor = new Seafloor(seed, world, tectonics, n, dx, h, ocean, coastDistance, cx, cz, core,
                salt);
        seafloor.plan(discharge, islands.toArray(new Volcano[0]), trenches, relief);

        return new SeaPlan(seafloor.seamounts(), seafloor.canyons(), List.of());
    }

    /**
     * Where the trench beside an island arc runs, or null for none: worked out on a small grid of its own round
     * the arc, given which of its nodes are sea and how far each lies from the shore, so that it comes out the
     * same whoever asks. The arc is its cones {x, z, radius} in order.
     */
    public static Trench planTrench(final int seed, final Settings world, final Tectonics tectonics, final int n,
                                    final double dx, final double cx, final double cz, final boolean[] ocean,
                                    final float[] coastDistance, final List<double[]> arc) {
        return new Seafloor(seed, world, tectonics, n, dx, new float[n * n], ocean, coastDistance, cx, cz, 1.0, seed)
                .lay(arc);
    }

    private MacroMap build() {
        final int full = settings.mapResolution;

        // 1. Coarse-to-fine erosion: the coarse levels settle continental drainage cheaply, the fine level adds detail.
        progress.stage("continents");
        final float seaThreshold = seaThreshold(full / 4);

        final List<Volcano> sites = volcanoSites(seaThreshold);

        final Grid coarse = createGrid(full / 4, null, seaThreshold, sites);
        progress.stage("erosion 1/3");
        simulate(coarse, 150, 3.0);

        final Grid medium = createGrid(full / 2, coarse, seaThreshold, sites);
        progress.stage("erosion 2/3");
        simulate(medium, 45, 2.0);

        final Grid fine = createGrid(full, medium, seaThreshold, sites);
        progress.stage("erosion 3/3");
        simulate(fine, 14, 1.5);

        // 2. Convert simulation units to blocks and re-establish strict descent on the final surface.
        progress.stage("relief");
        rescale(fine);
        fill(fine);
        route(fine);
        order(fine);

        // 3. Landforms that rivers alone do not make: glacial troughs and volcanic cones. Both reshape the
        // surface, so drainage is settled again afterwards.
        progress.stage("ice and fire");
        final float[] glacial = glaciate(fine);
        final float[] volcanic = new float[fine.h.length];
        final float[] basalt = new float[fine.h.length];
        final byte[] isle = new byte[fine.h.length];
        final Volcano[] volcanoes = erupt(fine, sites, seaThreshold, volcanic, basalt, isle);
        fill(fine);
        route(fine);
        order(fine);

        // 4. Climate and the water it puts in the rivers.
        progress.stage("climate");
        final float[] precipitation = precipitation(fine);
        final float[] moisture = moisture(fine, precipitation);
        // Rain sinks into the lava of a volcanic island, and only its largest catchments keep a stream.
        final float[] runoff = precipitation.clone();
        for (int index = 0; index < runoff.length; index++) {
            if (isle[index] != 0) {
                runoff[index] *= ISLE_RUNOFF;
            }
        }

        final float[] discharge = discharge(fine, runoff);

        // 5. Publishable fields.
        progress.stage("bathymetry");
        final float[] coast = new float[fine.h.length];
        for (int i = 0; i < coast.length; i++) {
            coast[i] = fine.ocean[i] ? -fine.coast[i] : fine.coast[i];
        }

        final double[] relief = sinkOceanFloor(fine);
        final float[] slope = slope(fine);
        final float[] calm = calm(fine, slope, glacial);
        final float[] broadSlope = slope.clone();
        final float[] broadVolcanic = volcanic.clone();
        final int broadReach = Math.max(1, (int) Math.round(BROAD_SLOPE / fine.dx));
        blur(broadSlope, fine.n, broadReach, 2);
        blur(broadVolcanic, fine.n, Math.max(1, (int) Math.round(BROAD_VOLCANIC / fine.dx)), 2);

        // The land's slope, calm and broad slope were read off the plain profile above. The sea floor is sculpted
        // only from Seafloor.KEPT offshore, and its own slopes are taken again from the sculpted heights.
        final Seafloor seafloor = new Seafloor(seed, settings, tectonics, fine.n, fine.dx, fine.h, fine.ocean,
                fine.coast);
        final float[] weight = seafloor.sculpt(discharge, volcanoes, arcs, relief);
        final float[] seaSlope = slope(fine);
        final float[] seaBroadSlope = seaSlope.clone();
        blur(seaBroadSlope, fine.n, broadReach, 2);
        for (int index = 0; index < weight.length; index++) {
            if (weight[index] <= 0f) continue;

            slope[index] += (seaSlope[index] - slope[index]) * weight[index];
            broadSlope[index] += (seaBroadSlope[index] - broadSlope[index]) * weight[index];
        }

        return new MacroMap(seed, settings, fine.h, precipitation, moisture, discharge, coast, slope, broadSlope,
                fine.rcv, calm, fine.table, fine.hills, fine.downs, glacial, volcanic, broadVolcanic, basalt, isle,
                volcanoes, List.copyOf(holds), seafloor.seamounts(), seafloor.trenches(), seafloor.canyons());
    }

    private static final class Grid {
        final int n;
        final double dx;
        final float[] h;
        final boolean[] ocean;
        /** Land that is only there as the lava shelf of an island volcano. */
        final boolean[] shelf;
        /** Sea kept open between a lava shelf and the mainland. */
        final boolean[] strait;
        /** Unsigned distance to the coastline in blocks. */
        final float[] coast;
        final float[] uplift;
        final float[] hardness;
        /** Tableland weight, and the level its surface is lifted to as a share of the tallest tablelands. */
        final float[] table;
        final float[] tableHeight;
        /** Hill country weight. */
        final float[] hills;
        /** Rolling country weight. */
        final float[] downs;
        final int[] rcv;
        final int[] stack;
        final float[] area;

        Grid(final int n, final double dx) {
            final int count = n * n;

            this.n = n;
            this.dx = dx;
            this.h = new float[count];
            this.ocean = new boolean[count];
            this.shelf = new boolean[count];
            this.strait = new boolean[count];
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

        double position(final int i) {
            return centre(i, dx, n * dx * 0.5);
        }
    }

    private float seaThreshold(final int n) {
        final Grid grid = new Grid(n, (double) settings.worldSize / n);
        final float[] landness = new float[n * n];

        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                landness[j * n + i] = (float) tectonics.landness(grid.position(i), grid.position(j));
            }
        });

        Arrays.sort(landness);

        return landness[(int) Math.min(landness.length - 1, (1.0 - settings.landFraction) * landness.length)];
    }

    private Grid createGrid(final int n, final Grid parent, final float seaThreshold, final List<Volcano> sites) {
        final Grid grid = new Grid(n, (double) settings.worldSize / n);

        // 1. Land mask: continents, plus the footprints of volcanoes standing in the sea and the lava shelves
        // round them. A shelf stops short of the mainland, which leaves a strait between the two.
        final boolean[] mainland = new boolean[n * n];
        final double margin = settings.halfSize() * 0.94;
        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final boolean border = i == 0 || j == 0 || i == n - 1 || j == n - 1;
                final double x = grid.position(i);
                final double z = grid.position(j);
                final boolean sea = tectonics.landness(x, z) < seaThreshold;
                final boolean cone = sea && cone(sites, x, z);
                final boolean inside = Math.max(Math.abs(x), Math.abs(z)) < margin;

                mainland[j * n + i] = !sea;
                grid.shelf[j * n + i] = !border && sea && !cone && inside && shelved(sites, x, z);
                grid.ocean[j * n + i] = border || (sea && !cone);
            }
        });

        final int strait = Math.max(1, (int) Math.ceil(SHELF_STRAIT / grid.dx));
        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                if (!grid.shelf[j * n + i]) continue;

                boolean clear = true;
                for (int dj = -strait; dj <= strait && clear; dj++) {
                    for (int di = -strait; di <= strait && clear; di++) {
                        final int ni = i + di;
                        final int nj = j + dj;
                        clear = ni < 0 || nj < 0 || ni >= n || nj >= n || !mainland[nj * n + ni];
                    }
                }

                grid.shelf[j * n + i] = clear;
                grid.strait[j * n + i] = !clear;
                grid.ocean[j * n + i] = !clear;
            }
        });
        drainPonds(grid);
        coastDistance(grid);

        // 2. Uplift fades toward the coast so shores are low and interiors are high. Tablelands keep their
        // height to the shore, where they end in sea cliffs; a ramp would tilt their tops.
        final double ramp = settings.worldSize * 0.035;
        final double stripe = settings.cellSize() * 7.0;
        final boolean stripes = grid.dx <= settings.cellSize() * 2.0;
        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (grid.ocean[index]) continue;

                final double x = grid.position(i);
                final double z = grid.position(j);
                final double inland = 1.0 - Math.exp(-grid.coast[index] / ramp);
                final double table = tectonics.tableland(x, z);
                final double ridged = stripes ? tectonics.ridged(x, z) * (1.0 - table) : 0.0;
                final double hardness = geology.hardness(x, z) + RIDGE_CONTRAST * ridged * tectonics.ridge(x, z, stripe);

                grid.uplift[index] = (float) (tectonics.uplift(x, z) * (0.1 + 0.9 * inland) * (1.0 - table));
                grid.hardness[index] = (float) Noise.clamp(hardness, 0.05, 1.0);
                grid.table[index] = (float) table;
                grid.tableHeight[index] = (float) tectonics.tableHeight(x, z);
                grid.hills[index] = (float) tectonics.hillCountry(x, z);
                grid.downs[index] = (float) tectonics.downland(x, z);
            }
        });

        // 3. Starting surface.
        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (grid.ocean[index]) continue;

                // Roughness seeds the finer drainage. A tableland's caprock would keep it, so its top gets none.
                final double jitter = Noise.hash01(seed + n, i, j);
                if (parent == null) {
                    grid.h[index] = (float) (0.5 + jitter + grid.coast[index] * 0.004);
                } else {
                    final double inherited = bilinear(parent.h, parent.n, (i + 0.5) * 0.5 - 0.5,
                            (j + 0.5) * 0.5 - 0.5);
                    final double rough = 1.0 + 0.06 * (jitter - 0.5) * (1.0 - grid.table[index]);
                    grid.h[index] = (float) Math.max(0.3, inherited * rough) + (float) (jitter * 0.4);
                }
            }
        });

        return grid;
    }

    /**
     * Turns enclosed water bodies too small to read as inland seas into land: any under a few cells, and any that
     * spans less than {@link Settings#inlandSeaFill}.
     */
    private void drainPonds(final Grid grid) {
        final int n = grid.n;
        final int minimum = Math.max(4, n * n / 2500);
        final double fill = settings.inlandSeaFill;
        final int[] component = new int[n * n];
        final int[] queue = new int[n * n];
        int label = 0;

        for (int start = 0; start < component.length; start++) {
            if (!grid.ocean[start] || component[start] != 0) continue;

            label++;
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            component[start] = label;
            boolean open = false;
            int i0 = n, i1 = 0, j0 = n, j1 = 0;

            while (head < tail) {
                final int index = queue[head++];
                final int i = index % n;
                final int j = index / n;
                open |= i == 0 || j == 0 || i == n - 1 || j == n - 1;
                i0 = Math.min(i0, i);
                i1 = Math.max(i1, i);
                j0 = Math.min(j0, j);
                j1 = Math.max(j1, j);

                for (int k = 0; k < 8; k += 2) {
                    final int ni = i + DX[k];
                    final int nj = j + DZ[k];
                    if (ni < 0 || nj < 0 || ni >= n || nj >= n) continue;

                    final int neighbour = nj * n + ni;
                    if (!grid.ocean[neighbour] || component[neighbour] != 0) continue;

                    component[neighbour] = label;
                    queue[tail++] = neighbour;
                }
            }

            final boolean narrow = !open && (Math.max(i1 - i0, j1 - j0) + 1) * grid.dx < fill;
            if (tail >= minimum && !narrow) continue;

            // A strait shut in at both ends stays water: filled, it would join the island to the mainland.
            boolean strait = false;
            for (int q = 0; q < tail && !strait; q++) {
                strait = grid.strait[queue[q]];
            }

            if (strait) continue;

            for (int q = 0; q < tail; q++) {
                grid.ocean[queue[q]] = false;
            }
        }
    }

    /** Two-pass chamfer transform giving each node its distance to the nearest node of the other kind. */
    private static void coastDistance(final Grid grid) {
        final int n = grid.n;
        final float[] toOcean = new float[n * n];
        final float[] toLand = new float[n * n];

        for (int i = 0; i < toOcean.length; i++) {
            toOcean[i] = grid.ocean[i] ? 0f : Float.MAX_VALUE;
            toLand[i] = grid.ocean[i] ? Float.MAX_VALUE : 0f;
        }

        chamfer(toOcean, n);
        chamfer(toLand, n);

        for (int i = 0; i < toOcean.length; i++) {
            final float cells = grid.ocean[i] ? toLand[i] : toOcean[i];
            grid.coast[i] = cells == Float.MAX_VALUE ? (float) (n * grid.dx) : (float) (cells * grid.dx);
        }
    }

    private static void chamfer(final float[] distance, final int n) {
        final float diagonal = (float) DIAGONAL;

        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                float best = distance[index];
                if (i > 0) {
                    best = Math.min(best, distance[index - 1] + 1f);
                }
                if (j > 0) {
                    best = Math.min(best, distance[index - n] + 1f);
                }
                if (i > 0 && j > 0) {
                    best = Math.min(best, distance[index - n - 1] + diagonal);
                }
                if (i < n - 1 && j > 0) {
                    best = Math.min(best, distance[index - n + 1] + diagonal);
                }
                distance[index] = best;
            }
        }

        for (int j = n - 1; j >= 0; j--) {
            for (int i = n - 1; i >= 0; i--) {
                final int index = j * n + i;
                float best = distance[index];
                if (i < n - 1) {
                    best = Math.min(best, distance[index + 1] + 1f);
                }
                if (j < n - 1) {
                    best = Math.min(best, distance[index + n] + 1f);
                }
                if (i < n - 1 && j < n - 1) {
                    best = Math.min(best, distance[index + n + 1] + diagonal);
                }
                if (i > 0 && j < n - 1) {
                    best = Math.min(best, distance[index + n - 1] + diagonal);
                }
                distance[index] = best;
            }
        }
    }

    /** World X (or Z) of the centre of lattice column (or row) {@code i}, given the cell width and half the world. */
    static double centre(final int i, final double cell, final double half) {
        return (i + 0.5) * cell - half;
    }

    /** Continuous lattice coordinate of a world X (or Z); integer values sit on cell centres. */
    static double gridCoord(final double world, final double cell, final double half) {
        return (world + half) / cell - 0.5;
    }

    /**
     * Bilinear interpolation of an n by n field at a lattice coordinate, clamped to the last full cell and held
     * level beyond the edges.
     */
    static double bilinear(final float[] field, final int n, final double gx, final double gz) {
        final int i0 = Math.max(0, Math.min(n - 2, Noise.floor(gx)));
        final int j0 = Math.max(0, Math.min(n - 2, Noise.floor(gz)));
        final double tx = Noise.clamp(gx - i0, 0.0, 1.0);
        final double tz = Noise.clamp(gz - j0, 0.0, 1.0);
        final int index = j0 * n + i0;

        final double top = Noise.lerp(field[index], field[index + 1], tx);
        final double bottom = Noise.lerp(field[index + n], field[index + n + 1], tx);

        return Noise.lerp(top, bottom, tz);
    }

    private void simulate(final Grid grid, final int iterations, final double dt) {
        for (int iteration = 0; iteration < iterations; iteration++) {
            if (iteration % REFILL_INTERVAL == 0) {
                fill(grid);
            }

            route(grid);
            order(grid);

            // Tablelands are lifted toward a share of the mountains' current height, so the two stay in proportion.
            double mountains = 0.0;
            for (int index = 0; index < grid.h.length; index++) {
                if (!grid.ocean[index] && grid.table[index] < 0.5f) {
                    mountains = Math.max(mountains, grid.h[index]);
                }
            }

            erode(grid, dt, mountains * tableShare());
        }
    }

    /** Priority-flood: raises every pit to its spill level plus a slight gradient, leaving no closed depressions. */
    private static void fill(final Grid grid) {
        final int n = grid.n;
        final int count = n * n;
        final boolean[] done = new boolean[count];
        final float[] keys = new float[count];
        final int[] values = new int[count];
        int size = 0;

        for (int index = 0; index < count; index++) {
            if (!grid.ocean[index]) continue;

            done[index] = true;
            if (touchesLand(grid, index)) {
                size = push(keys, values, size, 0f, index);
            }
        }

        while (size > 0) {
            final int index = values[0];
            final float level = keys[0];
            size = pop(keys, values, size);

            final int i = index % n;
            final int j = index / n;

            for (int k = 0; k < 8; k++) {
                final int ni = i + DX[k];
                final int nj = j + DZ[k];
                if (ni < 0 || nj < 0 || ni >= n || nj >= n) continue;

                final int neighbour = nj * n + ni;
                if (done[neighbour]) continue;

                final double step = grid.dx * ((k & 1) == 0 ? 1.0 : DIAGONAL);
                final float spill = (float) (level + MIN_GRADIENT * step);
                if (grid.h[neighbour] < spill) {
                    grid.h[neighbour] = spill;
                }

                done[neighbour] = true;
                size = push(keys, values, size, grid.h[neighbour], neighbour);
            }
        }
    }

    private static boolean touchesLand(final Grid grid, final int index) {
        final int n = grid.n;
        final int i = index % n;
        final int j = index / n;

        for (int k = 0; k < 8; k++) {
            final int ni = i + DX[k];
            final int nj = j + DZ[k];
            if (ni < 0 || nj < 0 || ni >= n || nj >= n) continue;
            if (!grid.ocean[nj * n + ni]) return true;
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
     * Steepest-descent routing. Each candidate slope carries a fixed pseudo-random weight, which breaks up the
     * eight-direction bias of a square grid without letting channels wander between iterations.
     */
    private void route(final Grid grid) {
        final int n = grid.n;

        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (grid.ocean[index]) {
                    grid.rcv[index] = MacroMap.OUTLET;
                    continue;
                }

                final float h = grid.h[index];
                final int bias = Noise.hash(seed, i, j);
                int best = MacroMap.OUTLET;
                double bestSlope = 0.0;

                for (int k = 0; k < 8; k++) {
                    final int ni = i + DX[k];
                    final int nj = j + DZ[k];
                    if (ni < 0 || nj < 0 || ni >= n || nj >= n) continue;

                    final int neighbour = nj * n + ni;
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

    /** Orders nodes outlet-first and accumulates upstream area. */
    private static void order(final Grid grid) {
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
            grid.area[index] = grid.ocean[index] ? 0f : cellArea;
        }

        for (int s = count - 1; s >= 0; s--) {
            final int index = grid.stack[s];
            final int receiver = grid.rcv[index];
            if (receiver >= 0) {
                grid.area[receiver] += grid.area[index];
            }
        }
    }

    /** One implicit stream-power step, solved outlet-first so each node sees its receiver's new height. */
    private static void erode(final Grid grid, final double dt, final double tableTop) {
        final int n = grid.n;

        for (final int index : grid.stack) {
            if (grid.ocean[index]) continue;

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

            final boolean diagonal = index % n != receiver % n && index / n != receiver / n;
            final double length = grid.dx * (diagonal ? DIAGONAL : 1.0);
            final double base = grid.ocean[receiver] ? 0.0 : grid.h[receiver];
            final double factor = erodibility * dt * Math.pow(grid.area[index], AREA_EXPONENT) / length;
            final double eroded = (raised + factor * base) / (1.0 + factor);

            grid.h[index] = (float) Math.max(eroded, base + MIN_GRADIENT * length);
        }
    }

    /**
     * Height of the tallest tablelands as a share of the highest mountains in simulation units, chosen so that
     * {@link #rescale} brings them out at the configured PlateauHeight.
     */
    private double tableShare() {
        final double target = settings.summit() - settings.baseHeight - 1.0;
        final double share = Noise.clamp((settings.plateauRise() - settings.baseHeight) / target, 0.0, 0.6);

        return Math.pow(share, 1.0 / HEIGHT_GAMMA);
    }

    /**
     * Maps simulation heights onto the configured relief so the highest summit stands at MaxHeight. Scree limits
     * then shave the steepest peaks, so the range is lifted and relaxed again until it gets as close to the
     * target as its footprint allows.
     */
    private void rescale(final Grid grid) {
        final double target = settings.summit() - settings.baseHeight - 1.0;
        final double ramp = settings.worldSize * 0.03;
        final float[] lowland = new float[grid.h.length];
        final float[] heights = new float[grid.h.length];
        int land = 0;

        for (int index = 0; index < grid.h.length; index++) {
            if (grid.ocean[index]) continue;

            // A shelf's ground is set down later at heights of its own, so the world is measured without it.
            if (!grid.shelf[index]) {
                heights[land++] = grid.h[index];
            }

            lowland[index] = (float) (1.0 + settings.baseHeight * (1.0 - Math.exp(-grid.coast[index] / ramp)));
        }

        if (land == 0) return;

        // Measured against the single highest point, every range but one would come out low. High ground is
        // measured against the height that only the top few cells in a thousand exceed, and whatever stands
        // above that is pressed in under the limit. Low ground keeps the true summit as its yardstick, so
        // taller mountains do not lift the plains with them.
        Arrays.sort(heights, 0, land);
        final double summit = heights[land - 1];
        final double highest = heights[(int) ((land - 1) * (1.0 - SUMMIT_SHARE_OF_LAND))];
        if (highest <= 0.0) return;

        final double top = Math.max(1.0, summit / highest);
        for (int index = 0; index < grid.h.length; index++) {
            if (grid.ocean[index]) {
                grid.h[index] = 0f;
            } else {
                final double raw = grid.h[index] / highest;
                // Above the knee, heights are fitted into what is left under the limit in proportion, so the
                // tallest peaks keep their order and their points.
                final double share = raw <= SUMMIT_KNEE
                        ? raw
                        : SUMMIT_KNEE + (1.0 - SUMMIT_KNEE) * Math.pow((raw - SUMMIT_KNEE) / (top - SUMMIT_KNEE), 0.8);
                // Tablelands are already level; they take the mountains' curve so PlateauHeight holds for them.
                final double table = Noise.smoothstep(0.5, 1.0, grid.table[index]);
                final double low = grid.h[index] / summit;
                final double mountain = Math.max(table, Noise.smoothstep(0.03, 0.2, low));
                final double shaped = Noise.lerp(Math.pow(low, LOWLAND_GAMMA), Math.pow(share, HEIGHT_GAMMA), mountain);
                grid.h[index] = (float) (lowland[index] + target * shaped);
            }
        }

        for (int attempt = 0; attempt < SUMMIT_ATTEMPTS; attempt++) {
            limitSlopes(grid, settings.steepness);

            double reached = 0.0;
            for (int index = 0; index < grid.h.length; index++) {
                if (!grid.ocean[index]) {
                    reached = Math.max(reached, grid.h[index] - lowland[index]);
                }
            }

            if (reached >= target * 0.985 || reached <= 0.0) return;

            // Only high ground is lifted; stretching the lowlands as well would turn plains into hills.
            final double lift = Math.min(1.6, target / reached);
            for (int index = 0; index < grid.h.length; index++) {
                if (grid.ocean[index]) continue;

                final double above = grid.h[index] - lowland[index];
                final double table = Noise.smoothstep(0.5, 1.0, grid.table[index]);
                final double high = Noise.smoothstep(0.1, 0.35, above / reached) * (1.0 - table);
                grid.h[index] = (float) (lowland[index] + above * (1.0 + (lift - 1.0) * high));
            }
        }

        limitSlopes(grid, settings.steepness);
    }

    /** Relaxes slopes steeper than the rock can hold, as scree would in nature. */
    private static void limitSlopes(final Grid grid, final double steepness) {
        final int n = grid.n;

        for (int pass = 0; pass < 4; pass++) {
            final boolean forward = (pass & 1) == 0;

            for (int step = 0; step < grid.h.length; step++) {
                final int index = forward ? step : grid.h.length - 1 - step;
                if (grid.ocean[index]) continue;

                final int i = index % n;
                final int j = index / n;
                // Hill country is old ground, long since worn back to slopes that soil can lie on, and rolling
                // country further still.
                final double softening = HILL_SOFTENING * grid.hills[index] + DOWN_SOFTENING * grid.downs[index];
                final double limit = (0.55 + 0.8 * grid.hardness[index]) * REPOSE * steepness * (1.0 - softening)
                        + TABLE_CLIFF * grid.table[index];
                float h = grid.h[index];

                for (int k = 0; k < 8; k++) {
                    final int ni = i + DX[k];
                    final int nj = j + DZ[k];
                    if (ni < 0 || nj < 0 || ni >= n || nj >= n) continue;

                    final int neighbour = nj * n + ni;
                    final double length = grid.dx * ((k & 1) == 0 ? 1.0 : DIAGONAL);
                    final float ceiling = (float) ((grid.ocean[neighbour] ? 0f : grid.h[neighbour]) + limit * length);
                    if (h > ceiling) {
                        h = ceiling;
                    }
                }

                grid.h[index] = h;
            }
        }
    }

    /**
     * Candidate volcanoes: arcs of islands out at sea and scattered cones in volcanic provinces on land. Heights
     * are settled later by {@link #erupt}, once the ground they stand on exists.
     */
    private List<Volcano> volcanoSites(final float seaThreshold) {
        final List<Volcano> sites = new ArrayList<>();
        final double half = settings.halfSize();
        final double tallest = settings.volcanoRise();
        final double scale = settings.worldSize / 16384.0;
        final int arcTotal = Math.max(2, (int) Math.round(scale * scale * 5.0));

        // 1. Island arcs, each a curving line of cones that shrink and fall dormant along it.
        final List<List<double[]>> arcs = new ArrayList<>();
        this.arcs = arcs;
        for (int arcCount = 0, attempt = 0; arcCount < arcTotal && attempt < arcTotal * 40; attempt++) {
            double x = (Noise.hash01(seed + 81, attempt, 0) - 0.5) * 1.6 * half;
            double z = (Noise.hash01(seed + 81, attempt, 1) - 0.5) * 1.6 * half;
            if (tectonics.landness(x, z) > seaThreshold - 0.1 || Climate.seaLevelTemperature(settings, z) < 4.0) continue;

            double heading = Noise.hash01(seed + 81, attempt, 2) * Math.PI * 2.0;
            final double turn = (Noise.hash01(seed + 81, attempt, 3) - 0.5) * 0.9;
            final int cones = 2 + (int) (Noise.hash01(seed + 81, attempt, 4) * 3.0);
            final List<double[]> arc = new ArrayList<>();

            for (int cone = 0; cone < cones && sites.size() < MAX_VOLCANOES; cone++) {
                final double size = 1.0 - 0.14 * cone + 0.25 * (Noise.hash01(seed + 82, attempt, cone) - 0.5);
                final double radius = Noise.clamp(430.0 * size, 180.0, 520.0);
                final boolean offshore = tectonics.landness(x, z) < seaThreshold - 0.04
                        && Math.max(Math.abs(x), Math.abs(z)) < half * 0.9 - radius;
                if (offshore) {
                    final double rise = Math.min(radius * 0.5, tallest * (0.45 + 0.55 * size));
                    sites.add(new Volcano(x, z, radius, rise, true, cone < 2, Noise.hash(seed + 83, attempt, cone)));
                    arc.add(new double[] {x, z, radius});
                }

                final double spacing = radius * (1.35 + 0.5 * Noise.hash01(seed + 84, attempt, cone));
                x += Math.cos(heading) * spacing;
                z += Math.sin(heading) * spacing;
                heading += turn;
            }

            if (arc.size() >= 2) {
                arcs.add(List.copyOf(arc));
            }
            arcCount++;
        }

        // 2. Cones on land, one candidate per cell of a coarse lattice, kept where the crust is volcanic.
        final double spacing = 760.0;
        final int cells = (int) (settings.worldSize / spacing);
        for (int cz = 0; cz < cells; cz++) {
            for (int cx = 0; cx < cells && sites.size() < MAX_VOLCANOES; cx++) {
                final double x = (cx + 0.15 + 0.7 * Noise.hash01(seed + 85, cx, cz)) * spacing - half;
                final double z = (cz + 0.15 + 0.7 * Noise.hash01(seed + 86, cx, cz)) * spacing - half;
                final double chance = Noise.hash01(seed + 87, cx, cz);
                if (tectonics.volcanic(x, z) < 0.55 || tectonics.landness(x, z) < seaThreshold + 0.03 || chance > 0.4) continue;

                final double size = Noise.hash01(seed + 88, cx, cz);
                final double radius = 210.0 + 190.0 * size;
                final double rise = Math.min(radius * 0.5, tallest * (0.4 + 0.45 * size));
                sites.add(new Volcano(x, z, radius, rise, false, chance < 0.16, Noise.hash(seed + 89, cx, cz)));
            }
        }

        return sites;
    }

    /** True inside the ragged shoreline of an island volcano's cone. */
    private boolean cone(final List<Volcano> sites, final double x, final double z) {
        for (final Volcano site : sites) {
            if (!site.island()) continue;

            final double dx = x - site.x();
            final double dz = z - site.z();
            final double reach = site.radius() * 0.96;
            if (dx * dx + dz * dz >= reach * reach) continue;

            final double shore = foot(site, x, z);
            if (dx * dx + dz * dz < shore * shore) return true;
        }

        return false;
    }

    /** True on the lava shelf round an island volcano. */
    private boolean shelved(final List<Volcano> sites, final double x, final double z) {
        for (final Volcano site : sites) {
            if (shelf(site, x, z) > 0.0) return true;
        }

        return false;
    }

    /**
     * Where a point lies on the lava shelf round an island volcano: one at the foot of the cone, zero at the
     * shelf's edge and negative beyond it. The shelf runs out in two or three lobes, so its width changes all
     * the way round, and its edge is ragged.
     */
    private double shelf(final Volcano site, final double x, final double z) {
        if (!site.island() || site.rise() < MIN_CONE) return -1.0;

        final double dx = x - site.x();
        final double dz = z - site.z();
        final double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance >= site.radius() * 3.0) return -1.0;
        if (distance < 1.0) return 1.0;

        final double edge = shelfEdge(site, x, z);
        final double foot = site.radius() * 0.8;

        return Math.min(1.0, (edge - distance) / (edge - foot));
    }

    /** Distance from an island volcano's centre to the edge of its shelf, in the direction of a point. */
    private double shelfEdge(final Volcano site, final double x, final double z) {
        final double dx = x - site.x();
        final double dz = z - site.z();
        final double distance = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
        // Read round a circle, so the lobes have no seam. The swell is what keeps them from being a star's arms.
        final double lobe = Noise.simplex(site.seed() + 21, dx / distance * 1.25, dz / distance * 1.25);
        final double swell = Noise.fbm(seed + 94, x / 330.0, z / 330.0, 2, 0.5);
        final double ragged = 1.0 + 0.1 * Noise.simplex(seed + 92, x / 95.0, z / 95.0);

        // Never less than the cone itself: the shelf is measured outward from the cone's foot.
        return site.radius() * Math.max(1.0, (1.1 + 0.6 * Noise.smoothstep(-0.3, 0.45, lobe) + 0.45 * swell) * ragged);
    }

    /**
     * Adds the holds of a shelf to those found so far, each as {x, z, radius, height above the sea}: set just
     * outside the cone where the shelf is wide, clear of the sea, of the mainland and of every other hold.
     */
    private void holds(final Volcano site, final List<Volcano> sites, final Grid grid, final List<double[]> found) {
        final int before = found.size();
        final int places = 6 * SHELF_HOLDS;

        // Tried all the way round and at every distance out, widest first, so that a shelf with room in one
        // place only still gets a hold there.
        for (int place = 0; place < places && found.size() < before + SHELF_HOLDS; place++) {
            final double angle = (place * 7 % places + Noise.hash01(site.seed() + 31, place, 0)) * Math.PI * 2.0 / places;
            final double out = site.radius() * 1.3;
            final double edge = shelfEdge(site, site.x() + Math.cos(angle) * out, site.z() + Math.sin(angle) * out);
            if (edge - site.radius() * 0.8 < SHELF_ROOM) continue;

            for (double radius = 115.0; radius >= 48.0 && found.size() < before + SHELF_HOLDS; radius -= 22.0) {
                boolean placed = false;
                for (double centre = site.radius() + 8.0 + radius; centre + radius + 12.0 <= edge && !placed; centre += 24.0) {
                    final double x = site.x() + Math.cos(angle) * centre;
                    final double z = site.z() + Math.sin(angle) * centre;
                    if (!whole(sites, grid, found, x, z, radius)) continue;

                    // The terrace it stands on is the one nearest in height to the ground at its middle.
                    final double ground = terrace(site, x, z, 0.5);
                    double level = SHELF_LEVELS[0];
                    for (final double terrace : SHELF_LEVELS) {
                        if (Math.abs(terrace - ground) < Math.abs(level - ground)) {
                            level = terrace;
                        }
                    }

                    found.add(new double[]{x, z, radius, level + 1.0});
                    placed = true;
                }

                if (placed) break;
            }
        }
    }

    /** True when a round of ground lies wholly on shelf: clear of the sea, of the strait, of every cone and hold. */
    private boolean whole(final List<Volcano> sites, final Grid grid, final List<double[]> found, final double x,
                          final double z, final double radius) {
        for (final double[] other : found) {
            if (Math.hypot(x - other[0], z - other[1]) <= other[2] + radius + 40.0) return false;
        }

        for (int spoke = 0; spoke < 16; spoke++) {
            final double reach = radius * (spoke < 8 ? 1.0 : 0.55);
            final double px = x + Math.cos(spoke * Math.PI / 4.0) * reach;
            final double pz = z + Math.sin(spoke * Math.PI / 4.0) * reach;
            final int i = Noise.floor((px + settings.halfSize()) / grid.dx);
            final int j = Noise.floor((pz + settings.halfSize()) / grid.dx);
            if (i < 1 || j < 1 || i >= grid.n - 1 || j >= grid.n - 1 || !grid.shelf[j * grid.n + i]) return false;

            for (final Volcano other : sites) {
                if (other.island() && Math.hypot(px - other.x(), pz - other.z()) <= other.radius() * 0.97) return false;
            }
        }

        return true;
    }

    /** Height above the sea of a shelf's ground: level terraces, the higher ones nearer the cone. */
    private double terrace(final Volcano site, final double x, final double z, final double within) {
        // Broad terraces, each wide enough to build on, with a short climb from one to the next.
        final double rough = Noise.fbm(seed + 93, x / 560.0, z / 560.0, 2, 0.4);
        final double step = Noise.clamp(0.22 * within + 0.42 + 0.55 * rough, 0.0, 0.999) * (SHELF_LEVELS.length - 1);
        final int lower = (int) step;
        final double height = Noise.lerp(SHELF_LEVELS[lower], SHELF_LEVELS[lower + 1], Noise.smoothstep(0.44, 0.56, step - lower));

        // Here and there round its edge the shelf comes down to the sea, which is where a boat can land.
        final double dx = x - site.x();
        final double dz = z - site.z();
        final double distance = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
        final double cove = Noise.simplex(site.seed() + 22, dx / distance * 2.3, dz / distance * 2.3);

        return cove > 0.45 ? height * Noise.smoothstep(0.0, 0.35, within) : height;
    }

    /**
     * Makes a shelf and the land beside it meet without a wall. A shelf is brought down to lower land it runs up
     * against: the mainland, or the foot of a cone where no shelf was laid. Ground brought down is no longer
     * level shelf, and no longer part of a hold. Land raised from the sea for a cone that was never built is
     * brought down to a shelf laid beside it. Either way the fall is worked outward over the land node by node,
     * lowest first, so it never reaches across water.
     */
    private void settle(final Grid grid, final float seaThreshold, final float[] volcanic, final float[] basalt,
                        final byte[] isle) {
        final int n = grid.n;
        final boolean[] shelf = new boolean[n * n];
        for (int index = 0; index < shelf.length; index++) {
            shelf[index] = isle[index] != 0 && grid.table[index] >= 1f;
        }

        // 1. Shelf down to lower land. An entry whose node has since been brought lower still is out of date.
        final PriorityQueue<Settled> open = new PriorityQueue<>((a, b) -> Float.compare(a.height(), b.height()));
        for (int index = 0; index < shelf.length; index++) {
            if (!grid.ocean[index] && !shelf[index]) {
                open.add(new Settled(grid.h[index], index));
            }
        }

        while (!open.isEmpty()) {
            final Settled entry = open.poll();
            final int index = entry.node();
            if (entry.height() > grid.h[index]) continue;

            for (int side = 0; side < 8; side++) {
                final int near = neighbour(n, index, side);
                if (near < 0 || !shelf[near]) continue;

                final float limit = (float) (grid.h[index] + SHELF_FALL * grid.dx * Math.hypot(DX[side], DZ[side]));
                if (limit < grid.h[near] - 0.5f) {
                    grid.h[near] = limit;
                    grid.table[near] = 0f;
                    basalt[near] = 1f;
                    open.add(new Settled(limit, near));
                }
            }
        }

        // 2. Unbuilt land down to the shelf.
        for (int index = 0; index < shelf.length; index++) {
            if (shelf[index]) {
                open.add(new Settled(grid.h[index], index));
            }
        }

        while (!open.isEmpty()) {
            final Settled entry = open.poll();
            final int index = entry.node();
            if (entry.height() > grid.h[index]) continue;

            for (int side = 0; side < 8; side++) {
                final int near = neighbour(n, index, side);
                if (near < 0 || grid.ocean[near] || shelf[near] || volcanic[near] >= 1f || isle[near] != 0) continue;

                final float limit = (float) (grid.h[index] + SHELF_FALL * grid.dx * Math.hypot(DX[side], DZ[side]));
                final boolean raised = tectonics.landness(grid.position(near % n), grid.position(near / n)) < seaThreshold;
                if (raised && limit < grid.h[near]) {
                    grid.h[near] = limit;
                    open.add(new Settled(limit, near));
                }
            }
        }
    }

    /** A node and the height it was brought down to. */
    private record Settled(float height, int node) {}

    /** The node on one of the eight sides of a node of an n by n grid, or -1 beyond the grid's edge. */
    private static int neighbour(final int n, final int index, final int side) {
        final int i = index % n + DX[side];
        final int j = index / n + DZ[side];

        return i < 0 || j < 0 || i >= n || j >= n ? -1 : j * n + i;
    }

    /**
     * How far out a point lies on the cone of the island volcano it stands nearest the middle of: one at its
     * foot. {@code built} is zero for a site whose cone was not built.
     */
    private double footDistance(final List<Volcano> sites, final int[] built, final double x, final double z) {
        double nearest = 1.0;
        for (int which = 0; which < sites.size(); which++) {
            final Volcano site = sites.get(which);
            if (site.island() && built[which] != 0) {
                nearest = Math.min(nearest, Math.hypot(x - site.x(), z - site.z()) / foot(site, x, z));
            }
        }

        return nearest;
    }

    /** Distance from a volcano's centre to the ragged foot of its cone, in the direction of a point. */
    private double foot(final Volcano site, final double x, final double z) {
        return site.radius() * (0.8 + 0.16 * Noise.simplex(seed + 90, x / 150.0, z / 150.0));
    }

    /**
     * Carves the troughs of vanished glaciers. Ice gathers on cold high ground and flows down the drainage tree;
     * where enough has gathered it widens the valley into a flat floor between sheer walls, leaving side valleys
     * hanging above it. Returns how strongly each node was shaped by ice, in [0, 1].
     */
    private float[] glaciate(final Grid grid) {
        final int n = grid.n;
        final float[] ice = new float[n * n];
        final float[] shaped = new float[n * n];
        final double relief = settings.relief();
        final float cellArea = (float) (grid.dx * grid.dx);

        // 1. Ice catchment.
        final float[] temperature = new float[n * n];
        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (grid.ocean[index]) continue;

                final double x = grid.position(i);
                final double z = grid.position(j);
                temperature[index] = (float) Climate.temperature(settings, seed, x, z, grid.h[index]);
                if (temperature[index] < ICE_TEMPERATURE && grid.h[index] > relief * ICE_ELEVATION) {
                    ice[index] = cellArea;
                }
            }
        });

        for (int s = grid.stack.length - 1; s >= 0; s--) {
            final int index = grid.stack[s];
            final int receiver = grid.rcv[index];
            if (receiver >= 0 && temperature[index] < ICE_TERMINUS) {
                ice[receiver] += ice[index];
            }
        }

        // 2. Each trunk node presses a U-shaped cross-section into the ground around it.
        final float[] carved = grid.h.clone();
        final double wall = relief * 0.42;
        for (int index = 0; index < ice.length; index++) {
            if (grid.ocean[index] || ice[index] < TROUGH_AREA || temperature[index] >= ICE_TERMINUS) continue;
            if (grid.h[index] < relief * TROUGH_FLOOR) continue;

            final double halfWidth = Noise.clamp(30.0 + 0.09 * Math.sqrt(ice[index]), 36.0, 112.0) / grid.dx;
            final int reach = (int) Math.ceil(halfWidth * 1.15);
            final int i = index % n;
            final int j = index / n;
            final float floor = grid.h[index];

            for (int dj = -reach; dj <= reach; dj++) {
                for (int di = -reach; di <= reach; di++) {
                    final int ni = i + di;
                    final int nj = j + dj;
                    if (ni < 0 || nj < 0 || ni >= n || nj >= n) continue;

                    final int neighbour = nj * n + ni;
                    if (grid.ocean[neighbour]) continue;

                    final double across = Math.sqrt(di * di + dj * dj) / halfWidth;
                    if (across > 1.15) continue;

                    final float profile = (float) (floor + wall * Math.pow(across, TROUGH_WALL_POWER));
                    if (profile < carved[neighbour]) {
                        carved[neighbour] = profile;
                    }

                    final float shaping = (float) (1.0 - Noise.smoothstep(0.8, 1.15, across));
                    shaped[neighbour] = Math.max(shaped[neighbour], shaping);
                }
            }
        }

        System.arraycopy(carved, 0, grid.h, 0, carved.length);

        return shaped;
    }

    /**
     * Builds each volcano on the ground it stands on: a concave cone with a flat summit for the crater, which is
     * hollowed out at block scale. Sites with no room left beneath MaxHeight are dropped.
     */
    private Volcano[] erupt(final Grid grid, final List<Volcano> sites, final float seaThreshold, final float[] volcanic,
                            final float[] basalt, final byte[] isle) {
        final int n = grid.n;
        final List<Volcano> built = new ArrayList<>();
        final int[] number = new int[sites.size()];
        final double ceiling = settings.summit() - 1.0;
        // The height each cone alone gives a node, without the ground it was raised on.
        final float[] cones = new float[n * n];

        for (int which = 0; which < sites.size(); which++) {
            final Volcano site = sites.get(which);
            final int ci = Math.max(0, Math.min(n - 1, Noise.floor((site.x() + settings.halfSize()) / grid.dx)));
            final int cj = Math.max(0, Math.min(n - 1, Noise.floor((site.z() + settings.halfSize()) / grid.dx)));
            final double base = Math.max(0.0, grid.h[cj * n + ci]);
            final double rise = Math.min(site.rise(), ceiling - base);
            if (rise < MIN_CONE) continue;

            final int reach = (int) Math.ceil(site.radius() / grid.dx) + 1;
            for (int j = Math.max(0, cj - reach); j <= Math.min(n - 1, cj + reach); j++) {
                for (int i = Math.max(0, ci - reach); i <= Math.min(n - 1, ci + reach); i++) {
                    final int index = j * n + i;
                    final double x = grid.position(i);
                    final double z = grid.position(j);
                    final double distance = Math.hypot(x - site.x(), z - site.z()) / foot(site, x, z);
                    if (grid.ocean[index] || distance >= 1.0) continue;

                    final double cone = Math.pow((1.0 - Math.max(distance, SUMMIT_SHARE)) / (1.0 - SUMMIT_SHARE), CONE_POWER);
                    final double footing = base * (1.0 - Noise.smoothstep(FOOT_RUN, 1.0, distance));
                    cones[index] = (float) Math.max(cones[index], footing + rise * cone);
                    grid.h[index] = Math.max(grid.h[index], cones[index]);
                    volcanic[index] = 1f;
                    grid.table[index] = 0f;
                    grid.hills[index] = 0f;
                    grid.downs[index] = 0f;
                }
            }

            built.add(new Volcano(site.x(), site.z(), site.radius(), rise, site.island(), site.active(), site.seed(),
                    base + rise, site.radius() * SUMMIT_SHARE));
            number[which] = built.size();
        }

        // The shelves round the island volcanoes, and the sea just beyond them where their rock still stands.
        final List<double[]> holds = new ArrayList<>();
        this.holds = holds;
        for (int which = 0; which < sites.size(); which++) {
            if (number[which] != 0) {
                holds(sites.get(which), sites, grid, holds);
            }
        }

        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final double x = grid.position(i);
                final double z = grid.position(j);
                double within = -1.0;
                int owner = -1;
                for (int which = 0; which < sites.size(); which++) {
                    final Volcano site = sites.get(which);
                    if (number[which] == 0 || Math.abs(x - site.x()) >= site.radius() * 3.0) continue;

                    final double here = shelf(site, x, z);
                    if (here > within) {
                        within = here;
                        owner = which;
                    }
                }

                final int index = j * n + i;
                if (owner < 0 || within <= -SHELF_FRINGE) continue;

                // The island is its shelf and as much of its cone as stands where there was sea.
                final boolean island = grid.shelf[index]
                        || (volcanic[index] >= 1f && tectonics.landness(x, z) < seaThreshold && cone(sites, x, z));
                if (grid.ocean[index] || within <= 0.0 || !island) {
                    basalt[index] = grid.ocean[index] ? (float) (0.5 * Math.min(1.0, 1.0 + within / SHELF_FRINGE)) : 0f;
                    continue;
                }

                float level = (float) terrace(sites.get(owner), x, z, within);
                boolean hold = false;
                for (final double[] round : holds) {
                    if (Math.hypot(x - round[0], z - round[1]) < round[2]) {
                        level = (float) round[3];
                        hold = true;
                    }
                }

                if (level >= grid.h[index] || volcanic[index] < 1f) {
                    grid.h[index] = level;
                    grid.table[index] = 1f;
                } else {
                    // The land a cone was raised on would otherwise stand to the cone's foot and end there in a
                    // wall above the shelf. It comes down to the shelf instead, and only the cone stays above it.
                    final double down = Noise.smoothstep(FOOT_RUN, 1.0, footDistance(sites, number, x, z));
                    grid.h[index] = (float) Math.max(cones[index], Noise.lerp(grid.h[index], level, down));
                }

                volcanic[index] = 1f;
                grid.hills[index] = 0f;
                grid.downs[index] = 0f;
                basalt[index] = hold ? 2f : 1f;
                isle[index] = (byte) number[owner];
            }
        });

        settle(grid, seaThreshold, volcanic, basalt, isle);

        // Volcanic provinces away from any cone are old lava fields.
        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (!grid.ocean[index]) {
                    final float province = (float) tectonics.volcanic(grid.position(i), grid.position(j));
                    volcanic[index] = Math.max(volcanic[index], province);
                }
            }
        });

        return built.toArray(new Volcano[0]);
    }

    /**
     * Where the ground is level enough to build on: basin floors, the tops of tablelands and the floors of
     * glacial troughs. Block-scale detail is toned down here so the flatness survives.
     */
    private float[] calm(final Grid grid, final float[] slope, final float[] glacial) {
        final int n = grid.n;
        final float[] calm = new float[n * n];

        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (grid.ocean[index]) continue;

                final double level = 1.0 - Noise.smoothstep(0.05, 0.22, slope[index]);
                final double basin = tectonics.lowland(grid.position(i), grid.position(j));
                final double floor = Noise.smoothstep(0.55, 1.0, glacial[index]);

                calm[index] = (float) (Math.max(Math.max(basin, grid.table[index]), floor) * level);
            }
        });

        blur(calm, n, 1, 1);

        return calm;
    }

    /**
     * Moisture is carried along each row by the prevailing wind, raining out as it is lifted over rising ground.
     * Temperate latitudes take westerlies and the tropics take easterly trades, giving rain shadows on both.
     */
    private float[] precipitation(final Grid grid) {
        final int n = grid.n;
        final float[] rain = new float[n * n];
        final double scale = grid.dx / 16.0;

        IntStream.range(0, n).parallel().forEach(j -> {
            final double z = grid.position(j);
            final double temperature = Climate.seaLevelTemperature(settings, z)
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

                for (int step = 0; step < n; step++) {
                    final int i = pass == 0 ? step : n - 1 - step;
                    final int index = j * n + i;
                    double fall;

                    if (grid.ocean[index]) {
                        moisture += (1.0 - moisture) * Math.min(1.0, 0.05 * scale);
                        fall = 0.6 * moisture;
                    } else {
                        // Lift is measured a few cells downwind so single-cell roughness does not wring the air dry.
                        final int ahead = j * n + Math.max(0, Math.min(n - 1, i + direction * LIFT_LOOKAHEAD));
                        final double lift = (grid.ocean[ahead] ? 0.0 : grid.h[ahead]) - grid.h[index];
                        final double rise = Math.max(0.0, lift) / (LIFT_LOOKAHEAD * grid.dx);

                        fall = moisture * Math.min(1.5, 0.72 + 3.2 * rise);
                        moisture *= 1.0 - Math.min(0.6, (0.0018 + 0.06 * rise) * scale);
                        moisture += Math.max(0.0, 0.42 - moisture) * 0.008 * scale;
                    }

                    rain[index] += (float) (fall * weight * latitude);
                }
            }
        });

        blur(rain, n, Math.max(1, (int) Math.round(56.0 / grid.dx)), 2);

        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final double x = grid.position(i);
                final double z = grid.position(j);
                final double variation = 1.0 + 0.22 * Noise.fbm(seed + 62, x / 1400.0, z / 1400.0, 3, 0.5);
                rain[j * n + i] = (float) (rain[j * n + i] * variation);
            }
        });

        balance(rain, grid);

        return rain;
    }

    /**
     * Remaps land rainfall by rank onto a fixed distribution. The wind model decides where it is wetter or
     * drier; the shares of desert, grassland and rainforest are the same for every seed.
     */
    private void balance(final float[] rain, final Grid grid) {
        final float[] sorted = new float[rain.length];
        int count = 0;
        for (int index = 0; index < rain.length; index++) {
            if (!grid.ocean[index]) {
                sorted[count++] = rain[index];
            }
        }

        if (count == 0) return;

        Arrays.sort(sorted, 0, count);
        final int land = count;

        IntStream.range(0, grid.n).parallel().forEach(j -> {
            for (int i = 0; i < grid.n; i++) {
                final int index = j * grid.n + i;
                if (grid.ocean[index]) continue;

                final int position = Arrays.binarySearch(sorted, 0, land, rain[index]);
                final double rank = (position < 0 ? -position - 1 : position) / (double) land;
                int band = 0;
                while (band < RAIN_RANKS.length - 2 && rank > RAIN_RANKS[band + 1]) {
                    band++;
                }

                final double t = (rank - RAIN_RANKS[band]) / (RAIN_RANKS[band + 1] - RAIN_RANKS[band]);
                rain[index] = (float) (Noise.lerp(RAIN_LEVELS[band], RAIN_LEVELS[band + 1], t) * settings.rainfall);
            }
        });
    }

    /**
     * Moisture as what grows feels it, in the units of precipitation: the rain spread across the wind and bent,
     * then dried by heat in warm country. Spreading evens out the wettest and driest ground, so the spread rain
     * is ranked onto the same shares of wet and dry as the rain before heat has its say. Rivers, lakes and ice
     * keep to the rain itself.
     */
    private float[] moisture(final Grid grid, final float[] rain) {
        final int n = grid.n;
        final float[] wet = new float[n * n];
        final float[] land = new float[n * n];
        for (int index = 0; index < wet.length; index++) {
            if (!grid.ocean[index]) {
                wet[index] = rain[index];
                land[index] = 1f;
            }
        }

        // 1. Spread the rain over land alone, so the sea's own figures never reach the shore.
        final int along = (int) Math.round(MOISTURE_SPREAD_ALONG / grid.dx);
        final int across = (int) Math.round(MOISTURE_SPREAD / grid.dx);
        blur(wet, n, along, across, 3);
        blur(land, n, along, across, 3);

        // 2. Bend it north and south.
        final float[] moisture = rain.clone();
        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (grid.ocean[index]) continue;

                final double x = grid.position(i);
                final double z = grid.position(j);
                final double bend = MOISTURE_MEANDER
                        * Noise.fbm(seed + 64, x / MOISTURE_MEANDER_LENGTH, z / MOISTURE_MEANDER_LENGTH, 3, 0.5);
                final double row = Noise.clamp(j + bend / grid.dx, 0.0, n - 1.0);
                final int j0 = Math.min(n - 2, (int) row);
                final double t = row - j0;
                final double share = Noise.lerp(land[j0 * n + i], land[(j0 + 1) * n + i], t);
                moisture[index] = (float) (share > 0.05 ? Noise.lerp(wet[j0 * n + i], wet[(j0 + 1) * n + i], t) / share
                        : land[index] > 0.05f ? wet[index] / land[index]
                        : rain[index]);
            }
        });

        // 3. Rank it, then let heat take its share.
        balance(moisture, grid);
        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (grid.ocean[index]) continue;

                final double temperature = Climate.temperature(settings, seed, grid.position(i), grid.position(j),
                        grid.h[index]);
                final double heat = HEAT_DRYING * Noise.smoothstep(HEAT_FROM, HEAT_FULL, temperature)
                        * (1.0 - 0.8 * Noise.smoothstep(23.0, 28.0, temperature));
                final double spread = moisture[index];
                moisture[index] = (float) (spread
                        * (1.0 - heat * (1.0 - Noise.smoothstep(HEAT_SPARES - 0.3, HEAT_SPARES, spread))));
            }
        });

        return moisture;
    }

    private static float[] discharge(final Grid grid, final float[] precipitation) {
        final float[] discharge = new float[grid.h.length];
        final float cellArea = (float) (grid.dx * grid.dx);

        for (int index = 0; index < discharge.length; index++) {
            discharge[index] = grid.ocean[index] ? 0f : cellArea * (0.06f + precipitation[index]);
        }

        for (int s = grid.stack.length - 1; s >= 0; s--) {
            final int index = grid.stack[s];
            final int receiver = grid.rcv[index];
            if (receiver >= 0) {
                discharge[receiver] += discharge[index];
            }
        }

        return discharge;
    }

    /**
     * Continental shelf, slope and abyssal plain as a function of distance from shore. Returns the low relief noise
     * of each sea node, which {@link Seafloor#sculpt} reads again.
     */
    private double[] sinkOceanFloor(final Grid grid) {
        final int n = grid.n;
        final double[] relief = new double[n * n];

        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int index = j * n + i;
                if (!grid.ocean[index]) continue;

                relief[index] = Seafloor.relief(seed, grid.position(i), grid.position(j));
                final double depth = Seafloor.depth(settings, grid.coast[index], relief[index], 1.0, 1.0);
                grid.h[index] = (float) -Noise.clamp(depth, 0.6, settings.oceanDepth);
            }
        });

        return relief;
    }

    private static float[] slope(final Grid grid) {
        final int n = grid.n;
        final float[] slope = new float[n * n];

        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                final int west = j * n + Math.max(0, i - 1);
                final int east = j * n + Math.min(n - 1, i + 1);
                final int north = Math.max(0, j - 1) * n + i;
                final int south = Math.min(n - 1, j + 1) * n + i;
                final double gx = (grid.h[east] - grid.h[west]) / (2.0 * grid.dx);
                final double gz = (grid.h[south] - grid.h[north]) / (2.0 * grid.dx);

                slope[j * n + i] = (float) Math.sqrt(gx * gx + gz * gz);
            }
        });

        blur(slope, n, 1, 1);

        return slope;
    }

    /** Box blur of an n by n field over {@code radius} nodes either side, along rows and then columns. */
    static void blur(final float[] field, final int n, final int radius, final int passes) {
        blur(field, n, radius, radius, passes);
    }

    /** Box blur reaching {@code alongX} nodes either side along each row and {@code alongZ} along each column. */
    private static void blur(final float[] field, final int n, final int alongX, final int alongZ, final int passes) {
        final float[] scratch = new float[field.length];

        for (int pass = 0; pass < passes; pass++) {
            IntStream.range(0, n).parallel().forEach(j -> {
                for (int i = 0; i < n; i++) {
                    float sum = 0f;
                    for (int d = -alongX; d <= alongX; d++) {
                        sum += field[j * n + Math.max(0, Math.min(n - 1, i + d))];
                    }

                    scratch[j * n + i] = sum / (alongX * 2 + 1);
                }
            });

            IntStream.range(0, n).parallel().forEach(j -> {
                for (int i = 0; i < n; i++) {
                    float sum = 0f;
                    for (int d = -alongZ; d <= alongZ; d++) {
                        sum += scratch[Math.max(0, Math.min(n - 1, j + d)) * n + i];
                    }

                    field[j * n + i] = sum / (alongZ * 2 + 1);
                }
            });
        }
    }
}
