import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.strathfall.world.ChunkPlan;

/** Counts the dry-country landforms of a seed and names a place where each is broadest: seed, then spacing. */
public final class FindForms {
    private static final String[] NAMES = {"none", "badland", "marsh", "dunes", "salt flat", "karst", "mesa", "lava"};

    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final int step = args.length > 1 ? Integer.parseInt(args[1]) : 64;
        final StrathfallNoise noise = new StrathfallNoise(BlockRender.levels());
        final int half = noise.getSettings().worldSize / 2;
        final int cells = 2 * half / 512;
        final int[][] tally = new int[NAMES.length][cells * cells];
        final int[] total = new int[NAMES.length];
        int land = 0;
        for (int z = -half; z < half; z += step) {
            for (int x = -half; x < half; x += step) {
                final ChunkPlan plan = noise.plan(seed, x, z);
                final int index = noise.planIndex(seed, x, z);
                if (plan.ground[index] < noise.getSettings().seaLevel) continue;
                land++;
                final int form = plan.form[index];
                total[form]++;
                tally[form][((z + half) / 512) * cells + (x + half) / 512]++;
            }
        }
        for (int form = 1; form < NAMES.length; form++) {
            int best = 0;
            for (int i = 1; i < cells * cells; i++) if (tally[form][i] > tally[form][best]) best = i;
            System.out.printf("%-10s %5.2f%% of land, broadest near %d %d%n", NAMES[form], 100.0 * total[form] / land,
                    (best % cells) * 512 - half + 256, (best / cells) * 512 - half + 256);
        }
    }
}
