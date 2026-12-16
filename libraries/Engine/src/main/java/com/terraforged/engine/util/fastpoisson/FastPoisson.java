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

import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.noise.util.NoiseUtil;
import com.terraforged.noise.util.Vec2f;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongLists;

import java.util.Random;

public class FastPoisson {

    public static final ThreadLocal<FastPoisson> LOCAL_POISSON = ThreadLocal.withInitial(FastPoisson::new);

    private final LongList chunk = new LongArrayList();
    private final LongIterSet region = new LongIterSet();

    public <Ctx> void visit(int seed, int chunkX, int chunkZ, Random random, FastPoissonContext context, Ctx ctx, Visitor<Ctx> visitor) {
        chunk.clear();
        region.clear();
        visit(seed, chunkX, chunkZ, random, context, region, chunk, ctx, visitor);
    }

    public static <Ctx> void visit(int seed, int chunkX, int chunkZ, Random random, FastPoissonContext context, LongIterSet region, LongList chunk, Ctx ctx, Visitor<Ctx> visitor) {
        int startX = chunkX << 4;
        int startZ = chunkZ << 4;

        // iterate region around chunk to collect nearby points
        collectPoints(seed, startX, startZ, context, region, chunk);

        // shuffle to disguise iteration order bias
        region.shuffle(random);
        LongLists.shuffle(chunk, random);

        // iterate chunk points and check for validity before passing to the visitor
        visitPoints(startX, startZ, region, chunk, context, ctx, visitor);
    }

    private static void collectPoints(int seed, int startX, int startZ, FastPoissonContext context, LongIterSet region, LongList chunk) {
        int halfRadius = context.radius / 2;
        int quarterRadius = context.radius / 4;
        int min = -halfRadius;
        int max = 15 + halfRadius;
        int cullX = startX - quarterRadius;
        int cullZ = startZ - quarterRadius;
        for (int dz = min; dz <= max; dz++) {
            for (int dx = min; dx <= max; dx++) {
                int x = startX + dx;
                int z = startZ + dz;

                long point = getPoint(seed, x, z, context);
                int px = PosUtil.unpackLeft(point);
                int pz = PosUtil.unpackRight(point);

                if (px < cullX || pz < cullZ) {
                    continue;
                }

                if (region.add(point) && inChunkBoundsLow(px, pz, startX, startZ, -1)) {
                    chunk.add(point);
                }
            }
        }
    }

    private static <Ctx> void visitPoints(int startX, int startZ, LongIterSet region, LongList chunk, FastPoissonContext context, Ctx ctx, Visitor<Ctx> visitor) {
        final int radius2 = context.radius2;
        final int halfRadius = context.radius / 2;
        for (int i = 0; i < chunk.size(); i++) {
            long point = chunk.getLong(i);

            int px = PosUtil.unpackLeft(point);
            int pz = PosUtil.unpackRight(point);

            // point has been culled already
            if (!region.contains(point)) {
                continue;
            }

            float noise = context.density.getValue(0, px, pz);
            float radius2f = radius2 * noise;
            if (checkNeighbours(startX, startZ, point, px, pz, halfRadius, radius2f, region)) {
                visitor.visit(px, pz, ctx);
            }
        }
    }

    private static boolean checkNeighbours(int startX, int startZ, long point, int x, int z, int halfRadius, float radius2, LongIterSet region) {
        region.reset();

        final int boundHigh = 16 + halfRadius;
        while (region.hasNext()) {
            long neighbour = region.nextLong();
            if (neighbour == LongIterSet.NULL) {
                return false;
            }

            // ignore self
            if (point == neighbour) {
                continue;
            }

            int px = PosUtil.unpackLeft(neighbour);
            int pz = PosUtil.unpackRight(neighbour);

            if (dist2(x, z, px, pz) > radius2) {
                continue;
            }

            if (!inChunkBoundsHigh(px, pz, startX, startZ, boundHigh)) {
                return false;
            }

            // safe to cull neighbour
            region.remove();
        }
        return true;
    }

    private static long getPoint(int seed, float x, float z, FastPoissonContext context) {
        x *= context.frequency;
        z *= context.frequency;

        int cellX = NoiseUtil.floor(x);
        int cellZ = NoiseUtil.floor(z);
        Vec2f vec = NoiseUtil.cell(seed, cellX, cellZ);

        // vec range is -0.5 to +0.5
        int px = NoiseUtil.floor((cellX + context.pad + vec.x * context.jitter) * context.scale);
        int pz = NoiseUtil.floor((cellZ + context.pad + vec.y * context.jitter) * context.scale);

        return PosUtil.pack(px, pz);
    }

    private static boolean inChunkBoundsLow(int px, int pz, int startX, int startZ, int min) {
        int dx = px - startX;
        int dz = pz - startZ;
        return dx > min && dx < 16 && dz > min && dz < 16;
    }

    private static boolean inChunkBoundsHigh(int px, int pz, int startX, int startZ, int max) {
        int dx = px - startX;
        int dz = pz - startZ;
        return dx > -1 && dx < max && dz > -1 && dz < max;
    }

    private static int dist2(int ax, int az, int bx, int bz) {
        int dx = ax - bx;
        int dz = az - bz;
        return dx * dx + dz * dz;
    }

    public interface Visitor<Ctx> {

        void visit(int x, int z, Ctx ctx);
    }
}
