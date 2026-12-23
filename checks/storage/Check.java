import com.terraforged.mod.util.storage.LossyCache;

import java.util.concurrent.atomic.AtomicInteger;

public class Check {
    public static void main(String[] args) throws Exception {
        var small = LossyCache.concurrent(1, 128, Object[]::new, value -> {});
        var seedOne = small.computeIfAbsent(1, 1, (seed, key) -> new Object());
        var seedTwo = small.computeIfAbsent(2, 1, (seed, key) -> new Object());
        if (seedOne == seedTwo) throw new AssertionError("seed isolation");
        if (small.computeIfAbsent(2, 1, (seed, key) -> new Object()) != seedTwo) throw new AssertionError("seed hit");
        var removed = new AtomicInteger();
        var cache = new LossyCache.Stamped<Object>(1, Object[]::new, value -> removed.incrementAndGet());
        var cached = cache.computeIfAbsent(1, 1, (seed, key) -> new Object());
        try {
            cache.computeIfAbsent(1, 2, (seed, key) -> { throw new IllegalStateException(); });
            throw new AssertionError("expected failure");
        } catch (IllegalStateException expected) {
            if (removed.get() != 0) throw new AssertionError("live value recycled on failure");
        }
        if (cache.computeIfAbsent(1, 1, (seed, key) -> new Object()) != cached) throw new AssertionError("lost value");
        cache.computeIfAbsent(1, 2, (seed, key) -> new Object());
        if (removed.get() != 1) throw new AssertionError("eviction count");
        System.out.println("Cache seed isolation, failure and eviction passed");
    }
}