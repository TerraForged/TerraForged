import com.terraforged.mod.data.ModTerrains;
import com.terraforged.mod.worldgen.noise.INoiseGenerator;
import com.terraforged.mod.worldgen.noise.NoiseGenerator;
import com.terraforged.mod.worldgen.terrain.TerrainCache;
import com.terraforged.mod.worldgen.terrain.TerrainData;
import com.terraforged.mod.worldgen.terrain.TerrainGenerator;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import net.minecraft.Util;
import net.minecraft.world.level.ChunkPos;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

/**
 * Compares chunk terrain generated one chunk at a time on the main thread with the same chunks requested
 * through TerrainCache from Minecraft's worker pool, where each worker queues several chunks before waiting.
 * Usage: Check [seed] [chunkX] [chunkZ] [size] [outputDir]
 */
public class Check {
    public static void main(String[] args) throws Exception {
        int seed = args.length > 0 ? Integer.parseInt(args[0]) : 846731092;
        int originX = args.length > 1 ? Integer.parseInt(args[1]) : 0;
        int originZ = args.length > 2 ? Integer.parseInt(args[2]) : 0;
        int size = args.length > 3 ? Integer.parseInt(args[3]) : 24;
        String output = args.length > 4 ? args[4] : null;

        var levels = TerrainLevels.DEFAULT.get().copy();
        var sequential = new TerrainGenerator(levels, noise(levels));
        float[][] expected = new float[size * size][];
        for (int i = 0; i < expected.length; i++) {
            expected[i] = heights(sequential.generate(seed, originX + i % size, originZ + i / size));
        }

        var cache = new TerrainCache(levels, noise(levels));
        var pool = (ExecutorService) Util.backgroundExecutor();
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < expected.length; i++) order.add(i);
        Collections.shuffle(order, new Random(1));

        float[][] actual = new float[expected.length][];
        List<Future<?>> tasks = new ArrayList<>();
        for (int i : order) {
            tasks.add(pool.submit(() -> {
                // Queue more chunks from this worker first, as chunk stages do, so that work is waiting on
                // the worker's own queue while it blocks on the chunk below.
                for (int k = 1; k <= 6; k++) {
                    int j = (i + k * 37) % expected.length;
                    cache.hint(seed, new ChunkPos(originX + j % size, originZ + j / size));
                }
                actual[i] = heights(cache.getNow(seed, new ChunkPos(originX + i % size, originZ + i / size)));
            }));
        }
        for (var task : tasks) task.get();

        if (output != null) {
            write(output + "/expected.bin", expected, size);
            write(output + "/actual.bin", actual, size);
        }

        int different = 0;
        float worst = 0;
        for (int i = 0; i < expected.length; i++) {
            float delta = 0;
            for (int j = 0; j < 256; j++) delta = Math.max(delta, Math.abs(expected[i][j] - actual[i][j]));
            if (delta > 0) different++;
            worst = Math.max(worst, delta);
        }

        String runtime = "Java " + Runtime.version().feature() + ", " + Runtime.getRuntime().availableProcessors() + " processors";
        if (different > 0) {
            System.out.println("FAILED on " + runtime + ": " + different + " of " + expected.length
                    + " chunks differ from sequential generation, worst column off by " + worst + " blocks");
            System.exit(1);
        }
        System.out.println("Concurrent terrain matches sequential generation for " + expected.length + " chunks on " + runtime);
        System.exit(0);
    }

    private static INoiseGenerator noise(TerrainLevels levels) {
        return new NoiseGenerator(levels, ModTerrains.Factory.getDefault(null)).withErosion();
    }

    private static float[] heights(TerrainData data) {
        float[] heights = new float[256];
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) heights[z * 16 + x] = data.getHeight().get(x, z);
        }
        return heights;
    }

    private static void write(String file, float[][] chunks, int size) throws IOException {
        try (var out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file)))) {
            for (int z = 0; z < size * 16; z++) {
                for (int x = 0; x < size * 16; x++) {
                    out.writeFloat(chunks[(z >> 4) * size + (x >> 4)][(z & 15) * 16 + (x & 15)]);
                }
            }
        }
    }
}
