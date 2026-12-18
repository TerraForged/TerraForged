import com.terraforged.mod.worldgen.biome.StrathfallBiomePoints;
import com.terraforged.mod.worldgen.biome.StrathfallBiomeTable;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.ChunkPlan.Habitat;

import java.lang.reflect.Method;
import java.util.Random;

/**
 * Checks that the table of biomes names, with no biomes of mods, the biome the rules alone name for every kind of
 * column, values on the very edges of the rules' tests among them; then prints how the game's own layout rates its
 * own biomes for rarity, which is how a mod's biomes are rated.
 *
 * Usage: BiomeTableCheck [samples]
 */
public class BiomeTableCheck {
    private static final float[] TEMPERATURES = {-4, -2, 2, 6, 9, 10, 11, 18, 19, 21, 24};
    private static final float[] MOISTURES = {0.3F, 0.4F, 0.5F, 0.55F, 0.6F, 0.7F, 0.75F, 0.85F, 0.9F};
    private static final float[] HEIGHTS = {0.2F, 0.22F, 0.3F, 0.5F};
    private static final float[] CHOICES = {0.5F, 0.6F, 0.62F, 0.7F, 0.72F, 0.75F, 0.8F, 0.88F, 0.93F, 0.94F, 0.96F};

    public static void main(String[] args) throws Exception {
        int samples = args.length > 0 ? Integer.parseInt(args[0]) : 20_000_000;

        Class<?> rules = Class.forName("com.terraforged.mod.worldgen.biome.StrathfallBiomes");
        Method pick = rules.getDeclaredMethod("pick", Habitat.class, float.class, float.class, byte.class, float.class,
                boolean.class, boolean.class, boolean.class, boolean.class, float.class);
        pick.setAccessible(true);

        long start = System.nanoTime();
        var table = new StrathfallBiomeTable();
        System.out.printf("table: %d kinds of country, %d distinct mixes, %d biomes, built in %.0f ms%n",
                table.kinds(), table.cells(), table.biomes().size(), (System.nanoTime() - start) / 1e6);

        var random = new Random(7);
        int wrong = 0;
        for (int i = 0; i < samples; i++) {
            var habitat = Habitat.VALUES[random.nextInt(Habitat.VALUES.length)];
            float temperature = value(random, TEMPERATURES, -15F, 38F);
            float moisture = value(random, MOISTURES, 0F, 1.2F);
            float height = value(random, HEIGHTS, -0.2F, 1.1F);
            float choice = Math.min(0.99999994F, value(random, CHOICES, 0F, 1F));
            byte form = (byte) random.nextInt(8);
            boolean water = random.nextInt(4) == 0;
            boolean sea = water && random.nextBoolean();
            boolean deep = sea && random.nextBoolean();
            boolean stony = random.nextBoolean();

            Object expected = pick.invoke(null, habitat, temperature, moisture, form, height, water, sea, deep, stony, choice);
            int number = table.pick(StrathfallBiomeTable.zone(habitat, water, sea, deep), StrathfallBiomeTable.sub(form, stony),
                    temperature, moisture, height, choice);
            if (table.biomes().get(number) != expected) {
                if (wrong++ < 10) {
                    System.out.printf("WRONG %s t=%s m=%s h=%s c=%s form=%d water=%s sea=%s deep=%s stony=%s: rules %s, table %s%n",
                            habitat, temperature, moisture, height, choice, form, water, sea, deep, stony, expected, table.biomes().get(number));
                }
            }
        }
        System.out.printf("%d columns compared, %d differ%n", samples, wrong);

        // Speed of a look in the table.
        int[] sink = new int[1];
        for (int round = 0; round < 3; round++) {
            start = System.nanoTime();
            var r = new Random(1);
            int n = 20_000_000;
            for (int i = 0; i < n; i++) {
                sink[0] += table.pick(r.nextInt(Habitat.VALUES.length), 0, r.nextFloat() * 40 - 10, r.nextFloat(), r.nextFloat(), r.nextFloat());
            }
            long looked = System.nanoTime() - start;
            start = System.nanoTime();
            r = new Random(1);
            for (int i = 0; i < n; i++) {
                sink[0] += r.nextInt(Habitat.VALUES.length) + (int) (r.nextFloat() * 40 - 10 + r.nextFloat() + r.nextFloat() + r.nextFloat());
            }
            System.out.printf("a look in the table: %.1f ns%n", (looked - (System.nanoTime() - start)) / (double) n);
        }

        var points = StrathfallBiomePoints.vanilla();
        System.out.println("\nThe game's own biomes as its layout rates them (" + points.all().size() + "):");
        points.all().entrySet().stream()
                .filter(entry -> !entry.getValue().underground())
                .sorted((a, b) -> Double.compare(points.share(a.getValue()), points.share(b.getValue())))
                .forEach(entry -> {
                    var reach = entry.getValue();
                    System.out.printf("  %-28s %5.2f of the usual reach  weirdness %5.2f..%5.2f  %s%n", entry.getKey().location().getPath(),
                            points.share(reach), reach.minWeirdness, reach.maxWeirdness, points.rare(reach) ? "RARE" : "");
                });
        if (wrong > 0) System.exit(1);
    }

    /** A value in the range, a third of the time one of the edges the rules test or a float either side of it. */
    private static float value(Random random, float[] edges, float min, float max) {
        if (random.nextInt(3) != 0) return min + random.nextFloat() * (max - min);
        float edge = edges[random.nextInt(edges.length)];
        return switch (random.nextInt(3)) {
            case 0 -> Math.nextDown(edge);
            case 1 -> edge;
            default -> Math.nextUp(edge);
        };
    }
}
