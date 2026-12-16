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

package com.terraforged.engine.concurrent.cache;

import com.terraforged.engine.concurrent.cache.map.LongMap;
import com.terraforged.engine.concurrent.cache.map.StampedBoundLongMap;

import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.LongFunction;
import java.util.function.Predicate;

public class Cache<V extends ExpiringEntry> implements Runnable, Predicate<V> {

    private final String name;
    private final LongMap<V> map;
    private final long lifetimeMS;

    private volatile long timeout = 0L;

    public Cache(String name, long expireTime, long interval, TimeUnit unit) {
        this(name, 256, expireTime, interval, unit);
    }

    public Cache(String name, int capacity, long expireTime, long interval, TimeUnit unit) {
        this(name, capacity, expireTime, interval, unit, StampedBoundLongMap::new);
    }

    public Cache(String name, int capacity, long expireTime, long interval, TimeUnit unit, IntFunction<LongMap<V>> mapFunc) {
        this.name = name;
        this.map = mapFunc.apply(capacity);
        this.lifetimeMS = unit.toMillis(expireTime);
        CacheManager.get().schedule(this, unit.toMillis(interval));
    }

    public String getName() {
        return name;
    }

    public void remove(long key) {
        map.remove(key, V::close);
    }

    public V get(long key) {
        return map.get(key);
    }

    public V computeIfAbsent(long key, LongFunction<V> func) {
        return map.computeIfAbsent(key, func);
    }

    public <T> T map(long key, LongFunction<V> func, Function<V, T> mapper) {
        return map.map(key, func, mapper);
    }

    @Override
    public void run() {
        timeout = System.currentTimeMillis() - lifetimeMS;
        map.removeIf(this);
    }

    @Override
    public boolean test(V v) {
        return v.getTimestamp() < timeout;
    }
}
