import com.terraforged.mod.worldgen.noise.INoiseGenerator;
import com.terraforged.mod.worldgen.noise.NoiseGenerator;

/**
 * Whole-chunk height generation throughput on one thread: the noise stage a server runs for every chunk.
 * Reports a first sweep over fresh chunks, which includes planning the drainage tiles they touch, and a
 * second sweep over neighbouring fresh chunks once those tiles are planned.
 */
public class ChunkBenchmark {
    private static final int SEED = 846731092;
    private static volatile double checksum;

    public static void main(String[] args) throws Exception {
        int[] anchorsX = {-8274, -1034, 20000, 3000000};
        int[] anchorsZ = {-13445, -6619, 9000, -2000000};
        for (boolean eroded : new boolean[]{false, true}) {
            NoiseGenerator base = SamplerCheck.create();
            INoiseGenerator generator = eroded ? base.withErosion() : base;
            sweep(generator, 1 << 20, 1 << 20, 12); // JIT warm-up far from the measured regions
            double cold = 0;
            double warm = 0;
            int chunks = 0;
            for (int i = 0; i < anchorsX.length; i++) {
                int cx = anchorsX[i] >> 4;
                int cz = anchorsZ[i] >> 4;
                long start = System.nanoTime();
                sweep(generator, cx, cz, 16);
                long middle = System.nanoTime();
                sweep(generator, cx + 16, cz, 16);
                long end = System.nanoTime();
                cold += (middle - start) / 1e6;
                warm += (end - middle) / 1e6;
                chunks += 256;
            }
            System.out.printf("erosion=%b chunksPerSweep=%d firstSweepMsPerChunk=%.3f plannedSweepMsPerChunk=%.3f checksum=%.4f%n",
                    eroded, chunks, cold / chunks, warm / chunks, checksum);
        }
        System.out.println("Diagnostic only: single thread, noise stage only, no block placement, features or lighting.");
        System.exit(0);
    }

    private static void sweep(INoiseGenerator generator, int chunkX, int chunkZ, int size) {
        double[] sum = new double[1];
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                generator.generate(SEED, chunkX + x, chunkZ + z, data -> sum[0] += data.getHeight().get(8, 8));
            }
        }
        checksum += sum[0];
    }
}
