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

package com.terraforged.engine.world.continent;

import com.terraforged.engine.Seed;
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.continent.advanced.AdvancedContinentGenerator;
import com.terraforged.engine.world.continent.fancy.FancyContinentGenerator;
import com.terraforged.engine.world.continent.simple.MultiContinentGenerator;
import com.terraforged.engine.world.continent.simple.SingleContinentGenerator;

public enum ContinentType {
    MULTI(0) {
        @Override
        public Continent create(Seed seed, GeneratorContext context) {
            return new MultiContinentGenerator(seed, context);
        }
    },
    SINGLE(1) {
        @Override
        public Continent create(Seed seed, GeneratorContext context) {
            return new SingleContinentGenerator(seed, context);
        }
    },
    MULTI_IMPROVED(2) {
        @Override
        public Continent create(Seed seed, GeneratorContext context) {
            return new AdvancedContinentGenerator(seed, context);
        }
    },
//    @Unstable
    EXPERIMENTAL(3) {
        @Override
        public Continent create(Seed seed, GeneratorContext context) {
            return new FancyContinentGenerator(seed, context);
        }
    }
    ;

    public final int index;

    ContinentType(int index) {
        this.index = index;
    }

    public abstract Continent create(Seed seed, GeneratorContext context);
}
