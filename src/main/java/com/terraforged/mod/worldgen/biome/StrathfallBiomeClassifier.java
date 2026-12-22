package com.terraforged.mod.worldgen.biome;

import com.terraforged.mod.TerraForged;
import com.terraforged.mod.worldgen.biome.StrathfallBiomeTable.*;
import com.terraforged.strathfall.world.ChunkPlan.Habitat;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

import static com.terraforged.mod.worldgen.biome.StrathfallBiomeTable.*;

/**
 * Finds where in a simulated world a biome of a mod belongs, from what the biome says of itself.
 *
 * <p>Its tags name the kind of country: the game's own and the shared "c" tags that mods on every loader set. Its
 * temperature and downfall, or the reach its maker gave it in the game's layout where that is known, place it within
 * that country, so that a cold forest stands in cold forest country alone. A biome whose tags say nothing useful is
 * placed among the open country by its climate. A pack may overrule all of it with the tags
 * {@code terraforged:habitat/<name>}, {@code terraforged:rare}, {@code terraforged:common} and
 * {@code terraforged:excluded}.
 */
public final class StrathfallBiomeClassifier {
    /**
     * A biome as the classifier sees it.
     *
     * @param temperature its own temperature, as the game has it: under 0.15 it snows, 2 is desert heat
     * @param downfall    its own downfall, from nothing to one
     */
    public record Candidate(ResourceKey<Biome> biome, Predicate<TagKey<Biome>> tags, float temperature, float downfall,
                            boolean precipitation) {
        boolean is(TagKey<Biome> tag) {
            return tags.test(tag);
        }
    }

    /** What became of one biome, for the report. */
    public record Verdict(ResourceKey<Biome> biome, List<Placement> placements, String country, String by, String skipped) {}

    public static final TagKey<Biome> EXCLUDED = tag("terraforged", "excluded");
    public static final TagKey<Biome> RARE = tag("terraforged", "rare");
    public static final TagKey<Biome> COMMON = tag("terraforged", "common");

    /** The names, after "terraforged:habitat/", of the zones a pack may put a biome in. */
    public static final String[] ZONE_NAMES = zoneNames();
    private static final TagKey<Biome>[] ZONE_TAGS = zoneTags();

    private static final TagKey<Biome> OVERWORLD = tag("minecraft", "is_overworld"), C_OVERWORLD = tag("c", "is_overworld");
    private static final TagKey<Biome> NETHER = tag("minecraft", "is_nether"), END = tag("minecraft", "is_end");
    private static final TagKey<Biome> C_NETHER = tag("c", "is_nether"), C_END = tag("c", "is_end");
    private static final TagKey<Biome> CAVE = tag("c", "is_cave"), UNDERGROUND = tag("c", "is_underground"), VOID = tag("c", "is_void");
    private static final TagKey<Biome> DEEP_OCEAN = tag("minecraft", "is_deep_ocean"), C_DEEP_OCEAN = tag("c", "is_deep_ocean");
    private static final TagKey<Biome> OCEAN = tag("minecraft", "is_ocean"), C_OCEAN = tag("c", "is_ocean");
    private static final TagKey<Biome> RIVER = tag("minecraft", "is_river"), C_RIVER = tag("c", "is_river");
    private static final TagKey<Biome> BEACH = tag("minecraft", "is_beach"), C_BEACH = tag("c", "is_beach");
    private static final TagKey<Biome> STONY_SHORES = tag("c", "is_stony_shores");
    private static final TagKey<Biome> SWAMP = tag("c", "is_swamp"), SWAMP_HUT = tag("minecraft", "has_structure/swamp_hut");
    private static final TagKey<Biome> BADLANDS = tag("minecraft", "is_badlands"), C_BADLANDS = tag("c", "is_badlands");
    private static final TagKey<Biome> DESERT = tag("c", "is_desert"), SANDY = tag("c", "is_sandy");
    private static final TagKey<Biome> JUNGLE = tag("minecraft", "is_jungle"), C_JUNGLE = tag("c", "is_jungle"), JUNGLE_TREE = tag("c", "is_tree/jungle");
    private static final TagKey<Biome> SAVANNA = tag("minecraft", "is_savanna"), C_SAVANNA = tag("c", "is_savanna"), SAVANNA_TREE = tag("c", "is_tree/savanna");
    private static final TagKey<Biome> PEAK = tag("c", "is_mountain/peak"), SLOPE = tag("c", "is_mountain/slope");
    private static final TagKey<Biome> MOUNTAIN = tag("minecraft", "is_mountain"), C_MOUNTAIN = tag("c", "is_mountain");
    private static final TagKey<Biome> HILL = tag("minecraft", "is_hill"), C_HILL = tag("c", "is_hill"), WINDSWEPT = tag("c", "is_windswept");
    private static final TagKey<Biome> PLATEAU = tag("c", "is_plateau");
    private static final TagKey<Biome> ICY = tag("c", "is_icy"), SNOWY = tag("c", "is_snowy");
    private static final TagKey<Biome> TAIGA = tag("minecraft", "is_taiga"), C_TAIGA = tag("c", "is_taiga"), CONIFEROUS = tag("c", "is_tree/coniferous");
    private static final TagKey<Biome> FOREST = tag("minecraft", "is_forest"), C_FOREST = tag("c", "is_forest");
    private static final TagKey<Biome> BIRCH = tag("c", "is_birch_forest"), FLOWER_FOREST = tag("c", "is_flower_forest"), DECIDUOUS = tag("c", "is_tree/deciduous");
    private static final TagKey<Biome> DENSE = tag("c", "is_dense_vegetation/overworld"), SPARSE = tag("c", "is_sparse_vegetation/overworld");
    private static final TagKey<Biome> WASTELAND = tag("c", "is_wasteland"), DEAD = tag("c", "is_dead");
    private static final TagKey<Biome> PLAINS = tag("c", "is_plains"), SNOWY_PLAINS = tag("c", "is_snowy_plains");
    private static final TagKey<Biome> HOT = tag("c", "is_hot/overworld"), COLD = tag("c", "is_cold/overworld");
    private static final TagKey<Biome> WET = tag("c", "is_wet/overworld"), DRY = tag("c", "is_dry/overworld");
    private static final TagKey<Biome> C_RARE = tag("c", "is_rare");

