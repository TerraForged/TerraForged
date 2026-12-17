import com.terraforged.mod.data.ModTerrains;
import com.terraforged.mod.worldgen.noise.*;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import java.awt.*;
import com.terraforged.mod.worldgen.noise.continent.continental.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;

public class Atlas {
    private static final int SIZE = 768;
    private static final int HEADER = 76;
    public static void main(String[] args) throws Exception {
        Path output = Path.of(args.length == 0 ? "build/continental-atlas" : args[0]);
        Files.createDirectories(output);
        TerrainLevels levels = new TerrainLevels();
        var field = TerrainLevels.class.getDeclaredField("noiseLevels");
        field.setAccessible(true);
        field.set(levels, new NoiseLevels(true, 1, 62, 22, 480, 128));
        NoiseGenerator generator = new NoiseGenerator(levels, ModTerrains.Factory.getDefault(null), ContinentMode.WATERSHED_V2);
        int size = Integer.getInteger("atlas.size", SIZE);
        if (args.length > 1) {
            int seed = Integer.parseInt(args[1]);
            double x = Double.parseDouble(args[2]), z = Double.parseDouble(args[3]);
            int span = Integer.parseInt(args[4]);
            ImageIO.write(render(generator, seed, levels, x, z, span, "Fixed-coordinate comparison", size), "PNG", output.resolve("crop.png").toFile());
            return;
        }
        for (int seed : new int[]{846731092, -17359241, 0}) {
            ImageIO.write(render(generator, seed, levels, 0, 0, 100000, "Continuous continents", size), "PNG", output.resolve("seed" + seed + "-world.png").toFile());
            double[] center = junction(generator, seed, levels);
            ImageIO.write(render(generator, seed, levels, center[0], center[1], 2500, "Watershed", size), "PNG", output.resolve("seed" + seed + "-watershed.png").toFile());
            ImageIO.write(render(generator, seed, levels, center[0], center[1], 512, "Confluence", size), "PNG", output.resolve("seed" + seed + "-confluence.png").toFile());
            System.out.println("Rendered seed=" + seed + " junctionWorld=" + center[0] + "," + center[1]);
        }
    }

    private static double[] junction(NoiseGenerator generator, int seed, TerrainLevels levels) {
        DrainagePlanner planner = new DrainagePlanner(new ContinentalField());
        NoiseSample sample = new NoiseSample();
        for (int radius = 0; radius <= 8; radius++) for (int tz = -radius; tz <= radius; tz++) for (int tx = -radius; tx <= radius; tx++) {
            if (Math.max(Math.abs(tx), Math.abs(tz)) != radius) continue;
            DrainageTile tile = planner.get(seed, tx * 32, tz * 32);
            for (int z = 3; z < 35; z++) for (int x = 3; x < 35; x++) {
                int i = z * 38 + x;
                if (tile.ocean(i) || tile.parent(i) < 0 || Float.isFinite(tile.lakeLevel(i))) continue;
                int children = 0;
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                    int child = i + dz * 38 + dx;
                    if (tile.parent(child) != i || !tile.river(child)) continue;
                    generator.sample(seed, (int) Math.round(tile.x(child) / levels.noiseLevels.frequency), (int) Math.round(tile.z(child) / levels.noiseLevels.frequency), sample);
                    if (sample.terrainType.isRiver() && !sample.terrainType.isLake()) children++;
                }
                if (children < 2) continue;
                double wx = tile.x(i) / levels.noiseLevels.frequency, wz = tile.z(i) / levels.noiseLevels.frequency;
                generator.sample(seed, (int) Math.round(wx), (int) Math.round(wz), sample);
                if (sample.terrainType.isRiver() && !sample.terrainType.isLake()) return new double[]{wx, wz};
            }
        }
        throw new AssertionError("No visible two-child confluence for " + seed);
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
            if (sample.terrainType.isWetland() && sample.riverNoise == 0) color = 0x3f8f8a;
            else if (sample.terrainType.isLake()) color = 0x19a5af;
            else if (sample.terrainType.isRiver()) color = 0x2387e6;
            else if (height < levels.seaLevel) color = 0x2364aa;
            else {
                float value = Math.max(0, Math.min(1, (height - levels.seaLevel) / 260));
                color = Color.HSBtoRGB(.29f - value * .22f, .55f - value * .3f, .35f + value * .6f);
                if (sample.terrainType.isWetland()) {
                    // Wetland ground: darker and greener, with two-block contour shading so relief shows.
                    float shade = 0.88f + 0.035f * (Math.floorMod((int) Math.floor(height), 6) / 2);
                    color = new Color((int) ((color >> 16 & 255) * shade * 0.93f), (int) ((color >> 8 & 255) * shade), (int) ((color & 255) * shade * 0.9f)).getRGB() & 0xffffff;
                }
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
