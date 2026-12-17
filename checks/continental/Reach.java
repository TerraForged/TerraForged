import com.terraforged.mod.worldgen.noise.continent.continental.*;
import java.util.*;

public class Reach {
    public static void main(String[] args) {
        for (int seed : new int[]{846731092, -17359241, 0}) {
            DrainagePlanner planner = new DrainagePlanner(new ContinentalField());
            int origins = 0, ocean = 0, sinks = 0, limited = 0;
            List<Double> lengths = new ArrayList<>();
            double longestOcean = -1;
            String longestRoute = "";
            for (int tz = -2; tz <= 2; tz++) for (int tx = -2; tx <= 2; tx++) {
                DrainageTile tile = planner.get(seed, tx * 32, tz * 32);
                for (int dz = 4; dz < 32; dz += 8) for (int dx = 4; dx < 32; dx += 8) {
                    int x = tx * 32 + dx, z = tz * 32 + dz;
                    int index = tile.index(x, z);
                    if (tile.ocean(index) || tile.flow(index) < 8) continue;
                    origins++;
                    int startX = x, startZ = z;
                    double length = 0;
                    Set<Long> seen = new HashSet<>();
                    for (int step = 0; ; step++) {
                        long key = (long) x << 32 | z & 0xffffffffL;
                        if (!seen.add(key)) throw new AssertionError("Drainage cycle");
                        DrainageTile current = planner.get(seed, x, z);
                        int i = current.index(x, z);
                        if (current.ocean(i)) {
                            ocean++;
                            if (length > longestOcean) {
                                longestOcean = length;
                                longestRoute = String.format(Locale.ROOT,"startWorld=%.1f,%.1f mouthWorld=%.1f,%.1f length=%.1f",startX*96/.46411484,startZ*96/.46411484,x*96/.46411484,z*96/.46411484,length);
                            }
                            break;
                        }
                        int parent = current.parent(i);
                        if (parent < 0) { sinks++; break; }
                        if (step == 2048) { limited++; break; }
                        int px = current.gridX(parent), pz = current.gridZ(parent);
                        length += Math.hypot(px - x, pz - z) * DrainageTile.STEP / 0.46411484;
                        x = px; z = pz;
                    }
                    lengths.add(length);
                }
            }
            System.out.println("seed=" + seed + " longestOceanRoute " + longestRoute);
            Collections.sort(lengths);
            if (origins == 0) throw new AssertionError("No river origins");
            System.out.printf(Locale.ROOT, "seed=%d origins=%d ocean=%d sinks=%d capped=%d oceanFraction=%.6f medianWorldBlocks=%.1f p90WorldBlocks=%.1f maxWorldBlocks=%.1f%n", seed, origins, ocean, sinks, limited, ocean / (double) origins, lengths.get(lengths.size() / 2), lengths.get((int) ((lengths.size() - 1) * .9)), lengths.getLast());
        }
    }
}
