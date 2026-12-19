package com.terraforged.strathfall.world;

import com.terraforged.strathfall.world.ChunkPlan.Feature;
import com.terraforged.strathfall.world.ChunkPlan.Habitat;
import com.terraforged.strathfall.world.MacroMap.Volcano;
import com.terraforged.strathfall.world.Plant.Dryland;
import com.terraforged.strathfall.world.Plant.Niche;

import java.util.List;

/**
 * Turns terrain, climate and geology into a {@link ChunkPlan}. Materials and vegetation are decided per column
 * from continuous fields; nothing here knows about biomes.
 */
public final class Planner {
    private static final int BORDER = 1;
    private static final int WIDTH = ChunkPlan.SIZE + BORDER * 2;
    private static final int LATTICE_STEP = 4;
    private static final int LATTICE = ChunkPlan.SIZE / LATTICE_STEP + 1;
    private static final int SITE_SPACING = 5;
    private static final double MARGINAL_SHARE = 0.3;
    /** The sea freezes over below this temperature (deg C), and icebergs drift a little further. */
    static final double SEA_ICE_TEMPERATURE = -4.0;
    static final double ICEBERG_TEMPERATURE = -1.5;
    /** Icebergs only drift over water at least this deep. */
    static final int ICEBERG_KEEL = 6;
    /** Sea ice over a structure on the sea floor keeps its keel this far above the bed. */
    private static final int WRECK_ROOM = 14;
    /** Snow lies below this temperature, give or take the drifts it thins out in. */
    private static final double SNOW_LINE = -2.0;
    /** For snow, a slope facing squarely away from the sun is this many degrees colder than level ground. */
    private static final double SHADE_COOLING = 3.0;
    /** And one facing the sun this many degrees warmer. */
    private static final double SUN_WARMING = 1.2;
    /** This far below the snow line, in degrees, snow lies on ground as steep as it ever will. */
    private static final double DEEP_COLD = 6.0;
    /** How much steeper that is than the ground that goes bare at the snow line, for scree and for rock. */
    private static final double SCREE_CLING = 0.55;
    private static final double ROCK_CLING = 0.45;
    /** A river starts to freeze along its banks below this temperature. */
    private static final double RIVER_ICE_TEMPERATURE = 0.5;
    /** How far in from the bank, in blocks, a river is frozen one degree below that; it grows as the square. */
    private static final double SHORE_ICE = 0.5;
    /**
     * Cold open country is heath and scrub: below the first of these temperatures wherever woodland does not
     * close over it, fading out by the second.
     */
    private static final double SCRUB_COLD = 1.5;
    private static final double SCRUB_MILD = 4.0;
    /**
     * The colours cold open country turns the ground, which it does in swathes, by its kind. Red heath: russet,
     * ochre and olive. Fell: straw, dun and grey-green. Moor: moss green, olive and peat brown.
     */
    private static final int[][] HEATH_TINTS = {
            {0xa5492f, 0xc0892e, 0x7b7a36},
            {0xbfa15a, 0xa38a4b, 0x8a845c},
            {0x5d7a33, 0x77783a, 0x85683c},
    };
    /**
     * Warm dry open country: steppe from STEPPE_COOLEST degrees and no wetter than STEPPE_WETTEST, xeric scrub
     * from SCRUB_COOLEST and no wetter than SCRUB_WETTEST, savanna from SAVANNA_COOLEST and no wetter than
     * SAVANNA_WETTEST. The warmth they go by wanders by up to DRYLAND_WANDER degrees over regions about
     * DRYLAND_REGION blocks across.
     */
    private static final double STEPPE_COOLEST = 7.0;
    private static final double STEPPE_WETTEST = 0.4;
    private static final double SCRUB_COOLEST = 14.0;
    private static final double SCRUB_WETTEST = 0.3;
    private static final double SAVANNA_COOLEST = 18.0;
    private static final double SAVANNA_WETTEST = 0.5;
    private static final double DRYLAND_WANDER = 3.0;
    private static final double DRYLAND_REGION = 1400.0;
    /** Reeds grow no further from a river than where the waterside weight falls to this, about three blocks. */
    private static final double REED_WATERSIDE = 0.7;
    /**
     * Rapids break the surface of a river here and there where its water falls at least RAPIDS_FROM blocks per
     * block, about the steepest twelfth of it, and on up to RAPIDS_SHARE of the columns where it falls RAPIDS_FULL.
     * A stream has none at its source: they come in as it widens from RAPIDS_NARROWEST to RAPIDS_WIDE blocks of
     * half width, a stream's source being about 1.4.
     */
    private static final double RAPIDS_FROM = 0.15;
    private static final double RAPIDS_FULL = 0.35;
    private static final double RAPIDS_SHARE = 0.15;
    private static final double RAPIDS_NARROWEST = 1.5;
    private static final double RAPIDS_WIDE = 2.0;
    /** Xeric scrub is bare ground where a patchy noise runs above this, about half of it. */
    private static final double XERIC_BARE = 0.1;
    /** One kind of cold open country gives way to the next over about this many blocks. */
    private static final double HEATH_REGION = 1500.0;
    /** Share of the sites a tree takes inside a copse on a moor; between copses a moor is as bare as heath. */
    private static final double MOOR_COPSE = 0.22;
    /**
     * How much of its full growth open country carries: the ground cover of heath, fell, moor, tundra, steppe,
     * savanna and xeric scrub, and the thickets and copses of heath, fell and moor.
     */
    private static final double OPEN_GROWTH = 0.9;
    /** Share of the loose rock on steep ground that warm dry country goes without; nothing there hides the rest. */
    private static final double ARID_SCREE_LOSS = 0.15;
    /** Columns stand bare where a slow noise is above this; the lower it is, the less of a shelf has soil. */
    private static final double BARE_BASALT = -0.12;
    /**
     * Sand is ash through volcanic country as far out as this broad volcanic weight, give or take ASH_MIX, over
     * which ash and pale sand lie mixed in clumps.
     */
    private static final double ASH_EDGE = 0.24;
    /** A column's country is hot past this aridity, and cold below this temperature, for its weather and sounds. */
    private static final double ZONE_ARID = 0.4;
    private static final double ZONE_COLD = 4.0;
    private static final double ASH_MIX = 0.09;
    /** Sand of warm dry country gives way to rock and scree where the country is about this steep. */
    private static final double SAND_SLOPE = 0.24;
    /**
     * The rock of dry country starts to tongue into the country's own where a column is this far desert or
     * badlands, and is wholly its own from here.
     */
    private static final double DRY_ROCK_LEAST = 0.03;
    private static final double DRY_ROCK_WHOLE = 0.3;
    /**
     * The same for how far a column is warm dry country by its climate alone, so the mountains and steep valleys
     * of the desert are of its rock too, giving way to the country's own over the belt where the grass comes in.
     */
    private static final double ARID_ROCK_LEAST = 0.1;
    private static final double ARID_ROCK_WHOLE = 0.7;
    /** The crust of a salt flat cracks into polygons about this many blocks across. */
    private static final double SALT_POLYGON = 8.0;
    /** Rock lies thick on the last of a glacier, this many blocks up from its snout. */
    private static final double MORAINE_RUN = 70.0;
    /** Distance down a glacier from one dark band in its ice to the next. */
    private static final double OGIVE_SPACING = 9.0;
    /** Land this cold lies under permanent ice. */
    private static final double GLACIER_TEMPERATURE = -11.0;
    /** A river bank is this much wetter than the country behind it. */
    private static final double RIVER_MOISTURE = 0.3;
    /** Country with this much rain has some woodland over about half of it; wetter has more and drier less. */
    private static final double WOODLAND_RAIN = 0.55;
    /** How far a river spreads woodland in country wet enough to have it, as the same amount of extra rain would. */
    private static final double RIVERSIDE_WOODS = 0.05;
    /**
     * Trees thin out and stop where it is too cold for them, and height counts against them as well as cold: a
     * mountainside loses its trees well below the height at which lowland as cold would. On that scale, in
     * degrees, they are gone by TREE_LINE and at their full number and size TREE_LINE_BAND above it. ALPINE is
     * how many degrees the whole height of the world's relief counts for. The line wanders up and down by TREE_LINE_WANDER, and stands lower on shaded faces.
     */
    private static final double TREE_LINE = -9.5;
    private static final double TREE_LINE_BAND = 5.5;
    private static final double TREE_LINE_WANDER = 1.8;
    private static final double ALPINE = 9.0;
    /** Trees grow smaller with height: by this share of their size halfway up the world's relief and beyond. */
    private static final double HIGH_GROWTH_LOSS = 0.5;
    /** A tree at the edge of a forest grows to this share of the size one deep inside it can reach. */
    private static final double EDGE_GROWTH = 0.4;
    /** The colour a swamp turns its grass. */
    private static final int SWAMP_TINT = 0x56702c;
    /** The colour marsh turns its grass, and how cold it has to be for a marsh to belong to the tundra. */
    private static final int MARSH_TINT = 0x71852f;
    private static final double MARSH_TUNDRA = 3.0;
    /** A marsh's pools start to freeze over below this temperature, some before others. */
    private static final double POOL_ICE_TEMPERATURE = 1.0;
    /** Swamp trees root in water no deeper than this many blocks. */
    private static final int SWAMP_ROOTING = 2;
    /** Share of the sites on a swamp's ground that a tree takes where its trees stand thickest. */
    private static final double SWAMP_TREES = 0.11;

    /** Salt of the sea floor's materials and life: clear of the offsets {@link Seas} itself uses. */
    private static final int SEA_SALT = Seas.SALT + 100;
    /**
     * The warmth the sea floor's materials and life go by wanders this many degrees either way through patches a few
     * dozen blocks across, so the kinds of floor of neighbouring climates mix in tongues.
     */
    private static final double SEA_WANDER = 3.0;
    /** White sand from this warmth, gravel and pebbles below COLD_FLOOR, and between them sand with moss on it. */
    private static final double WARM_FLOOR = 21.0;
    private static final double COLD_FLOOR = 4.0;
    /** The abyss's ooze is pale and limy where the water is warmer than this, and ocean clay where colder. */
    private static final double OOZE_WARMTH = 12.0;
    /**
     * The shelf's sand and gravel go to clay over its edge, about SHELF_EDGE deep; the abyss starts at
     * {@link Seas#ABYSS} of the ocean's depth, and a trench's floor TRENCH below the ocean's depth.
     */
    private static final double SHELF_EDGE = 22.0;
    private static final double TRENCH = 4.0;
    /**
     * A trench's floor starts TRENCH to TRENCH + TRENCH_FRAY deeper than OceanDepth, in clumps, so it meets the abyss
     * in tongues.
     */
    private static final double TRENCH_FRAY = 5.0;
    /** The water off a beach lies on the beach's own sand to about SHORE_WASH blocks deep, varying in clumps. */
    private static final int SHORE_WASH = 2;
    /**
     * Volcanic ash gives way to a reef's and a lagoon's coral sand: their weights raise the volcanic weight ash needs
     * by ASH_CORAL times as much.
     */
    private static final double ASH_CORAL = 1.0;
    /**
     * Bare rock on any floor steeper than SEA_CLIFF, and on a canyon's steeper than CANYON_WALL; rubble at the foot
     * of a rise of RUBBLE_RISE blocks round it.
     */
    private static final double SEA_CLIFF = 1.6;
    private static final double CANYON_WALL = 1.0;
    private static final double RUBBLE_RISE = 3.0;
    /**
     * A chimney is its rock this far down from its top, past the foot of the tallest chimney on its mound, so it is
     * that rock all the way down. Its top glows.
     */
    private static final int CHIMNEY_ROCK = 20;
    /** Cracks glowing through a vent field's gravel run about CRACK_SPACING apart and widen toward its middle. */
    private static final double CRACK_SPACING = 13.0;
    private static final double CRACK_WIDTH = 0.1;
    /**
     * A blue hole's floor, deeper than HOLE_FLOOR, is black mud where nothing lives; its walls and ledge above are
     * bare rock, and so is any column of it, or of its rim, standing more than HOLE_STEP over a neighbour.
     */
    private static final double HOLE_FLOOR = 30.0;
    private static final double HOLE_STEP = 1.5;
    /**
     * Coral grows in colonies about COLONY blocks across, each of one colour, block and growth alike, with sand
     * between some of them up to COLONY_GAP either side of where they meet. A colony's size is its share of the
     * floor round it, from COLONY_SMALLEST to COLONY_LARGEST of the others'. SAND_COLONIES of them are sand. Of the
     * rest on a reef's flat and crest LIVE_FLAT are alive, and of those LIVE_DEEP down the fore-reef, where more are
     * dead; growths stand on LIVE_COVER of a live colony's blocks and DEAD_COVER of a dead one's. A colony's colour is
     * one of REEF_HUES neighbouring hues of its palette, which ones drifting across the reef over about HUE_REGION
     * blocks, so each stretch of reef has colours of its own.
     */
    private static final double COLONY = 6.0;
    private static final double COLONY_GAP = 0.4;
    private static final double COLONY_SMALLEST = 0.65;
    private static final double COLONY_LARGEST = 1.35;
    private static final double SAND_COLONIES = 0.05;
    private static final int REEF_HUES = 4;
    private static final double HUE_REGION = 90.0;
    private static final double LIVE_FLAT = 0.88;
    private static final double LIVE_DEEP = 0.4;
    private static final double LIVE_COVER = 0.9;
    private static final double DEAD_COVER = 0.45;
    /** A warm reef's colonies in all the colours vanilla's tropical reefs have, round the hues. */
    private static final Soil[] REEF_BLOCKS = {Soil.CORAL_RED, Soil.CORAL_ORANGE, Soil.CORAL_YELLOW, Soil.CORAL_LIME,
            Soil.CORAL_GREEN, Soil.CORAL_CYAN, Soil.CORAL_BLUE, Soil.CORAL_VIOLET, Soil.CORAL_PURPLE, Soil.CORAL_PINK,
            Soil.CORAL_WHITE};
    /** A reef in water barely warm enough for it, and coral in temperate water, in vanilla's temperate colours. */
    private static final Soil[] COOL_BLOCKS = {Soil.CORAL_YELLOW, Soil.CORAL_LIME, Soil.CORAL_GREEN, Soil.CORAL_CYAN,
            Soil.CORAL_WHITE};
    /** Reefs are in their full colours from this warmth. */
    private static final double TROPICAL = 23.5;
    /**
     * Seagrass meadows grow on sand from MEADOW_SHALLOWEST to MEADOW_DEEPEST deep, in water warmer than
     * MEADOW_COLDEST, in patches about MEADOW_PATCHES across; inside one it stands on MEADOW_LEAST to MEADOW_MOST of
     * the floor, thinning toward the edges.
     */
    private static final double MEADOW_SHALLOWEST = 2.0;
    private static final double MEADOW_DEEPEST = 14.0;
    private static final double MEADOW_COLDEST = 10.0;
    private static final double MEADOW_PATCHES = 48.0;
    private static final double MEADOW_LEAST = 0.4;
    private static final double MEADOW_MOST = 0.8;
    /**
     * Kelp forests stand in water KELP_COLDEST to KELP_WARMEST degrees, and never where the water itself, its
     * wandering aside, is {@link Seas#REEF_COOLEST} or warmer, where reefs begin. They stand KELP_SHALLOWEST to
     * KELP_DEEPEST deep, in forests about KELP_FORESTS across, further over rocky reefs; inside one, kelp stands on
     * KELP_LEAST to KELP_MOST of the floor. Its fronds end KELP_GAP blocks or more under the surface, or under the
     * ice, and a share KELP_YOUNG of it is young and shorter. Below KELP_COLD degrees it is the cold kind. Urchins
     * graze clearings in the forests, barrens about URCHIN_BARRENS across.
     */
    private static final double KELP_COLDEST = 3.0;
    private static final double KELP_WARMEST = 18.0;
    private static final double KELP_COLD = 9.0;
    private static final double KELP_SHALLOWEST = 6.0;
    private static final double KELP_DEEPEST = 40.0;
    private static final double KELP_FORESTS = 170.0;
    private static final double KELP_LEAST = 0.3;
    private static final double KELP_MOST = 0.6;
    private static final int KELP_GAP = 1;
    private static final double KELP_YOUNG = 0.2;
    private static final double URCHIN_BARRENS = 70.0;
    /**
     * Sea deeper than OPEN_SEA is the open ocean, with its own beasts and music; it is warm sea from
     * {@link Seas#REEF_COOLEST} degrees, where coral begins.
     */
    private static final int OPEN_SEA = 28;
    /**
     * The sea's prefabs: coral in vanilla's tropical colours in warm sea, in its temperate colours from
     * TEMPERATE_SEA, and in its cold ones below. Each kind stands where the water over it reaches SEA_HEADROOM blocks
     * above its tallest prefab. Wide ones stand only on floor no steeper than SEA_LEVEL_FLOOR, set at the lowest
     * ground round their site and buried a block; skeletons sink WHALE_SINK to WHALE_SINK + 2 into the ooze.
     */
    private static final double TEMPERATE_SEA = 10.0;
    private static final int SEA_HEADROOM = 2;
    private static final double SEA_LEVEL_FLOOR = 0.6;
    private static final int WHALE_SINK = 2;
    /** Whale falls lie on this share of the abyss's sites, a few dozen to a world. */
    private static final double WHALE_FALLS = 1.2e-5;
    /** The coral heads of a reef, each kind's share of them, as vanilla's reefs have them; shelf coral besides. */
    private static final Heads REEF_HEADS = new Heads(new Plant[] {Plant.SPONGE_SMALL, Plant.CORAL_BRANCHY,
            Plant.SEA_FAN, Plant.CORAL_TUBES, Plant.CORAL_BRACKET, Plant.SPONGE, Plant.TUBE_GROUP,
            Plant.CORAL_TUBES_LARGE}, new double[] {0.30, 0.18, 0.14, 0.12, 0.10, 0.08, 0.05, 0.03});
    /** A lagoon's tube clusters and small sponges, and warm sand's tube groups and sponges. */
    private static final Heads LAGOON_HEADS = new Heads(new Plant[] {Plant.CORAL_TUBES, Plant.SPONGE_SMALL,
            Plant.CORAL_BRACKET}, new double[] {0.45, 0.35, 0.2});
    private static final Heads SAND_HEADS = new Heads(new Plant[] {Plant.TUBE_GROUP, Plant.SPONGE_SMALL, Plant.SPONGE,
            Plant.CORAL_TUBES}, new double[] {0.35, 0.3, 0.2, 0.15});
    /** Cooler water's sponges and shelf coral. */
    private static final Heads COOL_HEADS = new Heads(new Plant[] {Plant.SPONGE_SMALL, Plant.CORAL_BRACKET,
            Plant.SPONGE}, new double[] {0.5, 0.35, 0.15});

