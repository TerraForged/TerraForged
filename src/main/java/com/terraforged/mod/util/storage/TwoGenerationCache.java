package com.terraforged.mod.util.storage;

import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;

import java.util.Objects;
import java.util.function.Function;

public final class TwoGenerationCache<K, V> {
    private final int generationCapacity;
    private Object2ObjectLinkedOpenHashMap<K, V> young;
    private Object2ObjectLinkedOpenHashMap<K, V> old;

    public TwoGenerationCache(int capacity) {
        if (capacity < 2 || (capacity & 1) != 0) {
            throw new IllegalArgumentException("Capacity must be positive, even and at least two");
        }
        generationCapacity = capacity / 2;
        young = new Object2ObjectLinkedOpenHashMap<>(generationCapacity);
        old = new Object2ObjectLinkedOpenHashMap<>(generationCapacity);
    }

    public synchronized V get(K key) {
        Objects.requireNonNull(key);
        var value = young.get(key);
        if (value != null) return value;

        value = old.getAndMoveToFirst(key);
        if (value != null) {
            var storedKey = old.firstKey();
            old.removeFirst();
            insert(storedKey, value);
        }
        return value;
    }

    public synchronized V computeIfAbsent(K key, Function<? super K, ? extends V> factory) {
        Objects.requireNonNull(factory);
        var value = get(key);
        if (value != null) return value;

        value = factory.apply(key);
        if (value != null) insert(key, value);
        return value;
    }

    public synchronized V remove(K key) {
        Objects.requireNonNull(key);
        var value = young.remove(key);
        return value != null ? value : old.remove(key);
    }

    public synchronized int size() {
        return young.size() + old.size();
    }

    public synchronized void clear() {
        young.clear();
        old.clear();
    }

    private void insert(K key, V value) {
        if (young.size() == generationCapacity) {
            old.clear();
            var next = old;
            old = young;
            young = next;
        }
        young.put(key, value);
    }
}
