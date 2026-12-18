package com.terraforged.mod.compat.voxy;

import com.terraforged.mod.TerraForged;
import com.terraforged.mod.worldgen.GeneratorPreset;
import com.terraforged.mod.worldgen.Seeds;
import com.terraforged.mod.worldgen.biome.Source;
import com.terraforged.mod.worldgen.biome.StrathfallBiomeSampler;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.storage.LevelResource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Shows the ground far beyond the chunks the game has made, where Voxy is there to draw it: the simulation's own
 * plans of the ground are turned into Voxy's sections and handed to it, nearest the player first, on threads of
 * their own. No chunk is made for any of it, so it costs a small part of what making the chunks would.
 *
 * <p>Nothing of the game's client is named here, so that a server can load the class; the client's tick is in a
 * mixin. Only in a world played on this computer, whose generator is at hand; only the overworld; and only ground the
 * game has not made already. Chunks the game has made are Voxy's to show as it sees them, and when the game later
 * makes a chunk of ground that was handed over, what Voxy sees of it replaces what it was given.
 */
public final class FarTerrain {
    /** Blocks the player walks before the order the ground is made in is worked out afresh. */
    private static final int RESCAN = 256;
    private static final int TICKS = 5;
    private static final int SAVE_TICKS = 600;

    /** The most that the distance can be set to, in blocks, and what it is until the player sets it. */
    public static final int MAX_DISTANCE = 16384;
    public static final int DEFAULT_DISTANCE = 4096;

    /**
     * How many blocks out from the player the ground is shown, which is the player's to set and not the world's:
     * it is asked for again and again, so a change takes hold in a world that is open. Nothing turns the work off.
     */
    public static volatile java.util.function.IntSupplier distance = () -> DEFAULT_DISTANCE;

    private static Session session;
    private static int refusedRadius;
    private static Level refused;
    private static int ticks;

    private FarTerrain() {}

    /** Whether there is anything to do this tick: Voxy is there, and it is this tick's turn. */
    public static boolean due() {
        return VoxyBridge.present() && ticks++ % TICKS == 0;
    }

    /** Stops the work, when the player is in no world it can be done for. */
    public static void stop() {
        close();
        refused = null;
    }

    /**
     * Gives the work its turn for a player at a block of the overworld who sees {@code viewChunks} chunks of the
     * game's own. {@code level} is the level Voxy knows the world by, the client's, and {@code serverLevel} the
     * one whose generator and saved chunks are read.
     */
    public static void drive(Level level, ServerLevel serverLevel, int playerX, int playerZ, int viewChunks) {
        int radius = Math.max(0, Math.min(MAX_DISTANCE, distance.getAsInt()));
        if (session != null && (session.level != level || session.radius != radius)) close();
        if (session == null) {
            if (refused == level && refusedRadius == radius) return;

            session = Session.open(level, serverLevel, serverLevel.getServer().getWorldPath(LevelResource.ROOT), radius);
            if (session == null) {
                refused = level;
                refusedRadius = radius;
                return;
            }
        }

        session.tick(playerX, playerZ, viewChunks);
    }

    private static void close() {
        if (session != null) {
            session.close();
            session = null;
        }
    }

    private static final class Session {
        final Level level;
        final ServerChunkCache chunks;
        final StrathfallNoise noise;
        final StrathfallBiomeSampler sampler;
        final int seed;
        final int radius;
        final FarFlora.Source flora;
        final int minY;
        final int maxY;
        final int seaLevel;
        final boolean endless;
        final int windowSize;
        final FarDone done;
        final ExecutorService pool;
        final int limit;
        final ThreadLocal<FarSections> builders = ThreadLocal.withInitial(FarSections::new);
        final AtomicInteger working = new AtomicInteger();
        final AtomicInteger failures = new AtomicInteger();
        final AtomicLong plans = new AtomicLong();
        final AtomicLong sections = new AtomicLong();
        final AtomicLong nanos = new AtomicLong();

        // The order of work, touched by the client's thread alone.
        boolean scanned;
        int originX;
        int originZ;
        int exclude;
        final List<int[]> windows = new ArrayList<>();
        int window;
        long[] order = {};
        int next;
        int sinceSave;
        long reported;

