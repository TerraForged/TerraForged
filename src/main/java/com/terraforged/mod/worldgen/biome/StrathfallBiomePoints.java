package com.terraforged.mod.worldgen.biome;

import com.mojang.datafixers.util.Pair;
import com.terraforged.mod.TerraForged;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * What the game's own way of laying out biomes says of each: the reach of temperature, humidity, continentalness,
 * erosion and weirdness its maker gave it. A simulated world lays its biomes out otherwise, but these still tell
 * how warm and wet a biome was meant to be, whether it belongs on high ground, and how much of the world it was
 * meant to cover. A biome given a small reach on the side of weirdness that holds the odd forms of others was
 * meant to be rare.
 *
 * <p>They are read from the game's overworld layout, which is always there, and from TerraBlender's regions where
 * that mod is installed. A biome neither knows is placed by its tags and its own climate alone.
 */
public final class StrathfallBiomePoints {
    /** One biome's reach. The measures run from -1 to 1 as the game has them. */
    public static final class Reach {
        public float minTemperature = 2, maxTemperature = -2;
        public float minHumidity = 2, maxHumidity = -2;
        public float minContinentalness = 2, maxContinentalness = -2;
        public float minErosion = 2, maxErosion = -2;
        public float minWeirdness = 2, maxWeirdness = -2;
        public float minDepth = 2;
        /** The share of a layout that is the biome's; of those that hold it, on the whole, where there are several. */
        public double volume;

        /**
         * How much of the climates and weirdness the biome fills on the kind of land it is put on. The land itself,
         * how far inland and how worn, is left out: a beach is a thin strip of the world and common all the same.
         */
        public double fill() {
            double land = Math.max(0.01, maxContinentalness - minContinentalness) / 2.0 * Math.max(0.01, maxErosion - minErosion) / 2.0;
            return volume / land;
        }

        /**
         * Whether it is only ever placed where weirdness is not below nothing. The game keeps the odd forms of its
         * biomes there, sunflower plains for plains and ice spikes for snowy plains, and mods follow it.
         */
        public boolean oddForm() {
            return minWeirdness >= -0.06F;
        }

        public boolean underground() {
            return minDepth > 0.1F;
        }

        void add(Climate.ParameterPoint point, double weight) {
            minTemperature = Math.min(minTemperature, low(point.temperature()));
            maxTemperature = Math.max(maxTemperature, high(point.temperature()));
            minHumidity = Math.min(minHumidity, low(point.humidity()));
            maxHumidity = Math.max(maxHumidity, high(point.humidity()));
            minContinentalness = Math.min(minContinentalness, low(point.continentalness()));
            maxContinentalness = Math.max(maxContinentalness, high(point.continentalness()));
            minErosion = Math.min(minErosion, low(point.erosion()));
            maxErosion = Math.max(maxErosion, high(point.erosion()));
            minWeirdness = Math.min(minWeirdness, low(point.weirdness()));
            maxWeirdness = Math.max(maxWeirdness, high(point.weirdness()));
            minDepth = Math.min(minDepth, low(point.depth()));
            volume += weight * span(point.temperature()) * span(point.humidity()) * span(point.continentalness())
                    * span(point.erosion()) * span(point.weirdness());
        }

        private static float low(Climate.Parameter parameter) {
            return Climate.unquantizeCoord(parameter.min());
        }

        private static float high(Climate.Parameter parameter) {
            return Climate.unquantizeCoord(parameter.max());
        }

        /** The width of a reach as a share of the whole measure; a single value still counts for a little. */
        private static double span(Climate.Parameter parameter) {
            return Math.max(0.01, Math.min(2.0, high(parameter) - low(parameter))) / 2.0;
        }
    }

    private static final String TERRABLENDER_PLACEHOLDER = "terrablender:deferred_placeholder";

    private final Map<ResourceKey<Biome>, Reach> reaches = new HashMap<>();
    private final Map<ResourceKey<Biome>, Double> regionWeights = new HashMap<>();
    private final String source;
    private final double usual;

    private StrathfallBiomePoints(String source, Map<ResourceKey<Biome>, Reach> reaches, Map<ResourceKey<Biome>, Double> regionWeights) {
        this.source = source;
        this.reaches.putAll(reaches);
        this.regionWeights.putAll(regionWeights);

        var volumes = new ArrayList<Double>();
        for (var reach : reaches.values()) {
            if (!reach.underground()) volumes.add(reach.fill());
        }
        volumes.sort(null);
        this.usual = volumes.isEmpty() ? 0 : volumes.get(volumes.size() / 2);
    }

