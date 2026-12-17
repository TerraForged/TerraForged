import com.terraforged.engine.world.heightmap.ControlPoints;
import com.terraforged.mod.worldgen.noise.NoiseLevels;
import com.terraforged.mod.worldgen.noise.continent.ContinentGenerator;
import com.terraforged.mod.worldgen.noise.continent.config.ContinentConfig;
import com.terraforged.mod.worldgen.noise.continent.river.RiverGenerator;
import com.terraforged.mod.worldgen.noise.continent.river.RiverPieces;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.HashMap;
import java.util.HashSet;
import com.terraforged.mod.worldgen.noise.continent.cell.CellPoint;
import com.terraforged.engine.util.pos.PosUtil;

public class RiverOrderCheck {
    public static void main(String[] arguments) throws Exception {
        Method nodes = RiverGenerator.class.getDeclaredMethod("getNodes", int.class, int.class, int.class);
        nodes.setAccessible(true);
        if (arguments.length > 0 && arguments[0].equals("--baseline")) {
            ControlledContinent tied = new ControlledContinent();
            tied.put(0, 0, .8f, true);
            tied.put(1, 0, .4f, true);
            tied.put(0, 1, .4f, true);
            endpoint(nodes, tied, 1, 0, .5f, 0, false);
            System.out.println("baselinePhantomJoinFixture=passed");
            return;
        }
        Method downstream = RiverGenerator.class.getDeclaredMethod("selectDownstream", int.class, int.class, int.class);
        downstream.setAccessible(true);
        fixtures(nodes, downstream);
        int radius = arguments.length == 0 ? 24 : Integer.parseInt(arguments[0]);
        for (int seed : new int[]{846731092, -17359241, 0}) {
            RiverGenerator generator = create();
            Map<String, String> expected = new LinkedHashMap<>();
            Map<Long, Long> routes = new HashMap<>();
            int active = 0;
            for (int y = -radius; y <= radius; y++) {
                for (int x = -radius; x <= radius; x++) {
                    routes.put(PosUtil.pack(x, y), (Long) downstream.invoke(generator, seed, x, y));
                    RiverPieces pieces = (RiverPieces) nodes.invoke(generator, seed, x, y);
                    expected.put(x + "," + y, encode(pieces));
                    if (pieces.riverCount() > 0) active++;
                }
            }
            for (long start : routes.keySet()) {
                var visited = new HashSet<Long>();
                long cursor = start;
                while (routes.containsKey(cursor)) {
                    if (!visited.add(cursor)) throw new AssertionError("Routing cycle at " + seed + " " + cursor);
                    long next = routes.get(cursor);
                    if (next == cursor) break;
                    int distance = Math.abs(PosUtil.unpackLeft(next) - PosUtil.unpackLeft(cursor))
                            + Math.abs(PosUtil.unpackRight(next) - PosUtil.unpackRight(cursor));
                    if (distance != 1) throw new AssertionError("Nonadjacent route");
                    cursor = next;
                }
            }
            if (active == 0) throw new AssertionError("No active rivers sampled");
            var reverse = new ArrayList<>(expected.keySet());
            Collections.reverse(reverse);
            RiverGenerator fresh = create();
            for (String key : reverse) verify(nodes, fresh, seed, key, expected.get(key));
            for (int i = 0; i < 8192; i++) nodes.invoke(generator, seed, 100000 + i, -100000);
            for (String key : reverse) verify(nodes, generator, seed, key, expected.get(key));
            System.out.println("seed=" + seed + " cells=" + expected.size() + " active=" + active + " orderAndPressure=passed");
        }
    }

    private static void fixtures(Method nodes, Method downstream) throws Exception {
        ControlledContinent tied = new ControlledContinent();
        tied.put(0, 0, .8f, true);
        tied.put(1, 0, .4f, true);
        tied.put(0, 1, .4f, true);
        route(downstream, tied, 0, 0, 0, 1);
        endpoint(nodes, tied, 0, 0, 0, .5f, true);
        endpoint(nodes, tied, 0, 1, 0, .5f, true);
        endpoint(nodes, tied, 0, 0, .5f, 0, false);
        endpoint(nodes, tied, 1, 0, .5f, 0, false);
        sharedEndpoint(nodes, tied, 0, 0, 0, 1, 0, .5f);

        ControlledContinent plateau = new ControlledContinent();
        plateau.put(0, 0, .5f, true);
        plateau.put(1, 0, .5f, true);
        route(downstream, plateau, 0, 0, 0, 0);
        route(downstream, plateau, 1, 0, 0, 0);

        ControlledContinent unique = new ControlledContinent();
        unique.put(0, 0, .8f, true);
        unique.put(-1, 0, .2f, true);
        route(downstream, unique, 0, 0, -1, 0);
        route(downstream, unique, -1, 0, -1, 0);
        endpoint(nodes, unique, 0, 0, -.5f, 0, true);
        endpoint(nodes, unique, -1, 0, -.5f, 0, true);

        ControlledContinent coast = new ControlledContinent();
        coast.put(0, 0, .5f, true);
        coast.put(1, 0, 0, false);
        endpoint(nodes, coast, 0, 0, 1, 0, true);
        coast = new ControlledContinent();
        coast.put(0, 0, .5f, true);
        coast.put(1, 0, 0, false);
        coast.put(-1, 0, .2f, true);
        coast.put(0, 1, .2f, true);
        coast.put(0, -1, .2f, true);
        RiverPieces culled = (RiverPieces) nodes.invoke(coast.riverGenerator, 1, 0, 0);
        if (culled.riverCount() != 0) throw new AssertionError("Isolated coastal source was not culled");
        System.out.println("routingFixtures=passed");
    }

