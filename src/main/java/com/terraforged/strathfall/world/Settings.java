package com.terraforged.strathfall.world;

/** Tunable world parameters. All distances are in blocks unless stated otherwise. */
public final class Settings {
    public static final int MIN_RESOLUTION = 128;
    public static final int MAX_RESOLUTION = 4096;
    /** Beyond this, single-precision heights can no longer hold the minimum downstream gradient. */
    public static final int MAX_RELIEF = 2048;

    /** Side length of the finite world. The world is centred on the origin and surrounded by ocean. */
    public int worldSize = 16384;
    /**
     * World coordinates of the middle of the map. Zero for a finite world. A window of an endless world sets them,
     * and its {@link #worldSize} is then the size of the window alone.
     */
    public double originX;
    public double originZ;
    /**
     * In an endless world, the distance from the cold edge of the climate to the warm one, which then repeats
     * mirrored for ever. Zero in a finite world, whose climate runs from one edge of the map to the other.
     */
    /** About this share of level country carries low hills, and of hill country carries its hills. */
    public double plainHillShare = 0.4;
    public double hillShare = 1.0;
    /** How far hills and rolling ground are laid flat in desert country, from none to all of them. */
    public double desertFlats = 0.85;
    public double climateSpan;
    /** Degrees that whole countries run warmer or colder than their latitude, which bends the bands of climate. */
    public double climateWander;
    /**
     * In an endless world, rivers are graded within squares of this many map cells: where a river leaves a
     * square it stands at the height of its bed, whatever lies downstream. Every window that holds a square then
     * grades it alike. Zero in a finite world, which is graded from the sea upward as one piece.
     */
    public int gradeCells;
    /**
     * In an endless world, the number of map cells between the lines along which the ground was made in separate
     * pieces, or zero. A stream that follows such a line runs dead straight, so the river network bends it.
     */
    public int edgeCells;
    /**
     * How far from the map's middle along either axis, in blocks, spawn may lie; zero for anywhere on the map. A
     * window of an endless world keeps spawn off its margin, whose ground the next window simulates anew.
     */
    public double spawnReach;
    /** Simulation cells per side. Must be a multiple of 4. Memory and build time grow with its square. */
    public int mapResolution = 1024;

    public int seaLevel = 100;
    /** Typical elevation of inland lowlands above sea level. */
    public int baseHeight = 50;
    /** Y of the highest peaks. */
    public int maxHeight = 512;
    /** Depth of the abyssal ocean floor below sea level. */
    public int oceanDepth = 72;
    /**
     * Height above sea level of the tallest tablelands; lower ones stand at about 0.4 and 0.7 of it. This,
     * VolcanoHeight and HillHeight are each held to a share of the relief, so mountains stay the tallest things
     * in a low world.
     */
    public int plateauHeight = 55;
    /** Height of the fells of hill country above the valleys between them. */
    public int hillHeight = 35;
    /**
     * Height in blocks of the gentle hills that stand here and there on level country, over about two fifths of
     * it. Zero leaves the plains as level as the simulation made them.
     */
    public int plainHills = 15;
    /** Height of the tallest volcanic cones above the ground they stand on. */
    public int volcanoHeight = 128;
    /** Lowest generated Y; a bedrock floor sits here. */
    public int bottom = 0;

    public double landFraction = 0.42;
    /**
     * Sea that the land field encloses and that spans less than this many blocks is made land, so rivers run on
     * past it to the open sea or to a lake. Zero keeps every enclosed sea.
     */
    public double inlandSeaFill = 0.0;
    /** Horizontal multipliers on continent, mountain-range and local-detail feature sizes. */
    public double continentScale = 1.5;
    public double mountainScale = 1.25;
    public double detailScale = 1.0;
    /**
     * Scales the steepest slope that rock holds while the land is worn down. Below 1, mountains of the same
     * height have gentler sides and spread over more ground.
     */
    public double steepness = 1.0;

    /** Higher values make more of the drainage network carry visible water. */
    public double riverDensity = 1.0;
    public double riverWidth = 1.0;
    /**
     * Height above the sea, in blocks, below which a river lies at sea level: its tidal reach. A river comes down to
     * the sea's level this far up its valley and runs level from there to its mouth; over twice this height again it
     * returns to its own profile. Zero leaves every river falling all the way to the shore.
     */
    public double tidalReach = 0.0;
    /** About this share of the coast has a beach built out into the sea at the foot of the land; 0 builds none. */
    public double beachFrequency = 0.55;
    /** How wide those beaches are, as a share of the usual. */
    public double beachWidth = 1.0;