    private final World world;
    private final int seed;
    private final Settings settings;
    private final SeaIce ice;
    private final ThreadLocal<Scratch> scratch = ThreadLocal.withInitial(Scratch::new);

    private static final class Scratch {
        final Terrain.Column column = new Terrain.Column();
        /** Whether the chunk is planned for far ground, which leaves out what is only seen close to. */
        boolean far;
        /** Structure sites near the chunk being planned; no tree, shrub or boulder stands on their structures. */
        List<Structures.Site> sites = List.of();
        final float[] surface = new float[WIDTH * WIDTH];
        final int[] water = new int[WIDTH * WIDTH];
        /** Lava ground over the chunk, and over its border for the sea beside a beach of ash. */
        final boolean[] lavaBorder = new boolean[WIDTH * WIDTH];
        final boolean[] waterline = new boolean[ChunkPlan.AREA];
        final float[] inset = new float[ChunkPlan.AREA];
        final float[] ice = new float[ChunkPlan.AREA];
        final float[] iceAlong = new float[ChunkPlan.AREA];
        final float[] iceAcross = new float[ChunkPlan.AREA];
        final boolean[] crevasse = new boolean[ChunkPlan.AREA];
        final SeaIce.Probe floes = new SeaIce.Probe();
        final boolean[] falling = new boolean[ChunkPlan.AREA];
        final boolean[] poured = new boolean[ChunkPlan.AREA];
        final float[] shade = new float[ChunkPlan.AREA];
        final float[] scrub = new float[ChunkPlan.AREA];
        /** How far cold open country is fell and how far moor, in [0, 1]; what is left of one is red heath. */
        final float[] fell = new float[ChunkPlan.AREA];
        final float[] moor = new float[ChunkPlan.AREA];
        /** The kind of warm dry open country a column lies in, or null. */
        final Dryland[] dryland = new Dryland[ChunkPlan.AREA];
        final float[] temperature = new float[ChunkPlan.AREA];
        final float[] moisture = new float[ChunkPlan.AREA];
        final float[] waterside = new float[ChunkPlan.AREA];
        final float[] slope = new float[ChunkPlan.AREA];
        final float[] canopy = new float[ChunkPlan.AREA];
        /** How far inside a forest a column lies: zero at its edge, one deep within. */
        final float[] depth = new float[ChunkPlan.AREA];
        /** Where a column stands against the tree line, in degrees on the scale of {@link #TREE_LINE}. */
        final float[] hardy = new float[ChunkPlan.AREA];
        final float[] macroSlope = new float[ChunkPlan.AREA];
        final float[] broadSlope = new float[ChunkPlan.AREA];
        /** How far a column lies in volcanic country, by the broad volcanic weight. */
        final float[] burnt = new float[ChunkPlan.AREA];
        final float[] chute = new float[ChunkPlan.AREA];
        final float[] bar = new float[ChunkPlan.AREA];
        final boolean[] nearCoast = new boolean[ChunkPlan.AREA];
        final boolean[] offshore = new boolean[ChunkPlan.AREA];
        /** Blocks to the coast, positive inland and negative out at sea. */
        final float[] coast = new float[ChunkPlan.AREA];
        /** The weights of the sea floor's forms at each column, see {@link Seas}. */
        final float[] reef = new float[ChunkPlan.AREA];
        final float[] lagoon = new float[ChunkPlan.AREA];
        final float[] blueHole = new float[ChunkPlan.AREA];
        final float[] seaRock = new float[ChunkPlan.AREA];
        final float[] vent = new float[ChunkPlan.AREA];
        final float[] canyon = new float[ChunkPlan.AREA];
        final float[] seamount = new float[ChunkPlan.AREA];
        final boolean[] chimney = new boolean[ChunkPlan.AREA];
        /** What the sea floor's bed tells its life, for the column being planned: see {@link #seabed}. */
        final SeaFloor floor = new SeaFloor();
        /**
         * For the sea's prefabs, each column's bed ({@link Bed} ordinal, or -1 off the sea), the warmth its life goes
         * by, and whether it is a live coral colony.
         */
        final byte[] bed = new byte[ChunkPlan.AREA];
        final float[] warmth = new float[ChunkPlan.AREA];
        final boolean[] live = new boolean[ChunkPlan.AREA];
        final boolean[] lake = new boolean[ChunkPlan.AREA];
        final float[] swamp = new float[ChunkPlan.AREA];
        final float[] marsh = new float[ChunkPlan.AREA];
        final boolean[] pool = new boolean[ChunkPlan.AREA];
        final boolean[] marshy = new boolean[ChunkPlan.AREA];
        /** Desert rock country, how far warm dry country is red and not yellow (-1 elsewhere), and sand sea. */
        final float[] desert = new float[ChunkPlan.AREA];
        final float[] red = new float[ChunkPlan.AREA];
        /** Warm dry country by climate alone, whose rock is the desert's on every slope. */
        final float[] arid = new float[ChunkPlan.AREA];
        final float[] aridRed = new float[ChunkPlan.AREA];
        final float[] dunes = new float[ChunkPlan.AREA];
        final float[] salt = new float[ChunkPlan.AREA];
        /** Stone forest, and the height of the pinnacle a column is part of. */
        final float[] karst = new float[ChunkPlan.AREA];
        final float[] pinnacle = new float[ChunkPlan.AREA];
        final float[] badland = new float[ChunkPlan.AREA];
        final float[] glacial = new float[ChunkPlan.AREA];
        final float[] cone = new float[ChunkPlan.AREA];
        final Volcano[] volcano = new Volcano[ChunkPlan.AREA];
        final Volcano[] isle = new Volcano[ChunkPlan.AREA];
        final boolean[] columnar = new boolean[ChunkPlan.AREA];
        final Niche[] niche = new Niche[ChunkPlan.AREA];
        final float[] latticeFold = new float[LATTICE * LATTICE];
        final float[] latticeGentle = new float[LATTICE * LATTICE];
        final float[] latticeBasement = new float[LATTICE * LATTICE];
        final double[] weights = new double[Plant.VALUES.length];
    }

    /** The kinds of sea floor, each with its own bed and life. */
    private enum Bed {
        CHIMNEY,
        VENT,
        HOLE,
        REEF,
        LAGOON,
        ROCK,
        CANYON,
        CLIFF,
        TRENCH,
        ABYSS,
        SLOPE,
        ASH,
        KELP,
        WARM,
        MILD,
        COLD,
    }

    private static final Bed[] BEDS = Bed.values();

    /** What the bed of one column at sea is, and what the life on it goes by. */
    private static final class SeaFloor {
        Soil top;
        Soil under;
        int depth;
        Bed bed;
        /** The warmth the floor's materials and life go by: the water's, wandering through patches. */
        double warmth;
        /** True away from every form of the sea floor that has life of its own: reef, lagoon, vent, hole, canyon. */
        boolean plain;
        /**
         * How far the column lies in a kelp forest, its middle and a barren in it, and in a seagrass meadow. The
         * forest's noise is read only where something asks for it: until then {@code forestDue} is true and
         * {@code forest} holds how far the water suits kelp.
         */
        boolean forestDue;
        double forest;
        double core;
        double barren;
        double meadow;

        /** True on a crack glowing through a vent field's gravel, which is kept clear. */
        boolean crack() {
            return bed == Bed.VENT && top == Soil.LAVA_CRUST;
        }
        /** On a reef: its colony's growth, or null for a colony of sand or the sand between colonies, and if dead. */
        Plant growth;
        boolean dead;
        /** How far the column lies from the line where its coral colony meets the next, in blocks. */
        double edge;

        void bed(final Bed kind, final Soil soil, final Soil beneath, final int thickness) {
            bed = kind;
            top = soil;
            under = beneath;
            depth = thickness;
        }
    }

    public Planner(final World world) {
        this.world = world;
        this.seed = world.seed;
        this.settings = world.settings;
        this.ice = new SeaIce(seed, settings);
    }

    public ChunkPlan plan(final int chunkX, final int chunkZ) {
        return plan(chunkX, chunkZ, true);
    }

    /** As {@link #plan(int, int)}, leaving out the trees, shrubs and boulders when {@code rooted} is false. */
    public ChunkPlan plan(final int chunkX, final int chunkZ, final boolean rooted) {
        return plan(chunkX, chunkZ, rooted, false);
    }

    /**
     * A plan for ground seen from far off: as {@link #plan(int, int, boolean)} without its trees, shrubs and
     * boulders, and without what is only seen close to, which is left unset: ground cover, what floats on water and
     * grows on the sea's bed, tints and zones. It holds the ground of the ring of columns round it as well
     * ({@link ChunkPlan#rimGround}), which are read to plan it.
     */
    public ChunkPlan far(final int chunkX, final int chunkZ) {
        return plan(chunkX, chunkZ, false, true);
    }

    private ChunkPlan plan(final int chunkX, final int chunkZ, final boolean rooted, final boolean far) {
        final Scratch s = scratch.get();
        s.far = far;
        final ChunkPlan plan = new ChunkPlan(chunkX, chunkZ);
        if (far) {
            plan.rimGround = new int[WIDTH * WIDTH];
            plan.rimSurface = new double[WIDTH * WIDTH];
        }
        final int originX = chunkX << 5;
        final int originZ = chunkZ << 5;
        s.sites = world.structures.near(originX, originZ, originX + ChunkPlan.SIZE - 1,
                originZ + ChunkPlan.SIZE - 1, Structures.CLEARANCE);

        // 1. Terrain, including a one-block border for slopes. Few chunks have ground a structure levels, and the
        // columns of the rest are spared the asking.
        final boolean levelled = world.structures.levels(originX - BORDER, originZ - BORDER,
                originX + ChunkPlan.SIZE - 1 + BORDER, originZ + ChunkPlan.SIZE - 1 + BORDER);
        for (int lz = -BORDER; lz < ChunkPlan.SIZE + BORDER; lz++) {
            for (int lx = -BORDER; lx < ChunkPlan.SIZE + BORDER; lx++) {
                final Terrain.Column column = s.column;
                world.terrain.sample(originX + lx, originZ + lz, column, levelled);
                s.surface[(lz + BORDER) * WIDTH + lx + BORDER] = (float) column.surface;
                s.water[(lz + BORDER) * WIDTH + lx + BORDER] = column.water;
                s.lavaBorder[(lz + BORDER) * WIDTH + lx + BORDER] = column.lavaGround;
                if (far) {
                    plan.rimGround[(lz + BORDER) * WIDTH + lx + BORDER] = column.ground;
                    plan.rimSurface[(lz + BORDER) * WIDTH + lx + BORDER] = column.surface;
                }

                if (lx < 0 || lz < 0 || lx >= ChunkPlan.SIZE || lz >= ChunkPlan.SIZE) continue;

                final int index = ChunkPlan.index(lx, lz);
                final double waterside = Math.exp(-column.riverEdge / 9.0);

                plan.ground[index] = column.ground;
                plan.water[index] = column.water;
                plan.river[index] = column.river;
                plan.foot[index] = column.foot;
                final double rapids = RAPIDS_SHARE * Noise.smoothstep(RAPIDS_FROM, RAPIDS_FULL, column.riverGradient)
                        * Noise.smoothstep(RAPIDS_NARROWEST, RAPIDS_WIDE, column.riverHalfWidth);
                plan.rapids[index] = column.river && !column.foot
                        && Noise.hash01(seed + 239, originX + lx, originZ + lz) < rapids;
                plan.flow[index] = (byte) Math.max(-128, Math.min(127, Math.round(column.flow / Math.PI * 128.0)));
                plan.lava[index] = column.lava;
                s.desert[index] = (float) column.desert;
                s.red[index] = (float) column.red;
                s.arid[index] = (float) column.arid;
                s.aridRed[index] = (float) column.aridRed;
                s.dunes[index] = (float) column.dunes;
                s.salt[index] = (float) column.salt;
                s.karst[index] = (float) column.karst;
                s.pinnacle[index] = (float) column.pinnacle;
                s.badland[index] = (float) column.badland;
                s.glacial[index] = (float) column.glacial;
                s.cone[index] = (float) column.cone;
                s.volcano[index] = column.volcano;
                s.isle[index] = column.isle;
                s.columnar[index] = column.columnar;
                s.temperature[index] = (float) column.temperature;
                s.waterside[index] = (float) waterside;
                s.moisture[index] = (float) (column.moisture + RIVER_MOISTURE * waterside
                        - 0.009 * Math.max(0.0, column.temperature - 18.0));
                s.macroSlope[index] = (float) column.macroSlope;
                s.broadSlope[index] = (float) column.broadSlope;
                s.burnt[index] = (float) column.burnt;
                s.chute[index] = (float) column.chute;
                s.bar[index] = (float) column.bar;
                s.inset[index] = (float) column.riverInset;
                s.ice[index] = (float) column.ice;
                s.iceAlong[index] = (float) column.iceAlong;
                s.iceAcross[index] = (float) column.iceAcross;
                s.crevasse[index] = column.crevasse;
                s.falling[index] = column.fall > 0.0;
                s.nearCoast[index] = column.coast < 56.0;
                s.offshore[index] = column.coast < 0.0;
                s.coast[index] = (float) column.coast;
                s.reef[index] = (float) column.reef;
                s.lagoon[index] = (float) column.lagoon;
                s.blueHole[index] = (float) column.blueHole;
                s.seaRock[index] = (float) column.seaRock;
                s.vent[index] = (float) column.vent;
                s.canyon[index] = (float) column.canyon;
                s.seamount[index] = (float) column.seamount;
                s.chimney[index] = column.chimney;
                s.lake[index] = column.lake;
                s.swamp[index] = (float) column.swamp;
                s.marsh[index] = (float) column.marsh;
                s.pool[index] = column.pool;
                plan.fraction[index] = (float) Math.min(0.999, column.surface - Math.floor(column.surface));
                plan.temperature[index] = (float) column.temperature;
                plan.moisture[index] = (float) column.moisture;
                plan.form[index] = form(column);

                plan.minGround = Math.min(plan.minGround, column.ground);
                plan.maxGround = Math.max(plan.maxGround, column.ground);
                plan.maxSurface = Math.max(plan.maxSurface, Math.max(column.ground, Math.max(column.water, column.lava)));
            }
        }

        // 2. Strata bend slowly, so their shape is evaluated on a lattice and interpolated.
        geology(plan, s, originX, originZ);

        // 3. Soil, ground cover and habitat for each column.
        for (int lz = 0; lz < ChunkPlan.SIZE; lz++) {
            for (int lx = 0; lx < ChunkPlan.SIZE; lx++) {
                final int centre = (lz + BORDER) * WIDTH + lx + BORDER;
                final int index = ChunkPlan.index(lx, lz);
                // Dry ground slopes down to the surface of the water beside it. The bed under that water lies
                // far enough below to make a cliff of any bank.
                final boolean dry = s.water[centre] == Terrain.NO_WATER;
                final double gx = (level(s, centre + 1, dry) - level(s, centre - 1, dry)) * 0.5;
                final double gz = (level(s, centre + WIDTH, dry) - level(s, centre - WIDTH, dry)) * 0.5;

                s.slope[index] = (float) Math.sqrt(gx * gx + gz * gz);
                s.waterline[index] = dry && waterline(s, centre, plan.ground[index]);
                // The sun stands toward the warm end of the world, so ground that drops away toward the cold end
                // lies in shade; the steeper it is the more that counts.
                final double poleward = settings.temperatureNorth <= settings.temperatureSouth ? gz : -gz;
                // The steps between columns are no hillside, and nor are those a marsh stands in: they face nowhere.
                final boolean stepped = s.columnar[index] || s.marsh[index] > 0.5f;
                s.shade[index] = stepped ? 0f : (float) (poleward / Math.max(1e-6, s.slope[index])
                        * Noise.smoothstep(0.1, 0.45, s.slope[index]));
                s.poured[index] = !dry && poured(s, centre);
                surface(plan, s, index, originX + lx, originZ + lz);
            }
        }

        // 4. Trees, shrubs, boulders and the sea's prefabs rooted in this chunk.
        if (rooted) {
            features(plan, s, originX, originZ);
        }

        return plan;
    }

