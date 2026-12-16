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

package com.terraforged.engine.world.rivermap.river;

import com.terraforged.engine.util.Variance;
import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.noise.source.Line;
import com.terraforged.noise.util.NoiseUtil;
import com.terraforged.noise.util.Vec2f;
import com.terraforged.noise.util.Vec2i;

public class River {

    public static final int VALLEY_WIDTH = 275;
    public static final Variance MAIN_VALLEY = Variance.of(0.8, 0.7);
    public static final Variance FORK_VALLEY = Variance.of(0.4, 0.75);
    public static final Variance FORK_ANGLE = Variance.of(0.075, 0.115);
    public static final Variance MAIN_SPACING = Variance.of(0.1, 0.25);
    public static final Variance FORK_SPACING = Variance.of(0.25, 0.25);

    public final float x1;
    public final float z1;
    public final float x2;
    public final float z2;

    // deltas
    public final float dx;
    public final float dz;
    // normalized
    public final float ndx;
    public final float ndz;
    // normals
    public final float normX;
    public final float normZ;

    public final float length;
    public final float length2;

    public final float minX;
    public final float minZ;
    public final float maxX;
    public final float maxZ;

    public River(float x1, float z1, float x2, float z2) {
        this(x1, z1, x2, z2, VALLEY_WIDTH);
    }

    public River(float x1, float z1, float x2, float z2, float radius) {
        radius *= 2F;

        this.x1 = x1;
        this.z1 = z1;
        this.x2 = x2;
        this.z2 = z2;
        this.dx = x2 - x1;
        this.dz = z2 - z1;

        this.length = (float) Math.sqrt(dx * dx + dz * dz);
        this.length2 = length * length;

        this.ndx = dx / length;
        this.ndz = dz / length;
        this.normX = ndz;
        this.normZ = -ndx;

        this.minX = Math.min(x1, x2) - radius;
        this.minZ = Math.min(z1, z2) - radius;
        this.maxX = Math.max(x1, x2) + radius;
        this.maxZ = Math.max(z1, z2) + radius;
    }

    public float length() {
        return length;
    }

    public float getAngle() {
        return (float) Math.atan2(dx, dz);
    }

    public long pos(float distance) {
        return PosUtil.packf(x1 + dx * distance, z1 + dz * distance);
    }

    public long pos(float distance, RiverWarp warp) {
        float x = x1 + dx * distance;
        float z = z1 + dz * distance;
        if (warp.test(distance)) {
            long offset = warp.getOffset(x, z, distance, this);
            x -= PosUtil.unpackLeftf(offset);
            z -= PosUtil.unpackRightf(offset);
        }
        return PosUtil.packf(x, z);
    }

    public boolean intersects(River other) {
        return Line.intersect(other.x1, other.z1, other.x2, other.z2, x1, z1, x2, z2);
    }

    public boolean intersects(River other, float extend) {
        float extendA = NoiseUtil.clamp(extend / length, 0, 1);
        float extendB = NoiseUtil.clamp(extend / other.length, 0, 1);

        float deltaAX = x2 - x1;
        float deltaAY = z2 - z1;
        float deltaBX = other.x2 - other.x1;
        float deltaBY = other.z2 - other.z1;

        float ax1 = x1 - deltaAX * extendA;
        float ax2 = x2 + deltaAX * extendA;
        float ay1 = z1 - deltaAY * extendA;
        float ay2 = z2 + deltaAY * extendA;

        float bx1 = other.x1 - deltaBX * extendB;
        float bx2 = other.x2 + deltaBX * extendB;
        float by1 = other.z1 - deltaBY * extendB;
        float by2 = other.z2 + deltaBY * extendB;

        return Line.intersect(ax1, ay1, ax2, ay2, bx1, by1, bx2, by2);
    }

    public boolean contains(float x, float z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }

    public boolean overlaps(River other) {
        return overlaps(other.minX, other.minZ, other.maxX, other.maxZ);
    }

    public boolean overlaps(float minX, float minY, float maxX, float maxY) {
        return this.minX < maxX && this.maxX > minX && this.minZ < maxY && this.maxZ > minY;
    }

    public boolean overlaps(Vec2f center, float radius) {
        float minX = center.x - radius;
        float maxX = center.x + radius;
        float minY = center.y - radius;
        float maxY = center.y + radius;
        return overlaps(minX, minY, maxX, maxY);
    }

    public River shorten(int distance) {
        float factor = distance / length();
        float dx = x2 - x1;
        float dy = z2 - z1;
        float x = NoiseUtil.round(x1 + dx * factor);
        float y = NoiseUtil.round(z1 + dy * factor);
        return new River(x, y, x2, z2);
    }

    @Override
    public String toString() {
        return "RiverBounds{" +
                "x1=" + x1 +
                ", y1=" + z1 +
                ", x2=" + x2 +
                ", y2=" + z2 +
                ", length=" + length +
                ", length2=" + length2 +
                '}';
    }

    public static River fromNodes(Vec2i p1, Vec2i p2) {
        return new River(p1.x, p1.y, p2.x, p2.y, 300);
    }
}
