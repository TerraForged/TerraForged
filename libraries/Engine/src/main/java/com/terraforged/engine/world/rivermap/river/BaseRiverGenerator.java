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
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.continent.Continent;
import com.terraforged.engine.world.heightmap.Levels;
import com.terraforged.engine.world.rivermap.RiverGenerator;
import com.terraforged.engine.world.rivermap.Rivermap;
import com.terraforged.engine.world.rivermap.gen.GenWarp;
import com.terraforged.engine.world.rivermap.lake.Lake;
import com.terraforged.engine.world.rivermap.lake.LakeConfig;
import com.terraforged.engine.world.rivermap.wetland.Wetland;
import com.terraforged.engine.world.rivermap.wetland.WetlandConfig;
import com.terraforged.noise.util.NoiseUtil;
import com.terraforged.noise.util.Vec2f;

import java.util.Collections;
import java.util.List;
import java.util.Random;

public abstract class BaseRiverGenerator<T extends Continent> implements RiverGenerator {

    protected final int count;
    protected final int continentScale;
    protected final float minEdgeValue;
    protected final int seed;
    protected final LakeConfig lake;
    protected final RiverConfig main;
    protected final RiverConfig fork;
    protected final WetlandConfig wetland;
    protected final T continent;
    protected final Levels levels;

    public BaseRiverGenerator(T continent, GeneratorContext context) {
        this.continent = continent;
        this.levels = context.levels;
        this.continentScale = context.settings.world.continent.continentScale;
        this.minEdgeValue = context.settings.world.controlPoints.inland;

        seed = context.seed.root() + context.settings.rivers.seedOffset;

        count = context.settings.rivers.riverCount;

        main = RiverConfig.builder(context.levels)
                .bankHeight(context.settings.rivers.mainRivers.minBankHeight, context.settings.rivers.mainRivers.maxBankHeight)
                .bankWidth(context.settings.rivers.mainRivers.bankWidth)
                .bedWidth(context.settings.rivers.mainRivers.bedWidth)
                .bedDepth(context.settings.rivers.mainRivers.bedDepth)
                .fade(context.settings.rivers.mainRivers.fade)
                .length(5000)
                .main(true)
                .order(0)
                .build();

        fork = RiverConfig.builder(context.levels)
                .bankHeight(context.settings.rivers.branchRivers.minBankHeight, context.settings.rivers.branchRivers.maxBankHeight)
                .bankWidth(context.settings.rivers.branchRivers.bankWidth)
                .bedWidth(context.settings.rivers.branchRivers.bedWidth)
                .bedDepth(context.settings.rivers.branchRivers.bedDepth)
                .fade(context.settings.rivers.branchRivers.fade)
                .length(4500)
                .order(1)
                .build();

        wetland = new WetlandConfig(context.settings.rivers.wetlands);

        lake = LakeConfig.of(context.settings.rivers.lakes, context.levels);
    }

    @Override
    public Rivermap generateRivers(int x, int z, long id) {
        Random random = new Random(id + seed);
        GenWarp warp = new GenWarp((int) id, continentScale);

        List<Network.Builder> rivers = generateRoots(x, z, random, warp);

        Collections.shuffle(rivers, random);
        for (Network.Builder root : rivers) {
            generateForks(root, River.MAIN_SPACING, fork, random, warp, rivers, 0);
        }

        for (Network.Builder river : rivers) {
            generateWetlands(river, random);
        }

        Network[] networks = rivers.stream().map(Network.Builder::build).toArray(Network[]::new);

        return new Rivermap(x, z, networks, warp);
    }

    public List<Network.Builder> generateRoots(int x, int z, Random random, GenWarp warp) {
        return Collections.emptyList();
    }

    public void generateForks(Network.Builder parent, Variance spacing, RiverConfig config, Random random, GenWarp warp, List<Network.Builder> rivers, int depth) {
        if (depth > 2) {
            return;
        }

        float length = 0.44F * parent.carver.river.length;
        if (length < 300) {
            return;
        }

        int direction = random.nextBoolean() ? 1 : -1;
        for (float offset = 0.25F; offset < 0.9F; offset += spacing.next(random)) {
            for (boolean attempt = true; attempt; attempt = false) {
                direction = -direction;

                float parentAngle = parent.carver.river.getAngle();
                float forkAngle = direction * NoiseUtil.PI2 * River.FORK_ANGLE.next(random);
                float angle = parentAngle + forkAngle;

                float dx = NoiseUtil.sin(angle);
                float dz = NoiseUtil.cos(angle);

                long v1 = parent.carver.river.pos(offset);
                float x1 = PosUtil.unpackLeftf(v1);
                float z1 = PosUtil.unpackRightf(v1);
                if (continent.getEdgeValue(x1, z1) < minEdgeValue) {
                    continue;
                }

                float x2 = x1 - dx * length;
                float z2 = z1 - dz * length;
                if (continent.getEdgeValue(x2, z2) < minEdgeValue) {
                    continue;
                }

                RiverConfig forkConfig = parent.carver.createForkConfig(offset, levels);
                River river = new River(x2, z2, x1, z1);
                if (riverOverlaps(river, parent, rivers)) {
                    continue;
                }

                float valleyWidth = River.VALLEY_WIDTH * River.FORK_VALLEY.next(random);
                RiverCarver.Settings settings = creatSettings(random);
                settings.connecting = true;
                settings.fadeIn = config.fade;
                settings.valleySize = valleyWidth;

                RiverWarp forkWarp = parent.carver.warp.createChild(0.15F, 0.75F, 0.65F, random);
                RiverCarver fork = new RiverCarver(river, forkWarp, forkConfig, settings, levels);

                Network.Builder builder = Network.builder(fork);

                parent.children.add(builder);

                generateForks(builder, River.FORK_SPACING, config, random, warp, rivers, depth + 1);
            }
        }

        addLake(parent, random, warp);
    }

