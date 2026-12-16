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

package com.terraforged.mod.util.storage;

import com.terraforged.mod.Environment;
import com.terraforged.noise.util.NoiseUtil;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class ObjectPool<T> implements Consumer<T> {
    protected final int capacity;
    protected final Supplier<T> factory;
    protected final AtomicInteger size = new AtomicInteger();
    protected final Queue<T> pool = new ConcurrentLinkedDeque<>();

    public ObjectPool(Supplier<T> factory) {
        this(Environment.CORES, factory);
    }

    public ObjectPool(int capacity, Supplier<T> factory) {
        this.factory = factory;
        this.capacity = capacity;
        this.size.set(capacity);

        while (capacity-- > 0) {
            pool.offer(factory.get());
        }
    }

    public T take() {
        var value = pool.poll();
        if (value == null) return factory.get();
        size.decrementAndGet();
        return value;
    }

    public void restore(T value) {
        if (value == null) return;

        int current;
        do {
            current = size.get();
            if (current >= capacity) return;
        } while (!size.compareAndSet(current, current + 1));

        pool.offer(value);
    }

    @Override
    public void accept(T t) {
        restore(t);
    }

    @Override
    public String toString() {
        return "ObjectPool{" +
                "pool=" + pool +
                '}';
    }

    public static <T> ObjectPool<T> forCacheSize(int cacheSize, Supplier<T> supplier) {
        int poolSize = NoiseUtil.floor(cacheSize * 1.75f);
        return new ObjectPool<>(poolSize, supplier);
    }
}
