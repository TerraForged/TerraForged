package com.terraforged.mod.worldgen.biome;

import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.ChunkPlan.Habitat;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

import java.util.*;

/**
 * Every biome a simulated world can have, worked out once for each kind of country so that naming the biome of a
 * column is one look in an array.
 *
 * <p>A kind of country is a zone (one of the simulation's habitats, or the sea, the deep sea or a river), the
 * landform and stoniness of the ground, and a band each of temperature, moisture and height. For each kind the table
 * holds the biomes that may stand there and the share of biome cells each takes; the share a column's cell drew
 * picks one. The shares of TerraForged's own rules are those of {@link StrathfallBiomes#pick}, read off at the
 * middle of every band, whose edges lie on every number those rules test. So a world with no biomes of mods comes
 * out as the rules alone would make it.
 *
 * <p>The biomes of mods are {@link Placement}s laid over that. A cell keeps a rare tier of fixed size, which all its
 * rare biomes share however many there are, and the rest is common country, split between the biomes of the rules
 * and those of mods.
 */
public final class StrathfallBiomeTable {
    public static final int ZONE_SEA = Habitat.VALUES.length;
    public static final int ZONE_DEEP_SEA = ZONE_SEA + 1;
    public static final int ZONE_RIVER = ZONE_SEA + 2;
    public static final int ZONES = ZONE_SEA + 3;

    /** Ground of no special form, marsh and badland, each either stony or not. */
    public static final int SUBS = 6;
    public static final int SUB_MARSH = 2;
    public static final int SUB_BADLAND = 4;
    public static final int SUB_STONY = 1;

    /** The share of a cell's biome cells that its rare biomes take, where the player has not said otherwise. */
    public static final float RARE_SHARE = 0.05F;
    private static final float MOST_RARE = 0.5F;

    private static final Edges TEMPERATURE = temperatureEdges();
    private static final Edges MOISTURE = new Edges(
            new float[]{0.1F, 0.2F, 0.3F, 0.4F, 0.5F, 0.55F, 0.6F, 0.7F, 0.75F, 0.8F, 0.85F, 0.9F, 1.0F},
            // The rules ask "less than" of 0.4 and 0.5 and "more than" of the rest.
            new boolean[]{true, true, true, false, false, true, true, true, true, true, true, true, true});
    private static final Edges HEIGHT = new Edges(
            new float[]{0.2F, 0.22F, 0.3F, 0.5F}, new boolean[]{true, true, true, false});
    private static final Edges CHOICE = new Edges(
            new float[]{0.5F, 0.6F, 0.62F, 0.7F, 0.72F, 0.75F, 0.8F, 0.88F, 0.93F, 0.94F, 0.96F},
            new boolean[]{false, false, false, false, false, false, false, false, true, true, true});

    /** The biomes of the rules that are scarce by design, which share the rare tier with the scarce biomes of mods. */
    private static final Set<ResourceKey<Biome>> RARE_RULES = Set.of(
            net.minecraft.world.level.biome.Biomes.ICE_SPIKES,
            net.minecraft.world.level.biome.Biomes.SUNFLOWER_PLAINS,
            net.minecraft.world.level.biome.Biomes.FLOWER_FOREST);

    /**
     * The numbers that part a measure into bands. A value on an edge falls in the band below where the rules ask
     * whether it is more than the edge, and in the band above where they ask whether it is less.
     */
    private record Edges(float[] at, boolean[] below) {
        int bands() {
            return at.length + 1;
        }

        int band(float value) {
            int low = 0, high = at.length;
            while (low < high) {
                int mid = (low + high) >>> 1;
                if (value < at[mid] || (value == at[mid] && below[mid])) high = mid;
                else low = mid + 1;
            }
            return low;
        }

        float middle(int band) {
            if (band == 0) return at[0] - 1F;
            if (band == at.length) return at[at.length - 1] + 1F;
            return (at[band - 1] + at[band]) * 0.5F;
        }
    }

    private static Edges temperatureEdges() {
        var at = new float[47];
        var below = new boolean[at.length];
        for (int i = 0; i < at.length; i++) {
            at[i] = i - 12;
            // The rules ask "more than" of 19 and 21 degrees alone.
            below[i] = at[i] == 19F || at[i] == 21F;
        }
        return new Edges(at, below);
    }

