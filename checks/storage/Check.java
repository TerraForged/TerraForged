import com.terraforged.mod.util.storage.ObjectPool;
public class Check {
    public static void main(String[] args) throws Exception {
        var small = com.terraforged.mod.util.storage.LossyCache.concurrent(1, 128, Object[]::new, value -> {});
        var seedOne = small.computeIfAbsent(1, 1, (seed, key) -> new Object());
        var seedTwo = small.computeIfAbsent(2, 1, (seed, key) -> new Object());
        if (seedOne == seedTwo) throw new AssertionError("seed isolation");
        if (small.computeIfAbsent(2, 1, (seed, key) -> new Object()) != seedTwo) throw new AssertionError("seed hit");
        var removed = new java.util.concurrent.atomic.AtomicInteger();
        var cache = new com.terraforged.mod.util.storage.LossyCache.Stamped<Object>(1, Object[]::new, value -> removed.incrementAndGet());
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
        var pool = new ObjectPool<Object>(1, Object::new);
        var first = pool.take();
        pool.restore(first);
        pool.restore(new Object());
        if (pool.take() != first) throw new AssertionError("identity");
        for (int i = 0; i < 1000; i++) {
            pool.restore(first);
            if (pool.take() != first) throw new AssertionError("capacity");
        }
        var active = java.util.concurrent.ConcurrentHashMap.newKeySet();
        var workers = new Thread[8];
        var failure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
        for (int i = 0; i < workers.length; i++) {
            workers[i] = new Thread(() -> {
                try {
                    for (int j = 0; j < 10000; j++) {
                        var value = pool.take();
                        if (!active.add(value)) throw new AssertionError("duplicate checkout");
                        if (!active.remove(value)) throw new AssertionError("ownership");
                        pool.restore(value);
                    }
                } catch (Throwable t) { failure.set(t); }
            });
            workers[i].start();
        }
        for (var worker : workers) worker.join();
        if (failure.get() != null) throw new AssertionError(failure.get());
        System.out.println("Pool identity, capacity and concurrent ownership passed");
    }
}