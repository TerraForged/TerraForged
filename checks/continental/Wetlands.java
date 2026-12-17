import com.terraforged.mod.worldgen.noise.NoiseGenerator;
import com.terraforged.mod.worldgen.noise.NoiseSample;
import com.terraforged.mod.worldgen.noise.continent.continental.ContinentalField;
import com.terraforged.mod.worldgen.noise.continent.continental.DrainagePlanner;
import com.terraforged.mod.worldgen.noise.continent.continental.DrainageTile;

/**
 * Samples block patches around planned wetland nodes and checks that marsh pools hold their water: every
 * column beside a pool is either water at no lower a level or ground at least as high as the pool surface.
 */
public class Wetlands {
    public static void main(String[] args) throws Exception {
        NoiseGenerator generator = SamplerCheck.create();
        var levels = generator.getTerrainLevels();
        double frequency = levels.noiseLevels.frequency;
        NoiseSample sample = new NoiseSample();
        for (int seed : new int[]{846731092, -17359241, 0}) {
            var planner = new DrainagePlanner(new ContinentalField());
            int landNodes = 0, wetNodes = 0, marshCells = 0, patches = 0;
            long columns = 0, wetColumns = 0, poolColumns = 0, leaks = 0, lowPools = 0;
            int size = 96;
            int[] surface = new int[size * size];
            boolean[] pool = new boolean[size * size];
            for (int tz = -3; tz <= 3; tz++) for (int tx = -3; tx <= 3; tx++) {
                DrainageTile tile = planner.get(seed, tx * 32, tz * 32);
                for (int z = 3; z < 35; z++) for (int x = 3; x < 35; x++) {
                    int i = z * DrainageTile.SIZE + x;
                    if (tile.ocean(i)) continue;
                    landNodes++;
                    if (!tile.wetland(i)) continue;
                    wetNodes++;
                    if (!tile.marshCell(i)) continue;
                    marshCells++;
                    if (marshCells % 5 != 0 || patches >= 120) continue;
                    patches++;
                    if (patches % 40 == 1) System.out.printf("  sample wetland at world %d,%d%n", Math.round(tile.x(i) / frequency), Math.round(tile.z(i) / frequency));
                    int cx = (int) Math.round((tile.x(i) + DrainageTile.STEP / 2.0) / frequency), cz = (int) Math.round((tile.z(i) + DrainageTile.STEP / 2.0) / frequency);
                    for (int dz = 0; dz < size; dz++) for (int dx = 0; dx < size; dx++) {
                        generator.sample(seed, cx + dx - size / 2, cz + dz - size / 2, sample);
                        int k = dz * size + dx;
                        boolean water = sample.riverNoise == 0 && (sample.terrainType.isRiver() || sample.terrainType.isLake() || sample.terrainType.isWetland());
                        float ground = levels.getScaledHeight(sample.heightNoise);
                        float level = water ? levels.getScaledBaseLevel(sample.baseNoise) : ground;
                        surface[k] = levels.getHeight(Math.max(level, ground));
                        pool[k] = water && sample.terrainType.isWetland();
                        columns++;
                        if (sample.terrainType.isWetland()) wetColumns++;
                        if (pool[k]) {
                            poolColumns++;
                            if (levels.getHeight(ground) >= levels.getHeight(level)) lowPools++;
                        }
                    }
                    for (int dz = 1; dz < size - 1; dz++) for (int dx = 1; dx < size - 1; dx++) {
                        int k = dz * size + dx;
                        if (!pool[k]) continue;
                        if (surface[k - 1] < surface[k] || surface[k + 1] < surface[k] || surface[k - size] < surface[k] || surface[k + size] < surface[k]) {
                            if (leaks++ < 3) System.out.printf("  leak at world %d,%d surface=%d neighbours=%d,%d,%d,%d pools=%b,%b,%b,%b%n", cx + dx - size / 2, cz + dz - size / 2, surface[k], surface[k - 1], surface[k + 1], surface[k - size], surface[k + size], pool[k - 1], pool[k + 1], pool[k - size], pool[k + size]);
                        }
                    }
                }
            }
            System.out.printf("seed=%d landNodes=%d wetlandNodes=%d (%.2f%%) marshCells=%d patches=%d columns=%d wetlandColumns=%d poolColumns=%d dryPools=%d leakingPoolColumns=%d%n",
                    seed, landNodes, wetNodes, 100.0 * wetNodes / landNodes, marshCells, patches, columns, wetColumns, poolColumns, lowPools, leaks);
            if (wetNodes == 0 || patches > 0 && poolColumns == 0) throw new AssertionError("No wetland generated for seed " + seed);
            if (leaks != 0) throw new AssertionError("Marsh pool water is not enclosed");
        }
    }
}
