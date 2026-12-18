package com.terraforged.strathfall.world;

import com.terraforged.strathfall.world.MacroMap.Canyon;
import com.terraforged.strathfall.world.MacroMap.Seamount;
import com.terraforged.strathfall.world.MacroMap.Trench;
import com.terraforged.strathfall.world.MacroMap.Volcano;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * The sea floor's forms at block scale, each drawn from a real sea: fringing and barrier reefs with spur-and-groove
 * down their fronts and patch reefs in their lagoons (the Great Barrier Reef, the Red Sea), atolls on young seamounts
 * (the Maldives), blue holes (the Great Blue Hole of Belize, Dean's Blue Hole), rocky reefs on cooler shelves
 * (California), sand waves, vent fields of chimneys (black smokers), canyons cut sharp (Monterey), and the fine
 * relief of the abyss. Raised forms stand on the floor, the highest of them showing; cut forms are dug into it, the
 * lowest showing. The sea stays sea: nothing is raised to within a block of the surface, nor above ground that
 * already stood that high.
 *
 * <p>Built once from the map and read-only afterwards, so any thread may shape any column.
 */
final class Seas {
    /** Salt of every noise and hash here, plus a small offset. */
    static final int SALT = 0x5ea5ed;

    /** Raised forms stand no higher than this, relative to the sea. */
    private static final double CREST = -1.0;
    /**
     * Reef crests and atoll rings stand at this, and blue holes' rims rise no higher: the near-shore ceiling, which
     * keeps water over whatever grows on them.
     */
    private static final double REEF_TOP = -1.2;
    /**
     * Forms come in over MOUTH_FADE blocks from MOUTH_CLEAR out by the rivers' water distance. That rough field reads
     * up to about 34 blocks more than the distance beyond a river's bank, so this keeps every form clear of a river's
     * own room at its mouth, as reefs are kept off river mouths by their fresh, muddy water.
     */
    private static final double MOUTH_CLEAR = 60.0;
    private static final double MOUTH_FADE = 30.0;
    /** Where icebergs drift, their keels scour the floor, and nothing is raised to within this of the surface. */
    private static final double KEEL_ROOM = Planner.ICEBERG_KEEL + 0.5;

    /** Corals grow where the sea is at least REEF_COOLEST degrees, and as well as they can from REEF_WARM. */
    static final double REEF_COOLEST = 20.0;
    private static final double REEF_WARM = 23.0;
    /** Reefs keep within this many blocks of the shore; all their weights are zero beyond. */
    private static final double REEF_REACH = 300.0;
    /**
     * Coasts have reefs or not in stretches about REEF_STRETCH long, each coming in over a band STRETCH_FADE either
     * side of its noise's edge. Toward the end of its stretch a barrier reef sinks, standing no higher above the floor
     * than END_SLOPE times its distance from the stretch's end, so it ends in a slope down to the floor.
     */
    private static final double REEF_STRETCH = 300.0;
    private static final double STRETCH_FADE = 0.15;
    private static final double END_SLOPE = 0.8;
    /**
     * A fringing reef's flat reaches between these from the shore, from REEF_TOP down to FLAT_DROP below it, but only
     * over floors about FRINGE_DEEPEST deep or shallower; off steep shores it is narrower.
     */
    private static final double FRINGE_MIN = 20.0;
    private static final double FRINGE_MAX = 70.0;
    private static final double FLAT_DROP = 1.3;
    private static final double FRINGE_DEEPEST = 18.0;
    /** The inner part of a reef flat, about this far out from the shore, is sand. */
    private static final double BACK_REEF = 10.0;
    /** The crest rises along the last few blocks of a flat. */
    private static final double CREST_RISE = 6.0;
    /** A fore-reef falls a block for every block out; the back of a barrier reef falls more gently to its lagoon. */
    private static final double FORE_SLOPE = 1.0;
    private static final double BACK_SLOPE = 0.6;
    /**
     * A barrier reef's crest runs between BARRIER_MIN and BARRIER_MAX blocks out, its half-width between
     * CREST_HALF_MIN and CREST_HALF_MAX, behind it a lagoon LAGOON_MIN to LAGOON_MAX deep. It grows only where the
     * floor under the crest lies BARRIER_SHALLOWEST to BARRIER_DEEPEST down.
     */
    private static final double BARRIER_MIN = 80.0;
    private static final double BARRIER_MAX = 200.0;
    private static final double CREST_HALF_MIN = 5.0;
    private static final double CREST_HALF_MAX = 12.5;
    private static final double LAGOON_MIN = 4.0;
    private static final double LAGOON_MAX = 10.0;
    private static final double BARRIER_SHALLOWEST = 6.0;
    private static final double BARRIER_DEEPEST = 30.0;
    /**
     * Passes through a barrier reef: at most one channel to a cell PASS_CELL wide, in PASS_SHARE of the cells,
     * running PASS_LENGTH either way from its site across the reef and wandering about PASS_WANDER from its line. Its
     * floor is PASS_HALF_MIN to PASS_HALF_MAX either side of the line near the site, widening by up to PASS_FLARE
     * toward its ends, and its sides slope up over PASS_SIDE beyond that.
     */
    private static final double PASS_CELL = 150.0;
    private static final double PASS_SHARE = 0.55;
    private static final double PASS_HALF_MIN = 5.0;
    private static final double PASS_HALF_MAX = 9.0;
    private static final double PASS_FLARE = 0.8;
    private static final double PASS_LENGTH = 70.0;
    private static final double PASS_WANDER = 7.0;
    private static final double PASS_SIDE = 6.0;
    /**
     * Spur-and-groove: spurs about SPUR_SPACING apart along a reef's front push it out and grooves pull it in by
     * SPUR_REACH, so down a fore-reef they stand up to twice that above the grooves, dying out by SPUR_DOWN beyond the
     * front. The pattern is worked out for SPUR_HEADINGS directions of the front and blended between the nearest two.
     * Where the front curls round deeper water tighter than SPUR_CURL_MAX blocks across, the grooves would gather to a
     * point, so the pattern fades out, and is gone tighter than SPUR_CURL_MIN.
     */
    private static final double SPUR_SPACING = 10.0;
    private static final double SPUR_REACH = 1.5;
    private static final double SPUR_DOWN = 20.0;
    private static final int SPUR_HEADINGS = 12;
    private static final double SPUR_CURL_MIN = 15.0;
    private static final double SPUR_CURL_MAX = 40.0;
    /**
     * Patch reefs (bommies) in lagoons: at most one to a cell BOMMIE_CELL wide, in BOMMIE_SHARE of the cells, drawn
     * out up to BOMMIE_STRETCH times as long as they are wide, their crowns from BOMMIE_TOP down to BOMMIE_DEEPEST
     * under it, their sides falling BOMMIE_SLOPE a block.
     */
    private static final double BOMMIE_CELL = 30.0;
    private static final double BOMMIE_TOP = REEF_TOP - 0.3;
    private static final double BOMMIE_SHARE = 0.45;
    private static final double BOMMIE_RADIUS_MIN = 3.0;
    private static final double BOMMIE_RADIUS_MAX = 9.0;
    private static final double BOMMIE_STRETCH = 1.8;
    private static final double BOMMIE_DEEPEST = 4.0;
    private static final double BOMMIE_SLOPE = 1.6;

    /** A column stands fully on a seamount once the mount has raised it this share of the way to its summit. */
    private static final double SEAMOUNT_FOOT = 0.1;

    /**
     * Atolls stand on young seamounts in warm water whose summits come within ATOLL_SUMMIT of the surface: a ring
     * ATOLL_HALF_MIN to ATOLL_HALF_MAX either side of ATOLL_RING of the mount's radius, round a lagoon
     * ATOLL_LAGOON_MIN to ATOLL_LAGOON_MAX deep, its outer wall falling ATOLL_WALL blocks a block to the mount's
     * flank. Passes ATOLL_PASS either side of their line cut through the ring.
     */
    private static final double ATOLL_SUMMIT = 6.0;
    private static final double ATOLL_RING = 0.45;
    private static final double ATOLL_WALL = 1.3;
    private static final double ATOLL_BACK = 0.7;
    private static final double ATOLL_LAGOON_MIN = 8.0;
    private static final double ATOLL_LAGOON_MAX = 14.0;
    private static final double ATOLL_HALF_MIN = 4.0;
    private static final double ATOLL_HALF_MAX = 8.0;
    private static final double ATOLL_PASS = 7.0;

    /**
     * Blue holes: at most one to a cell BLUE_CELL wide, in BLUE_SHARE of the cells, at the first of BLUE_TRIES
     * sites in the cell that lies in warm shallows BLUE_SHALLOWEST to BLUE_DEEPEST deep and BLUE_OFFSHORE out, clear
     * of rivers' water. Each is a shaft of a radius between BLUE_RADIUS_MIN and BLUE_RADIUS_MAX down to a floor
     * BLUE_FLOOR_MIN to BLUE_FLOOR_MAX under the sea, with a ledge BLUE_LEDGE wide a third of the way down and a rim
     * of reef BLUE_RIM wide round its mouth, standing up to BLUE_LIP above the floor. Every column under the hole and
     * its rim lies BLUE_SHALLOWEST to BLUE_DEEPEST + BLUE_SLACK deep, and none out to BLUE_CLEAR beyond the rim is
     * shallower than BLUE_SHALLOWEST, so no islet or stack stands in or beside it.
     */
    private static final double BLUE_CELL = 700.0;
    private static final double BLUE_SHARE = 0.25;
    private static final int BLUE_TRIES = 8;
    private static final double BLUE_SHALLOWEST = 2.0;
    private static final double BLUE_DEEPEST = 15.0;
    private static final double BLUE_OFFSHORE = 30.0;
    private static final double BLUE_RADIUS_MIN = 12.0;
    private static final double BLUE_RADIUS_MAX = 22.0;
    private static final double BLUE_FLOOR_MIN = 35.0;
    private static final double BLUE_FLOOR_MAX = 50.0;
    private static final double BLUE_LEDGE = 4.0;
    private static final double BLUE_RIM = 6.0;
    private static final double BLUE_LIP = 2.5;
    private static final double BLUE_SLACK = 5.0;
    private static final double BLUE_CLEAR = 10.0;

    /**
     * Rocky reefs on cooler shelves, in patches about ROCK_PATCHES across: the edges of tilted beds standing as
     * ridges BED_SPACING_MIN to BED_SPACING_MAX apart along their strike, which turns from one region to the next
     * among BED_STRIKES directions, stepped in ledges ROCK_LEDGE high; or knolls. Either stands up to ROCK_HEIGHT,
     * and no higher than ROCK_ROOM of the water over it, with boulders on and round them, at most one to a cell
     * BOULDER_CELL wide, in BOULDER_SHARE of the cells.
     */
    private static final double ROCK_PATCHES = 400.0;
    private static final double ROCK_HEIGHT = 8.0;
    private static final double ROCK_ROOM = 0.7;
    private static final double ROCK_LEDGE = 2.0;
    private static final double BED_SPACING_MIN = 20.0;
    private static final double BED_SPACING_MAX = 36.0;
    private static final int BED_STRIKES = 5;
    /**
     * The strike turns from one to the next across regions about STRIKE_REGIONS wide, through all of them as their
     * noise runs from -STRIKE_SPREAD to STRIKE_SPREAD. Where one strike gives way to the next, the seam between them
     * wanders up to SEAM_WANDER blocks either way, less where the strikes crowd together, and each bed ends
     * SEAM_GAP_MIN to SEAM_GAP_MAX blocks short of it, coming in over SEAM_EDGE.
     */
    private static final double STRIKE_REGIONS = 1500.0;
    private static final double STRIKE_SPREAD = 0.55;
    private static final double SEAM_WANDER = 24.0;
    private static final double SEAM_GAP_MIN = 2.0;
    private static final double SEAM_GAP_MAX = 16.0;
    private static final double SEAM_EDGE = 10.0;
    private static final double BOULDER_CELL = 12.0;
    private static final double BOULDER_SHARE = 0.35;
    /**
     * Sand waves: crests SAND_SPACING apart, SAND_HEIGHT from trough to crest on floors SAND_SHALLOW deep or less and
     * up to SAND_TALL on floors SAND_DEEP deep or more, as the real ones grow from a metre or two inshore to several
     * metres out on the shelf.
     */
    private static final double SAND_SPACING = 18.0;
    private static final double SAND_HEIGHT = 1.3;
    private static final double SAND_TALL = 2.8;
    private static final double SAND_SHALLOW = 12.0;
    private static final double SAND_DEEP = 20.0;

    /**
     * Vent fields: at most one to a cell VENT_CELL wide, in VENT_SHARE of the cells whose site lies deeper than
     * VENT_DEPTH of the ocean's depth, within VENT_TRENCH of a trench's axis or VENT_ISLE radii of an island
     * volcano, on floor that every column of the field has that deep and within VENT_RELIEF of level. Each is a low
     * mound with CHIMNEYS_MIN to CHIMNEYS_MAX chimneys on it.
     */
    private static final double VENT_CELL = 160.0;
    private static final double VENT_SHARE = 0.4;
    private static final double VENT_DEPTH = 0.55;
    private static final double VENT_RELIEF = 12.0;
    private static final double VENT_TRENCH = 400.0;
    private static final double VENT_ISLE = 2.5;
    private static final double FIELD_RADIUS_MIN = 12.5;
    private static final double FIELD_RADIUS_MAX = 20.0;
    private static final int CHIMNEYS_MIN = 8;
    private static final int CHIMNEYS_MAX = 20;
    private static final double CHIMNEY_RADIUS_MIN = 1.2;
    private static final double CHIMNEY_RADIUS_MAX = 2.6;
    private static final double CHIMNEY_MIN = 4.0;
    private static final double CHIMNEY_MAX = 14.0;
    private static final double MOUND_MIN = 2.0;
    private static final double MOUND_MAX = 4.0;

    /**
     * Canyons: their heads run on toward the shore until CANYON_SHORE from it; a gorge up to GORGE_DEPTH deep and
     * GORGE_HALF either side of the axis is cut along the floor, reaching its depth GORGE_HEAD down from the head;
     * the walls are stepped in terraces TERRACE high.
     */
    private static final double CANYON_SHORE = 16.0;
    private static final double CANYON_STEP = 16.0;
    private static final double GORGE_DEPTH = 4.0;
    private static final double GORGE_HALF = 7.0;
    private static final double GORGE_HEAD = 80.0;
    private static final double TERRACE = 5.0;

    /** The abyss starts at this share of the ocean's depth. */
    static final double ABYSS = 0.62;
    /** Abyssal hills: ridges about HILL_ACROSS apart and HILL_ALONG long, HILL_HEIGHT up and down. */
    private static final double HILL_ACROSS = 45.0;
    private static final double HILL_ALONG = 130.0;
    private static final double HILL_HEIGHT = 2.0;
    /** Pockmarks: at most one to a cell POCK_CELL wide, in POCK_SHARE of the cells, on floors POCK_DEPTH deep. */
    private static final double POCK_CELL = 90.0;
    private static final double POCK_SHARE = 0.3;
    private static final double POCK_DEPTH = 25.0;
    /** Guyots' edges step down in terraces GUYOT_STEP high, over GUYOT_BAND under the top. */
    private static final double GUYOT_STEP = 3.5;
    private static final double GUYOT_BAND = 8.0;

    /** Width of the cells of the lookup grids of seamounts and canyons. */
    private static final double INDEX_CELL = 64.0;
    /** A canyon segment is listed as its canyon's number above the point's own in the low CANYON_BITS. */
    private static final int CANYON_BITS = 12;
    private static final int CANYON_POINTS = 1 << CANYON_BITS;

    private final int seed;
    private final MacroMap map;
    /** The rivers' rough distance to their water, from {@link RiverNetwork#waterDistance}. */
    private final float[] waterDistance;
    /**
     * How far the floor under a barrier reef's crest suits one, in [0, 1], at every map node near a coast: read
     * back smoothly between nodes, so the columns down a reef's front agree on it.
     */
    private final float[] barrierSuits;
    /** The ocean's depth, of which the depths of the deep forms are shares. */
    private final double abyss;
    /** No cut goes deeper than this, relative to the sea. */
    private final double lowest;
    private final double half;
    /** World coordinates of the map's north-west corner. */
    private final double lowX;
    private final double lowZ;
    /** Where the cells of blue holes and of vent fields are counted from, and the number of a window's first cell. */
    private final double blueX;
    private final double blueZ;
    private final int blueI;
    private final int blueJ;
    private final double ventX;
    private final double ventZ;
    private final int ventI;
    private final int ventJ;
    /** Seamounts by index cell, and the atoll on each, or null for none. */
    private final Cells mounts;
    private final Atoll[] atolls;
    /** Canyons with their heads run on toward the shore, their segments by index cell. */
    private final Cells canyonCells;
    private final CanyonPath[] canyons;
    /** Blue holes by cell, or null for none. */
    private final int blueCells;
    private final BlueHole[] blueHoles;
    /** Vent fields by cell, or null for none. */
    private final int ventCells;
    private final Field[] ventFields;
    /**
     * The directions of the spur-and-groove headings, the world's own current and grain, and the strikes of tilted
     * beds with the spacing of the ridges along each.
     */
    private final double[] headingCos = new double[SPUR_HEADINGS];
    private final double[] headingSin = new double[SPUR_HEADINGS];
    private final double currentCos;
    private final double currentSin;
    private final double grainCos;
    private final double grainSin;
    private final double[] strikeCos = new double[BED_STRIKES];
    private final double[] strikeSin = new double[BED_STRIKES];
    private final double[] bedSpacing = new double[BED_STRIKES];

    /** The floor of a column before the sea's forms are on it, relative to the sea. */
    interface Floor {
        double at(int x, int z);
    }

    /**
     * An atoll on a seamount: how far its water suits one, in (0, 1], the key of its noises, the turn of its rift
     * zones, its lagoon's depth, the directions of its passes, and how many spurs its ring has.
     */
    private record Atoll(double weight, int key, double phaseCos, double phaseSin, double deep, double[] passCos,
                         double[] passSin, double spurs) {}

    /**
     * A canyon with its head run on toward the shore, point by point: its axis, its floor, its half-width, the floor
     * beside it, and the distance from the head as the map has it, negative along the part run on.
     */
    private record CanyonPath(double[] x, double[] z, double[] floor, double[] halfWidth, double[] rim,
                              double[] along) {}

    /** A blue hole: its middle, the radius of its shaft, and its floor and ledge, relative to the sea. */
    private record BlueHole(double x, double z, double radius, double floor, double ledge) {}

    /** A vent field: its middle, its radius, the height of its mound, and the chimneys on it. */
    private record Field(double x, double z, double radius, double mound, Chimney[] chimneys) {}

    private record Chimney(double x, double z, double radius, double height) {}

    /**
     * Lays out the forms of the world's seas. {@code floor} gives the floor under any column before they are on it,
     * which blue holes and vent fields are sited by; it is only asked while this is being built.
     */
    Seas(final int seed, final Settings settings, final MacroMap map, final RiverNetwork rivers, final Floor floor) {
        this.seed = seed;
        this.map = map;
        this.waterDistance = rivers.waterDistance;
        this.abyss = settings.oceanDepth;
        this.lowest = settings.bottom + 12.0 - settings.seaLevel;
        this.half = settings.halfSize();
        this.lowX = settings.originX - half;
        this.lowZ = settings.originZ - half;

        // 1. Directions.
        for (int k = 0; k < SPUR_HEADINGS; k++) {
            headingCos[k] = Math.cos(k * Math.PI / SPUR_HEADINGS);
            headingSin[k] = Math.sin(k * Math.PI / SPUR_HEADINGS);
        }
        final double current = 2.0 * Math.PI * Noise.hash01(seed + SALT, 1, 0);
        final double grain = 2.0 * Math.PI * Noise.hash01(seed + SALT, 2, 0);
        this.currentCos = Math.cos(current);
        this.currentSin = Math.sin(current);
        this.grainCos = Math.cos(grain);
        this.grainSin = Math.sin(grain);
        for (int k = 0; k < BED_STRIKES; k++) {
            final double strike = 2.0 * Math.PI * Noise.hash01(seed + SALT, 3, k);
            strikeCos[k] = Math.cos(strike);
            strikeSin[k] = Math.sin(strike);
            bedSpacing[k] = Noise.lerp(BED_SPACING_MIN, BED_SPACING_MAX, Noise.hash01(seed + SALT, 4, k));
        }

        // 2. Seamounts, and which are atolls.
        final List<double[]> mountBoxes = new ArrayList<>();
        this.atolls = new Atoll[map.seamounts.size()];
        for (int m = 0; m < map.seamounts.size(); m++) {
            final Seamount mount = map.seamounts.get(m);
            final double reach = mount.radius() * Seamount.REACH;
            mountBoxes.add(new double[] {mount.x() - reach, mount.z() - reach, mount.x() + reach, mount.z() + reach,
                    m});
            if (mount.top() > -ATOLL_SUMMIT && !mount.guyot()) {
                final double weight = coral(settings, mount.x(), mount.z());
                if (weight > 0.0) {
                    atolls[m] = atoll(m, mount, weight);
                }
            }
        }
        this.mounts = new Cells(half, INDEX_CELL, settings.worldSize, mountBoxes);

        // 3. Where the floor suits a barrier reef, eased over the nodes round each so that one node's floor does not
        // notch a reef standing over many.
        final float[] suits = new float[map.size * map.size];
        for (int j = 0; j < map.size; j++) {
            for (int i = 0; i < map.size; i++) {
                suits[map.index(i, j)] = (float) barrierSuits(i, j);
            }
        }

        this.barrierSuits = eased(eased(suits, 1, 0), 0, 1);

        // 4. Canyons, run on toward the shore, and their segments.
        this.canyons = new CanyonPath[map.canyons.size()];
        final List<double[]> segments = new ArrayList<>();
        for (int c = 0; c < canyons.length; c++) {
            canyons[c] = extend(map.canyons.get(c));
            final double[] xs = canyons[c].x();
            final double[] zs = canyons[c].z();
            final double[] halfWidth = canyons[c].halfWidth();
            if (xs.length > CANYON_POINTS) {
                throw new IllegalStateException("Canyon " + c + " has " + xs.length + " points; at most "
                        + CANYON_POINTS + " fit its segments' numbers");
            }

            for (int k = 0; k + 1 < xs.length; k++) {
                final double reach = Math.max(halfWidth[k], halfWidth[k + 1]) + 2.0;
                segments.add(new double[] {Math.min(xs[k], xs[k + 1]) - reach, Math.min(zs[k], zs[k + 1]) - reach,
                        Math.max(xs[k], xs[k + 1]) + reach, Math.max(zs[k], zs[k + 1]) + reach,
                        (c << CANYON_BITS) | k});
            }
        }
        this.canyonCells = new Cells(half, INDEX_CELL, settings.worldSize, segments);

        // 5. Blue holes, each decided once at its own site so every column of it agrees.
        // In an endless world the cells are those of a lattice over the whole world, so neighbouring windows find
        // the same holes and vent fields; a finite world counts them from its own corner.
        final boolean endless = settings.gradeCells > 0;
        this.blueX = endless ? 0.0 : lowX;
        this.blueZ = endless ? 0.0 : lowZ;
        this.blueI = endless ? Noise.floor(lowX / BLUE_CELL) : 0;
        this.blueJ = endless ? Noise.floor(lowZ / BLUE_CELL) : 0;
        this.ventX = endless ? 0.0 : lowX;
        this.ventZ = endless ? 0.0 : lowZ;
        this.ventI = endless ? Noise.floor(lowX / VENT_CELL) : 0;
        this.ventJ = endless ? Noise.floor(lowZ / VENT_CELL) : 0;
        this.blueCells = (int) Math.ceil(settings.worldSize / BLUE_CELL) + (endless ? 1 : 0);
        this.blueHoles = new BlueHole[blueCells * blueCells];
        for (int j = 0; j < blueCells; j++) {
            for (int i = 0; i < blueCells; i++) {
                blueHoles[j * blueCells + i] = blueSite(settings, rivers, floor, i, j);
            }
        }

        // 6. Vent fields near trenches and island volcanoes, with every chimney laid out.
        this.ventCells = (int) Math.ceil(settings.worldSize / VENT_CELL) + (endless ? 1 : 0);
        this.ventFields = new Field[ventCells * ventCells];
        for (int j = 0; j < ventCells; j++) {
            for (int i = 0; i < ventCells; i++) {
                ventFields[j * ventCells + i] = ventSite(floor, i, j);
            }
        }
    }

    /**
     * The atoll on seamount {@code m}, whose water suits one by {@code weight}: everything about it that is the same
     * at every column of it.
     */
    private Atoll atoll(final int m, final Seamount mount, final double weight) {
        // A window of an endless world numbers its seamounts its own way, so there the mount's own seed is the key.
        final int key = Noise.hash(seed + SALT + 62, map.settings.gradeCells > 0 ? mount.seed() : m, 0);
        final double phase = 2.0 * Math.PI * Noise.hash01(mount.seed(), 1, 0);
        final double deep = Noise.lerp(ATOLL_LAGOON_MIN, ATOLL_LAGOON_MAX, Noise.hash01(key, 0, 2));
        final int passes = 1 + (int) (3.0 * Noise.hash01(key, 0, 3));
        final double[] passCos = new double[passes];
        final double[] passSin = new double[passes];
        for (int p = 0; p < passes; p++) {
            final double angle = 2.0 * Math.PI * Noise.hash01(key, p, 4);
            passCos[p] = Math.cos(angle);
            passSin[p] = Math.sin(angle);
        }

        final double spurs = Math.rint(2.0 * Math.PI * ATOLL_RING * mount.radius() / SPUR_SPACING);
        return new Atoll(weight, key, Math.cos(phase), Math.sin(phase), deep, passCos, passSin, spurs);
    }

    /** How far the sea at a point suits coral, in [0, 1], by its surface temperature. */
    private double coral(final Settings settings, final double x, final double z) {
        return Noise.smoothstep(REEF_COOLEST, REEF_WARM, Climate.temperature(settings, seed, x, z, 0.0));
    }

    /**
     * Copies a canyon with its head run on straight toward the shore, to CANYON_SHORE from it, as a gully
     * that shallows and narrows as it goes. Each point also gets the floor beside the canyon, from the map.
     */
    private CanyonPath extend(final Canyon canyon) {
        // 1. The run toward the shore, up the coast's gradient from the head.
        final double headX = canyon.x(0);
        final double headZ = canyon.z(0);
        final double gx = map.gridX(headX);
        final double gz = map.gridZ(headZ);
        final double upX = map.bilinear(map.coast, gx + 1.0, gz) - map.bilinear(map.coast, gx - 1.0, gz);
        final double upZ = map.bilinear(map.coast, gx, gz + 1.0) - map.bilinear(map.coast, gx, gz - 1.0);
        final double up = Math.hypot(upX, upZ);
        final double run = -map.bilinear(map.coast, gx, gz) - CANYON_SHORE;
        final int extra = up > 1e-6 && run > CANYON_STEP ? (int) Math.ceil(run / CANYON_STEP) : 0;
        final int size = canyon.size() + extra;
        final double[] xs = new double[size];
        final double[] zs = new double[size];
        final double[] floor = new double[size];
        final double[] halfWidth = new double[size];
        final double[] rim = new double[size];
        final double[] along = new double[size];

        // 2. The canyon as the map has it, and the floor beside it.
        for (int k = 0; k < canyon.size(); k++) {
            xs[extra + k] = canyon.x(k);
            zs[extra + k] = canyon.z(k);
            floor[extra + k] = canyon.thalweg(k);
            halfWidth[extra + k] = canyon.halfWidth(k);
            if (k > 0) {
                along[extra + k] = along[extra + k - 1]
                        + Math.hypot(canyon.x(k) - canyon.x(k - 1), canyon.z(k) - canyon.z(k - 1));
            }
        }

        for (int k = extra; k < size; k++) {
            rim[k] = beside(xs, zs, halfWidth, k);
        }

        // 3. The gully toward the shore: as deep under the floor beside it as the head is, shallowing to a block and
        // a half, and never rising seaward.
        final double headRelief = Math.max(1.5, rim[extra] - floor[extra]);
        for (int k = extra - 1; k >= 0; k--) {
            final double out = (extra - k) * run / extra;
            final double share = out / run;
            xs[k] = headX + upX / up * out;
            zs[k] = headZ + upZ / up * out;
            along[k] = -out;
            halfWidth[k] = Noise.lerp(canyon.halfWidth(0), 10.0, share);
            rim[k] = map.bilinear(map.height, map.gridX(xs[k]), map.gridZ(zs[k]));
            floor[k] = Math.max(floor[k + 1], rim[k] - Noise.lerp(headRelief, 1.5, share));
        }

        return new CanyonPath(xs, zs, floor, halfWidth, rim, along);
    }

    /** The lower of the floors either side of a canyon's point, a third again of its half-width out from its axis. */
    private double beside(final double[] xs, final double[] zs, final double[] halfWidth, final int k) {
        final int a = Math.max(0, k - 1);
        final int b = Math.min(xs.length - 1, k + 1);
        final double length = Math.max(1e-6, Math.hypot(xs[b] - xs[a], zs[b] - zs[a]));
        final double nx = -(zs[b] - zs[a]) / length * halfWidth[k] * 1.3;
        final double nz = (xs[b] - xs[a]) / length * halfWidth[k] * 1.3;
        final double left = map.bilinear(map.height, map.gridX(xs[k] + nx), map.gridZ(zs[k] + nz));
        final double right = map.bilinear(map.height, map.gridX(xs[k] - nx), map.gridZ(zs[k] - nz));

        return Math.min(left, right);
    }

    /**
     * How far the floor a barrier reef's crest would stand on suits one, at map node (i, j): the map's floor that
     * far out from the shore, looked up straight out to sea from the node, neither too shallow nor too deep.
     */
    private double barrierSuits(final int i, final int j) {
        final double offshore = -map.coast[map.index(i, j)];
        if (offshore <= 0.0 || offshore > REEF_REACH + 4.0 * map.cell) return 0.0;

        final double upX = map.bilinear(map.coast, i + 2.0, j) - map.bilinear(map.coast, i - 2.0, j);
        final double upZ = map.bilinear(map.coast, i, j + 2.0) - map.bilinear(map.coast, i, j - 2.0);
        final double up = Math.hypot(upX, upZ);
        if (up <= 1e-6) return 0.0;

        final double x = map.positionX(i);
        final double z = map.positionZ(j);
        final double toward = (crestMiddle(x, z) - offshore) / map.cell;
        final double under = -map.bilinear(map.height, i - upX / up * toward, j - upZ / up * toward);

        return Noise.smoothstep(BARRIER_SHALLOWEST - 2.0, BARRIER_SHALLOWEST + 1.0, under)
                * (1.0 - Noise.smoothstep(BARRIER_DEEPEST - 4.0, BARRIER_DEEPEST + 4.0, under));
    }

    /** A map field averaged with its neighbours either side along (di, dj), weighted 1, 2, 1. */
    private float[] eased(final float[] field, final int di, final int dj) {
        final float[] eased = new float[field.length];
        for (int j = 0; j < map.size; j++) {
            for (int i = 0; i < map.size; i++) {
                final int before = map.index(Math.max(0, i - di), Math.max(0, j - dj));
                final int after = map.index(Math.min(map.size - 1, i + di), Math.min(map.size - 1, j + dj));
                eased[map.index(i, j)] = 0.25f * field[before] + 0.5f * field[map.index(i, j)] + 0.25f * field[after];
            }
        }

        return eased;
    }

    /** How far out from the shore a barrier reef's crest runs, by its middle. */
    private double crestMiddle(final double x, final double z) {
        return Noise.lerp(BARRIER_MIN, BARRIER_MAX, 0.5 + 0.5 * Noise.simplex(seed + SALT + 7, x / 520.0, z / 520.0));
    }

    /**
     * The blue hole of cell (i, j), or null for none, decided from the map and climate at its site and the floor of
     * the columns round it.
     */
    private BlueHole blueSite(final Settings settings, final RiverNetwork rivers, final Floor floor, final int li,
                              final int lj) {
        final int i = blueI + li;
        final int j = blueJ + lj;
        if (Noise.hash01(seed + SALT + 42, i, j) >= BLUE_SHARE) return null;

        // 1. The first of a few sites in the cell that lies in clear, warm shallows.
        final double radius = Noise.lerp(BLUE_RADIUS_MIN, BLUE_RADIUS_MAX, Noise.hash01(seed + SALT + 46, i, j));
        final double margin = BLUE_RADIUS_MAX + BLUE_RIM + 4.0;
        final double room = BLUE_CELL - 2.0 * margin;
        double x = 0.0;
        double z = 0.0;
        double depth = Double.NaN;
        final int key = Noise.hash(seed + SALT + 43, i, j);
        for (int k = 0; k < BLUE_TRIES && Double.isNaN(depth); k++) {
            x = blueX + i * BLUE_CELL + margin + room * Noise.hash01(key, k, 0);
            z = blueZ + j * BLUE_CELL + margin + room * Noise.hash01(key, k, 1);
            final double gx = map.gridX(x);
            final double gz = map.gridZ(z);
            final double here = -map.bilinear(map.height, gx, gz);
            final boolean shallow = here >= BLUE_SHALLOWEST && here <= BLUE_DEEPEST;
            final boolean clear = map.bilinear(map.coast, gx, gz) <= -BLUE_OFFSHORE
                    && map.bilinear(rivers.waterDistance, gx, gz) >= RiverNetwork.WATER_REACH - 1.0;
            if (shallow && clear && coral(settings, x, z) >= 0.5 && offCanyons(x, z, radius + BLUE_RIM + BLUE_CLEAR)
                    && blueGround(floor, x, z, radius)) {
                depth = here;
            }
        }

        if (Double.isNaN(depth)) return null;

        // 2. The hole.
        final double bottom = -Noise.lerp(BLUE_FLOOR_MIN, BLUE_FLOOR_MAX, Noise.hash01(seed + SALT + 45, i, j));
        final double level = Math.max(lowest, bottom);
        return new BlueHole(x, z, radius, level, -depth + (level + depth) / 3.0);
    }

    /** True where no canyon, run on toward the shore, comes within {@code reach} of a point. */
    private boolean offCanyons(final double x, final double z, final double reach) {
        for (final CanyonPath canyon : canyons) {
            final double[] xs = canyon.x();
            final double[] zs = canyon.z();
            final double[] halfWidth = canyon.halfWidth();
            for (int k = 0; k + 1 < xs.length; k++) {
                final double distance = segment(x, z, xs[k], zs[k], xs[k + 1], zs[k + 1], null);
                if (distance < reach + Math.max(halfWidth[k], halfWidth[k + 1])) return false;
            }
        }

        return true;
    }

    /**
     * True where every column under a blue hole of the given radius and its rim lies in the shallows, and none
     * beyond, out to BLUE_CLEAR from the rim, is shallower: no islet, stack or reef flat at the surface stands in
     * or beside it.
     */
    private static boolean blueGround(final Floor floor, final double x, final double z, final double radius) {
        final double mouth = radius + BLUE_RIM;
        final double reach = mouth + BLUE_CLEAR;
        for (double dz = -reach; dz <= reach; dz += 2.0) {
            for (double dx = -reach; dx <= reach; dx += 2.0) {
                final double out = dx * dx + dz * dz;
                if (out > reach * reach) continue;

                final double depth = -floor.at(Noise.floor(x + dx), Noise.floor(z + dz));
                if (depth < BLUE_SHALLOWEST || (out <= mouth * mouth && depth > BLUE_DEEPEST + BLUE_SLACK)) {
                    return false;
                }
            }
        }

        return true;
    }

    /**
     * Lays out the vent field of cell (i, j) with its chimneys, or returns null for none. Fields lie in deep water
     * near a trench's axis or an island volcano, going by the map at the field's middle, on deep, nearly level floor,
     * going by the floor of every few columns across it.
     */
    private Field ventSite(final Floor floor, final int li, final int lj) {
        final int i = ventI + li;
        final int j = ventJ + lj;
        if (Noise.hash01(seed + SALT + 50, i, j) >= VENT_SHARE) return null;

        // 1. The site, deep enough and near enough to a trench or a volcanic island.
        final double radius = Noise.lerp(FIELD_RADIUS_MIN, FIELD_RADIUS_MAX, Noise.hash01(seed + SALT + 51, i, j));
        final double margin = radius + 5.0;
        final double room = VENT_CELL - 2.0 * margin;
        final double x = ventX + i * VENT_CELL + margin + room * Noise.hash01(seed + SALT + 52, i, j);
        final double z = ventZ + j * VENT_CELL + margin + room * Noise.hash01(seed + SALT + 53, i, j);
        final double depth = -map.bilinear(map.height, map.gridX(x), map.gridZ(z));
        if (depth < VENT_DEPTH * abyss || !volcanicDeep(x, z) || !ventGround(floor, x, z, radius)) return null;

        // 2. Its chimneys, the tallest toward its middle.
        final int hash = Noise.hash(seed + SALT + 54, i, j);
        final Chimney[] chimneys = new Chimney[CHIMNEYS_MIN + Math.floorMod(hash, CHIMNEYS_MAX - CHIMNEYS_MIN + 1)];
        for (int k = 0; k < chimneys.length; k++) {
            final double angle = 2.0 * Math.PI * Noise.hash01(hash, k, 1);
            final double out = radius * 0.85 * Math.sqrt(Noise.hash01(hash, k, 2));
            final double tall = Noise.lerp(CHIMNEY_MIN, CHIMNEY_MAX,
                    (1.0 - out / radius) * (0.6 + 0.4 * Noise.hash01(hash, k, 3)));
            final double width = Noise.lerp(CHIMNEY_RADIUS_MIN, CHIMNEY_RADIUS_MAX, Noise.hash01(hash, k, 4));
            chimneys[k] = new Chimney(x + Math.cos(angle) * out, z + Math.sin(angle) * out, width, tall);
        }

        return new Field(x, z, radius, Noise.lerp(MOUND_MIN, MOUND_MAX, Noise.hash01(hash, 0, 5)), chimneys);
    }

    /**
     * True where the floor under a vent field of the given radius, and a little round it, lies at least VENT_DEPTH of
     * the ocean's depth down at every third column and no more than VENT_RELIEF from level: no stack or steep wall
     * stands among its chimneys.
     */
    private boolean ventGround(final Floor floor, final double x, final double z, final double radius) {
        final double reach = radius + 4.0;
        double low = Double.POSITIVE_INFINITY;
        double high = Double.NEGATIVE_INFINITY;
        for (double dz = -reach; dz <= reach; dz += 3.0) {
            for (double dx = -reach; dx <= reach; dx += 3.0) {
                if (dx * dx + dz * dz > reach * reach) continue;

                final double here = floor.at(Noise.floor(x + dx), Noise.floor(z + dz));
                low = Math.min(low, here);
                high = Math.max(high, here);
                if (-high < VENT_DEPTH * abyss || high - low > VENT_RELIEF) return false;
            }
        }

        return true;
    }

    /** True within VENT_TRENCH of a trench's axis or VENT_ISLE radii of an island volcano. */
    private boolean volcanicDeep(final double x, final double z) {
        for (final Volcano volcano : map.volcanoes) {
            if (volcano.island() && Math.hypot(x - volcano.x(), z - volcano.z()) < VENT_ISLE * volcano.radius()) {
                return true;
            }
        }

        for (final Trench trench : map.trenches) {
            for (int k = 0; k + 1 < trench.size(); k++) {
                if (segment(x, z, trench.x(k), trench.z(k), trench.x(k + 1), trench.z(k + 1), null) < VENT_TRENCH) {
                    return true;
                }
            }
        }

        return false;
    }

    /** Distance from a point to the segment from a to b; {@code t}, when given, receives the share along it. */
    private static double segment(final double x, final double z, final double ax, final double az, final double bx,
                                  final double bz, final double[] t) {
        final double dx = bx - ax;
        final double dz = bz - az;
        final double length = dx * dx + dz * dz;
        final double share = length <= 0.0 ? 0.0 : Noise.clamp(((x - ax) * dx + (z - az) * dz) / length, 0.0, 1.0);
        if (t != null) {
            t[0] = share;
        }

        return Math.hypot(x - ax - share * dx, z - az - share * dz);
    }

    /**
     * The floor of an offshore column with the sea's forms on it, relative to the sea, and the column's weights for
     * them. {@code natural} is the floor without them, {@code macro} the map's smooth height there, {@code seabed}
     * the ceiling that keeps the shallows by a coast open, {@code warm} the sea's surface temperature and
     * {@code riverEdge} the distance beyond the nearest river's bank. The weights must be zero on entry.
     */
    double shape(final double x, final double z, final double wx, final double wz, final double gx, final double gz,
                 final double macro, final double natural, final double coast, final double seabed, final double warm,
                 final double riverEdge, final Terrain.Column out) {
        // 1. Ground already near the surface, such as a stack of a lava shelf's columns, stays as it is, and so does
        // the water off a river's mouth.
        if (natural > CREST || riverEdge < Terrain.MOUTH_ROOM) return natural;

        final double water = out.cell.bilinear(waterDistance);
        final double room = Noise.smoothstep(MOUTH_CLEAR, MOUTH_CLEAR + MOUTH_FADE, water);
        if (room <= 0.0) return natural;

        final double offshore = -coast;
        final double depth = -macro;
        final double coral = Noise.smoothstep(REEF_COOLEST, REEF_WARM, warm);
        final double icy = 1.0 - Noise.smoothstep(Planner.ICEBERG_TEMPERATURE, Planner.ICEBERG_TEMPERATURE + 2.0, warm);
        final double keel = Noise.lerp(CREST, -KEEL_ROOM, icy);
        final double ceiling = Math.min(offshore > 1.0 ? Math.min(CREST, seabed) : CREST, keel);

        // 2. Reefs off the coast. They say how far the column is living reef and how far lagoon.
        double raised = Double.NEGATIVE_INFINITY;
        if (coral > 0.0 && offshore < REEF_REACH) {
            raised = reefs(x, z, gx, gz, coast, natural, coral, out);
        }

        // 3. Detail that moves the floor both ways: sand waves on open sandy shelves and the abyss's hills.
        final double rocky = coral < 1.0 && depth > 2.0 && depth < 42.0 ? (1.0 - coral) * rockPatch(x, z, depth) : 0.0;
        double base = natural;
        if (depth > 5.0 && depth < 32.0) {
            final double open = 1.0 - Math.max(rocky, Math.max(out.reef, out.lagoon));
            if (open > 0.0) {
                base += open * sandWaves(x, z, depth);
            }
        }

        if (depth > ABYSS * abyss) {
            base += abyssalHills(x, z, depth);
        }

        // 4. Seamounts: guyots' tops kept level and stepped at their edges, and atolls, whose lagoons are dug into
        // the summit or built up on it. Their life stands on their raised footprints.
        final int mountCell = mounts.cell(wx, wz);
        if (mountCell >= 0) {
            for (int n = mounts.start[mountCell]; n < mounts.start[mountCell + 1]; n++) {
                final int m = mounts.items[n];
                final Seamount mount = map.seamounts.get(m);
                out.seamount = Math.max(out.seamount, Noise.smoothstep(0.0, SEAMOUNT_FOOT, mount.rise(wx, wz)));
                if (mount.guyot()) {
                    base = guyot(mount, wx, wz, macro, base);
                } else if (atolls[m] != null) {
                    raised = Math.max(raised, atoll(atolls[m], mount, wx, wz, base, out));
                    base = out.seaFloor;
                }
            }
        }

        // 5. Raised forms: patch reefs in lagoons, rocky ridges and boulders, vent mounds and chimneys, and the
        // rims of blue holes. None stands within a block of the surface, or of an iceberg's keel where they drift,
        // nor above ground that already did.
        if (out.lagoon > 0.0 && base < BOMMIE_TOP) {
            raised = Math.max(raised, bommies(x, z, base, out));
        }

        if (rocky > 0.0) {
            raised = Math.max(raised, base + rocks(x, z, rocky, keel - macro, out));
        }

        raised = Math.max(raised, vents(x, z, base, out));
        final BlueHole hole = blueHole(x, z);
        final double holeDistance = hole == null ? Double.POSITIVE_INFINITY : blueDistance(hole, x, z);
        if (hole != null) {
            raised = Math.max(raised, blueRim(hole, holeDistance, base, out));
        }

        final double built = Math.min(Math.max(base, raised), Math.max(natural, ceiling));

        // 6. Cut forms: blue holes' shafts and canyons, then pockmarks, none deeper than the lowest a cut may go.
        double cut = built;
        if (hole != null) {
            cut = Math.min(cut, blueShaft(hole, holeDistance, out));
        }

        final double shaft = cut;
        cut = Math.min(cut, canyon(wx, wz, cut, out));
        final double limit = Math.min(natural, lowest);
        final double dug = Math.max(cut, limit);
        final double shaped = depth > POCK_DEPTH
                ? Math.max(dug + Noise.smoothstep(POCK_DEPTH, POCK_DEPTH + 6.0, depth) * pockmark(x, z), limit)
                : dug;

        // 7. The weights, faded toward a river's mouth. Ground built up well above the floor, below the living reef
        // and off a vent field, is bare rock: a reef's deep wall. Where a cut lies over a raised form, the floor is
        // the cut's, and where a canyon cuts into such a wall, the canyon's.
        final double wall = Noise.smoothstep(2.0, 6.0, built - base) * (1.0 - out.vent);
        out.seaRock = Math.max(out.seaRock, wall * Math.max(0.0, 1.0 - out.reef - out.lagoon));
        final double carved = Noise.smoothstep(0.3, 1.0, built - dug);
        final double whole = room * (1.0 - carved);
        out.reef *= whole;
        out.lagoon *= whole * (1.0 - out.reef);
        out.seaRock *= whole;
        out.vent *= room;
        out.chimney = out.chimney && whole > 0.5;
        out.blueHole *= room;
        out.canyon = room * (cut < shaft ? Math.max(out.canyon, carved * wall) : out.canyon);

        return Noise.lerp(natural, shaped, room);
    }

    /**
     * The coral reefs off a warm coast, as the height they raise the floor to here, or negative infinity: a
     * fringing reef's flat along the shore, its crest and its fore-reef scored by spur-and-groove; and, off coasts
     * with room for one, a barrier reef's crest with a lagoon behind it and passes through it. Sets the column's
     * reef and lagoon.
     */
    private double reefs(final double x, final double z, final double gx, final double gz, final double coast,
                         final double natural, final double coral, final Terrain.Column out) {
        // 1. Which stretches of coast have reefs, and which way is out to sea. The distance from the shore is the
        // mean of four readings round the column, which rounds a reef's front off where two shores meet in a bay.
        final double patches = Noise.simplex(seed + SALT + 1, x / REEF_STRETCH, z / REEF_STRETCH)
                + 0.3 * Noise.simplex(seed + SALT + 2, x / 90.0, z / 90.0);
        final double strength = coral * Noise.smoothstep(-STRETCH_FADE, STRETCH_FADE, patches);
        if (strength <= 0.0) return Double.NEGATIVE_INFINITY;

        final double east = map.bilinear(map.coast, gx + 2.0, gz);
        final double west = map.bilinear(map.coast, gx - 2.0, gz);
        final double south = map.bilinear(map.coast, gx, gz + 2.0);
        final double north = map.bilinear(map.coast, gx, gz - 2.0);
        final double offshore = -0.25 * (east + west + south + north);
        final double upX = east - west;
        final double upZ = south - north;
        final double up = Math.hypot(upX, upZ);
        final boolean facing = up > 1e-6;
        final double seaX = facing ? -upX / up : 0.0;
        final double seaZ = facing ? -upZ / up : 0.0;
        final double bend = east + west + south + north - 4.0 * coast;
        final double straight = bend > 0.0 ? Noise.smoothstep(SPUR_CURL_MIN, SPUR_CURL_MAX, up * map.cell / bend) : 1.0;
        double flat = Double.NaN;
        double spur = Double.NaN;
        double top = Double.NEGATIVE_INFINITY;
        double reef = 0.0;
        double lagoon = 0.0;

        // 2. A fringing reef: a flat from the shore out to its crest, sand on its inner part, then the fore-reef.
        final double reach = offshore < FRINGE_MAX + 44.0
                ? Noise.lerp(FRINGE_MIN, FRINGE_MAX, 0.5 + 0.5 * Noise.simplex(seed + SALT + 3, x / 260.0, z / 260.0))
                        + 4.0 * Noise.simplex(seed + SALT + 4, x / 40.0, z / 40.0)
                : Double.NEGATIVE_INFINITY;
        if (offshore < reach + 40.0) {
            final boolean fore = facing && offshore > reach - CREST_RISE - SPUR_REACH;
            final double scored = fore ? straight * spurFade(offshore - reach) : 0.0;
            if (scored > 0.0) {
                spur = spurs(x, z, seaX, seaZ);
            }

            final double front = scored > 0.0 ? reach + scored * SPUR_REACH * spur : reach;
            final double fringe;
            if (offshore <= front) {
                flat = flat(x, z);
                final double sand = Noise.smoothstep(BACK_REEF - 4.0, BACK_REEF + 6.0, offshore);
                fringe = Noise.lerp(flat, REEF_TOP, Noise.smoothstep(front - CREST_RISE, front - 1.0, offshore));
                reef = sand;
                lagoon = 1.0 - sand;
            } else {
                fringe = REEF_TOP - (offshore - front) * FORE_SLOPE;
                reef = 1.0 - Noise.smoothstep(4.0, 12.0, REEF_TOP - fringe);
            }

            final double shallow = 1.0 - Noise.smoothstep(FRINGE_DEEPEST - 8.0, FRINGE_DEEPEST + 8.0, -natural);
            final double grow = strength * shallow;
            top = natural + grow * Math.max(0.0, fringe - natural);
            reef *= grow * Noise.smoothstep(-0.6, 0.2, fringe - natural);
            lagoon *= grow;
        }

        // 3. A barrier reef, where the floor under its crest is neither too shallow nor too deep for one. The reef
        // runs on across the line midway between two shores, where the way out to sea turns about; its passes and
        // spur-and-groove, which run along that way, die away there.
        final double suits = map.bilinear(barrierSuits, gx, gz);
        final double kind = suits > 0.0
                ? Noise.smoothstep(-0.05, 0.25, Noise.simplex(seed + SALT + 6, x / 800.0, z / 800.0))
                : 0.0;
        final double barrier = strength * kind * suits;
        // Past the farthest out a reef's front can run, with room to spare, its fore-reef has gone down under the
        // floor more than a block before here and its lagoon has ended, so the floor is left as it is.
        final double farthest = BARRIER_MAX + CREST_HALF_MAX + SPUR_REACH + 10.0;
        final boolean beyond = offshore > farthest + 7.0
                && (offshore - farthest) * FORE_SLOPE > REEF_TOP + 1.0 - natural;
        if (barrier > 0.0 && beyond) {
            top = Math.max(top, natural);
        } else if (barrier > 0.0) {
            final double steady = Noise.smoothstep(0.1, 0.3, up / (4.0 * map.cell));
            final double middle = crestMiddle(x, z);
            final double halfWidth = Noise.lerp(CREST_HALF_MIN, CREST_HALF_MAX,
                    0.5 + 0.5 * Noise.simplex(seed + SALT + 8, x / 120.0, z / 120.0));
            final double deep = Noise.lerp(LAGOON_MIN, LAGOON_MAX,
                    0.5 + 0.5 * Noise.simplex(seed + SALT + 9, x / 300.0, z / 300.0));
            final double inner = middle - halfWidth;
            final double edge = middle + halfWidth;
            final double scored = offshore > edge - CREST_RISE - SPUR_REACH
                    ? steady * straight * spurFade(offshore - edge) : 0.0;
            if (scored > 0.0 && Double.isNaN(spur)) {
                spur = spurs(x, z, seaX, seaZ);
            }

            final double outer = scored > 0.0 ? edge + scored * SPUR_REACH * spur : edge;

            // The crest, its back falling to the lagoon and its front to the floor beyond; in a pass, the lagoon's
            // floor runs on out through it.
            final double ridge;
            if (offshore < outer) {
                if (Double.isNaN(flat)) {
                    flat = flat(x, z);
                }

                ridge = offshore < inner
                        ? flat - (inner - offshore) * BACK_SLOPE
                        : Noise.lerp(flat, REEF_TOP, Noise.smoothstep(outer - CREST_RISE, outer - 1.0, offshore));
            } else {
                ridge = REEF_TOP - (offshore - outer) * FORE_SLOPE;
            }

            final double floor = offshore <= outer ? -deep : -deep - (offshore - outer) * FORE_SLOPE;
            final double crossing = steady * (1.0 - Noise.smoothstep(halfWidth + PASS_LENGTH - 15.0,
                    halfWidth + PASS_LENGTH, Math.abs(offshore - middle)));
            final double pass = crossing > 0.0 ? crossing * passes(x, z, seaX, seaZ) : 0.0;
            final double surface = Noise.lerp(Math.max(ridge, floor), floor, pass);

            // Toward the end of its stretch the reef sinks to the floor, its crest and its living reef with it.
            final double fill = barrier * Math.max(0.0, surface - natural);
            final double end = fill > 0.0 || ridge > natural - 0.6
                    ? natural + END_SLOPE * stretchDepth(x, z, patches, out.seaShare)
                    : Double.POSITIVE_INFINITY;
            top = Math.max(top, Math.min(end, natural + fill));

            final double sunk = Math.min(ridge, end);
            final double crest = (1.0 - pass) * Noise.smoothstep(-0.6, 0.2, sunk - natural)
                    * (1.0 - Noise.smoothstep(4.0, 12.0, REEF_TOP - sunk));
            reef = Math.max(reef, barrier * crest);
            final double behind = (1.0 - Noise.smoothstep(edge, edge + 6.0, offshore))
                    * (1.0 - Noise.smoothstep(2.0, 6.0, surface - end));
            lagoon = Math.max(lagoon, barrier * (1.0 - crest) * behind);
        }

        out.reef = reef;
        out.lagoon = lagoon;
        return top;
    }

    /**
     * How far inside its stretch of reef a column lies, in blocks: how far the stretch's noise, {@code patches} here,
     * stands above its edge, over how fast it changes. {@code gradient} is scratch.
     */
    private double stretchDepth(final double x, final double z, final double patches, final double[] gradient) {
        Noise.simplex(seed + SALT + 1, x / REEF_STRETCH, z / REEF_STRETCH, gradient);
        final double broadX = gradient[0] / REEF_STRETCH;
        final double broadZ = gradient[1] / REEF_STRETCH;
        Noise.simplex(seed + SALT + 2, x / 90.0, z / 90.0, gradient);
        final double change = Math.hypot(broadX + 0.3 * gradient[0] / 90.0, broadZ + 0.3 * gradient[1] / 90.0);

        return (patches + STRETCH_FADE) / Math.max(1e-6, change);
    }

    /** The level of a reef's flat behind its crest, wandering between REEF_TOP and FLAT_DROP under it. */
    private double flat(final double x, final double z) {
        return REEF_TOP - FLAT_DROP * (0.5 + 0.5 * Noise.simplex(seed + SALT + 5, x / 34.0, z / 34.0));
    }

    /**
     * Spur-and-groove, in [-1, 1]: one on a spur and minus one in a groove, the spurs running straight down the slope
     * whose seaward direction is given. Worked out for fixed headings and blended between the nearest two, so the
     * pattern turns with the coast without being sheared.
     */
    private double spurs(final double x, final double z, final double seaX, final double seaZ) {
        final double turn = Math.atan2(seaZ, seaX) / Math.PI;
        final double heading = (turn - Math.floor(turn)) * SPUR_HEADINGS;
        final int first = (int) heading % SPUR_HEADINGS;
        final double blend = Noise.smoothstep(0.3, 0.7, heading - Math.floor(heading));
        if (blend <= 0.0) return spurs(first, x, z);
        if (blend >= 1.0) return spurs((first + 1) % SPUR_HEADINGS, x, z);

        return Noise.lerp(spurs(first, x, z), spurs((first + 1) % SPUR_HEADINGS, x, z), blend);
    }

    /** How far spur-and-groove scores a fore-reef, in [0, 1], at a distance beyond the reef's front. */
    private static double spurFade(final double beyond) {
        return 1.0 - Noise.smoothstep(0.5 * SPUR_DOWN, SPUR_DOWN, beyond);
    }

    private double spurs(final int heading, final double x, final double z) {
        final double down = x * headingCos[heading] + z * headingSin[heading];
        final double along = z * headingCos[heading] - x * headingSin[heading];
        final double wobble = 3.0 * Noise.simplex(seed + SALT + 10, along / 30.0, down / 70.0);
        final double wave = Math.cos(2.0 * Math.PI * (along + wobble) / SPUR_SPACING);

        // Spurs are broad and the grooves between them narrow.
        return 2.0 * Noise.smoothstep(-0.7, 0.3, wave) - 1.0;
    }

    /**
     * How far a column lies in a pass through a barrier reef, in [0, 1]: channels winding out across the reef, the
     * seaward direction given, from sites on a grid of cells. Each flares where it opens into the lagoon and the sea,
     * and its sides slope down to its floor.
     */
    private double passes(final double x, final double z, final double seaX, final double seaZ) {
        final int cellX = Noise.floor(x / PASS_CELL);
        final int cellZ = Noise.floor(z / PASS_CELL);
        final double wander = PASS_WANDER * Noise.simplex(seed + SALT + 48, x / 45.0, z / 45.0)
                + 0.4 * PASS_WANDER * Noise.simplex(seed + SALT + 49, x / 14.0, z / 14.0);
        double pass = 0.0;

        for (int j = cellZ - 1; j <= cellZ + 1; j++) {
            for (int i = cellX - 1; i <= cellX + 1; i++) {
                if (Noise.hash01(seed + SALT + 11, i, j) >= PASS_SHARE) continue;

                final double dx = x - (i + Noise.hash01(seed + SALT + 12, i, j)) * PASS_CELL;
                final double dz = z - (j + Noise.hash01(seed + SALT + 13, i, j)) * PASS_CELL;
                final double across = Math.abs(dx * seaX + dz * seaZ);
                final double along = Math.abs(dz * seaX - dx * seaZ + wander);
                final double width = Noise.lerp(PASS_HALF_MIN, PASS_HALF_MAX, Noise.hash01(seed + SALT + 14, i, j))
                        * (1.0 + PASS_FLARE * Noise.smoothstep(0.25 * PASS_LENGTH, PASS_LENGTH, across));
                if (across >= PASS_LENGTH || along >= width + PASS_SIDE) continue;

                pass = Math.max(pass, (1.0 - Noise.smoothstep(0.2 * width, width + PASS_SIDE, along))
                        * (1.0 - Noise.smoothstep(PASS_LENGTH - 15.0, PASS_LENGTH, across)));
            }
        }

        return pass;
    }

    /**
     * Patch reefs standing up from a lagoon's floor, as the height of the one here, or negative infinity: knolls,
     * round or drawn out, with steep sides and lobed, uneven edges, at most one to a cell, some reaching up near the
     * reef's top and some well under it. Adds to the column's reef.
     */
    private double bommies(final double x, final double z, final double base, final Terrain.Column out) {
        final int cellX = Noise.floor(x / BOMMIE_CELL);
        final int cellZ = Noise.floor(z / BOMMIE_CELL);
        double ragged = Double.NaN;
        double top = Double.NEGATIVE_INFINITY;

        for (int j = cellZ - 1; j <= cellZ + 1; j++) {
            for (int i = cellX - 1; i <= cellX + 1; i++) {
                if (Noise.hash01(seed + SALT + 15, i, j) >= BOMMIE_SHARE) continue;

                final double dx = x - (i + 0.1 + 0.8 * Noise.hash01(seed + SALT + 16, i, j)) * BOMMIE_CELL;
                final double dz = z - (j + 0.1 + 0.8 * Noise.hash01(seed + SALT + 17, i, j)) * BOMMIE_CELL;
                final double size = Noise.hash01(seed + SALT + 18, i, j);
                final double radius = Noise.lerp(BOMMIE_RADIUS_MIN, BOMMIE_RADIUS_MAX, size);
                final double stretch = Noise.lerp(1.0, BOMMIE_STRETCH, Noise.hash01(seed + SALT + 57, i, j));
                final double reach = (radius + 12.0) * stretch;
                if (dx * dx + dz * dz > reach * reach) continue;

                final double turn = Math.PI * Noise.hash01(seed + SALT + 56, i, j);
                final double length = (dx * Math.cos(turn) + dz * Math.sin(turn)) / stretch;
                final double breadth = dz * Math.cos(turn) - dx * Math.sin(turn);
                if (Double.isNaN(ragged)) {
                    ragged = 1.3 * Noise.simplex(seed + SALT + 20, x / 15.0, z / 15.0)
                            + 0.5 * Noise.simplex(seed + SALT + 58, x / 5.0, z / 5.0);
                }

                final double distance = Math.sqrt(length * length + breadth * breadth) + ragged;
                if (distance > radius + 10.0) continue;

                // Below its shoulder a knoll's side steepens, so in a deep lagoon it stands as a pinnacle.
                final double sunk = Noise.hash01(seed + SALT + 19, i, j);
                final double crown = BOMMIE_TOP - BOMMIE_DEEPEST * sunk * sunk;
                final double inside = Math.min(1.0, distance / radius);
                final double side = Math.max(0.0, distance - radius);
                final double fall = side * BOMMIE_SLOPE + Math.max(0.0, side - 4.0) * 2.5;
                top = Math.max(top, crown - 0.6 * inside * inside - fall);
            }
        }

        if (top <= base) return Double.NEGATIVE_INFINITY;

        final double share = out.lagoon;
        out.reef = Math.max(out.reef, share * Noise.smoothstep(0.0, 1.0, top - base));
        return base + share * (top - base);
    }

    /**
     * An atoll on a young seamount: a ring of reef round a lagoon, with passes through it and its outer wall falling
     * to the mount's flank. Returns the height the ring and its wall raise the floor to here, or negative infinity
     * inside the lagoon, and leaves in the column's {@code seaFloor} the floor as given, or as the lagoon or a pass
     * has it.
     * Sets the column's reef and lagoon.
     */
    private double atoll(final Atoll atoll, final Seamount mount, final double wx, final double wz,
                         final double base, final Terrain.Column out) {
        out.seaFloor = base;
        final double dx = wx - mount.x();
        final double dz = wz - mount.z();
        final double reach = mount.radius() * Seamount.REACH;
        if (Math.abs(dx) >= reach || Math.abs(dz) >= reach) return Double.NEGATIVE_INFINITY;

        final double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance >= reach) return Double.NEGATIVE_INFINITY;

        // 1. The ring: its radius swells along the mount's three rift zones and wanders, and its width wanders too.
        final int key = atoll.key();
        final double weight = atoll.weight();
        final double ux = distance > 1e-6 ? dx / distance : 1.0;
        final double uz = distance > 1e-6 ? dz / distance : 0.0;
        final double sin3 = uz * (3.0 - 4.0 * uz * uz);
        final double cos3 = ux * (4.0 * ux * ux - 3.0);
        final double lobes = 0.07 * (sin3 * atoll.phaseCos() + cos3 * atoll.phaseSin())
                + 0.1 * Noise.fbm(key, ux * 1.4, uz * 1.4, 2, 0.5);
        final double ring = ATOLL_RING * mount.radius() * (1.0 + lobes);
        final double halfWidth = Noise.lerp(ATOLL_HALF_MIN, ATOLL_HALF_MAX,
                0.5 + 0.5 * Noise.simplex(key + 1, ux * 2.2, uz * 2.2));
        final double past = distance - ring;
        final double deep = atoll.deep();

        // 2. One to three passes through it, each running on down the outer wall as a groove.
        double pass = 0.0;
        final double[] passCos = atoll.passCos();
        final double[] passSin = atoll.passSin();
        for (int p = 0; p < passCos.length; p++) {
            final double chord = Math.hypot(ux - passCos[p], uz - passSin[p]) * ring;
            pass = Math.max(pass, 1.0 - Noise.smoothstep(ATOLL_PASS - 2.0, ATOLL_PASS + 2.0, chord));
        }

        // 3. Inside the ring: the lagoon's floor, dished a little toward the middle and rising up the ring's back.
        if (past < -halfWidth) {
            final double inside = distance / Math.max(1.0, ring - halfWidth);
            final double floor = -deep - 2.0 * (1.0 - inside * inside);
            final double back = REEF_TOP - (-past - halfWidth) * ATOLL_BACK;
            out.seaFloor = Noise.lerp(base, Noise.lerp(Math.max(floor, back), floor, pass), weight);
            out.reef = Math.max(out.reef, weight * (1.0 - pass) * (1.0 - Noise.smoothstep(2.0, 6.0, REEF_TOP - back)));
            out.lagoon = Math.max(out.lagoon, weight);
            return Double.NEGATIVE_INFINITY;
        }

        // 4. The ring, and beyond it the wall down to the flank, scored by spur-and-groove outside the passes; a pass
        // carries the lagoon's floor out through it.
        double outer = halfWidth;
        if (past > halfWidth - 4.0 && past < halfWidth + SPUR_DOWN && pass < 1.0) {
            final double wave = Math.cos(atoll.spurs() * Math.atan2(uz, ux)
                    + 2.5 * Noise.simplex(key + 2, ux * 6.0, uz * 6.0));
            outer += (1.0 - pass) * spurFade(past - halfWidth) * SPUR_REACH
                    * (2.0 * Noise.smoothstep(-0.7, 0.3, wave) - 1.0);
        }

        // A pass is dug down to its channel through the summit, as the lagoon is, and comes up out of it again a
        // little way down the wall.
        final double rim = past <= outer ? REEF_TOP : REEF_TOP - (past - outer) * ATOLL_WALL;
        final double channel = past <= outer ? -deep : -deep - (past - outer) * ATOLL_WALL;
        final double surface = Noise.lerp(rim, Math.min(rim, channel), pass);
        final double dug = 1.0 - Noise.smoothstep(outer, outer + 12.0, past);
        out.seaFloor = Noise.lerp(base, Math.min(base, channel), weight * pass * dug);
        out.reef = Math.max(out.reef, weight * (1.0 - pass) * Noise.smoothstep(-0.6, 0.2, rim - base)
                * (1.0 - Noise.smoothstep(4.0, 14.0, REEF_TOP - rim)));
        out.lagoon = Math.max(out.lagoon, weight * pass * (1.0 - Noise.smoothstep(halfWidth, halfWidth + 8.0, past)));

        return out.seaFloor + weight * Math.max(0.0, surface - out.seaFloor);
    }

    /**
     * A guyot's top kept level and its edge stepped down in a terrace or two, as the waves left it before it sank
     * (Great Meteor seamount), over the band just under the top. Only the mount's own smooth height is levelled and
     * stepped; the small relief of the floor on it stays.
     */
    private double guyot(final Seamount mount, final double wx, final double wz, final double macro,
                         final double base) {
        final double dx = wx - mount.x();
        final double dz = wz - mount.z();
        final double reach = mount.radius() * (mount.plateau() + 0.5);
        if (dx * dx + dz * dz >= reach * reach) return base;

        final double below = mount.top() - macro;
        if (below >= GUYOT_BAND + GUYOT_STEP) return base;

        final double band = 1.0 - Noise.smoothstep(GUYOT_BAND, GUYOT_BAND + GUYOT_STEP, below);
        return base + band * (below - Noise.step(below, GUYOT_STEP, 0.25));
    }

    /** How far a column lies in rocky ground, in [0, 1]: patches across the shelves of cooler seas. */
    private double rockPatch(final double x, final double z, final double depth) {
        final double shelf = Noise.smoothstep(2.0, 5.0, depth) * (1.0 - Noise.smoothstep(34.0, 42.0, depth));
        if (shelf <= 0.0) return 0.0;

        final double patch = Noise.simplex(seed + SALT + 21, x / ROCK_PATCHES, z / ROCK_PATCHES)
                + 0.25 * Noise.simplex(seed + SALT + 22, x / 110.0, z / 110.0);
        return shelf * Noise.smoothstep(0.1, 0.3, patch);
    }

    /**
     * How high rocky ground stands above the floor (California's rocky reefs): in some regions the edges of tilted
     * beds, each a long ridge rising gently up its dip slope in ledges to a steep scarp, broken along its length,
     * the beds' strike and spacing changing from one region to the next; in others rounded knolls of harder rock;
     * and boulders on and round them. Nothing stands higher than ROCK_ROOM of {@code headroom}, the water over the
     * map's floor that raised forms may fill. Sets the column's seaRock, high on the exposed rock.
     */
    private double rocks(final double x, final double z, final double rocky, final double headroom,
                         final Terrain.Column out) {
        // 1. Bedded ridges or knolls, by region, and how near the column is to either.
        final double bedded = Noise.smoothstep(-0.25, 0.25, Noise.simplex(seed + SALT + 23, x / 1100.0, z / 1100.0));
        final double tall = Math.max(0.0, Math.min(ROCK_HEIGHT * (0.4 + 0.6 * rocky), ROCK_ROOM * headroom));
        double beds = 0.0;
        double nearBeds = 0.0;
        if (bedded > 0.0) {
            final double bend = 25.0 * Noise.simplex(seed + SALT + 24, x / 300.0, z / 300.0);
            final double strike = Noise.simplex(seed + SALT + 59, x / STRIKE_REGIONS, z / STRIKE_REGIONS, out.seaShare);
            final double turn = (BED_STRIKES - 1) * Noise.smoothstep(-STRIKE_SPREAD, STRIKE_SPREAD, strike);
            final int first = Math.min(BED_STRIKES - 2, (int) turn);
            final double part = turn - first;

            // One strike's beds end short of the seam beyond which the next one's begin, so ridges of two strikes
            // never stand together. The seam wanders and each bed ends its own way short of it, so the two sets do
            // not meet along it in a row of chevrons. Both are measured in blocks, from how fast the strike turns.
            final double through = Noise.clamp((strike + STRIKE_SPREAD) / (2.0 * STRIKE_SPREAD), 0.0, 1.0);
            final double rate = (BED_STRIKES - 1) * 3.0 * through * (1.0 - through) / STRIKE_SPREAD
                    * Math.hypot(out.seaShare[0], out.seaShare[1]) / STRIKE_REGIONS;
            final double blocks = 1.0 / Math.max(1e-4, rate);
            double seam = (part - 0.5) * blocks;
            final double wander = (1.0 - Noise.smoothstep(0.2, 0.4, Math.abs(part - 0.5)))
                    * Math.min(SEAM_WANDER, 0.3 * blocks);
            if (wander > 0.0) {
                seam += wander * Noise.simplex(seed + SALT + 65, x / 90.0, z / 90.0);
            }

            final double share = beds(first, x, z, bend, -seam) + beds(first + 1, x, z, bend, seam);
            beds = Noise.step(tall * share, ROCK_LEDGE, 0.2);
            nearBeds = Noise.smoothstep(0.05, 0.4, share);
        }

        double knolls = 0.0;
        double nearKnolls = 0.0;
        if (bedded < 1.0) {
            final double mass = Noise.fbm(seed + SALT + 26, x / 75.0, z / 75.0, 3, 0.45);
            knolls = tall * Noise.smoothstep(0.15, 0.85, mass);
            nearKnolls = Noise.smoothstep(0.05, 0.25, mass);
        }

        // Bare rock is rough at the scale of a block or two.
        double rise = Noise.lerp(knolls, beds, bedded);
        final double near = Noise.lerp(nearKnolls, nearBeds, bedded);
        if (rise > 0.0) {
            rise = Math.max(0.0, rise + Noise.smoothstep(0.5, 2.5, rise) * 0.7
                    * Noise.simplex(seed + SALT + 61, x / 4.0, z / 4.0));
        }

        // 2. A boulder, at most one to a cell, kept inside it, on or beside the rock.
        final int i = Noise.floor(x / BOULDER_CELL);
        final int j = Noise.floor(z / BOULDER_CELL);
        if (near > 0.0 && Noise.hash01(seed + SALT + 27, i, j) < BOULDER_SHARE) {
            final double dx = x - (i + 0.3 + 0.4 * Noise.hash01(seed + SALT + 28, i, j)) * BOULDER_CELL;
            final double dz = z - (j + 0.3 + 0.4 * Noise.hash01(seed + SALT + 29, i, j)) * BOULDER_CELL;
            final double radius = 1.3 + 1.7 * Noise.hash01(seed + SALT + 30, i, j);
            final double reach = (dx * dx + dz * dz) / (radius * radius);
            if (reach < 1.0) {
                rise = Math.max(rise, near * (1.0 + 1.5 * Noise.hash01(seed + SALT + 31, i, j)) * (1.0 - reach));
            }
        }

        out.seaRock = rocky * Noise.smoothstep(0.5, 2.0, rise);
        return rocky * rise;
    }

    /**
     * The edges of tilted beds striking along one of the strikes, as a share of the height they stand to, in [0, 1]:
     * each rises up its dip slope to a scarp, some beds standing higher than others, their spacing wandering and
     * each broken along its length. {@code room} is how many blocks the column lies on this strike's side of the
     * seam where it gives way to another; each bed ends its own way short of it.
     */
    private double beds(final int strike, final double x, final double z, final double bend, final double room) {
        if (room <= SEAM_GAP_MIN) return 0.0;

        final double along = x * strikeCos[strike] + z * strikeSin[strike];
        final double across = z * strikeCos[strike] - x * strikeSin[strike] + bend;
        final double phase = across / bedSpacing[strike]
                + 0.3 * Noise.simplex(seed + SALT + 63, along / 260.0, across / 180.0);
        final double bed = Math.floor(phase);
        final double place = phase - bed;
        final double scarp = place < 0.78
                ? Noise.smoothstep(0.0, 1.0, place / 0.78)
                : Noise.smoothstep(0.0, 1.0, (1.0 - place) / 0.22);
        final double broken = Noise.smoothstep(-0.15, 0.3,
                Noise.simplex(seed + SALT + 25, along / 150.0, across / 60.0));
        final double standing = 0.5 + 0.5 * Noise.hash01(seed + SALT + 64, (int) bed, strike);
        final double gap = Noise.lerp(SEAM_GAP_MIN, SEAM_GAP_MAX, Noise.hash01(seed + SALT + 66, (int) bed, strike));

        return scarp * broken * standing * Noise.smoothstep(gap, gap + SEAM_EDGE, room);
    }

    /**
     * Sand waves on open sandy shelves, as how far they move the floor up or down: long crests across the world's
     * current, which bends slowly from place to place, each rising gently up-current and falling steeply down it,
     * coming and going along its length, and standing taller on deeper floors.
     */
    private double sandWaves(final double x, final double z, final double depth) {
        final double field = Noise.smoothstep(-0.05, 0.3, Noise.simplex(seed + SALT + 32, x / 650.0, z / 650.0))
                * Noise.smoothstep(5.0, 8.0, depth) * (1.0 - Noise.smoothstep(26.0, 32.0, depth));
        if (field <= 0.0) return 0.0;

        final double bend = 70.0 * Noise.simplex(seed + SALT + 33, x / 800.0, z / 800.0);
        final double along = x * currentCos + z * currentSin + bend;
        final double across = z * currentCos - x * currentSin;
        final double phase = along / SAND_SPACING;
        final double place = phase - Math.floor(phase);
        final double profile = place < 0.75
                ? Noise.smoothstep(0.0, 1.0, place / 0.75)
                : Noise.smoothstep(0.0, 1.0, (1.0 - place) / 0.25);
        final double length = 0.55 + 0.45 * Noise.simplex(seed + SALT + 34, across / 80.0, along / 240.0);
        final double height = Noise.lerp(SAND_HEIGHT, SAND_TALL, Noise.smoothstep(SAND_SHALLOW, SAND_DEEP, depth));

        return field * height * (profile - 0.5) * length;
    }

    /** The abyss's own fine hills, as how far they move the floor: ridges drawn out along the world's grain. */
    private double abyssalHills(final double x, final double z, final double depth) {
        final double weight = Noise.smoothstep(ABYSS * abyss, 0.72 * abyss, depth)
                * (1.0 - Noise.smoothstep(1.03 * abyss, 1.12 * abyss, depth));
        if (weight <= 0.0) return 0.0;

        final double bend = 40.0 * Noise.simplex(seed + SALT + 35, x / 600.0, z / 600.0);
        final double along = x * grainCos + z * grainSin;
        final double across = z * grainCos - x * grainSin + bend;
        final double ridge = Noise.ridged(seed + SALT + 36, along / HILL_ALONG, across / HILL_ACROSS, 2, 0.5);

        return weight * HILL_HEIGHT * Noise.clamp(2.5 * (ridge - 0.45), -1.0, 1.0);
    }

    /** How far a pockmark sinks the floor, as a negative number: a round dip where gas once seeped out. */
    private double pockmark(final double x, final double z) {
        final int i = Noise.floor(x / POCK_CELL);
        final int j = Noise.floor(z / POCK_CELL);
        if (Noise.hash01(seed + SALT + 37, i, j) >= POCK_SHARE) return 0.0;

        final double radius = Noise.lerp(6.0, 15.0, Noise.hash01(seed + SALT + 38, i, j));
        final double dx = x - (i * POCK_CELL + 16.0 + (POCK_CELL - 32.0) * Noise.hash01(seed + SALT + 39, i, j));
        final double dz = z - (j * POCK_CELL + 16.0 + (POCK_CELL - 32.0) * Noise.hash01(seed + SALT + 40, i, j));
        final double reach = (dx * dx + dz * dz) / (radius * radius);
        if (reach >= 1.0) return 0.0;

        final double dip = 1.0 - reach;
        return -(1.0 + 2.0 * Noise.hash01(seed + SALT + 41, i, j)) * dip * dip;
    }

    /**
     * The vent field round a column, as the height its mound and chimneys raise the floor to, or negative infinity:
     * a low mound and on it chimneys standing straight up, a block or two across. Sets the column's vent and
     * chimney.
     */
    private double vents(final double x, final double z, final double base, final Terrain.Column out) {
        final int i = Noise.floor((x - ventX) / VENT_CELL) - ventI;
        final int j = Noise.floor((z - ventZ) / VENT_CELL) - ventJ;
        if (i < 0 || j < 0 || i >= ventCells || j >= ventCells) return Double.NEGATIVE_INFINITY;

        final Field field = ventFields[j * ventCells + i];
        if (field == null) return Double.NEGATIVE_INFINITY;

        final double dx = x - field.x();
        final double dz = z - field.z();
        final double radius = field.radius();
        final double reach = radius + 4.5;
        if (dx * dx + dz * dz >= reach * reach) return Double.NEGATIVE_INFINITY;

        // 1. The mound, its edge made ragged.
        final double distance = Math.sqrt(dx * dx + dz * dz) + 2.0 * Noise.simplex(seed + SALT + 55, x / 9.0, z / 9.0);
        final double mound = base + field.mound() * Noise.smoothstep(0.0, 1.0, 1.0 - distance / radius);
        out.vent = 1.0 - Noise.smoothstep(0.55 * radius, radius + 2.0, distance);

        // 2. The chimneys, with domed tops.
        double top = mound;
        for (final Chimney chimney : field.chimneys()) {
            final double cx = x - chimney.x();
            final double cz = z - chimney.z();
            final double width = chimney.radius();
            final double near = (cx * cx + cz * cz) / (width * width);
            if (near < 1.0) {
                out.chimney = true;
                top = Math.max(top, mound + chimney.height() * (1.0 - 0.3 * near));
            }
        }

        return top;
    }

    /** The blue hole whose rim or shaft a column lies in, or null. */
    private BlueHole blueHole(final double x, final double z) {
        final int i = Noise.floor((x - blueX) / BLUE_CELL) - blueI;
        final int j = Noise.floor((z - blueZ) / BLUE_CELL) - blueJ;
        if (i < 0 || j < 0 || i >= blueCells || j >= blueCells) return null;

        final BlueHole hole = blueHoles[j * blueCells + i];
        if (hole == null) return null;

        final double dx = x - hole.x();
        final double dz = z - hole.z();
        final double reach = hole.radius() + BLUE_RIM + 4.0;
        return dx * dx + dz * dz < reach * reach ? hole : null;
    }

    /** Distance from a blue hole's middle, made ragged so its mouth is not a compass circle. */
    private double blueDistance(final BlueHole hole, final double x, final double z) {
        return Math.hypot(x - hole.x(), z - hole.z()) + 1.2 * Noise.simplex(seed + SALT + 47, x / 8.0, z / 8.0);
    }

    /**
     * The rim of reef round a blue hole's mouth, as the height it raises the floor to: a lip at most BLUE_LIP above
     * the floor round it. Adds to the column's reef.
     */
    private double blueRim(final BlueHole hole, final double distance, final double base,
                           final Terrain.Column out) {
        final double radius = hole.radius();
        final double lip = Math.min(REEF_TOP, base + BLUE_LIP);
        final double rim = lip - Math.max(0.0, distance - radius - 1.5) * 0.8;
        final double share = 1.0 - Noise.smoothstep(radius + BLUE_RIM - 2.0, radius + BLUE_RIM + 2.0, distance);
        if (rim <= base || share <= 0.0) return Double.NEGATIVE_INFINITY;

        out.reef = Math.max(out.reef, share * Noise.smoothstep(radius - 1.0, radius, distance));
        return base + share * (rim - base);
    }

    /**
     * The shaft of a blue hole, as the height of its floor here, or positive infinity outside its mouth: walls
     * straight down to a ledge a third of the way, then on down to a floor dished toward the middle. Sets the
     * column's blueHole.
     */
    private double blueShaft(final BlueHole hole, final double distance, final Terrain.Column out) {
        final double radius = hole.radius();
        out.blueHole = 1.0 - Noise.smoothstep(radius - 1.0, radius + 1.0, distance);
        if (distance >= radius) return Double.POSITIVE_INFINITY;

        final double shaft = radius - BLUE_LEDGE;
        if (distance >= shaft) return hole.ledge() - 0.4 * (radius - distance);

        final double middle = distance / shaft;
        return hole.floor() + 3.0 * middle * middle;
    }

    /**
     * The floor of a canyon at a point of the map's plane, sharpened, or positive infinity off every canyon: the
     * map's parabola, cut for the first time along the part run on toward the shore, a narrow gorge along the floor
     * that never goes below the canyon's foot, and the walls stepped in terraces. The walls rise to the higher of
     * the floor beside the canyon and the column's own {@code floor}, so the canyon meets the floor round it at its
     * edge, and where canyons or their segments overlap the deepest cut shows. Never higher than {@code floor}. Sets
     * the column's canyon.
     */
    private double canyon(final double wx, final double wz, final double floor, final Terrain.Column out) {
        final int cell = canyonCells.cell(wx, wz);
        if (cell < 0 || canyonCells.start[cell] == canyonCells.start[cell + 1]) return Double.POSITIVE_INFINITY;

        final double[] t = out.seaShare;
        double deepest = Double.POSITIVE_INFINITY;
        double tilt = Double.NaN;
        for (int n = canyonCells.start[cell]; n < canyonCells.start[cell + 1]; n++) {
            // 1. How far across this segment's canyon the column lies, as a share of its half-width.
            final int item = canyonCells.items[n];
            final CanyonPath canyon = canyons[item >>> CANYON_BITS];
            final int k = item & (CANYON_POINTS - 1);
            final double[] floors = canyon.floor();
            final double distance = segment(wx, wz, canyon.x()[k], canyon.z()[k], canyon.x()[k + 1],
                    canyon.z()[k + 1], t);
            final double share = t[0];
            final double halfWidth = Noise.lerp(canyon.halfWidth()[k], canyon.halfWidth()[k + 1], share);
            if (distance >= halfWidth) continue;

            // 2. The parabola from the floor along the axis up to the floor beside the canyon, and the gorge.
            final double across = distance / halfWidth;
            final double thalweg = Noise.lerp(floors[k], floors[k + 1], share);
            final double rim = Math.max(floor, Noise.lerp(canyon.rim()[k], canyon.rim()[k + 1], share));
            final double along = Noise.lerp(canyon.along()[k], canyon.along()[k + 1], share);
            final double relief = Math.max(0.0, rim - thalweg);
            final double foot = floors[floors.length - 1];
            double cut = Math.min(floor, thalweg + relief * across * across);

            final double blocks = across * halfWidth;
            if (blocks < GORGE_HALF) {
                final double gorge = Math.max(thalweg - GORGE_DEPTH * Noise.smoothstep(0.0, GORGE_HEAD, along), foot);
                cut = Math.min(cut, gorge + (thalweg - gorge) * Math.max(0.0, blocks - 1.0) / (GORGE_HALF - 1.0));
            }

            // 3. Terraces down the walls, their treads tilting a little along the canyon.
            final double walls = Noise.smoothstep(0.25, 0.4, across) * (1.0 - Noise.smoothstep(0.8, 0.97, across))
                    * Noise.smoothstep(6.0, 10.0, relief);
            if (walls > 0.0) {
                if (Double.isNaN(tilt)) {
                    tilt = 1.5 * Noise.simplex(seed + SALT + 60, wx / 60.0, wz / 60.0);
                }

                final double height = (cut - thalweg + tilt) / TERRACE;
                final double tread = Math.floor(height);
                final double stepped = thalweg - tilt + TERRACE * (tread + Noise.smoothstep(0.65, 1.0, height - tread));
                cut = Noise.lerp(cut, Math.min(cut, stepped), walls);
            }

            deepest = Math.min(deepest, cut);
            out.canyon = Math.max(out.canyon, 1.0 - Noise.smoothstep(0.75, 1.0, across));
        }

        return deepest;
    }

    /** Lists of item numbers by square cell of the world, built once. */
    private static final class Cells {
        private final double origin;
        private final double size;
        private final int count;
        final int[] start;
        final int[] items;

        /** Each box is {minX, minZ, maxX, maxZ, item}; an item is listed in every cell its box touches. */
        Cells(final double half, final double size, final int worldSize, final List<double[]> boxes) {
            this.origin = -half;
            this.size = size;
            this.count = (int) Math.ceil(worldSize / size);
            this.start = new int[count * count + 1];

            // 1. Count, then place.
            for (final double[] box : boxes) {
                forCells(box, cell -> start[cell + 1]++);
            }

            for (int cell = 0; cell < count * count; cell++) {
                start[cell + 1] += start[cell];
            }

            this.items = new int[start[count * count]];
            final int[] next = start.clone();
            for (final double[] box : boxes) {
                forCells(box, cell -> items[next[cell]++] = (int) box[4]);
            }
        }

        private void forCells(final double[] box, final IntConsumer action) {
            final int i0 = Math.max(0, Noise.floor((box[0] - origin) / size));
            final int j0 = Math.max(0, Noise.floor((box[1] - origin) / size));
            final int i1 = Math.min(count - 1, Noise.floor((box[2] - origin) / size));
            final int j1 = Math.min(count - 1, Noise.floor((box[3] - origin) / size));
            for (int j = j0; j <= j1; j++) {
                for (int i = i0; i <= i1; i++) {
                    action.accept(j * count + i);
                }
            }
        }

        /** The cell a point lies in, or -1 off the grid. */
        int cell(final double x, final double z) {
            final int i = Noise.floor((x - origin) / size);
            final int j = Noise.floor((z - origin) / size);
            if (i < 0 || j < 0 || i >= count || j >= count) return -1;

            return j * count + i;
        }
    }
}
