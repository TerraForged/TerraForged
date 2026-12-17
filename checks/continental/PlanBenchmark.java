import com.terraforged.mod.worldgen.noise.continent.continental.*;
import java.lang.management.ManagementFactory;

/** Cold drainage planning cost per tile: for tiles built next to existing ones, which share elevation samples, and
 * for isolated tiles built by a fresh planner. */
public class PlanBenchmark {
    public static void main(String[] args) {
        ContinentalField field = new ContinentalField();
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().threadId();
        double sink = 0;
        for (int round = 0; round < 4; round++) {
            int seed = 846731092 + round;
            long start = System.nanoTime();
            int samples = 0;
            for (int z = 0; z < 240; z++) for (int x = 0; x < 240; x++) { sink += field.elevation(seed, x * 96d, z * 384d); samples++; }
            double fieldNs = (System.nanoTime() - start) / (double) samples;
            DrainagePlanner planner = new DrainagePlanner(field);
            long bytes = bean.getThreadAllocatedBytes(thread);
            start = System.nanoTime();
            int tiles = 0;
            for (int tz = 0; tz < 6; tz++) for (int tx = 0; tx < 6; tx++) { sink += planner.get(seed, tx * 32, tz * 32).flow(700); tiles++; }
            double ms = (System.nanoTime() - start) / 1e6 / tiles;
            System.out.printf("round=%d fieldNsPerSample=%.1f coldPlanMsPerTile=%.2f allocatedKbPerTile=%d%n", round, fieldNs, ms, (bean.getThreadAllocatedBytes(thread) - bytes) / tiles / 1024);
        }
        for (int round = 0; round < 3; round++) {
            long start = System.nanoTime();
            for (int i = 0; i < 8; i++) sink += new DrainagePlanner(field).get(846731092, i * 4096 + round * 64, -i * 4096).flow(700);
            System.out.printf("round=%d isolatedColdPlanMsPerTile=%.2f%n", round, (System.nanoTime() - start) / 8e6);
        }
        System.out.println("checksum=" + sink + " (a tile serves about 171,000 chunks at normal preset scale)");
    }
}
