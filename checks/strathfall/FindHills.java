import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import com.terraforged.strathfall.world.MacroMap;

/** Lists the middles of the broadest hill country and rolling country of a seed, and their share of the land. */
public final class FindHills {
    public static void main(final String[] args) throws Exception {
        final int seed = Integer.parseInt(args[0]);
        final StrathfallNoise noise = new StrathfallNoise(BlockRender.levels());
        final MacroMap map = noise.region(seed, 0, 0).world().map;
        final int size = map.size;
        final int block = 32;
        int land = 0, hilly = 0, rolling = 0;
        for (int i = 0; i < size * size; i++) {
            if (!map.isLand(i)) continue;
            land++;
            if (map.hills[i] > 0.5f) hilly++;
            if (map.downs[i] > 0.5f) rolling++;
        }
        System.out.printf("land cells %d, hill country %.1f%%, rolling country %.1f%%%n", land, 100.0 * hilly / land, 100.0 * rolling / land);
        for (int j = 0; j + block <= size; j += block) {
            for (int i = 0; i + block <= size; i += block) {
                double hills = 0, downs = 0;
                for (int dj = 0; dj < block; dj++) {
                    for (int di = 0; di < block; di++) {
                        final int index = (j + dj) * size + i + di;
                        if (!map.isLand(index)) continue;
                        hills += map.hills[index];
                        downs += map.downs[index];
                    }
                }
                if (hills > 0.6 * block * block || downs > 0.6 * block * block) {
                    System.out.printf("%s at %d %d%n", hills > downs ? "hills" : "downs",
                            (int) map.position(i + block / 2), (int) map.position(j + block / 2));
                }
            }
        }
    }
}
