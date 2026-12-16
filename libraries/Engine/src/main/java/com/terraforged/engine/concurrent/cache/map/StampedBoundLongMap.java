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

package com.terraforged.engine.concurrent.cache.map;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;

import java.util.concurrent.locks.StampedLock;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.function.Predicate;

public class StampedBoundLongMap<T> implements LongMap<T> {

    private final int capacity;
    private final StampedLock lock;
    private final Long2ObjectLinkedOpenHashMap<T> map;

    public StampedBoundLongMap(int size) {
        this.capacity = size;
        this.lock = new StampedLock();
        this.map = new Long2ObjectLinkedOpenHashMap<>(size);
    }

    @Override
    public int size() {
        long stamp = lock.readLock();
        try {
            return map.size();
        } finally {
            lock.unlockRead(stamp);
        }
    }

    @Override
    public void clear() {
        long stamp = lock.writeLock();
        try {
            map.clear();
        } finally {
            lock.unlockWrite(stamp);
        }
    }

    @Override
    public void remove(long key) {
        long stamp = lock.writeLock();
        try {
            map.remove(key);
        } finally {
            lock.unlockWrite(stamp);
        }
    }

    @Override
    public void remove(long key, Consumer<T> consumer) {
        long stamp = lock.writeLock();
        T t;
        try {
            t = map.remove(key);
        } finally {
            lock.unlockWrite(stamp);
        }
        if (t != null) {
            consumer.accept(t);
        }
    }

    @Override
    public int removeIf(Predicate<T> predicate) {
        long stamp = lock.writeLock();
        try {
            int startSize = map.size();
            ObjectIterator<Long2ObjectMap.Entry<T>> iterator = map.long2ObjectEntrySet().fastIterator();
            while (iterator.hasNext()) {
                Long2ObjectMap.Entry<T> entry = iterator.next();
                if (predicate.test(entry.getValue())) {
                    iterator.remove();
                }
            }
            return startSize - map.size();
        } finally {
            lock.unlockWrite(stamp);
        }
    }

    @Override
    public void put(long key, T t) {
        long stamp = lock.writeLock();
        try {
            map.put(key, t);
        } finally {
            lock.unlockWrite(stamp);
        }
    }

    @Override
    public T get(long key) {
        long stamp = lock.readLock();
        try {
            return map.get(key);
        } finally {
            lock.unlockRead(stamp);
        }
    }

    @Override
    public T computeIfAbsent(long key, LongFunction<T> func) {
        long readStamp = lock.readLock();
        try {
            T t = map.get(key);
            if (t != null) {
                return t;
            }
        } finally {
            lock.unlockRead(readStamp);
        }

        long writeStamp = lock.writeLock();
        try {
            if (map.size() >= capacity) {
                map.removeFirst();
            }
            return map.computeIfAbsent(key, func);
        } finally {
            lock.unlockWrite(writeStamp);
        }
    }
}