    /** The game snows in a biome whose own temperature is under this. */
    private static final float SNOWS_BELOW = 0.15F;
    private static final float ANY_LOW = -1000F, ANY_HIGH = 1000F;
    private static final int ALL_GROUND = (1 << SUBS) - 1;
    private static final int MARSH_GROUND = (1 << SUB_MARSH) | (1 << (SUB_MARSH | SUB_STONY));
    private static final int BADLAND_GROUND = (1 << SUB_BADLAND) | (1 << (SUB_BADLAND | SUB_STONY));
    private static final int STONY_GROUND = (1 << SUB_STONY) | (1 << (SUB_MARSH | SUB_STONY)) | (1 << (SUB_BADLAND | SUB_STONY));

    private final StrathfallBiomePoints points;

    public StrathfallBiomeClassifier(StrathfallBiomePoints points) {
        this.points = points;
    }

    private static TagKey<Biome> tag(String namespace, String path) {
        return TagKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath(namespace, path));
    }

    private static String[] zoneNames() {
        var names = new String[ZONES];
        for (var habitat : Habitat.VALUES) {
            names[habitat.ordinal()] = habitat.name().toLowerCase(Locale.ROOT);
        }
        names[ZONE_SEA] = "sea";
        names[ZONE_DEEP_SEA] = "deep_sea";
        names[ZONE_RIVER] = "river";
        return names;
    }

    @SuppressWarnings("unchecked")
    private static TagKey<Biome>[] zoneTags() {
        var tags = new TagKey[ZONES];
        for (int zone = 0; zone < ZONES; zone++) {
            tags[zone] = tag(TerraForged.MODID, "habitat/" + ZONE_NAMES[zone]);
        }
        return tags;
    }

    private static int zones(Habitat... habitats) {
        int mask = 0;
        for (var habitat : habitats) {
            mask |= 1 << habitat.ordinal();
        }
        return mask;
    }

    /** Whether a biome is one the overworld may have at its surface. */
    public static String unfit(Candidate biome) {
        if (biome.is(EXCLUDED)) return "tagged terraforged:excluded";
        if (!biome.is(OVERWORLD) && !biome.is(C_OVERWORLD)) return "not tagged as an overworld biome";
        if (biome.is(NETHER) || biome.is(END) || biome.is(C_NETHER) || biome.is(C_END) || biome.is(VOID)) return "tagged for another dimension";
        if (biome.is(CAVE) || biome.is(UNDERGROUND)) return "a cave biome";
        return null;
    }

    /** Degrees for a biome's own temperature. */
    static float degrees(float temperature) {
        return curve(temperature, new float[]{-0.7F, 0F, 0.25F, 0.5F, 0.7F, 0.8F, 0.95F, 1.2F, 2F},
                new float[]{-12F, -4F, 4F, 10F, 14F, 17F, 24F, 27F, 31F});
    }

    /** Degrees for a temperature of the game's layout, whose five bands part at -0.45, -0.15, 0.2 and 0.55. */
    static float layoutDegrees(float temperature) {
        return curve(temperature, new float[]{-1F, -0.45F, -0.15F, 0.2F, 0.55F, 1F}, new float[]{-12F, -2F, 7F, 16F, 24F, 32F});
    }

    /** Moisture for a humidity of the game's layout, whose five bands part at -0.35, -0.1, 0.1 and 0.3. */
    static float layoutMoisture(float humidity) {
        return curve(humidity, new float[]{-1F, -0.35F, -0.1F, 0.1F, 0.3F, 1F}, new float[]{0F, 0.3F, 0.5F, 0.65F, 0.85F, 1.2F});
    }

    private static float curve(float value, float[] from, float[] to) {
        if (value <= from[0]) return to[0];
        for (int i = 1; i < from.length; i++) {
            if (value <= from[i]) return to[i - 1] + (to[i] - to[i - 1]) * (value - from[i - 1]) / (from[i] - from[i - 1]);
        }
        return to[to.length - 1];
    }

    /** Where a biome belongs. It must be one that {@link #unfit} lets by. */
    public Verdict classify(Candidate biome) {
        var reach = points.get(biome.biome());
        if (reach != null && reach.underground()) {
            return new Verdict(biome.biome(), List.of(), "", "", "placed underground by its maker");
        }

        String by = "tags";

        // How warm and how wet: the maker's layout where it says something, the biome's own climate otherwise.
        float degrees = degrees(biome.temperature());
        float minTemperature = degrees - 7F, maxTemperature = degrees + 7F;
        float minMoisture = biome.downfall() - 0.4F, maxMoisture = biome.downfall() + 0.4F;
        boolean frozen = biome.temperature() < SNOWS_BELOW || biome.is(SNOWY) || biome.is(ICY);
        if (reach != null && reach.maxTemperature - reach.minTemperature < 1.9F) {
            minTemperature = layoutDegrees(reach.minTemperature) - 2F;
            maxTemperature = layoutDegrees(reach.maxTemperature) + 2F;
            by = "tags and layout";
        } else {
            if (frozen) maxTemperature = Math.min(maxTemperature, 1F);
            if (biome.is(HOT)) minTemperature = Math.max(minTemperature, 16F);
            if (biome.is(COLD)) maxTemperature = Math.min(maxTemperature, 9F);
        }
        if (reach != null && reach.maxHumidity - reach.minHumidity < 1.9F) {
            minMoisture = layoutMoisture(reach.minHumidity) - 0.1F;
            maxMoisture = layoutMoisture(reach.maxHumidity) + 0.1F;
            by = "tags and layout";
        } else {
            if (biome.is(WET)) minMoisture = Math.max(minMoisture, 0.55F);
            if (biome.is(DRY)) maxMoisture = Math.min(maxMoisture, 0.5F);
        }
        if (maxTemperature < minTemperature) maxTemperature = minTemperature;
        if (maxMoisture < minMoisture) maxMoisture = minMoisture;

        // High ground: said by a tag, or by a layout that keeps the biome to the least eroded land.
        boolean high = biome.is(PLATEAU) || (reach != null && reach.maxErosion <= -0.2F && reach.minContinentalness > -0.2F);

        boolean rare;
        float weight = 1F;
        if (reach != null) {
            weight = (float) Math.max(0.5, Math.min(1.5, Math.sqrt(points.share(reach))));
        }
        String tier;
        if (biome.is(COMMON)) {
            rare = false;
            tier = "common (terraforged:common)";
        } else if (biome.is(RARE)) {
            rare = true;
            tier = "rare (terraforged:rare)";
        } else if (biome.is(C_RARE)) {
            rare = true;
            tier = "rare (c:is_rare)";
        } else if (reach != null && points.rare(reach)) {
            rare = true;
            tier = String.format(Locale.ROOT, "rare (%.2f of the usual reach%s)", points.share(reach), reach.oddForm() ? ", an odd form by weirdness" : "");
        } else {
            rare = false;
            tier = reach != null ? String.format(Locale.ROOT, "common (%.2f of the usual reach)", points.share(reach)) : "common";
        }
        // A rare biome has its share from the tier; a small reach is not counted against it twice.
        if (rare) weight = 1F;

        var placements = new ArrayList<Placement>();
        var country = new StringBuilder();

        // A pack's word comes first and is all that counts where it is given.
        int forced = 0;
        for (int zone = 0; zone < ZONES; zone++) {
            if (biome.is(ZONE_TAGS[zone])) forced |= 1 << zone;
        }

        if (forced != 0) {
            by = "terraforged:habitat tags";
            placements.add(new Placement(biome.biome(), forced, ALL_GROUND, ANY_LOW, ANY_HIGH, ANY_LOW, ANY_HIGH, ANY_LOW, ANY_HIGH, rare, weight));
            for (int zone = 0; zone < ZONES; zone++) {
                if ((forced & (1 << zone)) != 0) country.append(country.isEmpty() ? "" : ", ").append(ZONE_NAMES[zone]);
            }
        } else {
            int zones;
            int ground = ALL_GROUND;
            float minHeight = high ? 0.2F : ANY_LOW, maxHeight = ANY_HIGH;
            // Country that is a climate of its own takes a biome whatever its temperature or downfall says.
            boolean climate = true;

            if (biome.is(DEEP_OCEAN) || biome.is(C_DEEP_OCEAN)) {
                zones = 1 << ZONE_DEEP_SEA;
                country.append("deep sea");
                minMoisture = ANY_LOW;
                maxMoisture = ANY_HIGH;
            } else if (biome.is(OCEAN) || biome.is(C_OCEAN)) {
                zones = 1 << ZONE_SEA;
                country.append("sea");
                minMoisture = ANY_LOW;
                maxMoisture = ANY_HIGH;
            } else if (biome.is(RIVER) || biome.is(C_RIVER)) {
                zones = 1 << ZONE_RIVER;
                country.append("river");
                minMoisture = ANY_LOW;
                maxMoisture = ANY_HIGH;
            } else if (biome.is(BEACH) || biome.is(C_BEACH) || biome.is(STONY_SHORES)) {
                zones = zones(Habitat.SHORE, Habitat.ISLAND_SHORE);
                country.append("shore");
                if (biome.is(STONY_SHORES)) {
                    ground = STONY_GROUND;
                    country.append(" (stony)");
                } else {
                    ground = ALL_GROUND & ~STONY_GROUND;
                }
                minMoisture = ANY_LOW;
                maxMoisture = ANY_HIGH;
            } else if (biome.is(SWAMP) || biome.is(SWAMP_HUT)) {
                if (biome.is(SPARSE)) {
                    zones = zones(Habitat.SWAMP, Habitat.TUNDRA);
                    ground = MARSH_GROUND;
                    country.append("marsh");
                } else {
                    zones = zones(Habitat.SWAMP);
                    ground = ALL_GROUND & ~MARSH_GROUND;
                    country.append("swamp");
                }
                minMoisture = ANY_LOW;
                maxMoisture = ANY_HIGH;
            } else if (biome.is(BADLANDS) || biome.is(C_BADLANDS)) {
                zones = zones(Habitat.DESERT);
                ground = BADLAND_GROUND;
                climate = false;
                country.append("desert badlands");
            } else if (biome.is(DESERT)) {
                zones = zones(Habitat.DESERT);
                ground = ALL_GROUND & ~BADLAND_GROUND;
                climate = false;
                country.append("desert");
            } else if (biome.is(JUNGLE) || biome.is(C_JUNGLE) || biome.is(JUNGLE_TREE)) {
                zones = zones(Habitat.JUNGLE, Habitat.ISLAND_FOREST);
                climate = false;
                country.append("jungle");
            } else if (biome.is(SAVANNA) || biome.is(C_SAVANNA) || biome.is(SAVANNA_TREE)) {
                zones = zones(Habitat.SAVANNA);
                climate = false;
                country.append("savanna");
            } else if (biome.is(PEAK)) {
                zones = zones(Habitat.MOUNTAIN);
                minHeight = 0.3F;
                country.append("mountain peaks");
            } else if (biome.is(SLOPE) || biome.is(MOUNTAIN) || biome.is(C_MOUNTAIN) || biome.is(HILL) || biome.is(C_HILL) || biome.is(WINDSWEPT)) {
                zones = zones(Habitat.MOUNTAIN);
                minHeight = ANY_LOW;
                country.append("mountains");
            } else if (biome.is(ICY)) {
                zones = zones(Habitat.GLACIER);
                climate = false;
                country.append("glacier");
            } else if (biome.is(TAIGA) || biome.is(C_TAIGA) || biome.is(CONIFEROUS)) {
                zones = zones(Habitat.TAIGA);
                country.append("taiga");
            } else if (biome.is(FOREST) || biome.is(C_FOREST) || biome.is(BIRCH) || biome.is(FLOWER_FOREST) || biome.is(DECIDUOUS)) {
                zones = zones(Habitat.FOREST);
                country.append("forest");
            } else if (biome.is(WASTELAND) || biome.is(DEAD)) {
                zones = zones(Habitat.WASTES, Habitat.VOLCANO, Habitat.SCRUB);
                climate = false;
                country.append("volcanic wastes and scrub");
            } else if (biome.is(SNOWY_PLAINS) || ((biome.is(PLAINS) || biome.is(SNOWY)) && frozen)) {
                zones = zones(Habitat.TUNDRA, Habitat.GLACIER);
                country.append("snowy tundra");
            } else if (biome.is(PLAINS)) {
                zones = zones(Habitat.PLAINS);
                country.append("plains");
            } else {
                // Nothing names its country, so its climate must: dry open ground, cold open ground, woods or grass.
                by = by.replace("tags", "climate alone");
                boolean dry = !biome.precipitation() || biome.downfall() < 0.15F || biome.is(DRY) || biome.is(SANDY);
                if (dry && biome.temperature() >= 1.5F) {
                    zones = zones(Habitat.SCRUB, Habitat.DESERT);
                    ground = ALL_GROUND & ~BADLAND_GROUND;
                    climate = false;
                    country.append("scrub and desert");
                } else if (dry || biome.downfall() < 0.35F) {
                    zones = zones(Habitat.STEPPE, Habitat.SCRUB);
                    climate = false;
                    country.append("steppe and scrub");
                } else if (frozen) {
                    zones = zones(Habitat.TUNDRA);
                    country.append("tundra");
                } else if (biome.is(DENSE)) {
                    zones = zones(Habitat.FOREST);
                    country.append("forest");
                } else {
                    zones = zones(Habitat.PLAINS);
                    country.append("plains");
                }
            }

            if (!climate) {
                minTemperature = ANY_LOW;
                maxTemperature = ANY_HIGH;
                minMoisture = ANY_LOW;
                maxMoisture = ANY_HIGH;
            }
            if (biome.temperature() < SNOWS_BELOW && zones != zones(Habitat.GLACIER)) {
                // The game lays snow all over such a biome, whatever its maker's layout says of where it lies.
                climate = true;
                maxTemperature = Math.min(maxTemperature, StrathfallBiomes.SNOW_LINE);
                minTemperature = Math.min(minTemperature, maxTemperature - 2F);
                // The planner calls all low country above the snow line tundra, its woods and plains among it.
                if ((zones & zones(Habitat.TAIGA, Habitat.FOREST, Habitat.PLAINS)) != 0) {
                    zones |= zones(Habitat.TUNDRA);
                    country.append(" under snow");
                }
            }
            if (minHeight > ANY_LOW) country.append(", high ground");

            placements.add(new Placement(biome.biome(), zones, ground, minTemperature, maxTemperature, minMoisture, maxMoisture, minHeight, maxHeight, rare, weight));
            if (climate) {
                country.append(String.format(Locale.ROOT, ", %s to %s C", bound(minTemperature), bound(maxTemperature)));
                if (minMoisture > ANY_LOW) country.append(String.format(Locale.ROOT, ", moisture %.2f to %.2f", Math.max(0F, minMoisture), Math.min(1.2F, maxMoisture)));
            }
        }

        return new Verdict(biome.biome(), placements, country + "; " + tier, by, null);
    }

    private static String bound(float degrees) {
        return degrees <= ANY_LOW ? "any" : degrees >= ANY_HIGH ? "any" : String.format(Locale.ROOT, "%.0f", degrees);
    }
}
