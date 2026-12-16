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

import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.continent.SimpleContinent;
import com.terraforged.engine.world.rivermap.gen.GenWarp;
import com.terraforged.engine.world.rivermap.river.BaseRiverGenerator;
import com.terraforged.engine.world.rivermap.river.Network;
import com.terraforged.engine.world.rivermap.river.River;
import com.terraforged.engine.world.rivermap.river.RiverCarver;
import com.terraforged.engine.world.rivermap.river.RiverWarp;
import com.terraforged.noise.util.NoiseUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class SimpleRiverGenerator extends BaseRiverGenerator<SimpleContinent> {

    public SimpleRiverGenerator(SimpleContinent continent, GeneratorContext context) {
        super(continent, context);
    }

    @Override
    public List<Network.Builder> generateRoots(int x, int z, Random random, GenWarp warp) {
        float start = random.nextFloat();
        float spacing = NoiseUtil.PI2 / count;
        float spaceVar = spacing * 0.75F;
        float spaceBias = -spaceVar / 2F;

        List<Network.Builder> roots = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            // variance randomizes the spacing of the 'spokes' so that rivers aren't perfectly spaced
            // angle is just one spoke on the wheel
            float variance = random.nextFloat() * spaceVar + spaceBias;
            float angle = start + spacing * i + variance;
            // direction vector
            float dx = NoiseUtil.sin(angle);
            float dz = NoiseUtil.cos(angle);

            // varies distance from continent center that the river starts
            float startMod = 0.05F + random.nextFloat() * 0.45F;
            float length = continent.getDistanceToOcean(x, z, dx, dz);
            float startDist = Math.max(400, startMod * length);

            // start and end points of the river
            float x1 = x + dx * startDist;
            float z1 = z + dz * startDist;
            float x2 = x + dx * length;
            float z2 = z + dz * length;

            // varies the valley width
            float valleyWidth = River.VALLEY_WIDTH * River.MAIN_VALLEY.next(random);
            River river = new River((int) x1, (int) z1, (int) x2, (int) z2);

            RiverCarver.Settings settings = creatSettings(random);
            settings.fadeIn = main.fade;
            settings.valleySize = valleyWidth;

            RiverWarp riverWarp = RiverWarp.create(0.1F, 0.85F, random);

            RiverCarver carver = new RiverCarver(river, riverWarp, main, settings, levels);
            Network.Builder branch = Network.builder(carver);

            roots.add(branch);

            addLake(branch, random, warp);
        }
        return roots;
    }
}