    private static void sharedEndpoint(Method method, ControlledContinent continent, int ax, int ay, int bx, int by, float x, float y) throws Exception {
        float[] a = endpointValues((RiverPieces) method.invoke(continent.riverGenerator, 1, ax, ay), x, y);
        float[] b = endpointValues((RiverPieces) method.invoke(continent.riverGenerator, 1, bx, by), x, y);
        if (Float.floatToRawIntBits(a[0]) != Float.floatToRawIntBits(b[0])
                || Float.floatToRawIntBits(a[1]) != Float.floatToRawIntBits(b[1])) {
            throw new AssertionError("Shared midpoint height/radius mismatch");
        }
    }

    private static float[] endpointValues(RiverPieces pieces, float x, float y) {
        for (int i = 0; i < pieces.riverCount(); i++) {
            var node = pieces.river(i);
            if (node.ax() == x && node.ay() == y) return new float[]{node.ah(), node.ar()};
            if (node.bx() == x && node.by() == y) return new float[]{node.bh(), node.br()};
        }
        throw new AssertionError("Missing shared midpoint");
    }

    private static void route(Method method, ControlledContinent continent, int x, int y, int targetX, int targetY) throws Exception {
        long actual = (Long) method.invoke(continent.riverGenerator, 1, x, y);
        if (actual != PosUtil.pack(targetX, targetY)) throw new AssertionError("Unexpected downstream route");
    }

    private static void endpoint(Method method, ControlledContinent continent, int x, int y, float px, float py, boolean expected) throws Exception {
        RiverPieces pieces = (RiverPieces) method.invoke(continent.riverGenerator, 1, x, y);
        boolean found = false;
        for (int i = 0; i < pieces.riverCount(); i++) {
            var node = pieces.river(i);
            found |= node.ax() == px && node.ay() == py || node.bx() == px && node.by() == py;
        }
        if (found != expected) throw new AssertionError("River join mismatch at " + x + "," + y + " endpoint " + px + "," + py);
    }

    private static final class ControlledContinent extends ContinentGenerator {
        private final Map<Long, CellPoint> points = new HashMap<>();

        private ControlledContinent() {
            super(new ContinentConfig(), new NoiseLevels(true, 1, 62, 22, 480, 128), new ControlPoints(new com.terraforged.engine.settings.WorldSettings.ControlPoints()));
        }

        private void put(int x, int y, float height, boolean land) {
            CellPoint point = new CellPoint();
            point.px = x;
            point.py = y;
            point.noise = land ? 1 : 0;
            point.noise0 = height;
            points.put(PosUtil.pack(x, y), point);
        }

        @Override
        public CellPoint getCell(int seed, int x, int y) {
            long key = PosUtil.pack(x, y);
            if (!points.containsKey(key)) put(x, y, 1, true);
            return points.get(key);
        }
    }

    private static RiverGenerator create() {
        return new ContinentGenerator(new ContinentConfig(), new NoiseLevels(true, 1, 62, 22, 480, 128), new ControlPoints(new com.terraforged.engine.settings.WorldSettings.ControlPoints())).riverGenerator;
    }

    private static void verify(Method nodes, RiverGenerator generator, int seed, String key, String expected) throws Exception {
        String[] coordinate = key.split(",");
        RiverPieces actual = (RiverPieces) nodes.invoke(generator, seed, Integer.parseInt(coordinate[0]), Integer.parseInt(coordinate[1]));
        if (!expected.equals(encode(actual))) throw new AssertionError("River output changed: " + seed + " " + key);
    }

    private static String encode(RiverPieces pieces) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < pieces.riverCount(); i++) result.append(pieces.river(i)).append(';');
        result.append('|');
        for (int i = 0; i < pieces.lakeCount(); i++) result.append(pieces.lake(i)).append(';');
        return result.toString();
    }
}
