import com.terraforged.mod.worldgen.noise.continent.continental.*;
import java.util.*;

/** Exhaustive drainage invariants over every core node of a block of tiles. */
public class Hydrology {
    public static void main(String[] args) {
        int radius = args.length > 0 ? Integer.parseInt(args[0]) : 4;
        for (int seed : new int[]{846731092, -17359241, 0}) {
            DrainagePlanner planner = new DrainagePlanner(new ContinentalField());
            long land = 0, unreached = 0, rivers = 0, toOcean = 0, toSea = 0, lakeNodes = 0, fillNodes = 0, anomalies = 0, sources = 0;
            int longest = 0;
            float deepestFill = 0, deepestLake = 0, deepestCut = 0;
            Set<Long> seas = new HashSet<>();
            long start = System.nanoTime();
            for (int tz = -radius; tz <= radius; tz++) for (int tx = -radius; tx <= radius; tx++) planner.get(seed, tx * 32, tz * 32);
            double buildMs = (System.nanoTime() - start) / 1e6;
            for (int tz = -radius; tz <= radius; tz++) for (int tx = -radius; tx <= radius; tx++) {
                DrainageTile tile = planner.get(seed, tx * 32, tz * 32);
                anomalies += tile.anomalies();
                for (int dz = 0; dz < 32; dz++) for (int dx = 0; dx < 32; dx++) {
                    int i = tile.index(tx * 32 + dx, tz * 32 + dz);
                    if (tile.ocean(i)) continue;
                    land++;
                    if (tile.level(i) == DrainagePlanner.UNREACHED) {
                        unreached++;
                        if (tile.parent(i) >= 0 || tile.flow(i) != 0) throw new AssertionError("Unreached node carries drainage");
                        continue;
                    }
                    float lake = tile.lakeLevel(i);
                    if (Float.isFinite(lake)) {
                        lakeNodes++;
                        deepestLake = Math.max(deepestLake, lake - tile.height(i));
                        if (lake != tile.waterLevel(i)) throw new AssertionError("Lake level differs from node water level");
                        if (tile.fill(i) != 0) throw new AssertionError("Lake node is also filled");
                    }
                    if (tile.fill(i) > 0) { fillNodes++; deepestFill = Math.max(deepestFill, tile.fill(i)); }
                    int parent = tile.parent(i);
                    if (tile.terminal(i)) {
                        if (parent >= 0) throw new AssertionError("Terminal has a parent");
                        if (!Float.isFinite(lake)) throw new AssertionError("Inland sea node without water");
                        continue;
                    }
                    if (parent < 0) throw new AssertionError("Land node without downstream neighbour at " + tile.gridX(i) + "," + tile.gridZ(i));
                    if (tile.level(parent) > tile.level(i) || tile.level(parent) == tile.level(i) && tile.order(parent) >= tile.order(i)) throw new AssertionError("Parent is not strictly lower");
                    if (tile.flow(parent) < tile.flow(i)) throw new AssertionError("Flow decreases downstream");
                    if (tile.river(i) && !tile.ocean(parent) && !tile.terminal(parent) && !tile.river(parent)) throw new AssertionError("River vanishes downstream");
                    if (tile.river(i) && tile.width(parent) < tile.width(i) && !tile.ocean(parent)) throw new AssertionError("River narrows downstream");
                    if (!tile.river(i)) continue;
                    rivers++;
                    deepestCut = Math.max(deepestCut, tile.height(i) - tile.waterLevel(i));
                    boolean source = true;
                    for (int nz = -1; nz <= 1 && source; nz++) for (int nx = -1; nx <= 1; nx++) {
                        int child = tile.index(tile.gridX(i) + nx, tile.gridZ(i) + nz);
                        if (child != i && tile.river(child) && tile.parent(child) == i) { source = false; break; }
                    }
                    if (!source) continue;
                    sources++;
                    int x = tile.gridX(i), z = tile.gridZ(i), steps = 0, previous = Integer.MAX_VALUE;
                    float previousWidth = 0;
                    while (true) {
                        DrainageTile current = planner.get(seed, x, z);
                        int n = current.index(x, z);
                        if (current.level(n) > previous) throw new AssertionError("Water level rises downstream");
                        previous = current.level(n);
                        if (current.ocean(n)) { toOcean++; break; }
                        if (current.terminal(n)) { toSea++; seas.add((long) x << 32 | z & 0xffffffffL); break; }
                        if (!current.river(n)) throw new AssertionError("River ends on dry land at " + x + "," + z);
                        if (current.width(n) < previousWidth) throw new AssertionError("Width decreases downstream");
                        previousWidth = current.width(n);
                        int p = current.parent(n);
                        x = current.gridX(p); z = current.gridZ(p);
                        if (++steps > 100000) throw new AssertionError("Unbounded route");
                    }
                    longest = Math.max(longest, steps);
                }
            }
            int tiles = (radius * 2 + 1) * (radius * 2 + 1);
            System.out.printf(Locale.ROOT, "seed=%d tiles=%d landNodes=%d unreached=%d (%.3f%%) riverNodes=%d sources=%d toOcean=%d toInlandSea=%d inlandSeas=%d dryEnds=0 anomalies=%d%n",
                    seed, tiles, land, unreached, 100.0 * unreached / Math.max(1, land), rivers, sources, toOcean, toSea, seas.size(), anomalies);
            System.out.printf(Locale.ROOT, "  longestRouteNodes=%d lakeNodes=%d deepestLake=%.1f filledNodes=%d deepestFill=%.1f deepestCut=%.1f coldBuildMsPerTile=%.2f%n",
                    longest, lakeNodes, deepestLake, fillNodes, deepestFill, deepestCut, buildMs / tiles);
            if (anomalies != 0) throw new AssertionError("Unplanned sinks");
        }
    }
}
