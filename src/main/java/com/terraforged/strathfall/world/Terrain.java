package com.terraforged.strathfall.world;

import com.terraforged.strathfall.world.MacroMap.Volcano;

import java.util.Arrays;

/**
 * Block-resolution terrain: the simulated map interpolated and roughened with small-scale detail, then conformed
 * to the vector rivers so channels, banks and water levels agree exactly.
 */
public final class Terrain {
    public static final int NO_WATER = Integer.MIN_VALUE;
    /** A river no higher than this above the sea may fall into it sideways instead of being banked. */
    private static final double SPILL_LEVEL = 3.0;
    /** Thickness of the beds that stand out as benches and cliffs in tablelands. */
    private static final double STRATA_STEP = 11.0;
    /** Height of the low terraces that level out basin floors. */
    private static final double FIELD_STEP = 3.0;
    /** Height of the tallest knolls on open ground. */
    private static final double HILL_HEIGHT = 20.0;
    /** Height of the peak that tops a few fells, as a share of the height of the fell it stands on. */
    private static final double PEAK_SHARE = 1.3;
    /** Height of the swells of rolling country, as a share of the height of a fell. */
    private static final double SWELL_SHARE = 0.42;
    /** A fell rises to its full height over this distance from a river, which leaves a wide valley floor. */
    private static final double DALE_WIDTH = 64.0;
    /** Thickness of the hard beds that crop out along a fellside as a line of crags. */
    private static final double SCAR_STEP = 9.0;
    /** Share of those beds that do crop out. */
    private static final double SCAR_SHARE = 0.3;
    private static final double MAX_CRATER_DEPTH = 26.0;
    /** Depth of the chutes that run straight down steep ground, where water and falling rock wear it away. */
    private static final double CHUTE_DEPTH = 5.5;
    /** Chutes are worked out for this many directions of slope and blended between the nearest two. */
    private static final int CHUTE_HEADINGS = 8;
    /** Height of the rock bands that steep mountainsides break into: a cliff, then a ledge. */
    private static final double CRAG_STEP = 8.0;
    /** How far, in blocks, a cliff line is pushed in and out to break it into buttresses and alcoves. */
    private static final double BUTTRESS_REACH = 8.0;
    /** A lake deepens by this much for every block its bed lay below the shoreline, down to MAX_LAKE_DEPTH. */
    private static final double LAKE_STEEPNESS = 2.0;
    private static final double MAX_LAKE_DEPTH = 14.0;
    /**
     * A swamp is a lake with a block or two of water over its bed, and hummocks standing just clear of the water
     * wherever a noise of this many blocks is above HUMMOCK. Its ground goes on up the shore for SWAMP_FRINGE
     * blocks above the rim.
     */
    private static final double MIRE_SCALE = 24.0;
    private static final double HUMMOCK = 0.16;
    private static final double SWAMP_FRINGE = 3.0;
    /**
     * Marsh lies in tracts: where a slow noise is above MARSH_TRACT in cool and temperate country, and above
     * MARSH_TRACT_COLD where it is cold enough for tundra, which makes it rarer there. It keeps to ground no
     * steeper than MARSH_SLOPE, between MARSH_COLDEST and MARSH_WARMEST degrees, and no drier than MARSH_DRIEST.
     */
    private static final double MARSH_TRACT = 0.26;
    private static final double MARSH_TRACT_COLD = 0.34;
    private static final double MARSH_SLOPE = 0.08;
    private static final double MARSH_COLDEST = -3.5;
    private static final double MARSH_WARMEST = 14.5;
    private static final double MARSH_DRIEST = 0.38;
    /**
     * How marshy a place is runs on one scale, {@link #marshLie}, in the units of the tract noise. At nothing and
     * above, the ground stands at the marsh's level; it comes to that level over MARSH_EASE below nothing. Marsh
     * soil comes in over MARSH_SOIL above nothing, so that wherever there is marsh to see the ground can hold a
     * pool.
     */
    private static final double MARSH_EASE = 0.06;
    private static final double MARSH_SOIL = 0.04;
    /** The strongest the tract counts for, and what any one thing that rules marsh out takes off: more than all of it. */
    private static final double MARSH_STRONGEST = 0.45;
    private static final double MARSH_RULED_OUT = 0.8;
    /**
     * Beside a marsh hills lose this share of their height, and less the further from it, out to this many map
     * cells. A hill comes down to a marsh over that whole width, and so never as a bank steep enough to bare rock.
     */
    private static final double MARSH_WEAR = 0.85;
    private static final int MARSH_APRON = 7;
    /**
     * Marsh lies round the foot of a hill and not through it: ground still standing this far above the marsh's
     * level is no longer all marsh, and by MARSH_HILL it is left as it was.
     */
    private static final double MARSH_KNOLL = 1.0;
    private static final double MARSH_HILL = 4.0;
    /** Marsh keeps clear of lakes, volcanic and sheer ground and ice, and is free of them this many map cells away. */
    private static final int MARSH_ROOM = 6;
    /** Pools lie where their noise is above this, and the marsh's outskirts reach only MARSH_SKIRT beyond a pool. */
    private static final double POND = 0.16;
    private static final double MARSH_SKIRT = 0.25;
    /** Pools, and marsh with them, keep this far out of a river's valley, as {@link RiverNetwork.Sample#detail} has it. */
    private static final double POND_DETAIL = 0.97;
    /** Ground is kept up to hold pools in as far as this, further into the valley than any pool's neighbour lies. */
    private static final double POND_HOLD = 0.75;
    /**
     * Basalt cools into six-sided columns. Each is this many blocks from its middle to a corner, which makes it
     * about four blocks across, and has a level top of its own.
     */
    private static final double COLUMN_SIZE = 2.3;
    /**
     * Desert landforms belong to country no wetter than DESERT_WETTEST and no cooler than DESERT_COOLEST, on
     * ground gentler than DESERT_SLOPE and more than DESERT_COAST blocks from the sea.
     */
    private static final double DESERT_WETTEST = 0.38;
    private static final double DESERT_COOLEST = 11.0;
    private static final double DESERT_SLOPE = 0.3;
    private static final double DESERT_COAST = 70.0;
    /**
     * Mesas stand this high above the desert floor. In the driest red country the rock stands in taller,
     * round-topped massifs instead, cut through by narrow canyons.
     */
    private static final double MESA_HEIGHT = 34.0;
    private static final double MASSIF_HEIGHT = 74.0;
    /**
     * A mesa's side is broken by a ledge at every bed this thick. The face between two ledges takes up this share
     * of the bed either side of its middle, so it is a steep slope and not a wall.
     */
    private static final double MESA_BED = 8.5;
    private static final double MESA_RISER = 0.32;
    /** Mesas and badlands come down to the level of a river or lake over this many blocks from its water. */
    private static final double TALL_FADE = 110.0;
    /** Share of the rise of a mesa's side that its ledges take up gradually, so they tilt and are not level shelves. */
    private static final double LEDGE_SLOPE = 0.4;
    /** A butte stands about this share of the height of the mesas beside it. */
    private static final double BUTTE_SHARE = 0.7;
    /**
     * Stone forest: limestone in warm wet country, at least KARST_WARMTH degrees and KARST_RAIN moisture,
     * weathered into blades and pillars that stand up to KARST_HEIGHT blocks out of level ground.
     */
    private static final double KARST_WARMTH = 16.0;
    private static final double KARST_RAIN = 0.62;
    private static final double KARST_HEIGHT = 26.0;
    /**
     * Low karst country is tower karst instead: limestone towers up to TOWER_HEIGHT blocks tall, about
     * TOWER_SPACING blocks apart, standing out of level ground. Karst country more than TOWER_LOWLAND blocks
     * above the sea is mostly stone forest.
     */
    private static final double TOWER_HEIGHT = 78.0;
    private static final double TOWER_SPACING = 84.0;
    private static final double TOWER_LOWLAND = 45.0;
    /**
     * Badlands: soft banded clays in semi-arid country no cooler than BADLAND_COOLEST degrees, standing up to
     * BADLAND_HEIGHT blocks above the ground round them and cut through by branching gullies. They keep drier
     * than marsh ever is, so the two never meet.
     */
    private static final double BADLAND_COOLEST = 8.0;
    private static final double BADLAND_HEIGHT = 26.0;
    /** Crest to crest across a field of dunes, and how high the tallest of them stand. */
    private static final double DUNE_SPACING = 72.0;
    private static final double DUNE_HEIGHT = 16.0;
    /** Share of the way from one crest to the next that a dune's steep lee face takes up. */
    private static final double DUNE_LEE = 0.33;
    /** The sand sea is gone where the broad slope of the country reaches this. */
    private static final double DUNE_SLOPE = 0.2;
    /** Red country gives way to yellow, in its sand and its rock, over this much of the tint noise either side. */
    private static final double RED_BLEND = 0.05;
    /** Red and yellow desert country each lie in regions about this many blocks across. */
    private static final double RED_REGION = 4200.0;
    /** The rock of warm dry country reaches this much moisture past the wettest desert, fading out as it goes. */
    private static final double ARID_REACH = 0.12;
    /**
     * Lava fields run out from the foot of a cone in tongues, the longest of them this many cone radii. The
     * rest of a lava province lies under the rock of the country round it.
     */
    private static final double LAVA_REACH = 0.8;
    /** Where the map says a lava shelf ends; the weight is one on the shelf and a half in the sea beside it. */
    private static final double SHELF_EDGE = 0.75;
    /**
     * The shelf of an active volcano is split by fissures with lava standing in them: the lava this far below
     * the level of the shelf, and the floor of the fissure this far below the lava.
     */
    private static final double FISSURE_DROP = 4.0;
    private static final double FISSURE_DEPTH = 3.0;
    /**
     * The rim of a shelf and the sea beyond it are kept clear of columns within this many blocks of a river,
     * so its mouth stays open.
     */
    static final double MOUTH_ROOM = 24.0;
    /**
     * Land within this many blocks of the sea's edge is eased down to meet it, so most shores slope into the
     * shallows: the ground is let down to a beach rising about SHORE_RISE blocks a block from the water, and comes
     * back up to its own height across the band.
     */
    private static final double SHORE_BAND = 40.0;
    private static final double SHORE_RISE = 0.2;
    /**
     * Tablelands, and headlands where the coast stands high, keep their height to the sea and end in cliffs. The
     * coast is high enough for one from CLIFF_LOW blocks and fully so at CLIFF_HIGH, so a cliff is never a step.
     */
    private static final double CLIFF_LOW = 6.0;
    private static final double CLIFF_HIGH = 12.0;
    /**
     * Beaches are built out from the shore BEACH_NARROWEST to BEACH_WIDEST blocks of sand, then shelve into the sea.
     * Next to the shore the coast's distance grows BEACH_PACE to the block, up to BEACH_NEAR; past it, about one to
     * the block. They come in stretches about BEACH_STRETCH blocks long, and none is built where the map's sea is
     * BEACH_DEEP deep, or further out than BEACH_REACH.
     */
    private static final double BEACH_NARROWEST = 2.0;
    private static final double BEACH_WIDEST = 7.0;
    private static final double BEACH_PACE = 4.4;
    private static final double BEACH_NEAR = 32.0;
    private static final double BEACH_STRETCH = 320.0;
    private static final double BEACH_DEEP = 16.0;
    private static final double BEACH_REACH = 80.0;
    private static final double BEACH_ROOM = 24.0;
    /** Sea stacks stand up to this high, in clusters this far apart. */
    private static final double STACK_HEIGHT = 26.0;
    private static final double STACK_SPACING = 41.0;
    /** The six columns round a column, as steps in the two numbers that name it. */
    private static final int[] HEX_Q = {1, 1, 0, -1, -1, 0};
    private static final int[] HEX_R = {0, -1, -1, 0, 1, 1};
    /** Glacier ice thinner than this over the ground is left out. */
    private static final double MIN_ICE = 0.6;
    private static final double MAX_ICE = 40.0;
    /** The surface of a glacier rises and falls by this much in low swells. */
    private static final double ICE_LUMPS = 1.3;
    /** Crevasses open this far apart, in blocks, where a glacier at least CREVASSE_ICE thick goes down a slope. */
    private static final double CREVASSE_SPACING = 13.0;
    private static final double CREVASSE_ICE = 7.0;
    /** The most the slope blending a river's bank into lower land beyond may raise that land. */
    private static final double MAX_EMBANKMENT = 3.0;
    /** Lava stands this far above a crater's floor. */
    private static final double LAVA_DEPTH = 3.0;
    /** Craters are only hollowed out this far from any river, so they can never open a channel's bank. */
    private static final double CRATER_CLEARANCE = 8.0;

