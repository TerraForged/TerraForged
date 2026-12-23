package com.terraforged.strathfall.world;

import java.util.Arrays;

/**
 * Plant types with the climate each one thrives in. There are no biomes: every site scores every plant against
 * its own temperature and moisture, so communities shift gradually and mix where their ranges overlap.
 */
public enum Plant {
    // Trees: temperature optimum / tolerance (deg C), moisture optimum / tolerance, riverside affinity, abundance.
    OAK(Form.TREE, 13, 6, 0.62, 0.22, 0.0, 1.0, 0x3f7a2c),
    BEECH(Form.TREE, 11, 5, 0.72, 0.20, 0.0, 0.8, 0x4a8a34),
    BIRCH(Form.TREE, 6, 6, 0.60, 0.25, 0.0, 0.8, 0x7fae58),
    ASPEN(Form.TREE, 4, 5, 0.50, 0.22, 0.0, 0.7, 0x9ab85a),
    ASH(Form.TREE, 12, 6, 0.70, 0.25, 0.1, 0.6, 0x3a6f30),
    MAPLE(Form.TREE, 9, 4, 0.70, 0.20, 0.0, 0.45, 0xb8682c),
    FIR(Form.TREE, 1, 6, 0.60, 0.30, 0.0, 1.0, 0x244f33),
    FIR_SNOW(Form.TREE, -7, 5, 0.55, 0.35, 0.0, 1.0, 0x5f7f78),
    FIR_DEAD(Form.TREE, -1, 4, 0.50, 0.40, 0.0, 0.25, 0x4a3a32),
    CEDAR(Form.TREE, 7, 5, 0.85, 0.20, 0.0, 0.6, 0x2c5f3a),
    REDWOOD(Form.TREE, 12, 4, 0.98, 0.14, 0.0, 0.35, 0x355f2a),
    PALM(Form.TREE, 27, 5, 0.60, 0.40, 0.5, 0.5, 0x5fa33a),
    BOAB(Form.TREE, 26, 5, 0.33, 0.13, 0.0, 0.6, 0x8a9a4a),
    GUM(Form.TREE, 22, 5, 0.43, 0.16, 0.0, 0.8, 0x6f8f5a),
    DRY(Form.TREE, 24, 7, 0.24, 0.11, 0.0, 0.6, 0x8a8a4c),
    PALO(Form.TREE, 26, 6, 0.16, 0.09, 0.2, 0.5, 0x9aa052),
    BAMBOO(Form.TREE, 24, 5, 0.95, 0.20, 0.3, 0.5, 0x6fb04a),
    BANYAN(Form.TREE, 27, 4, 1.05, 0.22, 0.2, 0.6, 0x2f7a30),
    CAMPHOR(Form.TREE, 23, 5, 0.85, 0.20, 0.0, 0.8, 0x3f8a3a),
    CACTUS(Form.TREE, 27, 7, 0.10, 0.09, 0.0, 0.5, 0x5f8f4a),
    // Volcanic ash grows only its own scorched trees; they care little for climate.
    BURNT(Form.TREE, Niche.ASH, 15, 40, 0.5, 2.0, 0.0, 1.0, 0x3a2f2a),
    BURNT_DEAD(Form.TREE, Niche.ASH, 15, 40, 0.5, 2.0, 0.0, 0.7, 0x2a2422),
    FIRE(Form.TREE, Niche.ASH, 15, 40, 0.5, 2.0, 0.0, 0.25, 0xd0561c),
    // Trees found only on volcanic islands.
    JUNGLE_ISLAND(Form.TREE, Niche.ISLAND, 24, 9, 0.85, 0.45, 0.2, 1.6, 0x1f7a44),

