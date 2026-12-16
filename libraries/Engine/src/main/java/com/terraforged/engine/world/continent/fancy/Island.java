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

import com.terraforged.engine.world.heightmap.ControlPoints;
import com.terraforged.noise.source.Line;
import com.terraforged.noise.util.NoiseUtil;
import com.terraforged.noise.util.Vec2f;

public class Island {

    private final int id;
    private final Segment[] segments;
    private final ControlPoints controlPoints;

    private final float coast2;
    private final float deepOcean;
    private final float deepOcean2;
    private final float shallowOcean;
    private final float shallowOcean2;


    private final float coast;
    private final float inland;
    private final float radius;
    private final float deepMod;
    private final float shallowMod;

    private Vec2f center;
    private Vec2f min;
    private Vec2f max;

    public Island(int id, Segment[] segments, ControlPoints controlPoints, float deepOcean, float shallowOcean, float coast, float inland) {
        float x = 0F;
        float y = 0F;
        int points = segments.length + 1;
        float minX = Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        float maxX = Float.MIN_VALUE;
        float maxZ = Float.MIN_VALUE;
        float maxRadius = coast;

        for (int i = 0; i < segments.length; i++) {
            Segment segment = segments[i];
            minX = Math.min(minX, segment.minX());
            minZ = Math.min(minZ, segment.minY());
            maxX = Math.max(maxX, segment.maxX());
            maxZ = Math.max(maxZ, segment.maxY());
            maxRadius = Math.max(maxRadius, segment.maxScale() * coast);
            if (i == 0) {
                x += segment.a.x;
                y += segment.a.y;
            }
            x += segment.b.x;
            y += segment.b.y;
        }

        this.id = id;
        this.segments = segments;
        this.controlPoints = controlPoints;
        this.coast = coast;
        this.inland = inland;
        this.deepOcean = deepOcean;
        this.shallowOcean = shallowOcean;

        this.coast2 = coast * coast;
        this.deepOcean2 = deepOcean * deepOcean;
        this.shallowOcean2 = shallowOcean * shallowOcean;

        this.deepMod = 0.25F;
        this.shallowMod = 1F - deepMod;

        minX -= coast;
        minZ -= coast;
        maxX += coast;
        maxZ += coast;
        float maxDim = Math.max(maxX - minX, maxZ - minZ);

        center = new Vec2f(x / points, y / points);
        min = new Vec2f(minX - maxRadius, minZ - maxRadius);
        max = new Vec2f(maxX + maxRadius, maxZ + maxRadius);

        this.radius = maxDim;//(float) Math.sqrt(Line.dist2(0, 0, maxDim, maxDim));
    }

    public int getId() {
        return id;
    }

    public Segment[] getSegments() {
        return segments;
    }

    public float radius() {
        return radius;
    }

    public float coast() {
        return shallowOcean;
    }

    public void translate(Vec2f offset) {
        this.center = new Vec2f(center.x + offset.x, center.y + offset.y);
        this.min = new Vec2f(min.x + offset.x, min.y + offset.y);
        this.max = new Vec2f(max.x + offset.x, max.y + offset.y);
        for (int i = 0; i < segments.length; i++) {
            segments[i] = segments[i].translate(offset);
        }
    }

    public Vec2f getMin() {
        return min;
    }

    public Vec2f getMax() {
        return max;
    }

    public Vec2f getCenter() {
        return center;
    }

    public boolean overlaps(Island other) {
        return overlaps(other.min, other.max);
    }

    public boolean overlaps(Vec2f min, Vec2f max) {
        return this.min.x < max.x && this.max.x > min.x && this.min.y < max.y && this.max.y > min.y;
    }

    public boolean contains(Vec2f vec) {
        return contains(vec.x, vec.y);
    }

    public boolean contains(float x, float z) {
        return x > min.x && x < max.x && z > min.y && z < max.y;
    }

    public float getEdgeValue(float x, float y) {
        float value = getEdgeDist2(x, y, deepOcean2);
        float deepValue = Math.min(deepOcean2, value);
        float shallowValue = Math.min(shallowOcean2, value);
        return process(deepValue, shallowValue);
    }

    public float getLandValue(float x, float y) {
        float value = getEdgeDist2(x, y, shallowOcean2);
        if (value < shallowOcean2) {
            value = (shallowOcean2 - value) / shallowOcean2;
            return NoiseUtil.curve(value, 0.75F, 4F);
        }
        return 0F;
    }

    private float getEdgeDist2(float x, float y, float minDist2) {
        float value = minDist2;
        for (Segment segment : segments) {
            float dx = segment.dx;
            float dy = segment.dy;
            float t = (x - segment.a.x) * dx + (y - segment.a.y) * dy;
            t /= segment.length2;

            float px, py;
            float scale;
            if (t < 0) {
                px = segment.a.x;
                py = segment.a.y;
                scale = segment.scale2A;
            } else if (t > 1) {
                px = segment.b.x;
                py = segment.b.y;
                scale = segment.scale2B;
            } else {
                px = segment.a.x + t * dx;
                py = segment.a.y + t * dy;
                scale = NoiseUtil.lerp(segment.scale2A, segment.scale2B, t);
            }

            float v = Line.dist2(x, y, px, py) / scale;
            value = Math.min(v, value);
        }
        return value;
    }

    private float process(float deepValue, float shallowValue) {
        if (deepValue == deepOcean2) {
            return 0F;
        }

        if (deepValue > shallowOcean2) {
            deepValue = (deepValue - shallowOcean2) / (deepOcean2 - shallowOcean2);
            deepValue = 1 - deepValue;
            deepValue *= deepValue;
            return deepValue * deepMod;
        }

        if (shallowValue == shallowOcean2) {
            return deepMod;
        }

        if (shallowValue > coast2) {
            shallowValue = (shallowValue - coast2) / (shallowOcean2 - coast2);
            shallowValue = 1 - shallowValue;
//            shallowValue *= shallowValue;
            return deepMod + shallowValue * shallowMod;
        }

        return 1F;
    }
}
