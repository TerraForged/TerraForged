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

package com.terraforged.engine.world.continent.simple;

import com.terraforged.engine.NumConstants;
import com.terraforged.engine.Seed;
import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.settings.WorldSettings;
import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.continent.SimpleContinent;
import com.terraforged.engine.world.heightmap.ControlPoints;
import com.terraforged.engine.world.rivermap.LegacyRiverCache;
import com.terraforged.engine.world.rivermap.RiverCache;
import com.terraforged.engine.world.rivermap.Rivermap;
import com.terraforged.noise.Module;
import com.terraforged.noise.Source;
import com.terraforged.noise.domain.Domain;
import com.terraforged.noise.func.DistanceFunc;
import com.terraforged.noise.func.EdgeFunc;
import com.terraforged.noise.util.NoiseUtil;
import com.terraforged.noise.util.Vec2f;

public abstract class ContinentGenerator implements SimpleContinent {

    protected final int seed;
    protected final float frequency;
    protected final int continentScale;

    private final DistanceFunc distanceFunc;
    private final ControlPoints controlPoints;

    private final float clampMin;
    private final float clampMax;
    private final float clampRange;
    private final float offsetAlpha;

    protected final Domain warp;
    protected final Module shape;
    protected final RiverCache cache;

    public ContinentGenerator(Seed seed, GeneratorContext context) {
        WorldSettings settings = context.settings.world;
        int tectonicScale = settings.continent.continentScale * 4;

        this.continentScale = settings.continent.continentScale / 2;
        this.seed = seed.next();
        this.distanceFunc = settings.continent.continentShape;
        this.controlPoints = new ControlPoints(settings.controlPoints);
        this.frequency = 1F / tectonicScale;

        this.clampMin = 0.2F;
        this.clampMax = 1.0F;
        this.clampRange = clampMax - clampMin;
        this.offsetAlpha = context.settings.world.continent.continentJitter;

        this.warp = Domain.warp(Source.PERLIN, seed.next(), 20, 2, 20)
                .warp(Domain.warp(Source.SIMPLEX, seed.next(), continentScale, 3, continentScale));

        this.shape = Source.simplex(seed.next(), settings.continent.continentScale * 2, 1)
                .bias(0.65).clamp(0, 1);

        this.cache = new LegacyRiverCache(new SimpleRiverGenerator(this, context));
    }

    @Override
    public Rivermap getRivermap(int x, int y) {
        return cache.getRivers(x, y);
    }

    @Override
    public float getValue(float x, float y) {
        Cell cell = new Cell();
        apply(cell, x, y);
        return cell.continentEdge;
    }