    // Shrubs placed from small prefabs.
    BUSH_GREEN(Form.SHRUB, 12, 8, 0.60, 0.30, 0.0, 1.0, 0x4f8a34),
    BUSH_ARID(Form.SHRUB, 25, 7, 0.22, 0.15, 0.0, 1.0, 0x9a9a52),
    BUSH_WINTER(Form.SHRUB, 0, 7, 0.50, 0.30, 0.0, 1.0, 0x6a8a6a),
    // The scrub of cold open country: rust-red and olive thickets a few blocks across.
    BUSH_RUST(Form.SHRUB, 0, 3, 0.50, 0.40, 0.0, 1.3, 0x8f3b17),
    BUSH_BRAMBLE(Form.SHRUB, 1, 3.5, 0.60, 0.40, 0.0, 0.9, 0x5b6516),
    BUSH_LUSH(Form.SHRUB, 23, 7, 0.90, 0.25, 0.0, 1.0, 0x3a8a3a),
    LAVATHORN(Form.SHRUB, Niche.ASH, 15, 40, 0.5, 2.0, 0.0, 1.0, 0x5a2a22),
    TWISTED_FIRE(Form.SHRUB, Niche.ASH, 15, 40, 0.5, 2.0, 0.0, 0.5, 0x7a3a22),

    // Single-block ground cover.
    GRASS_LUSH(Form.COVER, 13, 7, 0.70, 0.25, 0.0, 1.6, 0),
    GRASS_DRY(Form.COVER, 20, 9, 0.34, 0.14, 0.0, 1.4, 0),
    GRASS_ARID(Form.COVER, 26, 8, 0.16, 0.10, 0.0, 0.7, 0),
    GRASS_SHARP(Form.COVER, 25, 6, 0.42, 0.14, 0.0, 1.0, 0),
    GRASS_WET(Form.COVER, 15, 9, 1.00, 0.25, 0.6, 1.0, 0),
    GRASS_JUNGLE(Form.COVER, 26, 5, 1.00, 0.25, 0.0, 1.5, 0),
    GRASS_WINTER(Form.COVER, 1, 5, 0.55, 0.30, 0.0, 1.3, 0),
    GRASS_SNOWY(Form.COVER, -6, 5, 0.55, 0.35, 0.0, 0.6, 0),
    GRASS_ROCKY(Form.COVER, 5, 9, 0.45, 0.30, 0.0, 0.25, 0),
    // Heath: knee-high bushes that colour cold open country red, rust and tan, each in its own patches.
    HEATH_RED(Form.COVER, 0, 2.6, 0.55, 0.45, 0.0, 1.5, 0x944539),
    HEATH_RUST(Form.COVER, 1, 2.6, 0.45, 0.40, 0.0, 1.1, 0x8f3b17),
    HEATH_TAN(Form.COVER, 0, 3, 0.50, 0.45, 0.0, 0.12, 0x916d3c),
    FERN(Form.COVER, 11, 6, 0.85, 0.20, 0.2, 0.5, 0),
    FERN_JUNGLE(Form.COVER, 26, 5, 1.05, 0.25, 0.2, 0.7, 0),
    FERN_WINTER(Form.COVER, 1, 5, 0.75, 0.25, 0.0, 0.3, 0),
    FLOWERS(Form.COVER, 13, 7, 0.65, 0.22, 0.0, 0.22, 0),
    FLOWERS_TALL(Form.COVER, 16, 6, 0.75, 0.20, 0.3, 0.1, 0),
    REEDS(Form.COVER, 14, 10, 1.25, 0.25, 3.0, 0.5, 0),
    BUSH_DEAD(Form.COVER, Niche.ASH, 15, 40, 0.5, 2.0, 0.0, 1.0, 0),
    SEAWEED(Form.AQUATIC, 14, 30, 0.5, 5.0, 0.0, 1.0, 0),

    // A swamp grows only its own plants, whatever the climate around it. Its trees stand in the water.
    ASH_SWAMP(Form.TREE, Niche.SWAMP, 15, 40, 0.5, 2.0, 0.0, 1.0, 0x3b5f2c),
    ASH_SWAMP_DEAD(Form.TREE, Niche.SWAMP, 15, 40, 0.5, 2.0, 0.0, 0.14, 0x4f4636),
    SALLOW(Form.TREE, Niche.SWAMP, 15, 40, 0.5, 2.0, 0.0, 0.3, 0x6f7a34),
    RUSHES(Form.COVER, Niche.SWAMP, 15, 40, 0.5, 2.0, 0.0, 1.0, 0),
    GRASS_SWAMP(Form.COVER, Niche.SWAMP, 15, 40, 0.5, 2.0, 0.0, 1.5, 0),
    FERN_SWAMP(Form.COVER, Niche.SWAMP, 15, 40, 0.5, 2.0, 0.0, 0.5, 0),
    BUSH_SWAMP(Form.COVER, Niche.SWAMP, 15, 40, 0.5, 2.0, 0.0, 0.2, 0),
    // Reeds that stand in a block of water, and the leaves that float on it.
    REEDS_WATER(Form.AQUATIC, 14, 30, 0.5, 5.0, 0.0, 1.0, 0),
    LILY(Form.AQUATIC, 14, 30, 0.5, 5.0, 0.0, 1.0, 0),
    DUCKWEED(Form.AQUATIC, 14, 30, 0.5, 5.0, 0.0, 1.0, 0),

