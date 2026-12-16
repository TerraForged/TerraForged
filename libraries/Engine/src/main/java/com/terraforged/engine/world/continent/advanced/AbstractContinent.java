package com.terraforged.engine.world.continent.advanced;

import com.terraforged.engine.Seed;
import com.terraforged.engine.settings.WorldSettings;
import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.continent.SimpleContinent;
import com.terraforged.engine.world.continent.simple.SimpleRiverGenerator;
import com.terraforged.engine.world.heightmap.ControlPoints;
import com.terraforged.engine.world.rivermap.RiverCache;
import com.terraforged.noise.util.NoiseUtil;

public abstract class AbstractContinent implements SimpleContinent {

    protected final int seed;
    protected final int skippingSeed;

    protected final int continentScale;
    protected final float jitter;

    protected final boolean hasSkipping;
    protected final float skipThreshold;

    protected final RiverCache riverCache;
    protected final ControlPoints controlPoints;

    public AbstractContinent(Seed seed, GeneratorContext context) {
        WorldSettings settings = context.settings.world;

        this.seed = seed.next();
        this.skippingSeed = seed.next();
        this.continentScale = settings.continent.continentScale;
        this.jitter = settings.continent.continentJitter;

        this.skipThreshold = settings.continent.continentSkipping;
        this.hasSkipping = skipThreshold > 0;

        this.controlPoints = new ControlPoints(settings.controlPoints);
        this.riverCache = new RiverCache(new SimpleRiverGenerator(this, context));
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

    protected boolean isDefaultContinent(int cellX, int cellY) {
        return cellX == 0 && cellY == 0;
    }

    protected boolean shouldSkip(int cellX, int cellY) {
        if (hasSkipping && !isDefaultContinent(cellX, cellY)) {
            float skipValue = getCellValue(skippingSeed, cellX, cellY);
            return skipValue < skipThreshold;
        }
        return false;
    }

    protected static float getCellValue(int seed, int cellX, int cellY) {
        return 0.5F + NoiseUtil.valCoord2D(seed, cellX, cellY) * 0.5F;
    }
}
