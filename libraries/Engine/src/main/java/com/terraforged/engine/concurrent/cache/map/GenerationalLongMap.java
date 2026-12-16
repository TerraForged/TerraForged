package com.terraforged.engine.concurrent.cache.map;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.function.Predicate;

public class GenerationalLongMap<T> implements LongMap<T> {
    private final int generationCapacity;
    private Long2ObjectOpenHashMap<T> young;
    private Long2ObjectOpenHashMap<T> old;

    public GenerationalLongMap(int capacity) {
        if (capacity < 2 || (capacity & 1) != 0) throw new IllegalArgumentException("Capacity must be positive and even");
        this.generationCapacity = capacity / 2;
        this.young = new Long2ObjectOpenHashMap<>(generationCapacity);
        this.old = new Long2ObjectOpenHashMap<>(generationCapacity);
    }

    @Override
    public synchronized int size() {
        return young.size() + old.size();
    }

    @Override
    public synchronized void clear() {
        young.clear();
        old.clear();
    }

    @Override
    public synchronized void remove(long key) {
        young.remove(key);
        old.remove(key);
    }

    public synchronized boolean remove(long key, T expected) {
        Objects.requireNonNull(expected);
        if (young.get(key) == expected) {
            young.remove(key);
            return true;
        }
        if (old.get(key) == expected) {
            old.remove(key);
            return true;
        }
        return false;
    }

    @Override
    public void remove(long key, Consumer<T> consumer) {
        T value;
        synchronized (this) {
            value = young.remove(key);
            if (value == null) value = old.remove(key);
        }
        if (value != null) consumer.accept(value);
    }

    @Override
    public synchronized int removeIf(Predicate<T> predicate) {
        int before = size();
        young.values().removeIf(predicate);
        old.values().removeIf(predicate);
        return before - size();
    }

    @Override
    public synchronized void put(long key, T value) {
        Objects.requireNonNull(value);
        if (young.containsKey(key)) {
            young.put(key, value);
            return;
        }
        old.remove(key);
        insert(key, value);
    }

    @Override
    public synchronized T get(long key) {
        T value = young.get(key);
        if (value != null) return value;
        value = old.remove(key);
        if (value != null) insert(key, value);
        return value;
    }

    @Override
    public synchronized T computeIfAbsent(long key, LongFunction<T> factory) {
        T value = get(key);
        if (value != null) return value;
        value = factory.apply(key);
        if (value != null) put(key, value);
        return value;
    }

    private void insert(long key, T value) {
        if (young.size() >= generationCapacity) {
            old.clear();
            var empty = old;
            old = young;
            young = empty;
        }
        young.put(key, value);
    }
}