    // Marsh plants grow nowhere but in marsh, where they crowd out most others: reed beds and tall grass, sedge
    // where it is cold, and a low tree or a snag here and there.
    REEDS_MARSH(Form.COVER, 9, 7, 0.8, 2.0, 0.0, 1.3, 0),
    GRASS_MARSH(Form.COVER, 9, 7, 0.8, 2.0, 0.0, 1.7, 0),
    SEDGE(Form.COVER, -1, 3.5, 0.8, 2.0, 0.0, 1.7, 0),
    OAK_MARSH(Form.TREE, 9, 7, 0.8, 2.0, 0.0, 1.0, 0x4a7a30),
    SNAG(Form.TREE, 5, 9, 0.8, 2.0, 0.0, 0.5, 0x4f4636),

    // Moor is the green and brown kind of cold open country: gnarled grass with moss and low green bushes in
    // it, and thickets. Fell is the pale kind between moor and red heath, mostly tussocks the colour of straw.
    MOOR_GRASS(Form.COVER, 0, 3, 0.55, 0.45, 0.0, 1.6, 0x6b752f),
    MOOR_MOSS(Form.COVER, 1, 3, 0.60, 0.40, 0.0, 1.0, 0x495525),
    MOOR_BUSH(Form.COVER, 1, 3, 0.55, 0.40, 0.0, 1.2, 0x476714),
    FELL_GRASS(Form.COVER, 0, 3, 0.45, 0.45, 0.0, 1.8, 0xb29457),
    BUSH_MOOR(Form.SHRUB, 1, 3.5, 0.60, 0.40, 0.0, 1.3, 0x4f6f1c),

    // The plants of warm dry open country. They come last so that every plant before them keeps its place, which
    // seeds the stands it grows in: worlds made before them still match.
    // Grasses of its own kind: short and pale on a steppe, tall on a savanna.
    STEPPE_GRASS(Form.COVER, 12, 6, 0.30, 0.12, 0.0, 1.6, 0),
    SAVANNA_GRASS(Form.COVER, 22, 6, 0.38, 0.14, 0.0, 1.6, 0),
    // Xeric scrub: low thorny bushes, brambles, small cacti and arid ferns over bare dry ground, and dead trees.
    BUSH_SHARP(Form.COVER, 22, 7, 0.24, 0.10, 0.0, 1.0, 0),
    SANDTHORN(Form.COVER, 23, 7, 0.22, 0.10, 0.0, 0.8, 0),
    CACTUS_SMALL(Form.COVER, 25, 7, 0.18, 0.10, 0.0, 0.5, 0),
    FERN_ARID(Form.COVER, 21, 7, 0.28, 0.12, 0.0, 0.4, 0),
    DRY_DEAD(Form.TREE, 23, 6, 0.20, 0.11, 0.0, 0.5, 0x6f5a42),
    // A tall red flower of hot wet country only; the other tall flowers are temperate.
    FLOWERS_TALL_RED(Form.COVER, 26, 2.0, 1.0, 0.15, 0.0, 0.08, 0),

