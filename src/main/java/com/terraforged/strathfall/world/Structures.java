package com.terraforged.strathfall.world;

import java.util.concurrent.ConcurrentHashMap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Sites for structures, on three grids: small ruins and challenges on a dense one, outposts, temples, camps and
 * wrecks on a sparser one, and settlements on the sparsest. Each world-aligned cell holds at most one candidate,
 * placed by hash, and keeps it only where the ground suits: dry, level enough, away from rivers, lakes, salt flats
 * and the coast; for a wreck, sea deep enough to drown it; for a swamp or lake camp, the water. Every chunk and
 * section asks the same question of the same cell and gets the same answer, so nothing has to be coordinated. A
 * site gives way to one of a sparser grid that would come near it. The level holds on the lava shelves of island
 * volcanoes, made as room for towns, are sites of their own.
 *
 * <p>A candidate is first judged on rings of columns round its centre. Then the {@link Assembler} works out what
 * would stand there, and every column under that is judged too: the wider and taller the structure, and the more
 * mountainous the country, the less the ground under it may rise and fall. Structures thin out toward the cold
 * north and across mountains that are not hot.
 *
 * <p>A section asks this index which structures reach it, so a structure may reach as far from its centre as its
 * grid allows ({@link #reach}), or across the whole of a hold.
 *
 * <p>Most structures have a base of their own, so the ground is only made level close round the middle piece of
 * one, with an edge that wanders a little; a structure that follows the ground column by column has a small round
 * pad instead. The level stands at the higher part of the ground, so it is mostly built up rather than dug down,
 * and it blends into the land over a few blocks; {@link Terrain#sample} asks {@link #level} for that. A large
 * structure in volcanic country stands on a raised pedestal with a short steep edge. A site is judged on the
 * ground as it was before any levelling.
 */
public final class Structures {
    /** The least spacing allowed for the minor grid, and for the others. */
    public static final int MIN_MINOR_SPACING = 128;
    public static final int MIN_SPACING = 256;
    /** Blocks over which a pad blends back into the land around it. */
    public static final int BLEND = 8;
    /** How far a structure on a minor site may reach sideways from its centre, and one on any other grid site. */
    public static final int MINOR_REACH = 40;
    public static final int MAX_REACH = 96;
    /**
     * Blocks beyond a structure's pieces that trees, shrubs and boulders keep clear of: enough that only the edge of a
     * canopy leans over it; less for a Kweebec village, which stands right among its trees.
     */
    public static final int CLEARANCE = 3;
    private static final int FOREST_CLEARANCE = 1;
    /** How far from spawn, in blocks, every structure and dungeon is tier 1. */
    private static final double SPAWN_TIER_RADIUS = 1024.0;
    /** How far a round pad's edge wanders in or out, as a share of its radius, and the size of its wanderings. */
    private static final double PAD_WOBBLE = 0.3;
    private static final double PAD_NOISE = 12.0;
    /** The most blocks a pad reaches beyond its structure's middle piece, its edge wandering between none and this. */
    private static final double PAD_MARGIN = 3.0;
    /** The most the ground across a site may rise and fall before it is levelled, in blocks; more in dune country. */
    private static final int MAX_SPREAD = 12;
    private static final int ARID_SPREAD = 18;
    /** The same on a mountain, across the pad and across half as far again. */
    private static final int MOUNTAIN_SPREAD = 4;
    private static final int MOUNTAIN_MID_SPREAD = 6;
    /** The steepest the map's slope may be under the centre of a site on a mountain. */
    private static final double MOUNTAIN_SLOPE = 0.25;
    /** The most the ground just beyond a pad may stand above or below its level, in blocks. */
    private static final int MAX_BLEND_STEP = 16;
    /** Share of the way up the ground's heights across a site that its pad stands at: mostly built up. */
    private static final double PAD_HEIGHT = 0.75;
    /** How far a pedestal in volcanic country stands above the highest ground under it, and its blend. */
    private static final int PEDESTAL = 2;
    private static final int PEDESTAL_BLEND = 3;
    /**
     * How far off a river's bank the points on a site's rings must be; less than its centre, since every column
     * under the structure is judged after.
     */
    private static final double RING_RIVER_EDGE = 3.0;
    /** Points on each ring the ground is judged at. */
    private static final int RING = 16;
    /** How deep the sea must be over a wreck's centre before one is tried, in blocks. */
    private static final int WRECK_DEPTH = 13;
    /** Share of vanilla's rate of wrecks kept, since its oceans are far smaller than this world's. */
    private static final double WRECKS = 0.35;
    /** Spots in a cell tried in turn for a site on land, before the cell is left empty. */
    private static final int TRIES = 4;
    private static final int SETTLEMENT_TRIES = 10;
    /** Blocks between the columns judged under a structure, and the share of them that may stand off level. */
    private static final int FOOT_STEP = 3;
    private static final double OFF_LEVEL = 0.04;
    /** How far the boxes of a structure that follows the ground reach above and below its pieces, for the fitting. */
    private static final int MAX_FIT_ALLOWED = 12;
    /** The least the ground under a structure that follows it may stand off its level, in blocks. */
    private static final double FITTED_ALLOWANCE = 6.0;
    /** How much further the ground across a site may rise and fall when its structure follows the ground. */
    private static final double FOLLOWING_SPREAD = 1.5;
    /** How far a dungeon's pieces may reach sideways from its entrance. */
    public static final int DUNGEON_REACH = 112;
    /** Sea-level temperature, in deg C, from which land counts as hot and its mountains as no sparser. */
    private static final double HOT = 14.0;
    /** Shares of structures kept at the cold northern edge of the world, and on the highest, steepest mountains. */
    private static final double NORTH_KEEP = 0.35;
    private static final double NORTH_SETTLEMENT_KEEP = 0.6;
    private static final double MOUNTAIN_KEEP = 0.4;
    /** How closely woodland must cover a column for it to count as forest, and the ring round a Kweebec village. */
    private static final double WOODS = 0.5;
    private static final double KWEEBEC_EDGE_WOODS = 0.3;
    /** Land colder than this, in deg C, is glacial country. */
    private static final double GLACIAL_TEMPERATURE = -3.0;
    /** Share of the ring round a Kweebec village that must be woodland. */
    private static final double KWEEBEC_RING_WOODS = 0.75;
    /**
     * How much of a swamp a column must be to hold a swamp camp's centre, and the ring {@link #SWAMP_RING} blocks
     * out from it; swamps are small, so the camp's own edges may stand in the marsh around them.
     */
    private static final double SWAMP_CENTRE = 0.6;
    private static final double SWAMP_EDGE = 0.25;
    private static final int SWAMP_RING = 24;
    /** How deep a swamp camp's water may be, in blocks. */
    private static final int SWAMP_DEPTH = 4;
    /** Blocks between the points a settlement cell is searched at for a swamp or a lake. */
    private static final int SWAMP_SEARCH = 64;
    /** How far out from a lake camp's centre the lake must reach on every side, and how deep it must be there. */
    private static final int LAKE_RING = 16;
    private static final int LAKE_DEPTH = 3;
    /** How far a unique near spawn stands from it, in blocks, and how far it may go when nothing nearer suits. */
    private static final int NEAR_SPAWN_MIN = 100;
    private static final int NEAR_SPAWN_MAX = 300;
    private static final int NEAR_SPAWN_WIDEST = 400;
    /** How far from the spot the world chose spawn's own unique may stand, in blocks, and in how many steps out. */
    private static final int AT_SPAWN = 48;
    private static final int AT_SPAWN_STEPS = 4;
    /** Distances and angles a ring of spots for a unique is tried at. */
    private static final int RING_DISTANCES = 8;
    private static final int RING_ANGLES = 8;
    /** How far any other unique's pieces keep from where players start, in blocks. */
    private static final int SPAWN_KEEP = 48;
    /** Extra blocks a grid site keeps from a unique beyond keeping clear of it, and a grid temple's least distance. */
    private static final int UNIQUE_CLEARANCE = 64;
    private static final int GRID_TEMPLE_GAP = 500;
    /** Square blocks of world for each copy of a unique spread across the world, and spots tried in each one's cell. */
    private static final double UNIQUE_AREA = 4096.0 * 4096.0;
    private static final int WORLD_TRIES = 8;
    /** Mixed into the seed of a unique placed by force, so what is built for it is never one built for a trial. */
    private static final int FORCED = 0x6f726365;

    /** The vanilla zones, by what kind of country a site stands in; a wreck takes the climate of the sea over it. */
    public enum Region {
        /** Zone 1: temperate plains and woods. */
        TEMPERATE,
        /** Zone 2: desert, savanna, scrub and steppe. */
        ARID,
        /** Zone 3: tundra, taiga, glaciers and cold mountains. */
        COLD,
        /** Zone 4: volcanoes, ash and lava. */
        VOLCANIC,
        /** Zone 4: hot wet jungle. */
        JUNGLE;

        public static final Region[] VALUES = values();
    }

    /** What stands on a site, with the radius in blocks of the ground it is judged across. */
    public enum Kind {
        /** A small ruin, camp, house or well of the country's own stone or wood. */
        INCIDENTAL(8),
        /** An outpost, encounter or mage tower, harder the further from spawn. */
        ENCOUNTER(22),
        /** A small challenge dungeon. */
        CHALLENGE(8),
        /** A temple entrance, rare. */
        TEMPLE(20),
        /** A wreck on the sea floor. */
        SHIPWRECK(22),
        /** A camp high in cold mountains. */
        CAMP(16),
        /** A Kweebec village of oak and birch, in broadleaf woods. */
        KWEEBEC(30),
        /** A Kweebec village of autumn leaves, in maple and aspen woods. */
        KWEEBEC_AUTUMN(26),
        /** A Kweebec village among redwoods and cedars. */
        KWEEBEC_REDWOOD(30),
        /** The Kweebec camp of a swamp, standing in its water. */
        SWAMP_KWEEBEC(30),
        /** A Trork encampment in temperate country. */
        TRORK(26),
        /** A Feran settlement in dry country. */
        FERAN(24),
        /** A Scarak hive's base, in dry country. */
        SCARAK(26),
        /** An Outlander camp in the cold. */
        OUTLANDER(22),
        /** An Outlander camp standing out on a cold lake. */
        OUTLANDER_LAKE(28),
        /** The largest Outlander camps, walled villages far out in the cold. */
        OUTLANDER_VILLAGE(44),
        /** A town, village or city ruin on a hold of a volcano's shelf; its radius is the hold's. */
        CITY(0),
        /** A dungeon, its entrance on the ground and the rest of it under the ground. */
        DUNGEON(12),
        /** One of vanilla's unique prefabs, placed once per world apart from the grids; its radius is its own. */
        UNIQUE(24);

        public static final Kind[] VALUES = values();

        public final int radius;

        Kind(final int radius) {
            this.radius = radius;
        }

        /** True for the small structures of the dense grid. */
        public boolean minor() {
            return this == INCIDENTAL || this == CAMP;
        }

        /** True for the Kweebec villages that stand among the trees of a forest. */
        public boolean forest() {
            return this == KWEEBEC || this == KWEEBEC_AUTUMN || this == KWEEBEC_REDWOOD;
        }

        /**
         * True for the structures vanilla fits to the heightmap, whose middle piece follows the ground column by
         * column: the camps of each people and the towns of zone 4. Their ground may rise and fall further.
         */
        public boolean follows() {
            return switch (this) {
                case KWEEBEC, KWEEBEC_AUTUMN, KWEEBEC_REDWOOD, TRORK, FERAN, SCARAK, OUTLANDER, OUTLANDER_VILLAGE, CITY ->
                        true;
                default -> false;
            };
        }

        /** True where what stands on the site stands in water: a wreck, or a camp on a swamp or a lake. */
        public boolean wet() {
            return this == SHIPWRECK || this == SWAMP_KWEEBEC || this == OUTLANDER_LAKE;
        }
    }

    /** Where a unique prefab stands: at spawn, a little way from spawn, or anywhere in the world. */
    public enum Anchor {
        SPAWN,
        NEAR_SPAWN,
        WORLD,
    }

    /** A box of blocks one piece of a structure fills, inclusive. */
    public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        boolean contains(final int x, final int z, final int margin) {
            return x >= minX - margin && x <= maxX + margin && z >= minZ - margin && z <= maxZ + margin;
        }

        /** How far (x, z) lies outside this box sideways; zero inside it. */
        double distance(final double x, final double z) {
            final double dx = Math.max(Math.max(minX - x, x - (maxX + 1)), 0.0);
            final double dz = Math.max(Math.max(minZ - z, z - (maxZ + 1)), 0.0);
            return Math.sqrt(dx * dx + dz * dz);
        }

        boolean meets(final Box other, final int margin) {
            return minX - margin <= other.maxX && maxX + margin >= other.minX
                    && minZ - margin <= other.maxZ && maxZ + margin >= other.minZ;
        }

        Box union(final Box other) {
            return new Box(Math.min(minX, other.minX), Math.min(minY, other.minY), Math.min(minZ, other.minZ),
                    Math.max(maxX, other.maxX), Math.max(maxY, other.maxY), Math.max(maxZ, other.maxZ));
        }
    }

    /**
     * What would stand on a site, worked out before the site is kept: the boxes its pieces fill, the first being
     * its middle piece, and whether its middle piece follows the ground column by column.
     */
    public record Footprint(List<Box> boxes, boolean fitted) {}

    /**
     * One of vanilla's unique prefabs to place: its name, the catalogue's entry for it, where it stands, the radius of
     * the ground it is judged across, how far its centre keeps from any other unique's, and the region it belongs to.
     */
    public record Unique(String id, int entry, Anchor anchor, int radius, int exclusion, Region region) {}

    /** Where a unique was placed, and whether it had to be placed by force where nothing suited. */
    public record Placed(Unique unique, Site site, boolean forced) {}

    /** A unique's site and the box of ground its levelling may change. */
    private record UniqueGround(Site site, Box box) {}

    /** Works out what stands on a site; the mod sets one before any site is asked for. */
    public interface Assembler {
        /**
         * What would stand on the site, or null when nothing fits it. The ground the site's structure stands on is
         * to be read with {@link Structures#ground}, never by sampling the terrain, which would ask after the site
         * being found.
         */
        Footprint assemble(Site site);

        /** The boxes everything standing on a kept site fills, those under the ground included. */
        List<Box> volume(Site site);

        /** The column players start in, inside what stands on a site, or null where its structure sets none. */
        int[] start(Site site);
    }

    /**
     * A structure's site: its centre, the Y it stands on, the radius of the ground it was judged across, what
     * country it stands in, what stands there and the catalogue's entry for it (or -1 for a hold, whose town is
     * chosen from all of them), its tier from 1 (near spawn) to 3, and its seed. {@code levelled}
     * is false for a wreck on the sea floor, a camp standing in water and a town on a hold, which take the ground
     * as it is. {@code pad} is the box the level ground fits round, or null for a round pad of {@code radius};
     * {@code blend} is how far the level blends back into the land. {@code boxes} and {@code bounds} are what
     * stands there and the box round all of it, or null where nothing has been worked out.
     */
    public record Site(int x, int y, int z, int radius, Region region, Kind kind, int entry, int tier, int seed,
                       boolean levelled, Box pad, int blend, List<Box> boxes, Box bounds) {
        Site(final int x, final int y, final int z, final int radius, final Region region, final Kind kind,
             final int entry, final int tier, final int seed, final boolean levelled) {
            this(x, y, z, radius, region, kind, entry, tier, seed, levelled, null, BLEND, null, null);
        }

        /**
         * This site with its level ground fitted round the box of its middle piece, as it will be once what stands
         * on it is known; for working out the rest of what stands on it.
         */
        public Site padded(final Box middle) {
            return new Site(x, y, z, radius, region, kind, entry, tier, seed, levelled, middle, blend, boxes, bounds);
        }

        Site withBlend(final int blend) {
            return new Site(x, y, z, radius, region, kind, entry, tier, seed, levelled, pad, blend, boxes, bounds);
        }

        Site with(final Footprint footprint) {
            final List<Box> pieces = List.copyOf(footprint.boxes());
            Box all = pieces.get(0);
            for (final Box box : pieces) {
                all = all.union(box);
            }

            return new Site(x, y, z, radius, region, kind, entry, tier, seed, levelled, footprint.fitted() ? null : pieces.get(0),
                    blend, pieces, all);
        }

        /** True when (x, z) lies on this site's level ground, widened by {@code margin}. */
        public boolean covers(final int bx, final int bz, final int margin) {
            return edge(this, bx, bz) <= margin;
        }

        /** True when trees, shrubs and boulders must keep off (x, z). */
        public boolean occupies(final int bx, final int bz) {
            if (boxes == null) return covers(bx, bz, CLEARANCE);

            final int margin = kind.forest() ? FOREST_CLEARANCE : CLEARANCE;
            for (int i = 0; i < boxes.size(); i++) {
                if (boxes.get(i).contains(bx, bz, margin)) return true;
            }

            return false;
        }

        /** The farthest this site's level ground and its blend may reach from its centre, sideways. */
        int extent() {
            if (pad != null) {
                return Math.max(Math.max(x - pad.minX, pad.maxX - x), Math.max(z - pad.minZ, pad.maxZ - z))
                        + (int) Math.ceil(PAD_MARGIN) + blend;
            }

            return (int) Math.ceil(radius * (1.0 + PAD_WOBBLE)) + blend;
        }
    }

    private static final Site NONE = new Site(0, 0, 0, 0, Region.TEMPERATE, Kind.INCIDENTAL, -1, 0, 0, false);

    /** The grids sites are found on: small structures, larger ones, and settlements. */
    public enum Layer {
        MINOR,
        MAJOR,
        SETTLEMENT,
        DUNGEON,
    }

    /**
     * The kinds of country vanilla's biomes stand for, as they can be told on this world's ground: what a site's
     * structure is chosen by, together with its region and tier.
     */
    public enum Habitat {
        PLAINS,
        FOREST_BROADLEAF,
        FOREST_AUTUMN,
        FOREST_REDWOOD,
        TAIGA,
        TUNDRA,
        GLACIAL,
        SAVANNA,
        DESERT,
        DUNES,
        MESA,
        MOUNTAIN,
        SWAMP,
        LAKE,
        OCEAN,
        BURNT_FOREST,
        VOLCANIC_PLAINS,
        ASH_WASTES,
        LAVA,
        JUNGLE;

        public static final Habitat[] VALUES = values();
    }

    /**
     * What a site of a grid may hold: which of the catalogue's entries, of which kind, and how many sites per
     * square block vanilla gives that country, for all of its entries together.
     */
    public record Choice(Kind kind, int entry, double rate) {}

    /** Chooses what stands on a site from vanilla's own placements; the mod sets one before any site is asked for. */
    public interface Catalogue {
        /**
         * What a site of the layer given may hold in the country given, picked by {@code pick} in [0, 1) in
         * proportion to how common vanilla makes each; null where vanilla places nothing of the layer there.
         */
        Choice choose(Layer layer, Region region, Habitat habitat, int tier, double pick);
    }

    /** One grid of sites: its spacing, its salt, how far its structures reach, and its cells as worked out so far. */
    private static final class Grid {
        final Layer layer;
        final int spacing;
        final int salt;
        final int reach;
        /** A site keeps this far in from its cell's edge, so neither its pad nor its neighbours' structures meet it. */
        final int margin;
        /** No cell lies at the key the map reserves as its empty marker, cell (-2147483648, 0). */
        final ConcurrentHashMap<Long, Site> cells = new ConcurrentHashMap<>();

        Grid(final Layer layer, final int spacing, final int salt, final int reach) {
            this.layer = layer;
            this.spacing = spacing;
            this.salt = salt;
            this.reach = reach;
            this.margin = reach + (int) Math.ceil(PAD_MARGIN) + BLEND;
        }
    }

    private final int seed;
    private final Settings settings;
    private final Terrain terrain;
    private final int spawnX;
    private final int spawnZ;
    private final Grid minor;
    private final Grid major;
    private final Grid settlements;
    private final Grid dungeons;
    /** One site for each hold, which is level already. */
    private final List<Site> holds = new ArrayList<>();
    /**
     * The unique prefabs' sites, placed once before any grid site is asked for, and the box each one's ground fills.
     */
    private volatile List<Site> uniques = List.of();
    private volatile List<UniqueGround> uniqueGrounds = List.of();
    private volatile Assembler assembler;
    private volatile Catalogue catalogue;
    // Separate scratch columns, since finding one site may find another, and judging a structure asks the ground.
    private final ThreadLocal<Terrain.Column> column = ThreadLocal.withInitial(Terrain.Column::new);
    private final ThreadLocal<Terrain.Column> footColumn = ThreadLocal.withInitial(Terrain.Column::new);
    private final ThreadLocal<Terrain.Column> groundColumn = ThreadLocal.withInitial(Terrain.Column::new);
    private final ThreadLocal<Memo> memos = ThreadLocal.withInitial(Memo::new);

    /**
     * The cell each grid last gave a site for on one thread, and that site, which the columns of a cell share.
     * A grid's cells never change once found, so what is remembered stays true.
     */
    private static final class Memo {
        /** No grid cell has this key, so a slot holding it has nothing remembered yet. */
        private static final long NO_CELL = Long.MIN_VALUE;

        final long[] cells = new long[Layer.values().length];
        final Site[] sites = new Site[Layer.values().length];

        Memo() {
            Arrays.fill(cells, NO_CELL);
        }
    }

    Structures(final int seed, final Settings settings, final Terrain terrain, final MacroMap map, final int spawnX,
               final int spawnZ) {
        this.seed = seed;
        this.settings = settings;
        this.terrain = terrain;
        this.spawnX = spawnX;
        this.spawnZ = spawnZ;
        this.minor = new Grid(Layer.MINOR, settings.minorStructureSpacing, 241, MINOR_REACH);
        this.major = new Grid(Layer.MAJOR, settings.structureSpacing, 251, MAX_REACH);
        this.settlements = new Grid(Layer.SETTLEMENT, settings.settlementSpacing, 271, MAX_REACH);
        this.dungeons = new Grid(Layer.DUNGEON, settings.dungeonSpacing, 291, DUNGEON_REACH);

        if (settings.settlementSpacing > 0) {
            final Terrain.Column c = new Terrain.Column();
            for (final double[] hold : map.holds) {
                final int x = (int) Math.round(hold[0]);
                final int z = (int) Math.round(hold[1]);
                terrain.sample(x, z, c, false);
                holds.add(new Site(x, c.ground, z, (int) hold[2], Region.VOLCANIC, Kind.CITY, -1, tier(x, z),
                        Noise.hash(seed + 281, x, z), false));
            }
        }
    }

    /** The boxes everything standing on a site fills, those under the ground included. */
    public List<Box> volume(final Site site) {
        final Assembler builder = assembler;
        if (builder != null) return builder.volume(site);

        return site.boxes == null ? List.of() : site.boxes;
    }

    /**
     * Sets what works out the structure on each site. Without one, sites are judged on their rings alone and
     * nothing is known of what stands on them.
     */
    public void assembler(final Assembler assembler) {
        this.assembler = assembler;
    }

    /** Sets what chooses the structure on each site. Without one, only the holds are sites. */
    public void catalogue(final Catalogue catalogue) {
        this.catalogue = catalogue;
    }

    /**
     * Places the unique prefabs: spawn's own first, then those near spawn, then those spread across the world, one
     * copy for every {@link #UNIQUE_AREA} of it. Each keeps apart from the holds and from those placed before it.
     * Call it once, after the assembler and catalogue are set and before any grid site is asked for, since grid sites
     * keep clear of what it places. It asks no grid, so what it places never depends on the order chunks are made in.
     *
     * @return what was placed, in the order it was placed
     */
    public synchronized List<Placed> placeUniques(final List<Unique> specs) {
        // 1. Each unique in turn.
        final List<Unique> ordered = new ArrayList<>(specs);
        ordered.sort(Comparator.comparingInt(spec -> spec.anchor().ordinal()));
        final List<Placed> placed = new ArrayList<>();
        for (final Unique spec : ordered) {
            switch (spec.anchor()) {
                case SPAWN -> add(placed, placeAtSpawn(spec, placed));
                case NEAR_SPAWN -> add(placed, placeNearSpawn(spec, placed));
                case WORLD -> placeAcross(spec, placed);
            }
        }

        // 2. Published whole, the sites before the boxes of ground that guard them.
        final List<Site> sites = new ArrayList<>(placed.size());
        final List<UniqueGround> grounds = new ArrayList<>(placed.size());
        for (final Placed one : placed) {
            final Site site = one.site();
            final int reach = site.extent();
            sites.add(site);
            grounds.add(new UniqueGround(site, new Box(site.x - reach, 0, site.z - reach, site.x + reach, 0,
                    site.z + reach)));
        }
        uniques = List.copyOf(sites);
        uniqueGrounds = List.copyOf(grounds);

        return List.copyOf(placed);
    }

    private static void add(final List<Placed> placed, final Placed one) {
        if (one != null) {
            placed.add(one);
        }
    }

    /**
     * Spawn's own unique: on the spot the world chose for spawn, or failing that the nearest spot round it that
     * suits, out to {@link #AT_SPAWN} blocks; failing any, by force.
     */
    private Placed placeAtSpawn(final Unique spec, final List<Placed> placed) {
        final List<int[]> spots = new ArrayList<>();
        spots.add(new int[]{spawnX, spawnZ});
        final double phase = Noise.hash01(seed + 3301, 0, 0) * 2.0 * Math.PI;
        for (int step = 1; step <= AT_SPAWN_STEPS; step++) {
            final double distance = AT_SPAWN * step / (double) AT_SPAWN_STEPS;
            for (int a = 0; a < RING_ANGLES; a++) {
                final double angle = phase + a * 2.0 * Math.PI / RING_ANGLES;
                spots.add(new int[]{spawnX + (int) Math.round(Math.cos(angle) * distance),
                        spawnZ + (int) Math.round(Math.sin(angle) * distance)});
            }
        }

        final Placed found = place(spec, spots, placed);
        return found != null ? found : force(spec, spots, placed);
    }

    /**
     * A unique near spawn: on the lowest, most level ground that suits {@link #NEAR_SPAWN_MIN} to
     * {@link #NEAR_SPAWN_MAX} blocks from it, then out to {@link #NEAR_SPAWN_WIDEST}; failing any, by force.
     */
    private Placed placeNearSpawn(final Unique spec, final List<Placed> placed) {
        final int[] centre = spawnCentre(placed);
        final List<int[]> near = lowestFirst(ring(centre, NEAR_SPAWN_MIN, NEAR_SPAWN_MAX, 3303), spec.radius());
        final Placed found = place(spec, near, placed);
        if (found != null) return found;

        final List<int[]> far = lowestFirst(ring(centre, NEAR_SPAWN_MAX, NEAR_SPAWN_WIDEST, 3305), spec.radius());
        final Placed wider = place(spec, far, placed);
        if (wider != null) return wider;

        final List<int[]> all = new ArrayList<>(near);
        all.addAll(far);
        return force(spec, all, placed);
    }

    /**
     * Copies of a unique spread across the world, one in each of as many cells of it as there are copies, taken in
     * an order of the seed's own; a copy whose cell has nowhere that suits is left out.
     */
    private void placeAcross(final Unique spec, final List<Placed> placed) {
        final double area = (double) settings.worldSize * settings.worldSize;
        final int copies = (int) Math.max(1, Math.round(area / UNIQUE_AREA));
        final int side = (int) Math.ceil(Math.sqrt(copies));
        final double cell = settings.worldSize / (double) side;
        final List<Integer> cells = new ArrayList<>(side * side);
        for (int i = 0; i < side * side; i++) {
            cells.add(i);
        }
        Collections.shuffle(cells, new Random(seed * 31L + spec.entry()));

        for (int copy = 0; copy < copies; copy++) {
            final int at = cells.get(copy);
            final double minX = (at % side) * cell - settings.halfSize();
            final double minZ = (at / side) * cell - settings.halfSize();
            final List<int[]> spots = new ArrayList<>(WORLD_TRIES);
            for (int t = 0; t < WORLD_TRIES; t++) {
                final int hash = Noise.hash(seed + 3313 + 17 * t, at, spec.entry());
                spots.add(new int[]{(int) (minX + cell * (0.1 + 0.8 * (hash & 0xffff) / 65536.0)),
                        (int) (minZ + cell * (0.1 + 0.8 * (hash >>> 16) / 65536.0))});
            }

            add(placed, place(spec, lowestFirst(spots, spec.radius()), placed));
        }
    }

    /** The centre of spawn's own unique if it was placed, else spawn. */
    private int[] spawnCentre(final List<Placed> placed) {
        for (final Placed one : placed) {
            if (one.unique().anchor() == Anchor.SPAWN) return new int[]{one.site().x, one.site().z};
        }

        return new int[]{spawnX, spawnZ};
    }

    /** Where players start: where spawn's own unique starts them if it was placed and sets that, else its centre. */
    private int[] start(final List<Placed> placed) {
        final Assembler builder = assembler;
        for (final Placed one : placed) {
            if (one.unique().anchor() != Anchor.SPAWN) continue;

            final int[] start = builder == null ? null : builder.start(one.site());
            return start != null ? start : new int[]{one.site().x, one.site().z};
        }

        return new int[]{spawnX, spawnZ};
    }

    /** Spots round a centre between two distances, at angles turned by a hash for each distance. */
    private List<int[]> ring(final int[] centre, final int min, final int max, final int salt) {
        final List<int[]> spots = new ArrayList<>(RING_DISTANCES * RING_ANGLES);
        for (int d = 0; d < RING_DISTANCES; d++) {
            final double distance = min + (max - min) * (d + 0.5) / RING_DISTANCES;
            final double phase = Noise.hash01(seed + salt, d, 0) * 2.0 * Math.PI;
            for (int a = 0; a < RING_ANGLES; a++) {
                final double angle = phase + a * 2.0 * Math.PI / RING_ANGLES;
                spots.add(new int[]{centre[0] + (int) Math.round(Math.cos(angle) * distance),
                        centre[1] + (int) Math.round(Math.sin(angle) * distance)});
            }
        }

        return spots;
    }

    /**
     * The spots, on the lowest and most level ground first: the mean height across a ring of the radius given and
     * its centre, plus how far it rises and falls there. Spots of the same order keep theirs.
     */
    private List<int[]> lowestFirst(final List<int[]> spots, final int radius) {
        final Terrain.Column c = column.get();
        final double[] keys = new double[spots.size()];
        for (int i = 0; i < spots.size(); i++) {
            final int[] spot = spots.get(i);
            int low = Integer.MAX_VALUE;
            int high = Integer.MIN_VALUE;
            double sum = 0.0;
            for (int k = 0; k <= RING_ANGLES; k++) {
                final double angle = k * 2.0 * Math.PI / RING_ANGLES;
                final int reach = k == 0 ? 0 : radius;
                terrain.sample(spot[0] + (int) Math.round(Math.cos(angle) * reach),
                        spot[1] + (int) Math.round(Math.sin(angle) * reach), c, false);
                low = Math.min(low, c.ground);
                high = Math.max(high, c.ground);
                sum += c.ground;
            }
            keys[i] = sum / (RING_ANGLES + 1) + (high - low);
        }

        final Integer[] order = new Integer[spots.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        Arrays.sort(order, Comparator.comparingDouble((Integer i) -> keys[i]).thenComparingInt(i -> i));

        final List<int[]> sorted = new ArrayList<>(spots.size());
        for (final Integer i : order) {
            sorted.add(spots.get(i));
        }

        return sorted;
    }

    /**
     * The first of the spots, in order, where a unique suits the ground as a grid site must, in its own region, and
     * keeps apart from the uniques placed before it; null for none.
     */
    private Placed place(final Unique spec, final List<int[]> spots, final List<Placed> placed) {
        final Terrain.Column c = column.get();
        for (final int[] spot : spots) {
            terrain.sample(spot[0], spot[1], c, false);
            final Region region = region(c);
            if (region != spec.region()) continue;

            final Choice choice = new Choice(Kind.UNIQUE, spec.entry(), 0.0);
            final Site candidate = land(spot[0], spot[1], Noise.hash(seed + 3307, spot[0], spot[1]), choice,
                    spec.radius(), region, tier(spot[0], spot[1]), c);
            final Site site = keepUnique(spec, candidate, placed, true);
            if (site != null) return new Placed(spec, site, false);
        }

        return null;
    }

    /**
     * A unique placed by force where nothing suited: at the first of the spots whose structure can be built and keeps
     * apart from the uniques before it, with no water under its level ground if any spot has none; its ground is
     * levelled as for any site. Null only where it cannot be built at all.
     */
    private Placed force(final Unique spec, final List<int[]> spots, final List<Placed> placed) {
        final Terrain.Column c = footColumn.get();
        for (int pass = 0; pass < 2; pass++) {
            for (final int[] spot : spots) {
                final Site site = keepUnique(spec, forced(spec, spot[0], spot[1]), placed, false);
                if (site == null || pass == 0 && !dry(site, c)) continue;

                return new Placed(spec, site, true);
            }
        }

        return null;
    }

    /** A unique's site at (x, z) with no judging of the ground: its level as a grid site's would stand. */
    private Site forced(final Unique spec, final int x, final int z) {
        final Terrain.Column c = column.get();
        terrain.sample(x, z, c, false);
        final Region region = region(c);
        final int[] heights = new int[RING + 1];
        heights[0] = c.ground;
        for (int i = 0; i < RING; i++) {
            final double angle = i * (2.0 * Math.PI / RING);
            terrain.sample(x + (int) Math.round(Math.cos(angle) * spec.radius()),
                    z + (int) Math.round(Math.sin(angle) * spec.radius()), c, false);
            heights[i + 1] = c.ground;
        }
        Arrays.sort(heights);

        return new Site(x, heights[(int) Math.round(PAD_HEIGHT * RING)], z, spec.radius(), region, Kind.UNIQUE,
                spec.entry(), tier(x, z), Noise.hash(seed + 3307, x, z) ^ FORCED, true);
    }

    /**
     * The candidate with what stands on it, if it keeps apart from the uniques placed before it and, when
     * {@code strict}, its structure fits the ground; otherwise null.
     */
    private Site keepUnique(final Unique spec, final Site candidate, final List<Placed> placed, final boolean strict) {
        if (candidate == null || !apartFromUniques(spec, candidate, placed)) return null;

        final Assembler builder = assembler;
        if (builder == null) return candidate;

        final Footprint footprint = builder.assemble(candidate);
        if (footprint == null || footprint.boxes().isEmpty()) return null;

        final Site site = candidate.with(footprint);
        if (strict && !fits(site, footprint.fitted())) return null;

        return apartFromUniques(spec, site, placed) ? site : null;
    }

    /**
     * True when a unique's site keeps clear of the holds and of every unique placed before it, its centre at least
     * the larger of their exclusions from theirs, and, unless it is spawn's own, its pieces {@link #SPAWN_KEEP} blocks
     * from where players start. A unique near spawn keeps to its ring rather than to spawn's own exclusion.
     */
    private boolean apartFromUniques(final Unique spec, final Site site, final List<Placed> placed) {
        for (final Site hold : holds) {
            if (!apart(site, hold)) return false;
        }

        for (final Placed other : placed) {
            if (!apart(site, other.site())) return false;

            final boolean ringed = spec.anchor() == Anchor.NEAR_SPAWN && other.unique().anchor() == Anchor.SPAWN;
            final double distance = Math.hypot(site.x - other.site().x, site.z - other.site().z);
            if (!ringed && distance < Math.max(spec.exclusion(), other.unique().exclusion())) return false;
        }

        if (spec.anchor() == Anchor.SPAWN) return true;

        final int[] start = start(placed);
        final double from = site.bounds != null ? site.bounds.distance(start[0] + 0.5, start[1] + 0.5)
                : Math.hypot(site.x - start[0], site.z - start[1]) - site.extent();
        return from >= SPAWN_KEEP;
    }

    /** How far the structure on a site may reach sideways from its centre. */
    public static int reach(final Site site) {
        if (site.kind == Kind.CITY) return site.radius;
        if (site.kind == Kind.DUNGEON) return DUNGEON_REACH;

        return site.kind.minor() ? MINOR_REACH : MAX_REACH;
    }

    /**
     * How far (x, z) lies beyond the edge of a site's level ground; zero or less on it. A pad fitted round the
     * middle piece reaches a wandering few blocks beyond it, a round pad a wandering radius from the centre.
     */
    static double edge(final Site site, final int x, final int z) {
        final double wander = Noise.simplex(site.seed, x / PAD_NOISE, z / PAD_NOISE);
        if (site.pad != null) {
            return site.pad.distance(x + 0.5, z + 0.5) - PAD_MARGIN * (0.5 + 0.5 * wander);
        }

        final double dx = x + 0.5 - site.x;
        final double dz = z + 0.5 - site.z;
        return Math.sqrt(dx * dx + dz * dz) - site.radius * (1.0 + PAD_WOBBLE * wander);
    }

    /** The sites whose structures could reach into the box of blocks given. */
    public List<Site> reaching(final int minX, final int minZ, final int maxX, final int maxZ) {
        final List<Site> found = new ArrayList<>(0);
        reaching(minor, minX, minZ, maxX, maxZ, found);
        reaching(major, minX, minZ, maxX, maxZ, found);
        reaching(settlements, minX, minZ, maxX, maxZ, found);
        reaching(dungeons, minX, minZ, maxX, maxZ, found);
        for (final Site hold : holds) {
            if (touches(hold, hold.radius, minX, minZ, maxX, maxZ)) {
                found.add(hold);
            }
        }
        for (final Site unique : uniques) {
            if (touches(unique, reach(unique), minX, minZ, maxX, maxZ)) {
                found.add(unique);
            }
        }

        return found;
    }

    private void reaching(final Grid grid, final int minX, final int minZ, final int maxX, final int maxZ,
                          final List<Site> found) {
        if (grid.spacing <= 0) return;

        for (int cz = Math.floorDiv(minZ - grid.reach, grid.spacing); cz <= Math.floorDiv(maxZ + grid.reach, grid.spacing); cz++) {
            for (int cx = Math.floorDiv(minX - grid.reach, grid.spacing); cx <= Math.floorDiv(maxX + grid.reach, grid.spacing); cx++) {
                final Site site = site(grid, cx, cz);
                if (site != null && touches(site, grid.reach, minX, minZ, maxX, maxZ)) {
                    found.add(site);
                }
            }
        }
    }

    private static boolean touches(final Site site, final int reach, final int minX, final int minZ, final int maxX,
                                   final int maxZ) {
        return site.x + reach >= minX && site.x - reach <= maxX && site.z + reach >= minZ && site.z - reach <= maxZ;
    }

    /** The sites whose level ground or pieces, widened by {@code margin}, could touch the box of blocks given. */
    public List<Site> near(final int minX, final int minZ, final int maxX, final int maxZ, final int margin) {
        final List<Site> found = new ArrayList<>(0);
        near(minor, minX, minZ, maxX, maxZ, margin, found);
        near(major, minX, minZ, maxX, maxZ, margin, found);
        near(settlements, minX, minZ, maxX, maxZ, margin, found);
        near(dungeons, minX, minZ, maxX, maxZ, margin, found);
        for (final Site hold : holds) {
            if (touches(hold, hold.extent() + margin, minX, minZ, maxX, maxZ)) {
                found.add(hold);
            }
        }
        for (final Site unique : uniques) {
            if (near(unique, minX, minZ, maxX, maxZ, margin)) {
                found.add(unique);
            }
        }

        return found;
    }

    /** True when trees, shrubs and boulders must keep off (x, z), going by the sites given. */
    public static boolean occupied(final List<Site> sites, final int x, final int z) {
        for (int i = 0; i < sites.size(); i++) {
            if (sites.get(i).occupies(x, z)) return true;
        }

        return false;
    }

    /**
     * The ground surface, relative to sea level, at (x, z) once any site there is levelled: the pad's own level on
     * it, blending back to {@code surface} beyond its edge.
     */
    double level(final int x, final int z, final double surface) {
        final Memo memo = memos.get();
        final double uniqueLevel = levelUniques(x, z, surface);
        final double minorLevel = level(minor, memo, x, z, uniqueLevel);
        final double majorLevel = level(major, memo, x, z, minorLevel);
        final double settlementLevel = level(settlements, memo, x, z, majorLevel);

        return level(dungeons, memo, x, z, settlementLevel);
    }

    /**
     * True when {@link #level} may change the ground of a column in the box of blocks given: when a cell of any
     * grid that the box lies in holds a site with levelled ground. Every other column it leaves as it finds it.
     */
    boolean levels(final int minX, final int minZ, final int maxX, final int maxZ) {
        for (final UniqueGround ground : uniqueGrounds) {
            final Box box = ground.box();
            if (box.minX <= maxX && box.maxX >= minX && box.minZ <= maxZ && box.maxZ >= minZ) return true;
        }

        return levels(minor, minX, minZ, maxX, maxZ) || levels(major, minX, minZ, maxX, maxZ)
                || levels(settlements, minX, minZ, maxX, maxZ) || levels(dungeons, minX, minZ, maxX, maxZ);
    }

    /** The ground at (x, z) once the unique prefabs' sites are levelled; most columns lie far off all of them. */
    private double levelUniques(final int x, final int z, final double surface) {
        final List<UniqueGround> grounds = uniqueGrounds;
        double level = surface;
        for (int i = 0; i < grounds.size(); i++) {
            final UniqueGround ground = grounds.get(i);
            if (ground.box().contains(x, z, 0)) {
                level = level(ground.site(), x, z, level);
            }
        }

        return level;
    }

    private boolean levels(final Grid grid, final int minX, final int minZ, final int maxX, final int maxZ) {
        if (grid.spacing <= 0) return false;

        for (int cz = Math.floorDiv(minZ, grid.spacing); cz <= Math.floorDiv(maxZ, grid.spacing); cz++) {
            for (int cx = Math.floorDiv(minX, grid.spacing); cx <= Math.floorDiv(maxX, grid.spacing); cx++) {
                final Site site = site(grid, cx, cz);
                if (site != null && site.levelled) return true;
            }
        }

        return false;
    }

    private double level(final Grid grid, final Memo memo, final int x, final int z, final double surface) {
        if (grid.spacing <= 0) return surface;

        final int cellX = Math.floorDiv(x, grid.spacing);
        final int cellZ = Math.floorDiv(z, grid.spacing);
        final long key = ((long) cellX << 32) | (cellZ & 0xffffffffL);
        final int slot = grid.layer.ordinal();
        if (memo.cells[slot] != key) {
            memo.sites[slot] = site(grid, cellX, cellZ);
            memo.cells[slot] = key;
        }

        final Site site = memo.sites[slot];
        return site == null ? surface : level(site, x, z, surface);
    }

    private double level(final Site site, final int x, final int z, final double surface) {
        if (!site.levelled) return surface;

        final double beyond = edge(site, x, z);
        if (beyond >= site.blend) return surface;

        final double flat = site.y - settings.seaLevel + 0.5;
        return Noise.lerp(flat, surface, Noise.smoothstep(0.0, site.blend, beyond));
    }

    /**
     * The Y of the top solid block at (x, z) once the given site's ground is levelled, for working out what stands on
     * it while the site is still being found.
     */
    public int ground(final Site site, final int x, final int z) {
        final Terrain.Column c = groundColumn.get();
        terrain.sample(x, z, c, false);
        return Noise.floor(settings.seaLevel + level(site, x, z, c.surface));
    }

    /** True where (x, z) holds water, a river or a lake, as the ground was before any site was levelled. */
    public boolean wet(final int x, final int z) {
        final Terrain.Column c = groundColumn.get();
        terrain.sample(x, z, c, false);
        return c.water != Terrain.NO_WATER || c.river || c.lake;
    }

    private void near(final Grid grid, final int minX, final int minZ, final int maxX, final int maxZ,
                      final int margin, final List<Site> found) {
        if (grid.spacing <= 0) return;

        final int reach = grid.reach + margin;
        for (int cz = Math.floorDiv(minZ - reach, grid.spacing); cz <= Math.floorDiv(maxZ + reach, grid.spacing); cz++) {
            for (int cx = Math.floorDiv(minX - reach, grid.spacing); cx <= Math.floorDiv(maxX + reach, grid.spacing); cx++) {
                final Site site = site(grid, cx, cz);
                if (site != null && near(site, minX, minZ, maxX, maxZ, margin)) {
                    found.add(site);
                }
            }
        }
    }

    /** True when a site's level ground or pieces, widened by {@code margin}, could touch the box of blocks given. */
    private static boolean near(final Site site, final int minX, final int minZ, final int maxX, final int maxZ,
                                final int margin) {
        final int r = site.extent() + margin;
        final boolean pad = site.x + r >= minX && site.x - r <= maxX && site.z + r >= minZ && site.z - r <= maxZ;
        final Box bounds = site.bounds;
        final boolean pieces = bounds != null && bounds.minX - margin <= maxX && bounds.maxX + margin >= minX
                && bounds.minZ - margin <= maxZ && bounds.maxZ + margin >= minZ;

        return pad || pieces;
    }

    private Site site(final Grid grid, final int cellX, final int cellZ) {
        final Site site = grid.cells.computeIfAbsent(((long) cellX << 32) | (cellZ & 0xffffffffL),
                key -> find(grid, cellX, cellZ));
        return site == NONE ? null : site;
    }

    private Site find(final Grid grid, final int cellX, final int cellZ) {
        final Catalogue offer = catalogue;
        if (offer == null) return NONE;

        // 1. A settlement cell with a swamp in it gives the swamp its camp, and one with a cold lake may give it a
        // lake camp, as often as vanilla places them.
        final int room = Math.max(1, grid.spacing - 2 * grid.margin);
        final double pick = Noise.hash01(seed + grid.salt + 1, cellX, cellZ);
        final double chance = Noise.hash01(seed + grid.salt + 9, cellX, cellZ);
        final double thinning = Noise.hash01(seed + grid.salt + 29, cellX, cellZ);
        if (grid.layer == Layer.SETTLEMENT) {
            final Site camp = keep(grid, thin(grid, thinning, swampIn(grid, cellX, cellZ, room, pick, chance, offer)));
            if (camp != null) return camp;

            final Site lake = keep(grid, thin(grid, thinning, lakeIn(grid, cellX, cellZ, room, pick, chance, offer)));
            if (lake != null) return lake;
        }

        // 2. A wreck, if a major cell's first spot is out at sea; otherwise the first of a few spots that suits,
        // fewer of them kept toward the cold north and across mountains, and only as often as vanilla places what
        // suits the country there.
        final int tries = grid.layer == Layer.SETTLEMENT ? SETTLEMENT_TRIES : TRIES;
        for (int attempt = 0; attempt < tries; attempt++) {
            final int hash = Noise.hash(seed + grid.salt + 17 * attempt, cellX, cellZ);
            final int x = grid.spacing * cellX + grid.margin + Math.floorMod(hash, room);
            final int z = grid.spacing * cellZ + grid.margin + Math.floorMod(hash >>> 11, room);
            final Terrain.Column c = column.get();
            terrain.sample(x, z, c, false);

            if (c.surface < 0.0) {
                if (grid.layer != Layer.MAJOR) continue;
                if (attempt > 0) continue;

                final Site wreck = keep(grid, thin(grid, thinning, wreck(grid, x, z, hash, pick, chance, c, offer)));
                return wreck == null ? NONE : wreck;
            }
            if (Noise.hash01(seed + grid.salt + 31 + attempt, cellX, cellZ) > share(grid, x, z, c)) continue;

            final Region region = region(c);
            final int tier = tier(x, z);
            final Choice choice = offer.choose(grid.layer, region, habitat(x, z, region, c), tier,
                    Noise.hash01(seed + grid.salt + 41 + attempt, cellX, cellZ));
            if (choice == null || chance > often(grid, choice)) continue;

            final Site kept = keep(grid, land(x, z, hash, choice, choice.kind().radius, region, tier, c));
            if (kept != null) return kept;
        }

        return NONE;
    }

    /** The site, unless it is one of those thinned out toward the north and across mountains; null for none. */
    private Site thin(final Grid grid, final double thinning, final Site site) {
        if (site == null) return null;

        final Terrain.Column c = footColumn.get();
        terrain.sample(site.x, site.z, c, false);
        return thinning > share(grid, site.x, site.z, c) ? null : site;
    }

    /** Share of a grid's cells vanilla would give a site of the choice's country: its rate across a cell. */
    private static double often(final Grid grid, final Choice choice) {
        return Math.min(1.0, choice.rate() * grid.spacing * (double) grid.spacing);
    }

    /**
     * The kind of country a column of land lies in, as vanilla's biomes have it: mountains, then by region the
     * ground and the woods that cover it.
     */
    private Habitat habitat(final int x, final int z, final Region region, final Terrain.Column c) {
        if (mountainous(c) > 0.5) return Habitat.MOUNTAIN;

        return switch (region) {
            case TEMPERATE -> {
                if (Planner.wooded(seed, settings, x, z, c) < WOODS) yield Habitat.PLAINS;

                final Plant tree = Planner.tree(seed, x, z, c);
                yield tree == Plant.MAPLE ? Habitat.FOREST_AUTUMN
                        : tree == Plant.REDWOOD || tree == Plant.CEDAR ? Habitat.FOREST_REDWOOD
                        : Habitat.FOREST_BROADLEAF;
            }
            case COLD -> {
                if (c.temperature < GLACIAL_TEMPERATURE || c.glacial > 0.5) yield Habitat.GLACIAL;
                if (Planner.wooded(seed, settings, x, z, c) < WOODS) yield Habitat.TUNDRA;

                final Plant tree = Planner.tree(seed, x, z, c);
                yield tree == Plant.REDWOOD || tree == Plant.CEDAR ? Habitat.FOREST_REDWOOD : Habitat.TAIGA;
            }
            case ARID -> c.tower > 0.5 ? Habitat.MESA
                    : c.dunes > 0.5 ? Habitat.DUNES
                    : c.desert > 0.25 ? Habitat.DESERT
                    : Habitat.SAVANNA;
            case VOLCANIC -> c.lavaGround || c.volcano != null && c.cone > 0.3 ? Habitat.LAVA
                    : c.burnt > 0.5 ? Habitat.BURNT_FOREST
                    : c.volcano == null && c.burnt < 0.2 && Planner.wooded(seed, settings, x, z, c) > 0.2
                            ? Habitat.VOLCANIC_PLAINS
                            : Habitat.ASH_WASTES;
            case JUNGLE -> Habitat.JUNGLE;
        };
    }

    /**
     * The candidate with what stands on it, if it keeps clear of every site of a sparser grid, its structure fits
     * the ground under it, and it still keeps clear once that structure is known; otherwise null.
     */
    private Site keep(final Grid grid, final Site candidate) {
        if (candidate == null || !clear(grid, candidate)) return null;

        final Assembler builder = assembler;
        if (builder == null) return candidate;

        final Footprint footprint = builder.assemble(candidate);
        if (footprint == null || footprint.boxes().isEmpty()) return null;

        final Site site = candidate.with(footprint);
        return fits(site, footprint.fitted()) && clear(grid, site) ? site : null;
    }

    /**
     * Share of the candidates at (x, z) kept: fewer toward the cold northern edge of the world, and fewer across
     * mountains, except in hot country.
     */
    private double share(final Grid grid, final int x, final int z, final Terrain.Column c) {
        final double north = Noise.clamp((settings.halfSize() - z) / settings.worldSize, 0.0, 1.0);
        final double northKeep = grid.layer == Layer.SETTLEMENT ? NORTH_SETTLEMENT_KEEP : NORTH_KEEP;
        final double keep = Noise.lerp(1.0, northKeep, Noise.smoothstep(0.45, 1.0, north));

        return hot(x, z, c) ? keep : keep * Noise.lerp(1.0, MOUNTAIN_KEEP, mountainous(c));
    }

    /**
     * True when a site keeps clear of the holds, of the unique prefabs by a margin more, a temple far from them, and
     * of every site of a sparser grid, with room for their blends.
     */
    private boolean clear(final Grid grid, final Site site) {
        for (final Site hold : holds) {
            if (!apart(site, hold)) return false;
        }
        for (final Site unique : uniques) {
            if (!apart(site, unique, UNIQUE_CLEARANCE)) return false;
            if (site.kind == Kind.TEMPLE && Math.hypot(site.x - unique.x, site.z - unique.z) < GRID_TEMPLE_GAP) {
                return false;
            }
        }
        if (grid.layer == Layer.DUNGEON) return true;

        final List<Site> found = new ArrayList<>(0);
        final Box bounds = site.bounds;
        final int reach = site.extent() + 2 * BLEND;
        final int minX = bounds == null ? site.x - reach : Math.min(site.x - reach, bounds.minX - BLEND);
        final int minZ = bounds == null ? site.z - reach : Math.min(site.z - reach, bounds.minZ - BLEND);
        final int maxX = bounds == null ? site.x + reach : Math.max(site.x + reach, bounds.maxX + BLEND);
        final int maxZ = bounds == null ? site.z + reach : Math.max(site.z + reach, bounds.maxZ + BLEND);
        near(dungeons, minX, minZ, maxX, maxZ, BLEND, found);
        if (grid.layer != Layer.SETTLEMENT) {
            near(settlements, minX, minZ, maxX, maxZ, BLEND, found);
        }
        if (grid.layer == Layer.MINOR) {
            near(major, minX, minZ, maxX, maxZ, BLEND, found);
        }
        for (final Site other : found) {
            if (!apart(site, other)) return false;
        }

        return true;
    }

    /** True when two sites' level ground, blends and structures all keep apart. */
    private static boolean apart(final Site a, final Site b) {
        return apart(a, b, 0);
    }

    /** As above, with {@code gap} blocks more between them. */
    private static boolean apart(final Site a, final Site b, final int gap) {
        final long reach = a.extent() + b.extent() + BLEND + gap;
        final long dx = a.x - b.x;
        final long dz = a.z - b.z;
        if (dx * dx + dz * dz < reach * reach) return false;

        // Each site's levelled ground keeps off the other's pieces, and their pieces off each other.
        if (b.bounds != null && b.bounds.distance(a.x + 0.5, a.z + 0.5) < a.extent() + 1 + gap) return false;
        if (a.bounds != null && a.bounds.distance(b.x + 0.5, b.z + 0.5) < b.extent() + 1 + gap) return false;

        final int margin = (int) Math.ceil(PAD_MARGIN) + Math.max(a.blend, b.blend) + 1 + gap;
        return a.bounds == null || b.bounds == null || !a.bounds.meets(b.bounds, margin);
    }

    /**
     * True when the ground under every piece of a site's structure suits it. No column may be salt flat, nor, for a
     * structure on land, water, lava, river or lake, nor may any lie under the ground levelled round it. A wreck must
     * lie wholly under water. On land the ground as it was may stand off the site's level by only so much, less the
     * wider and taller the structure and less again on a mountain, and only in a few columns; one that follows the
     * ground column by column is allowed more. A unique prefab's outlying pieces, such as a temple's bridges and
     * towers, stand on ground of their own: only its middle piece is held to the level.
     */
    private boolean fits(final Site site, final boolean fitted) {
        final boolean unique = site.kind == Kind.UNIQUE;
        final Box bounds = unique ? site.boxes.get(0) : site.bounds;
        final int width = Math.max(bounds.maxX - bounds.minX, bounds.maxZ - bounds.minZ) + 1;
        final int height = Math.max(0, bounds.maxY - site.y - (fitted ? MAX_FIT_ALLOWED : 0));
        final Terrain.Column c = footColumn.get();
        terrain.sample(site.x, site.z, c, false);
        final boolean mountain = mountainous(c) > 0.5;
        double allowance = Noise.clamp(9.0 - width / 12.0 - height / 10.0, 2.0, 8.0);
        if (mountain) {
            allowance = Math.max(1.5, allowance * 0.5);
        }
        if (site.region == Region.ARID && !mountain) {
            allowance += 2.0;
        }
        if (fitted) {
            allowance = Math.max(allowance * 1.5, FITTED_ALLOWANCE);
        }

        // 1. The columns of every piece, on a grid of its own that takes in its edges, however narrow it is.
        int columns = 0;
        int off = 0;
        for (int i = 0; i < site.boxes.size(); i++) {
            final Box box = site.boxes.get(i);
            final boolean outlying = unique && i > 0;
            final int stepX = Math.max(1, Math.min(FOOT_STEP, box.maxX - box.minX));
            final int stepZ = Math.max(1, Math.min(FOOT_STEP, box.maxZ - box.minZ));
            for (int z = box.minZ; z <= box.maxZ; z = next(z, box.maxZ, stepZ)) {
                for (int x = box.minX; x <= box.maxX; x = next(x, box.maxX, stepX)) {
                    terrain.sample(x, z, c, false);
                    if (c.salt > 0.1 || c.lava != Terrain.NO_WATER) return false;
                    if (outlying) {
                        if (c.water != Terrain.NO_WATER || c.river || c.lake) return false;

                        continue;
                    }

                    columns++;
                    if (site.kind == Kind.SHIPWRECK) {
                        if (c.water == Terrain.NO_WATER || c.lake || c.river || box.maxY >= c.water) return false;

                        continue;
                    }
                    if (site.kind.wet()) continue;

                    if (c.water != Terrain.NO_WATER || c.river || c.lake || c.riverEdge < 2.0) return false;

                    // 2. The ground as it was against the level: how far it must be built up or dug down. A piece
                    // with a base below it may stand over ground lower by as much as the base reaches down.
                    final double above = c.ground - site.y;
                    final double below = site.y - c.ground - Math.min(4, Math.max(0, site.y - box.minY));
                    final double worst = Math.max(above, below);
                    if (worst > 2.0 * allowance) return false;
                    if (worst > allowance) {
                        off++;
                    }
                }
            }
        }
        if (columns == 0 || off > OFF_LEVEL * columns) return false;

        // 3. No water anywhere the ground is levelled, so no river or pool is dammed between the pieces.
        return site.kind.wet() || !site.levelled || dry(site, c);
    }

    /** The next column of a grid along one side of a box, stopping on its far edge. */
    private static int next(final int at, final int last, final int step) {
        return at < last && at + step > last ? last : at + step;
    }

    /** True when no column of a site's level ground or its blend holds water, a river, a lake or a pool. */
    private boolean dry(final Site site, final Terrain.Column c) {
        final int reach = site.extent();
        for (int z = site.z - reach; z <= site.z + reach; z += FOOT_STEP) {
            for (int x = site.x - reach; x <= site.x + reach; x += FOOT_STEP) {
                if (edge(site, x, z) >= site.blend) continue;

                terrain.sample(x, z, c, false);
                if (c.water != Terrain.NO_WATER || c.river || c.lake || c.pool) return false;
            }
        }

        return true;
    }

    /** The first swamp camp that fits, looking over the cell on a coarse grid from a point set by hash. */
    private Site swampIn(final Grid grid, final int cellX, final int cellZ, final int room, final double pick,
                         final double chance, final Catalogue offer) {
        final int steps = Math.max(1, room / SWAMP_SEARCH);
        final int hash = Noise.hash(seed + grid.salt + 5, cellX, cellZ);
        final Terrain.Column c = column.get();
        for (int i = 0; i < steps * steps; i++) {
            final int step = Math.floorMod(hash + i, steps * steps);
            final int x = grid.spacing * cellX + grid.margin + (step % steps) * SWAMP_SEARCH;
            final int z = grid.spacing * cellZ + grid.margin + (step / steps) * SWAMP_SEARCH;
            terrain.sample(x, z, c, false);
            if (c.swamp < SWAMP_CENTRE) continue;

            final Choice choice = offer.choose(Layer.SETTLEMENT, Region.TEMPERATE, Habitat.SWAMP, tier(x, z), pick);
            if (choice == null || chance > often(grid, choice)) return null;

            final Site camp = swamp(x, z, hash, choice, c);
            if (camp != null) return camp;
        }

        return null;
    }

    /** The first lake camp that fits on a cold lake in the cell, looking over it as for a swamp. */
    private Site lakeIn(final Grid grid, final int cellX, final int cellZ, final int room, final double pick,
                        final double chance, final Catalogue offer) {
        final int steps = Math.max(1, room / SWAMP_SEARCH);
        final int hash = Noise.hash(seed + grid.salt + 7, cellX, cellZ);
        final Terrain.Column c = column.get();
        for (int i = 0; i < steps * steps; i++) {
            final int step = Math.floorMod(hash + i, steps * steps);
            final int x = grid.spacing * cellX + grid.margin + (step % steps) * SWAMP_SEARCH;
            final int z = grid.spacing * cellZ + grid.margin + (step / steps) * SWAMP_SEARCH;
            terrain.sample(x, z, c, false);
            if (!c.lake || region(c) != Region.COLD || c.water - c.ground < LAKE_DEPTH) continue;

            final Choice choice = offer.choose(Layer.SETTLEMENT, Region.COLD, Habitat.LAKE, tier(x, z), pick);
            if (choice == null || chance > often(grid, choice)) return null;

            final int level = c.water;
            boolean open = true;
            for (int k = 0; k < RING && open; k++) {
                final double angle = k * (2.0 * Math.PI / RING);
                terrain.sample(x + (int) Math.round(Math.cos(angle) * LAKE_RING),
                        z + (int) Math.round(Math.sin(angle) * LAKE_RING), c, false);
                open = c.lake && c.water == level && c.water - c.ground >= LAKE_DEPTH;
            }
            if (open) {
                return new Site(x, level, z, choice.kind().radius, Region.COLD, choice.kind(), choice.entry(),
                        tier(x, z), hash, false);
            }
        }

        return null;
    }

    /** A wreck on the sea floor, where the sea is deep and well out from the coast, as often as vanilla's are. */
    private Site wreck(final Grid grid, final int x, final int z, final int hash, final double pick,
                       final double chance, final Terrain.Column c, final Catalogue offer) {
        final boolean deep = c.water != Terrain.NO_WATER && c.water - c.ground >= WRECK_DEPTH && !c.lake
                && !c.river && c.coast < -2.0 * Kind.SHIPWRECK.radius;
        if (!deep) return null;

        final Region region = region(c);
        final Choice choice = offer.choose(Layer.MAJOR, region, Habitat.OCEAN, tier(x, z), pick);
        if (choice == null || chance > WRECKS * often(grid, choice)) return null;

        return new Site(x, c.ground, z, choice.kind().radius, region, choice.kind(), choice.entry(), tier(x, z), hash,
                false);
    }

    /**
     * A site on land at (x, z), or null where the ground does not suit; {@code c} holds the centre's column. Its pad
     * stands three quarters of the way up the heights the ground takes across it, so most of it is built up; in
     * volcanic country a large one stands above them all, on a pedestal. On a mountain the ground must be level
     * well beyond the site, as on a plateau, not a ridge or a slope. The ground is judged across {@code radius}.
     */
    private Site land(final int x, final int z, final int hash, final Choice choice, final int radius,
                      final Region region, final int tier, final Terrain.Column c) {
        final Kind kind = choice.kind();
        if (!usable(c) || c.coast < radius + 2 * BLEND) return null;

        final boolean mountain = mountainous(c) > 0.5 || c.macroSlope > 0.3 || c.chute > 0.0 || c.glacial > 0.5;
        if (mountain && (c.macroSlope > MOUNTAIN_SLOPE || c.chute > 0.0)) return null;
        if (c.volcano != null && c.cone > 0.6) return null;

        // 1. The ground across the pad: dry and usable all over, and level enough to be made flat; in the woods for
        // a Kweebec village.
        final int[] heights = new int[RING + 1];
        heights[0] = c.ground;
        int woods = 0;
        for (int i = 0; i < RING; i++) {
            final double angle = i * (2.0 * Math.PI / RING);
            final int px = x + (int) Math.round(Math.cos(angle) * radius);
            final int pz = z + (int) Math.round(Math.sin(angle) * radius);
            terrain.sample(px, pz, c, false);
            if (!usable(c, RING_RIVER_EDGE)) return null;
            if (kind.forest() && Planner.wooded(seed, settings, px, pz, c) >= KWEEBEC_EDGE_WOODS) {
                woods++;
            }

            heights[i + 1] = c.ground;
        }

        if (kind.forest() && woods < KWEEBEC_RING_WOODS * RING) return null;

        Arrays.sort(heights);
        final int spread = mountain ? MOUNTAIN_SPREAD : region == Region.ARID ? ARID_SPREAD : MAX_SPREAD;
        if (heights[RING] - heights[0] > (kind.follows() ? FOLLOWING_SPREAD * spread : spread)) return null;

        final boolean pedestal = region == Region.VOLCANIC && !kind.minor();
        final int level = pedestal ? heights[RING] + PEDESTAL : heights[(int) Math.round(PAD_HEIGHT * RING)];
        if (mountain && !plateau(x, z, radius, level, c)) return null;

        // 2. Just beyond it, ground the pad can blend into.
        for (int i = 0; i < RING; i++) {
            final double angle = (i + 0.5) * (2.0 * Math.PI / RING);
            final int reach = (int) Math.round(radius * (1.0 + PAD_WOBBLE)) + BLEND;
            terrain.sample(x + (int) Math.round(Math.cos(angle) * reach),
                    z + (int) Math.round(Math.sin(angle) * reach), c, false);
            if (!usable(c, RING_RIVER_EDGE) || Math.abs(c.ground - level) > MAX_BLEND_STEP) return null;
        }

        final Site site = new Site(x, level, z, radius, region, kind, choice.entry(), tier, hash, true);
        return pedestal ? site.withBlend(PEDESTAL_BLEND) : site;
    }

    /**
     * True when the ground round a mountain site of the radius given is a plateau: level half as far out again, and
     * further out neither falling away on opposite sides, as off a ridge, nor on most sides, as off a peak, nor
     * rising high above, as up a slope.
     */
    private boolean plateau(final int x, final int z, final int radius, final int level, final Terrain.Column c) {
        int lowest = level;
        int highest = level;
        final boolean[] fallen = new boolean[RING];
        int falls = 0;
        for (int i = 0; i < RING; i++) {
            final double angle = i * (2.0 * Math.PI / RING);
            final double cos = Math.cos(angle);
            final double sin = Math.sin(angle);
            terrain.sample(x + (int) Math.round(cos * radius * 1.5), z + (int) Math.round(sin * radius * 1.5), c, false);
            lowest = Math.min(lowest, c.ground);
            highest = Math.max(highest, c.ground);

            terrain.sample(x + (int) Math.round(cos * (radius + 24)), z + (int) Math.round(sin * (radius + 24)), c,
                    false);
            if (c.ground > level + 12) return false;

            fallen[i] = c.ground < level - 8;
            if (c.ground < level - 10) {
                falls++;
            }
        }
        if (highest - lowest > MOUNTAIN_MID_SPREAD || falls > RING / 3) return false;

        for (int i = 0; i < RING / 2; i++) {
            if (fallen[i] && fallen[i + RING / 2]) return false;
        }

        return true;
    }

    /** A swamp camp standing in the shallow water of a swamp, at its surface, or null where the swamp is too small. */
    private Site swamp(final int x, final int z, final int hash, final Choice choice, final Terrain.Column c) {
        if (c.water == Terrain.NO_WATER || c.water - c.ground > SWAMP_DEPTH || c.river || c.lava != Terrain.NO_WATER) {
            return null;
        }

        final int level = c.water;
        final Kind kind = choice.kind();
        for (int i = 0; i < RING; i++) {
            final double angle = i * (2.0 * Math.PI / RING);
            terrain.sample(x + (int) Math.round(Math.cos(angle) * SWAMP_RING),
                    z + (int) Math.round(Math.sin(angle) * SWAMP_RING), c, false);
            final int top = c.water == Terrain.NO_WATER ? c.ground : c.water;
            if (c.swamp < SWAMP_EDGE || c.river || Math.abs(top - level) > 3) return null;
        }

        return new Site(x, level, z, kind.radius, Region.TEMPERATE, kind, choice.entry(), tier(x, z), hash, false);
    }

    /** Dry land with no river, lake, marsh, salt flat, lava or glacier ice near enough to matter. */
    private static boolean usable(final Terrain.Column c) {
        return usable(c, BLEND);
    }

    /** As above, with a river's bank at least {@code riverEdge} blocks off. */
    private static boolean usable(final Terrain.Column c, final double riverEdge) {
        return c.water == Terrain.NO_WATER && c.lava == Terrain.NO_WATER && !c.river && !c.lake
                && c.riverEdge > riverEdge && c.marsh < 0.2 && c.swamp < 0.2 && c.salt <= 0.1 && c.ice == 0.0
                && c.surface > 1.0;
    }

    /**
     * How far a column lies in mountain country, in [0, 1]: steep country, or high. A plateau on a summit counts,
     * since the slopes round it are steep, though the plateau itself is flat.
     */
    private double mountainous(final Terrain.Column c) {
        final double relief = settings.relief();
        return Math.max(Noise.smoothstep(0.18, 0.35, c.broadSlope),
                Noise.smoothstep(0.25 * relief, 0.40 * relief, c.surface));
    }

    /** True in hot country, judged by the warmth at sea level, since a mountain's height cools it. */
    private boolean hot(final int x, final int z, final Terrain.Column c) {
        return Climate.seaLevelTemperature(settings, z) + Climate.regional(settings, seed, x, z) >= HOT
                || c.desert > 0.1 || c.tower > 0.0 || c.volcanic > 0.3 || c.burnt > 0.3 || c.volcano != null;
    }

    /** The vanilla zone a column's country stands for. */
    static Region region(final Terrain.Column c) {
        if (c.volcanic > 0.5 || c.volcano != null || c.isle != null || c.burnt > 0.5) return Region.VOLCANIC;
        if (c.temperature < 2.0 || c.glacial > 0.5) return Region.COLD;
        if (c.desert > 0.25 || c.moisture < 0.3 && c.temperature > 14.0) return Region.ARID;
        if (c.temperature > 22.0 && c.moisture > 0.75) return Region.JUNGLE;

        return Region.TEMPERATE;
    }

    /** 1 within {@link #SPAWN_TIER_RADIUS} of spawn; elsewhere 1 to 3 at random. */
    private int tier(final int x, final int z) {
        if (Math.hypot(x - spawnX, z - spawnZ) < SPAWN_TIER_RADIUS) return 1;

        return 1 + Math.floorMod(Noise.hash(seed + 1077, x, z), 3);
    }
}
