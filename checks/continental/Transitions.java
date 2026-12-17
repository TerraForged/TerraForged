import com.terraforged.mod.worldgen.noise.*;
import com.terraforged.mod.worldgen.noise.continent.continental.*;
import java.util.*;

public class Transitions {
    public static void main(String[] args) throws Exception {
        var generator = SamplerCheck.create();
        var levels = generator.getTerrainLevels();
        var planner = new DrainagePlanner(new ContinentalField());
        int edges = 0, lakeEdges = 0, confluences = 0, upward = 0, gaps = 0, oceanGaps = 0;
        ContinentalField field = new ContinentalField();
        double largestRise = 0;
        for (int tz = -4; tz <= 4; tz++) for (int tx = -4; tx <= 4; tx++) {
            DrainageTile tile = planner.get(846731092, tx * 32, tz * 32);
            for (int z = 0; z < 32; z++) for (int x = 0; x < 32; x++) {
                int i = tile.index(tx * 32 + x, tz * 32 + z), p = tile.parent(i);
                if (p < 0 || tile.flow(i) < 8 || tile.ocean(i)) continue;
                boolean lake = Float.isFinite(tile.lakeLevel(p));
                int children = 0;
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                    int child = tile.index(tile.gridX(p) + dx, tile.gridZ(p) + dz);
                    if (tile.parent(child) == p && tile.flow(child) >= 8) children++;
                }
                if (lake && lakeEdges >= 40 || !lake && (children < 2 || confluences >= 40)) continue;
                if (lake) lakeEdges++; else confluences++;
                edges++;
                double ax = tile.riverX(i), az = tile.riverZ(i), bx = tile.riverX(p), bz = tile.riverZ(p);
                double tx0 = tile.tangentX(i), tz0 = tile.tangentZ(i), tx1 = tile.tangentX(p), tz1 = tile.tangentZ(p);
                if (tx0 * (bx-ax) + tz0 * (bz-az) < 0) { tx0=0; tz0=0; }
                if (tx1 * (bx-ax) + tz1 * (bz-az) < 0) { tx1=0; tz1=0; }
                double previous = Double.NaN;
                NoiseSample sample = new NoiseSample();
                for (int k = 0; k <= 100; k++) {
                    double t=k/100d,t2=t*t,t3=t2*t;
                    double wx=((2*t3-3*t2+1)*ax+(t3-2*t2+t)*tx0+(-2*t3+3*t2)*bx+(t3-t2)*tx1)/levels.noiseLevels.frequency;
                    double wz=((2*t3-3*t2+1)*az+(t3-2*t2+t)*tz0+(-2*t3+3*t2)*bz+(t3-t2)*tz1)/levels.noiseLevels.frequency;
                    generator.sample(846731092,(int)Math.round(wx),(int)Math.round(wz),sample);
                    if (!sample.terrainType.isRiver() && !sample.terrainType.isLake()) {
                        gaps++;
                        float raw = field.elevation(846731092, Math.round(wx)*levels.noiseLevels.frequency, Math.round(wz)*levels.noiseLevels.frequency);
                        if(raw <= 63) oceanGaps++;
                        if(gaps <= 8 || raw>63) System.out.printf(Locale.ROOT,"nonWater world=%.2f,%.2f grid=%d,%d t=%.2f raw=%.3f terrain=%s height=%.3f flow=%d parentFlow=%d lake=%s%n",wx,wz,tile.gridX(i),tile.gridZ(i),t,raw,sample.terrainType.getName(),sample.heightNoise*levels.maxY,tile.flow(i),tile.flow(p),lake);
                        previous=Double.NaN; continue;
                    }
                    double water=levels.seaLevel+sample.baseNoise*levels.baseHeight;
                    if (water>previous+.001) {
                        upward++;
                        if(water-previous>largestRise) { largestRise=water-previous; System.out.printf(Locale.ROOT,"rise=%.5f world=%.2f,%.2f grid=%d,%d t=%.2f lake=%s%n",largestRise,wx,wz,tile.gridX(i),tile.gridZ(i),t,lake); }
                    }
                    previous=water;
                }
            }
        }
        System.out.printf(Locale.ROOT,"transitionEdges=%d poolEntries=%d confluenceEntries=%d upwardSteps=%d largestRise=%.5f nonWaterSamples=%d%n",edges,lakeEdges,confluences,upward,largestRise,gaps);
        System.out.println("oceanNonWaterSamples=" + oceanGaps + " inlandNonWaterSamples=" + (gaps-oceanGaps));
        if (upward != 0 || gaps != oceanGaps) throw new AssertionError("Water transition rises or disconnects inland");
        if(edges==0)throw new AssertionError("No active transitions");
    }
}
