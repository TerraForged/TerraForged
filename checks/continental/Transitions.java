import com.terraforged.mod.worldgen.noise.*;
import com.terraforged.mod.worldgen.noise.continent.continental.*;
import java.util.*;

/** Water surface continuity where channels meet each other, lakes and the sea. */
public class Transitions {
    public static void main(String[] args) throws Exception {
        var generator = SamplerCheck.create();
        var levels = generator.getTerrainLevels();
        double frequency = levels.noiseLevels.frequency;
        ContinentalField field = new ContinentalField();
        for (int seed : new int[]{846731092, -17359241, 0}) {
            var planner = new DrainagePlanner(field);
            int edges = 0, lakeEdges = 0, confluenceEdges = 0, junctions = 0, upward = 0, gaps = 0, oceanGaps = 0;
            long junctionColumns = 0;
            double largestRise = 0, largestSpread = 0;
            NoiseSample sample = new NoiseSample();
            for (int tz = -4; tz <= 4; tz++) for (int tx = -4; tx <= 4; tx++) {
                DrainageTile tile = planner.get(seed, tx * 32, tz * 32);
                for (int z = 0; z < 32; z++) for (int x = 0; x < 32; x++) {
                    int p = tile.index(tx * 32 + x, tz * 32 + z);
                    if (tile.ocean(p)) continue;
                    List<Integer> children = new ArrayList<>();
                    for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                        int child = tile.index(tile.gridX(p) + dx, tile.gridZ(p) + dz);
                        if (child != p && tile.river(child) && tile.parent(child) == p) children.add(child);
                    }
                    boolean lake = Float.isFinite(tile.lakeLevel(p));
                    if (children.isEmpty() || !lake && children.size() < 2) continue;
                    if (lake ? lakeEdges >= 400 : confluenceEdges >= 1500) continue;
                    if (!lake) {
                        // Every water column around a confluence must carry the node's level: tributaries may
                        // not arrive at their own heights.
                        junctions++;
                        float expected = tile.waterLevel(p) + levels.seaLevel - ContinentalField.SEA_LEVEL;
                        int cx = (int) Math.round(tile.riverX(p) / frequency), cz = (int) Math.round(tile.riverZ(p) / frequency);
                        int radius = (int) Math.ceil(2 * tile.width(p) / frequency);
                        for (int oz = -radius; oz <= radius; oz++) for (int ox = -radius; ox <= radius; ox++) {
                            if (ox * ox + oz * oz > radius * radius) continue;
                            generator.sample(seed, cx + ox, cz + oz, sample);
                            if (!sample.terrainType.isRiver()) continue;
                            junctionColumns++;
                            double spread = Math.abs(levels.seaLevel + sample.baseNoise * levels.baseHeight - expected);
                            largestSpread = Math.max(largestSpread, spread);
                        }
                    }
                    for (int i : children) {
                        if (lake) lakeEdges++; else confluenceEdges++;
                        edges++;
                        double previous = Double.NaN;
                        for (int k = 0; k <= 200; k++) {
                            double[] point = Curves.point(tile, i, p, k / 200d);
                            long wx = Math.round(point[0] / frequency), wz = Math.round(point[1] / frequency);
                            generator.sample(seed, (int) wx, (int) wz, sample);
                            if (!sample.terrainType.isRiver() && !sample.terrainType.isLake()) {
                                gaps++;
                                float raw = field.elevation(seed, wx * frequency, wz * frequency);
                                if (raw <= 63) oceanGaps++;
                                else System.out.printf(Locale.ROOT, "dry seed=%d world=%d,%d grid=%d,%d t=%.3f raw=%.3f terrain=%s%n", seed, wx, wz, tile.gridX(i), tile.gridZ(i), k / 200d, raw, sample.terrainType.getName());
                                previous = Double.NaN;
                                continue;
                            }
                            double water = levels.seaLevel + sample.baseNoise * levels.baseHeight;
                            if (water > previous + .001) {
                                upward++;
                                if (water - previous > largestRise) { largestRise = water - previous; System.out.printf(Locale.ROOT, "rise=%.5f seed=%d world=%d,%d grid=%d,%d t=%.3f lake=%s%n", largestRise, seed, wx, wz, tile.gridX(i), tile.gridZ(i), k / 200d, lake); }
                            }
                            previous = water;
                        }
                    }
                }
            }
            System.out.printf(Locale.ROOT, "seed=%d transitionEdges=%d lakeEntries=%d confluenceEntries=%d upwardSteps=%d largestRise=%.5f junctions=%d junctionWaterColumns=%d largestJunctionSpread=%.5f oceanSamples=%d inlandDrySamples=%d%n",
                    seed, edges, lakeEdges, confluenceEdges, upward, largestRise, junctions, junctionColumns, largestSpread, oceanGaps, gaps - oceanGaps);
            if (upward != 0 || gaps != oceanGaps) throw new AssertionError("Water transition rises or disconnects inland");
            if (largestSpread > 0.01) throw new AssertionError("Channels meet at different water levels");
            if (edges == 0 || junctions == 0) throw new AssertionError("No active transitions");
        }
    }
}