        private Session(Level level, ServerLevel serverLevel, StrathfallNoise noise, StrathfallBiomeSampler sampler,
                        int radius, FarDone done) {
            var generator = GeneratorPreset.getGenerator(serverLevel);
            this.level = level;
            this.chunks = serverLevel.getChunkSource();
            this.noise = noise;
            this.sampler = sampler;
            this.seed = Seeds.get(serverLevel.getSeed());
            this.radius = radius;
            this.flora = new FarFlora.Source(serverLevel, generator);
            this.minY = generator.getLevels().minY;
            this.maxY = generator.getLevels().maxY;
            this.seaLevel = serverLevel.getSeaLevel();
            this.endless = noise.local(1 << 28) == 1 << 28;
            this.windowSize = endless ? noise.atlas(seed).regionSize() : noise.getSettings().worldSize;
            this.done = done;

            int threads = Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() / 4));
            var count = new AtomicInteger();
            this.pool = Executors.newFixedThreadPool(threads, task -> {
                var thread = new Thread(task, "TerraForged-Far-" + count.incrementAndGet());
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY + 1);
                return thread;
            });
            // About what the threads get through between one tick here and the next.
            this.limit = threads * 256;
        }

        static Session open(Level level, ServerLevel serverLevel, java.nio.file.Path root, int radius) {
            var generator = GeneratorPreset.getGenerator(serverLevel);
            if (generator == null || !(generator.getNoiseGenerator() instanceof StrathfallNoise noise)) return null;
            if (!(generator.getBiomeSource() instanceof Source source)) return null;
            if (!(source.getBiomeSampler() instanceof StrathfallBiomeSampler sampler)) return null;

            if (radius <= 0) return null;

            TerraForged.LOG.info("Making distant ground for Voxy out to {} blocks", radius);
            var done = new FarDone(root.resolve("data").resolve("terraforged").resolve("far"));
            return new Session(level, serverLevel, noise, sampler, radius, done);
        }

        void tick(int playerX, int playerZ, int viewChunks) {
            if (failures.get() > 16) return;

            if (!scanned || Math.abs(playerX - originX) > RESCAN || Math.abs(playerZ - originZ) > RESCAN) {
                scan(playerX, playerZ, viewChunks);
            }

            while (working.get() < limit) {
                if (next >= order.length) {
                    if (window >= windows.size()) break;
                    order(windows.get(window++));
                    continue;
                }

                long packed = order[next++];
                int planX = (int) (packed >> 16) & 0xffff;
                int planZ = (int) packed & 0xffff;
                int[] at = windows.get(window - 1);
                submit(at[2] + planX, at[3] + planZ);
            }

            if ((sinceSave += TICKS) >= SAVE_TICKS) {
                sinceSave = 0;
                pool.execute(done::save);
                report();
            }
        }

        /** Lists the windows of the simulation within reach, nearest first; their plans are listed as each comes up. */
        private void scan(int playerX, int playerZ, int viewChunks) {
            scanned = true;
            originX = playerX;
            originZ = playerZ;
            // Only the plans the player stands among are left out here: whether the game has made a chunk already
            // is asked of each as its turn comes, so that the far ground runs right up to the chunks the game shows.
            exclude = 48;
            windows.clear();
            window = 0;
            order = new long[0];
            next = 0;

            int half = windowSize >> 1;
            int fromX = endless ? Math.floorDiv(playerX - radius + half, windowSize) : 0;
            int toX = endless ? Math.floorDiv(playerX + radius + half, windowSize) : 0;
            int fromZ = endless ? Math.floorDiv(playerZ - radius + half, windowSize) : 0;
            int toZ = endless ? Math.floorDiv(playerZ + radius + half, windowSize) : 0;
            for (int z = fromZ; z <= toZ; z++) {
                for (int x = fromX; x <= toX; x++) {
                    // The window's number each way, then the plan at its lowest corner.
                    windows.add(new int[] {x, z, (x * windowSize - half) >> 5, (z * windowSize - half) >> 5});
                }
            }
            windows.sort((a, b) -> Long.compare(away(a), away(b)));
        }

        /** How far the nearest block of a window lies from where the order was worked out, squared. */
        private long away(int[] window) {
            long dx = Math.max(0, Math.max((window[2] << 5) - originX, originX - ((window[2] << 5) + windowSize)));
            long dz = Math.max(0, Math.max((window[3] << 5) - originZ, originZ - ((window[3] << 5) + windowSize)));
            return dx * dx + dz * dz;
        }

        /** Lists the plans of one window that are within reach and not yet handed over, nearest first. */
        private void order(int[] window) {
            int across = windowSize >> 5;
            long[] found = new long[across * across];
            int count = 0;
            long reach = (long) radius * radius;

            for (int z = 0; z < across; z++) {
                for (int x = 0; x < across; x++) {
                    long dx = ((window[2] + x) << 5) + 16 - originX;
                    long dz = ((window[3] + z) << 5) + 16 - originZ;
                    long distance = dx * dx + dz * dz;
                    if (distance > reach || Math.max(Math.abs(dx), Math.abs(dz)) <= exclude) continue;
                    if (done.done(window[2] + x, window[3] + z)) continue;

                    found[count++] = (distance << 32) | ((long) x << 16) | z;
                }
            }

            order = Arrays.copyOf(found, count);
            Arrays.sort(order);
            next = 0;
        }

        private void submit(int planX, int planZ) {
            working.incrementAndGet();
            pool.execute(() -> {
                long start = System.nanoTime();
                try {
                    build(planX, planZ);
                } catch (Throwable failed) {
                    if (failures.incrementAndGet() == 1) {
                        TerraForged.LOG.warn("Could not make distant ground for Voxy at plan {}, {}", planX, planZ, failed);
                    }
                } finally {
                    nanos.addAndGet(System.nanoTime() - start);
                    working.decrementAndGet();
                }
            });
        }

        private void build(int planX, int planZ) throws Throwable {
            int blockX = planX << 5;
            int blockZ = planZ << 5;
            if (noise.local(blockX) != blockX || noise.local(blockZ) != blockZ) {
                // Beyond the edge of a world that has one there is only sea.
                done.mark(planX, planZ);
                return;
            }

            boolean[] skip = new boolean[4];
            boolean unsettled = false;
            int wanted = 0;
            for (int chunk = 0; chunk < 4; chunk++) {
                int chunkX = (blockX >> 4) + (chunk & 1);
                int chunkZ = (blockZ >> 4) + (chunk >> 1);
                if (chunks.hasChunk(chunkX, chunkZ)) {
                    // The game holds it now. Whole, it is Voxy's to show as the player sees it, or was a moment
                    // ago. In part, as in the fringe round what the player sees, it shows nothing till it is given.
                    if (chunks.getChunk(chunkX, chunkZ, ChunkStatus.FULL, false) != null) {
                        skip[chunk] = true;
                        unsettled = true;
                        continue;
                    }
                } else if (whole(chunkX, chunkZ)) {
                    skip[chunk] = true;
                    continue;
                }
                wanted++;
            }

            if (wanted > 0) {
                for (int waited = 0; VoxyBridge.busy() && waited < 200; waited++) {
                    Thread.sleep(50L);
                }

                Object engine = VoxyBridge.engine(level);
                if (engine == null) return;

                var world = noise.region(seed, blockX, blockZ).world();
                int made = builders.get().build(engine, world, sampler, flora, noise, seed, planX, planZ, skip, minY, maxY, seaLevel);
                sections.addAndGet(made);
                plans.incrementAndGet();
            }

            if (!unsettled) done.mark(planX, planZ);
        }

        /** Whether a saved chunk was finished by the game, and so is Voxy's to show as it saw it. */
        private boolean whole(int chunkX, int chunkZ) {
            try {
                var tag = chunks.chunkMap.read(new ChunkPos(chunkX, chunkZ)).join();
                return tag.isPresent() && tag.get().getStringOr("Status", "").endsWith("full");
            } catch (RuntimeException failed) {
                // Better to leave a gap than to lay bare ground over what a player may have built.
                return true;
            }
        }

        private void report() {
            long made = plans.get();
            if (made == reported) return;

            reported = made;
            TerraForged.LOG.info("Distant ground: {} plans ({} chunks, {} sections) handed to Voxy so far, {} ms of work each",
                    made, made * 4, sections.get(), String.format("%.2f", nanos.get() / 1e6 / Math.max(1, made)));
        }

        void close() {
            pool.shutdown();
            var saver = new Thread(() -> {
                try {
                    pool.awaitTermination(20, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    // Saved below all the same.
                }
                done.save();
            }, "TerraForged-Far-Save");
            saver.start();
        }
    }
}
