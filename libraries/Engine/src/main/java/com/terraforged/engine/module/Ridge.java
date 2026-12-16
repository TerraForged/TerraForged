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

package com.terraforged.engine.module;

import com.terraforged.cereal.spec.Context;
import com.terraforged.cereal.spec.DataSpec;
import com.terraforged.cereal.value.DataObject;
import com.terraforged.cereal.value.DataValue;
import com.terraforged.noise.Module;
import com.terraforged.noise.util.NoiseUtil;
import com.terraforged.noise.util.Vec2f;

import java.util.Arrays;

public class Ridge {

    private final int seed;
    private final int octaves;
    private final float strength;
    private final float gridSize;
    private final float amplitude;
    private final float lacunarity;
    private final float distanceFallOff;
    private final Mode blendMode;

    public Ridge(int seed, float strength, float gridSize, Mode blendMode) {
        this(seed, 1, strength, gridSize, blendMode);
    }

    public Ridge(int seed, int octaves, float strength, float gridSize, Mode blendMode) {
        this(seed, octaves, strength, gridSize, 1F / (octaves + 1), 2.25F, 0.75F, blendMode);
    }

    public Ridge(int seed, int octaves, float strength, float gridSize, float amplitude, float lacunarity, float distanceFallOff, Mode blendMode) {
        this.seed = seed;
        this.octaves = octaves;
        this.strength = strength;
        this.gridSize = gridSize;
        this.amplitude = amplitude;
        this.lacunarity = lacunarity;
        this.distanceFallOff = distanceFallOff;
        this.blendMode = blendMode;
    }

    public Noise wrap(Module source) {
        return new Noise(this, source);
    }

    public float getValue(int seed, float x, float y, Module source) {
        return getValue(seed, x, y, source, new float[25]);
    }

    public float getValue(int seed, float x, float y, Module source, float[] cache) {
        float value = source.getValue(seed, x, y);
        float erosion = getErosionValue(x, y, source, cache);
        return NoiseUtil.lerp(erosion, value, blendMode.blend(value, erosion, strength));
    }

    public float getErosionValue(float x, float y, Module source, float[] cache) {
        float sum = 0F;
        float max = 0F;

        float gain = 1;
        float distance = gridSize;

        for (int i = 0; i < octaves; i++) {
            float value = getSingleErosionValue(x, y, distance, source, cache);

            value *= gain;
            sum += value;

            max += gain;
            gain *= amplitude;
            distance *= distanceFallOff;

            x *= lacunarity;
            y *= lacunarity;
        }

        return sum / max;
    }

    public float getSingleErosionValue(float x, float y, float gridSize, Module source, float[] cache) {
        Arrays.fill(cache, -1);

        int pix = NoiseUtil.floor(x / gridSize);
        int piy = NoiseUtil.floor(y / gridSize);

        float minHeight2 = Float.MAX_VALUE;
        for (int dy1 = -1; dy1 <= 1; dy1++) {
            for (int dx1 = -1; dx1 <= 1; dx1++) {
                int pax = pix + dx1;
                int pay = piy + dy1;
                Vec2f vec1 = NoiseUtil.cell(seed, pax, pay);

                float ax = (pax + vec1.x) * gridSize;
                float ay = (pay + vec1.y) * gridSize;

                float bx = ax;
                float by = ay;

                float lowestNeighbour = Float.MAX_VALUE;
                for (int dy2 = -1; dy2 <= 1; dy2++) {
                    for (int dx2 = -1; dx2 <= 1; dx2++) {
                        int pbx = pax + dx2;
                        int pby = pay + dy2;
                        Vec2f vec2 = pbx == pax && pby == pay ? vec1 : NoiseUtil.cell(seed, pbx, pby);

                        float candidateX = (pbx + vec2.x) * gridSize;
                        float candidateY = (pby + vec2.y) * gridSize;
                        float height = getNoiseValue(dx1 + dx2 ,dy1 + dy2, candidateX, candidateY, source, cache);

                        if (height < lowestNeighbour) {
                            lowestNeighbour = height;
                            bx = candidateX;
                            by = candidateY;
                        }
                    }
                }

                float height2 = sd(x, y, ax, ay, bx, by);
                if (height2 < minHeight2) {
                    minHeight2 = height2;
                }
            }
        }
        return NoiseUtil.clamp(sqrt(minHeight2) / gridSize, 0, 1);
    }

