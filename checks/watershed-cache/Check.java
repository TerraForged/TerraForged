import com.terraforged.mod.worldgen.noise.continent.river.WatershedCache;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class Check {
    public static void main(String[] args) throws Exception {
        var cache = new WatershedCache<Object>(4);
        var calls = new AtomicInteger();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        WatershedCache.Factory<Object> factory = (seed, key) -> {
            calls.incrementAndGet();
            entered.countDown();
            try {
                if (!release.await(5, TimeUnit.SECONDS)) throw new AssertionError("Blocked factory");
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
            return new Object();
        };
        try (var executor = Executors.newFixedThreadPool(3)) {
            var first = executor.submit(() -> cache.get(1, 2, factory));
            if (!entered.await(5, TimeUnit.SECONDS)) throw new AssertionError("Factory not entered");
            var second = executor.submit(() -> cache.get(1, 2, factory));
            var independent = executor.submit(() -> cache.get(2, 2, (seed, key) -> new Object()));
            Object other;
            try {
                other = independent.get(5, TimeUnit.SECONDS);
            } finally {
                release.countDown();
            }
            Object owned = first.get();
            if (second.get() != owned || calls.get() != 1 || other == owned) throw new AssertionError("Publication failed");
            for (int i = 10; i < 20; i++) cache.get(1, i, (seed, key) -> new Object());
            if (cache.get(1, 2, (seed, key) -> new Object()) == owned) throw new AssertionError("No eviction");
        }
        try {
            cache.get(5, 6, (seed, key) -> { throw new IllegalStateException("Expected"); });
            throw new AssertionError("Failure swallowed");
        } catch (java.util.concurrent.CompletionException expected) {
            if (!(expected.getCause() instanceof IllegalStateException)) throw expected;
        }
        cache.get(5, 6, (seed, key) -> new Object());
        System.out.println("Watershed cache sharing, independent builds, seed isolation, eviction and failure retry passed");
    }
}
