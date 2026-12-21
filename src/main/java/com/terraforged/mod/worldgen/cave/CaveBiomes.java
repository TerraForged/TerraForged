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
 * region and level of the network, set against the share of regions each kind of cave takes in the country over the
 * tube. A region's level is one kind of cave, except where the country over it changes enough to tip the roll to
 * another, so the kinds meet along the lines the country changes on. Most regions take none: a cave biome is a find.
 */
public final class CaveBiomes {
    private static final TagKey<Biome> IS_CAVE = TagKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("c", "is_cave"));
    private static final int SALT = 0x3c1b7a;
    /** The most of a level's regions that take a cave biome, however many kinds suit the country. */
    private static final double MAX_THEMED = 0.5;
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
        double[] shares = new double[kinds.size()];
        for (int i = 0; i < kinds.size(); i++) {
            var kind = kinds.get(i);
            shares[i] = share(kind.shape(), site, levels - 1);
            total += shares[i];
        }

        // The roll falls among the kinds' shares of the level's regions, or past them on plain stone.
        double roll = Noise.hash01(SALT + 31 * site.level(), site.region(), 0x2f6e2b1) * Math.max(1.0, total / MAX_THEMED);
        for (int i = 0; i < kinds.size(); i++) {
            roll -= shares[i];
            if (shares[i] > 0.0 && roll < 0.0) return kinds.get(i).biome();
        }

        return null;
    }

    /**
     * The share of a level's regions a kind of cave takes at a site. Lush caves are rare, and only under wet
     * country, in the upper two levels and fewest in the highest, whose tunnels are the ones most often found; dripstone takes any level, more under dry or steep country and less in the
     * narrow highest tunnels; deep dark keeps to the deepest level; another mod's cave biome takes a small share of
     * the lower two.
     */
    private static double share(Shape shape, Caves.Site site, int deepest) {
        int level = site.level();
        double wet = Noise.smoothstep(0.45, 0.85, site.moisture());
        double dry = 1.0 - Noise.smoothstep(0.3, 0.6, site.moisture());
        double steep = Noise.smoothstep(0.2, 0.45, site.broadSlope());
        return switch (shape) {
            case LUSH -> level == HIGH ? 0.06 * wet : level < deepest ? 0.12 * wet : 0.0;
            case DRIPSTONE -> (0.1 + 0.12 * dry + 0.08 * steep) * (level == HIGH ? 0.5 : 1.0);
            case DEEP_DARK -> level == deepest ? 0.3 : 0.0;
            case OTHER -> level > HIGH ? 0.08 : 0.0;
        };
    }
}