    // The life of the sea floor, which the planner sets at sea alone. It comes last so that every plant before it keeps
    // its place. Seagrass, and the seaweeds of temperate, warm, cold and dead water, short or two blocks tall.
    SEAGRASS(Form.AQUATIC, 0x3f9a6e),
    SEAWEED_TALL(Form.AQUATIC, 0x4f9a3c),
    SEAWEED_ARID(Form.AQUATIC, 0xe4c86a),
    SEAWEED_ARID_TALL(Form.AQUATIC, 0xb4653e),
    SEAWEED_WINTER(Form.AQUATIC, 0x94b3e0),
    SEAWEED_WINTER_TALL(Form.AQUATIC, 0x6f7a8a),
    /** Weed that streams bubbles a diver can breathe. */
    SEAWEED_BUBBLES(Form.AQUATIC, 0x6bb4cb),
    SEAWEED_DEAD(Form.AQUATIC, 0xabb5be),
    SEAWEED_DEAD_TALL(Form.AQUATIC, 0x9cb4b4),
    // Low coral, no more than a block and a half tall, each in the colours of one kind of colony, and dead coral.
    CORAL_RED(Form.AQUATIC, 0xc8483a),
    CORAL_YELLOW(Form.AQUATIC, 0xe2b048),
    CORAL_PINK(Form.AQUATIC, 0xe0709a),
    CORAL_PURPLE(Form.AQUATIC, 0x8a5ab4),
    CORAL_BLUE(Form.AQUATIC, 0x4c86bc),
    CORAL_GREEN(Form.AQUATIC, 0x74b04c),
    CORAL_WHITE(Form.AQUATIC, 0xc4c6c8),
    CORAL_DEAD(Form.AQUATIC, 0xd6c8c2),
    // Shells and starfish, sea urchins, rubble of stone, shale and basalt, barnacles, and glowing blue crystals.
    SHELLS(Form.AQUATIC, 0xd0a27a),
    URCHINS(Form.AQUATIC, 0x6a2c58),
    RUBBLE(Form.AQUATIC, 0x6a6850),
    RUBBLE_SHALE(Form.AQUATIC, 0x37403e),
    RUBBLE_BASALT(Form.AQUATIC, 0x2a2624),
    BARNACLES(Form.AQUATIC, 0x8a7d5a),
    CRYSTALS(Form.AQUATIC, 0x5f86f0),
    // Kelp, which stands in a column of its block from the bed toward the surface: see ChunkPlan.kelp.
    KELP(Form.AQUATIC, 0x5c5426),
    KELP_WINTER(Form.AQUATIC, 0x566a2a),
    KELP_ARID(Form.AQUATIC, 0xc0923c),
    KELP_DEAD(Form.AQUATIC, 0x3c3c3a),
    // Coral bushes two blocks tall, in the same colour families as the low coral, for water with room over them.
    CORAL_RED_TALL(Form.AQUATIC, 0xc8483a),
    CORAL_YELLOW_TALL(Form.AQUATIC, 0xe2b048),
    CORAL_PINK_TALL(Form.AQUATIC, 0xe0709a),
    CORAL_PURPLE_TALL(Form.AQUATIC, 0x8a5ab4),
    CORAL_BLUE_TALL(Form.AQUATIC, 0x4c86bc),
    CORAL_GREEN_TALL(Form.AQUATIC, 0x74b04c),
    CORAL_WHITE_TALL(Form.AQUATIC, 0xc4c6c8),
    CORAL_DEAD_TALL(Form.AQUATIC, 0xd6c8c2),

    // The sparse life of the sea, placed from vanilla's prefabs and set at sea alone: coral heads of each shape,
    // flat shelf coral to towering tubes, giant coral trees, rocks lying on the floor, vents and the skeletons of
    // whales on the abyss, and glowing coral in deep warm water.
    CORAL_BRACKET(Form.SEA, 0xd8a040),
    SPONGE_SMALL(Form.SEA, 0xd8789a),
    SPONGE(Form.SEA, 0xc8607e),
    CORAL_BRANCHY(Form.SEA, 0xe0b048),
    SEA_FAN(Form.SEA, 0xa86ac8),
    CORAL_TUBES(Form.SEA, 0x5a9ad0),
    CORAL_TUBES_LARGE(Form.SEA, 0x4a7ac0),
    TUBE_GROUP(Form.SEA, 0xd0603a),
    CORAL_TREE(Form.SEA, 0xf05ac0),
    SEA_ROCK(Form.SEA, 0x6a6a66),
    SHORE_ROCK(Form.SEA, 0x32302e),
    VENT(Form.SEA, 0x8a5040),
    WHALE_FALL(Form.SEA, 0xf4f0e0),
    CORAL_GLOW(Form.SEA, 0x70e0f0);

    public enum Form {
        TREE,
        SHRUB,
        COVER,
        AQUATIC,
        /** Prefabs standing on the sea floor, set into the water with it kept round them. */
        SEA,
    }

