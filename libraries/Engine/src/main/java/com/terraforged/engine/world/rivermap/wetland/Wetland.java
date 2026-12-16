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

package com.terraforged.engine.world.rivermap.wetland;

import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.util.Boundsf;
import com.terraforged.engine.world.heightmap.Levels;
import com.terraforged.engine.world.terrain.TerrainType;
import com.terraforged.engine.world.terrain.populator.TerrainPopulator;
import com.terraforged.noise.Module;
import com.terraforged.noise.Source;
import com.terraforged.noise.source.Line;
import com.terraforged.noise.util.NoiseUtil;
import com.terraforged.noise.util.Vec2f;

public class Wetland extends TerrainPopulator {

    public static final float WIDTH_MIN = 50F;
    public static final float WIDTH_MAX = 150F;

    private static final float VALLEY = 0.65F;
    private static final float POOLS = 0.7F;
    private static final float BANKS = POOLS - VALLEY;

    private final Vec2f a;
    private final Vec2f b;
    private final float radius;
    private final float radius2;
    private final float bed;
    private final float banks;
    private final float moundMin;
    private final float moundMax;
    private final float moundVariance;
    private final Module moundShape;
    private final Module moundHeight;
    private final Module terrainEdge;

    public Wetland(int seed, Vec2f a, Vec2f b, float radius, Levels levels) {
        super(TerrainType.WETLAND, Source.ZERO, Source.ZERO, 1F);
        this.a = a;
        this.b = b;
        this.radius = radius;
        this.radius2 = radius * radius;
        this.bed = levels.water(-1) - (0.5F / levels.worldHeight);
        this.banks = levels.ground(3);
        this.moundMin = levels.water(1);
        this.moundMax = levels.water(2);
        this.moundVariance = moundMax - moundMin;
        this.moundShape = Source.perlin(++seed, 10, 1).clamp(0.3, 0.6).map(0, 1);
        this.moundHeight = Source.simplex(++seed, 20, 1).clamp(0, 0.3).map(0, 1);
        this.terrainEdge = Source.perlin(++seed, 8, 1).clamp(0.2, 0.8).map(0, 0.9);
    }

    @Override
    public void apply(Cell cell, float x, float z) {
        apply(cell, x, z, x, z);
    }

    public void apply(Cell cell, float rx, float rz, float x, float z) {
        if (cell.value < bed) {
            return;
        }

        float t = Line.distanceOnLine(rx, rz, a.x, a.y, b.x, b.y);
        float d2 = getDistance2(rx, rz, a.x, a.y, b.x, b.y, t);
        if (d2 > radius2) {
            return;
        }

        float dist = 1F - d2 / radius2;
        if (dist <= 0) {
            return;
        }

        float valleyAlpha = NoiseUtil.map(dist, 0, VALLEY, VALLEY);
        if (cell.value > banks) {
            cell.value = NoiseUtil.lerp(cell.value, banks, valleyAlpha);
        }

        float poolsAlpha = NoiseUtil.map(dist, VALLEY, POOLS, BANKS);
        if (cell.value > bed && cell.value <= banks) {
            cell.value = NoiseUtil.lerp(cell.value, bed, poolsAlpha);
        }

        if (poolsAlpha >= 1) {
            cell.erosionMask = true;
        }

        if (dist > VALLEY && poolsAlpha > terrainEdge.getValue(0, x, z)) {
            cell.terrain = getType();
        }

        if (cell.value >= bed && cell.value < moundMax) {
            float shapeAlpha = moundShape.getValue(0, x, z) * poolsAlpha;
            float mounds = moundMin + moundHeight.getValue(0, x, z) * moundVariance;
            cell.value = NoiseUtil.lerp(cell.value, mounds, shapeAlpha);
        }

        cell.riverMask = Math.min(cell.riverMask, 1 - valleyAlpha);
    }

    public void recordBounds(Boundsf.Builder builder) {
        builder.record(Math.min(a.x, b.x) - radius, Math.min(a.y, b.y) - radius);
        builder.record(Math.max(a.x, b.x) + radius, Math.max(a.y, b.y) + radius);
    }

    private static float getDistance2(float x, float y, float ax, float ay, float bx, float by, float t) {
        if (t <= 0) {
            return Line.dist2(x, y, ax, ay);
        } else if (t >= 1) {
            return Line.dist2(x, y, bx, by);
        } else {
            float px = ax + t * (bx - ax);
            float py = ay + t * (by - ay);
            return Line.dist2(x, y, px, py);
        }
    }
}