    @Override
    public void apply(Cell cell, final float x, final float y) {
        // apply warping to input coords
        float ox = warp.getOffsetX(0, x, y);
        float oz = warp.getOffsetY(0, x, y);

        float px = x + ox;
        float py = y + oz;

        px *= frequency;
        py *= frequency;

        // combined calc of voronoi distance, identity and coordinates
        int xr = NoiseUtil.floor(px);
        int yr = NoiseUtil.floor(py);
        int cellX = xr;
        int cellY = yr;
        float centerX = px;
        float centerY = py;

        float edgeDistance = NumConstants.LARGE;
        float edgeDistance2 = NumConstants.LARGE;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                int cx = xr + dx;
                int cy = yr + dy;
                Vec2f vec = NoiseUtil.cell(seed, cx, cy);

                float cxf = cx + vec.x * offsetAlpha;
                float cyf = cy + vec.y * offsetAlpha;
                float distance = distanceFunc.apply(cxf - px, cyf - py);

                if (distance < edgeDistance) {
                    edgeDistance2 = edgeDistance;
                    edgeDistance = distance;
                    centerX = cxf;
                    centerY = cyf;
                    cellX = cx;
                    cellY = cy;
                } else if (distance < edgeDistance2) {
                    edgeDistance2 = distance;
                }
            }
        }

        // apply to the input cell
        cell.continentId = cellIdentity(seed, cellX, cellY);
        cell.continentEdge = cellEdgeValue(edgeDistance, edgeDistance2);
        cell.continentX = (int) (centerX / frequency);
        cell.continentZ = (int) (centerY / frequency);

        // apply the 'shape' distortion to the edge noise. this produces cliffs
        cell.continentEdge *= getShape(x, y, cell.continentEdge);
    }

    @Override
    public final float getEdgeValue(float x, float y) {
        float ox = warp.getOffsetX(0, x, y);
        float oz = warp.getOffsetY(0, x, y);

        float px = x + ox;
        float py = y + oz;

        px *= frequency;
        py *= frequency;

        int xr = NoiseUtil.floor(px);
        int yr = NoiseUtil.floor(py);
        float edgeDistance = NumConstants.LARGE;
        float edgeDistance2 = NumConstants.LARGE;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                int cx = xr + dx;
                int cy = yr + dy;
                Vec2f vec = NoiseUtil.cell(seed, cx, cy);

                float cxf = cx + vec.x * offsetAlpha;
                float cyf = cy + vec.y * offsetAlpha;
                float distance = distanceFunc.apply(cxf - px, cyf - py);

                if (distance < edgeDistance) {
                    edgeDistance2 = edgeDistance;
                    edgeDistance = distance;
                } else if (distance < edgeDistance2) {
                    edgeDistance2 = distance;
                }
            }
        }

        float edgeValue = cellEdgeValue(edgeDistance, edgeDistance2);
        float shapeNoise = getShape(x, y, edgeValue);
        return edgeValue * shapeNoise;
    }

    @Override
    public long getNearestCenter(float x, float z) {
        float ox = warp.getOffsetX(0, x, z);
        float oz = warp.getOffsetY(0, x, z);

        float px = x + ox;
        float py = z + oz;

        px *= frequency;
        py *= frequency;

        float centerX = px;
        float centerY = py;
        int xr = NoiseUtil.floor(px);
        int yr = NoiseUtil.floor(py);
        float edgeDistance = NumConstants.LARGE;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                int cx = xr + dx;
                int cy = yr + dy;
                Vec2f vec = NoiseUtil.cell(seed, cx, cy);

                float cxf = cx + vec.x * offsetAlpha;
                float cyf = cy + vec.y * offsetAlpha;
                float distance = distanceFunc.apply(cxf - px, cyf - py);

                if (distance < edgeDistance) {
                    edgeDistance = distance;
                    centerX = cxf;
                    centerY = cyf;
                }
            }
        }

        int conX = (int) (centerX / frequency);
        int conZ = (int) (centerY / frequency);
        return PosUtil.pack(conX, conZ);
    }

    @Override
    public float getDistanceToOcean(int cx, int cz, float dx, float dz) {
        float high = getDistanceToEdge(cx, cz, dx, dz);
        float low = 0;

        // perform a binary search between cx,cz and the cell's edges to find the
        // point where ocean becomes land
        for (int i = 0; i < 50; i++) {
            float mid = (low + high) / 2F;
            float x = cx + dx * mid;
            float z = cz + dz * mid;
            float edge = getEdgeValue(x, z);

            if (edge > controlPoints.shallowOcean) {
                low = mid;
            } else {
                high = mid;
            }

            if (high - low < 10) {
                break;
            }
        }
        return high;
    }

    @Override
    public float getDistanceToEdge(int cx, int cz, float dx, float dz) {
        float distance = continentScale * 4;

        for (int i = 0; i < 10; i++) {
            // check positions in direction dx,dz away from the continent center cx,cz
            // until we hit a new continent (the continent center coords will be different)
            float x = cx + dx * distance;
            float z = cz + dz * distance;
            long centerPos = getNearestCenter(x, z);
            int conX = PosUtil.unpackLeft(centerPos);
            int conZ = PosUtil.unpackRight(centerPos);

            // increment the distance in large steps
            distance += distance;

            if (conX != cx || conZ != cz) {
                // perform a binary search between continent center and x,z to find the
                // border point between the two continent cells

                float low = 0;
                float high = distance;

                for (int j = 0; j < 50; j++) {
                    float mid = (low + high) / 2F;
                    float px = cx + dx * mid;
                    float pz = cz + dz * mid;
                    centerPos = getNearestCenter(px, pz);
                    conX = PosUtil.unpackLeft(centerPos);
                    conZ = PosUtil.unpackRight(centerPos);

                    if (conX == cx && conZ == cz) {
                        low = mid;
                    } else {
                        high = mid;
                    }

                    // within 50 seams to be accurate enough
                    if (high - low < 50) {
                        break;
                    }
                }
                return high;
            }
        }

        return distance;
    }

    protected float cellIdentity(int seed, int cellX, int cellY) {
        float value = NoiseUtil.valCoord2D(seed, cellX, cellY);
        return NoiseUtil.map(value, -1, 1, 2);
    }

    protected float cellEdgeValue(float distance, float distance2) {
        EdgeFunc edge = EdgeFunc.DISTANCE_2_DIV;
        float value = edge.apply(distance, distance2);
        value = 1F - NoiseUtil.map(value, edge.min(), edge.max(), edge.range());
        if (value <= clampMin) {
            return 0F;
        }
        if (value >= clampMax) {
            return 1F;
        }
        return (value - clampMin) / clampRange;
    }

    // shape 'cuts' out some of the coast line to create sharper descents into the ocean (cliffs)
    // only apply to coastal areas and below
    protected float getShape(float x, float z, float edgeValue) {
        if (edgeValue >= controlPoints.inland) {
            return 1F;
        } else {
            // does this make sense ?!
            float alpha = (edgeValue / controlPoints.inland);
            return shape.getValue(0, x, z) * alpha;
        }
    }
}
