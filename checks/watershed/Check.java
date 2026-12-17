import com.terraforged.mod.worldgen.noise.continent.watershed.Watershed;
import com.terraforged.mod.worldgen.noise.continent.watershed.WatershedPlanner;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

public class Check {
    public static void main(String[] args) throws Exception {
        for (int seed : new int[]{846731092, -17359241, 0}) {
            WatershedPlanner planner = new WatershedPlanner(4096);
            Map<String, byte[]> expected = new LinkedHashMap<>();
            for (int z = -2; z <= 2; z++) for (int x = -2; x <= 2; x++) {
                Watershed basin = planner.get(seed, x, z);
                validate(basin);
                long owner = com.terraforged.engine.util.pos.PosUtil.pack(x, z);
                for (int i = 0; i < basin.count(); i++) {
                    if (basin.height(i) > Watershed.SEA_LEVEL && planner.nearestDomain(seed, basin.x(i), basin.z(i)) != owner) throw new AssertionError("Dry node outside owner");
                }
                double ax = planner.anchorX(seed, x, z);
                double az = planner.anchorZ(seed, x, z);
                double bx = planner.anchorX(seed, x + 1, z);
                double bz = planner.anchorZ(seed, x + 1, z);
                double low = 0;
                double high = 1;
                for (int iteration = 0; iteration < 40; iteration++) {
                    double t = (low + high) * .5;
                    if (planner.nearestDomain(seed, ax + t * (bx - ax), az + t * (bz - az)) == owner) low = t;
                    else high = t;
                }
                double boundaryX = ax + high * (bx - ax);
                double boundaryZ = az + high * (bz - az);
                long neighbor = planner.nearestDomain(seed, boundaryX, boundaryZ);
                Watershed other = planner.get(seed, com.terraforged.engine.util.pos.PosUtil.unpackLeft(neighbor), com.terraforged.engine.util.pos.PosUtil.unpackRight(neighbor));
                if (Math.abs(basin.elevation(boundaryX, boundaryZ) - 31) > .001 || Math.abs(other.elevation(boundaryX, boundaryZ) - 31) > .001) throw new AssertionError("Dry or discontinuous domain boundary");
                expected.put(x + "," + z, hash(basin));
            }
            var keys = new ArrayList<>(expected.keySet());
            Collections.reverse(keys);
            WatershedPlanner fresh = new WatershedPlanner(4096);
            for (String key : keys) compare(fresh, seed, key, expected.get(key));
            for (int i = 0; i < 64; i++) planner.get(seed, 1000 + i, -1000);
            for (String key : keys) compare(planner, seed, key, expected.get(key));
            try (ExecutorService workers = Executors.newFixedThreadPool(4)) {
                var tasks = new ArrayList<Callable<Void>>();
                for (String key : keys) tasks.add(() -> { compare(planner, seed, key, expected.get(key)); return null; });
                for (Future<Void> result : workers.invokeAll(tasks)) result.get();
            }
            System.out.println("seed=" + seed + " basins=25 nodes=" + 25 * Watershed.SIZE * Watershed.SIZE + " passed");
        }
    }

