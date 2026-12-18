import com.google.gson.JsonParser;
import com.terraforged.mod.worldgen.biome.StrathfallBiomeClassifier.Candidate;
import com.terraforged.mod.worldgen.biome.StrathfallBiomePoints;
import com.terraforged.mod.worldgen.biome.StrathfallBiomeReport;
import com.terraforged.mod.worldgen.biome.StrathfallBiomeTable;
import com.terraforged.mod.worldgen.biome.StrathfallBiomes;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.ChunkPlan.Habitat;
import com.terraforged.strathfall.world.Terrain;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;

/**
 * Paints the biomes of a stretch of world twice, by TerraForged's own rules and with the biomes of a data pack laid
 * in as a mod's would be, side by side: {@code ModdedBiomeRender <out.png> <pack-dir> <seed> <centreX> <centreZ>
 * <spanBlocks> [pixels] [moddedShare] [rareShare]}. The pack's biomes are drawn in loud colours and the rest dimmed,
 * and the report the game would log is printed. The pack is one that standin/make-pack.py wrote, or any other.
 */
public final class ModdedBiomeRender {
    private static final int[] LOUD = {0xff2d55, 0xff9500, 0xffe600, 0x00e5ff, 0xbf5af2, 0xff66c4, 0x00ff88, 0xff3b00,
            0x7d5cff, 0xc6ff00, 0x00a2ff, 0xff0090, 0xffb3a7, 0x8affc1, 0xd0a0ff, 0xfff3b0, 0x40ffd0, 0xff7a7a,
            0x963c14, 0x146e6e, 0x780050, 0x003cc8, 0xc8c800, 0x5affff};

    public static void main(final String[] args) throws Exception {
        final File out = new File(args[0]);
        final Path pack = Path.of(args[1]);
        final int seed = Integer.parseInt(args[2]);
        final int centreX = Integer.parseInt(args[3]);
        final int centreZ = Integer.parseInt(args[4]);
        final int span = Integer.parseInt(args[5]);
        final int pixels = args.length > 6 ? Integer.parseInt(args[6]) : 768;
        final float moddedShare = args.length > 7 ? Float.parseFloat(args[7]) : 0.5F;
        final float rareShare = args.length > 8 ? Float.parseFloat(args[8]) : 0.05F;

        final List<Candidate> candidates = candidates(pack);
        final List<String> lines = new ArrayList<>();
        final StrathfallBiomeTable rules = new StrathfallBiomeTable();
        final StrathfallBiomeTable table = StrathfallBiomeReport.build(candidates, StrathfallBiomePoints.vanilla(), moddedShare, rareShare, lines);
        System.out.println("Biomes of mods in this world: " + candidates.size() + " looked at");
        lines.forEach(System.out::println);

        final TerrainLevels levels = BlockRender.levels();
        final StrathfallNoise noise = new StrathfallNoise(levels);
        final float relief = (float) noise.getSettings().relief();
        final double step = (double) span / pixels;
        noise.region(seed, centreX, centreZ);
        // The game's own biome cells, which give each tract its draw.
        final var climate = com.terraforged.mod.worldgen.biome.IBiomeSampler.createClimate(noise);
        final float frequency = noise.getLevels().frequency;
        final ThreadLocal<com.terraforged.mod.worldgen.noise.climate.ClimateSample> samples =
                ThreadLocal.withInitial(com.terraforged.mod.worldgen.noise.climate.ClimateSample::new);

        final int[] ground = new int[pixels * pixels];
        final boolean[] wet = new boolean[pixels * pixels];
        final int[] before = new int[pixels * pixels];
        final int[] after = new int[pixels * pixels];
        IntStream.range(0, pixels).parallel().forEach(py -> {
            for (int px = 0; px < pixels; px++) {
                final int x = (int) Math.floor(centreX - span * 0.5 + (px + 0.5) * step);
                final int z = (int) Math.floor(centreZ - span * 0.5 + (py + 0.5) * step);
                final ChunkPlan plan = noise.plan(seed, x, z);
                final int index = noise.planIndex(seed, x, z);
                final int at = py * pixels + px;

                final Habitat habitat = Habitat.VALUES[plan.habitat[index]];
                final boolean sea = StrathfallBiomes.sea(plan, index, levels.seaLevel);
                final boolean deep = sea && (habitat == Habitat.OPEN_OCEAN || levels.seaLevel - plan.ground[index] > StrathfallBiomes.DEEP_SEA);
                final boolean water = plan.water[index] != Terrain.NO_WATER;
                final int zone = StrathfallBiomeTable.zone(habitat, water, sea, deep);
                final int sub = StrathfallBiomeTable.sub(plan.form[index], stony(plan.top[index]));
                final float height = (plan.ground[index] - levels.seaLevel) / relief;
                final var sample = samples.get().reset();
                climate.sample(seed, x * frequency, z * frequency, sample);
                final float choice = sample.biomeNoise;

                ground[at] = plan.ground[index];
                wet[at] = water;
                before[at] = rules.pick(zone, sub, plan.temperature[index], plan.moisture[index], height, choice);
                after[at] = table.pick(zone, sub, plan.temperature[index], plan.moisture[index], height, choice);
            }
        });

        final Map<String, Integer> loud = new TreeMap<>();
        for (final Candidate candidate : candidates) {
            loud.put(candidate.biome().location().toString(), LOUD[loud.size() % LOUD.length]);
        }

        // Shares of the land, and of the land that changed hands.
        final Map<String, Integer> counts = new TreeMap<>();
        int land = 0, changed = 0;
        for (int i = 0; i < after.length; i++) {
            final String name = table.biomes().get(after[i]).location().toString();
            counts.merge(name, 1, Integer::sum);
            if (!wet[i]) land++;
            if (after[i] >= 0 && !table.biomes().get(after[i]).equals(rules.biomes().get(before[i]))) changed++;
        }
        System.out.printf("%nShare of the %d km square (seed %d):%n", span / 1000, seed);
        for (final var entry : counts.entrySet()) {
            System.out.printf("  %-36s %5.2f%%%s%n", entry.getKey(), 100.0 * entry.getValue() / after.length, loud.containsKey(entry.getKey()) ? "  <- stand-in" : "");
        }
        System.out.printf("  %.1f%% of all columns have a stand-in biome%n", 100.0 * changed / after.length);

        final BufferedImage image = new BufferedImage(pixels * 2 + 8, pixels, BufferedImage.TYPE_INT_RGB);
        for (int side = 0; side < 2; side++) {
            final StrathfallBiomeTable from = side == 0 ? rules : table;
            final int[] picked = side == 0 ? before : after;
            for (int py = 0; py < pixels; py++) {
                for (int px = 0; px < pixels; px++) {
                    final int at = py * pixels + px;
                    final ResourceLocation name = from.biomes().get(picked[at]).location();
                    final Integer bright = loud.get(name.toString());
                    int color = bright != null ? bright : dim(BlockRender.color(name.getPath()));

                    final int west = ground[py * pixels + Math.max(0, px - 1)];
                    final int east = ground[py * pixels + Math.min(pixels - 1, px + 1)];
                    final double shade = wet[at] ? 1.0 : Math.max(0.75, Math.min(1.15, 1.0 + (west - east) / (2.0 * step) * 0.25));
                    color = shade(color, bright != null ? Math.max(0.9, shade) : shade);
                    image.setRGB(side * (pixels + 8) + px, py, color);
                }
            }
        }
        out.getAbsoluteFile().getParentFile().mkdirs();
        ImageIO.write(image, "png", out);
        System.out.println("wrote " + out);

        System.out.println("\nKey:");
        loud.forEach((name, color) -> System.out.printf("  #%06x %s%n", color, name));
    }

