package com.terraforged.mod.compat.voxy;

import com.terraforged.mod.TerraForged;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.LongBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which plans of a world have had their distant ground handed over, kept with the world so that none is made
 * twice. A plan is handed over once only: what the game later makes of its
 * chunks replaces it, and must not be replaced by it in turn.
 *
 * <p>The record is a file of bits for each square of 64 plans a side, 2,048 blocks. Deleting the folder makes the
 * distant ground be made afresh.
 */
final class FarDone {
    private static final int SHIFT = 6;
    private static final int WORDS = (1 << (SHIFT * 2)) / 64;
    private static final class Page {
        final long[] bits = new long[WORDS];
        volatile boolean dirty;
    }

    private final Path folder;
    private final ConcurrentHashMap<Long, Page> pages = new ConcurrentHashMap<>();

    /** @param folder where the record is kept */
    FarDone(Path folder) {
        this.folder = folder;
    }

    boolean done(int planX, int planZ) {
        var page = page(planX >> SHIFT, planZ >> SHIFT);
        int bit = bit(planX, planZ);
        synchronized (page) {
            return (page.bits[bit >> 6] & (1L << bit)) != 0;
        }
    }

    void mark(int planX, int planZ) {
        var page = page(planX >> SHIFT, planZ >> SHIFT);
        int bit = bit(planX, planZ);
        synchronized (page) {
            page.bits[bit >> 6] |= 1L << bit;
            page.dirty = true;
        }
    }

    /** Writes whatever has changed since the last call. */
    void save() {
        for (var entry : pages.entrySet()) {
            var page = entry.getValue();
            if (!page.dirty) continue;

            var buffer = ByteBuffer.allocate(WORDS * 8);
            synchronized (page) {
                buffer.asLongBuffer().put(page.bits);
                page.dirty = false;
            }
            try {
                Files.createDirectories(folder);
                Files.write(file(entry.getKey()), buffer.array());
            } catch (IOException failed) {
                page.dirty = true;
                TerraForged.LOG.warn("Could not save the record of distant ground: {}", failed.toString());
                return;
            }
        }
    }

    private Page page(int pageX, int pageZ) {
        return pages.computeIfAbsent(key(pageX, pageZ), key -> {
            var page = new Page();
            try {
                var file = file(key);
                if (Files.isRegularFile(file) && Files.size(file) == WORDS * 8) {
                    LongBuffer.wrap(page.bits).put(ByteBuffer.wrap(Files.readAllBytes(file)).asLongBuffer());
                }
            } catch (IOException failed) {
                TerraForged.LOG.warn("Could not read the record of distant ground: {}", failed.toString());
            }
            return page;
        });
    }

    private Path file(long key) {
        return folder.resolve("p." + (int) (key >> 32) + "." + (int) key + ".bits");
    }

    private static int bit(int planX, int planZ) {
        int mask = (1 << SHIFT) - 1;
        return (planX & mask) | ((planZ & mask) << SHIFT);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }
}
