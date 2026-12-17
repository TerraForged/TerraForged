import com.terraforged.mod.worldgen.noise.continent.ContinentalNoise;
import com.terraforged.mod.worldgen.noise.continent.continental.*;
import com.terraforged.mod.worldgen.noise.*;
import java.nio.file.*;
import java.util.*;

public class Geometry {
    public static void main(String[] args) throws Exception {
        var progress = ContinentalNoise.class.getDeclaredMethod("longitudinalProgress", float.class, float.class, float.class, double.class, double.class);
        progress.setAccessible(true);
        var projection = ContinentalNoise.class.getDeclaredMethod("projectCurve", DrainageTile.class, int.class, int.class, double.class, double.class);
        projection.setAccessible(true);
        var waterLevel = ContinentalNoise.class.getDeclaredMethod("waterLevel", DrainageTile.class, int.class);
        waterLevel.setAccessible(true);
        int cases = 0;
        for (float drop : new float[]{0, 11.99f, 12, 20, 100}) for (float position : new float[]{.25f, .5f, .75f}) {
            float previous = -1;
            for (int i = 0; i <= 1000; i++) {
                float value = (float) progress.invoke(null, i / 1000f, drop, position, 96d, 96d);
                if (!Float.isFinite(value) || value < previous || value < 0 || value > 1 || i == 0 && value != 0 || i == 1000 && value != 1) throw new AssertionError("Invalid longitudinal profile");
                previous = value;
            }
            cases++;
        }
        int seed = 846731092;
        DrainagePlanner planner = new DrainagePlanner(new ContinentalField());
        int edges = 0, falls = 0, selected = -1;
        float largest = -1;
        DrainageTile target = null;
        for (int tz = -4; tz <= 4; tz++) for (int tx = -4; tx <= 4; tx++) {
            DrainageTile tile = planner.get(seed, tx * 32, tz * 32);
            for (int z = 0; z < 32; z++) for (int x = 0; x < 32; x++) {
                int i = tile.index(tx * 32 + x, tz * 32 + z), parent = tile.parent(i);
                if (parent < 0 || tile.flow(i) < 8 || tile.ocean(i)) continue;
                edges++;
                for (int endpoint : new int[]{i, parent}) {
                    long packed = (long) projection.invoke(null, tile, i, parent, tile.riverX(endpoint), tile.riverZ(endpoint));
                    float distance = Float.intBitsToFloat((int) (packed >>> 32)), t = Float.intBitsToFloat((int) packed);
                    if (distance != 0 || t != (endpoint == i ? 0 : 1)) throw new AssertionError("Curve endpoint mismatch");
                }
                float drop = (float) waterLevel.invoke(null, tile, i) - (float) waterLevel.invoke(null, tile, parent);
                if (drop < 0) throw new AssertionError("Water rises along drainage edge");
                if (drop < 12) continue;
                falls++;
                if (drop > largest) { largest = drop; selected = i; target = tile; }
            }
        }
        System.out.println("profileCases=" + cases + " activeEdges=" + edges + " waterfallEdges=" + falls + " largestDrop=" + largest);
        if (target == null) return;
        int parent = target.parent(selected);
        NoiseGenerator generator = SamplerCheck.create();
        double frequency = generator.getTerrainLevels().noiseLevels.frequency;
        double ax = target.riverX(selected), az = target.riverZ(selected), bx = target.riverX(parent), bz = target.riverZ(parent);
        double tx0 = target.tangentX(selected), tz0 = target.tangentZ(selected), tx1 = target.tangentX(parent), tz1 = target.tangentZ(parent);
        if (tx0 * (bx - ax) + tz0 * (bz - az) < 0) { tx0 = 0; tz0 = 0; }
        if (tx1 * (bx - ax) + tz1 * (bz - az) < 0) { tx1 = 0; tz1 = 0; }
        List<String> rows = new ArrayList<>();
        rows.add("t,world_x,world_z,ground,water,terrain");
        NoiseSample sample = new NoiseSample();
        float previousWater = Float.POSITIVE_INFINITY;
        for (int k = 0; k <= 200; k++) {
            double t = k / 200d, t2 = t * t, t3 = t2 * t;
            double x = ((2*t3-3*t2+1)*ax+(t3-2*t2+t)*tx0+(-2*t3+3*t2)*bx+(t3-t2)*tx1)/frequency;
            double z = ((2*t3-3*t2+1)*az+(t3-2*t2+t)*tz0+(-2*t3+3*t2)*bz+(t3-t2)*tz1)/frequency;
            generator.sample(seed, (int) Math.round(x), (int) Math.round(z), sample);
            float actualWater = generator.getTerrainLevels().seaLevel + sample.baseNoise * generator.getTerrainLevels().baseHeight;
            if (!sample.terrainType.isRiver() || actualWater > previousWater + .001f) throw new AssertionError("Actual waterfall profile rises or disconnects");
            previousWater = actualWater;
            rows.add(String.format(Locale.ROOT, "%.3f,%.3f,%.3f,%.5f,%.5f,%s", t,x,z,sample.heightNoise*generator.getTerrainLevels().maxY,generator.getTerrainLevels().seaLevel+sample.baseNoise*generator.getTerrainLevels().baseHeight,sample.terrainType.getName()));
        }
        Path output = Path.of(args.length == 0 ? "build/river-profile.csv" : args[0]);
        Files.createDirectories(output.toAbsolutePath().getParent());
        Files.write(output, rows);
        System.out.printf(Locale.ROOT,"waterfallEdgeWorld=%.3f,%.3f -> %.3f,%.3f position=%.3f profile=%s%n",ax/frequency,az/frequency,bx/frequency,bz/frequency,target.waterfallPosition(selected),output);
    }
}
