import com.terraforged.mod.worldgen.noise.continent.ContinentalNoise;
import com.terraforged.mod.worldgen.noise.continent.continental.*;
import com.terraforged.mod.worldgen.noise.*;
import java.nio.file.*;
import java.util.*;

/** Longitudinal profiles and block-level continuity of water down the steepest drops. */
public class Geometry {
    public static void main(String[] args) throws Exception {
        var profile = ContinentalNoise.class.getDeclaredMethod("longitudinalProfile", float.class, float.class, float.class, float.class, float.class, float.class, boolean.class);
        profile.setAccessible(true);
        var projection = ContinentalNoise.class.getDeclaredMethod("projectCurve", DrainageTile.class, int.class, int.class, boolean.class, double.class, double.class);
        projection.setAccessible(true);
        int cases = 0;
        for (float drop : new float[]{0, 11.99f, 12, 20, 100}) for (float position : new float[]{0, .5f, 1}) for (float width : new float[]{1.2f, 5, 10.5f}) for (boolean main : new boolean[]{true, false}) {
            float previous = 0, previousSlope = 0;
            for (int i = 0; i <= 2000; i++) {
                long packed = (long) profile.invoke(null, i / 2000f, drop, position, 96f, width, width, main);
                float value = Float.intBitsToFloat((int) (packed >>> 32)), slope = Float.intBitsToFloat((int) packed);
                if (!Float.isFinite(value) || value < previous || value > 1 || slope < 0 || i == 0 && value != 0 || i == 2000 && value != 1) throw new AssertionError("Invalid longitudinal profile");
                // The reported slope bounds the actual change, since bed depth is derived from it.
                if (value - previous > Math.max(slope, previousSlope) / 2000f * 1.05f + 1e-4f) throw new AssertionError("Profile slope understated");
                previous = value;
                previousSlope = slope;
            }
            cases++;
        }
        NoiseGenerator generator = SamplerCheck.create();
        var levels = generator.getTerrainLevels();
        double frequency = levels.noiseLevels.frequency;
        List<String> rows = new ArrayList<>();
        rows.add("seed,edge,world_x,world_z,ground,water,terrain");
        for (int seed : new int[]{846731092, -17359241, 0}) {
            DrainagePlanner planner = new DrainagePlanner(new ContinentalField());
            int edges = 0;
            List<Object[]> falls = new ArrayList<>();
            for (int tz = -4; tz <= 4; tz++) for (int tx = -4; tx <= 4; tx++) {
                DrainageTile tile = planner.get(seed, tx * 32, tz * 32);
                for (int z = 0; z < 32; z++) for (int x = 0; x < 32; x++) {
                    int i = tile.index(tx * 32 + x, tz * 32 + z);
                    if (!tile.river(i) || tile.ocean(i)) continue;
                    int parent = tile.parent(i);
                    edges++;
                    for (int endpoint : new int[]{i, parent}) {
                        long packed = (long) projection.invoke(null, tile, i, parent, tile.mainTributary(i), tile.riverX(endpoint), tile.riverZ(endpoint));
                        float distance = Float.intBitsToFloat((int) (packed >>> 32)), t = Float.intBitsToFloat((int) packed);
                        if (distance != 0 || t != (endpoint == i ? 0 : 1)) throw new AssertionError("Curve endpoint mismatch");
                    }
                    float drop = tile.waterLevel(i) - tile.waterLevel(parent);
                    if (drop < 0) throw new AssertionError("Water rises along drainage edge");
                    if (drop >= 12) falls.add(new Object[]{drop, tile, i});
                }
            }
            falls.sort((a, b) -> Float.compare((float) b[0], (float) a[0]));
            int checked = 0, columns = 0, pairs = 0;
            float steepest = 0;
            NoiseSample sample = new NoiseSample();
            for (Object[] fall : falls.subList(0, Math.min(40, falls.size()))) {
                DrainageTile tile = (DrainageTile) fall[1];
                int i = (int) fall[2], parent = tile.parent(i);
                if (tile.ocean(parent)) continue;
                int lastX = 0, lastZ = 0, lastWater = Integer.MAX_VALUE, lastSolid = 0;
                boolean first = true;
                for (int k = 0; k <= 4000; k++) {
                    double[] point = Curves.point(tile, i, parent, k / 4000d);
                    int wx = (int) Math.round(point[0] / frequency), wz = (int) Math.round(point[1] / frequency);
                    if (!first && wx == lastX && wz == lastZ) continue;
                    // Step one axis at a time so that consecutive columns always share a face.
                    int[][] path = !first && wx != lastX && wz != lastZ ? new int[][]{{wx, lastZ}, {wx, wz}} : new int[][]{{wx, wz}};
                    for (int[] column : path) {
                        generator.sample(seed, column[0], column[1], sample);
                        if (!sample.terrainType.isRiver() && !sample.terrainType.isLake()) throw new AssertionError("Dry column on a fall at " + column[0] + "," + column[1]);
                        int solid = levels.getHeight(levels.getScaledHeight(sample.heightNoise));
                        int water = levels.getHeight(levels.getScaledBaseLevel(sample.baseNoise));
                        if (water <= solid) throw new AssertionError("Fall column without water at " + column[0] + "," + column[1]);
                        if (!first) {
                            if (water > lastWater) throw new AssertionError("Water rises down a fall at " + column[0] + "," + column[1]);
                            // Water occupies (solid, water] in each column; a shared face needs the ranges to overlap.
                            if (Math.max(solid, lastSolid) >= Math.min(water, lastWater)) throw new AssertionError("Fall breaks between columns at " + column[0] + "," + column[1] + ": " + lastSolid + ".." + lastWater + " then " + solid + ".." + water);
                            steepest = Math.max(steepest, lastWater - water);
                            pairs++;
                        }
                        if (checked == 0) rows.add(String.format(Locale.ROOT, "%d,%d,%d,%d,%d,%d,%s", seed, checked, column[0], column[1], solid, water, sample.terrainType.getName()));
                        first = false;
                        lastX = column[0]; lastZ = column[1]; lastWater = water; lastSolid = solid;
                        columns++;
                    }
                }
                checked++;
            }
            System.out.printf(Locale.ROOT, "seed=%d activeEdges=%d fallEdges=%d largestDrop=%.1f fallsWalked=%d columns=%d adjacentPairs=%d steepestStepBlocks=%.0f brokenPairs=0%n",
                    seed, edges, falls.size(), falls.isEmpty() ? 0f : (float) falls.get(0)[0], checked, columns, pairs, steepest);
            if (checked == 0) throw new AssertionError("No falls to walk");
        }
        System.out.println("profileCases=" + cases);
        Path output = Path.of(args.length == 0 ? "build/river-profile.csv" : args[0]);
        Files.createDirectories(output.toAbsolutePath().getParent());
        Files.write(output, rows);
    }
}
