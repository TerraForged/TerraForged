import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.RiverNetwork;
import com.terraforged.strathfall.world.Terrain;

/** Lists a world's waterfalls and prints the ground and water along the way each one's water takes. */
public final class FindFalls {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final int show = args.length > 1 ? Integer.parseInt(args[1]) : 8;
        final StrathfallNoise noise = new StrathfallNoise(BlockRender.levels());
        final RiverNetwork rivers = noise.region(seed, 0, 0).world().rivers;
        final float[] fall = new float[RiverNetwork.FALL_RECORD];
        System.out.println(rivers.fallCount() + " waterfalls");
        final int step = Math.max(1, rivers.fallCount() / show);
        for (int i = 0; i < rivers.fallCount(); i += step) {
            rivers.fall(i, fall);
            System.out.printf("fall %d at %.0f %.0f: brink %.1f foot %.1f half width %.1f way %.2f %.2f%n", i, fall[0],
                    fall[1], fall[2], fall[3], fall[4], fall[5], fall[6]);
            final StringBuilder line = new StringBuilder("  ");
            for (int along = -5; along <= 12; along++) {
                final int x = (int) Math.floor(fall[0] + fall[5] * along);
                final int z = (int) Math.floor(fall[1] + fall[6] * along);
                final ChunkPlan plan = noise.plan(seed, x, z);
                final int index = noise.planIndex(seed, x, z);
                final int water = plan.water[index];
                line.append(along).append(':').append(plan.ground[index]).append('/')
                        .append(water == Terrain.NO_WATER ? "-" : String.valueOf(water))
                        .append(plan.foot[index] ? "f" : "").append(' ');
            }
            System.out.println(line);
        }
    }
}
