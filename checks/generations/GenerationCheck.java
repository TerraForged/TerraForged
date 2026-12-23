import com.terraforged.mod.util.storage.TwoGenerationCache;

import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class GenerationCheck {
    public static void main(String[] args) throws Exception {
        rotation();
        canonicalKey();
        factoryFailure();
        concurrentFactory();
        retainedFuture();
        System.out.println("Two-generation cache checks passed");
    }

    private static void rotation() {
        var cache = new TwoGenerationCache<Integer, Integer>(4);
        for (int i = 0; i < 4; i++) cache.computeIfAbsent(i, key -> key);
        check(cache.size() == 4, "Both generations must remain bounded");
        check(cache.get(2) == 2, "Young hit missing");
        cache.computeIfAbsent(4, key -> key);
        check(cache.get(0) == null && cache.get(1) == null, "Old generation not evicted");
        check(cache.remove(2) == 2, "Old removal failed");
        check(cache.remove(4) == 4, "Young removal failed");
        check(cache.remove(4) == null, "Removed entry retained");
        for (int i = 5; i < 100; i++) {
            cache.computeIfAbsent(i, key -> key);
            check(cache.size() <= 4, "Capacity exceeded");
        }
        cache.clear();
        check(cache.size() == 0, "Clear failed");
        for (int capacity : new int[] {-2, 0, 1, 3}) {
            try {
                new TwoGenerationCache<>(capacity);
                throw new AssertionError("Invalid capacity accepted");
            } catch (IllegalArgumentException expected) {
            }
        }
    }

    private static void canonicalKey() {
        var cache = new TwoGenerationCache<Key, Object>(4);
        var stored = new Key(1);
        var value = new Object();
        cache.computeIfAbsent(stored, key -> value);
        cache.computeIfAbsent(new Key(2), key -> new Object());
        cache.computeIfAbsent(new Key(3), key -> new Object());
        cache.computeIfAbsent(new Key(4), key -> new Object());
        var lookup = new Key(1);
        check(cache.get(lookup) == value, "Old promotion failed");
        lookup.value = 99;
        check(cache.get(new Key(1)) == value, "Promotion stored mutable lookup key");
        check(cache.get(new Key(2)) == null, "Promotion should rotate full young generation");
        check(cache.remove(new Key(1)) == value, "Promoted entry not removable");
    }

    private static void factoryFailure() {
        var cache = new TwoGenerationCache<Integer, Integer>(4);
        for (int i = 0; i < 4; i++) cache.computeIfAbsent(i, key -> key);
        var failure = new IllegalStateException("injected");
        try {
            cache.computeIfAbsent(4, key -> { throw failure; });
            throw new AssertionError("Factory failure suppressed");
        } catch (IllegalStateException actual) {
            check(actual == failure, "Factory failure replaced");
        }
        check(cache.computeIfAbsent(5, key -> null) == null, "Null factory result changed");
        check(cache.size() == 4, "Failed factory changed capacity");
        for (int i = 0; i < 4; i++) check(cache.remove(i) == i, "Failed factory evicted existing entry");
    }

    private static void concurrentFactory() throws Exception {
        var cache = new TwoGenerationCache<Integer, Object>(4);
        var count = new AtomicInteger();
        var start = new CountDownLatch(1);
        var expected = new Object();
        try (var executor = Executors.newFixedThreadPool(8)) {
            var tasks = new ArrayList<Future<Object>>();
            for (int i = 0; i < 32; i++) {
                tasks.add(executor.submit(() -> {
                    start.await();
                    return cache.computeIfAbsent(1, key -> {
                        count.incrementAndGet();
                        return expected;
                    });
                }));
            }
            start.countDown();
            for (var task : tasks) check(task.get(10, TimeUnit.SECONDS) == expected, "Concurrent value not shared");
        }
        check(count.get() == 1, "Factory invoked more than once");
    }

    private static void retainedFuture() {
        var cache = new TwoGenerationCache<Integer, CompletableFuture<int[]>>(2);
        var retained = cache.computeIfAbsent(1, key -> new CompletableFuture<>());
        cache.computeIfAbsent(2, key -> new CompletableFuture<>());
        cache.computeIfAbsent(3, key -> new CompletableFuture<>());
        check(cache.get(1) == null, "Retained entry not evicted");
        var data = new int[] {7, 11};
        retained.complete(data);
        cache.clear();
        check(retained.join() == data && data[0] == 7 && data[1] == 11, "Eviction changed retained future or value");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static class Key {
        private int value;

        private Key(int value) {
            this.value = value;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && key.value == value;
        }

        @Override
        public int hashCode() {
            return value;
        }
    }
}