    /** Sea-level temperature (deg C) at the northern (-Z) and southern (+Z) world edges. */
    public double temperatureNorth = -9.0;
    public double temperatureSouth = 31.0;
    public double rainfall = 1.0;
    /** How closely trees stand within woodland. */
    public double treeDensity = 0.8;
    /** How much of the land that could grow forest actually does; the rest stays open. */
    public double forestCover = 1.0;
    /** Side in blocks of the cells that each hold at most one small ruin or Yeti camp; 0 places none. */
    public int minorStructureSpacing = 512;
    /** Side in blocks of the cells that each hold at most one outpost, challenge, temple or wreck; 0 places none. */
    public int structureSpacing = 768;
    /** Side in blocks of the cells that each hold at most one settlement; 0 places none. */
    public int settlementSpacing = 1200;
    /** Side in blocks of the cells that each hold at most one dungeon; 0 places none. */
    public int dungeonSpacing = 512;
    /** How many natural caves there are, as a multiple of the usual; 0 places none. */
    public double caveDensity = 1.0;
    /**
     * Chance that a cave entrance cell with no hillside for an adit takes a decline into its level ground instead;
     * 0 places only adits.
     */
    public double caveDeclineChance = 0.4;
    /** Side in blocks of the cells that each hold at most one way down into the caves; 0 places none. */
    public int caveEntranceSpacing = 100;
    /** The highest Y the lowest caves are flooded to, where the game has a line of its own; otherwise worked out. */
    public int caveFlood = Integer.MIN_VALUE;
    /**
     * How far spawn keeps from the reach of any volcano, in blocks, and from lava fields a quarter as far; 0 for no
     * distance. Where no spawn that far off suits, the distance is relaxed.
     */
    public int spawnVolcanoDistance = 2000;

    /** A copy that can be changed without touching this one. */
    public Settings copy() {
        final Settings copy = new Settings();
        copy.worldSize = worldSize;
        copy.originX = originX;
        copy.originZ = originZ;
        copy.plainHillShare = plainHillShare;
        copy.hillShare = hillShare;
        copy.desertFlats = desertFlats;
        copy.climateSpan = climateSpan;
        copy.climateWander = climateWander;
        copy.gradeCells = gradeCells;
        copy.edgeCells = edgeCells;
        copy.spawnReach = spawnReach;
        copy.mapResolution = mapResolution;
        copy.seaLevel = seaLevel;
        copy.baseHeight = baseHeight;
        copy.maxHeight = maxHeight;
        copy.oceanDepth = oceanDepth;
        copy.plateauHeight = plateauHeight;
        copy.hillHeight = hillHeight;
        copy.plainHills = plainHills;
        copy.volcanoHeight = volcanoHeight;
        copy.bottom = bottom;
        copy.landFraction = landFraction;
        copy.inlandSeaFill = inlandSeaFill;
        copy.continentScale = continentScale;
        copy.mountainScale = mountainScale;
        copy.detailScale = detailScale;
        copy.steepness = steepness;
        copy.riverDensity = riverDensity;
        copy.riverWidth = riverWidth;
        copy.tidalReach = tidalReach;
        copy.beachFrequency = beachFrequency;
        copy.beachWidth = beachWidth;
        copy.temperatureNorth = temperatureNorth;
        copy.temperatureSouth = temperatureSouth;
        copy.rainfall = rainfall;
        copy.treeDensity = treeDensity;
        copy.forestCover = forestCover;
        copy.minorStructureSpacing = minorStructureSpacing;
        copy.structureSpacing = structureSpacing;
        copy.settlementSpacing = settlementSpacing;
        copy.dungeonSpacing = dungeonSpacing;
        copy.caveDensity = caveDensity;
        copy.caveDeclineChance = caveDeclineChance;
        copy.caveEntranceSpacing = caveEntranceSpacing;
        copy.caveFlood = caveFlood;
        copy.spawnVolcanoDistance = spawnVolcanoDistance;

        return copy;
    }

