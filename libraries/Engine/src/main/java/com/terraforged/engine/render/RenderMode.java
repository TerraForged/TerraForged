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

package com.terraforged.engine.render;

import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.concurrent.Resource;
import com.terraforged.engine.concurrent.pool.ObjectPool;
import com.terraforged.engine.world.heightmap.Levels;
import com.terraforged.engine.world.terrain.TerrainType;
import com.terraforged.noise.util.NoiseUtil;

import java.awt.*;

public enum RenderMode {
    BIOME_TYPE {
        @Override
        public void fill(Cell cell, float height, RenderBuffer buffer, RenderSettings context) {
            try (Resource<HSBBuf> buf = hsbBufs.get()) {
                float[] hsb = buf.get().hsb;

                if (cell.terrain == TerrainType.BEACH) {
                    hsb[0] = 0.15F;
                    hsb[1] = 0.55F;
                    hsb[2] = 1.00F;
                } else {
                    Color c = cell.biome.getColor();
                    Color.RGBtoHSB(c.getRed(), c.getGreen(), c.getBlue(), hsb);
                }

//                if (cell.terrain == context.terrain.wetlands) {
//                    hsb[0] = 1F;
//                    hsb[1] = 1F;
//                    hsb[2] = 0;
//                }

                color(buffer, hsb[0] * 100, hsb[1] * 100, hsb[2] * 100, height, 0.5F, context.levels);
            }
        }
    },
    ELEVATION {
        @Override
        public void fill(Cell cell, float height, RenderBuffer buffer, RenderSettings context) {
            float temp = cell.temperature;
            float moist = Math.min(temp, cell.moisture);
            float hue = 35 - (temp * (1 - moist)) * 25;
            color(buffer, hue, 70, 80, height, 0.3F, context.levels);
        }
    },
    TEMPERATURE {
        @Override
        public void fill(Cell cell, float height, RenderBuffer buffer, RenderSettings context) {
            if (cell.temperature < 0 || cell.temperature > 1) {
                System.out.println(cell.temperature);
            }
            float hue = hue(1F - cell.temperature, 8, 70);
            color(buffer, hue, 70, 80, height, 0.35F, context.levels);
        }
    },
    MOISTURE {
        @Override
        public void fill(Cell cell, float height, RenderBuffer buffer, RenderSettings context) {
            float hue = hue(cell.moisture, 64, 70);
            color(buffer, hue, 70, 80, height, 0.35F, context.levels);
        }
    },
    BIOME {
        @Override
        public void fill(Cell cell, float height, RenderBuffer buffer, RenderSettings context) {
            float hue = cell.biomeRegionId * 70;
            color(buffer, hue, 70, 80, height, 0.4F, context.levels);
        }
    },
    MACRO_NOISE {
        @Override
        public void fill(Cell cell, float height, RenderBuffer buffer, RenderSettings context) {
            float hue = hue(1 - cell.macroBiomeId, 64, 70);
            color(buffer, hue, 70, 70, height, 0.4F, context.levels);
        }
    },
    STEEPNESS {
        @Override
        public void fill(Cell cell, float height, RenderBuffer buffer, RenderSettings context) {
            float hue = hue(1 - cell.gradient, 64, 70);
            color(buffer, hue, 70, 70, height, 0.4F, context.levels);
        }
    },
    TERRAIN_TYPE {
        @Override
        public void fill(Cell cell, float height, RenderBuffer buffer, RenderSettings context) {
            float hue = 20 + (cell.terrain.getRenderHue() * 80);
            if (cell.terrain == TerrainType.COAST) {
                hue = 15;
            }
            if (cell.continentEdge < 0.01F) {
                hue = 70;
            }
            color(buffer, hue, 70, 70, height, 0.4F, context.levels);
        }
    },
    CONTINENT {
        @Override
        public void fill(Cell cell, float height, RenderBuffer buffer, RenderSettings context) {
            float hue = cell.continentId * 70;
            color(buffer, hue, 70, 70, height, 0.4F, context.levels);
        }
    },
    ;

    public abstract void fill(Cell cell, float height, RenderBuffer buffer, RenderSettings context);

    public void fillColor(Cell cell, float height, RenderBuffer buffer, RenderSettings context) {
        if (height <= context.levels.waterLevel) {
            float temp = cell.temperature;
            float tempDelta = temp > 0.5 ? temp - 0.5F : -(0.5F - temp);
            float tempAlpha = (tempDelta / 0.5F);
            float hueMod = 4 * tempAlpha;

            float depth = (context.levels.waterLevel - height) / (float) (90);
            float darkness = (1 - depth);
            float darknessMod = 0.5F + (darkness * 0.5F);
            buffer.color(60 - hueMod, 65, 90 * darknessMod);
        } else if (false) {
            if (cell.terrain.isCoast()) {
                color(buffer, 100F, 100F, 100F, 200,1F, context.levels);
            } else {
                color(buffer, 0, 0, 20F + 80F * cell.riverMask, 200, 1F, context.levels);
            }
        } else {
            fill(cell, height, buffer, context);
        }
    }

    private static float hue(float value, int steps, int max) {
        value = Math.round(value * (steps - 1));
        value /= (steps - 1);
        return value * max;
    }

    private static void color(RenderBuffer buffer, float hue, float saturation, float brightness, float height, float strength, Levels levels) {
        float value = NoiseUtil.clamp((height - levels.waterLevel) / (levels.worldHeight - levels.waterLevel), 0F, 1F);
        float shade = (1 - strength) + (value * strength);
        float sat = saturation * (1 - shade * 0.1F);
        float bri = brightness * shade;
        buffer.color(hue, sat, bri);
    }

    private static float brightness(float value, Cell cell, Levels levels, float strength) {
        if (cell.value <= levels.water) {
            return value;
        }
        float alpha = (cell.value - levels.water) / (1F - levels.water);
        alpha = (1 - strength) + (alpha * strength);
        return value * alpha;
    }

    private static final ObjectPool<HSBBuf> hsbBufs = new ObjectPool<>(5, HSBBuf::new);
}
