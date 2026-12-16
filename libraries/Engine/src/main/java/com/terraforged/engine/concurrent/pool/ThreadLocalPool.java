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

package com.terraforged.engine.concurrent.pool;

import com.terraforged.engine.concurrent.Resource;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class ThreadLocalPool<T> {

    private final int size;
    private final Supplier<T> factory;
    private final Consumer<T> cleaner;
    private final ThreadLocal<Pool<T>> local;

    public ThreadLocalPool(int size, Supplier<T> factory) {
        this(size, factory, t -> {});
    }

    public ThreadLocalPool(int size, Supplier<T> factory, Consumer<T> cleaner) {
        this.size = size;
        this.factory = factory;
        this.cleaner = cleaner;
        this.local = ThreadLocal.withInitial(this::createPool);
    }

    public Resource<T> get() {
        return local.get().retain();
    }

    private Pool<T> createPool() {
        return new Pool<>(size, factory, cleaner);
    }

    private static class Pool<T> {

        private final int size;
        private final Supplier<T> factory;
        private final Consumer<T> cleaner;
        private final List<Resource<T>> pool;

        private int index;

        private Pool(int size, Supplier<T> factory, Consumer<T> cleaner) {
            this.size = size;
            this.index = size - 1;
            this.factory = factory;
            this.cleaner = cleaner;
            this.pool = new ObjectArrayList<>(size);
            for (int i = 0; i < size; i++) {
                pool.add(new PoolResource<>(factory.get(), this));
            }
        }

        private Resource<T> retain() {
            if (index > 0) {
                Resource<T> value = pool.remove(index);
                index--;
                return value;
            }
            return new PoolResource<>(factory.get(), this);
        }

        private void restore(Resource<T> resource) {
            if (index + 1 < size) {
                cleaner.accept(resource.get());
                pool.add(resource);
                index++;
            }
        }
    }

    private static class PoolResource<T> implements Resource<T> {

        private final T value;
        private final Pool<T> pool;

        private PoolResource(T value, Pool<T> pool) {
            this.value = value;
            this.pool = pool;
        }

        @Override
        public T get() {
            return value;
        }

        @Override
        public boolean isOpen() {
            return true;
        }

        @Override
        public void close() {
            pool.restore(this);
        }
    }
}
