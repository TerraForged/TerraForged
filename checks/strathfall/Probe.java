import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.strathfall.world.ChunkPlan;

/** Prints what the plan holds at a few columns: x z pairs after the seed. */
public final class Probe {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final StrathfallNoise noise = new StrathfallNoise(BlockRender.levels());
        for (int i = 1; i + 1 < args.length; i += 2) {
            final int x = Integer.parseInt(args[i]);
            final int z = Integer.parseInt(args[i + 1]);
            final ChunkPlan plan = noise.plan(seed, x, z);
            final int index = noise.planIndex(seed, x, z);
            System.out.printf("%d %d: ground %d, %.1f C, moisture %.2f, %s%n", x, z, plan.ground[index],
                    plan.temperature[index], plan.moisture[index], ChunkPlan.Habitat.VALUES[plan.habitat[index]]);
        }
    }
}