    /**
     * Where one biome of a mod may stand: in the zones and on the ground of the masks, between the bounds.
     *
     * @param zones  a bit for each zone
     * @param subs   a bit for each kind of ground
     * @param rare   whether it takes its share from the rare tier
     * @param weight its share against its fellows of the same tier, where one is the usual
     */
    public record Placement(ResourceKey<Biome> biome, int zones, int subs, float minTemperature, float maxTemperature,
                            float minMoisture, float maxMoisture, float minHeight, float maxHeight, boolean rare,
                            float weight) {
        boolean holds(int zone, int sub, float temperature, float moisture, float height) {
            return (zones & (1 << zone)) != 0 && (subs & (1 << sub)) != 0
                    && temperature >= minTemperature && temperature <= maxTemperature
                    && moisture >= minMoisture && moisture <= maxMoisture
                    && height >= minHeight && height <= maxHeight;
        }

        Placement scaled(double by) {
            return new Placement(biome, zones, subs, minTemperature, maxTemperature, minMoisture, maxMoisture, minHeight,
                    maxHeight, rare, (float) (weight * by));
        }
    }

    /** One kind of country: its biomes, by their numbers, and the share of the draw below which each is taken. */
    private record Cell(float[] upTo, boolean[] below, int[] biome) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Cell cell && Arrays.equals(upTo, cell.upTo) && Arrays.equals(below, cell.below)
                    && Arrays.equals(biome, cell.biome);
        }

        @Override
        public int hashCode() {
            return 31 * (31 * Arrays.hashCode(upTo) + Arrays.hashCode(below)) + Arrays.hashCode(biome);
        }
    }

    private final List<ResourceKey<Biome>> biomes = new ArrayList<>();
    private final Map<ResourceKey<Biome>, Integer> numbers = new HashMap<>();
    private final Cell[] cells;
    private final int[] index;
    private final int temperatureBands = TEMPERATURE.bands();
    private final int moistureBands = MOISTURE.bands();
    private final int heightBands = HEIGHT.bands();
    /** For each biome, the sum over the kinds of country it stands in of its share there, and the count of them. */
    private final double[] shareSum;
    private final int[] kinds;

    /** The table of the rules alone. */
    public StrathfallBiomeTable() {
        this(List.of(), 0F, RARE_SHARE);
    }

    /**
     * @param placements  the biomes of mods
     * @param moddedShare how the common country is split: nothing leaves it to the rules, a half gives every biome
     *                    of a mod the weight of one of the rules, and one gives it to mods wherever they have a biome
     * @param rareShare   the share of biome cells the rare tier takes
     */
    public StrathfallBiomeTable(List<Placement> placements, float moddedShare, float rareShare) {
        var sorted = new ArrayList<>(moddedShare > 0F ? placements : List.<Placement>of());
        sorted.sort(Comparator.comparing(placement -> placement.biome().identifier()));

        var unique = new LinkedHashMap<Cell, Integer>();
        index = new int[ZONES * SUBS * temperatureBands * moistureBands * heightBands];
        var shares = new HashMap<Integer, double[]>();
        var here = new ArrayList<Placement>();
        var rule = new ArrayList<ResourceKey<Biome>>();

        int at = 0;
        for (int zone = 0; zone < ZONES; zone++) {
            for (int sub = 0; sub < SUBS; sub++) {
                for (int t = 0; t < temperatureBands; t++) {
                    float temperature = TEMPERATURE.middle(t);
                    for (int m = 0; m < moistureBands; m++) {
                        float moisture = MOISTURE.middle(m);
                        for (int h = 0; h < heightBands; h++, at++) {
                            float height = HEIGHT.middle(h);

                            rule.clear();
                            for (int c = 0; c < CHOICE.bands(); c++) {
                                rule.add(rule(zone, sub, temperature, moisture, height, CHOICE.middle(c)));
                            }

                            here.clear();
                            for (var placement : sorted) {
                                if (placement.holds(zone, sub, temperature, moisture, height)) here.add(placement);
                            }

                            var cell = cell(rule, here, moddedShare, rareShare);
                            Integer number = unique.get(cell);
                            if (number == null) {
                                number = unique.size();
                                unique.put(cell, number);
                            }
                            index[at] = number;

                            float from = 0F;
                            for (int i = 0; i < cell.biome.length; i++) {
                                var sum = shares.computeIfAbsent(cell.biome[i], key -> new double[2]);
                                sum[0] += cell.upTo[i] - from;
                                sum[1]++;
                                from = cell.upTo[i];
                            }
                        }
                    }
                }
            }
        }

        cells = unique.keySet().toArray(Cell[]::new);
        shareSum = new double[biomes.size()];
        kinds = new int[biomes.size()];
        for (var entry : shares.entrySet()) {
            shareSum[entry.getKey()] = entry.getValue()[0];
            kinds[entry.getKey()] = (int) entry.getValue()[1];
        }
    }

    /** The biome the rules alone give a kind of country. */
    private static ResourceKey<Biome> rule(int zone, int sub, float temperature, float moisture, float height, float choice) {
        boolean sea = zone == ZONE_SEA || zone == ZONE_DEEP_SEA;
        var habitat = zone < ZONE_SEA ? Habitat.VALUES[zone] : zone == ZONE_RIVER ? Habitat.PLAINS : Habitat.OCEAN;
        byte form = (sub & SUB_MARSH) != 0 ? ChunkPlan.FORM_MARSH : (sub & SUB_BADLAND) != 0 ? ChunkPlan.FORM_BADLAND : ChunkPlan.FORM_NONE;
        return StrathfallBiomes.pick(habitat, temperature, moisture, form, height, zone == ZONE_RIVER || sea, sea,
                zone == ZONE_DEEP_SEA, (sub & SUB_STONY) != 0, choice);
    }

    private int number(ResourceKey<Biome> biome) {
        return numbers.computeIfAbsent(biome, key -> {
            biomes.add(key);
            return biomes.size() - 1;
        });
    }

    /**
     * One kind of country, from the biome the rules give each band of the draw and the placements that hold there.
     */
    private Cell cell(List<ResourceKey<Biome>> rule, List<Placement> here, float moddedShare, float rareShare) {
        float rareScale = rareShare / RARE_SHARE;

        boolean ruleRare = false;
        for (var biome : rule) {
            ruleRare |= RARE_RULES.contains(biome);
        }

        if (here.isEmpty() && (rareScale == 1F || !ruleRare)) {
            // The rules as they stand, edges and all.
            var upTo = new float[rule.size()];
            var below = new boolean[rule.size()];
            var biome = new int[rule.size()];
            int count = 0;
            for (int c = 0; c < rule.size(); c++) {
                if (c + 1 < rule.size() && rule.get(c + 1) == rule.get(c)) continue;
                upTo[count] = c + 1 < rule.size() ? CHOICE.at[c] : 1F;
                below[count] = c + 1 < rule.size() && CHOICE.below[c];
                biome[count++] = number(rule.get(c));
            }
            return new Cell(Arrays.copyOf(upTo, count), Arrays.copyOf(below, count), Arrays.copyOf(biome, count));
        }

        // The rules' biomes and the share of the draw each has, in the order they come.
        var ruleShare = new LinkedHashMap<ResourceKey<Biome>, Float>();
        for (int c = 0; c < rule.size(); c++) {
            float from = c == 0 ? 0F : CHOICE.at[c - 1];
            float to = c + 1 < rule.size() ? CHOICE.at[c] : 1F;
            ruleShare.merge(rule.get(c), to - from, Float::sum);
        }

        float ruleRareShare = 0F, moddedCommon = 0F, moddedRare = 0F;
        int ruleCommon = 0;
        for (var entry : ruleShare.entrySet()) {
            if (RARE_RULES.contains(entry.getKey())) ruleRareShare += entry.getValue();
            else ruleCommon++;
        }
        for (var placement : here) {
            if (placement.rare()) moddedRare += placement.weight();
            else moddedCommon += placement.weight();
        }

        // The rare tier is as large as the rules made it, or the usual size where only mods have rare biomes here.
        float rare = moddedRare > 0F ? Math.max(ruleRareShare, RARE_SHARE) : ruleRareShare;
        rare = Math.min(MOST_RARE, rare * rareScale);
        float rareWeight = ruleRareShare / RARE_SHARE + moddedRare;

        float modded = 0F;
        if (moddedCommon > 0F) {
            float mods = moddedShare * moddedCommon, rules = (1F - moddedShare) * ruleCommon;
            modded = mods / (mods + rules);
        }
        float ruleCommonShare = 1F - ruleRareShare;

        var upTo = new float[ruleShare.size() + here.size()];
        var biome = new int[upTo.length];
        int count = 0;
        float sum = 0F;

        for (var entry : ruleShare.entrySet()) {
            if (RARE_RULES.contains(entry.getKey())) continue;
            float share = (1F - rare) * (1F - modded) * entry.getValue() / ruleCommonShare;
            if (share <= 0F) continue;
            upTo[count] = sum += share;
            biome[count++] = number(entry.getKey());
        }
        for (var placement : here) {
            if (placement.rare() || modded <= 0F) continue;
            upTo[count] = sum += (1F - rare) * modded * placement.weight() / moddedCommon;
            biome[count++] = number(placement.biome());
        }
        for (var placement : here) {
            if (!placement.rare() || rare <= 0F) continue;
            upTo[count] = sum += rare * placement.weight() / rareWeight;
            biome[count++] = number(placement.biome());
        }
        for (var entry : ruleShare.entrySet()) {
            if (!RARE_RULES.contains(entry.getKey()) || rare <= 0F) continue;
            upTo[count] = sum += rare * (entry.getValue() / RARE_SHARE) / rareWeight;
            biome[count++] = number(entry.getKey());
        }

        // The last takes whatever rounding left over, so that every draw finds a biome.
        upTo[count - 1] = 1F;
        return new Cell(Arrays.copyOf(upTo, count), new boolean[count], Arrays.copyOf(biome, count));
    }

    /** The zone of a column: the sea or a river where its water is one, and its habitat otherwise. */
    public static int zone(Habitat habitat, boolean water, boolean sea, boolean deep) {
        if (sea) return deep ? ZONE_DEEP_SEA : ZONE_SEA;
        return water && habitat != Habitat.SWAMP ? ZONE_RIVER : habitat.ordinal();
    }

    public static int sub(byte form, boolean stony) {
        return (form == ChunkPlan.FORM_MARSH ? SUB_MARSH : form == ChunkPlan.FORM_BADLAND ? SUB_BADLAND : 0) | (stony ? SUB_STONY : 0);
    }

    /** The number of the biome of a kind of country, for {@link #biomes()}. */
    public int pick(int zone, int sub, float temperature, float moisture, float height, float choice) {
        int at = (((zone * SUBS + sub) * temperatureBands + TEMPERATURE.band(temperature)) * moistureBands
                + MOISTURE.band(moisture)) * heightBands + HEIGHT.band(height);
        var cell = cells[index[at]];
        var upTo = cell.upTo;
        int last = upTo.length - 1;
        for (int i = 0; i < last; i++) {
            if (choice < upTo[i] || (choice == upTo[i] && cell.below[i])) return cell.biome[i];
        }
        return cell.biome[last];
    }

    /** Every biome the table can name, by number. */
    public List<ResourceKey<Biome>> biomes() {
        return biomes;
    }

    public boolean has(ResourceKey<Biome> biome) {
        return numbers.containsKey(biome);
    }

    /** The kinds of country a biome stands in, out of {@link #kinds()}. */
    public int kinds(ResourceKey<Biome> biome) {
        Integer number = numbers.get(biome);
        return number == null ? 0 : kinds[number];
    }

    /** The share of biome cells a biome takes in the kinds of country it stands in, taken together. */
    public double share(ResourceKey<Biome> biome) {
        Integer number = numbers.get(biome);
        return number == null || kinds[number] == 0 ? 0 : shareSum[number] / kinds[number];
    }

    public int kinds() {
        return index.length;
    }

    public int cells() {
        return cells.length;
    }
}
