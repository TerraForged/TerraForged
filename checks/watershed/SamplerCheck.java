import com.terraforged.mod.data.ModTerrains;
import com.terraforged.mod.worldgen.noise.*;
import com.terraforged.mod.worldgen.noise.continent.WatershedContinentNoise;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import java.util.*;
import java.util.concurrent.*;

public class SamplerCheck {
    public static NoiseGenerator create() {
        return new NoiseGenerator(new TerrainLevels(), ModTerrains.Factory.getDefault(null), ContinentMode.WATERSHED_V1);
    }

    public static void main(String[] args) throws Exception {
        NoiseGenerator generator = create();
        WatershedContinentNoise adapter = (WatershedContinentNoise) generator.getContinent();
        for (int seed : new int[]{846731092, -17359241}) {
            for (double x : new double[]{-10000000.25, -8192, -0.01, 0, 8192, 10000000.25}) {
                double z = -x * .71;
                double u = adapter.forwardX(seed, x, z);
                double v = adapter.forwardZ(seed, u, z);
                if (Math.abs(adapter.inverseX(seed, u, v) - x) > 1e-7 || Math.abs(adapter.inverseZ(seed, u, v) - z) > 1e-7) throw new AssertionError("Shear roundtrip");
            }
        }
        List<int[]> points = new ArrayList<>();
        for (int seed : new int[]{846731092, -17359241}) for (int i = -8; i <= 8; i++) points.add(new int[]{seed, i * 1021, i * -647});
        var planner = new com.terraforged.mod.worldgen.noise.continent.watershed.WatershedPlanner(8192);
        for (int seed : new int[]{846731092, -17359241}) {
            var plan = planner.get(seed, 0, 0);
            int river = -1;
            int lake = -1;
            for (int i = 0; i < plan.count(); i++) {
                if (plan.ocean(i)) continue;
                if (river < 0 || plan.flow(i) > plan.flow(river)) river = i;
                if (Float.isFinite(plan.lakeLevel(plan.x(i), plan.z(i))) && (lake < 0 || plan.filled(i) - plan.height(i) > plan.filled(lake) - plan.height(lake))) lake = i;
            }
            if (river < 0 || lake < 0) throw new AssertionError("No active river/lake test targets");
            for (int index : new int[]{river, lake, 0}) {
                double x = adapter.inverseX(seed, plan.x(index), plan.z(index));
                double z = adapter.inverseZ(seed, plan.x(index), plan.z(index));
                for (int delta : new int[]{-2, 0, 2}) points.add(new int[]{seed, (int) Math.round(x) + delta, (int) Math.round(z)});
            }
        }
        List<String> expected = new ArrayList<>();
        for (int[] point : points) expected.add(sample(generator, point));
        NoiseGenerator fresh = create();
        for (int i = points.size() - 1; i >= 0; i--) check(fresh, points.get(i), expected.get(i));
        for (int i = 0; i < 64; i++) sample(generator, new int[]{i % 2 == 0 ? 846731092 : -17359241, 100000 + i * 8192, -100000});
        try (ExecutorService workers = Executors.newFixedThreadPool(4)) {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < points.size(); i++) {
                int index = i;
                tasks.add(() -> { check(generator, points.get(index), expected.get(index)); return null; });
            }
            for (Future<Void> result : workers.invokeAll(tasks)) result.get();
        }
        lakeSpills(generator);
        System.out.println("actualSamplerCases=" + points.size() + " freshReversePressureConcurrent=passed shearRoundtrip=passed");
    }

    private static void lakeSpills(NoiseGenerator generator) {
        var adapter = (WatershedContinentNoise) generator.getContinent();
        var planner = new com.terraforged.mod.worldgen.noise.continent.watershed.WatershedPlanner(8192);
        var levels = generator.getTerrainLevels();
        NoiseSample sample = new NoiseSample();
        int checks = 0;
        for (int seed : new int[]{846731092, -17359241}) {
            var plan = planner.get(seed, 0, 0);
            for (int i = 0; i < plan.count(); i++) {
                float inputX = (float) adapter.inverseX(seed, plan.x(i) + plan.step() * .31, plan.z(i) + plan.step() * .47);
                float inputZ = (float) adapter.inverseZ(seed, plan.x(i) + plan.step() * .31, plan.z(i) + plan.step() * .47);
                double x = adapter.forwardX(seed, inputX, inputZ);
                double z = adapter.forwardZ(seed, x, inputZ);
                float spill = plan.lakeLevel(x, z);
                if (!Float.isFinite(spill)) continue;
                for (float ground : new float[]{80, 400}) {
                    adapter.sampleContinent(seed, inputX, inputZ, sample);
                    sample.heightNoise = ground / levels.maxY;
                    adapter.sampleRiver(seed, inputX, inputZ, sample);
                    float actual = sample.baseNoise * levels.baseHeight + levels.seaLevel;
                    if (Math.abs(actual - (spill + levels.seaLevel - 63)) > .0001f) throw new AssertionError("Adapter changed exact lake spill");
                    checks++;
                }
            }
        }
        if (checks == 0) throw new AssertionError("Vacuous lake regression");
        System.out.println("adapterLakeSpillCases=" + checks);
    }

    private static void check(NoiseGenerator generator, int[] point, String expected) {
        if (!sample(generator, point).equals(expected)) throw new AssertionError("Actual sampler nondeterminism " + Arrays.toString(point));
    }

    private static String sample(NoiseGenerator generator, int[] point) {
        NoiseSample sample = new NoiseSample();
        generator.sample(point[0], point[1], point[2], sample);
        for (float value : new float[]{sample.continentNoise, sample.baseNoise, sample.heightNoise, sample.riverNoise}) if (!Float.isFinite(value)) throw new AssertionError("Nonfinite sampler");
        return sample.continentCentre + ":" + Float.floatToRawIntBits(sample.continentNoise) + ":" + Float.floatToRawIntBits(sample.baseNoise) + ":" + Float.floatToRawIntBits(sample.heightNoise) + ":" + Float.floatToRawIntBits(sample.riverNoise) + ":" + sample.terrainType.getName();
    }
}
