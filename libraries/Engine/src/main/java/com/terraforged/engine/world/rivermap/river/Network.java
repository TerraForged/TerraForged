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

import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.util.Boundsf;
import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.engine.world.rivermap.lake.Lake;
import com.terraforged.engine.world.rivermap.wetland.Wetland;
import com.terraforged.noise.source.Line;

import java.util.ArrayList;
import java.util.List;

public class Network {

    public static final Lake[] LAKE = new Lake[0];
    public static final Network[] NETWORKS = new Network[0];
    public static final Wetland[] WETLAND = new Wetland[0];

    private final Boundsf bounds;
    private final Lake[] lakes;
    private final Wetland[] wetlands;
    private final Network[] children;
    private final RiverCarver riverCarver;

    public Network(RiverCarver riverCarver, Lake[] lakes, Wetland[] wetlands, Network[] children, Boundsf bounds) {
        this.riverCarver = riverCarver;
        this.lakes = lakes;
        this.wetlands = wetlands;
        this.children = children;
        this.bounds = bounds;
    }

    public boolean contains(float x, float z) {
        return bounds.contains(x, z);
    }

    public void carve(Cell cell, float x, float z, float nx, float nz) {
        River river = riverCarver.river;
        RiverWarp warp = riverCarver.warp;
        float t = Line.distanceOnLine(x, z, river.x1, river.z1, river.x2, river.z2);

        final float px = x, pz = z, pt = t;
        if (warp.test(t)) {
            long offset = warp.getOffset(x, z, pt, river);
            x += PosUtil.unpackLeftf(offset);
            z += PosUtil.unpackRightf(offset);
            t = Line.distanceOnLine(x, z, river.x1, river.z1, river.x2, river.z2);
        }

        carveRiver(cell, px, pz, pt, x, z, t);

        carveWetlands(cell, x, z, nx, nz);

        carveLakes(cell, x, z, nx, nz);

        for (Network network : children) {
            network.carve(cell, x, z, nx, nz);
        }
    }

    public boolean overlaps(River river, float extend) {
        return overlaps(river, riverCarver, extend) || overlaps(river, children, extend);
    }

    private void carveRiver(Cell cell, float px, float pz, float pt, float x, float z, float t) {
        riverCarver.carve(cell, px, pz, pt, x, z, t);
    }

    private void carveWetlands(Cell cell, float x, float z, float nx, float nz) {
        for (Wetland wetland : wetlands) {
            wetland.apply(cell, x + nx, z + nz, x, z);
        }
    }

    private void carveLakes(Cell cell, float x, float z, float nx, float nz) {
        float lx = x + nx;
        float lz = z + nz;
        for (Lake lake : lakes) {
            lake.apply(cell, lx, lz);
        }
    }

    private static boolean overlaps(River river, RiverCarver riverCarver, float extend) {
        return riverCarver.river.intersects(river, extend);
    }

    private static boolean overlaps(River river, Network[] networks, float extend) {
        for (Network network : networks) {
            if (network.overlaps(river, extend)) {
                return true;
            }
        }
        return false;
    }

    public static Builder builder(RiverCarver carver) {
        return new Builder(carver);
    }

    public static class Builder {

        public final RiverCarver carver;
        public final List<Lake> lakes = new ArrayList<>();
        public final List<Wetland> wetlands = new ArrayList<>();
        public final List<Network.Builder> children = new ArrayList<>();

        private float minX, minZ, maxX, maxZ;

        private Builder(RiverCarver carver) {
            this.carver = carver;
            addBounds(carver.river);
        }

        public void addBounds(River river) {
            minX = min(minX, river.x1, river.x2);
            minZ = min(minZ, river.z1, river.z2);
            maxX = max(maxX, river.x1, river.x2);
            maxZ = max(maxZ, river.z1, river.z2);
        }

        public boolean overlaps(River river, Network.Builder parent, float extend) {
            if (parent == this) {
                float x1 = river.x1 - river.ndx * extend;
                float z1 = river.z1 - river.ndz * extend;
                float x2 = river.x1 + river.dx * 0.5F;
                float z2 = river.z1 + river.dz * 0.5F;

                River other = carver.river;
                if (Line.intersect(x1, z1, x2, z2, other.x1, other.z1, other.x2, other.z2)) {
                    return true;
                }
            } else if (Network.overlaps(river, carver, extend)) {
                return true;
            }


            if (parent != null && parent != this && Network.overlaps(river, carver, extend)) {
                return true;
            }

            for (Network.Builder branch : children) {
                if (branch.overlaps(river, parent, extend)) {
                    return true;
                }
            }
            return false;
        }

        public Network build() {
            return build(recordBounds(Boundsf.builder()).build());
        }

        private Network build(Boundsf bounds) {
            return new Network(
                    carver,
                    lakes.toArray(LAKE),
                    wetlands.toArray(WETLAND),
                    children.stream().map(child -> child.build(Boundsf.NONE)).toArray(Network[]::new),
                    bounds
            );
        }

        private Boundsf.Builder recordBounds(Boundsf.Builder builder) {
            builder.record(carver.river.minX, carver.river.minZ);
            builder.record(carver.river.maxX, carver.river.maxZ);
            for (Builder child : children) {
                child.recordBounds(builder);
            }
            for (Lake lake : lakes) {
                lake.recordBounds(builder);
            }
            for (Wetland wetland : wetlands) {
                wetland.recordBounds(builder);
            }
            return builder;
        }

        private static float min(float min, float... values) {
            for (float v : values) {
                min = Math.min(min, v);
            }
            return min;
        }

        private static float max(float max, float... values) {
            for (float v : values) {
                max = Math.max(max, v);
            }
            return max;
        }
    }
}
