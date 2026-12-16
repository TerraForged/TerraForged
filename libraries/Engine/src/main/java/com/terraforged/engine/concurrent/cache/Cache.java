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

import com.terraforged.engine.concurrent.cache.map.GenerationalLongMap;

import java.util.function.Function;
import java.util.function.LongFunction;

public class Cache<V extends SafeCloseable> {
    private final String name;
    private final GenerationalLongMap<V> map;

    public Cache(String name, int capacity) {
        this.name = name;
        this.map = new GenerationalLongMap<>(capacity);
    }

    public String getName() {
        return name;
    }

    public void remove(long key) {
        map.remove(key, V::close);
    }

    public boolean remove(long key, V expected) {
        if (!map.remove(key, expected)) return false;
        expected.close();
        return true;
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
}
