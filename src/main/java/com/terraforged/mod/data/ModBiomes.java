/*
 * MIT License
 *
 * Copyright (c) 2021 TerraForged
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.terraforged.mod.data;

import com.terraforged.mod.TerraForged;
import com.terraforged.mod.registry.key.EntryKey;
import com.terraforged.mod.worldgen.biome.biomes.ModBiome;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.data.worldgen.placement.CavePlacements;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.data.worldgen.BiomeDefaultFeatures;
import net.minecraft.data.worldgen.placement.AquaticPlacements;
import net.minecraft.data.worldgen.placement.MiscOverworldPlacements;
import net.minecraft.data.worldgen.placement.VegetationPlacements;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import static com.terraforged.mod.TerraForged.BIOMES;


public interface ModBiomes {
    EntryKey<Biome> CAVE = TerraForged.BIOMES.entryKey("cave");
    EntryKey<Biome> OAK_FOREST = TerraForged.BIOMES.entryKey("oak_forest");

    static void register() {
        TerraForged.register(BIOMES, "cave", ModBiome.create(Biomes.DRIPSTONE_CAVES, builder -> {
            var lookup = VanillaRegistries.createLookup();
            var genSettings = new BiomeGenerationSettings.Builder(lookup.lookupOrThrow(Registries.PLACED_FEATURE), lookup.lookupOrThrow(Registries.CONFIGURED_CARVER));
            genSettings.addFeature(GenerationStep.Decoration.LOCAL_MODIFICATIONS, CavePlacements.LARGE_DRIPSTONE);
            genSettings.addFeature(GenerationStep.Decoration.UNDERGROUND_DECORATION, CavePlacements.POINTED_DRIPSTONE);
            genSettings.build();
            builder.generationSettings(genSettings.build());
        }));

        TerraForged.register(BIOMES, "oak_forest", ModBiome.create(Biomes.PLAINS, builder -> {
//        builder.biomeCategory(Biome.BiomeCategory.FOREST);
        }));

        registerCountry();
    }

    /**
     * The biomes of the kinds of country the simulated worlds have and the game has no biome for. Their ground is
     * laid by the generator from the simulation's soils; these give each its plants, colours, weather and beasts.
     */
    private static void registerCountry() {
        // Cold open country clear of snow: russet and olive grass, berry bushes, mossy boulders, a few spruce.
        TerraForged.register(BIOMES, "tundra", ModBiome.createPlain(Biomes.SNOWY_PLAINS, builder -> {
            var features = features();
            features.addFeature(GenerationStep.Decoration.LOCAL_MODIFICATIONS, MiscOverworldPlacements.FOREST_ROCK);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.TREES_SNOWY);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_GRASS_TAIGA);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_DEAD_BUSH);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_BERRY_RARE);
            BiomeDefaultFeatures.addDefaultMushrooms(features);

            var spawns = new MobSpawnSettings.Builder();
            spawns.addSpawn(MobCategory.CREATURE, 8, new MobSpawnSettings.SpawnerData(EntityType.RABBIT, 2, 3));
            spawns.addSpawn(MobCategory.CREATURE, 6, new MobSpawnSettings.SpawnerData(EntityType.FOX, 1, 2));
            spawns.addSpawn(MobCategory.CREATURE, 4, new MobSpawnSettings.SpawnerData(EntityType.WOLF, 2, 4));
            spawns.addSpawn(MobCategory.CREATURE, 6, new MobSpawnSettings.SpawnerData(EntityType.SHEEP, 2, 4));
            BiomeDefaultFeatures.commonSpawns(spawns);

            builder.temperature(0.25F).downfall(0.5F).hasPrecipitation(true);
            effects(builder, 0x9A8A52, 0x7C8A4A, 0x3F76E4, 0x050533);
            builder.generationSettings(features.build());
            builder.mobSpawnSettings(spawns.build());
        }));

        // Level waterlogged ground: reeds and tall grass round shallow pools, hardly a tree.
        TerraForged.register(BIOMES, "marsh", ModBiome.createPlain(Biomes.SWAMP, builder -> {
            var features = features();
            BiomeDefaultFeatures.addSwampClayDisk(features);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.TREES_PLAINS);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.FLOWER_SWAMP);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_GRASS_NORMAL);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_TALL_GRASS_2);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_WATERLILY);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.BROWN_MUSHROOM_SWAMP);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_SUGAR_CANE_SWAMP);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, AquaticPlacements.SEAGRASS_SWAMP);

            var spawns = new MobSpawnSettings.Builder();
            BiomeDefaultFeatures.farmAnimals(spawns);
            BiomeDefaultFeatures.commonSpawns(spawns);
            spawns.addSpawn(MobCategory.MONSTER, 1, new MobSpawnSettings.SpawnerData(EntityType.SLIME, 1, 1));
            spawns.addSpawn(MobCategory.CREATURE, 10, new MobSpawnSettings.SpawnerData(EntityType.FROG, 2, 5));

            builder.temperature(0.6F).downfall(0.9F).hasPrecipitation(true);
            effects(builder, 0x6E9A4A, 0x5E8A3A, 0x56766A, 0x1F2A22);
            builder.generationSettings(features.build());
            builder.mobSpawnSettings(spawns.build());
        }));

        // Marsh of cold country: sedge and fern, dun and olive, with a stunted spruce here and there.
        TerraForged.register(BIOMES, "cold_marsh", ModBiome.createPlain(Biomes.SWAMP, builder -> {
            var features = features();
            BiomeDefaultFeatures.addSwampClayDisk(features);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.TREES_SNOWY);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_LARGE_FERN);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_GRASS_TAIGA_2);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_TALL_GRASS_2);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.BROWN_MUSHROOM_SWAMP);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_SUGAR_CANE_SWAMP);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, AquaticPlacements.SEAGRASS_SWAMP);

            var spawns = new MobSpawnSettings.Builder();
            spawns.addSpawn(MobCategory.CREATURE, 6, new MobSpawnSettings.SpawnerData(EntityType.RABBIT, 2, 3));
            spawns.addSpawn(MobCategory.CREATURE, 4, new MobSpawnSettings.SpawnerData(EntityType.FOX, 1, 2));
            spawns.addSpawn(MobCategory.CREATURE, 6, new MobSpawnSettings.SpawnerData(EntityType.FROG, 2, 4));
            BiomeDefaultFeatures.commonSpawns(spawns);

            builder.temperature(0.25F).downfall(0.8F).hasPrecipitation(true);
            effects(builder, 0x858A52, 0x6A7A46, 0x4C6A66, 0x1B2526);
            builder.generationSettings(features.build());
            builder.mobSpawnSettings(spawns.build());
        }));

        // Dry short grass turned straw and sage, open to the horizon.
        TerraForged.register(BIOMES, "steppe", ModBiome.createPlain(Biomes.PLAINS, builder -> {
            var features = features();
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_GRASS_PLAIN);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_TALL_GRASS_2);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_DEAD_BUSH);
            BiomeDefaultFeatures.addDefaultMushrooms(features);
            BiomeDefaultFeatures.addDefaultExtraVegetation(features, true);

            var spawns = new MobSpawnSettings.Builder();
            BiomeDefaultFeatures.plainsSpawns(spawns);
            spawns.addSpawn(MobCategory.CREATURE, 6, new MobSpawnSettings.SpawnerData(EntityType.RABBIT, 2, 3));

            builder.temperature(0.8F).downfall(0.2F).hasPrecipitation(true);
            effects(builder, 0xB9B26A, 0xA3A95C, 0x3F76E4, 0x050533);
            builder.generationSettings(features.build());
            builder.mobSpawnSettings(spawns.build());
        }));

        // Half bare ground beside the deserts: dead bushes, dun grass and cactus where there is sand.
        TerraForged.register(BIOMES, "scrubland", ModBiome.createPlain(Biomes.SAVANNA, builder -> {
            var features = features();
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_GRASS_SAVANNA);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_DEAD_BUSH_2);
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_CACTUS_DESERT);
            BiomeDefaultFeatures.addDefaultMushrooms(features);
            BiomeDefaultFeatures.addDefaultExtraVegetation(features, true);

            var spawns = new MobSpawnSettings.Builder();
            BiomeDefaultFeatures.desertSpawns(spawns);

            builder.temperature(1.6F).downfall(0.1F).hasPrecipitation(false);
            effects(builder, 0x9F9657, 0x8C8B4D, 0x3F76E4, 0x050533);
            builder.generationSettings(features.build());
            builder.mobSpawnSettings(spawns.build());
        }));

        // Ash and cooled lava on and round a volcano; next to nothing grows.
        TerraForged.register(BIOMES, "volcanic_wastes", ModBiome.createPlain(Biomes.STONY_PEAKS, builder -> {
            var features = features();
            features.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationPlacements.PATCH_DEAD_BUSH);

            var spawns = new MobSpawnSettings.Builder();
            BiomeDefaultFeatures.commonSpawns(spawns);

            builder.temperature(1.0F).downfall(0.2F).hasPrecipitation(false);
            effects(builder, 0x5D5C47, 0x4D4C3B, 0x3F76E4, 0x050533);
            builder.generationSettings(features.build());
            builder.mobSpawnSettings(spawns.build());
        }));
    }

    /** The carvers, lakes, ores and springs every overworld biome has; a biome adds its own plants to these. */
    private static BiomeGenerationSettings.Builder features() {
        var lookup = VanillaRegistries.createLookup();
        var features = new BiomeGenerationSettings.Builder(lookup.lookupOrThrow(Registries.PLACED_FEATURE), lookup.lookupOrThrow(Registries.CONFIGURED_CARVER));
        BiomeDefaultFeatures.addDefaultCarversAndLakes(features);
        BiomeDefaultFeatures.addDefaultCrystalFormations(features);
        BiomeDefaultFeatures.addDefaultMonsterRoom(features);
        BiomeDefaultFeatures.addDefaultUndergroundVariety(features);
        BiomeDefaultFeatures.addDefaultSprings(features);
        BiomeDefaultFeatures.addSurfaceFreezing(features);
        BiomeDefaultFeatures.addDefaultOres(features);
        BiomeDefaultFeatures.addDefaultSoftDisks(features);
        return features;
    }

    private static void effects(Biome.BiomeBuilder builder, int grass, int foliage, int water, int waterFog) {
        builder.setAttribute(EnvironmentAttributes.FOG_COLOR, 0xC0D8FF);
        builder.setAttribute(EnvironmentAttributes.SKY_COLOR, 0x78A7FF);
        builder.setAttribute(EnvironmentAttributes.WATER_FOG_COLOR, waterFog);
        builder.specialEffects(new BiomeSpecialEffects.Builder()
                .waterColor(water)
                .grassColorOverride(grass)
                .foliageColorOverride(foliage)
                .build());
    }
}
