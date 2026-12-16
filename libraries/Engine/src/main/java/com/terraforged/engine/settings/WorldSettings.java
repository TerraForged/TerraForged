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

package com.terraforged.engine.settings;

import com.terraforged.engine.serialization.annotation.Comment;
import com.terraforged.engine.serialization.annotation.Limit;
import com.terraforged.engine.serialization.annotation.Range;
import com.terraforged.engine.serialization.annotation.Restricted;
import com.terraforged.engine.serialization.annotation.Serializable;
import com.terraforged.engine.serialization.annotation.legacy.LegacyFloat;
import com.terraforged.engine.world.continent.ContinentType;
import com.terraforged.engine.world.continent.SpawnType;
import com.terraforged.engine.world.heightmap.Heightmap;
import com.terraforged.noise.func.DistanceFunc;

@Serializable
public class WorldSettings {

    public static final int DEFAULT_CONTINENT_SCALE = 3000;

    public transient long seed = 0L;

    public Continent continent = new Continent();

    public ControlPoints controlPoints = new ControlPoints();

    public Properties properties = new Properties();

    @Serializable
    public static class Continent {

        @Comment("Controls the continent generator type")
        public ContinentType continentType = ContinentType.MULTI_IMPROVED;

        @Restricted(name = "continentType", value = {"MULTI", "SINGLE"})
        @Comment({
                "Controls how continent shapes are calculated.",
                "You may also need to adjust the transition points to ensure beaches etc still form."
        })
        public DistanceFunc continentShape = DistanceFunc.EUCLIDEAN;

        @Range(min = 100, max = 10000)
        @Comment({
                "Controls the size of continents.",
                "You may also need to adjust the transition points to ensure beaches etc still form."
        })
        public int continentScale = DEFAULT_CONTINENT_SCALE;

        @LegacyFloat(0.7F)
        @Range(min = 0.5F, max = 1.0F)
        @Comment("Controls how much continent centers are offset from the underlying noise grid.")
        public float continentJitter = 0.7F;

        @Range(min = 0.0F, max = 1.0F)
        @Restricted(name = "continentType", value = "MULTI_IMPROVED")
        @Comment("Reduces the number of continents to create more vast oceans.")
        public float continentSkipping = 0.25F;

        @Range(min = 0.0F, max = 0.75F)
        @Restricted(name = "continentType", value = "MULTI_IMPROVED")
        @Comment("Increases the variance of continent sizes.")
        public float continentSizeVariance = 0.25F;

        @Range(min = 1, max = 5)
        @Restricted(name = "continentType", value = "MULTI_IMPROVED")
        @Comment("The number of octaves of noise used to distort the continent.")
        public int continentNoiseOctaves = 5;

        @Range(min = 0.0F, max = 0.5F)
        @Restricted(name = "continentType", value = "MULTI_IMPROVED")
        @Comment("The contribution strength of each noise octave.")
        public float continentNoiseGain = 0.26F;

        @Range(min = 1.0F, max = 10.0F)
        @Restricted(name = "continentType", value = "MULTI_IMPROVED")
        @Comment("The frequency multiplier for each noise octave.")
        public float continentNoiseLacunarity = 4.33F;
    }

    @Serializable
    public static class ControlPoints {

        @Range(min = 0F, max = 1F)
        @Limit(upper = "shallowOcean")
        @Comment({
                "Controls the point above which deep oceans transition into shallow oceans.",
                "The greater the gap to the shallow ocean slider, the more gradual the transition."
        })
        public float deepOcean = Heightmap.DEEP_OCEAN_VALUE;

        @Range(min = 0F, max = 1F)
        @Limit(lower = "deepOcean", upper = "beach")
        @Comment({
                "Controls the point above which shallow oceans transition into coastal terrain.",
                "The greater the gap to the coast slider, the more gradual the transition."
        })
        public float shallowOcean = Heightmap.SHALLOW_OCEAN_VALUE;

        @Range(min = 0F, max = 1F)
        @Limit(lower = "shallowOcean", upper = "coast")
        @Comment("Controls how much of the coastal terrain is assigned to beach biomes.")
        public float beach = Heightmap.BEACH_VALUE;

        @Range(min = 0F, max = 1F)
        @Limit(lower = "beach", upper = "inland")
        @Comment({
                "Controls the size of coastal regions and is also the point below",
                "which inland terrain transitions into oceans. Certain biomes such",
                "as Mushroom Fields only generate in coastal areas."
        })
        public float coast = Heightmap.COAST_VALUE;

        @Range(min = 0F, max = 1F)
        @Limit(lower = "coast")
        @Comment("Controls the overall transition from ocean to inland terrain.")
        public float inland = Heightmap.INLAND_VALUE;
    }

    @Serializable
    public static class Properties {

        @Comment("Set whether spawn should be close to x=0,z=0 or the centre of the nearest continent")
        public SpawnType spawnType = SpawnType.CONTINENT_CENTER;

        @Range(min = 0, max = 256)
        @Comment("Controls the world height")
        public int worldHeight = 256;

        @Range(min = 0, max = 255)
        @Comment("Controls the sea level")
        public int seaLevel = 63;
    }
}
