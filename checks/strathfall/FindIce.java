import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.Soil;

/** Lists where glacier ice lies thickest: the seed, then how far apart to look. */
public final class FindIce {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final int step = args.length > 1 ? Integer.parseInt(args[1]) : 96;
        final StrathfallNoise noise = new StrathfallNoise(BlockRender.levels());
        final int half = noise.getSettings().worldSize / 2;
        int found = 0;
        for (int z = -half + step; z < half; z += step) {
            for (int x = -half + step; x < half; x += step) {
                final ChunkPlan plan = noise.plan(seed, x, z);
                final int index = noise.planIndex(seed, x, z);
                if (plan.under[index] == Soil.ICE.ordinal() && plan.soilDepth[index] >= 10) {
                    System.out.printf("%d %d: ice %d deep, ground %d%n", x, z, plan.soilDepth[index], plan.ground[index]);
                    found++;
                }
            }
        }
        System.out.println(found + " found");
    }
}
