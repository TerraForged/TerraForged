package com.terraforged.engine.world.continent.advanced;

import com.terraforged.engine.Seed;
import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.concurrent.Resource;
import com.terraforged.engine.settings.WorldSettings;
import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.continent.SimpleContinent;
import com.terraforged.engine.world.rivermap.Rivermap;
import com.terraforged.noise.Module;
import com.terraforged.noise.Source;
import com.terraforged.noise.domain.Domain;
import com.terraforged.noise.source.Line;
import com.terraforged.noise.util.NoiseUtil;
import com.terraforged.noise.util.Vec2f;

public class AdvancedContinentGenerator extends AbstractContinent implements SimpleContinent {

    protected static final float CENTER_CORRECTION = 0.35F;

    protected final float frequency;
    protected final float variance;
    protected final int varianceSeed;
    protected final Domain warp;
    protected final Module cliffNoise;
    protected final Module bayNoise;

    public AdvancedContinentGenerator(Seed seed, GeneratorContext context) {
        super(seed, context);
        WorldSettings settings = context.settings.world;
        int tectonicScale = settings.continent.continentScale * 4;
        this.frequency = 1F / tectonicScale;
        this.varianceSeed = seed.next();
        this.variance = settings.continent.continentSizeVariance;
        this.warp = createWarp(seed, tectonicScale, settings.continent);
        this.cliffNoise = Source.build(seed.next(), continentScale / 2, 2).build(Source.SIMPLEX2)
                .clamp(0.1, 0.25)
                .map(0, 1)
                .freq(1 / frequency, 1 / frequency);
        this.bayNoise = Source.simplex(seed.next(), 100, 1)
                .scale(0.1).bias(0.9)
                .freq(1 / frequency, 1 / frequency);
    }

    @Override
    public void apply(Cell cell, float x, float y) {
        float wx = warp.getX(0, x, y);
        float wy = warp.getY(0, x, y);
        x = wx * frequency;
        y = wy * frequency;

        int xi = NoiseUtil.floor(x);
        int yi = NoiseUtil.floor(y);

        int cellX = xi;
        int cellY = yi;
        float cellPointX = x;
        float cellPointY = y;
        float nearest = Float.MAX_VALUE;

        for (int cy = yi - 1; cy <= yi + 1; cy++) {
            for (int cx = xi - 1; cx <= xi + 1; cx++) {
                Vec2f vec = NoiseUtil.cell(seed, cx, cy);

                float px = cx + vec.x * jitter;
                float py = cy + vec.y * jitter;
                float dist2 = Line.dist2(x, y, px, py);

                if (dist2 < nearest) {
                    cellPointX = px;
                    cellPointY = py;
                    cellX = cx;
                    cellY = cy;
                    nearest = dist2;
                }
            }
        }

        nearest = Float.MAX_VALUE;

        float sumX = 0;
        float sumY = 0;
        for (int cy = cellY - 1; cy <= cellY + 1; cy++) {
            for (int cx = cellX - 1; cx <= cellX + 1; cx++) {
                if (cx == cellX && cy == cellY) {
                    continue;
                }

                Vec2f vec = NoiseUtil.cell(seed, cx, cy);
                float px = cx + vec.x * jitter;
                float py = cy + vec.y * jitter;
                float dist2 = getDistance(x, y, cellPointX, cellPointY, px, py);

                sumX += px;
                sumY += py;

                if (dist2 < nearest) {
                    nearest = dist2;
                }
            }
        }

        if (shouldSkip(cellX, cellY)) {
            return;
        }

        cell.continentId = getCellValue(seed, cellX, cellY);
        cell.continentEdge = getDistanceValue(x, y, cellX, cellY, nearest);
        cell.continentX = getCorrectedContinentCentre(cellPointX, sumX / 8);
        cell.continentZ = getCorrectedContinentCentre(cellPointY, sumY / 8);
    }

    @Override
    public float getEdgeValue(float x, float z) {
        try (Resource<Cell> resource = Cell.getResource()) {
            Cell cell = resource.get();
            apply(cell, x, z);
            return cell.continentEdge;
        }
    }

    @Override
    public long getNearestCenter(float x, float z) {
        try (Resource<Cell> resource = Cell.getResource()) {
            Cell cell = resource.get();
            apply(cell, x, z);
            return PosUtil.pack(cell.continentX, cell.continentZ);
        }
    }

    @Override
    public Rivermap getRivermap(int x, int z) {
        return riverCache.getRivers(x, z);
    }

    protected Domain createWarp(Seed seed, int tectonicScale, WorldSettings.Continent continent) {
        int warpScale = NoiseUtil.round(tectonicScale * 0.225F);
        double strength = NoiseUtil.round(tectonicScale * 0.33F);

        return Domain.warp(
                Source.build(seed.next(), warpScale, continent.continentNoiseOctaves)
                        .gain(continent.continentNoiseGain)
                        .lacunarity(continent.continentNoiseLacunarity)
                        .build(Source.PERLIN2),
                Source.build(seed.next(), warpScale, continent.continentNoiseOctaves)
                        .gain(continent.continentNoiseGain)
                        .lacunarity(continent.continentNoiseLacunarity)
                        .build(Source.PERLIN2),
                Source.constant(strength)
        );
    }

    protected float getDistanceValue(float x, float y, int cellX, int cellY, float distance) {
        distance = getVariedDistanceValue(cellX, cellY, distance);
        distance = NoiseUtil.sqrt(distance);
        distance = NoiseUtil.map(distance, 0.05F, 0.25F, 0.2F);
        distance = getCoastalDistanceValue(x, y, distance);

        if (distance < controlPoints.inland && distance >= controlPoints.shallowOcean) {
            distance = getCoastalDistanceValue(x, y, distance);
        }

        return distance;
    }

    protected float getVariedDistanceValue(int cellX, int cellY, float distance) {
        if (variance > 0 && !isDefaultContinent(cellX, cellY)) {
            float sizeValue = getCellValue(varianceSeed, cellX, cellY);
            float sizeModifier = NoiseUtil.map(sizeValue, 0F, variance, variance);
            distance *= sizeModifier;
        }
        return distance;
    }

    protected float getCoastalDistanceValue(float x, float y, float distance) {
        if (distance > controlPoints.shallowOcean && distance < controlPoints.inland) {
            float alpha = distance / controlPoints.inland;
            float cliff = cliffNoise.getValue(0, x, y);
            distance = NoiseUtil.lerp(distance * cliff, distance, alpha);

            if (distance < controlPoints.shallowOcean) {
                distance = controlPoints.shallowOcean * bayNoise.getValue(0, x, y);
            }
        }
        return distance;
    }

    protected int getCorrectedContinentCentre(float point, float average) {
        point = NoiseUtil.lerp(point, average, CENTER_CORRECTION) / frequency;
        return (int) point;
    }

    protected static float midPoint(float a, float b) {
        return (a + b) * 0.5F;
    }

    protected static float getDistance(float x, float y, float ax, float ay, float bx, float by) {
        float mx = midPoint(ax, bx);
        float my = midPoint(ay, by);

        float dx = bx - ax;
        float dy = by - ay;

        float nx = -dy;
        float ny = dx;

        return getDistance2Line(x, y, mx, my, mx + nx, my + ny);
    }

    protected static float getDistance2Line(float x, float y, float ax, float ay, float bx, float by) {
        float dx = bx - ax;
        float dy = by - ay;
        float v = (x - ax) * dx + (y - ay) * dy;

        v /= dx * dx + dy * dy;

        float ox = ax + dx * v;
        float oy = ay + dy * v;

        return Line.dist2(x, y, ox, oy);
    }
}