    private final int seed;
    private final Settings settings;
    private final MacroMap map;
    private final ThreadLocal<Column> landColumn = ThreadLocal.withInitial(Column::new);
    private final RiverNetwork rivers;
    private final Glaciers glaciers;
    private final Seas seas;
    /** Sites whose ground is levelled; set once by {@link World} before any sampling, null for none. */
    Structures structures;
    private final double detailLength;
    private final double detailStrength;
    private final double fellHeight;
    /**
     * The lake weight inside which ground may be under a lake, and the weight down to which ground is held above
     * the lake's water. One block changes the weight by more where map cells are smaller, and the two are kept
     * that far apart, so a column under water always has held ground or water on every side.
     */
    private final double lakeShore;
    private final double lakeHold;
    /** Per map cell: zero beside ground that marsh keeps clear of, rising to one MARSH_ROOM cells away. */
    private final float[] marshRoom;
    /** Per map cell: how far hills are worn down for a marsh, from one in it to zero MARSH_APRON cells away. */
    private final float[] marshWear;

    /** Reusable result of {@link #sample}. One instance per thread. */
    public static final class Column {
        /** Ground height in blocks relative to sea level. */
        public double surface;
        /** Y of the highest solid block. */
        public int ground;
        /** Y of the highest water block, or {@link #NO_WATER}. */
        public int water;
        /** Y of the highest lava block in a crater, or {@link #NO_WATER}. Never set together with water. */
        public int lava;
        public boolean river;
        /** True where the water is a lake's. */
        public boolean lake;
        /**
         * How far a column belongs to a swamp: one in its water and on its hummocks, falling to zero up its shore
         * and out past its water toward the edge of its cells.
         */
        public double swamp;
        /** How far a column is marsh, in [0, 1]. */
        public double marsh;
        /** True where the water is a pool's in a marsh. */
        public boolean pool;
        /** Height of the waterfall whose brink or foot this river column lies at, or zero. */
        public double fall;
        /** True in the plunge pool right under a waterfall. */
        public boolean foot;
        /** Y of the highest block of the water coming down onto this river column over a fall, or {@link #NO_WATER}. */
        public int spill;
        /** Direction a river column's water runs in, in radians from +X toward +Z. */
        public double flow;
        /** Blocks a river column's water level falls per block downstream; zero off a river. */
        public double riverGradient;
        /** Weight in [0, 1] of the sand bar on the inside of a river's bend. */
        public double bar;
        /** True when the ground was raised here to hold a river in. */
        public boolean banked;
        /** Distance beyond the nearest river bank; large when no river is near. */
        public double riverEdge;
        /** Distance in from the bank for a column of river water. */
        public double riverInset;
        public double riverHalfWidth;
        /** Signed distance to the coast: positive inland. */
        public double coast;
        public double macroSlope;
        /** See {@link MacroMap#broadSlope} and {@link MacroMap#broadVolcanic}. */
        public double broadSlope;
        public double burnt;
        /** How wet the climate is for what grows, see {@link MacroMap#moisture}. */
        public double moisture;
        public double temperature;
        /** Landform weights in [0, 1], see the fields of the same names on {@link MacroMap}. */
        public double glacial;
        public double volcanic;
        /** How deep in a chute down a mountainside this column lies: zero outside one, one along its floor. */
        public double chute;
        /** The volcano this column stands on, or null. */
        public Volcano volcano;
        /** Position on that volcano: one at the centre of the crater, zero at the foot of the cone. */
        public double cone;
        /** The island volcano whose lava shelf this column stands on, or null. */
        public Volcano isle;
        /** True where the ground is the top of a basalt column. */
        public boolean columnar;
        /** The sand of a beach built out from the shore, level with the water. */
        public boolean beach;
        /**
         * True where a volcano's lava is the rock of the ground: on a cone, on a shelf out to its rim, and in the
         * fields round a cone.
         */
        public boolean lavaGround;
        /**
         * How far a column lies in desert rock country, in [0, 1], where the bedrock is sandstone and mesas or
         * massifs may stand.
         */
        public double desert;
        /** How far a column lies in desert climate, whatever its ground: there hills are laid flat. */
        public double dryland;
        /** How far the sand and sandstone of warm dry country are red here, the rest being yellow; -1 elsewhere. */
        public double red;
        /**
         * How far a column lies in warm dry country by its climate alone, in [0, 1], whatever the lie of the
         * ground; its rock is the rock of the desert as far as this.
         */
        public double arid;
        /** How far the rock of warm dry country is red rather than yellow, wherever {@code arid} is above zero. */
        public double aridRed;
        /** How far a column is part of a mesa or a massif, in [0, 1]: one on its top, between on its sides. */
        public double tower;
        /** How far a column is sand sea, in [0, 1]. */
        public double dunes;
        /**
         * How far a column lies in karst country, in [0, 1]; how far that country is tower karst, the rest being
         * stone forest; and the height of the stone forest's pinnacle a column is part of.
         */
        public double karst;
        public double towerKarst;
        public double pinnacle;
        /** How far a column lies in badlands, in [0, 1]. */
        public double badland;

        /** The map cell the column lies in. Scratch for {@link Terrain#sample}. */
        final MacroMap.Cell cell = new MacroMap.Cell();
        /** Level of the lava in the fissure a column lies in, or NaN. Scratch for {@link Terrain#sample}. */
        double fissure;
        /**
         * How far a column is toward the top of the rock that stands out of desert country, where the floor's own
         * detail gives way to level ground. Scratch for {@link Terrain#sample}.
         */
        double summit;
        /** Thickness of glacier ice making up the top of the ground here, in blocks; zero where there is none. */
        public double ice;
        /** Distance down that glacier to its snout, in blocks, and from its middle to its edge in [0, 1]. */
        public double iceAlong;
        public double iceAcross;
        /** True in a crevasse, where the ice has cracked open. */
        public boolean crevasse;
        /**
         * The sea floor's forms, see {@link Seas}, each in [0, 1]: how far a column is living reef (a reef's flat,
         * crest and upper fore-reef, an atoll's ring, a bommie's top), how far the sandy back-reef or floor of a
         * lagoon, how far inside the mouth of a blue hole, how far exposed rock of a rocky reef, how far in a vent
         * field, how far in a submarine canyon and how far on a seamount's raised footprint. Zero off the sea.
         */
        public double reef;
        public double lagoon;
        public double blueHole;
        public double seaRock;
        public double vent;
        public double canyon;
        public double seamount;
        /** True on a vent field's chimney. */
        public boolean chimney;

        final RiverNetwork.Sample riverSample = new RiverNetwork.Sample();
        final Glaciers.Sample iceSample = new Glaciers.Sample();
        /** Scratch for {@link Terrain#marshLie}: the Y a marsh's ground stands at where it was last asked. */
        int marshLevel;
        final double[] gradient = new double[2];
        /**
         * Scratch for {@link Seas}: the floor as an atoll's lagoon leaves it, and a share along a canyon's segment or
         * a noise's gradient.
         */
        double seaFloor;
        final double[] seaShare = new double[2];
    }

    public Terrain(final int seed, final Settings settings, final MacroMap map, final RiverNetwork rivers,
                   final Glaciers glaciers) {
        this.seed = seed;
        this.settings = settings;
        this.map = map;
        this.rivers = rivers;
        this.glaciers = glaciers;
        this.detailLength = settings.detailScale;
        this.detailStrength = settings.detailStrength();
        this.fellHeight = settings.hillRise();

        // The warp can draw a block out to 1.6 of its length, and a diagonal step changes the weight along both axes.
        final double step = 1.25 * 2.0 * 1.6 / settings.cellSize();
        this.lakeHold = Noise.clamp(RiverNetwork.LAKE_SHORE - step, 0.06, 0.25);
        this.lakeShore = Math.min(0.95, Math.max(RiverNetwork.LAKE_SHORE, lakeHold + step));
        this.marshRoom = marshRoom();
        this.marshWear = marshWear();
        rivers.land(this::land);

        // The sea's forms are sited by the floor as the columns have it without them, which the land-only sample
        // gives without ever reaching them.
        final Column scratch = new Column();
        this.seas = new Seas(seed, settings, map, rivers, (x, z) -> {
            sample(x, z, scratch, false, true);
            return scratch.surface;
        });
    }

    /**
     * The ground under a swamp at a point: its bed a block or two under the water, or a hummock that stands as
     * far above the water as the shore of a lake does. Hummocks crowd toward the shore, where {@code shore}
     * rises from zero to one, and break its line up.
     */
    private double mire(final double x, final double z, final double lakeLevel, final double shore) {
        final double lie = Noise.fbm(seed + 230, x / MIRE_SCALE, z / MIRE_SCALE, 3, 0.5)
                + 0.2 * Noise.simplex(seed + 231, x / 6.0, z / 6.0) + 0.45 * shore;
        if (lie > HUMMOCK) return lakeLevel + RiverNetwork.LAKE_BANK + Math.min(1.0, 3.0 * (lie - HUMMOCK));

        return lakeLevel - 1.0 - Noise.smoothstep(0.15, 0.55, HUMMOCK - lie);
    }

    /**
     * The noise that lays out the tracts of marsh country: marsh stands where it is above {@link #MARSH_TRACT}, if
     * the ground and climate allow. The river network digs swamps where it runs strongest.
     */
    public static double marshTract(final int seed, final double x, final double z) {
        return Noise.fbm(seed + 240, x / 620.0, z / 620.0, 3, 0.5)
                + 0.2 * Noise.fbm(seed + 243, x / 130.0, z / 130.0, 2, 0.5);
    }

    /** Works out {@link #marshRoom}. */
    private float[] marshRoom() {
        final int size = map.size;
        final boolean[] barred = new boolean[size * size];
        final Glaciers.Sample ice = new Glaciers.Sample();
        for (int index = 0; index < barred.length; index++) {
            glaciers.sample(index % size, index / size, ice);
            barred[index] = rivers.lakeAt(index) != 0 || map.volcanic[index] > 0f || map.basalt[index] > 0f
                    || Math.max(map.strata[index], map.glacial[index]) > 0.001f || ice.weight > 0.0;
        }

        // A point takes its room from the four cells round it, so all four are at nothing where one is barred.
        return distance(barred, Math.sqrt(2.0), MARSH_ROOM);
    }

    /** Works out {@link #marshWear}, from {@link #marshRoom}. */
    private float[] marshWear() {
        final int size = map.size;
        final boolean[] marshy = new boolean[size * size];
        final Column scratch = new Column();
        for (int index = 0; index < marshy.length; index++) {
            final int i = index % size;
            final int j = index / size;
            marshy[index] = map.isLand(index) && marshRoom[index] > 0f
                    && marshLie(map.positionX(i), map.positionZ(j), i, j, scratch) > -MARSH_EASE;
        }

        final float[] wear = distance(marshy, 1.0, MARSH_APRON);
        for (int index = 0; index < wear.length; index++) {
            wear[index] = (float) (1.0 - Noise.smoothstep(0.0, 1.0, wear[index]));
        }

        return wear;
    }

    /**
     * How far each map cell lies from the nearest of those marked, in a straight line: zero up to {@code near}
     * cells away, one from {@code far} on.
     */
    private float[] distance(final boolean[] marked, final double near, final int far) {
        final int size = map.size;
        final float[] distance = new float[size * size];
        Arrays.fill(distance, 1f);
        for (int index = 0; index < marked.length; index++) {
            if (!marked[index]) continue;

            final int i = index % size;
            final int j = index / size;
            distance[index] = 0f;
            final boolean inside = i > 0 && j > 0 && i < size - 1 && j < size - 1 && marked[index - 1]
                    && marked[index + 1] && marked[index - size] && marked[index + size];
            if (inside) continue;

            for (int nj = Math.max(0, j - far); nj <= Math.min(size - 1, j + far); nj++) {
                for (int ni = Math.max(0, i - far); ni <= Math.min(size - 1, i + far); ni++) {
                    final double cells = Math.sqrt((ni - i) * (ni - i) + (nj - j) * (nj - j));
                    final float share = (float) Noise.clamp((cells - near) / (far - near), 0.0, 1.0);
                    distance[nj * size + ni] = Math.min(distance[nj * size + ni], share);
                }
            }
        }

        return distance;
    }

    /**
     * What a thing that goes against marsh takes from the tract: nothing where it leaves marsh all the room, which
     * is one, little until most of the room is gone, and enough to rule marsh out where there is none.
     */
    private static double against(final double room) {
        final double lost = 1.0 - Noise.clamp(room, 0.0, 1.0);
        return MARSH_RULED_OUT * lost * lost * lost;
    }