    /** The landform a column is part of, as {@link ChunkPlan#form} has it. */
    private static byte form(final Terrain.Column column) {
        if (column.lavaGround) return ChunkPlan.FORM_LAVA;
        if (column.salt > 0.5) return ChunkPlan.FORM_SALT;
        if (column.badland > 0.5) return ChunkPlan.FORM_BADLAND;
        if (column.tower > 0.5) return ChunkPlan.FORM_MESA;
        if (column.dunes > 0.5) return ChunkPlan.FORM_DUNES;
        if (column.karst > 0.5) return ChunkPlan.FORM_KARST;
        if (column.marsh > 0.5) return ChunkPlan.FORM_MARSH;

        return ChunkPlan.FORM_NONE;
    }

    /** The height a column stands at for the slope of its neighbours: its water's surface if {@code open}. */
    private double level(final Scratch s, final int at, final boolean open) {
        final int water = s.water[at];
        if (!open || water == Terrain.NO_WATER) return s.surface[at];

        // A column's top block is its surface height rounded down, so water in a block stands, on the same
        // footing, half a block above that block's number.
        return Math.max(s.surface[at], water - settings.seaLevel + 0.5);
    }

    /** True for ground whose top is at the surface of water in one of the eight columns around it. */
    private static boolean waterline(final Scratch s, final int at, final int ground) {
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                final int water = s.water[at + dz * WIDTH + dx];
                if (water != Terrain.NO_WATER && ground <= water + 1) return true;
            }
        }

        return false;
    }

    /**
     * True for water that higher water in one of the eight columns around it runs down into. Frozen over, it
     * would leave that water nowhere to go but out across the ice and over the banks.
     */
    private static boolean poured(final Scratch s, final int at) {
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                final int water = s.water[at + dz * WIDTH + dx];
                if (water != Terrain.NO_WATER && water > s.water[at]) return true;
            }
        }

        return false;
    }

    private void geology(final ChunkPlan plan, final Scratch s, final int originX, final int originZ) {
        for (int j = 0; j < LATTICE; j++) {
            for (int i = 0; i < LATTICE; i++) {
                final double x = originX + i * LATTICE_STEP;
                final double z = originZ + j * LATTICE_STEP;
                final int node = j * LATTICE + i;

                s.latticeFold[node] = world.geology.fold(x, z);
                s.latticeGentle[node] = world.geology.gentleFold(x, z);
                s.latticeBasement[node] = world.geology.basementTop(x, z);
            }
        }

        for (int lz = 0; lz < ChunkPlan.SIZE; lz++) {
            for (int lx = 0; lx < ChunkPlan.SIZE; lx++) {
                final int i = lx / LATTICE_STEP;
                final int j = lz / LATTICE_STEP;
                final float tx = (lx % LATTICE_STEP) / (float) LATTICE_STEP;
                final float tz = (lz % LATTICE_STEP) / (float) LATTICE_STEP;
                final int node = j * LATTICE + i;
                final int index = ChunkPlan.index(lx, lz);

                // Dry country's rock gives way to the country's own, and red sandstone to yellow and to clay, over
                // the same breadth as the desert and badlands themselves do.
                final double wx = originX + lx + 0.5;
                final double wz = originZ + lz + 0.5;
                final int country = world.geology.province(wx, wz);
                final double sand = Math.max(Noise.smoothstep(DRY_ROCK_LEAST, DRY_ROCK_WHOLE, s.desert[index]),
                        Noise.smoothstep(ARID_ROCK_LEAST, ARID_ROCK_WHOLE, s.arid[index]));
                final double clay = Noise.smoothstep(DRY_ROCK_LEAST, DRY_ROCK_WHOLE, s.badland[index]);
                final int province = s.karst[index] > 0.1f ? Geology.limestone(country) : country;
                plan.dry[index] = sand > 0.0 || clay > 0.0
                        ? Geology.dry(sand, s.aridRed[index], clay)
                        : 0;
                final boolean lava = s.lavaBorder[centre(index)] || s.columnar[index];
                plan.province[index] = lava ? Geology.volcanic(province) : province;
                plan.strike[index] = world.geology.strike(plan.province[index], wx, wz);
                // Dry country's beds lie gently, giving way to the country's own folds as its rock does.
                plan.fold[index] = (float) Noise.lerp(bilinear(s.latticeFold, node, tx, tz),
                        bilinear(s.latticeGentle, node, tx, tz), Math.max(sand, clay));
                plan.basementTop[index] = Math.round(bilinear(s.latticeBasement, node, tx, tz));
            }
        }
    }

    private static float bilinear(final float[] lattice, final int node, final float tx, final float tz) {
        final float top = lattice[node] + (lattice[node + 1] - lattice[node]) * tx;
        final float bottom = lattice[node + LATTICE] + (lattice[node + LATTICE + 1] - lattice[node + LATTICE]) * tx;

        return top + (bottom - top) * tz;
    }

    private void surface(final ChunkPlan plan, final Scratch s, final int index, final int x, final int z) {
        final int ground = plan.ground[index];
        final int water = plan.water[index];
        final boolean nearCoast = s.nearCoast[index];
        final double temperature = s.temperature[index];
        final double moisture = s.moisture[index];
        final double waterside = s.waterside[index];
        final double slope = s.slope[index];
        final double macroSlope = s.macroSlope[index];
        final double dither = Noise.hash01(seed + 201, x, z) - 0.5;
        final double patch = Noise.fbm(seed + 202, x / 37.0, z / 37.0, 2, 0.5);
        // Spread across about -1 to 1 in clumps of a few blocks: one kind of ground mixes into the next through it
        // across the whole width of a fade, where a dither alone would only fray the line in its middle. The sea
        // floor uses the clumps without the dither.
        final double blob = Noise.simplex(seed + 237, x / 10.0, z / 10.0);
        final double mottle = 0.8 * blob + 0.6 * dither;
        final int aboveSea = ground - settings.seaLevel;

        Soil top;
        Soil under;
        int depth;
        double coverChance = 0.0;
        boolean plantable = false;
        s.canopy[index] = 0f;
        s.depth[index] = 0f;
        s.hardy[index] = (float) (TREE_LINE + 2.0 * TREE_LINE_BAND);
        s.scrub[index] = 0f;
        s.fell[index] = 0f;
        s.moor[index] = 0f;
        s.dryland[index] = null;
        plan.cover[index] = ChunkPlan.NO_COVER;
        plan.afloat[index] = ChunkPlan.NO_COVER;
        if (!s.far) plan.tint[index] = tint(temperature, moisture);
        s.marshy[index] = false;
        s.bed[index] = -1;
        s.live[index] = false;
        plan.iceBelow[index] = 0;
        plan.iceAbove[index] = 0;
        plan.frost[index] = ChunkPlan.ICE;

        final Volcano volcano = s.volcano[index];
        final double cone = s.cone[index];
        final boolean lavaField = volcano == null && s.lavaBorder[centre(index)]
                && Noise.fbm(seed + 207, x / 240.0, z / 240.0, 3, 0.5) > 0.08;
        final Volcano isle = s.isle[index];
        // A stack out in the sea is part of the island it stands off.
        final boolean island = isle != null || s.columnar[index] || (volcano != null && volcano.island());
        s.niche[index] = island ? Niche.ISLAND : Niche.ANY;

        if (plan.lava[index] != Terrain.NO_WATER) {
            top = Soil.MAGMA;
            under = Soil.MAGMA;
            depth = 3;
            plan.habitat[index] = (byte) Habitat.VOLCANO.ordinal();
        } else if (water != Terrain.NO_WATER) {
            // 1. Beds of rivers and seas.
            final int waterDepth = water - ground;
            final boolean mire = s.lake[index] && s.swamp[index] >= 1f;
            final boolean pool = s.pool[index];
            // Water that is neither the sea, a lake nor a pool is a river's, beside its channel as well as in it.
            final boolean riverWater = plan.river[index] || !s.offshore[index] && !s.lake[index] && !pool;
            final boolean sea = !riverWater && !mire && !pool && !s.lake[index];
            if (riverWater) {
                top = riverBed(macroSlope, dither);
                under = Soil.GRAVEL;
                depth = 2;

                // A waterfall and its plunge pool are never still enough to freeze. Past its mouth a river has
                // no banks to freeze from, and its water freezes when the sea around it does. The water beside
                // a channel freezes as the sea does, below.
                final boolean still = !s.falling[index] && !plan.foot[index] && !s.poured[index];
                if (plan.river[index] && still && s.offshore[index]) {
                    seaIce(plan, s, index, x, z, temperature, waterDepth, true, false);
                } else if (plan.river[index] && still) {
                    riverIce(plan, index, x, z, temperature, macroSlope, s.inset[index]);
                }
            } else if (mire || pool) {
                top = Soil.MUD;
                under = Soil.MUD;
                depth = 3;
            } else if (sea) {
                seabed(s, index, x, z, waterDepth, temperature, patch, blob);
                top = s.floor.top;
                under = s.floor.under;
                depth = s.floor.depth;
                s.bed[index] = (byte) s.floor.bed.ordinal();
                s.warmth[index] = (float) s.floor.warmth;
                s.live[index] = s.floor.bed == Bed.REEF && s.floor.growth != null && !s.floor.dead;
            } else if (waterDepth <= 5) {
                top = shoreSand(temperature, Soil.GRAVEL_SAND);
                under = top;
                depth = 3;
            } else if (waterDepth <= 18 + patch * 6.0) {
                top = patch > 0.2 ? Soil.GRAVEL_SAND : Soil.SAND;
                under = top;
                depth = 3;
            } else {
                top = patch > 0.3 ? Soil.GRAVEL : Soil.CLAY_OCEAN;
                under = top;
                depth = 3;
            }

            final boolean weedy = !sea && !plan.river[index] && !mire && !pool && waterDepth >= 2 && waterDepth <= 18
                    && temperature > -2.0;
            if (weedy && dither + 0.5 < 0.07 * (1.0 + patch)) {
                plan.cover[index] = (byte) Plant.SEAWEED.ordinal();
            }

            if (pool) {
                // Still and a block deep, a pool freezes long before the sea would: in patches a few dozen blocks
                // across, the colder the more of them, with snow lying on the ice of the coldest.
                final double cold = POOL_ICE_TEMPERATURE - temperature + 1.5 * Noise.fbm(seed + 227, x / 34.0, z / 34.0, 2, 0.5);
                if (cold > 0.0) {
                    plan.iceBelow[index] = 1;
                    plan.frost[index] = cold > 1.5 && drift(x, z) > 0.0 ? ChunkPlan.ICE_SNOWY : ChunkPlan.ICE;
                }
            } else if (!plan.river[index] && !s.poured[index]) {
                seaIce(plan, s, index, x, z, temperature, waterDepth, sea, sea);
            }

            // What grows on the sea's bed keeps clear of the ice over it, so it comes after.
            if (sea && !s.far) {
                seaLife(plan, s, index, x, z, waterDepth, blob);
            }

            final boolean frozen = plan.iceBelow[index] > 0;
            final boolean inland = plan.river[index] || s.lake[index];
            Habitat habitat = frozen && !plan.river[index] ? Habitat.GLACIER : inland ? Habitat.PLAINS : Habitat.OCEAN;
            if (habitat == Habitat.OCEAN && sea && waterDepth > OPEN_SEA) {
                habitat = Habitat.OPEN_OCEAN;
            }
            if (mire && !frozen && plan.iceAbove[index] == 0) {
                if (!s.far) swampWater(plan, index, x, z, waterDepth, dither + 0.5);
                s.niche[index] = Niche.SWAMP;
                habitat = Habitat.SWAMP;
            } else if (pool) {
                // A pool is part of the marsh round it, frozen or not. Reeds stand in it while it is open.
                if (!s.far) {
                    final double reeds = Noise.fbm(seed + 226, x / 12.0, z / 12.0, 2, 0.5);
                    if (!frozen && plan.iceAbove[index] == 0 && dither + 0.5 < 0.5 * Noise.smoothstep(-0.1, 0.3, reeds)) {
                        plan.cover[index] = (byte) Plant.REEDS_WATER.ordinal();
                    }
                }

                habitat = temperature < MARSH_TUNDRA ? Habitat.TUNDRA : Habitat.SWAMP;
            }

            plan.habitat[index] = (byte) habitat.ordinal();
        } else {
            // 2. Dry land, from the harshest constraint to the mildest.
            final Rock rock = plan.rock(index, ground);
            // Snow outlasts the year on a shaded face where it would not on a sunny one, and the colder it is
            // the steeper the ground it stays on.
            final double shade = s.shade[index];
            final double snowTemperature = temperature - (shade > 0.0 ? SHADE_COOLING : SUN_WARMING) * shade;
            final double drift = snowTemperature < SNOW_LINE + 2.5 ? drift(x, z) : 0.0;
            final boolean snowy = snowTemperature < SNOW_LINE + 2.0 * drift;
            final double cling = snowy ? Noise.smoothstep(0.0, DEEP_COLD, SNOW_LINE - snowTemperature) : 0.0;
            // How far woodland closes over the ground here, before the ground itself has a say.
            final double hardy = temperature - ALPINE * Math.max(0, aboveSea) / settings.relief() - Math.max(0.0, shade)
                    + TREE_LINE_WANDER * Noise.fbm(seed + 260, x / 70.0, z / 70.0, 3, 0.5);
            final double woodland = woodland(x, z, moisture, waterside);
            final double wooded = Noise.smoothstep(0.24, 0.62, moisture)
                    * Noise.smoothstep(TREE_LINE, TREE_LINE + TREE_LINE_BAND, hardy) * Noise.smoothstep(0.0, 0.28, woodland);
            s.hardy[index] = (float) hardy;
            s.depth[index] = (float) Noise.smoothstep(0.02, 0.3, woodland);
            final double scrub = snowy ? 0.0
                    : (1.0 - Noise.smoothstep(SCRUB_COLD, SCRUB_MILD, temperature)) * (1.0 - Noise.smoothstep(0.2, 0.5, wooded));
            if (scrub > 0.0) {
                // Red heath where this runs low, moor where it runs high, and a belt of fell between them.
                final double kind = Noise.fbm(seed + 228, x / HEATH_REGION, z / HEATH_REGION, 2, 0.5);
                s.moor[index] = (float) Noise.smoothstep(0.03, 0.11, kind);
                s.fell[index] = (float) Noise.smoothstep(-0.15, -0.07, kind) - s.moor[index];
            }

            final double fell = s.fell[index];
            final double moor = s.moor[index];
            // Where rock and scree show through snow they do so in patches too.
            final double grain = snowy ? 0.5 * Noise.simplex(seed + 215, x / 4.5, z / 4.5) : dither;
            final double grip = 0.25 * Noise.clamp(moisture - 0.5, 0.0, 1.0) * (temperature > 5.0 ? 1.0 : 0.0);
            // Ice-scoured walls hold little soil, so they stand bare at gentler angles than other slopes.
            final double bare = 1.0 + 0.3 * grain + grip - 0.3 * s.glacial[index] + ROCK_CLING * cling;
            final boolean columnar = s.columnar[index];
            final boolean beach = nearCoast && !columnar && aboveSea <= 2 + (int) Math.round(patch * 2.0) && slope < 0.6;
            final boolean bank = s.waterside[index] > Math.exp(-(2.2 + dither) / 9.0);
            final boolean erupting = volcano != null && volcano.active();
            // Streaks running down the cone, read around a circle so they have no seam.
            final double flow = volcano == null ? 0.0 : lavaFlow(volcano, x, z);
            final double swamp = s.swamp[index];
            // A hummock is swamp to its edge, however sharply it steps down to the water; a shore only where it
            // is gentle.
            final boolean mire = !snowy && (swamp >= 1.0 || slope < 0.9) && swamp > 0.4 + 0.3 * dither;
            final double marsh = s.marsh[index];
            final boolean marshy = !snowy && marsh > 0.45 + 0.3 * dither;
            final Dryland dryland = snowy || marsh > 0.0 || s.niche[index] != Niche.ANY
                    ? null
                    : dryland(x, z, temperature, moisture, wooded, dither);

            if (columnar && !snowy && Noise.fbm(seed + 219, x / 75.0, z / 75.0, 3, 0.5) > BARE_BASALT) {
                // Much of a lava shelf is the bare tops of its columns.
                top = Soil.ROCK;
                under = Soil.ROCK;
                depth = 0;
            } else if (s.ice[index] > 0f) {
                top = glacierTop(s, index, x, z, Glaciers.warmth(settings, temperature, aboveSea), drift);
                under = Soil.ICE;
                depth = (int) Noise.clamp(Math.ceil(s.ice[index]), 1.0, 120.0);
            } else if (mire) {
                // Mud along the water and in wallows; rank grass on what stands clear.
                final boolean muddy = s.waterline[index] ? dither > -0.25 : patch + 0.6 * dither > 0.3;
                top = muddy ? Soil.MUD : Soil.GRASS_WET;
                under = Soil.MUD;
                depth = 3;
                coverChance = top == Soil.MUD ? 0.5 : 0.8;
                plantable = true;
                s.niche[index] = Niche.SWAMP;
                if (!s.far) tintToward(plan, index, SWAMP_TINT, 0.7 * Math.min(1.0, swamp));
            } else if (s.pinnacle[index] >= 2f) {
                // The stone of a stone forest stands bare.
                top = Soil.ROCK;
                under = Soil.ROCK;
                depth = 0;
            } else if (s.badland[index] > 0.3 + 0.3 * dither && !snowy) {
                // Badlands are bare clay, but for dry silt on their level ground: gully floors and flat tops.
                top = slope < 0.3 ? Soil.DIRT_DRY : Soil.ROCK;
                under = top;
                depth = top == Soil.ROCK ? 0 : 1;
                coverChance = 0.01;
                plantable = top != Soil.ROCK;
            } else if (s.salt[index] > Terrain.SALT_EDGE && slope < 1.2) {
                // Salt flat, bare, its crust cracked into polygons whose rims show a shade apart. It fills the
                // floor sunk for it, out to the foot of the lip round it.
                top = saltRim(x, z) ? Soil.SALT_RIM : Soil.SALT;
                under = Soil.SALT;
                depth = 2;
            } else if (s.dunes[index] > 0.3 + 0.08 * mottle && !snowy) {
                // Sand sea, all but bare, and sand on the steep lee of a dune as on the rest of it.
                top = ashen(s, index, rock, mottle) ? Soil.SAND_ASH : warmSand(rock, s.red[index], mottle);
                under = top;
                depth = 5;
                coverChance = 0.004;
                plantable = true;
            } else if (slope > bare) {
                top = Soil.ROCK;
                under = Soil.ROCK;
                depth = 0;
            } else if (beach) {
                top = s.lavaBorder[centre(index)] ? Soil.SAND_ASH : shoreSand(temperature, Soil.PEBBLES);
                under = top;
                depth = 4;
            } else if (erupting && cone > 0.3 && flow > 0.3 + 0.5 * (1.0 - cone)) {
                top = cone > 0.75 && flow + dither > 0.7 ? Soil.LAVA_CRUST : Soil.MAGMA;
                under = Soil.MAGMA;
                depth = 2;
            } else if (erupting && cone > 0.66 + 0.1 * patch) {
                top = dither > 0.2 ? Soil.SCREE : Soil.ROCK;
                under = top;
                depth = top == Soil.SCREE ? 2 : 0;
            } else if (erupting && cone > 0.42 + 0.14 * patch) {
                top = Soil.ASH;
                under = Soil.ASH;
                depth = 3;
                coverChance = 0.05;
                plantable = true;
                s.niche[index] = Niche.ASH;
            } else if (isle != null && isle.active() && !snowy && Noise.fbm(seed + 220, x / 110.0, z / 110.0, 2, 0.5) > 0.05) {
                // The shelf of a volcano that still erupts lies under its ash.
                top = Soil.ASH;
                under = Soil.ASH;
                depth = columnar ? 1 : 3;
                coverChance = 0.05;
                plantable = true;
                s.niche[index] = Niche.ASH;
            } else if (lavaField && slope < 0.9) {
                top = dither > 0.25 ? Soil.MAGMA : Soil.ROCK;
                under = Soil.ROCK;
                depth = top == Soil.MAGMA ? 1 : 0;
            } else if (temperature < GLACIER_TEMPERATURE + 2.0 * patch && slope < 0.55) {
                top = drift + patch > 0.35 ? Soil.ICE : Soil.SNOW;
                under = Soil.ICE;
                depth = 6;
            } else if (marshy && slope < 0.9) {
                // Mud in the hollows and along the pools; wet grass on what stands a little higher.
                final double sodden = Noise.fbm(seed + 225, x / 8.0, z / 8.0, 2, 0.5) + 0.6 * dither;
                final boolean muddy = s.waterline[index] ? dither > -0.2 : sodden > 0.3;
                final Soil grass = temperature < 3.5 + 1.5 * dither ? Soil.GRASS_COLD : Soil.GRASS_WET;
                top = muddy ? Soil.MUD : grass;
                under = Soil.MUD;
                depth = 3;
                coverChance = muddy ? 0.5 : 0.9;
                plantable = true;
                s.marshy[index] = true;
                s.scrub[index] = (float) (0.5 * scrub);
                if (!s.far) tintToward(plan, index, MARSH_TINT, 0.6 * Math.min(1.0, marsh));
                if (scrub > 0.0) {
                    if (!s.far) tintToward(plan, index, heathTint(x, z, fell, moor), 0.5 * scrub);
                }
            } else if (s.bar[index] > 0.45 + 0.2 * dither && slope < 0.6 && !snowy) {
                top = ashen(s, index, rock, mottle) ? Soil.SAND_ASH : Soil.SAND;
                under = top;
                depth = 3;
                coverChance = 0.04;
            } else if (bank && !snowy && (macroSlope > 0.35 || moisture > 0.85)) {
                // Other banks keep the soil of the land behind them, down to the water's edge.
                top = riverBank(macroSlope);
                under = top;
                depth = 2;
                coverChance = top == Soil.MUD ? 0.35 : 0.06;
            } else if (s.chute[index] > 0.45 + 0.2 * grain + cling && macroSlope > 0.4) {
                // Loose rock gathers along the floor of a chute.
                top = Soil.SCREE;
                under = Soil.SCREE;
                depth = 2;
                coverChance = 0.03;
            } else if (slope > 0.72 + 0.2 * grain + grip + SCREE_CLING * cling
                    && (temperature < 6.0 || moisture < 0.45 || macroSlope > 0.5)) {
                top = Soil.SCREE;
                under = Soil.SCREE;
                depth = 2;
                coverChance = 0.03;
            } else if (snowy) {
                top = Soil.SNOW;
                under = temperature < -7.0 ? Soil.SNOW : Soil.DIRT_COLD;
                depth = slope > 0.6 ? 1 : temperature < -7.0 ? 4 : 3;
                coverChance = 0.03;
                plantable = true;
            } else if (moisture < 0.2 + 0.02 * mottle) {
                // Sand gathers on the low ground of warm dry country. Up a mountainside the wind takes it: sandy
                // gravel first, then the rock bare or under its own broken stone. The slope of the country round
                // about counts as much as the ground's own.
                final double steep = 0.5 * (macroSlope + s.broadSlope[index]) + 0.03 * mottle;
                final boolean ashen = ashen(s, index, rock, mottle);
                if (temperature > 10.0 && steep > SAND_SLOPE + 0.04) {
                    top = slope + 0.3 * dither > 0.5 ? Soil.ROCK : Soil.SCREE;
                    under = top;
                    depth = top == Soil.ROCK ? 0 : 1;
                } else if (temperature > 10.0 && steep > SAND_SLOPE) {
                    top = slope > 0.6 ? Soil.ROCK : ashen ? Soil.SCREE : Soil.GRAVEL_SAND;
                    under = top;
                    depth = top == Soil.ROCK ? 0 : 2;
                } else if (temperature > 10.0) {
                    top = ashen ? Soil.SAND_ASH : warmSand(rock, s.red[index], mottle);
                    under = top;
                    depth = slope > 0.5 ? 1 : 5;
                } else {
                    top = patch > 0.1 ? Soil.GRAVEL : Soil.DIRT_DRY;
                    under = Soil.DIRT_DRY;
                    depth = 2;
                }

                coverChance = 0.035;
                plantable = top != Soil.ROCK;
            } else if (dryland == Dryland.XERIC && patch + 0.6 * mottle > XERIC_BARE) {
                // Xeric scrub stands on bare dry ground in patches, some of it sand or gravel; no sand where the
                // country steepens, as in the desert.
                final double steep = 0.5 * (macroSlope + s.broadSlope[index]);
                final double lie = Noise.simplex(seed + 254, x / 23.0, z / 23.0) + 0.5 * mottle;
                // Through volcanic country the sand would be ash, which shows up black against the dirt.
                if (lavaGround(s, index, rock)) {
                    top = Soil.SAND_ASH;
                } else if (lie > 0.45 && steep < SAND_SLOPE && !ashen(s, index, rock, mottle)) {
                    top = warmSand(rock, s.red[index], mottle);
                } else {
                    top = lie < -0.5 ? Soil.GRAVEL_SAND : Soil.DIRT_DRY;
                }
                under = top;
                depth = 2;
                coverChance = 0.1 * OPEN_GROWTH;
                plantable = true;
                s.dryland[index] = dryland;
            } else if (scrub > 0.3 && heathGround(x, z) > 0.44 - 0.1 * scrub - 0.1 * fell + 0.12 * moor) {
                // Heath lies over stony ground that shows through it in places: most on a fell, least on a moor.
                top = Soil.GRAVEL_MOSSY;
                under = Soil.GRAVEL;
                depth = 2;
                coverChance = 0.3 * OPEN_GROWTH * scrub;
                plantable = true;
                s.scrub[index] = (float) scrub;
            } else {
                if (temperature < 3.5 + 1.5 * dither) {
                    top = Soil.GRASS_COLD;
                } else if (dryland != null || moisture < 0.34 + 0.06 * dither) {
                    top = Soil.GRASS_DRY;
                } else if (temperature > 21.0 && moisture > 0.78) {
                    top = Soil.GRASS_DEEP;
                } else if (moisture > 0.95) {
                    top = Soil.GRASS_WET;
                } else if (temperature > 19.5 + dither) {
                    top = Soil.GRASS_SUNNY;
                } else {
                    top = Soil.GRASS;
                }

                under = subsoil(temperature, moisture);
                depth = (int) Noise.clamp(Math.round(4.5 - 3.2 * slope + 1.5 * Math.min(1.0, moisture) + dither), 1.0, 6.0);
                // Tundra is the cold grass that is not under trees.
                final double grass = 0.42 * Noise.clamp(moisture * 1.2, 0.15, 1.0)
                        * (top == Soil.GRASS_COLD && wooded < 0.3 ? OPEN_GROWTH : 1.0);
                coverChance = dryland != null ? dryland.cover * OPEN_GROWTH
                        : Noise.lerp(grass, 0.6 * OPEN_GROWTH, scrub);
                plantable = true;
                s.scrub[index] = (float) scrub;
                if (scrub > 0.0) {
                    if (!s.far) tintToward(plan, index, heathTint(x, z, fell, moor), scrub);
                } else if (dryland != null) {
                    if (!s.far) tintToward(plan, index, drylandTint(dryland, x, z), 0.75);
                    s.dryland[index] = dryland;
                }
            }

            // Bare rock does not last at the water's edge: there it lies broken into its own gravel.
            if (top == Soil.ROCK && s.waterline[index] && !columnar) {
                top = Soil.SCREE;
                under = Soil.SCREE;
                depth = 2;
            }

            // 3. Tree cover: woodland, where the ground is not too steep for it.
            if (plantable) {
                final double footing = 1.0 - Noise.smoothstep(0.7, 1.1, slope);
                final double sparse = top == Soil.SNOW ? 0.55 : 1.0;

                s.canopy[index] = (float) (wooded * footing * sparse);
                if (s.niche[index] == Niche.ASH) {
                    s.canopy[index] = (float) (0.12 * footing);
                } else if (s.niche[index] == Niche.SWAMP) {
                    s.canopy[index] = (float) (0.7 * footing);
                }

                // Marsh is open country.
                s.canopy[index] *= (float) (1.0 - 0.92 * marsh);
                if (s.canopy[index] > 0.55 && temperature < 6.0 && patch > 0.0 && top != Soil.SNOW) {
                    top = Soil.NEEDLES;
                    coverChance *= 0.3;
                }
            }

            if (!s.far && coverChance > 0.0 && Noise.hash01(seed + 204, x, z) < coverChance) {
                plan.cover[index] = (byte) pick(Plant.COVERS, s, index, top == Soil.SNOW, marshy ? marsh : 0.0,
                        Noise.hash01(seed + 205, x, z), x, z);
            }

            Habitat habitat = habitat(nearCoast, aboveSea, temperature, moisture, macroSlope, s.canopy[index], wooded,
                    dryland);
            if (top == Soil.ICE || under == Soil.ICE) {
                habitat = Habitat.GLACIER;
            } else if (top == Soil.MAGMA || top == Soil.LAVA_CRUST || (erupting && cone > 0.66)) {
                habitat = Habitat.VOLCANO;
            } else if (top == Soil.ASH || lavaField) {
                habitat = Habitat.WASTES;
            } else if (s.niche[index] == Niche.ISLAND) {
                habitat = habitat == Habitat.SHORE ? Habitat.ISLAND_SHORE : Habitat.ISLAND_FOREST;
            } else if (s.niche[index] == Niche.SWAMP) {
                habitat = Habitat.SWAMP;
            } else if (s.dunes[index] > 0.5f) {
                habitat = Habitat.DESERT;
            } else if (marshy && marsh > 0.5) {
                habitat = temperature < MARSH_TUNDRA ? Habitat.TUNDRA : Habitat.SWAMP;
            }

            plan.habitat[index] = (byte) habitat.ordinal();
        }

        if (!s.far) plan.zone[index] = zone(Habitat.VALUES[plan.habitat[index]], s.arid[index], x, z);
        plan.top[index] = (byte) top.ordinal();
        plan.under[index] = (byte) under.ordinal();
        plan.soilDepth[index] = (byte) depth;
        plan.minRock = Math.min(plan.minRock, ground - depth);
    }

    /**
     * The bed of a column at sea, into {@code s.floor}: the forms of the floor from the rarest to the commonest, each
     * of its own materials, and past them the open shelf by the warmth of the water over it. On the way it works out
     * what the life on the bed goes by: kelp forests, seagrass meadows and a reef's colonies.
     */
    private void seabed(final Scratch s, final int index, final int x, final int z, final int waterDepth,
                        final double temperature, final double patch, final double blob) {
        final SeaFloor floor = s.floor;
        final double warmth = temperature + SEA_WANDER * patch;
        final double vent = s.vent[index];
        // Each form's edge is frayed by the clumps, only where the form is.
        final double reef = s.reef[index] > 0f ? s.reef[index] + 0.3 * blob : 0.0;
        final double lagoon = s.lagoon[index] > 0f ? s.lagoon[index] + 0.3 * blob : 0.0;
        final double rock = s.seaRock[index] > 0f ? s.seaRock[index] + 0.3 * blob : 0.0;
        final double coralSand = Math.max(s.reef[index], s.lagoon[index]);
        final double slope = s.slope[index];
        final boolean cold = warmth < COLD_FLOOR;
        // Broken coral in small patches through the coarser stretches of sand, and pebbles and moss in broad ones.
        final boolean coarse = patch > 0.3 && blob > 0.45;
        final boolean patchy = patch + 0.25 * blob > 0.3;
        floor.warmth = warmth;
        floor.forestDue = false;
        floor.forest = 0.0;
        floor.core = 0.0;
        floor.barren = 0.0;
        floor.meadow = 0.0;
        floor.growth = null;
        floor.dead = false;

        // 1. Kelp country: cool water of the right depth, away from the forms that have life of their own.
        floor.plain = s.reef[index] <= 0f && s.lagoon[index] <= 0f && vent <= 0.0 && s.blueHole[index] <= 0f
                && s.canyon[index] <= 0f;
        if (floor.plain && warmth > KELP_COLDEST - 0.5 && warmth < KELP_WARMEST + 1.0
                && temperature < Seas.REEF_COOLEST && waterDepth > KELP_SHALLOWEST - 2.0 && waterDepth < KELP_DEEPEST) {
            floor.forestDue = true;
            floor.forest = Noise.smoothstep(KELP_COLDEST - 0.5, KELP_COLDEST + 2.0, warmth)
                    * (1.0 - Noise.smoothstep(KELP_WARMEST - 2.0, KELP_WARMEST + 1.0, warmth))
                    * (1.0 - Noise.smoothstep(Seas.REEF_COOLEST - 0.5, Seas.REEF_COOLEST, temperature))
                    * Noise.smoothstep(KELP_SHALLOWEST - 2.0, KELP_SHALLOWEST + 1.0, waterDepth)
                    * (1.0 - Noise.smoothstep(KELP_DEEPEST - 10.0, KELP_DEEPEST, waterDepth));
        }

        // 2. The forms of the floor, rarest first. A chimney is its rock from its glowing top down past its foot.
        if (s.chimney[index]) {
            floor.bed(Bed.CHIMNEY, Soil.LAVA_CRUST, blob > 0.0 ? Soil.BASALT : Soil.MAGMA, CHIMNEY_ROCK);
        } else if (vent > 0.0 && vent + 0.35 * blob > 0.25) {
            final double crack = Noise.simplex(seed + SEA_SALT + 6, x / CRACK_SPACING, z / CRACK_SPACING);
            if (Math.abs(crack) < CRACK_WIDTH * vent) {
                floor.bed(Bed.VENT, Soil.LAVA_CRUST, Soil.GRAVEL_BASALT, 2);
            } else {
                floor.bed(Bed.VENT, blob > 0.2 ? Soil.GRAVEL_VOLCANIC : Soil.GRAVEL_BASALT, Soil.GRAVEL_BASALT, 3);
            }
        } else if (s.blueHole[index] > 0.5f) {
            if (waterDepth > HOLE_FLOOR && drop(s, index) <= HOLE_STEP) {
                floor.bed(Bed.HOLE, Soil.MUD, Soil.MUD, 2);
            } else {
                floor.bed(Bed.HOLE, Soil.ROCK, Soil.ROCK, 0);
            }
        } else if (reef > 0.3) {
            final Soil coral = colony(floor, x, z, waterDepth, warmth);
            if (coral == null || floor.edge < COLONY_GAP * (0.5 + blob)) {
                floor.growth = null;
                floor.bed(Bed.REEF, Soil.SAND_WHITE, Soil.SAND_WHITE, 3);
            } else {
                floor.bed(Bed.REEF, floor.dead ? Soil.CORAL_DEAD : coral, Soil.CORAL_DEAD, 4);
            }
        } else if (lagoon > 0.5) {
            floor.bed(Bed.LAGOON, coarse ? Soil.GRAVEL_SAND_WHITE : Soil.SAND_WHITE, Soil.SAND_WHITE, 3);
        } else if (rock > 0.5) {
            floor.bed(Bed.ROCK, Soil.ROCK, Soil.ROCK, 0);
        } else if (rock > 0.25) {
            floor.bed(Bed.ROCK, stones(cold, patch), Soil.GRAVEL, 2);
        } else if (s.canyon[index] > 0.4f && slope > CANYON_WALL) {
            floor.bed(Bed.CANYON, Soil.ROCK, Soil.ROCK, 0);
        } else if (s.canyon[index] > 0.4f) {
            floor.bed(Bed.CANYON, blob > 0.3 ? Soil.PEBBLES : Soil.GRAVEL, Soil.GRAVEL, 2);
        } else if (slope > SEA_CLIFF && waterDepth > 3) {
            floor.bed(Bed.CLIFF, Soil.ROCK, Soil.ROCK, 0);
        } else if (waterDepth > settings.oceanDepth + TRENCH + TRENCH_FRAY * (0.5 + 0.5 * blob)) {
            if (blob > 0.6) {
                floor.bed(Bed.TRENCH, Soil.ROCK, Soil.ROCK, 0);
            } else {
                floor.bed(Bed.TRENCH, Soil.PEBBLES_FROZEN, Soil.GRAVEL, 2);
            }
        } else if (waterDepth > Seas.ABYSS * settings.oceanDepth) {
            final Soil ooze = warmth > OOZE_WARMTH ? Soil.OOZE : Soil.CLAY_OCEAN;
            floor.bed(Bed.ABYSS, ooze, ooze, 3);
        } else if (s.burnt[index] > ASH_EDGE + 0.1 * patch + 0.06 * blob + ASH_CORAL * coralSand) {
            floor.bed(Bed.ASH, patch > 0.25 ? Soil.GRAVEL_BASALT : Soil.SAND_ASH, Soil.SAND_ASH, 3);
        } else if (waterDepth > SHELF_EDGE + 6.0 * patch) {
            if (warmth >= WARM_FLOOR) {
                floor.bed(Bed.SLOPE, patch > 0.3 ? Soil.GRAVEL_SAND_WHITE : Soil.OOZE, Soil.OOZE, 3);
            } else {
                floor.bed(Bed.SLOPE, patch > 0.3 ? Soil.GRAVEL : Soil.CLAY_OCEAN, Soil.CLAY_OCEAN, 3);
            }
        } else if (forest(s, index, x, z) > 0.15) {
            floor.bed(Bed.KELP, blob > 0.25 ? Soil.ROCK : stones(cold, patch), Soil.GRAVEL, blob > 0.25 ? 0 : 2);
        } else if (warmth >= WARM_FLOOR) {
            floor.bed(Bed.WARM, coarse ? Soil.GRAVEL_SAND_WHITE : Soil.SAND_WHITE, Soil.SAND_WHITE, 3);
        } else if (cold) {
            final Soil stony = patch < -0.3 ? Soil.PEBBLES : Soil.GRAVEL;
            floor.bed(Bed.COLD, patchy ? Soil.PEBBLES_FROZEN : stony, Soil.GRAVEL, 3);
        } else if (patch < -0.35) {
            floor.bed(Bed.MILD, Soil.GRAVEL, Soil.GRAVEL, 3);
        } else {
            final boolean mossy = patchy && waterDepth >= 3 && waterDepth <= 24;
            floor.bed(Bed.MILD, mossy ? Soil.MOSS : Soil.SAND, Soil.SAND, 3);
        }

        // 3. The shallowest water off a beach lies on the beach's own sand, so the two meet without a seam.
        final boolean shelf = floor.bed == Bed.WARM || floor.bed == Bed.MILD || floor.bed == Bed.COLD
                || floor.bed == Bed.ASH;
        if (shelf && waterDepth <= SHORE_WASH + Math.round(1.5 * blob)) {
            final Soil sand = lavaBeside(s, index) ? Soil.SAND_ASH : shoreSand(temperature, Soil.PEBBLES);
            floor.bed(floor.bed, sand, sand, 3);
        }

        // 4. A blue hole's rim is one block of its soil over rock where it stands above the hole, so the wall under
        // its lip is bare rock.
        if (s.blueHole[index] > 0f && floor.bed != Bed.HOLE && drop(s, index) > HOLE_STEP) {
            floor.depth = Math.min(floor.depth, 1);
        }

        // 5. Seagrass meadows on sand in mild and warm water, thinning toward their edges.
        final boolean sandy = floor.bed == Bed.LAGOON || floor.bed == Bed.WARM || floor.top == Soil.SAND;
        if (sandy && warmth > MEADOW_COLDEST - 1.0 && waterDepth >= MEADOW_SHALLOWEST
                && waterDepth < MEADOW_DEEPEST + 2.0) {
            final double meadows = Noise.fbm(seed + SEA_SALT + 7, x / MEADOW_PATCHES, z / MEADOW_PATCHES, 2, 0.5);
            final double suits = Noise.smoothstep(MEADOW_COLDEST - 1.0, MEADOW_COLDEST + 1.0, warmth)
                    * (1.0 - Noise.smoothstep(MEADOW_DEEPEST - 2.0, MEADOW_DEEPEST + 2.0, waterDepth));
            floor.meadow = suits * Noise.smoothstep(0.0, 0.1, meadows)
                    * Noise.lerp(MEADOW_LEAST, MEADOW_MOST, Noise.smoothstep(0.1, 0.3, meadows));
        }
    }

    /**
     * How far a column lies in a kelp forest, reading the forest's noise into {@code s.floor} the first time it is
     * asked for: the forest, its middle and any barren in it.
     */
    private double forest(final Scratch s, final int index, final int x, final int z) {
        final SeaFloor floor = s.floor;
        if (!floor.forestDue) return floor.forest;

        floor.forestDue = false;
        final double forests = Noise.fbm(seed + SEA_SALT + 3, x / KELP_FORESTS, z / KELP_FORESTS, 2, 0.5);
        final double rocky = 0.35 * Math.max(0.0, s.seaRock[index]);
        floor.forest *= Noise.smoothstep(0.05 - rocky, 0.3 - rocky, forests);
        floor.core = Noise.smoothstep(0.2, 0.5, forests);
        if (floor.forest > 0.0) {
            floor.barren = Noise.smoothstep(0.35, 0.6,
                    Noise.simplex(seed + SEA_SALT + 4, x / URCHIN_BARRENS, z / URCHIN_BARRENS));
        }

        return floor.forest;
    }

    /** Stony ground of the sea floor: frozen pebbles in cold water, else pebbles, each in patches among gravel. */
    private static Soil stones(final boolean cold, final double patch) {
        return patch > 0.0 ? (cold ? Soil.PEBBLES_FROZEN : Soil.PEBBLES) : Soil.GRAVEL;
    }

    /** The place of a column of the chunk in the grids that take in its one-block border. */
    private static int centre(final int index) {
        return ((index >> 5) + BORDER) * WIDTH + (index & 31) + BORDER;
    }

    /** How far the highest of the eight columns round a column stands above it, in blocks. */
    private static double rise(final Scratch s, final int index) {
        final int centre = centre(index);
        return extreme(s, centre, true) - s.surface[centre];
    }

    /** How far a column stands above the lowest of the eight columns round it, in blocks. */
    private static double drop(final Scratch s, final int index) {
        final int centre = centre(index);
        return s.surface[centre] - extreme(s, centre, false);
    }

    /** The surface of the highest, or else the lowest, of a column and the eight round it. */
    private static float extreme(final Scratch s, final int centre, final boolean highest) {
        float found = s.surface[centre];
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                final float surface = s.surface[centre + dz * WIDTH + dx];
                found = highest ? Math.max(found, surface) : Math.min(found, surface);
            }
        }

        return found;
    }

    /** True on lava ground or beside it, where a beach is ash. */
    private static boolean lavaBeside(final Scratch s, final int index) {
        final int centre = centre(index);
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (s.lavaBorder[centre + dz * WIDTH + dx]) return true;
            }
        }

        return false;
    }

    /**
     * The coral colony a reef column lies in, one cell of a jittered grid COLONY blocks across, into {@code floor}:
     * its growth, whether it is dead and how far the column lies from where it meets the next colony. A colony's
     * block comes from its own hash and its growth from its block, so a colony is one colour through. Returns its
     * block, or null for a colony of sand.
     */
    private Soil colony(final SeaFloor floor, final int x, final int z, final int waterDepth, final double warmth) {
        final double u = x / COLONY;
        final double v = z / COLONY;
        final int ci = Noise.floor(u);
        final int cj = Noise.floor(v);
        double nearest = Double.MAX_VALUE;
        double next = Double.MAX_VALUE;
        int homeI = ci;
        int homeJ = cj;
        for (int j = cj - 1; j <= cj + 1; j++) {
            for (int i = ci - 1; i <= ci + 1; i++) {
                // Sizes this close to one keep the nearest colony within these nine cells all but always: a wider
                // spread would need a wider search.
                final int site = Noise.hash(seed + SEA_SALT + 5, i, j);
                final double du = i + 0.1 + 0.8 * (site & 0xfff) / 4096.0 - u;
                final double dv = j + 0.1 + 0.8 * ((site >>> 12) & 0xfff) / 4096.0 - v;
                final double size = Noise.lerp(COLONY_SMALLEST, COLONY_LARGEST, (site >>> 24) / 255.0);
                final double distance = (du * du + dv * dv) / (size * size);
                if (distance < nearest) {
                    next = nearest;
                    nearest = distance;
                    homeI = i;
                    homeJ = j;
                } else if (distance < next) {
                    next = distance;
                }
            }
        }

        floor.edge = 0.5 * COLONY * (Math.sqrt(next) - Math.sqrt(nearest));
        final int fate = Noise.hash(seed + SEA_SALT + 8, homeI, homeJ);
        final double share = ((fate & 0x3ff) + 0.5) / 1024.0;
        if (share < SAND_COLONIES) return null;

        final double live = Noise.lerp(LIVE_FLAT, LIVE_DEEP, Noise.smoothstep(4.0, 18.0, waterDepth));
        final Soil[] blocks = warmth >= TROPICAL ? REEF_BLOCKS : COOL_BLOCKS;
        final double hue = 0.5 + 0.5 * Noise.simplex(seed + SEA_SALT + 9, homeI * COLONY / HUE_REGION,
                homeJ * COLONY / HUE_REGION);
        final Soil block = blocks[((int) (hue * blocks.length) + ((fate >>> 20) & 0x3ff) % REEF_HUES) % blocks.length];
        floor.dead = share >= SAND_COLONIES + (1.0 - SAND_COLONIES) * live;
        floor.growth = growth(block);

        return block;
    }

    /** The coral that grows on a colony's block: the low shapes of the block's colour family. */
    private static Plant growth(final Soil block) {
        return switch (block) {
            case CORAL_RED, CORAL_ORANGE -> Plant.CORAL_RED;
            case CORAL_YELLOW -> Plant.CORAL_YELLOW;
            case CORAL_LIME, CORAL_GREEN -> Plant.CORAL_GREEN;
            case CORAL_CYAN, CORAL_BLUE -> Plant.CORAL_BLUE;
            case CORAL_VIOLET, CORAL_PINK -> Plant.CORAL_PINK;
            case CORAL_PURPLE -> Plant.CORAL_PURPLE;
            default -> Plant.CORAL_WHITE;
        };
    }

    /** A coral family's two-block bushes where {@code tall}, else its low shapes. */
    private static Plant coralOf(final Plant family, final boolean tall) {
        if (!tall) return family;

        return switch (family) {
            case CORAL_RED -> Plant.CORAL_RED_TALL;
            case CORAL_YELLOW -> Plant.CORAL_YELLOW_TALL;
            case CORAL_PINK -> Plant.CORAL_PINK_TALL;
            case CORAL_PURPLE -> Plant.CORAL_PURPLE_TALL;
            case CORAL_BLUE -> Plant.CORAL_BLUE_TALL;
            case CORAL_GREEN -> Plant.CORAL_GREEN_TALL;
            case CORAL_WHITE -> Plant.CORAL_WHITE_TALL;
            case CORAL_DEAD -> Plant.CORAL_DEAD_TALL;
            default -> family;
        };
    }

    /**
     * What grows on a column's sea floor and lies about on it, as its cover or its kelp, by its bed and the warmth
     * of the water: in meadows, forests and clumps. Nothing stands within a block of the surface or of the ice over
     * it, tall weed and coral bushes only where there is a block more room, and nothing where a structure such as a
     * wreck stands.
     */
    private void seaLife(final ChunkPlan plan, final Scratch s, final int index, final int x, final int z,
                         final int waterDepth, final double blob) {
        final SeaFloor floor = s.floor;
        final int open = waterDepth - Math.max(0, plan.iceBelow[index]);
        if (open < 2 || floor.crack() || floor.bed == Bed.CHIMNEY || floor.bed == Bed.HOLE) return;
        if (s.blueHole[index] > 0f || Structures.occupied(s.sites, x, z)) return;

        final double warmth = floor.warmth;
        final double roll = Noise.hash01(seed + SEA_SALT + 10, x, z);
        final double pick = Noise.hash01(seed + SEA_SALT + 11, x, z);
        final boolean tall = open >= 3 && pick < 0.5;
        final double clumps = Noise.smoothstep(0.3, 0.7, blob);
        Plant life = null;

        // 1. Kelp in its forests, young and shorter here and there, with urchins grazing barrens among it and
        // bubbling weed under it in cold water.
        final boolean kelpy = floor.bed == Bed.KELP || floor.bed == Bed.ROCK || floor.bed == Bed.CLIFF
                || floor.bed == Bed.MILD || floor.bed == Bed.COLD;
        if (kelpy && forest(s, index, x, z) > 0.0) {
            final double stand = floor.forest * Noise.lerp(KELP_LEAST, KELP_MOST, floor.core) * (1.0 - floor.barren);
            final Plant kind = warmth < KELP_COLD ? Plant.KELP_WINTER : Plant.KELP;
            final boolean young = pick < KELP_YOUNG;
            final int shortest = young ? 3 : open;
            if (roll < stand && kelp(plan, index, x, z, open, kind, shortest, young ? (int) (0.7 * open) : open)) {
                return;
            }

            if (pick < 0.6 * floor.forest * floor.barren) {
                life = Plant.URCHINS;
            } else if (warmth < KELP_COLD && open >= 3 && pick > 1.0 - 0.06 * floor.forest) {
                life = Plant.SEAWEED_BUBBLES;
            }
        }

        // 2. The life of each kind of floor.
        if (life == null) {
            switch (floor.bed) {
                case VENT -> {
                    // Dead weed in drifts over the field, crystals among it in cold water, and stalks of dead kelp.
                    final double drifts = 0.5 * s.vent[index] * Noise.smoothstep(-0.3, 0.5, blob);
                    if (roll < 0.05 * s.vent[index] && kelp(plan, index, x, z, open, Plant.KELP_DEAD, 2, 6)) return;

                    if (roll < drifts && warmth < COLD_FLOOR && pick > 0.7) {
                        life = Plant.CRYSTALS;
                    } else if (roll < drifts) {
                        life = tall ? Plant.SEAWEED_DEAD_TALL : Plant.SEAWEED_DEAD;
                    }
                }
                case REEF -> {
                    // A live colony carries its own coral; a dead one dead coral, a little of its own grown back,
                    // and turf.
                    if (floor.growth == null) {
                        life = roll < 0.04 ? Plant.SHELLS : null;
                    } else if (!floor.dead) {
                        life = roll < LIVE_COVER ? coralOf(floor.growth, tall) : null;
                    } else if (roll < DEAD_COVER) {
                        life = coralOf(roll < 0.75 * DEAD_COVER ? Plant.CORAL_DEAD : floor.growth, tall);
                    } else if (roll < DEAD_COVER + 0.12) {
                        life = Plant.SEAWEED_ARID;
                    }
                }
                case LAGOON -> {
                    if (roll < floor.meadow) {
                        life = Plant.SEAGRASS;
                    } else if (pick > 0.97) {
                        life = Plant.SHELLS;
                    }
                }
                case ROCK, CLIFF, KELP -> {
                    // Barnacles in the shallows, weed in clumps, stones fallen about, and here and there a sponge.
                    if (floor.top == Soil.ROCK && waterDepth <= 8 && roll < 0.15) {
                        life = Plant.BARNACLES;
                    } else if (roll < 0.6 * clumps) {
                        life = weed(warmth, tall);
                    } else if (pick < 0.05) {
                        life = rubble(warmth, s.burnt[index]);
                    } else if (waterDepth > 12 && pick > 0.975) {
                        life = warmth < COLD_FLOOR ? Plant.CORAL_BLUE : Plant.CORAL_WHITE;
                    }
                }
                case CANYON -> {
                    // Cold-water coral in thickets down the canyon, as on the heads of real ones.
                    if (waterDepth > 20 && roll < 0.2 * clumps) {
                        life = coralOf(Plant.CORAL_WHITE, tall);
                    } else if (pick < 0.03) {
                        life = rubble(warmth, s.burnt[index]);
                    }
                }
                case TRENCH -> {
                    if (roll < 0.1 * clumps) {
                        life = Plant.CRYSTALS;
                    } else if (pick < 0.03) {
                        life = Plant.RUBBLE_SHALE;
                    } else if (pick > 0.985) {
                        life = Plant.SEAWEED_DEAD;
                    }
                }
                case ABYSS -> {
                    // Quiet, but not empty: nodules, the odd shell and wisps of dead weed.
                    if (roll < 0.008) {
                        life = Plant.RUBBLE_BASALT;
                    } else if (roll < 0.012) {
                        life = Plant.SHELLS;
                    } else if (roll < 0.015) {
                        life = Plant.SEAWEED_DEAD;
                    }
                }
                case SLOPE -> {
                    if (roll < 0.015) {
                        life = rubble(warmth, s.burnt[index]);
                    } else if (roll < 0.025) {
                        life = Plant.SHELLS;
                    } else if (roll < 0.03) {
                        life = Plant.SEAWEED_DEAD;
                    }
                }
                case ASH -> {
                    if (roll < 0.04) {
                        life = Plant.RUBBLE_BASALT;
                    } else if (roll < 0.04 + 0.2 * clumps) {
                        life = weed(warmth, tall);
                    }
                }
                case WARM -> {
                    // Seagrass meadows, clumps of weed with a short stalk of kelp in the thickest away from reefs and
                    // lagoons, and shells.
                    final boolean stalk = roll >= floor.meadow && floor.plain && clumps > 0.5 && pick < 0.1 * clumps;
                    if (stalk && kelp(plan, index, x, z, open, Plant.KELP_ARID, 2, 4)) return;

                    if (roll < floor.meadow) {
                        life = Plant.SEAGRASS;
                    } else if (roll < floor.meadow + 0.6 * clumps) {
                        life = weed(warmth, tall);
                    } else if (pick > 0.965) {
                        life = Plant.SHELLS;
                    }
                }
                case MILD -> {
                    if (roll < floor.meadow) {
                        life = Plant.SEAGRASS;
                    } else if (floor.top == Soil.MOSS && roll < 0.45) {
                        life = weed(warmth, tall);
                    } else if (pick > 0.98) {
                        life = Plant.SHELLS;
                    }
                }
                case COLD -> {
                    if (roll < 0.6 * clumps) {
                        life = weed(warmth, tall);
                    } else if (pick < 0.03) {
                        life = Plant.RUBBLE_SHALE;
                    } else if (pick > 0.99) {
                        life = Plant.SHELLS;
                    }
                }
                default -> {
                }
            }
        }

        // 3. Stones fallen to the foot of a steep rise, on any floor that has nothing else.
        if (life == null && floor.bed != Bed.REEF && floor.bed != Bed.VENT && pick < 0.3) {
            final double rise = rise(s, index);
            if (rise > RUBBLE_RISE && pick < 0.3 * Noise.smoothstep(RUBBLE_RISE, 2.0 * RUBBLE_RISE, rise)) {
                life = rubble(warmth, s.burnt[index]);
            }
        }

        if (life != null) {
            plan.cover[index] = (byte) life.ordinal();
        }
    }

    /**
     * Stands kelp of a kind on a column, {@code shortest} to {@code tallest} blocks tall, its fronds ending KELP_GAP
     * to KELP_GAP + 2 blocks under the top of the open water whatever it would reach. True if there was room for it.
     */
    private boolean kelp(final ChunkPlan plan, final int index, final int x, final int z, final int open,
                         final Plant kind, final int shortest, final int tallest) {
        final int bits = Noise.hash(seed + SEA_SALT + 12, x, z);
        final int canopy = open - KELP_GAP - Math.floorMod(bits, 3);
        final int height = Math.min(canopy, shortest + Math.floorMod(bits >>> 8, Math.max(1, tallest - shortest + 1)));
        if (height < 2) return false;

        plan.cover[index] = (byte) kind.ordinal();
        plan.kelp[index] = (byte) height;
        return true;
    }

    /** The seaweed of water this warm, tall or short. */
    private static Plant weed(final double warmth, final boolean tall) {
        if (warmth >= WARM_FLOOR) return tall ? Plant.SEAWEED_ARID_TALL : Plant.SEAWEED_ARID;
        if (warmth < COLD_FLOOR) return tall ? Plant.SEAWEED_WINTER_TALL : Plant.SEAWEED_WINTER;

        return tall ? Plant.SEAWEED_TALL : Plant.SEAGRASS;
    }

    /** Stones lying on the sea floor: basalt near volcanoes, shale in cold water, else stone. */
    private static Plant rubble(final double warmth, final double burnt) {
        if (burnt > ASH_EDGE) return Plant.RUBBLE_BASALT;

        return warmth < COLD_FLOOR ? Plant.RUBBLE_SHALE : Plant.RUBBLE;
    }

    /**
     * What grows in the water of a swamp. Duckweed lies over it in mats and lily pads in smaller rafts, both
     * thinning out toward their edges, and reeds stand in the shallowest of it. The deeper water of a channel
     * through the swamp is left open.
     */
    private void swampWater(final ChunkPlan plan, final int index, final int x, final int z, final int waterDepth,
                            final double roll) {
        if (waterDepth > SWAMP_ROOTING + 1) return;

        final double reeds = Noise.fbm(seed + 221, x / 15.0, z / 15.0, 2, 0.5);
        if (waterDepth == 1 && roll < 0.45 * Noise.smoothstep(0.05, 0.4, reeds)) {
            plan.cover[index] = (byte) Plant.REEDS_WATER.ordinal();
            return;
        }

        final double mats = Noise.fbm(seed + 222, x / 27.0, z / 27.0, 3, 0.5);
        final double rafts = Noise.fbm(seed + 223, x / 11.0, z / 11.0, 2, 0.5);
        if (roll < 0.8 * Noise.smoothstep(0.05, 0.3, mats)) {
            plan.afloat[index] = (byte) Plant.DUCKWEED.ordinal();
        } else if (roll < 0.5 * Noise.smoothstep(0.1, 0.4, rafts)) {
            plan.afloat[index] = (byte) Plant.LILY.ordinal();
        }
    }

    /**
     * Ice on still water where it is cold enough. The sea's is {@link SeaIce}'s: floes, a cap and what breaks from
     * it, and bergs. A lake, or the water beside a river, freezes as a sheet broken into floes along its edge. The
     * water beneath keeps its level; only its top blocks freeze.
     */
    private void seaIce(final ChunkPlan plan, final Scratch s, final int index, final int x, final int z,
                        final double temperature, final int waterDepth, final boolean sea, final boolean icebergs) {
        final double cold = SEA_ICE_TEMPERATURE - temperature;
        if (sea) {
            final int room = !s.sites.isEmpty() && Structures.occupied(s.sites, x, z) ? WRECK_ROOM : 0;
            ice.freeze(plan, index, x, z, cold, waterDepth, -s.coast[index], icebergs, room, s.floes);
            return;
        }

        // Water warmer than this is open whatever the floes come to, which spares working them out.
        if (cold <= -3.0 * Noise.REACH) return;

        final double floes = Noise.fbm(seed + 208, x / 46.0, z / 46.0, 3, 0.5);
        if (cold + 3.0 * floes > 0.0) {
            plan.iceBelow[index] = (byte) Math.min(waterDepth, cold > 2.5 ? 2 : 1);
            plan.iceAbove[index] = (byte) (cold + 2.0 * floes > 3.5 ? 1 : 0);
            plan.maxSurface = Math.max(plan.maxSurface, plan.water[index] + plan.iceAbove[index]);
        }
    }

    /**
     * The top of a glacier. Above the line where a year's snow outlasts the summer it is firn; below it the ice
     * is bare and banded, with the rock it has carried lying along its edges and gathering toward the snout.
     */
    private Soil glacierTop(final Scratch s, final int index, final int x, final int z, final double warmth,
                            final double drift) {
        if (s.crevasse[index]) return Soil.ICE_CLEAR;
        if (warmth < 1.5 * drift) return Soil.SNOW;

        final double litter = Noise.fbm(seed + 216, x / 9.0, z / 9.0, 2, 0.5);
        final double moraine = s.iceAcross[index] + 0.25 * litter
                + 0.3 * (1.0 - Noise.smoothstep(0.0, MORAINE_RUN, s.iceAlong[index]));
        if (moraine > 0.88) return Soil.SCREE;

        // Bands a few blocks wide that bow down the glacier, darker ice between lighter.
        final double band = s.iceAlong[index] / OGIVE_SPACING + 0.4 * litter;
        return band - Math.floor(band) < 0.3 ? Soil.ICE_CLEAR : Soil.ICE;
    }

    /**
     * Ice on a river. It grows in from the banks, so a beck freezes over first and the middle of a wide river
     * last, and water running down steep ground holds out longest. Old ice by the bank lies under snow; the
     * newest, at the edge of the open water, is clear.
     */
    private void riverIce(final ChunkPlan plan, final int index, final int x, final int z, final double temperature,
                          final double macroSlope, final double inset) {
        final double cold = RIVER_ICE_TEMPERATURE - temperature;
        if (cold <= 0.0) return;

        // The edge of the ice runs out in lobes, with fingers a block or two wide between them.
        final double lobes = 1.0 + 0.55 * Noise.fbm(seed + 213, x / 11.0, z / 11.0, 2, 0.5)
                + 0.35 * Noise.simplex(seed + 214, x / 2.7, z / 2.7);
        final double swift = 1.0 - 0.6 * Noise.smoothstep(0.25, 0.6, macroSlope);
        final double reach = SHORE_ICE * cold * cold * swift * Math.max(0.15, lobes);
        // A column is frozen once the ice has crossed all of it.
        final double from = inset + 0.5;
        if (from >= reach) return;

        final double age = 1.0 - from / reach;
        plan.iceBelow[index] = 1;
        if (age < 0.25) {
            plan.frost[index] = ChunkPlan.ICE_CLEAR;
        } else if (cold > 2.0 && age > 0.5 && drift(x, z) > 0.25 - 0.07 * cold) {
            plan.frost[index] = ChunkPlan.ICE_SNOWY;
        }
    }

    /**
     * Where snow or frost thins out it does so in drifts a few dozen blocks across with ragged edges. The value
     * is mostly within a half either side of zero: added to a threshold, it breaks a line into patches.
     */
    private double drift(final int x, final int z) {
        return 0.85 * Noise.fbm(seed + 211, x / 48.0, z / 48.0, 3, 0.55)
                + 0.12 * Noise.simplex(seed + 212, x / 5.0, z / 5.0);
    }

    /** Strength in [0, 1] of the lava streaks running down a cone at a point. */
    private static double lavaFlow(final Volcano volcano, final double x, final double z) {
        final double dx = x - volcano.x();
        final double dz = z - volcano.z();
        final double distance = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
        final double around = volcano.radius() / 140.0;
        final double down = distance / 900.0;

        return Noise.simplex(volcano.seed() + 7, dx / distance * around + down, dz / distance * around - down) * 0.5 + 0.5;
    }

    /** Gravel, with pebbles here and there; never sand, which shows as odd patches under clear water. */
    private static Soil riverBed(final double macroSlope, final double dither) {
        return dither > (macroSlope > 0.35 ? 0.15 : 0.1) ? Soil.GRAVEL : Soil.PEBBLES;
    }

    /** Stony where the river runs steeply, mud where the ground is wet. */
    private static Soil riverBank(final double macroSlope) {
        return macroSlope > 0.35 ? Soil.GRAVEL : Soil.MUD;
    }

    /** Beaches and shallows: white sand in the tropics, shingle in the cold. */
    private static Soil shoreSand(final double temperature, final Soil cold) {
        if (temperature > 22.0) return Soil.SAND_WHITE;

        return temperature < 3.0 ? cold : Soil.SAND;
    }

    /**
     * The sand of warm dry country: red or yellow over a whole region, the two mixed in clumps where regions
     * meet. Outside desert country the sand weathers out of the rock under it.
     */
    private static Soil warmSand(final Rock rock, final float red, final double mottle) {
        if (red < 0f) return desertSand(rock);

        return red > 0.5 + 0.45 * mottle ? Soil.SAND_RED : Soil.SAND;
    }

    /**
     * True where sand is dark ash: over lava and its rock, and through volcanic country, mixed in clumps with the
     * pale sand along a narrow edge round it.
     */
    private static boolean ashen(final Scratch s, final int index, final Rock rock, final double mottle) {
        return lavaGround(s, index, rock) || s.burnt[index] > ASH_EDGE + ASH_MIX * mottle;
    }

    /** True on the ground or the rock of lava. */
    private static boolean lavaGround(final Scratch s, final int index, final Rock rock) {
        return s.lavaBorder[centre(index)] || rock.volcanic();
    }

    private static void tintToward(final ChunkPlan plan, final int index, final int colour, final double share) {
        plan.tint[index] = 0xff000000 | mix(plan.tint[index] & 0xffffff, colour, share);
    }

    /** Desert sand takes its colour from the rock it weathered out of. */
    private static Soil desertSand(final Rock rock) {
        return switch (rock) {
            case SANDSTONE_RED, CLAY_RED, CLAY_SCARLET, CLAY_PURPLE -> Soil.SAND_RED;
            case CHALK, SANDSTONE_WHITE, CLAY_WHITE, CLAY_BEIGE -> Soil.SAND_WHITE;
            default -> Soil.SAND;
        };
    }

    /** True on the rim of a polygon of salt crust: where the polygon beside it toward +x or +z is another one. */
    private boolean saltRim(final int x, final int z) {
        final long here = saltPolygon(x, z);

        return saltPolygon(x + 1, z) != here || saltPolygon(x, z + 1) != here;
    }

    /** The polygon of salt crust a block lies in: the nearest point of a jittered grid, named by its cell. */
    private long saltPolygon(final int x, final int z) {
        // Bent a little, so the rims do not run dead straight from one corner to the next.
        final double px = x + 1.2 * Noise.simplex(seed + 233, x / 9.0, z / 9.0);
        final double pz = z + 1.2 * Noise.simplex(seed + 234, x / 9.0, z / 9.0);
        final int cellX = Noise.floor(px / SALT_POLYGON);
        final int cellZ = Noise.floor(pz / SALT_POLYGON);
        long nearest = 0L;
        double best = Double.MAX_VALUE;

        for (int j = cellZ - 1; j <= cellZ + 1; j++) {
            for (int i = cellX - 1; i <= cellX + 1; i++) {
                final double dx = px - (i + 0.15 + 0.7 * Noise.hash01(seed + 235, i, j)) * SALT_POLYGON;
                final double dz = pz - (j + 0.15 + 0.7 * Noise.hash01(seed + 236, i, j)) * SALT_POLYGON;
                final double distance = dx * dx + dz * dz;
                if (distance < best) {
                    best = distance;
                    nearest = ((long) i << 32) | (j & 0xffffffffL);
                }
            }
        }

        return nearest;
    }

    private static Soil subsoil(final double temperature, final double moisture) {
        if (temperature < 3.5) return Soil.DIRT_COLD;

        return moisture < 0.34 ? Soil.DIRT_DRY : Soil.DIRT;
    }

    /**
     * How far a place lies inside woodland, before climate, slope and ground are taken into account: above zero
     * it is wooded, more closely as the value rises to about 0.3, and beyond that it lies ever deeper in the
     * forest. Woodland forms in regional tracts with smaller glades inside them; drier country is mostly open
     * and wetter country mostly wooded. It is rain that decides how much of a country is wooded, so its forests
     * lie across the land between rivers as well as along them. A river spreads them only a little, though in
     * country too dry for woods of its own it still wets its banks enough to carry trees along them.
     */
    private double woodland(final int x, final int z, final double moisture, final double waterside) {
        return woodland(seed, settings, x, z, moisture, waterside);
    }

    private static double woodland(final int seed, final Settings settings, final int x, final int z,
                                   final double moisture, final double waterside) {
        final double tract = Noise.fbm(seed + 203, x / 720.0, z / 720.0, 3, 0.5);
        final double glade = Noise.fbm(seed + 206, x / 170.0, z / 170.0, 2, 0.5);
        final double rain = moisture - RIVER_MOISTURE * waterside;

        return tract * 0.85 + glade * 0.35 + (rain - WOODLAND_RAIN) + RIVERSIDE_WOODS * waterside
                + (settings.forestCover - 1.0) * 0.35;
    }

    /**
     * How far woodland closes over dry ground at (x, z), in [0, 1], as a plan works it out but for the shade of
     * slopes and the ground under foot; {@code c} is the column there. Half or more is woodland.
     */
    public static double wooded(final int seed, final Settings settings, final int x, final int z,
                                final Terrain.Column c) {
        final double waterside = Math.exp(-c.riverEdge / 9.0);
        final double moisture = c.moisture + RIVER_MOISTURE * waterside - 0.009 * Math.max(0.0, c.temperature - 18.0);
        final double hardy = c.temperature - ALPINE * Math.max(0, c.ground - settings.seaLevel) / settings.relief()
                + TREE_LINE_WANDER * Noise.fbm(seed + 260, x / 70.0, z / 70.0, 3, 0.5);
        final double woodland = woodland(seed, settings, x, z, moisture, waterside);

        return Noise.smoothstep(0.24, 0.62, moisture) * Noise.smoothstep(TREE_LINE, TREE_LINE + TREE_LINE_BAND, hardy)
                * Noise.smoothstep(0.0, 0.28, woodland) * (1.0 - 0.92 * c.marsh);
    }

    /** The tree that stands most in woodland at (x, z), going by the climate and the stands of each kind; or null. */
    public static Plant tree(final int seed, final int x, final int z, final Terrain.Column c) {
        final double waterside = Math.exp(-c.riverEdge / 9.0);
        final double moisture = c.moisture + RIVER_MOISTURE * waterside - 0.009 * Math.max(0.0, c.temperature - 18.0);
        Plant best = null;
        double strongest = 0.0;
        for (final Plant plant : Plant.TREES) {
            if (!plant.grows(Plant.Niche.ANY) || plant.snowy() || plant.marsh() || plant.heath() != null) continue;

            final double stand = Noise.simplex(seed + 300 + plant.ordinal(), x / 310.0, z / 310.0) * 0.5 + 0.5;
            final double weight = plant.suitability(c.temperature, moisture, waterside) * (0.25 + 1.5 * stand * stand);
            if (weight > strongest) {
                strongest = weight;
                best = plant;
            }
        }

        return best;
    }

    /**
     * The kind of warm dry open country a column lies in, or null. The warmth and moisture it goes by wander with
     * regional noise, so the kinds do not lie in plain bands along the climate of the map; a dither frays the
     * lines between them by a block or two. Woodland keeps its tracts.
     */
    private Dryland dryland(final int x, final int z, final double temperature, final double moisture,
                            final double wooded, final double dither) {
        if (temperature < STEPPE_COOLEST - DRYLAND_WANDER || moisture > SAVANNA_WETTEST + 0.04
                || wooded > 0.35 + 0.1 * dither) {
            return null;
        }

        final double warmth = temperature + 0.1 * dither
                + DRYLAND_WANDER * Noise.fbm(seed + 251, x / DRYLAND_REGION, z / DRYLAND_REGION, 2, 0.5);
        if (warmth < STEPPE_COOLEST) return null;

        final double damp = moisture + 0.003 * dither + 0.04 * Noise.fbm(seed + 252, x / 700.0, z / 700.0, 2, 0.5);
        if (warmth >= SCRUB_COOLEST && damp < SCRUB_WETTEST) return Dryland.XERIC;
        if (warmth >= SAVANNA_COOLEST) return damp < SAVANNA_WETTEST ? Dryland.SAVANNA : null;

        return warmth >= STEPPE_COOLEST && damp < STEPPE_WETTEST ? Dryland.STEPPE : null;
    }

    /** The colour a kind of dry country turns its grass, in swathes between two shades. */
    private int drylandTint(final Dryland kind, final int x, final int z) {
        final double swathe = Noise.smoothstep(-0.3, 0.3, Noise.fbm(seed + 253, x / 90.0, z / 90.0, 2, 0.5));

        return mix(kind.tintFrom, kind.tintTo, swathe);
    }

    /** Where stony ground shows through heath: patches a dozen or two blocks across. */
    private double heathGround(final int x, final int z) {
        return Noise.fbm(seed + 217, x / 19.0, z / 19.0, 3, 0.5);
    }

    /**
     * The colour cold open country turns the grass at a point, drifting from one of its colours to the next.
     * {@code fell} and {@code moor} say how far it is of those kinds; what is left of one is red heath.
     */
    private int heathTint(final int x, final int z, final double fell, final double moor) {
        final double swathe = Noise.fbm(seed + 218, x / 64.0, z / 64.0, 3, 0.5) * 1.6 + 1.0;
        final double at = Noise.clamp(swathe, 0.0, 1.999);
        final int from = (int) at;
        final double along = Noise.smoothstep(0.25, 0.75, at - from);

        int tint = mix(HEATH_TINTS[0][from], HEATH_TINTS[0][from + 1], along);
        if (fell > 0.0) {
            final int straw = mix(HEATH_TINTS[1][from], HEATH_TINTS[1][from + 1], along);
            tint = mix(tint, straw, fell / Math.max(1e-6, 1.0 - moor));
        }

        return moor > 0.0 ? mix(tint, mix(HEATH_TINTS[2][from], HEATH_TINTS[2][from + 1], along), moor) : tint;
    }

    /**
     * The climate of a column's country, for its weather and sounds: that of its habitat where the habitat has one,
     * else hot where the climate is arid, cold where it is cold at sea level, and temperate otherwise. Mountains,
     * shores and plains thus take the climate of the country they lie in, however cold their tops.
     */
    private byte zone(final Habitat habitat, final double arid, final int x, final int z) {
        return switch (habitat) {
            case DESERT, SAVANNA, SCRUB -> ChunkPlan.HOT;
            case TUNDRA, TAIGA, GLACIER -> ChunkPlan.COLD;
            case VOLCANO, WASTES, ISLAND_SHORE, ISLAND_FOREST, JUNGLE -> ChunkPlan.VOLCANIC;
            // The open sea goes by the warmth of its water, not by how dry the country is.
            case OPEN_OCEAN -> {
                final double warmth = seaLevelWarmth(x, z, Seas.REEF_COOLEST, ZONE_COLD);
                if (warmth >= Seas.REEF_COOLEST) yield ChunkPlan.HOT;

                yield warmth < ZONE_COLD ? ChunkPlan.COLD : ChunkPlan.TEMPERATE;
            }
            default -> {
                if (arid > ZONE_ARID) yield ChunkPlan.HOT;

                yield seaLevelWarmth(x, z, ZONE_COLD, ZONE_COLD) < ZONE_COLD ? ChunkPlan.COLD : ChunkPlan.TEMPERATE;
            }
        };
    }

    /**
     * A column's temperature at sea level, for telling which side of two lines it lies on. Where its latitude
     * alone puts it further from both than a region can run warmer or colder, that is given in its place: it
     * lies on the same side of each, and the region's noise is spared.
     */
    private double seaLevelWarmth(final int x, final int z, final double line, final double other) {
        final double zonal = Climate.seaLevelTemperature(settings, z);
        final double reach = Climate.reach(settings);
        if (Math.abs(zonal - line) > reach && Math.abs(zonal - other) > reach) return zonal;

        return Climate.temperature(settings, seed, x, z, 0.0);
    }

    private Habitat habitat(final boolean nearCoast, final int aboveSea, final double temperature, final double moisture,
                            final double macroSlope, final double canopy, final double wooded, final Dryland dryland) {
        if (nearCoast && aboveSea < 6) return Habitat.SHORE;
        if (temperature < -2.0) return Habitat.TUNDRA;
        if (macroSlope > 0.45 || aboveSea > settings.relief() * 0.45) return Habitat.MOUNTAIN;
        if (moisture < 0.2 && temperature > 10.0) return Habitat.DESERT;
        if (dryland != null) {
            return switch (dryland) {
                case STEPPE -> Habitat.STEPPE;
                case SAVANNA -> Habitat.SAVANNA;
                case XERIC -> Habitat.SCRUB;
            };
        }

        if (temperature > 21.0 && moisture > 0.8) return Habitat.JUNGLE;
        // Cold country sounds of its trees only where it has them.
        if (temperature < 4.0) return wooded > 0.3 ? Habitat.TAIGA : Habitat.TUNDRA;
        if (canopy > 0.4) return Habitat.FOREST;

        return Habitat.PLAINS;
    }

    private void features(final ChunkPlan plan, final Scratch s, final int originX, final int originZ) {
        final int minCellX = Math.floorDiv(originX, SITE_SPACING);
        final int maxCellX = Math.floorDiv(originX + ChunkPlan.SIZE - 1, SITE_SPACING);
        final int minCellZ = Math.floorDiv(originZ, SITE_SPACING);
        final int maxCellZ = Math.floorDiv(originZ + ChunkPlan.SIZE - 1, SITE_SPACING);
        for (int cellZ = minCellZ; cellZ <= maxCellZ; cellZ++) {
            for (int cellX = minCellX; cellX <= maxCellX; cellX++) {
                // 1. Each world-aligned cell owns one candidate site, so chunks agree without coordination.
                final int hash = Noise.hash(seed + 211, cellX, cellZ);
                final int lx = cellX * SITE_SPACING + Math.floorMod(hash, SITE_SPACING) - originX;
                final int lz = cellZ * SITE_SPACING + Math.floorMod(hash >>> 8, SITE_SPACING) - originZ;
                if (lx < 0 || lz < 0 || lx >= ChunkPlan.SIZE || lz >= ChunkPlan.SIZE) continue;

                final int index = ChunkPlan.index(lx, lz);
                if (plan.lava[index] != Terrain.NO_WATER) continue;
                if (Structures.occupied(s.sites, originX + lx, originZ + lz)) continue;
                if (world.caves.mouth(originX + lx, originZ + lz)) continue;

                // The sea has life of its own on its floor. Elsewhere nothing roots under water but the trees of a
                // swamp, and they only where it is shallow.
                final Niche niche = s.niche[index];
                final boolean wet = plan.water[index] != Terrain.NO_WATER;
                if (wet && s.bed[index] >= 0) {
                    seaFeature(plan, s, index, originX + lx, originZ + lz, cellX, cellZ, hash);
                    continue;
                }

                final boolean mire = niche == Niche.SWAMP;
                if (wet && (!mire || plan.water[index] - plan.ground[index] > SWAMP_ROOTING)) continue;

                final int x = originX + lx;
                final int z = originZ + lz;
                // A tree in the water stands with its foot at the surface and its roots going down to the bed.
                final int y = wet ? plan.water[index] : plan.ground[index];
                final double roll = Noise.hash01(seed + 212, cellX, cellZ);
                final double choice = Noise.hash01(seed + 213, cellX, cellZ);
                final double moisture = s.moisture[index];
                final double canopy = s.canopy[index];
                final Soil top = Soil.VALUES[plan.top[index]];
                // Snow holds to ground too steep for anything to root in.
                // The slope of a bed under water is nothing to a tree that stands in it.
                final boolean rooted = s.ice[index] == 0f && (wet || s.slope[index] < 1.0) && (top.tinted || mire
                        || top == Soil.NEEDLES || top == Soil.SNOW || top == Soil.SAND || top == Soil.SAND_RED
                        || top == Soil.SAND_WHITE || top == Soil.DIRT_DRY || top == Soil.ASH || top == Soil.GRAVEL_MOSSY
                        || top == Soil.GRAVEL_SAND && s.dryland[index] != null);
                final Dryland dryland = s.dryland[index];
                final double scrub = s.scrub[index];
                // Marsh plants need marsh ground under them, not only marsh round about.
                final double marsh = s.marshy[index] ? s.marsh[index] : 0.0;
                final double moor = s.moor[index] * (1.0 - marsh);
                final boolean beach = Habitat.VALUES[plan.habitat[index]] == Habitat.SHORE && !top.tinted;

                // 2. Trees, shrubs and loose boulders each have their own band of the roll, so a site whose tree or
                // shrub cannot stand there stays empty.
                // Scrub has a tree here and there, and none of them grows tall. A moor has copses besides.
                final double open = top.tinted ? 0.005 * Noise.smoothstep(0.3, 0.6, moisture) : 0.02;
                final double copse = moor > 0.0
                        ? Noise.smoothstep(0.0, 0.3, Noise.fbm(seed + 229, x / 60.0, z / 60.0, 2, 0.5))
                        : 0.0;
                final double sparse = Noise.lerp(0.012, 0.008 + MOOR_COPSE * copse, moor);
                // Above the tree line nothing grows to a tree, and for some way below it none grows tall.
                final double line = s.hardy[index];
                final double numbers = Noise.smoothstep(TREE_LINE, TREE_LINE + TREE_LINE_BAND, line);
                final double height = (plan.ground[index] - settings.seaLevel) / settings.relief();
                final double stature = (0.3 + 0.7 * numbers)
                        * (1.0 - HIGH_GROWTH_LOSS * Noise.smoothstep(0.05, 0.45, height));
                // Next to nothing roots in a sand sea, and no loose rock lies on it.
                final double firm = 1.0 - 0.95 * s.dunes[index];
                // Dry country has trees of its own few, whatever its ground: full-grown and far apart on a savanna.
                final double alone = dryland != null ? dryland.lone
                        : Noise.lerp(open, sparse, Math.max(scrub, marsh)) * Noise.lerp(1.0, OPEN_GROWTH, scrub);
                final double lone = beach ? 0.0 : numbers * firm * alone;
                // Swamp trees are broad, so few of them close the canopy; they stand in groves with pools between.
                final double groves = mire ? Noise.fbm(seed + 224, x / 70.0, z / 70.0, 2, 0.5) : 0.0;
                final double stand = mire
                        ? SWAMP_TREES * (0.15 + 0.85 * Noise.smoothstep(-0.35, 0.15, groves)) * (wet ? 0.75 : 1.0)
                        : canopy * 0.42 + lone;
                final double treeChance = stand * settings.treeDensity;
                if (rooted && roll < treeChance) {
                    final int plant = pick(Plant.TREES, s, index, top == Soil.SNOW, marsh, choice, x, z);
                    if (plant >= 0) {
                        final double fertility = Noise.clamp(moisture, 0.0, 1.0);
                        // A forest is young growth at its edge and old growth deep inside. A tree standing alone
                        // in open country, or in a swamp, is as old as it happens to be; on a savanna, mostly old.
                        final boolean savanna = dryland == Dryland.SAVANNA;
                        final double depth = mire || savanna || canopy <= 0.0 ? 1.0 : s.depth[index];
                        final double aged = Math.pow(Noise.hash01(seed + 214, cellX, cellZ),
                                (1.5 - 0.7 * fertility) * (1.5 - 0.7 * depth));
                        final double age = savanna ? 0.6 + 0.4 * aged : aged;
                        final float maturity = (float) (age * (EDGE_GROWTH + (1.0 - EDGE_GROWTH) * depth) * stature
                                * (1.0 - 0.6 * Math.max(scrub * (1.0 - 0.5 * moor), 0.6 * marsh))
                                * (dryland == Dryland.XERIC ? 0.6 : 1.0));
                        plan.features.add(new Feature(x, y, z, Plant.VALUES[plant], null, maturity, hash));
                        continue;
                    }
                }

                // A swamp has no thickets and no loose rock.
                if (mire) continue;

                // Thickets go a little higher than trees do.
                final double thickets = Noise.smoothstep(TREE_LINE - 3.0, TREE_LINE + 1.0, line);
                final double thicket = dryland != null ? dryland.shrubs
                        : Noise.lerp(0.03 * Noise.smoothstep(0.12, 0.5, moisture), 0.13 * OPEN_GROWTH, scrub);
                final double shrubChance = treeChance + thickets * firm * thicket;
                if (rooted && !beach && s.slope[index] < 0.8 && roll < shrubChance) {
                    final int plant = pick(Plant.SHRUBS, s, index, top == Soil.SNOW, marsh, choice, x, z);
                    if (plant >= 0) {
                        plan.features.add(new Feature(x, y, z, Plant.VALUES[plant], null, (float) choice, hash));
                        continue;
                    }
                }

                final double rockiness = Noise.smoothstep(0.25, 0.8, s.slope[index]) + Noise.smoothstep(0.2, 0.6, s.macroSlope[index]);
                final double scree = 0.02 * rockiness * (1.0 - ARID_SCREE_LOSS * s.arid[index]);
                final double boulderChance = shrubChance + firm * (0.004 + scree);
                if (!beach && s.slope[index] < 1.2 && roll >= shrubChance && roll < boulderChance) {
                    plan.features.add(new Feature(x, y, z, null, plan.rock(index, y), (float) choice, hash));
                }
            }
        }
    }

    /**
     * The prefab standing on a sea column's site, if any, by its floor: coral heads thick down a reef's front, sparse
     * in lagoons and on warm sand, sponges and shelf coral in cooler water, giant coral trees on warm deep slopes,
     * the same on seamounts, vents in their fields, rocks lying about and, very rarely, a whale fall on the abyss.
     * Nothing stands on a chimney, in a canyon or on a blue hole's walls, nor where the water over it has no room for
     * the kind.
     */
    private void seaFeature(final ChunkPlan plan, final Scratch s, final int index, final int x, final int z,
                            final int cellX, final int cellZ, final int hash) {
        final Bed bed = BEDS[s.bed[index]];
        if (bed == Bed.CHIMNEY || bed == Bed.CANYON) return;
        if (s.blueHole[index] > 0f && (bed != Bed.HOLE || plan.top[index] != Soil.MUD.ordinal())) return;

        // 1. What each floor grows, from one roll per site: heads below their share, trees and rocks above it.
        final double roll = Noise.hash01(seed + SEA_SALT + 13, cellX, cellZ);
        final double choice = Noise.hash01(seed + SEA_SALT + 14, cellX, cellZ);
        final double warmth = s.warmth[index];
        final boolean warm = warmth >= Seas.REEF_COOLEST;
        final int surface = plan.water[index] - Math.max(0, plan.iceBelow[index]);
        final int depth = surface - plan.ground[index];
        final boolean level = s.slope[index] <= SEA_LEVEL_FLOOR;
        final boolean seamount = bed != Bed.REEF && bed != Bed.LAGOON && bed != Bed.VENT && bed != Bed.HOLE
                && bed != Bed.ABYSS && bed != Bed.TRENCH && s.seamount[index] >= 0.5f;
        Plant kind = null;
        if (seamount) {
            if (warm && roll > 1.0 - 0.03) {
                kind = Plant.CORAL_TREE;
            } else if (roll < (warm ? 0.15 : 0.08)) {
                kind = coralHead(warm, choice, depth, level);
            }
        } else {
            switch (bed) {
                case REEF -> {
                    if (warm && roll > 1.0 - 0.02) {
                        kind = Plant.CORAL_TREE;
                    } else if (roll < (s.live[index] ? 0.4 : 0.25)) {
                        kind = head(REEF_HEADS, choice, depth, level);
                    }
                }
                case LAGOON -> {
                    if (roll < 0.04) {
                        kind = head(LAGOON_HEADS, choice, depth, level);
                    }
                }
                case WARM -> {
                    final boolean sandy = depth >= 15 && depth <= 40;
                    if (roll < (sandy ? 0.05 : 0.01)) {
                        kind = head(sandy ? SAND_HEADS : LAGOON_HEADS, choice, depth, level);
                    }
                }
                case ROCK, CLIFF -> {
                    final double heads = warm ? 0.12 : warmth < COLD_FLOOR ? 0.02 : 0.05;
                    if (warm && roll > 1.0 - 0.02) {
                        kind = Plant.CORAL_TREE;
                    } else if (roll < heads) {
                        kind = coralHead(warm, choice, depth, level);
                    } else if (roll < heads + 0.03) {
                        kind = Plant.SEA_ROCK;
                    }
                }
                case KELP -> {
                    if (roll < 0.04) {
                        kind = head(COOL_HEADS, choice, depth, level);
                    } else if (roll < 0.06) {
                        kind = Plant.SEA_ROCK;
                    }
                }
                case MILD, COLD -> {
                    final double heads = bed == Bed.COLD ? 0.015 : depth >= 8 ? 0.01 : 0.0;
                    if (roll < heads) {
                        kind = head(COOL_HEADS, choice, depth, level);
                    } else if (roll < heads + 0.005) {
                        kind = Plant.SEA_ROCK;
                    }
                }
                case SLOPE -> {
                    if (warm && roll > 1.0 - 0.01) {
                        kind = Plant.CORAL_TREE;
                    } else if (warm && roll < 0.02) {
                        kind = head(REEF_HEADS, choice, depth, level);
                    } else if (roll < 0.004) {
                        kind = Plant.SEA_ROCK;
                    }
                }
                case VENT -> {
                    // Not on the glowing cracks, which are kept clear.
                    if (plan.top[index] != Soil.LAVA_CRUST.ordinal() && roll < 0.25 * s.vent[index]) {
                        kind = Plant.VENT;
                    }
                }
                case ABYSS -> {
                    if (roll < WHALE_FALLS) {
                        kind = Plant.WHALE_FALL;
                    } else if (roll < 0.003) {
                        kind = Plant.SEA_ROCK;
                    }
                }
                case TRENCH -> {
                    if (roll < 0.004) {
                        kind = Plant.SEA_ROCK;
                    }
                }
                case ASH -> {
                    if (depth <= 16 && roll < 0.03) {
                        kind = Plant.SHORE_ROCK;
                    }
                }
                case HOLE -> {
                    if (warm && roll < 0.08) {
                        kind = Plant.CORAL_GLOW;
                    }
                }
                default -> {
                }
            }
        }

        if (kind == null || kind.wide() && !level) return;

        // 2. Set on the ground: a wide prefab at the lowest ground round its site and a block into it, so it stands
        // on the floor all round; a skeleton sunk into the ooze. It needs the room over it.
        int y = plan.ground[index];
        if (kind == Plant.WHALE_FALL) {
            y -= WHALE_SINK + Math.floorMod(hash >>> 16, 3);
        } else if (kind.wide()) {
            y -= 1 + (int) Math.ceil(drop(s, index));
        }

        if (y + kind.tallest() + SEA_HEADROOM > surface) return;

        final float colours = warmth >= Seas.REEF_COOLEST ? 0.85f : warmth >= TEMPERATE_SEA ? 0.5f : 0.15f;
        plan.features.add(new Feature(x, y, z, kind, null, colours, hash));
    }

    /** A set of coral heads, each kind with its share of them. */
    private record Heads(Plant[] kinds, double[] shares) {}

    /** One of a reef's coral heads in warm water, else one of cooler water's sponges and shelf coral. */
    private static Plant coralHead(final boolean warm, final double choice, final int depth, final boolean level) {
        return head(warm ? REEF_HEADS : COOL_HEADS, choice, depth, level);
    }

    /**
     * One of a set of coral heads by their shares, from those that have room under the water and, off level floor,
     * those that are not wide. Null where none has.
     */
    private static Plant head(final Heads heads, final double choice, final int depth, final boolean level) {
        final Plant[] kinds = heads.kinds();
        final double[] shares = heads.shares();
        double total = 0.0;
        for (int i = 0; i < kinds.length; i++) {
            total += fits(kinds[i], depth, level) ? shares[i] : 0.0;
        }

        if (total <= 0.0) return null;

        double left = choice * total;
        for (int i = 0; i < kinds.length; i++) {
            if (!fits(kinds[i], depth, level)) continue;

            left -= shares[i];
            if (left < 0.0) return kinds[i];
        }

        return null;
    }

    private static boolean fits(final Plant kind, final int depth, final boolean level) {
        return kind.tallest() + SEA_HEADROOM <= depth && (level || !kind.wide());
    }

    /**
     * Roulette selection weighted by climate suitability. A per-species low-frequency field makes stands of one
     * species cluster instead of mixing uniformly. Returns a {@link Plant} ordinal or -1 when nothing can grow.
     *
     * @param index the column of the chunk the plant is for
     * @param marsh how far the ground there is marsh, for the plants of marsh
     */
    private int pick(final Plant[] candidates, final Scratch s, final int index, final boolean snow, final double marsh,
                     final double choice, final int x, final int z) {
        final Niche niche = s.niche[index];
        final double scrub = s.scrub[index];
        final double fell = s.fell[index];
        final double moor = s.moor[index];
        final double temperature = s.temperature[index];
        final double moisture = s.moisture[index];
        final double waterside = s.waterside[index];
        final Dryland dryland = s.dryland[index];
        // Reeds stand right at the water: beside it, or on a river's bank.
        final boolean watered = s.waterline[index] || waterside > REED_WATERSIDE;
        double total = 0.0;
        double strongest = 0.0;

        for (int i = 0; i < candidates.length; i++) {
            final Plant plant = candidates[i];
            final boolean grows = plant.grows(niche) && (snow || !plant.snowy()) && (watered || !plant.atWater());
            double weight = grows ? plant.suitability(temperature, moisture, waterside) : 0.0;
            final Plant.Heath heath = plant.heath();
            if (heath != null) {
                final double share = switch (heath) {
                    case ANY -> 1.0;
                    case RED -> 1.0 - fell - moor;
                    case FELL -> fell;
                    case MOOR -> moor;
                };
                weight *= (0.1 + 0.9 * scrub) * (0.03 + 0.97 * share);
            }
            // Marsh plants take most of a marsh for themselves and none of anything else.
            weight *= plant.marsh() ? marsh : 1.0 - 0.8 * marsh;
            weight *= plant.share(dryland);
            if (weight > 0.0 && plant.form != Plant.Form.COVER) {
                final double stand = Noise.simplex(seed + 300 + plant.ordinal(), x / 310.0, z / 310.0) * 0.5 + 0.5;
                weight *= 0.25 + 1.5 * stand * stand;
            } else if (weight > 0.0 && plant.clumps()) {
                final double patch = Noise.simplex(seed + 300 + plant.ordinal(), x / 33.0, z / 33.0) * 0.5 + 0.5;
                weight *= 0.1 + 2.4 * patch * patch * patch;
            }

            s.weights[i] = weight;
            total += weight;
            strongest = Math.max(strongest, weight);
        }

        if (total < 0.05) return -1;

        // Marginal species drop out, so communities stay coherent yet still blend where ranges overlap.
        final double cutoff = candidates[0].form == Plant.Form.COVER ? 0.0 : MARGINAL_SHARE * strongest;
        total = 0.0;
        for (int i = 0; i < candidates.length; i++) {
            if (s.weights[i] < cutoff) {
                s.weights[i] = 0.0;
            }
            total += s.weights[i];
        }

        double target = choice * total;
        for (int i = 0; i < candidates.length; i++) {
            target -= s.weights[i];
            if (target <= 0.0) return candidates[i].ordinal();
        }

        return candidates[candidates.length - 1].ordinal();
    }

    /** Grass colour as a continuous function of climate, ARGB. */
    public static int tint(final double temperature, final double moisture) {
        final double dry = Noise.clamp((0.55 - moisture) / 0.4, 0.0, 1.0);
        final double cold = Noise.clamp((6.0 - temperature) / 12.0, 0.0, 1.0);
        final double lush = Noise.clamp((temperature - 18.0) / 10.0, 0.0, 1.0) * Noise.clamp((moisture - 0.6) / 0.4, 0.0, 1.0);

        int color = 0x5b9e28;
        color = mix(color, 0xa9a24a, dry);
        color = mix(color, 0x6c8f5e, cold * 0.8);
        color = mix(color, 0x2f8a2a, lush * 0.7);

        return 0xff000000 | color;
    }

    private static int mix(final int a, final int b, final double t) {
        final int r = (int) Noise.lerp((a >> 16) & 255, (b >> 16) & 255, t);
        final int g = (int) Noise.lerp((a >> 8) & 255, (b >> 8) & 255, t);
        final int bl = (int) Noise.lerp(a & 255, b & 255, t);

        return (r << 16) | (g << 8) | bl;
    }
}