    private static float getNoiseValue(int dx, int dy, float px, float py, Module module, float[] cache) {
        int index = ((dy + 2) * 5) + (dx + 2);
        float value = cache[index];
        if (value == -1) {
            value = module.getValue(0, px, py);
            cache[index] = value;
        }
        return value;
    }

    private static float sd(float px, float py, float ax, float ay, float bx, float by) {
        float padx = px - ax;
        float pady = py - ay;

        float badx = bx - ax;
        float bady = by - ay;

        float paba = padx * badx + pady * bady;
        float baba = badx * badx + bady * bady;
        float h = NoiseUtil.clamp(paba / baba, 0, 1);

        return len2(padx, pady, badx * h, bady * h);
    }

    private static float len2(float x1, float y1, float x2, float y2) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        return (dx * dx + dy * dy);
    }

    private static float sqrt(float value) {
        return (float) Math.sqrt(value);
    }

    public static class Noise implements Module {

        private final Ridge ridge;
        private final Module source;
        private final ThreadLocal<float[]> cache = ThreadLocal.withInitial(() -> new float[25]);

        private Noise(Ridge ridge, Module source) {
            this.ridge = ridge;
            this.source = source;
        }

        @Override
        public String getSpecName() {
            return "Valley";
        }

        @Override
        public float getValue(int seed, float x, float y) {
            return ridge.getValue(seed, x, y, source, cache.get());
        }
    }

    public enum Mode {
        CONSTANT {
            @Override
            public float blend(float value, float erosion, float strength) {
                return 1 - strength;
            }
        },
        INPUT_LINEAR {
            @Override
            public float blend(float value, float erosion, float strength) {
                return 1 - (strength * value);
            }
        },
        OUTPUT_LINEAR {
            @Override
            public float blend(float value, float erosion, float strength) {
                return 1 - (strength * erosion);
            }
        },
        ;

        public abstract float blend(float value, float erosion, float strength);
    }

    public static DataSpec<?> spec() {
        return DataSpec.builder("Valley", Ridge.Noise.class, Ridge::create)
                .add("seed", 1337, f -> f.ridge.seed)
                .add("octaves", 1, f -> f.ridge.octaves)
                .add("strength", 1, f -> f.ridge.strength)
                .add("grid_size", 100, f -> f.ridge.gridSize)
                .add("amplitude", 0.5F, f -> f.ridge.amplitude)
                .add("lacunarity", 2.25F, f -> f.ridge.lacunarity)
                .add("fall_off", 0.75F, f -> f.ridge.distanceFallOff)
                .add("blend", Mode.CONSTANT, f -> f.ridge.blendMode)
                .addObj("source", f -> f.source)
                .build();
    }

    private static Ridge.Noise create(DataObject data, DataSpec<Ridge.Noise> spec, Context context) {
        Ridge ridge = new Ridge(
                spec.get("seed", data, DataValue::asInt),
                spec.get("octaves", data, DataValue::asInt),
                spec.get("strength", data, DataValue::asFloat),
                spec.get("grid_size", data, DataValue::asFloat),
                spec.get("amplitude", data, DataValue::asFloat),
                spec.get("lacunarity", data, DataValue::asFloat),
                spec.get("fall_off", data, DataValue::asFloat),
                spec.getEnum("blend", data, Mode.class)
        );
        Module source = spec.get("source", data, Module.class);
        return ridge.wrap(source);
    }
}
