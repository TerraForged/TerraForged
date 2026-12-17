import com.terraforged.mod.data.ModTerrains;
import com.terraforged.mod.worldgen.noise.*;
import com.terraforged.mod.worldgen.noise.continent.WatershedContinentNoise;
import com.terraforged.mod.worldgen.noise.continent.watershed.*;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;

public class Atlas {
    private static final int SIZE = 1024;
    private static final int HEADER = 76;

    public static void main(String[] args) throws Exception {
        boolean world = args.length > 0 && args[0].equals("--world");
        Path output = Path.of(world ? args[1] : args.length == 0 ? "build/watershed-atlas" : args[0]);
        Files.createDirectories(world ? output.toAbsolutePath().getParent() : output);
        TerrainLevels levels = new TerrainLevels();
        var noiseLevels = TerrainLevels.class.getDeclaredField("noiseLevels");
        noiseLevels.setAccessible(true);
        noiseLevels.set(levels, new NoiseLevels(true, 1, 62, 22, 480, 128));
        NoiseGenerator generator = new NoiseGenerator(levels, ModTerrains.Factory.getDefault(null), ContinentMode.WATERSHED_V1);
        WatershedContinentNoise adapter = (WatershedContinentNoise) generator.getContinent();
        if (world) {
            ImageIO.write(render(generator, 846731092, levels, 0, 0, 100000, "WORLD", 1536), "png", output.toFile());
            System.out.println("worldAtlas=" + output);
            return;
        }
        WatershedPlanner planner = new WatershedPlanner(8192);
        for (int seed : new int[]{846731092, -17359241, 0}) {
            Path directory = output.resolve("seed" + seed);
            Files.createDirectories(directory);
            Watershed basin = planner.get(seed, 0, 0);
            int domainX = 0, domainZ = 0;

            double minX = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < basin.count(); i++) {
                if (basin.height(i) <= Watershed.SEA_LEVEL) continue;
                double x = adapter.inverseX(seed, basin.x(i), basin.z(i)) / levels.noiseLevels.frequency;
                double z = adapter.inverseZ(seed, basin.x(i), basin.z(i)) / levels.noiseLevels.frequency;
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
            }
            double centerX = (minX + maxX) * .5;
            double centerZ = (minZ + maxZ) * .5;
            int overviewSpan = (int) Math.ceil(Math.max(maxX - minX, maxZ - minZ) * 1.18);
            BufferedImage overview = render(generator, seed, levels, centerX, centerZ, overviewSpan, "CONTINENT");
            ImageIO.write(overview, "png", directory.resolve("overview.png").toFile());
            int junction = junction(generator, adapter, basin, seed, levels);
            if (junction < 0) {
                ImageIO.write(overview, "png", directory.resolve("domain0-overview.png").toFile());
                int largest = -1;
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dz == 0) continue;
                    Watershed candidate = planner.get(seed, dx, dz);
                    int candidateJunction = junction(generator, adapter, candidate, seed, levels);
                    int area = connectedLand(candidate);
                    if (candidateJunction >= 0 && area > largest) {
                        largest = area;
                        basin = candidate;
                        junction = candidateJunction;
                        domainX = dx;
                        domainZ = dz;
                    }
                }
                if (junction < 0) throw new AssertionError("No qualifying confluence in fixed nearby-domain scan");
                minX = minZ = Double.POSITIVE_INFINITY;
                maxX = maxZ = Double.NEGATIVE_INFINITY;
                for (int i = 0; i < basin.count(); i++) {
                    if (basin.height(i) <= Watershed.SEA_LEVEL) continue;
                    double x = adapter.inverseX(seed, basin.x(i), basin.z(i)) / levels.noiseLevels.frequency;
                    double z = adapter.inverseZ(seed, basin.x(i), basin.z(i)) / levels.noiseLevels.frequency;
                    minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                    minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
                }
                centerX = (minX + maxX) * .5;
                centerZ = (minZ + maxZ) * .5;
                overviewSpan = (int) Math.ceil(Math.max(maxX - minX, maxZ - minZ) * 1.18);
                overview = render(generator, seed, levels, centerX, centerZ, overviewSpan, "CONTINENT");
            }
            double riverX = adapter.inverseX(seed, basin.x(junction), basin.z(junction)) / levels.noiseLevels.frequency;
            double riverZ = adapter.inverseZ(seed, basin.x(junction), basin.z(junction)) / levels.noiseLevels.frequency;
            Graphics2D marker = overview.createGraphics();
            marker.setColor(Color.WHITE);
            marker.setStroke(new BasicStroke(3));
            int box = Math.max(5, SIZE * 512 / overviewSpan);
            int mx = (int) (SIZE / 2 + (riverX - centerX) * SIZE / overviewSpan);
            int mz = (int) (SIZE / 2 + (riverZ - centerZ) * SIZE / overviewSpan) + HEADER;
            marker.drawRect(mx - box / 2, mz - box / 2, box, box);
            marker.drawString("ZOOM", mx + box / 2 + 5, mz);
            marker.dispose();
            BufferedImage close = render(generator, seed, levels, riverX, riverZ, 512, "CONFLUENCE");
            BufferedImage watershed = render(generator, seed, levels, riverX, riverZ, 2500, "WATERSHED");
            ImageIO.write(overview, "png", directory.resolve("overview.png").toFile());
            ImageIO.write(close, "png", directory.resolve("confluence.png").toFile());
            ImageIO.write(watershed, "png", directory.resolve("watershed.png").toFile());
            BufferedImage sheet = new BufferedImage(1600, 860, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = sheet.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(overview, 0, 0, 800, 860, null);
            g.drawImage(close, 800, 0, 800, 860, null);
            g.dispose();
            ImageIO.write(sheet, "png", output.resolve("seed" + seed + "-sheet.png").toFile());
            Files.writeString(directory.resolve("metadata.txt"), "seed=" + seed + "\ncontinentCell=" + domainX + "," + domainZ + "\nconfluenceNode=" + junction + "\nconfluenceFlow=" + basin.flow(junction) + "\nworldX=" + riverX + "\nworldZ=" + riverZ + "\nfrequency=" + levels.noiseLevels.frequency + "\nProduction NoiseGenerator + default terrain assets + WATERSHED_V1. No erosion, structures or decoration. Actual sampled widths, no river dilation.\n");
            System.out.println("atlasSeed=" + seed + " confluenceNode=" + junction + " flow=" + basin.flow(junction));
        }
    }

    private static int connectedLand(Watershed basin) {
        boolean[] seen = new boolean[basin.count()];
        int best = 0;
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        for (int i = 0; i < basin.count(); i++) {
            if (seen[i] || basin.height(i) <= Watershed.SEA_LEVEL) continue;
            int count = 0;
            seen[i] = true;
            queue.add(i);
            while (!queue.isEmpty()) {
                int cell = queue.remove();
                count++;
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                    int x = cell % basin.size() + dx, z = cell / basin.size() + dz;
                    if (x < 0 || z < 0 || x >= basin.size() || z >= basin.size()) continue;
                    int next = z * basin.size() + x;
                    if (!seen[next] && basin.height(next) > Watershed.SEA_LEVEL) { seen[next] = true; queue.add(next); }
                }
            }
            best = Math.max(best, count);
        }
        return best;
    }

    private static int junction(NoiseGenerator generator, WatershedContinentNoise adapter, Watershed basin, int seed, TerrainLevels levels) {
        boolean[] visible = new boolean[basin.count()];
        for (int i = 0; i < basin.count(); i++) {
            if (basin.ocean(i) || basin.flow(i) < 8) continue;
            double x = adapter.inverseX(seed, basin.x(i), basin.z(i)) / levels.noiseLevels.frequency;
            double z = adapter.inverseZ(seed, basin.x(i), basin.z(i)) / levels.noiseLevels.frequency;
            var sample = generator.getNoiseSample(seed, (int) Math.round(x), (int) Math.round(z));
            visible[i] = sample.terrainType.isRiver() && !sample.terrainType.isLake();
        }
        int[] count = new int[basin.count()];
        int[] weakest = new int[basin.count()];
        java.util.Arrays.fill(weakest, Integer.MAX_VALUE);
        for (int i = 0; i < basin.count(); i++) {
            int parent = basin.parent(i);
            if (parent < 0 || !visible[i]) continue;
            count[parent]++;
            weakest[parent] = Math.min(weakest[parent], basin.flow(i));
        }
        int best = -1;
        for (int i = 0; i < basin.count(); i++) {
            if (count[i] < 2 || basin.parent(i) < 0 || !visible[i] || !visible[basin.parent(i)]) continue;
            double x = adapter.inverseX(seed, basin.x(i), basin.z(i)) / levels.noiseLevels.frequency;
            double z = adapter.inverseZ(seed, basin.x(i), basin.z(i)) / levels.noiseLevels.frequency;
            NoiseSample sample = generator.getNoiseSample(seed, (int) Math.round(x), (int) Math.round(z));
            if (!sample.terrainType.isRiver() || sample.terrainType.isLake()) continue;
            if (best < 0 || weakest[i] > weakest[best]) best = i;
        }
        int land = 0, channels = 0, raw = 0, visibleChannels = 0;
        int[] rawIncoming = new int[basin.count()];
        for (int i = 0; i < basin.count(); i++) {
            if (basin.height(i) > Watershed.SEA_LEVEL) land++;
            if (basin.flow(i) >= 8 && !basin.ocean(i)) {
                channels++;
                if (basin.parent(i) >= 0) rawIncoming[basin.parent(i)]++;
            }
            if (visible[i]) visibleChannels++;
        }
        for (int i = 0; i < basin.count(); i++) if (rawIncoming[i] >= 2 && basin.parent(i) >= 0 && !basin.ocean(i)) raw++;
        System.out.println("seed=" + seed + " land=" + land + " channels=" + channels + " visibleChannelNodes=" + visibleChannels + " rawConfluences=" + raw + " selected=" + best);
        return best;
    }

    private static BufferedImage render(NoiseGenerator generator, int seed, TerrainLevels levels, double cx, double cz, int span, String title) {
        return render(generator, seed, levels, cx, cz, span, title, SIZE);
    }

    private static BufferedImage render(NoiseGenerator generator, int seed, TerrainLevels levels, double cx, double cz, int span, String title, int size) {
        BufferedImage image = new BufferedImage(size, size + HEADER, BufferedImage.TYPE_INT_RGB);
        NoiseSample sample = new NoiseSample();
        for (int z = 0; z < size; z++) for (int x = 0; x < size; x++) {
            generator.sample(seed, (int) Math.round(cx + (x - size / 2.0) * span / size), (int) Math.round(cz + (z - size / 2.0) * span / size), sample);
            float height = sample.heightNoise * levels.maxY;
            if (!Float.isFinite(height) || !Float.isFinite(sample.riverNoise)) throw new AssertionError("Nonfinite terrain");
            int color;
            if (sample.terrainType.isLake()) color = 0x19a5af;
            else if (sample.terrainType.isRiver()) color = 0x2387e6;
            else if (height < levels.seaLevel) color = 0x2364aa;
            else {
                float value = Math.max(0, Math.min(1, (height - levels.seaLevel) / 260));
                color = Color.HSBtoRGB(.29f - value * .22f, .55f - value * .3f, .35f + value * .6f);
            }
            image.setRGB(x, z + HEADER, color);
        }
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(18, 25, 33));
        g.fillRect(0, 0, size, HEADER);
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 25));
        g.drawString(title + "  |  seed " + seed, 18, 31);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 19));
        g.drawString(String.format("center %.0f, %.0f  |  span %,d blocks  |  no erosion / decoration", cx, cz, span), 18, 59);
        int bar = 200;
        int blocks = Math.max(1, (int) Math.round(span * bar / (double) size));
        g.setColor(new Color(18, 25, 33, 210));
        g.fillRect(18, size + HEADER - 67, 285, 49);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(4));
        g.drawLine(32, size + HEADER - 30, 32 + bar, size + HEADER - 30);
        g.drawString(blocks + " blocks", 32, size + HEADER - 42);
        g.dispose();
        return image;
    }
}
