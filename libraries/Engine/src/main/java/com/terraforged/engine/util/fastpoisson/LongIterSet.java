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

import it.unimi.dsi.fastutil.longs.LongArrays;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import java.util.Random;

public class LongIterSet {

    public static final long NULL = Long.MAX_VALUE;

    private int size = 0;
    private int index = -1;
    private long[] order = new long[32];
    private final LongSet points = new LongOpenHashSet(32);

    // SET FUNCTIONS

    public boolean contains(long value) {
        return points.contains(value);
    }

    public boolean add(long value) {
        if (points.add(value)) {
            order = ensureCapacity(order, size);
            order[size++] = value;
            return true;
        }
        return false;
    }

    public void clear() {
        points.clear();
        index = -1;
        size = 0;
    }

    public void shuffle(Random random) {
        LongArrays.shuffle(order, 0, size, random);
    }

    // ITERATOR FUNCTIONS

    public boolean hasNext() {
        return index + 1 < size;
    }

    public long nextLong() {
        while (++index < size) {
            long value = order[index];
            if (value != NULL && points.contains(value)) {
                return value;
            }
        }
        return NULL;
    }

    public void remove() {
        long value = order[index];
        points.remove(value);
        order[index] = NULL;
    }

    public void reset() {
        index = -1;
    }

    private static long[] ensureCapacity(long[] backing, int index) {
        if (backing.length <= index) {
            long[] next = new long[backing.length << 1];
            System.arraycopy(backing, 0, next, 0, backing.length);
            return next;
        }
        return backing;
    }
}
