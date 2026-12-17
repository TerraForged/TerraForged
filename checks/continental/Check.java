import com.terraforged.mod.worldgen.noise.continent.continental.*;
import java.security.MessageDigest;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.*;

public class Check {
    public static void main(String[] args) throws Exception {
        lakes();
        for (int seed : new int[]{846731092, -17359241, 0}) {
            DrainagePlanner planner = new DrainagePlanner(new ContinentalField());
            Map<String, byte[]> expected = new LinkedHashMap<>();
            int overlaps = 0;
            for (int z = -2; z <= 2; z++) for (int x = -2; x <= 2; x++) {
                int gx = x * DrainageTile.CORE, gz = z * DrainageTile.CORE;
                DrainageTile tile = planner.get(seed, gx, gz);
                validate(tile);
                expected.put(gx + "," + gz, hash(tile));
                overlaps += overlap(tile, planner.get(seed, gx + DrainageTile.CORE, gz));
                overlaps += overlap(tile, planner.get(seed, gx, gz + DrainageTile.CORE));
            }
            var keys = new ArrayList<>(expected.keySet());
            Collections.reverse(keys);
            DrainagePlanner fresh = new DrainagePlanner(new ContinentalField());
            for (String key : keys) same(fresh, seed, key, expected.get(key));
            for (int i = 0; i < 96; i++) planner.get(seed, 32000 + i * DrainageTile.CORE, -32000);
            try (ExecutorService workers = Executors.newFixedThreadPool(4)) {
                List<Callable<Void>> tasks = new ArrayList<>();
                for (String key : keys) tasks.add(() -> { same(planner, seed, key, expected.get(key)); return null; });
                for (Future<Void> result : workers.invokeAll(tasks)) result.get();
            }
            System.out.println("seed=" + seed + " tiles=25 overlapComparisons=" + overlaps + " reversePressureConcurrent=passed");
        }
    }

    private static void lakes() throws Exception {
        var method = DrainagePlanner.class.getDeclaredMethod("lakes", int.class, int.class, int.class, float[].class, int[].class, boolean[].class, int.class, int.class, float[].class, float[].class);
        method.setAccessible(true);
        int size = 96, border = 30, stored = size - border * 2, unit = DrainagePlanner.UNIT;
        int root = size / 2 * size + size / 2, target = (size / 2 - border) * stored + size / 2 - border;
        // The lake/wetland choice is seeded per basin, so scan seeds for one of each.
        boolean lakeSeen = false, wetlandSeen = false;
        for (int seed = 0; seed < 64; seed++) {
            float[] height = new float[size * size];
            int[] level = new int[height.length];
            Arrays.fill(height, 200);
            for (int i = 0; i < level.length; i++) level[i] = 200 * unit;
            height[root] = 100; level[root] = 104 * unit;
            float[] lake = new float[stored * stored], fill = new float[stored * stored];
            method.invoke(null, seed, 0, 0, height, level, new boolean[height.length], size, border, lake, fill);
            if (lake[target] == 104 && fill[target] == 0) lakeSeen = true;
            else if (Float.isNaN(lake[target]) && fill[target] == 4) wetlandSeen = true;
            else throw new AssertionError("Closed bowl is neither lake nor filled basin");
            // Open basin: reaches the search radius, so it must be filled ground, never water.
            for (int x = 1; x <= 8; x++) { height[root + x] = 101; level[root + x] = 104 * unit; }
            method.invoke(null, seed, 0, 0, height, level, new boolean[height.length], size, border, lake, fill);
            for (float value : lake) if (Float.isFinite(value)) throw new AssertionError("Open boundary lake accepted");
            if (fill[target] != 4) throw new AssertionError("Open basin not filled");
            // Inconsistent water levels inside one basin must not publish a lake.
            Arrays.fill(height, 200);
            for (int i = 0; i < level.length; i++) level[i] = 200 * unit;
            height[root] = 100; level[root] = 104 * unit; height[root + 1] = 101; level[root + 1] = 103 * unit;
            method.invoke(null, seed, 0, 0, height, level, new boolean[height.length], size, border, lake, fill);
            for (float value : lake) if (Float.isFinite(value)) throw new AssertionError("Stepped basin published as a lake");
            // An inland sea always has water at its fixed node.
            boolean[] pinned = new boolean[height.length];
            pinned[root] = true;
            level[root + 1] = 104 * unit;
            method.invoke(null, seed, 0, 0, height, level, pinned, size, border, lake, fill);
            if (lake[target] != 104 || lake[target + 1] != 104) throw new AssertionError("Inland sea not published");
        }
        if (!lakeSeen || !wetlandSeen) throw new AssertionError("Seeded lake/wetland choice never varied");
        System.out.println("basinFixtures=4 passed");
    }

