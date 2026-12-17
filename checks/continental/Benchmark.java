import com.terraforged.mod.worldgen.noise.NoiseGenerator;
import com.terraforged.mod.worldgen.noise.NoiseSample;
import java.lang.management.ManagementFactory;

public class Benchmark {
    private static final int SEED = 846731092;
    private static final int SAMPLES = 100000;
    private static volatile double checksum;

    public static void main(String[] args) throws Exception {
        NoiseGenerator generator = SamplerCheck.create();
        NoiseSample sample = new NoiseSample();
        int[] anchorsX = {-8274, -1034, 0, 0};
        int[] anchorsZ = {-13445, -6619, 0, 0};
        boolean oceanFound = false;
        boolean landFound = false;
        for (int z = -24576; z <= 24576 && (!oceanFound || !landFound); z += 4096) {
            for (int x = -24576; x <= 24576 && (!oceanFound || !landFound); x += 4096) {
                generator.sample(SEED, x, z, sample);
                boolean ocean = sample.heightNoise * generator.getTerrainLevels().maxY < generator.getTerrainLevels().seaLevel;
                if (ocean && !oceanFound) {
                    anchorsX[2] = x;
                    anchorsZ[2] = z;
                    oceanFound = true;
                } else if (!ocean && !sample.terrainType.isRiver() && !sample.terrainType.isLake() && !landFound) {
                    anchorsX[3] = x;
                    anchorsZ[3] = z;
                    landFound = true;
                }
            }
        }
        if (!oceanFound || !landFound) throw new AssertionError("Missing mixed terrain fixtures");
        int[] x = new int[1024];
        int[] z = new int[1024];
        int ocean = 0;
        int river = 0;
        int lake = 0;
        int land = 0;
        for (int i = 0; i < x.length; i++) {
            x[i] = anchorsX[i / 256] + (i % 16 - 8) * 8;
            z[i] = anchorsZ[i / 256] + (i / 16 % 16 - 8) * 8;
            generator.sample(SEED, x[i], z[i], sample);
            if (sample.terrainType.isLake()) lake++;
            else if (sample.terrainType.isRiver()) river++;
            else if (sample.heightNoise * generator.getTerrainLevels().maxY < generator.getTerrainLevels().seaLevel) ocean++;
            else land++;
        }
        if (river == 0 || ocean == 0 || land == 0) throw new AssertionError("Missing river/ocean/land samples");
        run(generator, sample, x, z);
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemorySupported()) throw new IllegalStateException("Thread allocation measurement unavailable");
        bean.setThreadAllocatedMemoryEnabled(true);
        long thread = Thread.currentThread().threadId();
        System.out.printf("fixtures=%d ocean=%d land=%d river=%d lake=%d warmup=%d%n", x.length, ocean, land, river, lake, SAMPLES);
        for (int pass = 0; pass < 3; pass++) {
            long allocation = bean.getThreadAllocatedBytes(thread);
            long start = System.nanoTime();
            run(generator, sample, x, z);
            long elapsed = System.nanoTime() - start;
            long bytes = bean.getThreadAllocatedBytes(thread) - allocation;
            System.out.printf("pass=%d samples=%d elapsedMs=%.3f allocatedBytes=%d bytesPerSample=%.3f checksum=%.5f%n", pass, SAMPLES, elapsed / 1e6, bytes, bytes / (double) SAMPLES, checksum);
        }
        // Drainage share of the sample: continent and river stages only, on heights captured beforehand.
        float[] heights = new float[x.length];
        for (int i = 0; i < x.length; i++) { generator.sample(SEED, x[i], z[i], sample); heights[i] = sample.heightNoise; }
        for (int pass = 0; pass < 4; pass++) {
            long start = System.nanoTime();
            double sum = 0;
            for (int i = 0; i < SAMPLES; i++) {
                int index = i * 2053 & 1023;
                generator.sampleContinentNoise(SEED, x[index], z[index], sample);
                sample.heightNoise = heights[index];
                generator.sampleRiverNoise(SEED, x[index], z[index], sample);
                sum += sample.heightNoise;
            }
            checksum = sum;
            if (pass > 0) System.out.printf("drainageOnly pass=%d samples=%d elapsedMs=%.3f nsPerSample=%.1f%n", pass, SAMPLES, (System.nanoTime() - start) / 1e6, (System.nanoTime() - start) / (double) SAMPLES);
        }
        NoiseGenerator fresh = SamplerCheck.create();
        long allocation = bean.getThreadAllocatedBytes(thread);
        long start = System.nanoTime();
        for (int i = 0; i < x.length; i++) fresh.sample(SEED, x[i], z[i], sample);
        long elapsed = System.nanoTime() - start;
        long bytes = bean.getThreadAllocatedBytes(thread) - allocation;
        System.out.printf("coldFixtureSweep samples=%d elapsedMs=%.3f allocatedBytes=%d%n", x.length, elapsed / 1e6, bytes);
        System.out.println("Diagnostic only: calling-thread allocation, mixed fixed patches, no full chunk generation or comparative speedup claim.");
    }

    private static void run(NoiseGenerator generator, NoiseSample sample, int[] x, int[] z) {
        double sum = 0;
        for (int i = 0; i < SAMPLES; i++) {
            int index = i * 2053 & 1023;
            generator.sample(SEED, x[index], z[index], sample);
            sum += sample.heightNoise + sample.riverNoise;
        }
        checksum = sum;
    }
}
