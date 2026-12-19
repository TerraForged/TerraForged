package com.terraforged.mod.worldgen.cave;

import com.terraforged.mod.worldgen.biome.util.BiomeUtil;
import com.terraforged.strathfall.world.Caves;
import com.terraforged.strathfall.world.Noise;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The cave biomes the simulation's caves may take, and which one a tube takes from its site: one roll for each
 * region and level of the network, set against weights drawn from the country over the tube. A region's level is
 * one kind of cave, except where the country over it changes enough to tip the roll to another, so the kinds meet
 * along the lines the country changes on.
 */
public final class CaveBiomes {
    private static final TagKey<Biome> IS_CAVE = TagKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("c", "is_cave"));
    private static final int SALT = 0x3c1b7a;
    /** Share of a level's regions with no cave biome, where every kind of cave suits the country. */
    private static final double PLAIN_SHARE = 0.3;
    /** Above this volcanic weight the country is a volcano's, whose caves keep the look of their lava. */
    private static final double VOLCANIC = 0.5;
    private static final int HIGH = 0;

    private record Kind(Holder<Biome> biome, Shape shape) {
    }

    private enum Shape {
        LUSH, DRIPSTONE, DEEP_DARK, OTHER
    }

    private final Registry<Biome> registry;
    private final List<Kind> kinds;
    private final Set<Holder<Biome>> biomes;

    private CaveBiomes(Registry<Biome> registry, List<Kind> kinds) {
        this.registry = registry;
        this.kinds = kinds;
        this.biomes = Set.copyOf(kinds.stream().map(Kind::biome).toList());
    }

    /** The cave biomes of a registry: those tagged as caves, the Nether's and the End's left out. */
    public static CaveBiomes of(Registry<Biome> registry) {
        var kinds = new ArrayList<Kind>();
        var holders = new ArrayList<Holder<Biome>>();
        for (var biome : registry.asHolderIdMap()) {
            if (!BiomeUtil.has(biome, IS_CAVE) || BiomeUtil.has(biome, BiomeTags.IS_NETHER)
                    || BiomeUtil.has(biome, BiomeTags.IS_END)) {
                continue;
            }
            holders.add(biome);
        }
        holders.sort(BiomeUtil.BIOME_SORTER);

        for (var biome : holders) {
            var shape = biome.is(Biomes.LUSH_CAVES) ? Shape.LUSH
                    : biome.is(Biomes.DRIPSTONE_CAVES) ? Shape.DRIPSTONE
                    : biome.is(Biomes.DEEP_DARK) ? Shape.DEEP_DARK
                    : Shape.OTHER;
            kinds.add(new Kind(biome, shape));
        }

        return new CaveBiomes(registry, List.copyOf(kinds));
    }

    public boolean madeFrom(Registry<Biome> registry) {
        return this.registry == registry;
    }

    public boolean contains(Holder<Biome> biome) {
        return biomes.contains(biome);
    }

    /**
     * The cave biome of a tube at a site in a network of so many levels, or null where it keeps the biome of the
     * ground over it.
     */
    public Holder<Biome> choose(Caves.Site site, int levels) {
        if (site.volcanic() > VOLCANIC || kinds.isEmpty()) return null;

        double total = 0.0;
        double[] weights = new double[kinds.size()];
        for (int i = 0; i < kinds.size(); i++) {
            var kind = kinds.get(i);
            if (!takes(kind.shape(), site.level(), levels - 1)) continue;

            weights[i] = weight(kind.shape(), site);
            total += weights[i];
        }
        if (total <= 0.0) return null;

        // Plain stone takes its share of a level's regions where the kinds of cave suit the country, and more where
        // they suit it poorly.
        double plain = PLAIN_SHARE / (1.0 - PLAIN_SHARE) * Math.max(total, 1.0);
        double roll = Noise.hash01(SALT + 31 * site.level(), site.region(), 0x2f6e2b1) * (total + plain);
        for (int i = 0; i < kinds.size(); i++) {
            roll -= weights[i];
            if (weights[i] > 0.0 && roll < 0.0) return kinds.get(i).biome();
        }

        return null;
    }

    /** Lush caves keep out of the deepest level, deep dark keeps to it, and the others keep out of the highest. */
    private static boolean takes(Shape shape, int level, int deepest) {
        return switch (shape) {
            case LUSH -> level < deepest;
            case DRIPSTONE, OTHER -> level > HIGH;
            case DEEP_DARK -> level == deepest;
        };
    }

    /** How well a kind of cave suits a site: lush under wet country; dripstone under dry or steep country. */
    private static double weight(Shape shape, Caves.Site site) {
        double wet = Noise.smoothstep(0.3, 0.7, site.moisture());
        double steep = Noise.smoothstep(0.2, 0.45, site.broadSlope());
        return switch (shape) {
            case LUSH -> 0.25 + 1.2 * wet;
            case DRIPSTONE -> 0.25 + 0.8 * (1.0 - wet) + 0.6 * steep;
            case DEEP_DARK -> 0.9;
            case OTHER -> 0.5;
        };
    }
}
