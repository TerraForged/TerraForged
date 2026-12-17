package com.terraforged.mod.worldgen.noise.continent.river;

import com.terraforged.mod.util.storage.TwoGenerationCache;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;

public final class WatershedCache<T> {
    private final TwoGenerationCache<Key, CompletableFuture<T>> cache;
    private final Key lookup = new Key(0, 0);

    public WatershedCache(int capacity) {
        cache = new TwoGenerationCache<>(capacity);
    }

    public T get(int seed, long domain, Factory<T> factory) {
        CompletableFuture<T> future;
        boolean owner = false;
        synchronized (this) {
            lookup.seed = seed;
            lookup.domain = domain;
            future = cache.get(lookup);
            if (future == null) {
                future = cache.computeIfAbsent(new Key(seed, domain), key -> new CompletableFuture<>());
                owner = true;
            }
        }
        if (owner) {
            try {
                future.complete(Objects.requireNonNull(factory.create(seed, domain)));
            } catch (Throwable error) {
                future.completeExceptionally(error);
                synchronized (this) {
                    lookup.seed = seed;
                    lookup.domain = domain;
                    if (cache.get(lookup) == future) cache.remove(lookup);
                }
                if (error instanceof Error fatal) throw fatal;
            }
        }
        return future.join();
    }

    @FunctionalInterface
    public interface Factory<T> {
        T create(int seed, long domain);
    }

    private static final class Key {
        private int seed;
        private long domain;

        private Key(int seed, long domain) {
            this.seed = seed;
            this.domain = domain;
        }

        @Override
        public int hashCode() {
            return 31 * seed + Long.hashCode(domain);
        }

        @Override
        public boolean equals(Object object) {
            return object instanceof Key key && seed == key.seed && domain == key.domain;
        }
    }
}
