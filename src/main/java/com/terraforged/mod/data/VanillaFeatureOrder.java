package com.terraforged.mod.data;

import com.terraforged.mod.hooks.BuiltinBiomes;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Puts a biome's features in the order the vanilla biomes place them. The game needs one order of features that
 * agrees with every biome a world can have, and refuses the world ("Feature order cycle found") when two biomes
 * place the same pair of features the other way round.
 */
public final class VanillaFeatureOrder {
    private static Map<Node, Integer> rank;

    private VanillaFeatureOrder() {
    }

    private record Node(int step, ResourceKey<PlacedFeature> feature) {
    }

    /** The settings with each step's features sorted into vanilla's order and any repeat of a feature dropped. */
    public static BiomeGenerationSettings sort(BiomeGenerationSettings settings) {
        var rank = rank();
        var builder = new BiomeGenerationSettings.PlainBuilder();
        settings.getCarvers().forEach(builder::addCarver);

        var steps = settings.features();
        for (int step = 0; step < steps.size(); step++) {
            var unique = new LinkedHashMap<Object, Holder<PlacedFeature>>();
            for (var feature : steps.get(step)) {
                unique.putIfAbsent(feature.unwrapKey().<Object>map(key -> key).orElse(feature), feature);
            }

            // A feature no vanilla biome has goes after the ones that do, keeping its place among its own kind.
            int s = step;
            var ordered = new ArrayList<>(unique.values());
            ordered.sort(Comparator.comparingInt(feature -> feature.unwrapKey()
                    .map(key -> rank.getOrDefault(new Node(s, key), Integer.MAX_VALUE))
                    .orElse(Integer.MAX_VALUE)));
            for (var feature : ordered) {
                builder.addFeature(step, feature);
            }
        }
        return builder.build();
    }

    /** Each vanilla feature's place in one order of all of them that every vanilla biome agrees with. */
    private static synchronized Map<Node, Integer> rank() {
        if (rank != null) {
            return rank;
        }

        // 1. The graph Minecraft's FeatureSorter builds: each biome's features in turn, steps run together.
        var next = new LinkedHashMap<Node, Set<Node>>();
        var incoming = new HashMap<Node, Integer>();
        BuiltinBiomes.REGISTRY.listElements().forEach(biome -> {
            Node previous = null;
            var steps = biome.value().getGenerationSettings().features();
            for (int step = 0; step < steps.size(); step++) {
                for (var feature : steps.get(step)) {
                    var node = new Node(step, feature.unwrapKey().orElseThrow());
                    next.computeIfAbsent(node, n -> new LinkedHashSet<>());
                    incoming.putIfAbsent(node, 0);
                    if (previous != null && !previous.equals(node) && next.get(previous).add(node)) {
                        incoming.merge(node, 1, Integer::sum);
                    }
                    previous = node;
                }
            }
        });

        // 2. Sort it topologically, in the order the features were first met so the result is the same every run.
        var order = new HashMap<Node, Integer>();
        var ready = new ArrayDeque<Node>();
        next.keySet().stream().filter(node -> incoming.get(node) == 0).forEach(ready::add);
        while (!ready.isEmpty()) {
            var node = ready.poll();
            order.put(node, order.size());
            for (var after : next.get(node)) {
                if (incoming.merge(after, -1, Integer::sum) == 0) {
                    ready.add(after);
                }
            }
        }
        if (order.size() != next.size()) {
            throw new IllegalStateException("The vanilla biomes' features have no single order");
        }
        return rank = order;
    }
}
