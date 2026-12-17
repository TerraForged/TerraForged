import com.terraforged.mod.data.ModTerrains;
import com.terraforged.mod.worldgen.noise.*;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;
import java.lang.management.ManagementFactory;

public class Atlas {
    public static void main(String[] args) throws Exception {
        Path output = Path.of(args.length == 0 ? "build/watershed-atlas" : args[0]);
        Files.createDirectories(output);
        TerrainLevels levels = new TerrainLevels();
        NoiseGenerator generator = new NoiseGenerator(levels, ModTerrains.Factory.getDefault(null), ContinentMode.WATERSHED_V1);
        NoiseSample sample = new NoiseSample();
        int seed = 846731092;
        var adapter = (com.terraforged.mod.worldgen.noise.continent.WatershedContinentNoise) generator.getContinent();
        com.sun.management.ThreadMXBean allocations = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long thread = Thread.currentThread().threadId();
        long before = allocations.isThreadAllocatedMemorySupported() ? allocations.getThreadAllocatedBytes(thread) : -1;
        long start = System.nanoTime();
        generator.sample(seed, 0, 0, sample);
        System.out.println("coldSampleNanos=" + (System.nanoTime() - start) + " allocatedBytes=" + (before < 0 ? -1 : allocations.getThreadAllocatedBytes(thread) - before));
        for (int i = 0; i < 10000; i++) generator.sample(seed, i % 256, i / 256, sample);
        before = allocations.isThreadAllocatedMemorySupported() ? allocations.getThreadAllocatedBytes(thread) : -1;
        start = System.nanoTime();
        double sum = 0;
        for (int i = 0; i < 100000; i++) {
            generator.sample(seed, i % 256, i / 256 % 256, sample);
            sum += sample.heightNoise;
        }
        System.out.println("warmSamples=100000 nanos=" + (System.nanoTime() - start) + " allocatedBytes=" + (before < 0 ? -1 : allocations.getThreadAllocatedBytes(thread) - before) + " checksum=" + sum);
        render(generator, seed, levels, output.resolve("overview.png"), 0, 0, 40000);
        render(generator, seed, levels, output.resolve("detail.png"), 0, 0, 6000);
        var planner = new com.terraforged.mod.worldgen.noise.continent.watershed.WatershedPlanner(8192);
        var basin = planner.get(seed, 0, 0);
        int lakeChecks = 0;
        for (int i = 0; i < basin.count(); i++) {
            float x = (float) (basin.x(i) + basin.step() * .31);
            float z = (float) (basin.z(i) + basin.step() * .47);
            float spill = basin.lakeLevel(x, z);
            if (!Float.isFinite(spill)) continue;
            for (float ground : new float[]{80, 400}) {
                float inputX = (float) adapter.inverseX(seed, x, z);
                float inputZ = (float) adapter.inverseZ(seed, x, z);
                float actualX = (float) adapter.forwardX(seed, inputX, inputZ);
                float actualZ = (float) adapter.forwardZ(seed, actualX, inputZ);
                float actualSpill = basin.lakeLevel(actualX, actualZ);
                if (!Float.isFinite(actualSpill)) continue;
                spill = actualSpill;
                generator.getContinent().sampleContinent(seed, inputX, inputZ, sample);
                sample.heightNoise = ground / levels.maxY;
                generator.getContinent().sampleRiver(seed, inputX, inputZ, sample);
                float actual = sample.baseNoise * levels.baseHeight + levels.seaLevel;
                if (Math.abs(actual - (spill + levels.seaLevel - 63)) > .0001f) throw new AssertionError("Adapter changed lake spill");
                lakeChecks++;
            }
        }
        if (lakeChecks == 0) throw new AssertionError("No actual lake adapter checks");
        System.out.println("adapterLakeChecks=" + lakeChecks);
        int strongest = -1;
        for (int i = 0; i < basin.count(); i++) if (!basin.ocean(i) && (strongest < 0 || basin.flow(i) > basin.flow(strongest))) strongest = i;
        render(generator, seed, levels, output.resolve("channel.png"), (int) (adapter.inverseX(seed, basin.x(strongest), basin.z(strongest)) / levels.noiseLevels.frequency), (int) (adapter.inverseZ(seed, basin.x(strongest), basin.z(strongest)) / levels.noiseLevels.frequency), 1200);
        double lakeX = 0;
        double lakeZ = 0;
        float depth = -1;
        for (int cz = -2; cz <= 2; cz++) for (int cx = -2; cx <= 2; cx++) {
            var candidate = planner.get(seed, cx, cz);
            for (int i = 0; i < candidate.count(); i++) {
                if (candidate.ocean(i)) continue;
                double x = candidate.x(i) + candidate.step() * .31;
                double z = candidate.z(i) + candidate.step() * .47;
                float spill = candidate.lakeLevel(x, z);
                float candidateDepth = spill - candidate.elevation(x, z);
                if (Float.isFinite(spill) && spill > 63 && candidateDepth > depth) {
                    depth = candidateDepth;
                    lakeX = x;
                    lakeZ = z;
                }
            }
        }
        if (depth <= .5f) throw new AssertionError("No qualifying lake crop");
        render(generator, seed, levels, output.resolve("lake.png"), (int) (adapter.inverseX(seed, lakeX, lakeZ) / levels.noiseLevels.frequency), (int) (adapter.inverseZ(seed, lakeX, lakeZ) / levels.noiseLevels.frequency), 1200);
        Files.writeString(output.resolve("targets.txt"), "channelNoiseX=" + adapter.inverseX(seed, basin.x(strongest), basin.z(strongest)) + "\nchannelNoiseZ=" + adapter.inverseZ(seed, basin.x(strongest), basin.z(strongest)) + "\nlakeNoiseX=" + adapter.inverseX(seed, lakeX, lakeZ) + "\nlakeNoiseZ=" + adapter.inverseZ(seed, lakeX, lakeZ) + "\n");
        Files.writeString(output.resolve("README.txt"), "Production NoiseGenerator with default terrain assets and WATERSHED_V1; seed846731092. Includes terrain blend and river/lake carving, excludes erosion and Minecraft decoration. Overview spans40000 blocks; detail spans6000 blocks, both centered0,0. Dark blue=ocean, bright blue=river, cyan=lake. TerrainLevels no-arg defaults use autoScale=false.\n");
    }

    private static void render(NoiseGenerator generator, int seed, TerrainLevels levels, Path path, int cx, int cz, int span) throws Exception {
        int size = 768;
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        NoiseSample sample = new NoiseSample();
        for (int z = 0; z < size; z++) for (int x = 0; x < size; x++) {
            generator.sample(seed, cx + (x - size / 2) * span / size, cz + (z - size / 2) * span / size, sample);
            float height = sample.heightNoise * levels.maxY;
            if (!Float.isFinite(height) || !Float.isFinite(sample.riverNoise)) throw new AssertionError("Nonfinite terrain sample");
            int color;
            if (sample.terrainType.isLake()) color = new Color(25, 165, 175).getRGB();
            else if (sample.terrainType.isRiver()) color = new Color(35, 135, 230).getRGB();
            else if (height < levels.seaLevel || sample.riverNoise < .15f) color = new Color(35, 100, 170).getRGB();
            else {
                float value = Math.max(0, Math.min(1, (height - levels.seaLevel) / 260));
                color = Color.HSBtoRGB(.29f - value * .22f, .55f - value * .3f, .35f + value * .6f);
            }
            image.setRGB(x, z, color);
        }
        ImageIO.write(image, "png", path.toFile());
    }
}
