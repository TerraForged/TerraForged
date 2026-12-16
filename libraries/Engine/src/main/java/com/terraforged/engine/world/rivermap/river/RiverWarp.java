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

package com.terraforged.engine.world.rivermap.river;

import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.noise.util.Noise;
import com.terraforged.noise.util.NoiseUtil;

import java.util.Random;

public class RiverWarp {

    public static final RiverWarp NONE = new RiverWarp(0, 0, 0, 0, 0);

    private static final float WIGGLE_MIN = 2F;
    private static final float WIGGLE_MAX = 45F;
    private static final float WIGGLE_DIST = 25F;
    private static final float WIGGLE_FADE = 0.075F;
    private static final float WIGGLE_FREQUENCY = 8F;
    private static final float LEN_FACTOR_INV = 1F / 2500F;

    private final int seed;
    private final float lower;
    private final float upper;
    private final float lowerRange;
    private final float upperRange;
    private final float frequency;
    private final float scale;

    public RiverWarp(int seed, float lower, float upper, float frequency, float scale) {
        this.seed = seed;
        this.frequency = frequency;
        this.scale = scale;
        this.lower = lower;
        this.upper = upper;
        this.lowerRange = 1F / lower;
        this.upperRange = 1F / (1F - upper);
    }

    public RiverWarp createChild(float lower, float upper, float factor, Random random) {
        return new RiverWarp(
                random.nextInt(),
                lower, upper,
                frequency * factor,
                scale * factor
        );
    }

    public boolean test(float t) {
        return this != NONE && t >= 0 && t <= 1;
    }

    public long getOffset(float x, float z, float t, River river) {
        float alpha1 = getWarpAlpha(t);

        float px = x * frequency;
        float pz = z * frequency;
        float distance = alpha1 * scale;

        float noise = Noise.singleSimplex(px, pz, seed);
        float dx = river.normX * noise * distance;
        float dz = river.normZ * noise * distance;

        float alpha2 = getWiggleAlpha(t);
        float factor = river.length * LEN_FACTOR_INV;
        float wiggleFreq = WIGGLE_FREQUENCY * factor;
        float wiggleDist = NoiseUtil.clamp(alpha2 * WIGGLE_DIST * factor, WIGGLE_MIN, WIGGLE_MAX);

        float rads = noise + t * NoiseUtil.PI2 * wiggleFreq;
        dx += NoiseUtil.cos(rads) * river.normX * wiggleDist;
        dz += NoiseUtil.sin(rads) * river.normZ * wiggleDist;

        return PosUtil.packf(dx, dz);
    }

    private float getWarpAlpha(float t) {
        if (t < 0 || t > 1) {
            return 0F;
        }
        if (t < lower) {
            return t * lowerRange;
        } else if (t > upper) {
            return (1F - t) * upperRange;
        } else {
            return 1F;
        }
    }

    private float getWiggleAlpha(float t) {
        return NoiseUtil.map(t, 0.0F, WIGGLE_FADE, WIGGLE_FADE);
    }

    public static RiverWarp create(float fade, Random random) {
        return create(fade, 1F - fade, random);
    }

    public static RiverWarp create(float lower, float upper, Random random) {
        float scale = 125F + random.nextInt(50);
        float frequency = 0.0005F + random.nextFloat() * 0.0005F;
        return new RiverWarp(random.nextInt(), lower, upper, frequency, scale);
    }
}
