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

package com.terraforged.engine.util.fastpoisson;

import com.terraforged.noise.Module;
import com.terraforged.noise.util.NoiseUtil;

public class FastPoissonContext {

    public final int radius;
    public final int radius2;
    public final float jitter;
    public final float pad;
    public final float frequency;
    public final float scale;
    public final Module density;

    public FastPoissonContext(int radius, float jitter, float frequency, Module density) {
        this.radius = radius;
        this.density = density;
        this.frequency = Math.min(0.5F, frequency);
        this.scale = 1F / this.frequency;
        this.jitter = NoiseUtil.clamp(jitter, 0F, 1F);
        this.pad = (1F - this.jitter) * 0.5F;
        this.radius2 = radius * radius;
    }
}
