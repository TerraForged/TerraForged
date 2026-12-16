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

import com.terraforged.engine.util.Variance;
import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.rivermap.Rivermap;
import com.terraforged.engine.world.rivermap.gen.GenWarp;
import com.terraforged.engine.world.rivermap.river.BaseRiverGenerator;
import com.terraforged.engine.world.rivermap.river.Network;
import com.terraforged.engine.world.rivermap.river.River;
import com.terraforged.engine.world.rivermap.river.RiverCarver;
import com.terraforged.engine.world.rivermap.river.RiverConfig;
import com.terraforged.engine.world.rivermap.river.RiverWarp;
import com.terraforged.noise.util.NoiseUtil;
import com.terraforged.noise.util.Vec2f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class FancyRiverGenerator extends BaseRiverGenerator<FancyContinentGenerator> {

    private static final float END_VALUE = 0.1F;
    private static final Variance MAIN_PADDING = Variance.of(0.05, 0.1);
    private static final Variance MAIN_JITTER = Variance.of(-0.2, 0.4);

    private final float freq;

    public FancyRiverGenerator(FancyContinentGenerator continent, GeneratorContext context) {
        super(continent, context);
        this.freq = 1F / context.settings.world.continent.continentScale;
    }

    @Override
    public Rivermap generateRivers(int x, int z, long id) {
        Random random = new Random(id + seed);
        GenWarp warp = new GenWarp((int) id, continentScale);

        List<Network> networks = new ArrayList<>(32);
        List<Network.Builder> roots = new ArrayList<>(16);

        for (Island island : continent.getSource().getIslands()) {
            generateRoots(continent.getSource(), island, random, warp, roots);

            for (Network.Builder river : roots) {
                networks.add(river.build());
            }

            roots.clear();
        }

        return new Rivermap(x, z, networks.toArray(Network.NETWORKS), warp);
    }

    private void generateRoots(FancyContinent continent, Island island, Random random, GenWarp warp, List<Network.Builder> roots) {
        Segment[] segments = island.getSegments();

        int lineCount = Math.max(1, 8 - island.getId());
        int endCount = Math.max(4, 12 - island.getId());

        for (int i = 0; i < segments.length; i++) {
            boolean end = i == 0 || i == segments.length - 1;
            Segment segment = segments[i];
            int riverCount = end ? lineCount - 1 : lineCount;
            collectSegmentRoots(continent, island, segment, riverCount, random, warp, roots);
        }

        Segment first = segments[0];
        collectPointRoots(continent, island, first.a, first.scaleA, endCount, random, warp, roots);

        Segment last = segments[segments.length - 1];
        collectPointRoots(continent, island, last.b, last.scaleB, endCount, random, warp, roots);
    }

    private void collectSegmentRoots(FancyContinent continent, Island island, Segment segment, int count, Random random, GenWarp warp, List<Network.Builder> roots) {
        float dx = segment.dx;
        float dy = segment.dy;
        float nx = dy / segment.length;
        float ny = -dx / segment.length;

        float stepSize = 1F / (count + 2);
        for (int i = 0; i < count; i++) {
            float progress = stepSize + stepSize * i;
            if (progress > 1) {
                return;
            }

            float startX = segment.a.x + dx * progress;
            float startZ = segment.a.y + dy * progress;
            float radiusScale = NoiseUtil.lerp(segment.scaleA, segment.scaleB, progress);
            float radius = island.coast() * radiusScale;

            int dir = random.nextBoolean() ? -1 : +1;

            float dirX = nx * dir + MAIN_JITTER.next(random);
            float dirZ = ny * dir + MAIN_JITTER.next(random);
            float scale = getExtendScale(island.getId(), startX, startZ, dirX, dirZ, radius, continent);

            if (scale == 0F) {
                continue;
            }

            float startPad = MAIN_PADDING.next(random);
            float x1 = startX + dir * dirX * radius * startPad;
            float y1 = startZ + dir * dirZ * radius * startPad;
            float x2 = startX + dirX * radius * scale;
            float y2 = startZ + dirZ * radius * scale;

            addRoot(x1, y1, x2, y2, main, random, warp, roots);
        }
    }

    private void collectPointRoots(FancyContinent continent, Island island, Vec2f vec, float radiusScale, int count, Random random, GenWarp warp, List<Network.Builder> roots) {
        float yawStep = NoiseUtil.PI2 / count;
        float radius = island.coast() * radiusScale;

        for (int i = 0; i < count; i++) {
            float yaw = yawStep * i;

            float dx = NoiseUtil.cos(yaw);
            float dz = NoiseUtil.sin(yaw);
            float scale = getExtendScale(island.getId(), vec.x, vec.y, dx, dz, radius, continent);

            if (scale == 0) {
                continue;
            }

            float startPad = MAIN_PADDING.next(random);
            float startX = vec.x + dx * startPad * radius;
            float startZ = vec.y + dz * startPad * radius;

            float endX = vec.x + dx * radius * scale;
            float endZ = vec.y + dz * radius * scale;

            if (continent.getValue(0, endX, endZ) > END_VALUE) {
                continue;
            }

            addRoot(startX, startZ, endX, endZ, main, random, warp, roots);
        }
    }

    private void addRoot(float x1, float z1, float x2, float z2, RiverConfig config, Random random, GenWarp warp, List<Network.Builder> roots) {
        River river = new River(x1 / freq, z1 / freq, x2 / freq, z2 / freq);
        if (riverOverlaps(river, null, roots)) {
            return;
        }

        RiverCarver.Settings settings = creatSettings(random);
        settings.fadeIn = config.fade;
        settings.valleySize = River.VALLEY_WIDTH * River.FORK_VALLEY.next(random);

        RiverWarp riverWarp = RiverWarp.create(0.1F, 0.85F, random);
        RiverCarver carver = new RiverCarver(river, riverWarp, config, settings, levels);

        Network.Builder network = Network.builder(carver);
        roots.add(network);

        generateForks(network, River.FORK_SPACING, fork, random, warp, roots, 0);

        generateWetlands(network, random);
    }

    private static float getExtendScale(int islandId, float startX, float startZ, float dx, float dz, float radius, FancyContinent continent) {
        float scale = 1F;

        for (int i = 0; i < 25; i++) {
            float x = startX + dx * radius * scale;
            float z = startZ + dz * radius * scale;
            long packed = continent.getValueId(x, z);

            if (PosUtil.unpackLeft(packed) != islandId) {
                return 0F;
            }

            if (PosUtil.unpackRightf(packed) < END_VALUE) {
                return scale;
            }

            scale += 0.075F;
        }

        return 0F;
    }
}
