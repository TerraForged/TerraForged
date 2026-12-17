import com.terraforged.engine.settings.WorldSettings;
import com.terraforged.engine.world.heightmap.ControlPoints;
import com.terraforged.mod.worldgen.noise.NoiseLevels;
import com.terraforged.mod.worldgen.noise.continent.ContinentGenerator;
import com.terraforged.mod.worldgen.noise.continent.config.ContinentConfig;
import com.terraforged.noise.util.Vec2f;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.ArrayList;

public class Check {
    public static void main(String[] args) throws Exception {
        int[] seeds = {123, -456, 789};
        Vec2f[] expected = new Vec2f[seeds.length];
        for (int i = 0; i < seeds.length; i++) expected[i] = generator().getWorldOffset(seeds[i]);
        if (same(expected[0], expected[1]) && same(expected[0], expected[2])) {
            throw new AssertionError("Fixture seeds must have distinct offsets");
        }
        var shared = generator();
        for (int index : new int[]{0, 1, 0, 2, 0}) {
            check(expected[index], shared.getWorldOffset(seeds[index]));
        }
        try (var executor = Executors.newFixedThreadPool(seeds.length)) {
            var start = new CountDownLatch(1);
            var futures = new ArrayList<Future<?>>();
            for (int i = 0; i < seeds.length; i++) {
                int index = i;
                futures.add(executor.submit(() -> {
                    try {
                        start.await();
                    } catch (InterruptedException e) {
                        throw new RuntimeException(e);
                    }
                    for (int j = 0; j < 20; j++) {
                        check(expected[index], shared.getWorldOffset(seeds[index]));
                    }
                }));
            }
            start.countDown();
            for (var future : futures) future.get();
        }
        System.out.println("World offsets match fresh generators across A-B-A and concurrent seed reuse");
    }

    private static ContinentGenerator generator() {
        return new ContinentGenerator(new ContinentConfig(), new NoiseLevels(false, 1, 62, 22, 480, 128),
                new ControlPoints(new WorldSettings.ControlPoints()));
    }

    private static void check(Vec2f expected, Vec2f actual) {
        if (!same(expected, actual)) throw new AssertionError("Expected " + expected.x + "," + expected.y
                + " but got " + actual.x + "," + actual.y);
    }

    private static boolean same(Vec2f a, Vec2f b) {
        return Float.floatToRawIntBits(a.x) == Float.floatToRawIntBits(b.x)
                && Float.floatToRawIntBits(a.y) == Float.floatToRawIntBits(b.y);
    }
}