    public Settings validate() {
        if (mapResolution < MIN_RESOLUTION || mapResolution > MAX_RESOLUTION || (mapResolution & 3) != 0) {
            throw new IllegalArgumentException("MapResolution must be a multiple of 4 in 128..4096");
        }

        if (worldSize < mapResolution * 4 || worldSize > mapResolution * 64) {
            throw new IllegalArgumentException("WorldSize must be 4..64 blocks per map cell");
        }

        if (maxHeight < seaLevel + baseHeight + 32) {
            throw new IllegalArgumentException("MaxHeight must be at least 32 above SeaLevel + BaseHeight");
        }

        if (seaLevel - oceanDepth <= bottom) {
            throw new IllegalArgumentException("SeaLevel - OceanDepth must be above Bottom");
        }

        if (landFraction < 0.05 || landFraction > 0.9) {
            throw new IllegalArgumentException("LandFraction must be 0.05..0.9");
        }

        if (!(inlandSeaFill >= 0.0 && inlandSeaFill <= 65536.0)) {
            throw new IllegalArgumentException("InlandSeaFill must be 0..65536");
        }

        if (maxHeight - seaLevel > MAX_RELIEF) {
            throw new IllegalArgumentException("MaxHeight must be within " + MAX_RELIEF + " of SeaLevel");
        }

        if (oceanDepth < 8) {
            throw new IllegalArgumentException("OceanDepth must be at least 8");
        }

        if (plateauHeight < 0 || volcanoHeight < 0 || hillHeight < 0) {
            throw new IllegalArgumentException("PlateauHeight, VolcanoHeight and HillHeight must not be negative");
        }

        requireScale("ContinentScale", continentScale);
        requireScale("MountainScale", mountainScale);
        requireScale("DetailScale", detailScale);
        requireScale("RiverDensity", riverDensity);
        requireScale("RiverWidth", riverWidth);

        if (!(rainfall >= 0.0 && rainfall <= 4.0) || !(treeDensity >= 0.0 && treeDensity <= 4.0)) {
            throw new IllegalArgumentException("Rainfall and TreeDensity must be 0..4");
        }

        if (!(forestCover >= 0.0 && forestCover <= 3.0)) {
            throw new IllegalArgumentException("ForestCover must be 0..3");
        }

        if (minorStructureSpacing != 0 && minorStructureSpacing < Structures.MIN_MINOR_SPACING) {
            throw new IllegalArgumentException("MinorStructureSpacing must be 0 or at least "
                    + Structures.MIN_MINOR_SPACING);
        }

        if (structureSpacing != 0 && structureSpacing < Structures.MIN_SPACING
                || settlementSpacing != 0 && settlementSpacing < Structures.MIN_SPACING) {
            throw new IllegalArgumentException("StructureSpacing and SettlementSpacing must be 0 or at least "
                    + Structures.MIN_SPACING);
        }

        if (dungeonSpacing != 0 && dungeonSpacing < 2 * Structures.DUNGEON_REACH + 64) {
            throw new IllegalArgumentException("DungeonSpacing must be 0 or at least " + (2 * Structures.DUNGEON_REACH + 64));
        }

        if (!(caveDensity >= 0.0 && caveDensity <= 2.0)) {
            throw new IllegalArgumentException("CaveDensity must be 0..2");
        }

        if (!(caveDeclineChance >= 0.0 && caveDeclineChance <= 1.0)) {
            throw new IllegalArgumentException("CaveDeclineChance must be 0..1");
        }

        if (caveEntranceSpacing != 0 && caveEntranceSpacing < 64) {
            throw new IllegalArgumentException("CaveEntranceSpacing must be 0 or at least 64");
        }

        if (spawnVolcanoDistance < 0 || spawnVolcanoDistance > 8000) {
            throw new IllegalArgumentException("SpawnVolcanoDistance must be 0..8000");
        }

        return this;
    }

    private static void requireScale(final String name, final double value) {
        if (!(value >= 0.1 && value <= 10.0)) {
            throw new IllegalArgumentException(name + " must be 0.1..10");
        }
    }

    public double cellSize() {
        return (double) worldSize / mapResolution;
    }

    public double halfSize() {
        return worldSize * 0.5;
    }

    /** Blocks between sea level and the highest peaks. */
    public double relief() {
        return maxHeight - seaLevel;
    }

    /** PlateauHeight as applied: no more than 0.3 of the relief. */
    public double plateauRise() {
        return Math.min(plateauHeight, relief() * 0.3);
    }

    /** HillHeight as applied: no more than 0.12 of the relief. */
    public double hillRise() {
        return Math.min(hillHeight, relief() * 0.2);
    }

    /** VolcanoHeight as applied: no more than 0.4 of the relief. */
    public double volcanoRise() {
        return Math.min(volcanoHeight, relief() * 0.4);
    }

    /** Strength of block-scale crags, reduced in low-relief worlds so detail stays in proportion. */
    public double detailStrength() {
        return Math.max(0.45, Math.min(1.5, relief() / 540.0));
    }

    /**
     * Height above sea level that the simulated map may reach. The margin below {@link #relief()} is what
     * block-scale detail can add on top, so summits never have to be cut off at MaxHeight.
     */
    public double summit() {
        return relief() - 4.0 - 14.0 * detailStrength();
    }
}