    /** The biomes of a pack as the classifier sees them: their own climate, and the tags the pack's tag files give them. */
    private static List<Candidate> candidates(final Path pack) throws Exception {
        final Map<String, Set<String>> tags = new HashMap<>();
        final Path data = pack.resolve("data");
        try (var namespaces = Files.list(data)) {
            for (final Path namespace : namespaces.toList()) {
                final Path root = namespace.resolve("tags/worldgen/biome");
                if (!Files.isDirectory(root)) continue;
                try (var files = Files.walk(root)) {
                    for (final Path file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                        final String name = root.relativize(file).toString().replace('\\', '/').replace(".json", "");
                        final String tag = namespace.getFileName() + ":" + name;
                        for (final var value : JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonArray("values")) {
                            tags.computeIfAbsent(value.getAsString(), key -> new HashSet<>()).add(tag);
                        }
                    }
                }
            }
        }

        final List<Candidate> candidates = new ArrayList<>();
        try (var namespaces = Files.list(data)) {
            for (final Path namespace : namespaces.toList()) {
                final Path root = namespace.resolve("worldgen/biome");
                if (!Files.isDirectory(root)) continue;
                try (var files = Files.list(root)) {
                    for (final Path file : files.sorted().toList()) {
                        final var json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                        final String id = namespace.getFileName() + ":" + file.getFileName().toString().replace(".json", "");
                        final Set<String> mine = tags.getOrDefault(id, Set.of());
                        candidates.add(new Candidate(ResourceKey.create(Registries.BIOME, ResourceLocation.parse(id)),
                                tag -> mine.contains(tag.location().toString()),
                                json.get("temperature").getAsFloat(), json.get("downfall").getAsFloat(),
                                json.get("has_precipitation").getAsBoolean()));
                    }
                }
            }
        }
        return candidates;
    }

    private static boolean stony(final byte top) {
        final var soil = com.terraforged.strathfall.world.Soil.VALUES[top];
        return soil == com.terraforged.strathfall.world.Soil.ROCK || soil == com.terraforged.strathfall.world.Soil.SCREE
                || soil == com.terraforged.strathfall.world.Soil.GRAVEL || soil == com.terraforged.strathfall.world.Soil.PEBBLES;
    }

    /** A colour washed toward grey, so that the loud ones stand out. */
    private static int dim(final int color) {
        final int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
        final int grey = (r * 3 + g * 6 + b) / 10;
        return ((r + grey * 2) / 3 * 7 / 10) << 16 | ((g + grey * 2) / 3 * 7 / 10) << 8 | ((b + grey * 2) / 3 * 7 / 10);
    }

    private static int shade(final int color, final double by) {
        final int r = (int) Math.min(255, ((color >> 16) & 255) * by), g = (int) Math.min(255, ((color >> 8) & 255) * by), b = (int) Math.min(255, (color & 255) * by);
        return r << 16 | g << 8 | b;
    }
}
