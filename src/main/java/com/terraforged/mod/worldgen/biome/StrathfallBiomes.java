package com.terraforged.mod.worldgen.biome;

import com.terraforged.mod.TerraForged;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.ChunkPlan.Habitat;
import com.terraforged.strathfall.world.Soil;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

/** The biomes TerraForged adds for the kinds of country the simulation makes and the game has no biome for. */
public interface StrathfallBiomes {
    /** Cold open country clear of snow and trees: heath, moor and fell. */
    ResourceKey<Biome> TUNDRA = key("tundra");
    /** Level, waterlogged ground under reeds and tall grass, with shallow pools. */
    ResourceKey<Biome> MARSH = key("marsh");
    /** Marsh of cold country, under sedge. */
    ResourceKey<Biome> COLD_MARSH = key("cold_marsh");
    /** Dry short grass with next to no trees. */
    ResourceKey<Biome> STEPPE = key("steppe");
    /** Half bare ground and thorny bushes beside the deserts. */
    ResourceKey<Biome> SCRUBLAND = key("scrubland");
    /** Ash and cooled lava on and round a volcano. */
    ResourceKey<Biome> VOLCANIC = key("volcanic_wastes");

    /** The sea deeper than this many blocks is deep ocean. */
    int DEEP_SEA = 28;
    /**
     * The planner lays snow on land colder than this. A biome the game snows in belongs on colder land alone, or the
     * game lays snow where the simulation has none.
     */
    float SNOW_LINE = -2F;

    /** True for a column under the sea's own water, whatever the planner calls what lies on it. */
    static boolean sea(ChunkPlan plan, int index, int seaLevel) {
        int water = plan.water[index];
        return water != com.terraforged.strathfall.world.Terrain.NO_WATER && water <= seaLevel && !plan.river[index];
    }

    private static ResourceKey<Biome> key(String name) {
        return ResourceKey.create(Registries.BIOME, TerraForged.location(name));
    }

    /**
     * The biome of one column of a plan, given the share in [0, 1) its biome cell drew, the sea's level and the
     * blocks between it and the highest peaks, by the rules written here alone. The game asks
     * {@link StrathfallBiomeTable}, which holds these rules worked out beforehand together with the biomes of mods.
     */
    static ResourceKey<Biome> pick(ChunkPlan plan, int index, float choice, int seaLevel, float relief) {
        boolean sea = sea(plan, index, seaLevel);
        var habitat = Habitat.VALUES[plan.habitat[index]];
        return pick(habitat, plan.temperature[index], plan.moisture[index], plan.form[index],
                (plan.ground[index] - seaLevel) / relief,
                plan.water[index] != com.terraforged.strathfall.world.Terrain.NO_WATER, sea,
                sea && (habitat == Habitat.OPEN_OCEAN || seaLevel - plan.ground[index] > DEEP_SEA),
                stony(plan.top[index]), choice);
    }