    public void generateAdditionalLakes(int x, int z, Random random, List<Network.Builder> roots, List<RiverCarver> rivers, List<Lake> lakes) {
        float size = 150;
        Variance sizeVariance = Variance.of(1F, 0.25F);
        Variance angleVariance = Variance.of(1.99F, 0.02F);
        Variance distanceVariance = Variance.of(0.6F, 0.3F);
        for (int i = 1; i < roots.size(); i++) {
            Network.Builder a = roots.get(i - 1);
            Network.Builder b = roots.get(i);
            float angle = 0;// (a.angle + b.angle) / angleVariance.next(random);
            float dx = NoiseUtil.sin(angle);
            float dz = NoiseUtil.cos(angle);
            float distance = distanceVariance.next(random);
            float lx = x + dx * a.carver.river.length * distance;
            float lz = z + dz * a.carver.river.length * distance;
            float variance = sizeVariance.next(random);
            Vec2f center = new Vec2f(lx, lz);
            if (lakeOverlaps(center, size, rivers)) {
                continue;
            }
            lakes.add(new Lake(center, size, variance, lake));
        }
    }

    public void generateWetlands(Network.Builder builder, Random random) {
        int skip = random.nextInt(wetland.skipSize);

        if (skip == 0) {
            float width = wetland.width.next(random);
            float length = wetland.length.next(random);
            float riverLength = builder.carver.river.length();

            float startPos = random.nextFloat() * 0.75F;
            float endPos = startPos + (random.nextFloat() * (length / riverLength));

            long start = builder.carver.river.pos(startPos);
            long end = builder.carver.river.pos(endPos);

            float x1 = PosUtil.unpackLeftf(start);
            float z1 = PosUtil.unpackRightf(start);
            float x2 = PosUtil.unpackLeftf(end);
            float z2 = PosUtil.unpackRightf(end);

            builder.wetlands.add(new Wetland(random.nextInt(), new Vec2f(x1, z1), new Vec2f(x2, z2), width, levels));
        }

        for (Network.Builder child : builder.children) {
            generateWetlands(child, random);
        }
    }

    public void addLake(Network.Builder branch, Random random, GenWarp warp) {
        if (random.nextFloat() <= lake.chance) {
            float lakeSize = lake.sizeMin + random.nextFloat() * lake.sizeRange;
            float cx = branch.carver.river.x1;
            float cz = branch.carver.river.z1;
            if (lakeOverlapsOther(cx, cz, lakeSize, branch.lakes)) {
                return;
            }
            branch.lakes.add(new Lake(new Vec2f(cx, cz), lakeSize, 1, lake));
        }
    }

    public boolean riverOverlaps(River river, Network.Builder parent, List<Network.Builder> rivers) {
        for (Network.Builder other : rivers) {
            if (other.overlaps(river, parent, 250F)) {
                return true;
            }
        }
        return false;
    }

    public boolean lakeOverlaps(Vec2f lake, float size, List<RiverCarver> rivers) {
        for (RiverCarver other : rivers) {
            if (!other.main && other.river.overlaps(lake, size)) {
                return true;
            }
        }
        return false;
    }

    public boolean lakeOverlapsOther(float x, float z, float size, List<Lake> lakes) {
        float dist2 = size * size;
        for (Lake other : lakes) {
            if (other.overlaps(x, z, dist2)) {
                return true;
            }
        }
        return false;
    }

    public static RiverCarver create(float x1, float z1, float x2, float z2, RiverConfig config, Levels levels, Random random) {
        River river = new River(x1, z1, x2, z2);
        RiverWarp warp = RiverWarp.create(0.35F, random);

        float valleyWidth = River.VALLEY_WIDTH * River.MAIN_VALLEY.next(random);

        RiverCarver.Settings settings = creatSettings(random);
        settings.connecting = false;
        settings.fadeIn = config.fade;
        settings.valleySize = valleyWidth;

        return new RiverCarver(river, warp, config, settings, levels);
    }

    public static RiverCarver createFork(float x1, float z1, float x2, float z2, float valleyWidth, RiverConfig config, Levels levels, Random random) {
        River river = new River(x1, z1, x2, z2);

        RiverWarp warp = RiverWarp.create(0.4F, random);

        RiverCarver.Settings settings = creatSettings(random);
        settings.connecting = true;
        settings.fadeIn = config.fade;
        settings.valleySize = valleyWidth;

        return new RiverCarver(river, warp, config, settings, levels);
    }

    public static RiverCarver.Settings creatSettings(Random random) {
        RiverCarver.Settings settings = new RiverCarver.Settings();
        settings.valleyCurve = RiverCarver.getValleyType(random);
        return settings;
    }
}