    /**
     * The kinds of cold open country, each a region of its own colours. A plant of one kind is rare in the
     * others; a plant of {@link #ANY} grows in them all.
     */
    public enum Heath {
        ANY,
        RED,
        FELL,
        MOOR,
    }

    /**
     * The kinds of warm dry open country: steppe where it is mild, savanna where it is hot, and xeric scrub on the
     * driest of it. Each has plants of its own, and the plants of greener country are few in them.
     */
    public enum Dryland {
        STEPPE(0.5, 0.0015, 0.006, 0xb6a96a, 0x9fa36c),
        SAVANNA(0.6, 0.012, 0.015, 0xc9a64c, 0xb89a48),
        XERIC(0.3, 0.005, 0.07, 0xa49a5e, 0x948c58);

        /** The share of its grass with ground cover on it, and of sites that hold a lone tree and a shrub. */
        public final double cover;
        public final double lone;
        public final double shrubs;
        /** The two colours it turns its grass, in swathes: steppe straw and sage, savanna gold, scrub dun olive. */
        public final int tintFrom;
        public final int tintTo;

        Dryland(final double cover, final double lone, final double shrubs, final int tintFrom, final int tintTo) {
            this.cover = cover;
            this.lone = lone;
            this.shrubs = shrubs;
            this.tintFrom = tintFrom;
            this.tintTo = tintTo;
        }
    }

    /** Ground a plant is confined to. Ash and swamp grow nothing else, and island plants grow nowhere else. */
    public enum Niche {
        ANY,
        ASH,
        ISLAND,
        SWAMP,
    }

    public static final Plant[] VALUES = values();
    public static final Plant[] TREES = of(Form.TREE);
    public static final Plant[] SHRUBS = of(Form.SHRUB);
    public static final Plant[] COVERS = of(Form.COVER);

    public final Form form;
    public final Niche niche;
    public final double temperature;
    public final double temperatureTolerance;
    public final double moisture;
    public final double moistureTolerance;
    /** Extra moisture this plant draws from growing beside open water. */
    public final double riparian;
    public final double abundance;
    public final int color;

    /** A plant of the sea, which the planner sets by the sea floor and not by the climate on land. */
    Plant(final Form form, final int color) {
        this(form, 14, 30, 0.5, 5.0, 0.0, 1.0, color);
    }

    Plant(final Form form, final double temperature, final double temperatureTolerance, final double moisture,
          final double moistureTolerance, final double riparian, final double abundance, final int color) {
        this(form, Niche.ANY, temperature, temperatureTolerance, moisture, moistureTolerance, riparian, abundance, color);
    }

    Plant(final Form form, final Niche niche, final double temperature, final double temperatureTolerance,
          final double moisture, final double moistureTolerance, final double riparian, final double abundance,
          final int color) {
        this.form = form;
        this.niche = niche;
        this.temperature = temperature;
        this.temperatureTolerance = temperatureTolerance;
        this.moisture = moisture;
        this.moistureTolerance = moistureTolerance;
        this.riparian = riparian;
        this.abundance = abundance;
        this.color = color;
    }

    /**
     * True for a plant whose prefab is a clump of loose blocks several across. Set down rigid, a clump hangs in
     * the air wherever the ground falls away under it, so each of its columns is laid on the ground beneath.
     */
    public boolean drapes() {
        return form == Form.SHRUB && this != TWISTED_FIRE;
    }

    /** True for ground cover that grows in patches of its own kind, where others mix block by block. */
    public boolean clumps() {
        return this == HEATH_RED || this == HEATH_RUST || this == HEATH_TAN || this == REEDS_MARSH || this == SEDGE
                || this == MOOR_MOSS || this == MOOR_BUSH;
    }

    /**
     * The kind of cold open country this plant belongs to, or null for a plant of other ground. Such plants are
     * few anywhere else that their climate is found.
     */
    public Heath heath() {
        return switch (this) {
            case HEATH_RED, HEATH_RUST, BUSH_RUST -> Heath.RED;
            case FELL_GRASS -> Heath.FELL;
            case MOOR_GRASS, MOOR_MOSS, MOOR_BUSH, BUSH_MOOR -> Heath.MOOR;
            case HEATH_TAN, BUSH_BRAMBLE -> Heath.ANY;
            default -> null;
        };
    }