    private static Float[] box(float[] input) {
        Float[] result = new Float[input.length];
        for (int i = 0; i < input.length; i++) result[i] = input[i];
        return result;
    }

    private static void validate(DrainageTile tile) {
        if (tile.anomalies() != 0) throw new AssertionError("Unplanned sink");
        for (int i = 0; i < DrainageTile.SIZE * DrainageTile.SIZE; i++) {
            for (float value : new float[]{tile.height(i), tile.width(i), tile.tangentX(i), tile.tangentZ(i), tile.fill(i)}) if (!Float.isFinite(value)) throw new AssertionError("Nonfinite tile value");
            if (tile.flow(i) < 0 || tile.flow(i) > DrainagePlanner.FLOW_LIMIT) throw new AssertionError("Flow out of range");
            float lake = tile.lakeLevel(i);
            if (!Float.isNaN(lake) && (!Float.isFinite(lake) || lake != tile.waterLevel(i) || tile.ocean(i))) throw new AssertionError("Invalid lake");
            if (tile.fill(i) < 0 || tile.fill(i) > 0 && !Float.isNaN(lake)) throw new AssertionError("Invalid basin fill");
            int x = i % DrainageTile.SIZE, z = i / DrainageTile.SIZE;
            if (x == 0 || z == 0 || x == DrainageTile.SIZE - 1 || z == DrainageTile.SIZE - 1) continue;
            int parent = tile.parent(i);
            boolean reached = tile.level(i) != DrainagePlanner.UNREACHED;
            if (parent < 0) {
                if (reached && !tile.ocean(i) && !tile.terminal(i)) throw new AssertionError("Reached land without a downstream neighbour");
                continue;
            }
            if (tile.level(parent) > tile.level(i) || tile.level(parent) == tile.level(i) && tile.order(parent) >= tile.order(i)) throw new AssertionError("Parent is not strictly lower");
            if (tile.flow(parent) < tile.flow(i)) throw new AssertionError("Flow decreases downstream");
            if (Math.abs(tile.gridX(parent) - tile.gridX(i)) > 1 || Math.abs(tile.gridZ(parent) - tile.gridZ(i)) > 1) throw new AssertionError("Nonadjacent parent");
        }
    }

    private static int overlap(DrainageTile a, DrainageTile b) {
        int count = 0;
        for (int i = 0; i < DrainageTile.SIZE * DrainageTile.SIZE; i++) {
            int j;
            try { j = b.index(a.gridX(i), a.gridZ(i)); } catch (IndexOutOfBoundsException outside) { continue; }
            if (!Arrays.equals(values(a, i), values(b, j))) throw new AssertionError("Tile seam mismatch at " + a.gridX(i) + "," + a.gridZ(i));
            try {
                int pa = a.parent(i), pb = b.parent(j);
                if ((pa < 0) != (pb < 0) || pa >= 0 && (a.gridX(pa) != b.gridX(pb) || a.gridZ(pa) != b.gridZ(pb))) throw new AssertionError("Parent seam mismatch");
            } catch (IndexOutOfBoundsException outerHalo) { }
            count++;
        }
        return count;
    }

    private static int[] values(DrainageTile tile, int i) {
        return new int[]{Float.floatToRawIntBits(tile.height(i)), tile.level(i), (int) tile.order(i), (int) (tile.order(i) >>> 32), Float.floatToRawIntBits(tile.fill(i)), tile.terminal(i) ? 1 : 0, tile.flow(i), Float.floatToRawIntBits(tile.width(i)), Float.floatToRawIntBits(tile.tangentX(i)), Float.floatToRawIntBits(tile.tangentZ(i)), Float.floatToRawIntBits(tile.lakeLevel(i)), (int) Double.doubleToRawLongBits(tile.riverX(i)), (int) (Double.doubleToRawLongBits(tile.riverX(i)) >>> 32), (int) Double.doubleToRawLongBits(tile.riverZ(i)), (int) (Double.doubleToRawLongBits(tile.riverZ(i)) >>> 32), Float.floatToRawIntBits(tile.waterfallPosition(i))};
    }

    private static byte[] hash(DrainageTile tile) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        ByteBuffer buffer = ByteBuffer.allocate(64);
        for (int i = 0; i < DrainageTile.SIZE * DrainageTile.SIZE; i++) {
            buffer.clear();
            for (int value : values(tile, i)) buffer.putInt(value);
            digest.update(buffer.array());
        }
        return digest.digest();
    }

    private static void same(DrainagePlanner planner, int seed, String key, byte[] expected) throws Exception {
        String[] coordinate = key.split(",");
        if (!Arrays.equals(expected, hash(planner.get(seed, Integer.parseInt(coordinate[0]), Integer.parseInt(coordinate[1]))))) throw new AssertionError("Nondeterministic tile " + key);
    }
}