    /**
     * The rules themselves, for a column of the given kind of country.
     *
     * @param height the column's height over the sea as a share of the height of the highest peaks
     * @param water  whether water stands or runs on the column
     * @param sea    whether that water is the sea's own, and {@code deep} whether it is the deep sea
     * @param stony  whether the ground is rock, scree, gravel or pebbles
     * @param choice the share in [0, 1) the column's biome cell drew
     */
    static ResourceKey<Biome> pick(Habitat habitat, float temperature, float moisture, byte form, float height,
                                   boolean water, boolean sea, boolean deep, boolean stony, float choice) {
        // Everything under the sea's own water is ocean, whatever lies on it: pack ice is a glacier to the planner.
        if (sea) {
            if (deep) {
                if (temperature < -4F) return Biomes.DEEP_FROZEN_OCEAN;
                if (temperature < 6F) return Biomes.DEEP_COLD_OCEAN;
                if (temperature < 18F) return Biomes.DEEP_OCEAN;
                return Biomes.DEEP_LUKEWARM_OCEAN;
            }

            if (temperature < -4F) return Biomes.FROZEN_OCEAN;
            if (temperature < 6F) return Biomes.COLD_OCEAN;
            if (temperature < 18F) return Biomes.OCEAN;
            if (temperature < 24F) return Biomes.LUKEWARM_OCEAN;
            return Biomes.WARM_OCEAN;
        }

        if (water && habitat != Habitat.SWAMP) {
            return temperature < SNOW_LINE ? Biomes.FROZEN_RIVER : Biomes.RIVER;
        }

        switch (habitat) {
            case SHORE, ISLAND_SHORE:
                if (temperature < SNOW_LINE) return Biomes.SNOWY_BEACH;
                return stony ? Biomes.STONY_SHORE : Biomes.BEACH;
            case GLACIER:
                return height > 0.3F ? Biomes.FROZEN_PEAKS : choice > 0.94F ? Biomes.ICE_SPIKES : Biomes.SNOWY_PLAINS;
            case MOUNTAIN:
                if (temperature < -4F) return moisture > 0.55F ? Biomes.JAGGED_PEAKS : Biomes.FROZEN_PEAKS;
                if (temperature < SNOW_LINE) return moisture > 0.6F && height < 0.5F ? Biomes.GROVE : Biomes.SNOWY_SLOPES;
                if (temperature < 11F) {
                    if (moisture < 0.4F) return Biomes.WINDSWEPT_GRAVELLY_HILLS;
                    return moisture > 0.75F ? Biomes.WINDSWEPT_FOREST : Biomes.WINDSWEPT_HILLS;
                }
                if (temperature > 19F && moisture < 0.5F) return Biomes.WINDSWEPT_SAVANNA;
                return Biomes.STONY_PEAKS;
            case TUNDRA:
                if (temperature < SNOW_LINE) return choice > 0.96F ? Biomes.ICE_SPIKES : Biomes.SNOWY_PLAINS;
                if (form == ChunkPlan.FORM_MARSH) return COLD_MARSH;
                return TUNDRA;
            case TAIGA:
                if (temperature < SNOW_LINE) return Biomes.SNOWY_TAIGA;
                if (moisture > 0.85F) return choice < 0.5F ? Biomes.OLD_GROWTH_SPRUCE_TAIGA : Biomes.OLD_GROWTH_PINE_TAIGA;
                return Biomes.TAIGA;
            case FOREST:
                if (temperature < 9F) return choice < 0.75F ? Biomes.BIRCH_FOREST : Biomes.OLD_GROWTH_BIRCH_FOREST;
                if (moisture > 0.9F) return Biomes.DARK_FOREST;
                if (choice < 0.62F) return Biomes.FOREST;
                if (choice < 0.72F) return Biomes.FLOWER_FOREST;
                if (choice < 0.88F) return Biomes.BIRCH_FOREST;
                return moisture > 0.7F ? Biomes.DARK_FOREST : Biomes.FOREST;
            case JUNGLE, ISLAND_FOREST:
                if (choice < 0.6F) return Biomes.JUNGLE;
                return choice < 0.8F ? Biomes.BAMBOO_JUNGLE : Biomes.SPARSE_JUNGLE;
            case SWAMP:
                if (form == ChunkPlan.FORM_MARSH) return MARSH;
                return temperature > 21F ? Biomes.MANGROVE_SWAMP : Biomes.SWAMP;
            case DESERT:
                if (form == ChunkPlan.FORM_BADLAND) {
                    if (moisture > 0.3F) return Biomes.WOODED_BADLANDS;
                    return choice < 0.7F ? Biomes.BADLANDS : Biomes.ERODED_BADLANDS;
                }
                return Biomes.DESERT;
            case SAVANNA:
                return height > 0.2F ? Biomes.SAVANNA_PLATEAU : Biomes.SAVANNA;
            case STEPPE:
                return STEPPE;
            case SCRUB:
                return SCRUBLAND;
            case VOLCANO, WASTES:
                return VOLCANIC;
            default:
                if (height > 0.22F && temperature < 10F) return Biomes.MEADOW;
                return choice > 0.93F ? Biomes.SUNFLOWER_PLAINS : Biomes.PLAINS;
        }
    }

    static boolean stony(byte top) {
        var soil = Soil.VALUES[top];
        return soil == Soil.ROCK || soil == Soil.SCREE || soil == Soil.GRAVEL || soil == Soil.PEBBLES;
    }
}