    /**
     * How far this plant holds its own in warm dry open country of the given kind, as a factor on what its climate
     * gives it; {@code kind} is null outside such country. The ground cover of each kind grows nowhere else, its
     * trees stand out in it, and the plants of greener country are few in it.
     */
    public double share(final Dryland kind) {
        final Dryland own = switch (this) {
            case STEPPE_GRASS -> Dryland.STEPPE;
            case SAVANNA_GRASS, BOAB, DRY -> Dryland.SAVANNA;
            case BUSH_SHARP, SANDTHORN, CACTUS_SMALL, FERN_ARID, PALO, DRY_DEAD -> Dryland.XERIC;
            default -> null;
        };
        if (kind == null) return form == Form.COVER && own != null ? 0.0 : 1.0;
        if (own == kind) return 3.0;
        if (own != null) return 0.3;

        return switch (this) {
            case GRASS_DRY, GRASS_ARID, GRASS_SHARP, BUSH_ARID, GUM, CACTUS -> 1.0;
            case FLOWERS -> kind == Dryland.STEPPE ? 0.3 : 0.05;
            default -> 0.1;
        };
    }

    /** True for a plant that grows only at the water's edge: on the bank of a river, a lake or the sea. */
    public boolean atWater() {
        return this == REEDS;
    }

    /** True for the plants of marsh, which grow nowhere else. */
    public boolean marsh() {
        return this == REEDS_MARSH || this == GRASS_MARSH || this == SEDGE || this == OAK_MARSH || this == SNAG;
    }

    /** True for a plant that carries snow, which only looks right standing on snow. */
    public boolean snowy() {
        return this == FIR_SNOW || this == GRASS_SNOWY;
    }

    /** True when this plant can grow on a site of the given kind at all. */
    public boolean grows(final Niche site) {
        if (site == Niche.ASH || site == Niche.SWAMP) return niche == site;

        return niche == Niche.ANY || niche == site;
    }

    /** How well this plant grows at a site, in [0, abundance]. {@code waterside} is 1 at a bank, 0 far from water. */
    public double suitability(final double siteTemperature, final double siteMoisture, final double waterside) {
        final double t = (siteTemperature - temperature) / temperatureTolerance;
        final double m = (siteMoisture + riparian * 0.3 * waterside - moisture) / moistureTolerance;
        final double distance = t * t + m * m;
        // Past this the score is under the 0.04 it needs, whatever else: exp(-3.25) is 0.039.
        if (distance > 6.5) return 0.0;

        final double warmest = warmest();
        final double score = Math.exp(-0.5 * distance)
                * (1.0 - Noise.smoothstep(warmest - 3.0, warmest, siteTemperature));

        return score < 0.04 ? 0.0 : abundance * score;
    }

    /**
     * Above this many degrees the plant is gone, however far its tolerance would carry it: the broadleaves of
     * temperate woods look out of place among the trees of hot country, beech a little less so than oak and ash.
     */
    public double warmest() {
        return switch (this) {
            case OAK, ASH -> 20.0;
            case BEECH -> 22.0;
            default -> 99.0;
        };
    }

    /**
     * How far the tallest of a sea plant's prefabs stands above where it is set, from vanilla's prefabs, which the
     * world itself cannot read.
     */
    public int tallest() {
        return switch (this) {
            case CORAL_BRACKET, SPONGE -> 4;
            case SPONGE_SMALL, SEA_ROCK -> 5;
            case CORAL_BRANCHY -> 9;
            case SEA_FAN -> 16;
            case CORAL_TUBES -> 14;
            case CORAL_TUBES_LARGE -> 26;
            case TUBE_GROUP -> 8;
            case CORAL_TREE -> 27;
            case SHORE_ROCK, CORAL_GLOW -> 3;
            case VENT -> 6;
            case WHALE_FALL -> 19;
            default -> 0;
        };
    }

    /** True for a sea plant whose prefabs spread wide enough that sloping floor would leave them in the water. */
    public boolean wide() {
        return switch (this) {
            case SPONGE, SEA_FAN, CORAL_TUBES_LARGE, TUBE_GROUP, CORAL_TREE, WHALE_FALL, VENT, SHORE_ROCK -> true;
            default -> false;
        };
    }

    private static Plant[] of(final Form form) {
        return Arrays.stream(values()).filter(plant -> plant.form == form).toArray(Plant[]::new);
    }
}
