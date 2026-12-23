package com.terraforged.mod.compat.voxy;

import com.terraforged.mod.TerraForged;
import net.minecraft.core.Holder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * The few calls made into Voxy, the mod that draws distant ground, to hand it ground it has not seen. Voxy has no
 * interface for other mods and may not be bundled or built against, so its own classes are found by name when the
 * game runs. They are the same in its builds for Fabric from 1.21.11 on and in the ports of it to NeoForge 1.21.1.
 * Where any of them is missing or has changed, {@link #present()} is false and nothing else here is to be called.
 *
 * <p>Voxy keeps the world as sections of 16 blocks a side, each block a number made of its light, its biome and
 * its block. A section is filled at {@code (y << 8) | (z << 4) | x}, handed over with {@link #insert}, and may then
 * be filled again: Voxy copies it, and makes the coarser views of it itself.
 */
public final class VoxyBridge {
    /** The light of a block under the open sky with no lamp near, as Voxy holds it. */
    public static final int SKY_LIGHT = 15;

    private static final boolean PRESENT;
    private static MethodHandle instance;
    private static MethodHandle engineOf;
    private static MethodHandle mapperOf;
    private static MethodHandle blockId;
    private static MethodHandle biomeId;
    private static MethodHandle compose;
    private static MethodHandle createSection;
    private static MethodHandle setPosition;
    private static MethodHandle mip;
    private static MethodHandle insert;
    private static MethodHandle live;
    private static MethodHandle identifierOf;
    private static MethodHandle ingest;
    private static final AtomicBoolean INGEST_WARNED = new AtomicBoolean();
    private static Field sectionData;
    private static Field sectionCount;
    private static Field limiter;

    static {
        boolean found = false;
        try {
            var lookup = MethodHandles.lookup();
            var common = Class.forName("me.cortex.voxy.commonImpl.VoxyCommon");
            var identifier = Class.forName("me.cortex.voxy.commonImpl.WorldIdentifier");
            var engine = Class.forName("me.cortex.voxy.common.world.WorldEngine");
            var mapper = Class.forName("me.cortex.voxy.common.world.other.Mapper");
            var section = Class.forName("me.cortex.voxy.common.voxelization.VoxelizedSection");
            var updater = Class.forName("me.cortex.voxy.common.world.WorldUpdater");
            var factory = Class.forName("me.cortex.voxy.common.voxelization.WorldConversionFactory");
            var object = MethodType.genericMethodType(1);

            instance = lookup.unreflect(common.getMethod("getInstance")).asType(MethodType.genericMethodType(0));
            engineOf = lookup.unreflect(identifier.getMethod("ofEngine", Level.class)).asType(object);
            mapperOf = lookup.unreflect(engine.getMethod("getMapper")).asType(object);
            live = lookup.unreflect(engine.getMethod("isLive")).asType(MethodType.methodType(boolean.class, Object.class));
            blockId = lookup.unreflect(mapper.getMethod("getIdForBlockState", BlockState.class))
                    .asType(MethodType.methodType(int.class, Object.class, BlockState.class));
            biomeId = lookup.unreflect(mapper.getMethod("getIdForBiome", Holder.class))
                    .asType(MethodType.methodType(int.class, Object.class, Holder.class));
            compose = lookup.unreflect(mapper.getMethod("composeMappingId", byte.class, int.class, int.class));
            createSection = lookup.unreflect(section.getMethod("createEmpty")).asType(MethodType.genericMethodType(0));
            setPosition = lookup.unreflect(section.getMethod("setPosition", int.class, int.class, int.class))
                    .asType(MethodType.methodType(Object.class, Object.class, int.class, int.class, int.class));
            mip = lookup.unreflect(factory.getMethod("mipSection", section, mapper))
                    .asType(MethodType.methodType(void.class, Object.class, Object.class));
            insert = lookup.unreflect(updater.getMethod("insertUpdate", engine, section))
                    .asType(MethodType.methodType(void.class, Object.class, Object.class));
            sectionData = section.getField("section");
            sectionCount = section.getField("lvl0NonAirCount");
            try {
                var service = Class.forName("me.cortex.voxy.common.world.service.VoxelIngestService");
                identifierOf = lookup.unreflect(identifier.getMethod("of", Level.class)).asType(object);
                ingest = lookup.unreflect(service.getMethod("tryIngestChunk", identifier, LevelChunk.class))
                        .asType(MethodType.methodType(boolean.class, Object.class, LevelChunk.class));
            } catch (ReflectiveOperationException missing) {
                identifierOf = null;
                ingest = null;
            }
            try {
                limiter = Class.forName("me.cortex.voxy.commonImpl.VoxyInstance").getField("savingServiceRateLimiter");
            } catch (ReflectiveOperationException missing) {
                limiter = null;
            }
            found = sectionData.getType() == long[].class && sectionCount.getType() == int.class;
            if (found) TerraForged.LOG.info("Voxy found: distant ground can be shown from the simulation");
        } catch (ClassNotFoundException absent) {
            // Voxy is not installed.
        } catch (Throwable changed) {
            TerraForged.LOG.warn("Voxy is installed but not as expected, so no distant ground is made for it: {}", changed.toString());
        }
        PRESENT = found;
    }

    private VoxyBridge() {}

    public static boolean present() {
        return PRESENT;
    }

    /**
     * Voxy's store of a level's distant ground, or null where it has none now: while no world is open, or while
     * Voxy is switched off.
     */
    public static Object engine(Level level) {
        try {
            if (instance.invokeExact() == null) return null;

            Object engine = engineOf.invokeExact((Object) level);
            return engine != null && (boolean) live.invokeExact(engine) ? engine : null;
        } catch (Throwable failed) {
            return null;
        }
    }

    /** True while Voxy has more to write to disk than it wants, when those who hand it ground should wait. */
    public static boolean busy() {
        try {
            Object voxy = instance.invokeExact();
            if (voxy == null || limiter == null) return false;

            return limiter.get(voxy) instanceof BooleanSupplier free && !free.getAsBoolean();
        } catch (Throwable failed) {
            return false;
        }
    }

    /** Has Voxy take in a chunk the game made, as it does by itself when one is loaded, over any far ground there. */
    public static void ingest(Level level, LevelChunk chunk) {
        if (ingest == null) {
            if (!INGEST_WARNED.getAndSet(true)) TerraForged.LOG.warn("This Voxy cannot be handed the game's chunks, so near far ground waits for the chunks the player is sent");
            return;
        }

        try {
            Object identifier = identifierOf.invokeExact((Object) level);
            boolean taken = identifier != null && (boolean) ingest.invokeExact(identifier, chunk);
            if (!taken && !INGEST_WARNED.getAndSet(true)) TerraForged.LOG.warn("Voxy would not take a chunk at {} from the game", chunk.getPos());
        } catch (Throwable failed) {
            // Left as it was; Voxy takes the chunk in again when the player is sent it.
            if (!INGEST_WARNED.getAndSet(true)) TerraForged.LOG.warn("Voxy could not be handed a chunk at {}", chunk.getPos(), failed);
        }
    }

    public static Object mapper(Object engine) throws Throwable {
        return mapperOf.invokeExact(engine);
    }

    public static int blockId(Object mapper, BlockState state) throws Throwable {
        return (int) blockId.invokeExact(mapper, state);
    }

    public static int biomeId(Object mapper, Holder<Biome> biome) throws Throwable {
        return (int) biomeId.invokeExact(mapper, (Holder) biome);
    }

    /** The number Voxy holds for a block, from the numbers its mapper gave for the block and its biome. */
    public static long compose(int light, int block, int biome) throws Throwable {
        return (long) compose.invokeExact((byte) light, block, biome);
    }

    /** A section to fill; its blocks are in {@link #data}. One may be kept by a thread and used over and over. */
    public static Object section() throws Throwable {
        return createSection.invokeExact();
    }

    public static long[] data(Object section) throws Throwable {
        return (long[]) sectionData.get(section);
    }

    /**
     * Hands Voxy a filled section, at a place counted in sections, of which {@code solid} blocks are not air. This
     * does Voxy's work for the section on the calling thread. It throws if the store was closed meanwhile.
     */
    public static void insert(Object engine, Object mapper, Object section, int x, int y, int z, int solid) throws Throwable {
        Object placed = setPosition.invokeExact(section, x, y, z);
        sectionCount.setInt(section, solid);
        mip.invokeExact(section, mapper);
        insert.invokeExact(engine, section);
    }
}
