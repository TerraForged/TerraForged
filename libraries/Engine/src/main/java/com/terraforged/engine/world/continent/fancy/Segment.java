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

package com.terraforged.engine.world.continent.fancy;

import com.terraforged.noise.util.Vec2f;

public class Segment {

    public final Vec2f a;
    public final Vec2f b;

    public final float dx;
    public final float dy;
    public final float length;
    public final float length2;

    public final float scaleA;
    public final float scale2A;
    public final float scaleB;
    public final float scale2B;

    public Segment(Vec2f a, Vec2f b, float scaleA, float scaleB) {
        this.a = a;
        this.b = b;
        this.scaleA = scaleA;
        this.scaleB = scaleB;
        this.scale2A = scaleA * scaleA;
        this.scale2B = scaleB * scaleB;
        this.dx = b.x - a.x;
        this.dy = b.y - a.y;
        this.length = (float) Math.sqrt(dx * dx + dy * dy);
        this.length2 = dx * dx + dy * dy;
    }

    public float minX() {
        return Math.min(a.x, b.x);
    }

    public float minY() {
        return Math.min(a.y, b.y);
    }

    public float maxX() {
        return Math.max(a.x, b.x);
    }

    public float maxY() {
        return Math.max(a.y, b.y);
    }

    public float maxScale() {
        return Math.max(scaleA, scaleB);
    }

    public Segment translate(Vec2f offset) {
        return new Segment(
                new Vec2f(a.x + offset.x, a.y + offset.y),
                new Vec2f(b.x + offset.x, b.y + offset.y),
                scaleA,
                scaleB
        );
    }
}
