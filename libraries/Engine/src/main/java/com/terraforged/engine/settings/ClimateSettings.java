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
import com.terraforged.engine.serialization.annotation.Rand;
import com.terraforged.engine.serialization.annotation.Range;
import com.terraforged.engine.serialization.annotation.Serializable;
import com.terraforged.noise.Module;
import com.terraforged.noise.Source;
import com.terraforged.noise.util.NoiseUtil;

@Serializable
public class ClimateSettings {

    public RangeValue temperature = new RangeValue(6, 2, 0, 0.98F, 0.05F);

    public RangeValue moisture = new RangeValue(6, 1, 0.00F, 1F, 0F);

    public BiomeShape biomeShape = new BiomeShape();

    public BiomeNoise biomeEdgeShape = new BiomeNoise();

    @Serializable
    public static class RangeValue {

        @Rand
        @Comment("A seed offset used to randomise climate distribution")
        public int seedOffset = 0;

        @Range(min = 1, max = 20)
        @Comment("The horizontal scale")
        public int scale = 7;

        @Range(min = 1, max = 10)
        @Comment("How quickly values transition from an extremity")
        public int falloff = 2;

        @Range(min = 0F, max = 1F)
        @Comment("The lower limit of the range")
        public float min;

        @Range(min = 0F, max = 1F)
        @Comment("The upper limit of the range")
        public float max;

        @Range(min = -1F, max = 1F)
        @Comment("The bias towards either end of the range")
        public float bias = -0.1F;

        public RangeValue() {
            this(1, 0, 1, 0);
        }

        public RangeValue(int falloff, float min, float max, float bias) {
            this(7, falloff, min, max, bias);
        }

        public RangeValue(int scale, int falloff, float min, float max, float bias) {
            this.min = min;
            this.max = max;
            this.bias = bias;
            this.scale = scale;
            this.falloff = falloff;
        }

        public float getMin() {
            return NoiseUtil.clamp(Math.min(min, max), 0, 1);
        }

        public float getMax() {
            return NoiseUtil.clamp(Math.max(min, max), getMin(), 1);
        }

        public float getBias() {
            return NoiseUtil.clamp(bias, -1, 1);
        }

        public Module apply(Module module) {
            float min = getMin();
            float max = getMax();
            float bias = getBias() / 2F;
            return module.bias(bias).clamp(min, max);
        }
    }

    @Serializable
    public static class BiomeShape {

        public static final int DEFAULT_BIOME_SIZE = 225;

        @Range(min = 50, max = 2000)
        @Comment("Controls the size of individual biomes")
        public int biomeSize = DEFAULT_BIOME_SIZE;

        @Range(min = 1, max = 20)
        @Comment("Macro noise is used to group large areas of biomes into a single type (such as deserts)")
        public int macroNoiseSize = 8;

        @Range(min = 1, max = 500)
        @Comment("Controls the scale of shape distortion for biomes")
        public int biomeWarpScale = 150;

        @Range(min = 1, max = 500)
        @Comment("Controls the strength of shape distortion for biomes")
        public int biomeWarpStrength = 80;
    }

    @Serializable
    public static class BiomeNoise {

        @Comment("The noise type")
        public Source type = Source.SIMPLEX;

        @Range(min = 1, max = 500)
        @Comment("Controls the scale of the noise")
        public int scale = 24;

        @Range(min = 1, max = 5)
        @Comment("Controls the number of noise octaves")
        public int octaves = 2;

        @Range(min = 0F, max = 5.5F)
        @Comment("Controls the gain subsequent noise octaves")
        public float gain = 0.5F;

        @Range(min = 0F, max = 10.5F)
        @Comment("Controls the lacunarity of subsequent noise octaves")
        public float lacunarity = 2.65F;

        @Range(min = 1, max = 500)
        @Comment("Controls the strength of the noise")
        public int strength = 14;

        public Module build(int seed) {
            return Source.build(seed, scale, octaves).gain(gain).lacunarity(lacunarity).build(type).bias(-0.5);
        }
    }
}
