package com.terraforged.mod.worldgen.biome;

import com.terraforged.mod.worldgen.biome.util.BiomeUtil;
import com.terraforged.mod.CommonAPI;
import com.terraforged.mod.TerraForged;
import com.terraforged.mod.worldgen.biome.StrathfallBiomeClassifier.Candidate;
import com.terraforged.mod.worldgen.biome.StrathfallBiomeClassifier.Verdict;
import com.terraforged.mod.worldgen.biome.StrathfallBiomeTable.Placement;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Makes a world's table of biomes from those the game holds, and writes to the log where every biome of a mod was
 * put and how much of its country it takes, so that one placed badly is plain to see and a pack can overrule it.
 */
public final class StrathfallBiomeReport {
    private StrathfallBiomeReport() {}

    public static StrathfallBiomeTable build(Registry<Biome> registry, float moddedShare, float rareShare) {
        var rules = new StrathfallBiomeTable();
        var candidates = new ArrayList<Candidate>();
        int own = 0;

        for (var holder : registry.asHolderIdMap()) {
            var key = holder.unwrapKey().orElse(null);
            if (key == null || rules.has(key)) continue;

            var biome = holder.value();
            var candidate = new Candidate(key, tag -> BiomeUtil.has(holder, tag), biome.getBaseTemperature(), CommonAPI.get().getDownfall(biome), biome.hasPrecipitation());

            // The game's own biomes and ours that the rules leave out stay out, unless a pack gives them a habitat.
            String namespace = key.identifier().getNamespace();
            if ((namespace.equals("minecraft") || namespace.equals(TerraForged.MODID)) && !forced(candidate)) {
                own++;
                continue;
            }
            candidates.add(candidate);
        }
        candidates.sort(Comparator.comparing(candidate -> candidate.biome().identifier()));

        var points = StrathfallBiomePoints.read(registry);
        var lines = new ArrayList<String>();
        var table = build(candidates, points, moddedShare, rareShare, lines);

        TerraForged.LOG.info("Biomes of mods in this world: {} looked at ({} of the game's and TerraForged's own left as they are)", candidates.size(), own);
        for (var line : lines) {
            TerraForged.LOG.info(line);
        }
        return table;
    }

    private static boolean forced(Candidate candidate) {
        for (var name : StrathfallBiomeClassifier.ZONE_NAMES) {
            var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BIOME, TerraForged.location("habitat/" + name));
            if (candidate.is(tag)) return true;
        }
        return false;
    }

    /** The table for the given biomes of mods, with a line added to {@code lines} for each of them. */
    public static StrathfallBiomeTable build(List<Candidate> candidates, StrathfallBiomePoints points, float moddedShare,
                                             float rareShare, List<String> lines) {
        var classifier = new StrathfallBiomeClassifier(points);
        var verdicts = new ArrayList<Verdict>();
        var placements = new ArrayList<Placement>();

        for (var candidate : candidates) {
            String unfit = StrathfallBiomeClassifier.unfit(candidate);
            var verdict = unfit != null
                    ? new Verdict(candidate.biome(), List.of(), "", "", unfit)
                    : classifier.classify(candidate);
            verdicts.add(verdict);
            placements.addAll(verdict.placements());
        }

        var table = new StrathfallBiomeTable(placements, moddedShare, rareShare);

        lines.add(String.format(Locale.ROOT, "  modded biome share %.2f, rare biome frequency %.2f, layout read from %s; %d kinds of country in %d distinct mixes",
                moddedShare, rareShare, points.source(), table.kinds(), table.cells()));
        int placed = 0;
        for (var verdict : verdicts) {
            if (verdict.skipped() != null) continue;
            placed++;
            int kinds = table.kinds(verdict.biome());
            lines.add(String.format(Locale.ROOT, "  %-40s %s [by %s] -> %.1f%% of biome cells in the %d kinds of country it fits",
                    verdict.biome().identifier(), verdict.country(), verdict.by(), 100 * table.share(verdict.biome()), kinds)
                    + (kinds == 0 ? (moddedShare <= 0F ? " (modded biomes are turned off)" : " (NOT PLACED: nothing in the world matches)") : ""));
        }
        for (var verdict : verdicts) {
            if (verdict.skipped() == null) continue;
            lines.add(String.format(Locale.ROOT, "  %-40s left out: %s", verdict.biome().identifier(), verdict.skipped()));
        }
        lines.add(String.format(Locale.ROOT, "  %d placed, %d left out", placed, verdicts.size() - placed));
        return table;
    }
}