    /**
     * How marshy a point is, on the scale of {@link #MARSH_EASE}, going by the map and the climate alone, which
     * makes it as cheap to ask of a column's neighbours as of the column. Whatever is against marsh takes from the
     * strength of the tract, so a marsh's edge wanders with that noise instead of following the map's cells. It
     * also sets {@link Column#marshLevel}: the Y of the top block of the marsh's ground there, which follows the
     * land in steps of a block.
     */
    private double marshLie(final double x, final double z, final Column scratch) {
        return marshLie(x, z, map.gridX(warpX(x, z)), map.gridZ(warpZ(x, z)), scratch);
    }

    /** As above, for a caller that already has the point's place on the map, in map cells. */
    private double marshLie(final double x, final double z, final double gx, final double gz, final Column scratch) {
        final double tract = Math.min(MARSH_STRONGEST, marshTract(seed, x, z) - MARSH_TRACT);
        if (tract <= -MARSH_EASE) return -MARSH_EASE;

        // 1. Ground that is against marsh: steep, by the sea, or near what marsh keeps clear of.
        double lie = tract - against(map.bilinear(marshRoom, gx, gz));
        if (lie <= -MARSH_EASE) return -MARSH_EASE;

        lie -= against((MARSH_SLOPE - map.bilinear(map.slope, gx, gz)) / 0.04);
        lie -= against((map.bilinear(map.coast, gx, gz) - 20.0) / 60.0);
        if (lie <= -MARSH_EASE) return -MARSH_EASE;

        final double height = map.bicubic(map.height, gx, gz);
        scratch.marshLevel = Noise.floor(settings.seaLevel + height);
        lie -= against((height - 3.5) / 4.0);

        // 2. Climate. Tundra has marsh only where the tract runs strongest.
        final double temperature = Climate.temperature(settings, seed, x, z, height);
        lie -= (MARSH_TRACT_COLD - MARSH_TRACT) * (1.0 - Noise.smoothstep(1.0, 3.0, temperature));
        final double climate = Noise.smoothstep(MARSH_COLDEST, MARSH_COLDEST + 2.0, temperature)
                * (1.0 - Noise.smoothstep(MARSH_WARMEST - 3.0, MARSH_WARMEST, temperature))
                * Noise.smoothstep(MARSH_DRIEST, MARSH_DRIEST + 0.14, map.bilinear(map.moisture, gx, gz));

        return Math.max(-MARSH_EASE, lie - against(climate));
    }

    /**
     * Above {@link #POND} where a marsh would have a pool, were nothing in the way of one: in blots a few blocks
     * across, which run together where the ground is most sodden.
     */
    private double pond(final double x, final double z) {
        final double sodden = Noise.fbm(seed + 245, x / 110.0, z / 110.0, 2, 0.5);
        final double blots = Noise.fbm(seed + 246, x / 16.0, z / 16.0, 2, 0.5)
                + 0.18 * Noise.simplex(seed + 247, x / 5.0, z / 5.0);

        return blots + 0.25 * Math.max(0.0, sodden);
    }

    /**
     * True when the eight columns round one all stand in the marsh at the column's own level. A pool is
     * only let stand there. Each of those columns is then either ground no lower than the pool's water, or a
     * pool with its water at the same height.
     */
    private boolean levelRound(final double x, final double z, final int level, final Column scratch) {
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dz == 0) continue;

