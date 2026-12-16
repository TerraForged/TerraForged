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

package com.terraforged.engine.world;

import java.util.concurrent.locks.StampedLock;
import java.util.function.IntFunction;

public class WorldErosion<T> {

    private volatile T value = null;
    private final IntFunction<T> factory;
    private final Validator<T> validator;
    private final StampedLock lock = new StampedLock();

    public WorldErosion(IntFunction<T> factory, Validator<T> validator) {
        this.factory = factory;
        this.validator = validator;
    }

    public T get(int ctx) {
        T value = readValue();

        if (validate(value, ctx)) {
            return value;
        }

        return writeValue(ctx);
    }

    private T readValue() {
        long optRead = lock.tryOptimisticRead();
        T value = this.value;
        if (!lock.validate(optRead)) {
            long stamp = lock.readLock();
            try {
                return this.value;
            } finally {
                lock.unlockRead(stamp);
            }
        }
        return value;
    }

    private T writeValue(int ctx) {
        long stamp = lock.writeLock();
        try {
            if (validate(this.value, ctx)) {
                return this.value;
            }
            return this.value = factory.apply(ctx);
        } finally {
            lock.unlockWrite(stamp);
        }
    }

    private boolean validate(T value, int ctx) {
        return value != null && validator.validate(value, ctx);
    }

    public interface Validator<T> {

        boolean validate(T value, int ctx);
    }
}
