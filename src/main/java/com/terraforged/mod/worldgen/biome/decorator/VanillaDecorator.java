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

package com.terraforged.mod.worldgen.biome.decorator;

import com.terraforged.mod.worldgen.Generator;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.*;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.*;

public class VanillaDecorator {
    public static void decorate(long seed,
                                int from, int to,
                                BlockPos origin,
                                Holder<Biome> biome,
                                ChunkAccess chunk,
                                WorldGenLevel level,
                                Generator generator,
                                WorldgenRandom random,
                                StructureManager structureManager,
                                FeatureDecorator decorator) {

        for (int stage = from; stage <= to; stage++) {
            var structures = decorator.getStageStructures(stage);
            var features = decorator.getStageFeatures(stage, biome.value());
            placeStructures(seed, stage, chunk, level, generator, random, structureManager, structures);

            if (features != null) {
                placeFeatures(seed, structures.size(), stage, origin, level, generator, random, features);
            }
        }
    }

    private static void placeStructures(long seed,
                                        int stage,
                                        ChunkAccess chunk,
                                        WorldGenLevel level,
                                        Generator generator,
                                        WorldgenRandom random,
                                        StructureManager structureManager,
                                        List<Holder<Structure>> structures) {

        var chunkPos = chunk.getPos();
        var sectionPos = SectionPos.of(chunkPos, level.getMinSection());

        for (int structureIndex = 0; structureIndex < structures.size(); structureIndex++) {
            random.setFeatureSeed(seed, structureIndex, stage);

            var structure = structures.get(structureIndex);
            var starts = structureManager.startsForStructure(sectionPos, structure.value());
            for (int startIndex = 0; startIndex < starts.size(); startIndex++) {
                var start = starts.get(startIndex);
                start.placeInChunk(level, structureManager, generator, random, getWritableArea(chunk), chunkPos);
            }
        }
    }

    private static void placeFeatures(long seed,
                                      int offset,
                                      int stage,
                                      BlockPos origin,
                                      WorldGenLevel level,
                                      Generator generator,
                                      WorldgenRandom random,
                                      HolderSet<PlacedFeature> features) {

        for (int i = 0; i < features.size(); i++) {
            random.setFeatureSeed(seed, offset + i, stage);

            var holder = features.get(i);
            // No magma blocks anywhere: the game's own patches of them under water turn up on every river bed.
            if (holder.unwrapKey().map(key -> key.location().getPath().equals("underwater_magma")).orElse(false)) continue;

            holder.value().placeWithBiomeCheck(level, generator, random, origin);
        }
    }

    public static Map<GenerationStep.Decoration, List<Holder<Structure>>> buildStructureMap(RegistryAccess access) {
        final var map = new EnumMap<GenerationStep.Decoration, List<Holder<Structure>>>(GenerationStep.Decoration.class);
        final var registry = access.registryOrThrow(Registries.STRUCTURE);

        for (var entry : registry.entrySet()) {
            var key = entry.getKey();
            var value = entry.getValue();
            map.computeIfAbsent(value.step(), s -> new ArrayList<>()).add(registry.getHolderOrThrow(key));
        }

        for (var structures : map.values()) {
            structures.sort(Comparator.comparing(holder -> holder.unwrapKey().orElseThrow().location()));
        }

        for (var stage : FeatureDecorator.STAGES) {
            if (!map.containsKey(stage)) {
                map.put(stage, Collections.emptyList());
            }
        }

        return map;
    }

    private static BoundingBox getWritableArea(ChunkAccess chunkAccess) {
        var chunkPos = chunkAccess.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();

        LevelHeightAccessor levelHeightAccessor = chunkAccess.getHeightAccessorForGeneration();
        int minY = levelHeightAccessor.getMinBuildHeight() + 1;
        int maxY = levelHeightAccessor.getMaxBuildHeight() - 1;

        return new BoundingBox(minX, minY, minZ, minX + 15, maxY, minZ + 15);
    }
}