    private static void validate(Watershed basin) {
        boolean[] connected = new boolean[basin.count()];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int i = 0; i < basin.count(); i++) {
            if (i % basin.size() == 0 || i % basin.size() == basin.size() - 1 || i / basin.size() == 0 || i / basin.size() == basin.size() - 1) {
                connected[i] = true;
                queue.add(i);
            }
        }
        while (!queue.isEmpty()) {
            int cell = queue.remove();
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                int x = cell % basin.size() + dx;
                int z = cell / basin.size() + dz;
                if (x < 0 || z < 0 || x >= basin.size() || z >= basin.size()) continue;
                int next = z * basin.size() + x;
                if (!connected[next] && basin.height(next) <= Watershed.SEA_LEVEL) {
                    connected[next] = true;
                    queue.add(next);
                }
            }
        }
        for (int i = 0; i < basin.count(); i++) if (basin.ocean(i) != connected[i]) throw new AssertionError("Ocean connectivity mismatch");
        long[] incoming = new long[basin.count()];
        long roots = 0;
        int contributing = 0;
        for (int i = 0; i < basin.count(); i++) {
            if (!Float.isFinite(basin.height(i)) || !Float.isFinite(basin.filled(i))) throw new AssertionError("Nonfinite height");
            if (basin.filled(i) < basin.height(i)) throw new AssertionError("Filled terrain below ground");
            boolean edge = i % basin.size() == 0 || i % basin.size() == basin.size() - 1 || i / basin.size() == 0 || i / basin.size() == basin.size() - 1;
            if (edge && (basin.height(i) != Watershed.SEA_LEVEL - 32 || basin.filled(i) != Watershed.SEA_LEVEL || basin.parent(i) != -1)) throw new AssertionError("Discontinuous ocean boundary");
            int parent = basin.parent(i);
            if (parent < 0) {
                if (!basin.ocean(i) || basin.height(i) > Watershed.SEA_LEVEL) throw new AssertionError("Noncoastal root");
                roots += basin.flow(i);
            } else {
                contributing++;
                if (parent >= basin.count() || basin.filled(parent) > basin.filled(i)) throw new AssertionError("Invalid parent");
                if (Math.abs(parent % basin.size() - i % basin.size()) > 1 || Math.abs(parent / basin.size() - i / basin.size()) > 1) throw new AssertionError("Nonadjacent parent");
                incoming[parent] += basin.flow(i);
            }
            int cursor = i;
            for (int steps = 0; cursor >= 0; steps++) {
                if (steps >= basin.count()) throw new AssertionError("Cycle");
                cursor = basin.parent(cursor);
            }
            if (!Float.isFinite(basin.elevation(basin.x(i), basin.z(i))) || !Float.isFinite(basin.waterLevel(basin.x(i), basin.z(i)))) throw new AssertionError("Nonfinite interpolation");
        }
        for (int i = 0; i < basin.count(); i++) if (basin.flow(i) != incoming[i] + (basin.ocean(i) ? 0 : 1)) throw new AssertionError("Flow not conserved");
        if (roots != contributing) throw new AssertionError("Outlet accumulation mismatch");
        for (int z = 0; z < basin.size() - 1; z++) for (int x = 0; x < basin.size() - 1; x++) {
            int index = z * basin.size() + x;
            double px = basin.x(index) + basin.step() * .37;
            double pz = basin.z(index) + basin.step() * .61;
            float lake = basin.lakeLevel(px, pz);
            if (Float.isFinite(lake)) {
                if (lake <= basin.elevation(px, pz) + .5f) throw new AssertionError("Lake below ground");
                boolean corner = false;
                for (int candidate : new int[]{index, index + 1, index + basin.size(), index + basin.size() + 1}) {
                    corner |= Float.floatToRawIntBits(lake) == Float.floatToRawIntBits(basin.filled(candidate));
                }
                if (!corner) throw new AssertionError("Lake not at exact spill level");
            } else if (!Float.isNaN(lake)) throw new AssertionError("Infinite lake");
        }
        for (double x : new double[]{basin.minX(), basin.minX() - 1, basin.minX() + basin.radius() * 2}) {
            if (!Float.isFinite(basin.elevation(x, basin.centerZ()))) throw new AssertionError("Boundary sample");
        }
    }

    private static byte[] hash(Watershed basin) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        ByteBuffer value = ByteBuffer.allocate(16);
        for (int i = 0; i < basin.count(); i++) {
            value.clear();
            value.putFloat(basin.height(i)).putFloat(basin.filled(i)).putInt(basin.parent(i)).putInt(basin.flow(i));
            digest.update(value.array());
        }
        return digest.digest();
    }

    private static void compare(WatershedPlanner planner, int seed, String key, byte[] expected) throws Exception {
        String[] cell = key.split(",");
        Watershed basin = planner.get(seed, Integer.parseInt(cell[0]), Integer.parseInt(cell[1]));
        if (!Arrays.equals(expected, hash(basin))) throw new AssertionError("Nondeterministic basin " + key);
    }
}
