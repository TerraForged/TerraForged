package com.terraforged.engine.concurrent.cache.map;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;

import java.util.concurrent.locks.StampedLock;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.function.Predicate;

public class LoadBalanceLongMap<T> implements LongMap<T> {

    private final int mask;
    private final int sectionCapacity;
    private final Long2ObjectLinkedOpenHashMap<T>[] maps;
    private final StampedLock[] locks;

    public LoadBalanceLongMap(int factor, int size) {
        factor = getNearestFactor(Math.max(1, Math.min(size, factor)));
        size = getSectionSize(size, factor);
        this.mask = factor - 1;
        this.sectionCapacity = Math.max(1, size);
        //noinspection unchecked
        this.maps = new Long2ObjectLinkedOpenHashMap[factor];
        this.locks = new StampedLock[factor];
        for (int i = 0; i < factor; i++) {
            maps[i] = new Long2ObjectLinkedOpenHashMap<>(size);
            locks[i] = new StampedLock();
        }
    }

    @Override
    public int size() {
        int size = 0;
        for (int i = 0; i < locks.length; i++) {
            StampedLock lock = locks[i];
            long stamp = lock.readLock();
            try {
                size += maps[i].size();
            } finally {
                lock.unlockRead(stamp);
            }
        }
        return size;
    }

    @Override
    public void clear() {
        for (int i = 0; i < locks.length; i++) {
            StampedLock lock = locks[i];
            long stamp = lock.writeLock();
            try {
                maps[i].clear();
            } finally {
                lock.unlockWrite(stamp);
            }
        }
    }

    @Override
    public void remove(long key) {
        int index = getIndex(key);
        StampedLock lock = locks[index];
        long stamp = lock.writeLock();
        try {
            maps[index].remove(key);
        } finally {
            lock.unlockWrite(stamp);
        }
    }

    @Override
    public void remove(long key, Consumer<T> consumer) {
        int index = getIndex(key);
        StampedLock lock = locks[index];
        long stamp = lock.writeLock();
        T removed;
        try {
            removed = maps[index].remove(key);
        } finally {
            lock.unlockWrite(stamp);
        }
        if (removed != null) consumer.accept(removed);
    }

    @Override
    public int removeIf(Predicate<T> predicate) {
        int count = 0;
        for (int i = 0; i < locks.length; i++) {
            StampedLock lock = locks[i];
            Long2ObjectLinkedOpenHashMap<T> map = maps[i];

            long stamp = lock.writeLock();
            try {
                int startSize = map.size();
                ObjectIterator<Long2ObjectMap.Entry<T>> iterator = map.long2ObjectEntrySet().fastIterator();
                while (iterator.hasNext()) {
                    Long2ObjectMap.Entry<T> entry = iterator.next();
                    if (predicate.test(entry.getValue())) {
                        iterator.remove();
                    }
                }
                count += startSize - map.size();
            } finally {
                lock.unlockWrite(stamp);
            }
        }
        return count;
    }

    @Override
    public void put(long key, T value) {
        int index = getIndex(key);
        StampedLock lock = locks[index];
        Long2ObjectLinkedOpenHashMap<T> map = maps[index];

        long stamp = lock.writeLock();
        try {
            if (!map.containsKey(key) && map.size() >= sectionCapacity) {
                map.removeFirst();
            }
            map.put(key, value);
        } finally {
            lock.unlockWrite(stamp);
        }
    }

    @Override
    public T get(long key) {
        int index = getIndex(key);
        StampedLock lock = locks[index];
        long stamp = lock.readLock();
        try {
            return maps[index].get(key);
        } finally {
            lock.unlockRead(stamp);
        }
    }

    @Override
    public T computeIfAbsent(long key, LongFunction<T> factory) {
        int index = getIndex(key);
        StampedLock lock = locks[index];
        Long2ObjectLinkedOpenHashMap<T> map = maps[index];

        long readStamp = lock.readLock();
        try {
            T t = map.get(key);
            if (t != null) {
                return t;
            }
        } finally {
            lock.unlockRead(readStamp);
        }

        long writeStamp = lock.writeLock();
        try {
            if (!map.containsKey(key) && map.size() >= sectionCapacity) {
                map.removeFirst();
            }
            return map.computeIfAbsent(key, factory);
        } finally {
            lock.unlockWrite(writeStamp);
        }
    }

    private int getIndex(long key) {
        return HashCommon.long2int(key) & mask;
    }

    private static int getSectionSize(int size, int factor) {
        int section = size / factor;
        if (section * factor < size) {
            section++;
        }
        return section;
    }

    private static int getNearestFactor(int i) {
        return Integer.highestOneBit(i);
    }
}
