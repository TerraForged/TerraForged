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

package com.terraforged.engine.util.pos;

public class PosUtil {

    private static final long MASK = (((long) 1) << 32) - 1;

    public static long packMix(int left, float right) {
        return Float.floatToRawIntBits(right) & MASK | (left & MASK) << 32;
    }

    public static long packMix(float left, int right) {
        return right & MASK | (Float.floatToRawIntBits(left) & MASK) << 32;
    }

    public static long pack(int left, int right) {
        return right & MASK | (left & MASK) << 32;
    }

    public static long pack(float left, float right) {
        return pack((int) left, (int) right);
    }

    public static int unpackLeft(long packed) {
        return (int) (packed >>> 32 & MASK);
    }

    public static int unpackRight(long packed) {
        return (int) (packed & MASK);
    }

    public static long packf(float left, float right) {
        return Float.floatToRawIntBits(right) & MASK | (Float.floatToRawIntBits(left) & MASK) << 32;
    }

    public static float unpackLeftf(long packed) {
        return Float.intBitsToFloat((int) (packed >>> 32 & MASK));
    }

    public static float unpackRightf(long packed) {
        return Float.intBitsToFloat((int) (packed & MASK));
    }

    public static <T> void iterate(int startX, int startZ, int width, int depth, T ctx, Visitor<T> visitor) {
        int size = width * depth;
        for (int i = 0; i < size; i++) {
            int dz = i / width;
            int dx = i - (dz * width);
            int x = startX + dx;
            int z = startZ + dz;
            visitor.visit(x, z, ctx);
        }
    }

    public static boolean contains(int x, int z, int x1, int z1, int x2, int z2) {
        return x >= x1 && x < x2 && z >= z1 && z < z2;
    }

    public static boolean contains(float x, float z, float x1, float z1, float x2, float z2) {
        return x >= x1 && x < x2 && z >= z1 && z < z2;
    }

    public interface Visitor<T> {

        void visit(int x, int z, T t);
    }
}
