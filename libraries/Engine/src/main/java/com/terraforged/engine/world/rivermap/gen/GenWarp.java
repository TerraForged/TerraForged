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

package com.terraforged.engine.world.rivermap.gen;

import com.terraforged.noise.domain.Domain;
import com.terraforged.noise.util.NoiseUtil;

public class GenWarp {

    public static final GenWarp EMPTY = new GenWarp();

    private static final int MEGA_WARP = 1500;

    public final Domain lake;
    public final Domain river;

    private GenWarp() {
        lake = Domain.DIRECT;
        river = Domain.DIRECT;
    }

    public GenWarp(int seed, int continentScale) {
        this.lake = Domain.warp(++seed, 200, 1, 300)
                .add(Domain.warp(++seed, 50, 2, 50));

        this.river = Domain.warp(++seed, 95, 1, 25)
                .add(Domain.warp(++seed, 16, 1, 5));
    }

    private static int scaleMegaWarp(int scale) {
        float scaler = scale / 3000F;
        return NoiseUtil.round(scaler * MEGA_WARP);
    }
}
