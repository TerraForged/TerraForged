import com.terraforged.mod.data.ModTerrains;
import com.terraforged.mod.worldgen.noise.*;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import java.util.*;
import java.util.concurrent.*;

public class SamplerCheck {
    public static NoiseGenerator create() throws Exception {
        TerrainLevels levels = new TerrainLevels();
        var field = TerrainLevels.class.getDeclaredField("noiseLevels");
        field.setAccessible(true);
        field.set(levels, new NoiseLevels(true, 1, 62, 22, 480, 128));
        return new NoiseGenerator(levels, ModTerrains.Factory.getDefault(null), ContinentMode.WATERSHED_V2);
    }
    public static void main(String[] args) throws Exception {
        NoiseGenerator generator = create();
        List<int[]> points = new ArrayList<>();
        for (int seed : new int[]{846731092, -17359241, 0}) for (int i = -16; i <= 16; i++) points.add(new int[]{seed, i * 1021, i * -647});
        for (int[] active : new int[][]{{846731092, -8274, -13445}, {846731092, -1034, -6619}, {-17359241, 5792, 2275}}) points.add(active);
        List<String> expected = new ArrayList<>();
        for (int[] point : points) expected.add(sample(generator, point));
        NoiseGenerator fresh = create();
        for (int i = points.size() - 1; i >= 0; i--) check(fresh, points.get(i), expected.get(i));
        for (int i = 0; i < 96; i++) sample(generator, new int[]{i % 2 == 0 ? 846731092 : -17359241, 100000 + i * 8192, -100000});
        try (ExecutorService workers = Executors.newFixedThreadPool(4)) {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < points.size(); i++) {
                int index = i;
                tasks.add(() -> { check(generator, points.get(index), expected.get(index)); return null; });
            }
            for (Future<Void> result : workers.invokeAll(tasks)) result.get();
        }
        pools(generator);
        System.out.println("actualSamplerCases=" + points.size() + " freshReversePressureConcurrent=passed");
    }
    private static void pools(NoiseGenerator generator) {
        var planner = new com.terraforged.mod.worldgen.noise.continent.continental.DrainagePlanner(new com.terraforged.mod.worldgen.noise.continent.continental.ContinentalField());
        var levels = generator.getTerrainLevels();
        NoiseSample sample = new NoiseSample();
        int count = 0;
        for (int tz = -3; tz <= 3; tz++) for (int tx = -3; tx <= 3; tx++) {
            var tile = planner.get(846731092, tx * 32, tz * 32);
            for (int z = 3; z < 35; z++) for (int x = 3; x < 35; x++) {
                int i = z * 38 + x;
                if (!Float.isFinite(tile.lakeLevel(i))) continue;
                int wx = (int) Math.round(tile.x(i) / levels.noiseLevels.frequency), wz = (int) Math.round(tile.z(i) / levels.noiseLevels.frequency);
                generator.sample(846731092, wx, wz, sample);
                if (!sample.terrainType.isLake()) continue;
                float water = levels.seaLevel + sample.baseNoise * levels.baseHeight;
                if (water <= sample.heightNoise * levels.maxY || !Float.isFinite(water)) throw new AssertionError("Invalid actual pool water");
                if (count++ == 0) System.out.println("poolWorld=" + wx + "," + wz + " water=" + water);
            }
        }
        if (count == 0) throw new AssertionError("No actual certified pools");
        System.out.println("actualPoolSamples=" + count);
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
