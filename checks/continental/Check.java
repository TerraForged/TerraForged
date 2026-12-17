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
        var sizeField = DrainagePlanner.class.getDeclaredField("SIZE");
        sizeField.setAccessible(true);
        int size = sizeField.getInt(null);
        var method = DrainagePlanner.class.getDeclaredMethod("lakes", float[].class, byte[].class);
        method.setAccessible(true);
        float[] height = new float[size * size];
        byte[] direction = new byte[height.length];
        Arrays.fill(height, 200);
        int root = size / 2 * size + size / 2;
        height[root] = 100;
        direction[root] = 4;
        float[] result = (float[]) method.invoke(null, height, direction);
        if (Arrays.stream(box(result)).noneMatch(v -> v == 104)) throw new AssertionError("Closed bowl rejected");
        for (int x = 1; x <= 8; x++) height[root + x] = 101;
        result = (float[]) method.invoke(null, height, direction);
        for (float value : result) if (Float.isFinite(value)) throw new AssertionError("Open boundary lake accepted");
        Arrays.fill(height, 200);
        height[root] = 100;
        height[root + 1] = 99;
        result = (float[]) method.invoke(null, height, direction);
        for (float value : result) if (Float.isFinite(value)) throw new AssertionError("Lower root lake accepted");
        System.out.println("certifiedLakeFixtures=3 passed");
    }

    private static Float[] box(float[] input) {
        Float[] result = new Float[input.length];
        for (int i = 0; i < input.length; i++) result[i] = input[i];
        return result;
    }

    private static void validate(DrainageTile tile) {
        for (int i = 0; i < DrainageTile.SIZE * DrainageTile.SIZE; i++) {
            for (float value : new float[]{tile.height(i), tile.filled(i), tile.width(i), tile.tangentX(i), tile.tangentZ(i)}) if (!Float.isFinite(value)) throw new AssertionError("Nonfinite tile value");
            if (tile.flow(i) < 0) throw new AssertionError("Negative flow");
            float lake = tile.lakeLevel(i);
            if (!Float.isNaN(lake) && (!Float.isFinite(lake) || lake <= tile.filled(i) || tile.ocean(i))) throw new AssertionError("Invalid certified lake");
            int x = i % DrainageTile.SIZE, z = i / DrainageTile.SIZE;
            if (x == 0 || z == 0 || x == DrainageTile.SIZE - 1 || z == DrainageTile.SIZE - 1) continue;
            int parent = tile.parent(i);
            if (parent < 0) continue;
            int comparison = Float.compare(tile.filled(parent), tile.filled(i));
            boolean descendingTie = tile.gridZ(parent) < tile.gridZ(i) || tile.gridZ(parent) == tile.gridZ(i) && tile.gridX(parent) < tile.gridX(i);
            if (comparison > 0 || comparison == 0 && !descendingTie) throw new AssertionError("Parent does not strictly descend potential");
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
        return new int[]{Float.floatToRawIntBits(tile.height(i)), Float.floatToRawIntBits(tile.filled(i)), tile.flow(i), Float.floatToRawIntBits(tile.width(i)), Float.floatToRawIntBits(tile.tangentX(i)), Float.floatToRawIntBits(tile.tangentZ(i)), Float.floatToRawIntBits(tile.lakeLevel(i)), (int) Double.doubleToRawLongBits(tile.riverX(i)), (int) (Double.doubleToRawLongBits(tile.riverX(i)) >>> 32), (int) Double.doubleToRawLongBits(tile.riverZ(i)), (int) (Double.doubleToRawLongBits(tile.riverZ(i)) >>> 32), Float.floatToRawIntBits(tile.waterfallPosition(i))};
    }

    private static byte[] hash(DrainageTile tile) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        ByteBuffer buffer = ByteBuffer.allocate(48);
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