    /** Where the reaches were read from, for the report. */
    public String source() {
        return source;
    }

    public Reach get(ResourceKey<Biome> biome) {
        return reaches.get(biome);
    }

    /** The weights of the TerraBlender regions that hold a biome, added up, or null where none does. */
    public Double regionWeight(ResourceKey<Biome> biome) {
        return regionWeights.get(biome);
    }

    public Map<ResourceKey<Biome>, Reach> all() {
        return reaches;
    }

    /** How much of the layout a biome has against the usual biome, where one is as much. */
    public double share(Reach reach) {
        return usual > 0 ? reach.fill() / usual : 1;
    }

    /**
     * Whether a biome's maker meant it to be rare: it is an odd form by weirdness that fills under half the
     * climates the usual biome does, or it fills next to none at all. Of the game's own biomes this names sunflower
     * plains, ice spikes, cherry grove, bamboo and sparse jungle and the old growth birch and pine forests.
     */
    public boolean rare(Reach reach) {
        double share = share(reach);
        return share < 0.05 || (share < 0.5 && reach.oddForm() && reach.maxWeirdness > 0.1F);
    }

    /** The reaches of the game's own overworld layout and, where it is installed, of TerraBlender's regions. */
    public static StrathfallBiomePoints read(Registry<Biome> biomes) {
        var regions = terraBlender(biomes);
        if (regions != null) return regions;

        return vanilla();
    }

    /** The reaches of the game's own overworld layout, with whatever mods have added to it. */
    public static StrathfallBiomePoints vanilla() {
        var reaches = new HashMap<ResourceKey<Biome>, Reach>();
        try {
            var list = MultiNoiseBiomeSourceParameterList.knownPresets().get(MultiNoiseBiomeSourceParameterList.Preset.OVERWORLD);
            if (list != null) {
                for (var pair : list.values()) {
                    reaches.computeIfAbsent(pair.getSecond(), key -> new Reach()).add(pair.getFirst(), 1.0);
                }
            }
        } catch (Throwable t) {
            TerraForged.LOG.warn("Could not read the game's overworld biome layout: {}", t.toString());
        }
        return new StrathfallBiomePoints("the game's overworld layout", reaches, Map.of());
    }

    /**
     * The reaches and weights of TerraBlender's overworld regions, or nothing where the mod is not installed or does
     * not answer as expected. It is asked by name so that nothing here needs it.
     *
     * <p>A reach says what a biome fills within the regions that hold it, whatever they weigh, so that a biome of a
     * light region is not taken for one of a small climate.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static StrathfallBiomePoints terraBlender(Registry<Biome> biomes) {
        try {
            Class<?> regionType = Class.forName("terrablender.api.RegionType");
            Class<?> regionsClass = Class.forName("terrablender.api.Regions");
            Class<?> regionClass = Class.forName("terrablender.api.Region");

            Object overworld = Enum.valueOf((Class<Enum>) regionType, "OVERWORLD");
            var regions = (List<Object>) regionsClass.getMethod("get", regionType).invoke(null, overworld);
            if (regions == null || regions.isEmpty()) return null;

            var weight = regionClass.getMethod("getWeight");
            var add = regionClass.getMethod("addBiomes", Registry.class, Consumer.class);

            var reaches = new HashMap<ResourceKey<Biome>, Reach>();
            var weights = new HashMap<ResourceKey<Biome>, Double>();
            for (Object region : regions) {
                double regionWeight = Math.max(0, ((Number) weight.invoke(region)).doubleValue());
                var held = new HashSet<ResourceKey<Biome>>();
                Consumer<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> mapper = pair -> {
                    var biome = pair.getSecond();
                    if (biome.identifier().toString().equals(TERRABLENDER_PLACEHOLDER)) return;

                    held.add(biome);
                    if (regionWeight > 0) reaches.computeIfAbsent(biome, key -> new Reach()).add(pair.getFirst(), regionWeight);
                };
                add.invoke(region, biomes, mapper);
                for (var biome : held) {
                    weights.merge(biome, regionWeight, Double::sum);
                }
            }
            if (reaches.isEmpty()) return null;
            reaches.forEach((biome, reach) -> reach.volume /= weights.get(biome));

            return new StrathfallBiomePoints("TerraBlender's " + regions.size() + " overworld regions", reaches, weights);
        } catch (ClassNotFoundException e) {
            return null;
        } catch (Throwable t) {
            TerraForged.LOG.warn("TerraBlender is installed but its regions could not be read, so biomes are placed without them: {}", t.toString());
            return null;
        }
    }
}
