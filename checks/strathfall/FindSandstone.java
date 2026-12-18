import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.strathfall.world.ChunkPlan;
import com.terraforged.strathfall.world.ChunkPlan.Habitat;
import com.terraforged.strathfall.world.Geology;
import com.terraforged.strathfall.world.Rock;

import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * Counts, by habitat, the land columns whose rock within 12 blocks of the ground is a sandstone or a coloured clay
 * in the simulation, and how many of those the surface lays as such: seed.
 */
public final class FindSandstone {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final int step = 64;
        final StrathfallNoise noise = new StrathfallNoise(BlockRender.levels());
        final int half = noise.getSettings().worldSize / 2;
        final int size = 2 * half / step;
        final int kinds = Habitat.VALUES.length;
        final AtomicIntegerArray land = new AtomicIntegerArray(kinds), bedded = new AtomicIntegerArray(kinds), laid = new AtomicIntegerArray(kinds), before = new AtomicIntegerArray(kinds);
        java.util.stream.IntStream.range(0, size).parallel().forEach(row -> {
            final Geology.Strata strata = new Geology.Strata();
            for (int col = 0; col < size; col++) {
                final int x = -half + col * step, z = -half + row * step;
                final ChunkPlan plan = noise.plan(seed, x, z);
                final int index = noise.planIndex(seed, x, z);
                if (plan.ground[index] < noise.getSettings().seaLevel) continue;
                final int h = plan.habitat[index];
                land.incrementAndGet(h);
                plan.strata(index, strata);
                boolean sandy = false;
                for (int y = plan.ground[index]; y > plan.ground[index] - 12 && !sandy; y--) {
                    final Rock rock = strata.rock(y);
                    sandy = rock.name().startsWith("SANDSTONE") || rock.name().startsWith("CLAY");
                }
                if (!sandy) continue;
                bedded.incrementAndGet(h);
                // The surface's own rule, and the one before it, written out here so that no game class is needed.
                final Habitat habitat = Habitat.VALUES[h];
                final byte form = plan.form[index];
                final boolean formed = form == ChunkPlan.FORM_BADLAND || form == ChunkPlan.FORM_MESA
                        || form == ChunkPlan.FORM_DUNES || form == ChunkPlan.FORM_SALT;
                if (habitat == Habitat.DESERT || habitat == Habitat.MOUNTAIN && formed) laid.incrementAndGet(h);
                if (habitat == Habitat.DESERT || habitat == Habitat.SCRUB || habitat == Habitat.SAVANNA || formed) before.incrementAndGet(h);
            }
        });
        for (int h = 0; h < kinds; h++) {
            if (bedded.get(h) == 0) continue;
            System.out.printf("%-14s land %6d  sandstone or clay beds %5.1f%%  laid as such before %5.1f%%  now %5.1f%%%n",
                    Habitat.VALUES[h], land.get(h), 100.0 * bedded.get(h) / land.get(h),
                    100.0 * before.get(h) / land.get(h), 100.0 * laid.get(h) / land.get(h));
        }
    }
}
