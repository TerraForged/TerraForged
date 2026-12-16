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
import com.terraforged.engine.world.heightmap.Levels;
import com.terraforged.engine.world.terrain.TerrainType;
import com.terraforged.engine.world.terrain.populator.TerrainPopulator;
import com.terraforged.noise.Source;
import com.terraforged.noise.func.CurveFunc;
import com.terraforged.noise.func.SCurve;
import com.terraforged.noise.source.Line;
import com.terraforged.noise.util.NoiseUtil;

import java.util.Random;

public class RiverCarver extends TerrainPopulator implements Comparable<RiverCarver> {

    public final boolean main;
    private final boolean connecting;

    private final float fade;
    private final float fadeInv;
    private final Range bedWidth;
    private final Range banksWidth;
    private final Range valleyWidth;

    private final Range bedDepth;
    private final Range banksDepth;
    private final float waterLine;

    public final River river;
    public final RiverWarp warp;
    public final RiverConfig config;
    public final CurveFunc valleyCurve;

    public RiverCarver(River river, RiverWarp warp, RiverConfig config, Settings settings, Levels levels) {
        super(TerrainType.RIVER, Source.ZERO, Source.ZERO, 1F);

        this.fade = settings.fadeIn;
        this.fadeInv = 1F / settings.fadeIn;
        this.bedWidth = new Range(0.5F * 0.5F, config.bedWidth * config.bedWidth);
        this.banksWidth = new Range(1.25F * 1.25F, config.bankWidth * config.bankWidth);
        this.valleyWidth = new Range(settings.valleySize * settings.valleySize, settings.valleySize * settings.valleySize);

        this.river = river;
        this.warp = warp;
        this.config = config;
        this.main = config.main;
        this.connecting = settings.connecting;
        this.waterLine = levels.water;
        this.bedDepth = new Range(levels.water, config.bedHeight);
        this.banksDepth = new Range(config.minBankHeight, config.maxBankHeight);

        this.valleyCurve = settings.valleyCurve;
    }

    @Override
    public void apply(Cell cell, float x, float z) {

    }

    @Override
    public int compareTo(RiverCarver o) {
        return Integer.compare(config.order, o.config.order);
    }

    public void carve(Cell cell, float px, float pz, float pt, float x, float z, float t) {
        float d2 = getDistance2(x, z, t);
        float pd2 = getDistance2(px, pz, pt);
        float valleyAlpha = getDistanceAlpha(pt, Math.min(d2, pd2), valleyWidth);
        if (valleyAlpha == 0F) {
            return;
        }

        float bankHeight = getScaledSize(t, banksDepth);
        valleyAlpha = valleyCurve.apply(valleyAlpha);
        cell.riverMask = Math.min(cell.riverMask, 1 - valleyAlpha);
        cell.value = Math.min(NoiseUtil.lerp(cell.value, bankHeight, valleyAlpha), cell.value);

        // todo check if this is necessary
        // is a branching river and x,z is past the connecting point
        if (connecting && t > 1F) {
//            return;
        }

        float mouthModifier = getMouthModifier(cell);
        float bedHeight = getScaledSize(t, bedDepth);
        float banksAlpha = getDistanceAlpha(t, d2 * mouthModifier, banksWidth);// * getMouthModifier(cell);
        if (banksAlpha == 0) {
            return;
        }

        if (cell.value > bedHeight) {
            cell.value = Math.min(NoiseUtil.lerp(cell.value, bedHeight, banksAlpha), cell.value);
            tag(cell, bedHeight);
        }

        float bedAlpha = getDistanceAlpha(t, d2, bedWidth);
        if (bedAlpha != 0 && cell.value > bedHeight) {
            cell.value = NoiseUtil.lerp(cell.value, bedHeight, bedAlpha);
            tag(cell, bedHeight);
        }
    }

    public RiverConfig createForkConfig(float t, Levels levels) {
        int bedHeight = levels.scale(getScaledSize(t, this.bedDepth));
        int bedWidth = (int) Math.round(Math.sqrt(getScaledSize(t, this.bedWidth)) * 0.75);
        int bankWidth = (int) Math.round(Math.sqrt(getScaledSize(t, this.banksWidth)) * 0.75);

        bedWidth = Math.max(1, bedWidth);
        bankWidth = Math.max(bedWidth + 1, bankWidth);

        return config.createFork(bedHeight, bedWidth, bankWidth, levels);
    }

    private float getDistance2(float x, float y, float t) {
        if (t <= 0) {
            return Line.dist2(x, y, river.x1, river.z1);
        } else if (t >= 1) {
            return Line.dist2(x, y, river.x2, river.z2);
        } else {
            float px = river.x1 + t * river.dx;
            float py = river.z1 + t * river.dz;
            return Line.dist2(x, y, px, py);
        }
    }

    private float getDistanceAlpha(float t, float dist2, Range range) {
        float size2 = getScaledSize(t, range);
        if (dist2 >= size2) {
            return 0F;
        }
        return 1F - dist2 / size2;
    }

    private float getScaledSize(float t, Range range) {
        if (t < 0) {
            return range.min;
        }
        if (t > 1) {
            return range.max;
        }
        if (range.min == range.max) {
            return range.min;
        }
        if (t >= fade) {
            return range.max;
        }
        return NoiseUtil.lerp(range.min, range.max, t * fadeInv);
    }

    private void tag(Cell cell, float bedHeight) {
        // don't tag as river if the current one overrides it and the cell value is above water level
        // or below the riverbed height at this position
        if (cell.terrain.overridesRiver() && (cell.value < bedHeight || cell.value > waterLine)) {
            return;
        }

        cell.erosionMask = true;

        if (cell.value <= waterLine) {
            cell.terrain = TerrainType.RIVER;
        }
    }

    private static float getMouthModifier(Cell cell) {
        float modifier = NoiseUtil.map(cell.continentEdge, 0F, 0.5F, 0.5F);
        modifier *= modifier;
        return modifier;
    }

    public static class Settings {

        public float valleySize = River.VALLEY_WIDTH;
        public float fadeIn = 0.7F;
        public boolean connecting = false;
        public CurveFunc valleyCurve = new SCurve(2, -0.5F);
    }

    public static CurveFunc getValleyType(Random random) {
        int value = random.nextInt(100);
        if (value < 5) {
            // 'collapsed valley'
            return new SCurve(0.4F, 1F);
        }

        if (value < 30) {
            // 'close' valley
            return new SCurve(4, 5);
        }

        if (value < 50) {
            // shallow 'close' valley
            return new SCurve(3, 0.25F);
        }

        // normal valley
        return new SCurve(2, -0.5F);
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

    private static RiverCarver.Settings creatSettings(Random random) {
        RiverCarver.Settings settings = new RiverCarver.Settings();
        settings.valleyCurve = RiverCarver.getValleyType(random);
        return settings;
    }
}