                if (marshLie(x + dx, z + dz, scratch) < 0.0 || scratch.marshLevel != level) return false;
            }
        }

        return true;
    }

    public void sample(final int blockX, final int blockZ, final Column out) {
        sample(blockX, blockZ, out, true);
    }

    /** As above; with {@code levelled} false, the ground is as it was before any structure's site was levelled. */
    void sample(final int blockX, final int blockZ, final Column out, final boolean levelled) {
        sample(blockX, blockZ, out, levelled, false);
    }

    /**
     * The land as it stands before any river or lake is cut into it, relative to the sea, at a point of the rivers'
     * own plane: the warp is undone to find the column that lies there.
     */
    private double land(final double x, final double z) {
        double bx = x;
        double bz = z;
        for (int step = 0; step < 3; step++) {
            final double nx = x - (warpX(bx, bz) - bx);
            final double nz = z - (warpZ(bx, bz) - bz);
            bx = nx;
            bz = nz;
        }

        final Column column = landColumn.get();
        sample((int) Math.floor(bx), (int) Math.floor(bz), column, false, true);
        return column.surface;
    }

    /** As above; with {@code landOnly}, it stops at the land before rivers, its height left in {@code surface}. */
    private void sample(final int blockX, final int blockZ, final Column out, final boolean levelled,
                        final boolean landOnly) {
        final double x = blockX + 0.5;
        final double z = blockZ + 0.5;

        // 1. A gentle domain warp hides the simulation grid. Rivers are looked up through the same warp.
        final double wx = warpX(x, z);
        final double wz = warpZ(x, z);

        // 2. Simulated fields. Smooth interpolation would round off cliffs, so sheer country is sampled linearly.
        final double gx = map.gridX(wx);
        final double gz = map.gridZ(wz);
        final MacroMap.Cell cell = out.cell;
        map.cell(gx, gz, cell);
        final double calm = cell.bilinear(map.calm);
        final double strata = cell.bilinear(map.strata);
        final double hills = cell.bilinear(map.hills);
        final double downs = cell.bilinear(map.downs);
        final double glacial = cell.bilinear(map.glacial);
        final double volcanic = cell.bilinear(map.volcanic);
        final double sheer = Math.min(1.0, 1.5 * Math.max(strata, glacial));
        final double macroSlope = cell.bilinear(map.slope);
        final RiverNetwork.Sample river = out.riverSample;
        rivers.lake(gx, gz, river);
        rivers.query(wx, wz, river);
        if (river.thread) {
            // The warp draws this column out into a slanted shape. A thread of water fills the columns it passes
            // through, so the question is put again with the shape undone.
            final double xx = warpX(x + 0.5, z) - warpX(x - 0.5, z);
            final double xz = warpX(x, z + 0.5) - warpX(x, z - 0.5);
            final double zx = warpZ(x + 0.5, z) - warpZ(x - 0.5, z);
            final double zz = warpZ(x, z + 0.5) - warpZ(x, z - 0.5);
            final double area = xx * zz - xz * zx;

            rivers.query(wx, wz, zz / area, -xz / area, -zx / area, xx / area, river);
        }

        // A straight interpolated cliff is a flat wall. Shifting where it is read from, by more on the wall than
        // at a river, breaks its line into buttresses and alcoves.
        double hx = gx;
        double hz = gz;
        if (sheer > 0.01) {
            final double reach = BUTTRESS_REACH * sheer * river.detail / map.cell;
            hx += reach * (Noise.simplex(seed + 115, x / 38.0, z / 38.0) + 0.4 * Noise.simplex(seed + 117, x / 14.0, z / 14.0));
            hz += reach * (Noise.simplex(seed + 116, x / 38.0, z / 38.0) + 0.4 * Noise.simplex(seed + 118, x / 14.0, z / 14.0));
        }

        final double smooth = map.bicubic(map.height, hx, hz);
        final double macro = sheer > 0.01 ? Noise.lerp(smooth, map.bilinear(map.height, hx, hz), sheer) : smooth;

        // 3. Detail below the simulation's resolution: rolling ground in lowlands, eroded crags on steep ground.
        final double mountain = Noise.smoothstep(0.1, 0.6, macroSlope);
        final double shore = Noise.smoothstep(-6.0, 8.0, macro);
        final double hill = Noise.fbm(seed + 122, x / (110.0 * detailLength), z / (110.0 * detailLength), 3, 0.5);
        final double crag = Noise.eroded(seed + 121, wx / (72.0 * detailLength), wz / (72.0 * detailLength),
                4, 0.5, 0.35, out.gradient);
        final double micro = Noise.fbm(seed + 123, x / 13.0, z / 13.0, 2, 0.5);
        final double rolling = hill * (1.2 + 1.5 * (1.0 - mountain)) * (1.0 - 0.8 * calm);
        final double craggy = crag * (1.6 + 12.0 * mountain) * detailStrength * (1.0 - 0.7 * calm)
                * (1.0 - 0.6 * hills - 0.85 * downs);
        // Hill country: knolls stand up from ground that is neither level nor already mountainous.
        // With no room for knolls the product is the zero of its first factors, its sign kept, whatever the noise.
        final double hilly = (1.0 - calm) * (1.0 - calm) * (1.0 - mountain) * (1.0 - strata) * (1.0 - hills - downs);
        double knolls = HILL_HEIGHT * detailStrength * hilly;
        if (hilly != 0.0) {
            final double knollNoise = Noise.fbm(seed + 124, x / (270.0 * detailLength), z / (270.0 * detailLength),
                    3, 0.5);
            final double knoll = Noise.clamp(knollNoise * 0.5 + 0.5, 0.0, 1.0);
            knolls = knolls * knoll * Math.sqrt(knoll);
        }
        // Steep ground is scored by chutes. They only ever cut in, so summits keep their height.
        final double steep = Noise.smoothstep(0.3, 0.7, macroSlope) * (1.0 - volcanic) * (1.0 - hills - downs);
        final double chute = steep > 0.01 ? steep * chutes(gx, gz, wx, wz) : 0.0;
        final double scored = detailStrength * CHUTE_DEPTH * chute;
        // Fells: broad swells with level tops. A few carry a peak, a second and smaller hill set on the first.
        double fells = 0.0;
        double peak = 0.0;
        // Most hill country is the low hills of the plains on a larger scale: long gradual rises to rounded crests,
        // laid on after the benches so nothing steps them. In some areas the older style stands instead.
        double styled = 0.0;
        double lifted = 0.0;
        if (hills > 0.01) {
            styled = Noise.smoothstep(0.38, 0.6,
                    Noise.simplex(seed + 169, wx / (1700.0 * detailLength), wz / (1700.0 * detailLength)));
            final double covered = cover(settings.hillShare,
                    Noise.fbm(seed + 170, wx / (1300.0 * detailLength), wz / (1300.0 * detailLength), 2, 0.5));
            final double gentle = Noise.smoothstep(-0.8, 0.8,
                    Noise.fbm(seed + 171, wx / (430.0 * detailLength), wz / (430.0 * detailLength), 2, 0.3));
            final double reach = Noise.smoothstep(4.0, 2.5 * DALE_WIDTH, cell.bilinear(rivers.waterDistance));
            lifted = hills * reach * covered * (1.0 - styled) * fellHeight * 1.2 * gentle;
        }
        if (hills > 0.01 && styled > 0.0) {
            final double swell = Noise.fbm(seed + 160, wx / (340.0 * detailLength), wz / (340.0 * detailLength), 2, 0.5);
            // Most fells are worn hills: a long rise to a rounded crest, with spurs and hollows down their sides.
            // Here and there one keeps the steep sides and level top of a dome.
            final double spurs = Noise.eroded(seed + 167, wx / (210.0 * detailLength), wz / (210.0 * detailLength),
                    3, 0.45, 0.5, out.gradient);
            final double worn = Noise.smoothstep(-0.65, 0.95, swell + 0.75 * spurs);
            final double domed = Noise.smoothstep(0.3, 0.55,
                    Noise.simplex(seed + 168, wx / (1300.0 * detailLength), wz / (1300.0 * detailLength)));
            final double top = Noise.lerp(worn * (0.7 + 0.3 * worn) * 1.15, Noise.smoothstep(-0.3, 0.3, swell), domed);
            final double dale = Noise.smoothstep(4.0, DALE_WIDTH, cell.bilinear(rivers.waterDistance));

            peak = top * Noise.smoothstep(0.5, 0.8, Noise.simplex(seed + 161, wx / (520.0 * detailLength), wz / (520.0 * detailLength)));
            peak *= styled;
            fells = hills * dale * fellHeight * styled * (top + PEAK_SHARE * peak);
        }

        // Rolling country: long swells, rounded above and below, that leave level ground level.
        double swells = 0.0;
        if (downs > 0.01) {
            final double swell = Noise.fbm(seed + 163, wx / (300.0 * detailLength), wz / (300.0 * detailLength), 2, 0.45);
            final double vale = Noise.smoothstep(3.0, 0.6 * DALE_WIDTH, cell.bilinear(rivers.waterDistance));

            swells = downs * (1.0 - calm) * vale * SWELL_SHARE * fellHeight * Noise.smoothstep(-0.55, 0.55, swell);
        }

        // Level country: here and there a patch of low rounded hills, so the plains are not level all the way.
        double rises = 0.0;
        double rolled = 0.0;
        final double plain = (1.0 - mountain) * (1.0 - strata) * Math.max(0.0, 1.0 - hills);
        if (settings.plainHills > 0 && plain > 0.01) {
            final double patch = cover(settings.plainHillShare,
                    Noise.fbm(seed + 165, wx / (900.0 * detailLength), wz / (900.0 * detailLength), 2, 0.5));
            if (patch > 0.0) {
                final double rise = Noise.fbm(seed + 166, wx / (150.0 * detailLength), wz / (150.0 * detailLength), 2, 0.3);
                final double vale = Noise.smoothstep(3.0, 0.6 * DALE_WIDTH, cell.bilinear(rivers.waterDistance));

                rolled = plain * patch * vale;
                rises = rolled * settings.plainHills * Noise.smoothstep(-0.8, 0.8, rise);
            }
        }

        final double detail = (rolling + craggy + knolls + fells + swells - scored) * (0.25 + 0.75 * shore)
                + micro * 0.45 * (1.0 - 0.6 * calm);

        // Mesas and massifs stand on the ground as it is so far, and dunes lie over all of it.
        final double coast = cell.bilinear(map.coast);
        final double moisture = cell.bilinear(map.moisture);
        final double dry = river.detail * (1.0 - Noise.smoothstep(0.0, 0.05, river.lakeWeight));
        final double broadSlope = cell.bilinear(map.broadSlope);
        final double burnt = cell.bilinear(map.broadVolcanic);
        final double zonal = Climate.zonalTemperature(settings, z, macro);
        final double regional = Climate.regional(settings, seed, x, z);
        // Dunes, mesas and badlands stand tall enough that the fade to a river's bank alone would leave them
        // ending in a wall over the water; they come down to it over a wider band.
        final double waterDistance = cell.bilinear(rivers.waterDistance);
        final double banks = Noise.smoothstep(8.0, TALL_FADE, waterDistance);
        final double badlands = badlands(x, z, wx, wz, macro, macroSlope, coast, moisture, burnt, zonal, regional, out)
                * dry * banks;
        final double towers = desert(x, z, wx, wz, macro, macroSlope, broadSlope, coast, moisture, burnt, zonal, regional,
                out) * dry * banks;
        final double dunes = out.dunes > 0.0
                ? dunes(x, z, out) * dry * Noise.smoothstep(8.0, 64.0, waterDistance)
                : 0.0;
        final double pinnacles = karst(x, z, wx, wz, macro, macroSlope, coast, moisture, burnt, zonal, regional, out)
                * dry;
        final double karstTowers = out.towerKarst > 0.0 ? karstTowers(x, z, macro, out) * dry : 0.0;
        out.pinnacle = pinnacles;

        // 4. Benches. Everything that reshapes the ground happens before rivers are cut into it, and fades out
        // toward them, so banks and water levels still agree.
        final double benching = river.detail * Noise.smoothstep(2.0, 12.0, macro);
        final Volcano volcano = volcanic > 0.0 ? map.volcano(wx, wz) : null;
        final double gullies = volcano == null ? 0.0 : gullies(volcano, wx, wz);
        // Beds only stand out as steps where the ground cuts across them; a level top lies on a single bed.
        final double stepped = strata * Noise.smoothstep(0.06, 0.3, macroSlope);
        final double crags = Noise.smoothstep(0.35, 0.8, macroSlope) * (1.0 - stepped) * (1.0 - volcanic);
        // Crags line a fellside only in places; a peak is stepped all the way round.
        // Scars only count above 0.02, which they never reach where the hills do not.
        final double scars = hills > 0.02
                ? hills * styled * Math.max(peak, Noise.smoothstep(0.1, 0.5, Noise.simplex(seed + 162, x / 150.0, z / 150.0)))
                : 0.0;
        // The map's sea must be sea in blocks too. Left alone, the shallows beside a coast and the narrowest
        // inlets silt up with detail and leave the rivers that reach them ending in a pond.
        final double offshore = -coast;
        final double seabed = -Noise.clamp((offshore - 1.0) * 0.15, 0.0, 1.2);
        // The floor's detail and steps stay off the upper part of rock that stands out of it, so a mesa's top is
        // level; lower down they run up against the rock's sides.
        // The low hills of the plains are laid on after the steps, and the field terraces are let go under them,
        // so they roll and are not cut into benches.
        // Desert country lies mostly open and level, its relief left to its own mesas and dunes.
        final double sands = settings.desertFlats * out.dryland;
        final double risen = (rises + lifted) * (0.25 + 0.75 * shore) * river.detail * (1.0 - sands);
        final double flattened = (rolling + knolls + fells + swells + craggy * (1.0 - mountain))
                * (0.25 + 0.75 * shore) * sands;
        final double fields = calm * (1.0 - Noise.smoothstep(0.0, 0.5, rolled)) * (1.0 - hills * (1.0 - styled))
                * (1.0 - sands);
        final double floor = bench(macro + (detail - flattened - gullies) * river.detail, x, z, fields, stepped, crags,
                scars, benching) + risen;
        final double level = Noise.lerp(floor, macro, out.summit * dry * banks);
        // Land standing above the sea's edge is eased down to meet it, except where a cliff is kept.
        final double standing = level + towers + dunes + pinnacles + karstTowers + badlands;
        final double shored = coast > -1.0 && coast < SHORE_BAND - 1.0
                ? shoreline(x, z, coast, standing, macro, strata, macroSlope, dry)
                : standing;
        final double settled = Math.min(offshore > 1.0 ? seabed : Double.MAX_VALUE, shored);
        // Some shores have a beach built out into the sea at the foot of the land. Of the land itself only hollows
        // lower than the sea are filled, which the beach would close off as pools.
        out.beach = false;
        final double natural = coast < BEACH_REACH && settings.beachFrequency > 0.0 && dry > 0.0
                ? beach(x, z, coast, settled, macro, macroSlope,
                        dry * (1.0 - Noise.smoothstep(0.0, 0.05, cell.bilinear(map.basalt))), out)
                : settled;
        // A lava shelf is columns wherever a river has not worn them down.
        out.columnar = false;
        out.fissure = Double.NaN;
        // Lava is only let stand where no river's valley, gully or lake comes near to open the side of it.
        final Volcano isle = map.isle(gx, gz);
        final boolean molten = isle != null && isle.active() && river.edge > 1e5 && river.detail > 0.99
                && river.lakeWeight <= 0.02 && macroSlope < 0.08;
        final double basalt = cell.bilinear(map.basalt);
        final double formed = basalt > 0.0 && river.detail > 0.55
                ? columns(x, z, natural, molten, river.edge < MOUTH_ROOM, out)
                : natural;

        // Marsh is level ground, with tussocks standing up from it. Like the benches it fades out toward
        // rivers. Hills are worn down on the way to it, whatever the ground there, and what still stands above it
        // is left to stand.
        // Most columns are ruled out by what is already known of them here, which is what marshLie() would find.
        final boolean barred = macroSlope >= MARSH_SLOPE || macro < 3.5 || volcanic > 0.0
                || coast <= 20.0 || moisture <= MARSH_DRIEST
                || zonal + Climate.reach(settings) < MARSH_COLDEST || zonal - Climate.reach(settings) > MARSH_WARMEST;
        final double marshLie = barred ? -MARSH_EASE : marshLie(x, z, gx, gz, out);
        final int marshLevel = out.marshLevel;
        final double marshFloor = marshLevel - settings.seaLevel + 0.5;
        final double wear = MARSH_WEAR * cell.bilinear(marshWear) * river.detail * (1.0 - sheer);
        double shaped = formed - wear * Math.max(0.0, Math.min(formed, level) - macro);
        double marsh = 0.0;
        double ponding = 0.0;
        if (marshLie > -MARSH_EASE) {
            final double low = (1.0 - Noise.smoothstep(MARSH_KNOLL, MARSH_HILL, shaped - marshFloor)) * river.detail;
            final double tussock = 0.9 * Math.max(0.0, Noise.fbm(seed + 244, x / 9.0, z / 9.0, 2, 0.5) - 0.2);
            shaped = Noise.lerp(shaped, marshFloor + tussock, low * Noise.smoothstep(-MARSH_EASE, 0.0, marshLie));

            if (marshLie > 0.0) {
                ponding = pond(x, z);
                final double skirt = MARSH_SOIL * Noise.smoothstep(0.0, MARSH_SKIRT, POND - ponding);
                marsh = low * Noise.smoothstep(0.0, MARSH_SOIL, marshLie - skirt)
                        * Noise.smoothstep(POND_DETAIL - 0.1, POND_DETAIL, river.detail);
            }
        }

        // 5. Lakes. A lake is dug into the land its outlet drains: ground lower than its rim goes under water,
        // and the lower it lay the deeper the water. The shoreline is the line that height traces across this
        // very ground, so it has every cove and point the ground has. Toward the edge of the lake's own cells
        // the ground is counted as higher, which draws the shore in before it can reach land that drains
        // elsewhere.
        final double lakeLevel = river.lakeLevel;
        boolean flooded = false;
        double dug = shaped;
        double swamp = 0.0;
        if (river.lakeWeight > lakeShore) {
            final double within = Noise.smoothstep(lakeShore, Math.min(1.0, lakeShore + 0.3), river.lakeWeight);
            final double above = shaped + (river.lakeRim + 2.0) * (1.0 - within) - lakeLevel - river.lakeRim;

            // How far the swamp's water falls short of here, where the edge of its cells is what ends it.
            final double lobes = river.lakeSwamp ? Noise.fbm(seed + 232, x / 50.0, z / 50.0, 3, 0.5) : 0.0;
            final double reach = river.lakeCore - RiverNetwork.SWAMP_REACH
                    - RiverNetwork.SWAMP_LOBES * Noise.smoothstep(-0.4, 0.4, lobes);

            flooded = above < 0.0 && (!river.lakeSwamp || reach > 0.0);
            if (river.lakeSwamp) {
                // Its ground goes on a little way past its water, both up the shore and out toward the edge of
                // its cells.
                swamp = (1.0 - Noise.smoothstep(0.0, SWAMP_FRINGE, above)) * Noise.smoothstep(-0.2, 0.0, reach);
            }

            if (flooded && river.lakeSwamp) {
                final double margin = Math.max(Noise.smoothstep(-1.2, 0.0, above), 1.0 - Noise.smoothstep(0.0, 0.1, reach));
                dug = mire(x, z, lakeLevel, margin);
            } else if (flooded) {
                dug = lakeLevel - 1.0 - Math.min(MAX_LAKE_DEPTH, -above * LAKE_STEEPNESS);
            } else if (!river.lakeSwamp) {
                final double eased = within * RiverNetwork.shoreDrop(river.lakeRim, above, false);
                dug = Math.max(lakeLevel + RiverNetwork.LAKE_BANK, shaped - eased);
            }
        }

        // A swamp lies in level country, where its cells often end on ground no higher than its shore. Its shore
        // is let back up to the land's own height across the whole width of the last of them, which makes a
        // bank of what would be a wall.
        if (river.lakeSwamp && river.lakeWeight > lakeHold && !flooded) {
            final double inside = Noise.smoothstep(lakeHold, Math.min(1.0, lakeShore + 0.3), river.lakeWeight);
            final double above = Math.max(0.0, shaped - lakeLevel - river.lakeRim);
            final double eased = inside * RiverNetwork.shoreDrop(river.lakeRim, above, true);
            dug = Math.max(lakeLevel + RiverNetwork.LAKE_BANK, shaped - eased);
        }

        if (landOnly) {
            out.surface = dug;
            return;
        }

        // 6. The sea floor's own forms, on offshore columns only.
        out.reef = 0.0;
        out.lagoon = 0.0;
        out.blueHole = 0.0;
        out.seaRock = 0.0;
        out.vent = 0.0;
        out.canyon = 0.0;
        out.seamount = 0.0;
        out.chimney = false;
        if (coast < 0.0 && !flooded) {
            dug = seas.shape(x, z, wx, wz, gx, gz, macro, dug, coast, seabed, zonal + regional, river.edge, out);
        }

        // 7. Conform to rivers.
        double surface = river.carve(dug);
        // A valley is not cut into the ground a higher river beside it runs through, so that river keeps the
        // land it had and is not left standing on banks built up for it.
        if (!river.channel) {
            surface = Math.max(surface, Math.min(dug, river.shoulder));
        }

        final boolean submerged = surface < 0.0;
        boolean banked = false;
        if (river.channel) {
            if (!(submerged && river.level < RiverNetwork.TIDAL_LEVEL && surface < river.bed)) {
                surface = flooded ? Math.min(surface, river.bed) : river.bed;
            }
        } else if (surface < river.levee && !(submerged && river.leveeWater < SPILL_LEVEL)) {
            // The bank holding the water stands as high as it must; the slope blending it into lower land beyond
            // raises that land only a little, so where the land falls away harder the bank ends at its edge.
            surface = Math.max(river.bank, Math.min(river.levee, surface + MAX_EMBANKMENT));
            banked = true;
        }

        // A river's valley may not open the side of a lake, and nor may lower ground beyond the lake's cells.
        final boolean lake = flooded && surface < lakeLevel;
        if (river.lakeWeight > 0.02 && !lake && !river.channel) {
            final double held = Noise.smoothstep(0.02, lakeHold, river.lakeWeight);
            surface = Noise.lerp(surface, Math.max(surface, lakeLevel + RiverNetwork.LAKE_BANK), held);
        }

        // 8. Glaciers. The ice lies on the ground as it stood before the rivers cut into it, so it fills their
        // valleys and buries their channels. A river comes out where the ice is too thin to cover its water.
        final Glaciers.Sample glacier = out.iceSample;
        out.ice = 0.0;
        out.crevasse = false;
        glaciers.sample(gx, gz, glacier);
        if (glacier.weight > 0.0 && surface > 0.0 && volcanic < 1.0) {
            // The ice stands to its own level, so its edge follows the ground as a shoreline does. Toward the
            // limit of its reach, and where a lake lies, it is thinned out to nothing.
            final double lumps = ICE_LUMPS * Noise.fbm(seed + 175, x / 23.0, z / 23.0, 2, 0.5);
            // On level ground nothing but that limit ends the ice, so there it is drawn in and out in lobes.
            final double lobes = 0.3 * Noise.fbm(seed + 174, x / 26.0, z / 26.0, 3, 0.5);
            final double within = Noise.smoothstep(0.05, 0.6, glacier.weight + lobes * (1.0 - glacier.weight))
                    * (1.0 - Noise.smoothstep(0.0, 0.25, river.lakeWeight)) * (1.0 - Noise.smoothstep(0.0, 0.5, volcanic));
            final double thickness = Noise.clamp(glacier.level + lumps - dug, 0.0, MAX_ICE) * within;
            double top = dug + thickness;

            // Ice stretched over a drop cracks across the way it flows.
            final double strain = Noise.smoothstep(0.1, 0.3, macroSlope)
                    * Noise.smoothstep(CREVASSE_ICE, CREVASSE_ICE + 4.0, thickness);
            if (strain > 0.0 && Noise.simplex(seed + 173, x / 70.0, z / 70.0) > -0.25) {
                final double phase = glacier.along / CREVASSE_SPACING
                        + 0.7 * Noise.simplex(seed + 172, x / 34.0, z / 34.0);
                if (Math.abs(phase - Math.rint(phase)) < 0.065) {
                    top -= 2.0 + 3.0 * strain;
                    out.crevasse = true;
                }
            }

            // Ice over a channel has to hold in the water of the reaches beside it, as any bank does.
            final boolean buried = !river.channel || top >= river.level + 0.5;
            if (buried && top - surface >= MIN_ICE) {
                final double covered = river.channel ? Math.max(top, river.levee) : top;

                out.ice = covered - surface;
                out.iceAlong = glacier.along;
                out.iceAcross = glacier.across;
                surface = covered;
            } else {
                out.crevasse = false;
            }
        }

        // 9. Craters.
        double lavaLevel = Double.NaN;
        out.cone = 0.0;
        if (volcano != null) {
            final double distance = Math.hypot(wx - volcano.x(), wz - volcano.z());
            out.cone = 1.0 - distance / volcano.radius();

            if (distance < volcano.crater() * 1.5 && river.edge > CRATER_CLEARANCE && !banked) {
                final double depth = Math.min(MAX_CRATER_DEPTH, volcano.crater() * 0.6);
                final double bowl = volcano.top() - depth * (1.0 - Noise.smoothstep(0.3, 1.0, distance / volcano.crater()));
                final double rim = 1.5 * Math.max(0.0, micro + 0.4);

                surface = Noise.lerp(bowl + rim, surface, Noise.smoothstep(1.15, 1.5, distance / volcano.crater()));
                // Lava is kept well inside the rim, which stands higher than its surface all the way round.
                if (volcano.active() && !volcano.shaft() && distance < volcano.crater() * 0.9) {
                    lavaLevel = volcano.top() - depth + LAVA_DEPTH;
                }
            }
        }

        // 10. Marsh pools. A pool is a block of water let into the marsh's level ground, and what holds it in is
        // that ground: wherever the lie is marsh and no river's valley comes near, dry ground is kept up to
        // the marsh's level. A pool keeps further from rivers than that, so all round it the rule holds.
        boolean pool = false;
        if (marshLie >= 0.0 && surface >= 0.0 && !lake && !river.channel && Double.isNaN(lavaLevel)) {
            final boolean clear = river.detail >= POND_DETAIL && !river.thread && !banked && out.ice == 0.0;
            if (clear && marsh > 0.5 && ponding > POND && levelRound(x, z, marshLevel, out)) {
                pool = true;
                surface = marshFloor - 1.0;
            } else if (river.detail >= POND_HOLD) {
                surface = Math.max(surface, marshFloor);
            }
        }

        // 11. Ground held level under a structure.
        if (levelled && structures != null) {
            surface = structures.level(blockX, blockZ, surface);
        }

        surface = Noise.clamp(surface, settings.bottom + 2.0 - settings.seaLevel, settings.relief() - 1.0);

        // 12. Blocks.
        final int ground = Noise.floor(settings.seaLevel + surface);
        int water = NO_WATER;
        if (river.channel) {
            water = Noise.floor(settings.seaLevel + river.level);
        }

        final int lakeWater = lake ? Noise.floor(settings.seaLevel + lakeLevel) : NO_WATER;
        final int poolWater = pool ? marshLevel : NO_WATER;
        water = Math.max(water, Math.max(lakeWater, poolWater));

        if (surface < 0.0) {
            water = Math.max(water, settings.seaLevel);
        }

        if (!Double.isNaN(out.fissure) && Double.isNaN(lavaLevel) && water == NO_WATER) {
            lavaLevel = out.fissure;
        }

        final int lava = Double.isNaN(lavaLevel) ? NO_WATER : Noise.floor(settings.seaLevel + lavaLevel);

        out.surface = surface;
        out.ground = ground;
        out.water = water > ground ? water : NO_WATER;
        out.lava = out.water == NO_WATER && lava > ground ? lava : NO_WATER;
        out.lake = lake && out.water == lakeWater;
        out.swamp = swamp;
        out.marsh = marsh;
        out.pool = pool && out.water == poolWater;
        out.river = river.channel && out.water != NO_WATER && !out.lake;
        out.fall = out.river ? river.fall : 0.0;
        out.foot = out.river && river.foot;
        out.spill = out.river && !Double.isNaN(river.spill) ? Noise.floor(settings.seaLevel + river.spill) : NO_WATER;
        out.flow = river.flow;
        out.riverGradient = out.river ? river.gradient : 0.0;
        out.banked = banked;
        out.bar = river.bar;
        out.riverEdge = river.edge;
        out.riverInset = river.inset;
        out.riverHalfWidth = river.halfWidth;
        out.coast = coast;
        out.macroSlope = macroSlope;
        out.broadSlope = broadSlope;
        out.burnt = burnt;
        out.moisture = moisture;
        out.temperature = Climate.temperature(settings, z, regional, surface);
        out.glacial = glacial;
        out.volcanic = volcanic;
        out.volcano = volcano;
        out.isle = isle;
        out.lavaGround = volcanic > 0.5
                && (volcano != null || isle != null || basalt > 0.0 || lavaTongue(wx, wz));
        out.chute = chute * river.detail;
    }

    /**
     * The rock that stands up from desert country at a point, as height above its floor: mesas with level tops
     * and ledged sides, outlying buttes beside them, and in the driest red country taller massifs with rounded
     * tops and canyons through them. Sets the column's {@code desert}, {@code dryland}, {@code red},
     * {@code tower} and {@code dunes}. Everything here is read from the map and the climate, so it is the same
     * for a column whichever chunk asks.
     */
    private double desert(final double x, final double z, final double wx, final double wz, final double macro,
                          final double macroSlope, final double broadSlope, final double coast, final double moisture,
                          final double volcanic, final double zonal, final double regional, final Column out) {
        out.desert = 0.0;
        out.dryland = 0.0;
        out.red = -1.0;
        out.arid = 0.0;
        out.aridRed = 0.0;
        out.tower = 0.0;
        out.summit = 0.0;
        out.dunes = 0.0;

        // 1. Climate and ground. Most columns are ruled out here before any noise is read.
        if (moisture >= DESERT_WETTEST + ARID_REACH
                || Climate.zonalTemperature(settings, z, 0.0) + Climate.reach(settings) <= DESERT_COOLEST) {
            return 0.0;
        }

        // Red country where this runs low and yellow where it runs high, each over a region of its own. All the
        // sand and rock of warm dry country takes its colour from it, whether or not anything else of the desert
        // is there. The colour changes over a wider belt than the landforms do, so it goes by degrees.
        final double tint = tint(x, z);
        final double red = 1.0 - Noise.smoothstep(-0.06, 0.06, tint);
        final double tone = 1.0 - Noise.smoothstep(-RED_BLEND, RED_BLEND, tint);

        // Moisture and slope are smooth across the map, and an edge that followed one of them alone would run
        // straight for hundreds of blocks; this breaks it up, without reaching past the gates around it.
        final double rough = 0.03 * Noise.fbm(seed + 419, x / 90.0, z / 90.0, 2, 0.5);
        final double temperature = Climate.temperature(settings, z, regional, macro);
        final double warm = Noise.smoothstep(DESERT_COOLEST, DESERT_COOLEST + 4.0, temperature);
        // The rock of warm dry country reaches out past the desert into the dry grassland round it, burnt country
        // included, whose ash lies over the same rock, and up into its mountains however cold their tops are.
        final double lowland = Climate.temperature(settings, z, regional, 0.0);
        out.arid = (1.0 - Noise.smoothstep(DESERT_WETTEST - 0.13, DESERT_WETTEST + ARID_REACH, moisture + rough))
                * Noise.smoothstep(DESERT_COOLEST, DESERT_COOLEST + 4.0, lowland);
        out.aridRed = tone;
        // Desert country in the sense of the biomes: dry and warm, whatever the ground and however near the sea.
        out.dryland = (1.0 - Noise.smoothstep(0.2, 0.28, moisture + rough)) * Noise.smoothstep(8.0, 11.0, temperature);
        if (moisture >= DESERT_WETTEST || zonal + Climate.reach(settings) <= DESERT_COOLEST) return 0.0;

        out.red = tone;
        final double clear = clearOfLava(x, z, volcanic);
        final double weather = (1.0 - Noise.smoothstep(DESERT_WETTEST - 0.13, DESERT_WETTEST - 0.03, moisture + rough))
                * warm;
        final double climate = weather * clear;
        // Dunes thin out with the broad slope, so steep ground in broadly gentle country is still looked at.
        if (climate <= 0.0 || macro < 3.0 || coast <= 20.0
                || macroSlope >= DESERT_SLOPE && broadSlope >= DUNE_SLOPE + 0.03) {
            return 0.0;
        }

        final double inland = Noise.smoothstep(20.0, DESERT_COAST, coast);
        final double ground = (1.0 - Noise.smoothstep(DESERT_SLOPE - 0.15, DESERT_SLOPE - 0.03, macroSlope + rough))
                * inland;
        // Badlands take their tracts whole: no mesa or dune lies on them.
        final double open = 1.0 - out.badland;
        final double driest = 1.0 - Noise.smoothstep(0.2, 0.3, moisture);
        out.desert = climate * ground;

        // 2. Sand sea: the driest level country, most of it in yellow country and less of it in red. It thins out
        // over a hundred blocks or so toward hills, which the slope of the ground alone, read off the map's grid,
        // would not give it room to do.
        final double sandy = Noise.fbm(seed + 276, x / 1100.0, z / 1100.0, 2, 0.5);
        final double erg = Noise.smoothstep(-0.3 + 0.35 * red, 0.05 + 0.35 * red, sandy);
        final double level = 1.0 - Noise.smoothstep(DUNE_SLOPE - 0.11, DUNE_SLOPE, broadSlope + rough);
        final double sea = open * level * clear
                * (1.0 - Noise.smoothstep(0.22, 0.32, moisture)) * Noise.smoothstep(0.0, 0.45, weather * inland * erg);

        // 3. Rock. It stands in tracts, with open desert between them; more of them in red country.
        final double tracts = Noise.smoothstep(-0.22 - 0.15 * red, 0.3 - 0.15 * red,
                Noise.fbm(seed + 273, x / 900.0, z / 900.0, 2, 0.5));
        final double standing = open * climate * ground * tracts;
        if (standing <= 0.0) {
            out.dunes = sea;
            return 0.0;
        }

        final double big = Noise.fbm(seed + 271, wx / 330.0, wz / 330.0, 3, 0.5);
        final double small = Noise.fbm(seed + 272, wx / 105.0, wz / 105.0, 2, 0.5);
        final double massive = red * driest;
        // A canyon follows the line where this noise crosses zero, winding, its sides opening out from a narrow
        // floor so they climb in slopes and not sheer walls.
        final double canyon = Noise.smoothstep(0.02, 0.3, Math.abs(Noise.simplex(seed + 275, wx / 170.0, wz / 170.0)));
        final double cut = Noise.lerp(1.0, canyon, massive);
        final double shoulder = Noise.smoothstep(-0.15, 0.1, big);
        // A mesa's side runs down in ledges over a wide band, so it meets the country round it in steps, not a wall.
        final double wall = Noise.smoothstep(0.06, 0.3, big) * cut;
        final double dome = Noise.lerp(1.0, 0.62 + 0.38 * Noise.smoothstep(0.13, 0.55, big), massive);
        final double butte = Noise.smoothstep(0.2, 0.42, small) * shoulder;
        final double apron = 0.12 * Noise.smoothstep(0.02, 0.13, big) * (1.0 - Math.max(wall, butte));
        final double tallest = Noise.lerp(MESA_HEIGHT, MASSIF_HEIGHT, massive)
                * (0.8 + 0.2 * Noise.fbm(seed + 274, x / 700.0, z / 700.0, 2, 0.5));
        final double butteTop = BUTTE_SHARE * tallest;
        // A mesa and a butte each have a side of their own, and where they meet the higher stands. The ledges
        // wander up and down a side, while the top stays level.
        final double wander = 4.8 * Noise.simplex(seed + 277, x / 21.0, z / 21.0);
        final double rise = wall * dome;
        final double mesa = ledges(rise * tallest + tallest * apron + wander * rise * (1.0 - rise), tallest,
                massive);
        final double outlier = ledges(butte * butteTop + wander * butte * (1.0 - butte), butteTop, massive);
        final double ledged = Math.max(mesa, outlier);

        // Sand lies over rock that barely stands, and thins out as it nears a wall that does.
        final double nearing = Math.max(Noise.smoothstep(0.02, 0.16, big) * cut,
                Noise.smoothstep(0.22, 0.35, small) * shoulder);
        out.tower = standing * Math.max(wall, butte);
        out.summit = standing * Math.max(Noise.smoothstep(0.55, 0.95, mesa / tallest),
                Noise.smoothstep(0.55, 0.95, outlier / butteTop));
        out.dunes = sea * (1.0 - standing * nearing);

        return Math.min(room(macro), standing * ledged);
    }

    /** Red desert country where this runs below zero and yellow where it runs above, each over a region of its own. */
    private double tint(final double x, final double z) {
        final double bendX = x + 0.2 * RED_REGION * Noise.fbm(seed + 290, x / (0.4 * RED_REGION), z / (0.4 * RED_REGION), 2, 0.5);
        final double bendZ = z + 0.2 * RED_REGION * Noise.fbm(seed + 292, x / (0.4 * RED_REGION), z / (0.4 * RED_REGION), 2, 0.5);

        return Noise.fbm(seed + 270, bendX / RED_REGION, bendZ / RED_REGION, 2, 0.5);
    }

    /**
     * The side of a mesa or butte whose top stands at {@code top}: stepped bed by bed, easing in its last bed into
     * the level top. A massif's side is one face.
     */
    private static double ledges(final double raw, final double top, final double massive) {
        final double ledged = Noise.lerp(Noise.step(raw, MESA_BED, MESA_RISER), raw, LEDGE_SLOPE);
        final double stepped = Noise.lerp(ledged, raw, Noise.smoothstep(top - MESA_BED, top, raw));
        return Noise.lerp(stepped, raw, massive);
    }

    /** The most a landform may add to ground of the given height and still stay under the summit. */
    private double room(final double macro) {
        return Math.max(0.0, settings.summit() - 4.0 - macro);
    }

    /**
     * How far dry country is clear of a volcano's own ground, for the landforms of deserts and badlands: one up to
     * a broad volcanic weight of 0.3 and zero from 0.5, past the broad reach of its ash. The edge wanders.
     */
    private double clearOfLava(final double x, final double z, final double volcanic) {
        if (volcanic <= 0.0) return 1.0;

        return 1.0 - Noise.smoothstep(0.3, 0.5, volcanic + 0.03 * Noise.simplex(seed + 291, x / 45.0, z / 45.0));
    }

    /**
     * How far ground is clear of a volcanic province, for landforms that keep away from one: one where the broad
     * volcanic weight is zero and zero from 0.3 up, which is where the callers stop looking. The edge is broken up
     * with noise so it wanders; the noise never reaches past either end.
     */
    private double unburnt(final double x, final double z, final double volcanic) {
        if (volcanic <= 0.0) return 1.0;

        return 1.0 - Noise.smoothstep(0.03, 0.26, volcanic + 0.03 * Noise.simplex(seed + 291, x / 45.0, z / 45.0));
    }

    /**
     * The height of the stone forest at a point, above the ground it stands on: thin blades of limestone that
     * wind about and break into pillars, in clumps with clearings between them. Sets the column's {@code karst}.
     */
    private double karst(final double x, final double z, final double wx, final double wz, final double macro,
                         final double macroSlope, final double coast, final double moisture, final double volcanic,
                         final double zonal, final double regional, final Column out) {
        out.karst = 0.0;
        out.towerKarst = 0.0;

        // 1. Climate and ground.
        if (moisture <= KARST_RAIN || zonal + Climate.reach(settings) <= KARST_WARMTH || volcanic >= 0.3 || macro < 4.0
                || macroSlope >= 0.25 || coast <= 30.0) {
            return 0.0;
        }

        final double temperature = Climate.temperature(settings, z, regional, macro);
        final double tract = Noise.smoothstep(0.0, 0.14, Noise.fbm(seed + 284, x / 760.0, z / 760.0, 2, 0.5));
        final double weight = tract * unburnt(x, z, volcanic) * Noise.smoothstep(KARST_RAIN, KARST_RAIN + 0.1, moisture)
                * Noise.smoothstep(KARST_WARMTH, KARST_WARMTH + 3.0, temperature)
                * (1.0 - Noise.smoothstep(0.13, 0.25, macroSlope)) * Noise.smoothstep(30.0, 70.0, coast);
        out.karst = weight;
        if (weight <= 0.0) return 0.0;

        // 2. Low country is tower karst and higher ground stone forest, in regions of their own.
        final double lowland = Noise.fbm(seed + 293, x / 1300.0, z / 1300.0, 2, 0.5) + 0.25 * (1.0 - macro / TOWER_LOWLAND);
        final double towers = Noise.smoothstep(-0.08, 0.08, lowland);
        out.towerKarst = weight * towers;
        if (towers >= 1.0) return 0.0;

        // 3. Blades along the lines where one noise crosses zero, cut into pillars by another.
        final double clump = Noise.smoothstep(-0.3, 0.05, Noise.fbm(seed + 286, wx / 64.0, wz / 64.0, 2, 0.5));
        if (clump <= 0.0) return 0.0;

        final double line = 1.0 - Math.abs(Noise.simplex(seed + 285, wx / 13.0, wz / 13.0));
        final double blade = Noise.smoothstep(0.55, 0.8, line);
        final double gap = Noise.smoothstep(-0.4, -0.15, Noise.simplex(seed + 288, wx / 8.0, wz / 8.0));
        final double stature = 0.4 + 0.6 * (0.5 + 0.5 * Noise.fbm(seed + 287, x / 150.0, z / 150.0, 2, 0.5));
        // Each pinnacle ends at a height of its own, so the tops are jagged.
        final double own = 0.65 + 0.35 * Noise.hash01(seed + 289, Noise.floor(x / 3.0), Noise.floor(z / 3.0));

        return Math.floor(KARST_HEIGHT * weight * (1.0 - towers) * clump * stature * own * blade * gap);
    }

    /**
     * The height of tower karst at a point, above the level ground the towers stand out of. Each cell of a
     * jittered grid may hold one tower: sheer-sided, round-topped, its outline ragged, with a skirt of fallen
     * rock round its foot. Neighbouring towers that overlap merge into one mass.
     */
    private double karstTowers(final double x, final double z, final double macro, final Column out) {
        // 1. A ragged outline: the point is moved a little before its distance to each tower is measured.
        final double px = x + 6.0 * Noise.simplex(seed + 294, x / 14.0, z / 14.0);
        final double pz = z + 6.0 * Noise.simplex(seed + 295, x / 14.0, z / 14.0);
        final int cellX = Noise.floor(px / TOWER_SPACING);
        final int cellZ = Noise.floor(pz / TOWER_SPACING);
        double height = 0.0;

        // 2. The tallest of the towers whose reach the point lies in.
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                final int i = cellX + dx;
                final int j = cellZ + dz;
                if (Noise.hash01(seed + 296, i, j) > 0.8) continue;

                final double tx = (i + 0.2 + 0.6 * Noise.hash01(seed + 297, i, j)) * TOWER_SPACING;
                final double tz = (j + 0.2 + 0.6 * Noise.hash01(seed + 298, i, j)) * TOWER_SPACING;
                final double size = Noise.hash01(seed + 299, i, j);
                final double radius = 14.0 + 18.0 * size;
                final double reach = Math.hypot(px - tx, pz - tz) / radius;
                if (reach >= 1.4) continue;

                final double tall = TOWER_HEIGHT * (0.5 + 0.5 * Noise.hash01(seed + 410, i, j)) * (0.6 + 0.4 * size);
                final double profile = reach < 1.0
                        ? Math.pow(1.0 - Math.pow(reach, 4.0), 0.4)
                        : 0.1 * Math.pow((1.4 - reach) / 0.4, 2.0);
                height = Math.max(height, tall * profile);
            }
        }

        return Math.min(room(macro), Math.floor(height * out.towerKarst));
    }

    /**
     * The height of badlands at a point, above the ground round them: soft clays standing in sharp ridges and
     * flat-topped remnants, cut down to the floor by gullies that branch at three sizes. Sets the column's
     * {@code badland}.
     */
    private double badlands(final double x, final double z, final double wx, final double wz, final double macro,
                            final double macroSlope, final double coast, final double moisture, final double volcanic,
                            final double zonal, final double regional, final Column out) {
        out.badland = 0.0;

        // 1. Climate and ground.
        if (moisture >= MARSH_DRIEST || zonal + Climate.reach(settings) <= BADLAND_COOLEST
                || volcanic >= 0.5 || macro < 4.0 || macroSlope >= 0.35 || coast <= 40.0) {
            return 0.0;
        }
        if (moisture <= 0.12 && zonal + Climate.reach(settings) <= DESERT_COOLEST) return 0.0;

        // Bent, since the outline of such broad noise runs nearly straight for hundreds of blocks.
        final double tx = x + 220.0 * Noise.fbm(seed + 420, x / 450.0, z / 450.0, 2, 0.5);
        final double tz = z + 220.0 * Noise.fbm(seed + 421, x / 450.0, z / 450.0, 2, 0.5);
        final double tract = Noise.smoothstep(0.1, 0.32, Noise.fbm(seed + 411, tx / 1100.0, tz / 1100.0, 2, 0.5));
        if (tract <= 0.0) return 0.0;

        // Badland clay is red country's. Red desert has badlands down into its driest ground; yellow desert has
        // none, and the semi-arid country round the deserts has them whatever its colour.
        final double temperature = Climate.temperature(settings, z, regional, macro);
        final double desert = (1.0 - Noise.smoothstep(0.21, 0.3, moisture))
                * Noise.smoothstep(DESERT_COOLEST, DESERT_COOLEST + 4.0, temperature);
        final double red = desert > 0.0 ? 1.0 - Noise.smoothstep(-3.0 * RED_BLEND, 3.0 * RED_BLEND, tint(x, z)) : 0.0;
        // Moisture and slope are smooth across the map, so the edges they set are broken up, as in the desert.
        final double rough = 0.03 * Noise.fbm(seed + 418, x / 90.0, z / 90.0, 2, 0.5);
        final double semiArid = Noise.smoothstep(0.15, 0.21, moisture + rough) * (1.0 - desert * (1.0 - red));
        final double weight = tract * clearOfLava(x, z, volcanic)
                * Math.max(desert * red, semiArid)
                * (1.0 - Noise.smoothstep(MARSH_DRIEST - 0.1, MARSH_DRIEST - 0.03, moisture + rough))
                * Noise.smoothstep(BADLAND_COOLEST, BADLAND_COOLEST + 3.0, temperature)
                * (1.0 - Noise.smoothstep(0.19, 0.32, macroSlope + rough)) * Noise.smoothstep(40.0, 150.0, coast);
        out.badland = weight;
        if (weight <= 0.0) return 0.0;

        // 2. Gullies along the lines where noises cross zero, the smaller ones bent so they branch and wind.
        final double bx = wx + 30.0 * Noise.fbm(seed + 412, wx / 120.0, wz / 120.0, 2, 0.5);
        final double bz = wz + 30.0 * Noise.fbm(seed + 413, wx / 120.0, wz / 120.0, 2, 0.5);
        final double main = Noise.smoothstep(0.0, 0.5, Math.abs(Noise.simplex(seed + 414, bx / 210.0, bz / 210.0)));
        final double side = Noise.smoothstep(0.0, 0.5, Math.abs(Noise.simplex(seed + 415, bx / 80.0, bz / 80.0)));
        final double rill = Noise.smoothstep(0.0, 0.45, Math.abs(Noise.simplex(seed + 416, bx / 28.0, bz / 28.0)));
        final double standing = main * (0.3 + 0.7 * side) * (0.75 + 0.25 * rill);
        final double tallest = BADLAND_HEIGHT * (0.7 + 0.3 * Noise.fbm(seed + 417, x / 600.0, z / 600.0, 2, 0.5));
        return Math.min(room(macro), tallest * Noise.smoothstep(0.0, 0.6, weight) * standing);
    }

    /**
     * The height of the dunes at a point, above the ground they lie on. They run in long crests across the
     * wind, each rising gently on its windward side and falling steeply to leeward, and they come and go along
     * their length; under them the sand lies in broader swells.
     */
    private double dunes(final double x, final double z, final Column out) {
        // One wind for the whole world: a direction that changed from place to place would crowd the crests
        // together far from the middle of the map.
        final double wind = 2.0 * Math.PI * Noise.hash01(seed + 278, 0, 0);
        final double cos = Math.cos(wind);
        final double sin = Math.sin(wind);
        final double along = x * cos + z * sin;
        final double across = z * cos - x * sin;
        final double bend = 16.0 * Noise.simplex(seed + 279, x / 180.0, z / 180.0)
                + 5.0 * Noise.simplex(seed + 280, x / 47.0, z / 47.0);
        final double phase = (along + bend) / DUNE_SPACING;
        final double place = phase - Math.floor(phase);
        final double profile = place < 1.0 - DUNE_LEE
                ? Math.pow(place / (1.0 - DUNE_LEE), 1.3)
                : Noise.smoothstep(0.0, 1.0, (1.0 - place) / DUNE_LEE);
        final double length = Noise.smoothstep(-0.35, 0.3, Noise.fbm(seed + 281, across / 150.0, along / 300.0, 2, 0.5));
        final double swell = 0.5 + 0.5 * Noise.fbm(seed + 282, x / 420.0, z / 420.0, 2, 0.5);

        return out.dunes * (DUNE_HEIGHT * profile * (0.35 + 0.65 * length) + 0.6 * DUNE_HEIGHT * swell);
    }

    /** True within the tongues of old lava that run out from the foot of a cone. */
    private boolean lavaTongue(final double wx, final double wz) {
        final double tongues = Noise.smoothstep(-0.35, 0.35, Noise.fbm(seed + 248, wx / 140.0, wz / 140.0, 3, 0.5));
        final double reach = 1.0 + LAVA_REACH * (0.15 + 0.85 * tongues);

        for (final Volcano volcano : map.volcanoes) {
            final double limit = volcano.radius() * reach;
            final double dx = wx - volcano.x();
            final double dz = wz - volcano.z();
            if (Math.abs(dx) < limit && Math.abs(dz) < limit && dx * dx + dz * dz < limit * limit) return true;
        }

        return false;
    }

    /**
     * The standing ground of a column near the coast, eased down toward a beach that rises from where the sea
     * floor begins, at {@code coast} -1, and back up to the ground's own height SHORE_BAND blocks inland. Ground
     * already below the beach is left as it is, and {@code dry} is how far the ground may be reshaped here.
     */
    private double shoreline(final double x, final double z, final double coast, final double standing,
                             final double macro, final double strata, final double macroSlope, final double dry) {
        // Ground that may not be reshaped stays as it is, and so does ground no higher than the sea, which every
        // beach rises from.
        if (dry == 0.0 || standing <= 0.0) return standing;

        // 1. The beach, rising more steeply in places.
        final double inland = coast + 1.0;
        final double rise = SHORE_RISE * (1.0 + 0.5 * Noise.simplex(seed + 249, x / 90.0, z / 90.0));
        final double beach = rise * inland;
        if (standing <= beach) return standing;

        // 2. Cliffs: tablelands, and headlands picked by a broad noise, more of them on steep coasts. Either
        // needs the coast to stand high.
        final double tall = Noise.smoothstep(CLIFF_LOW, CLIFF_HIGH, macro);
        double cliff = 0.0;
        if (tall != 0.0) {
            final double headland = Noise.smoothstep(0.15, 0.35, Noise.simplex(seed + 242, x / 480.0, z / 480.0)
                    + 0.5 * Noise.smoothstep(0.1, 0.5, macroSlope));
            cliff = tall * Math.max(Noise.smoothstep(0.3, 0.6, strata), headland);
        }

        // 3. The ground above the beach is let down by less the further inland it lies.
        final double eased = (1.0 - Noise.smoothstep(0.0, SHORE_BAND, inland)) * (1.0 - cliff) * dry;
        return standing - eased * (standing - beach);
    }

    /**
     * The floor of a column near the coast with a beach built over it: a strip of sand level with the water at the
     * foot of the land, then a foreshore that shelves down until it meets the floor. Behind the shoreline the sand
     * fills ground lower than the sea. The floor is only ever raised. {@code room} is how far the column may be
     * built on. Sets the column's {@code beach}.
     */
    private double beach(final double x, final double z, final double coast, final double floor, final double macro,
                         final double macroSlope, final double room, final Column out) {
        // Ground a block or more out of the water is the land's own.
        if (room <= 0.0 || floor >= 1.0) return floor;

        // 1. Blocks offshore, or inland. Within BEACH_NEAR of the shore the coast's distance runs BEACH_PACE to the
        // block.
        final double far = Math.max(0.0, -coast);
        if (far > BEACH_REACH) return floor;
        final double away = Math.abs(coast);
        final double blocks = away <= BEACH_NEAR ? away / BEACH_PACE : BEACH_NEAR / BEACH_PACE + (away - BEACH_NEAR) * 1.2;
        final double offshore = coast < 0.0 ? blocks : 0.0;
        final double inland = coast < 0.0 ? 0.0 : blocks;

        // 2. Where there is a beach: stretches of coast picked by a broad noise, and none where the sea is deep at
        // the shore, as in a fjord, or too narrow to build out into.
        final double threshold = 1.0 - 2.0 * settings.beachFrequency;
        final double picked = Noise.smoothstep(threshold - 0.12, threshold + 0.12,
                Noise.simplex(seed + 271, x / BEACH_STRETCH, z / BEACH_STRETCH)
                        + 0.25 * Noise.simplex(seed + 272, x / 90.0, z / 90.0));
        if (picked <= 0.0) return floor;

        // Water too narrow to build out into, such as an estuary or a strait, is found by looking BEACH_ROOM blocks
        // out to sea: open water lies further from land there, and the far shore of a channel nearer. A column
        // behind the shoreline is judged by the sea in front of it.
        double open = room * picked;
        double shoreDepth = -macro;
        final double ex = coastAt(x + 2.0, z) - coastAt(x - 2.0, z);
        final double ez = coastAt(x, z + 2.0) - coastAt(x, z - 2.0);
        final double length = Math.hypot(ex, ez);
        if (length > 1e-6) {
            final double look = BEACH_ROOM + inland;
            final double gained = -coastAt(x - ex / length * look, z - ez / length * look) - far;
            open *= Noise.smoothstep(0.2 * BEACH_ROOM, 0.6 * BEACH_ROOM, gained);
            if (inland > 0.0) {
                // To the shoreline and no further: under a steep shore the sea is soon much deeper than at its edge.
                final double step = Math.min(inland, 4.0 * coast / length);
                shoreDepth = -heightAt(x - ex / length * step, z - ez / length * step);
            }
        }
        open *= 1.0 - Noise.smoothstep(BEACH_DEEP * 0.5, BEACH_DEEP, shoreDepth);
        if (open <= 0.0) return floor;

        // 3. The sand runs wider on gentle shores than under steep ones.
        final double share = 0.5 + 0.5 * Noise.simplex(seed + 273, x / 60.0, z / 60.0);
        final double width = settings.beachWidth * Noise.lerp(BEACH_NARROWEST, BEACH_WIDEST, share)
                * (1.0 - 0.5 * Noise.smoothstep(0.1, 0.4, macroSlope));
        final double past = offshore - width;
        final double profile = past <= 0.0
                ? 0.3 + 0.6 * Math.pow(Math.max(0.0, -past) / Math.max(1.0, width), 2.0)
                : 0.3 - 0.35 * past - 0.02 * past * past;

        // 4. Toward the end of a stretch the sand sinks away. Next to the land it is held up for as long as the sand
        // in front of it is out of the water, however deep the hollow under it.
        final double held = 1.0 - Noise.smoothstep(0.0, Math.max(1.0, width), offshore);
        final double built = Noise.lerp(open, Math.max(open, Noise.smoothstep(0.2, 0.6, open)), held);
        final double raised = floor >= 0.0 || profile <= floor ? floor : floor + built * (profile - floor);

        out.beach = past <= 0.0 && built >= 0.5 && raised >= 0.0;
        return raised;
    }

    /** The coast's distance at a point, read through the warp as every column reads it. */
    private double coastAt(final double x, final double z) {
        return map.bilinear(map.coast, map.gridX(warpX(x, z)), map.gridZ(warpZ(x, z)));
    }

    /** The map's height at a point, read as {@link #coastAt} reads the coast. */
    private double heightAt(final double x, final double z) {
        return map.bilinear(map.height, map.gridX(warpX(x, z)), map.gridZ(warpZ(x, z)));
    }

    /**
     * The ground on and around a lava shelf: the top of the column a point lies in. On the shelf every column
     * stands to the level of the shelf at its own middle, give or take a block, so the ground is a pavement of
     * steps. At the shelf's edge the columns end in a cliff with broken ones at its foot, and beyond it a few
     * clusters stand in the sea as stacks. Elsewhere the ground stays as it was.
     */
    private double columns(final double x, final double z, final double natural, final boolean molten,
                           final boolean mouth, final Column out) {
        // 1. The column this point lies in, and the middle of it.
        final double across = (Math.sqrt(3.0) / 3.0 * x - z / 3.0) / COLUMN_SIZE;
        final double down = 2.0 / 3.0 * z / COLUMN_SIZE;
        int q = (int) Math.round(across);
        int r = (int) Math.round(down);
        final int third = (int) Math.round(-across - down);
        final double offQ = Math.abs(q - across);
        final double offR = Math.abs(r - down);
        final double offThird = Math.abs(third + across + down);
        if (offQ > offR && offQ > offThird) {
            q = -r - third;
        } else if (offR > offThird) {
            r = -q - third;
        }

        final double middleX = COLUMN_SIZE * Math.sqrt(3.0) * (q + r * 0.5);
        final double middleZ = COLUMN_SIZE * 1.5 * r;
        final double gx = map.gridX(warpX(middleX, middleZ));
        final double gz = map.gridZ(warpZ(middleX, middleZ));
        final double weight = map.bilinear(map.basalt, gx, gz);
        final double basalt = Math.min(1.0, weight);
        // A hold is whole: its columns stand to one level and no fissure crosses it.
        final boolean hold = weight > 1.5;
        // A river runs out to the middle of the first cell of sea, which the rim of a shelf, the fallen columns
        // at its foot and the stacks beyond would otherwise stand across.
        if (basalt <= 0.02 || (mouth && weight < 0.97)) return natural;

        final double own = Noise.hash01(seed + 184, q, r);
        final double shelf = shelfHeight(gx, gz);
        final double edge = basalt + 0.1 * Noise.simplex(seed + 181, middleX / 27.0, middleZ / 27.0) - SHELF_EDGE;

        // 2. On the shelf. Most of it is nearly level; in places the columns stand at odds with each other.
        if (!Double.isNaN(shelf) && edge > 0.0) {
            // Fissures run well inside the shelf, where its ground stands to one level on both sides of them.
            final double level = Math.floor(shelf + 0.5);
            // Toward its cone, and toward other land, the shelf gives way to that ground, so they meet without a
            // step. Only toward the sea does it end in a cliff.
            final double rising = landward(gx, gz, edge);
            final boolean deep = molten && !hold && rising <= 0.0 && weight >= 0.999 && weight <= 1.001
                    && level > FISSURE_DROP + FISSURE_DEPTH + 1.0;
            if (deep && Math.abs(Noise.simplex(seed + 186, middleX / 130.0, middleZ / 130.0)) < 0.03
                    && Noise.simplex(seed + 187, middleX / 420.0, middleZ / 420.0) > 0.35 && walled(q, r, level)) {
                out.columnar = true;
                out.fissure = level - FISSURE_DROP + 0.5;

                return level - FISSURE_DROP - FISSURE_DEPTH + 0.5;
            }

            // A column at odds with its neighbours stands a block under the shelf, or one to two over it.
            final double broken = Noise.smoothstep(0.3, 0.7, Noise.simplex(seed + 185, middleX / 70.0, middleZ / 70.0));
            double odd = 0.0;
            if (!hold && own < 0.04 + 0.3 * broken) {
                odd = -1.0;
            } else if (!hold && own > 0.96 - 0.3 * broken) {
                odd = 1.0 + Math.floor(1.9 * broken * own);
            }

            out.columnar = rising < 0.5;

            return Noise.lerp(level + odd + 0.5, natural, rising);
        }

        // 3. Fallen and half-drowned columns along the foot of the cliff, where that is in the sea.
        if (natural >= 0.0) return natural;

        if (!Double.isNaN(shelf) && edge > -0.14) {
            final double stump = Math.floor(shelf * own * own * own * Noise.smoothstep(-0.14, 0.0, edge) + 0.4 * own);
            if (stump < 1.0) return Math.min(natural, -1.5);

            out.columnar = true;

            return stump + 0.5;
        }

        // 4. Stacks out in the sea.
        final double cluster = Noise.fbm(seed + 182, middleX / STACK_SPACING, middleZ / STACK_SPACING, 2, 0.5);
        final double stands = Noise.smoothstep(0.34, 0.6, cluster) * Noise.smoothstep(0.03, 0.2, basalt);
        if (stands <= 0.0) return natural;

        final double tall = 0.25 + 0.75 * Noise.hash01(seed + 183, Noise.floor(middleX / 110.0), Noise.floor(middleZ / 110.0));
        final double stack = Math.floor(STACK_HEIGHT * tall * stands * (0.55 + 0.45 * own));
        if (stack < 1.0) return natural;

        out.columnar = true;

        return stack + 0.5;
    }

    /**
     * True when every column round the one numbered (q, r) is part of the same level of shelf, give or take a
     * block. Lava standing in a fissure there has rock higher than itself on every side: a column of the shelf
     * stands at most one block under its level, and the lava lies four under.
     */
    private boolean walled(final int q, final int r, final double level) {
        for (int side = 0; side < 6; side++) {
            final int nq = q + HEX_Q[side];
            final int nr = r + HEX_R[side];
            final double middleX = COLUMN_SIZE * Math.sqrt(3.0) * (nq + nr * 0.5);
            final double middleZ = COLUMN_SIZE * 1.5 * nr;
            final double gx = map.gridX(warpX(middleX, middleZ));
            final double gz = map.gridZ(warpZ(middleX, middleZ));
            final double edge = Math.min(1.0, map.bilinear(map.basalt, gx, gz))
                    + 0.1 * Noise.simplex(seed + 181, middleX / 27.0, middleZ / 27.0) - SHELF_EDGE;
            final double shelf = edge > 0.0 && landward(gx, gz, edge) <= 0.0 ? shelfHeight(gx, gz) : Double.NaN;
            if (Double.isNaN(shelf) || Math.floor(shelf + 0.5) < level - 1.0) return false;
        }

        return true;
    }

    /**
     * How far the shelf has given way to other ground at a position in map cells, in [0, 1]: to the foot of the
     * island's cone, where the map nodes round the position are cone and not shelf, or to land that is no part
     * of the island, at the shelf's edge. Toward the sea it gives way to nothing.
     *
     * @param edge how far inside the edge of the shelf the position lies; zero on the edge
     */
    private double landward(final double gx, final double gz, final double edge) {
        final int i = Noise.floor(gx);
        final int j = Noise.floor(gz);
        if (i < 0 || j < 0 || i >= map.size - 1 || j >= map.size - 1) return 0.0;

        final double fx = gx - i;
        final double fz = gz - j;
        double cone = 0.0;
        double land = 0.0;
        double sea = 0.0;
        for (int corner = 0; corner < 4; corner++) {
            final int index = (j + (corner >> 1)) * map.size + i + (corner & 1);
            final double share = ((corner & 1) == 0 ? 1.0 - fx : fx) * ((corner >> 1) == 0 ? 1.0 - fz : fz);
            if (!map.isLand(index)) {
                sea += share;
            } else if (map.basalt[index] < 1f) {
                land += share;
            } else if (map.strata[index] < 0.5f) {
                cone += share;
            }
        }

        final double toCone = Noise.smoothstep(0.0, 1.0, cone);
        final double toLand = land <= 0.0 ? 0.0 : (1.0 - Noise.smoothstep(0.0, 0.2, edge)) * land / (land + sea);

        return Math.max(toCone, toLand);
    }

    /** Level of a lava shelf at a position in map cells, read from its own nodes only, or NaN where none is near. */
    private double shelfHeight(final double gx, final double gz) {
        final int i = Noise.floor(gx);
        final int j = Noise.floor(gz);
        if (i < 0 || j < 0 || i >= map.size - 1 || j >= map.size - 1) return Double.NaN;

        final double fx = gx - i;
        final double fz = gz - j;
        double total = 0.0;
        double height = 0.0;
        for (int corner = 0; corner < 4; corner++) {
            final int index = (j + (corner >> 1)) * map.size + i + (corner & 1);
            if (map.basalt[index] < 1f || map.strata[index] < 0.5f) continue;

            final double share = ((corner & 1) == 0 ? 1.0 - fx : fx) * ((corner >> 1) == 0 ? 1.0 - fz : fz);
            total += share;
            height += share * map.height[index];
        }

        return total <= 0.0 ? Double.NaN : height / total;
    }

    private double warpX(final double x, final double z) {
        return x + 5.5 * Noise.simplex(seed + 111, x / 85.0, z / 85.0) + 2.0 * Noise.simplex(seed + 113, x / 31.0, z / 31.0);
    }

    private double warpZ(final double x, final double z) {
        return z + 5.5 * Noise.simplex(seed + 112, x / 85.0, z / 85.0) + 2.0 * Noise.simplex(seed + 114, x / 31.0, z / 31.0);
    }

    /**
     * Chutes running down the fall line, in [0, 1]. The pattern is noise drawn out along the direction the
     * mountainside faces, so it reads as lines worn down the slope and not as bumps.
     */
    private double chutes(final double gx, final double gz, final double x, final double z) {
        final double slopeX = map.bilinear(map.height, gx + 1.0, gz) - map.bilinear(map.height, gx - 1.0, gz);
        final double slopeZ = map.bilinear(map.height, gx, gz + 1.0) - map.bilinear(map.height, gx, gz - 1.0);
        if (slopeX == 0.0 && slopeZ == 0.0) return 0.0;

        // A line down a slope looks the same from either end, so headings span half a turn.
        final double turn = Math.atan2(slopeZ, slopeX) / Math.PI;
        final double heading = (turn - Math.floor(turn)) * CHUTE_HEADINGS;
        final int first = (int) heading % CHUTE_HEADINGS;
        final double blend = Noise.smoothstep(0.0, 1.0, heading - Math.floor(heading));

        return Noise.lerp(chutes(first, x, z), chutes((first + 1) % CHUTE_HEADINGS, x, z), blend);
    }

    private double chutes(final int heading, final double x, final double z) {
        final double angle = heading * Math.PI / CHUTE_HEADINGS;
        final double along = (x * Math.cos(angle) + z * Math.sin(angle)) / detailLength;
        final double across = (z * Math.cos(angle) - x * Math.sin(angle)) / detailLength;
        final double main = 1.0 - Math.min(1.0, Math.abs(Noise.simplex(seed + 140 + heading, across / 34.0, along / 170.0)));
        final double fine = 1.0 - Math.min(1.0, Math.abs(Noise.simplex(seed + 150 + heading, across / 15.0, along / 90.0)));

        return 0.85 * main * main + 0.15 * fine * fine;
    }

    /**
     * Depth of the radial gullies that rain cuts down a cone's flanks. The noise is read around a circle, so the
     * pattern runs down the slope and has no seam.
     */
    private double gullies(final Volcano volcano, final double x, final double z) {
        final double dx = x - volcano.x();
        final double dz = z - volcano.z();
        final double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance < 1.0) return 0.0;

        final double around = volcano.radius() / 85.0;
        final double down = distance / 420.0;
        final double noise = Noise.simplex(volcano.seed(), dx / distance * around + down, dz / distance * around - down);
        final double ridge = Math.min(1.0, Math.abs(noise));
        final double flank = Noise.smoothstep(1.4, 3.0, distance / volcano.crater())
                * (1.0 - Noise.smoothstep(0.6, 0.95, distance / volcano.radius()));

        // A second, finer set of gullies runs between the main ones.
        final double fineNoise = Noise.simplex(volcano.seed() + 3, dx / distance * around * 3.1 - down, dz / distance * around * 3.1 + down);
        final double fine = 1.0 - Math.min(1.0, Math.abs(fineNoise));

        return flank * ((4.0 + 0.07 * volcano.rise()) * Math.pow(1.0 - ridge, 2.5) + 3.5 * fine * fine);
    }

    /**
     * How far a place is covered by hills, in [0, 1], where about {@code share} of the ground is to be: patches
     * taken from a broad noise, with soft edges. All of it at a share of one, none at nothing.
     */
    private static double cover(final double share, final double noise) {
        if (share >= 0.995) return 1.0;
        if (share <= 0.005) return 0.0;

        final double line = 1.2 * (0.5 - share);
        return Noise.smoothstep(line - 0.1, line + 0.1, noise);
    }

    /**
     * Pulls a height toward the nearest step of a staircase. Tableland strata form tall sharp steps: flat benches
     * between cliffs. Basin floors form low soft ones, which leaves wide level fields. Steep mountainsides break
     * into bands of cliff and ledge, which tilt gently so the ledges do not ring a mountain like contour lines.
     * In hill country a hard bed crops out as a line of crags with gentle ground above and below it.
     */
    private double bench(final double height, final double x, final double z, final double calm, final double strata,
                         final double crags, final double scars, final double amount) {
        double result = height;
        if (amount <= 0.0) return result;

        if (scars > 0.02) {
            // Only some beds are hard enough to stand out, so most of a fellside stays a plain slope.
            final double tilt = 5.0 * Noise.simplex(seed + 136, x / 240.0, z / 240.0);
            final int bed = Noise.floor((result + tilt) / SCAR_STEP);
            if (Noise.hash01(seed + 137, bed, 0) < SCAR_SHARE) {
                result = Noise.lerp(result, Noise.step(result + tilt, SCAR_STEP, 0.16) - tilt, 0.8 * scars * amount);
            }
        }

        if (crags > 0.02) {
            final double tilt = 26.0 * Noise.simplex(seed + 133, x / 220.0, z / 220.0) + 5.0 * Noise.simplex(seed + 134, x / 48.0, z / 48.0);
            // The bands come and go across a mountainside, as outcrops do between slopes of scree.
            final double outcrop = Noise.smoothstep(0.25, 0.65, Noise.simplex(seed + 135, x / 110.0, z / 110.0));
            result = Noise.lerp(result, Noise.step(result + tilt, CRAG_STEP, 0.25) - tilt,
                    0.5 * crags * outcrop * amount);
        }

        if (strata > 0.02) {
            final double wobble = 3.0 * Noise.simplex(seed + 131, x / 140.0, z / 140.0);
            result = Noise.lerp(result, Noise.step(result + wobble, STRATA_STEP, 0.12) - wobble, strata * amount);
        }

        if (calm > 0.02) {
            final double wobble = 2.0 * Noise.simplex(seed + 132, x / 190.0, z / 190.0);
            result = Noise.lerp(result, Noise.step(result + wobble, FIELD_STEP, 0.15) - wobble, 0.9 * calm * amount);
        }

        return result;
    }
}
