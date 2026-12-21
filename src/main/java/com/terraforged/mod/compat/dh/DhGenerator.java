package com.terraforged.mod.compat.dh;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiDistantGeneratorMode;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGeneratorReturnType;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBiomeWrapper;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBlockStateWrapper;
import com.seibel.distanthorizons.api.interfaces.override.worldGenerator.IDhApiWorldGenerator;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.objects.data.IDhApiFullDataSource;
import com.terraforged.mod.Environment;
import com.terraforged.mod.TerraForged;
import com.terraforged.mod.compat.voxy.FarGround;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Makes the far ground Distant Horizons asks for from the simulation, as Voxy is handed it: a square of 64 columns
 * each way, a block apiece, built from the plans of 32 that it covers. Distant Horizons makes the coarser views
 * of far off from these itself.
 */
final class DhGenerator implements IDhApiWorldGenerator {
    /** Columns along the side of the square Distant Horizons asks for at its finest detail. */
    static final int TILE = 64;

    final FarGround ground;
    final IDhApiLevelWrapper wrapper;
    final int levelMinY;
    final int levelHeight;
    /** The biome of the sea beyond the edge of a world that has one. */
    final Holder<Biome> sea;
    private final Map<BlockState, IDhApiBlockStateWrapper> blocks = new ConcurrentHashMap<>();
    private final Map<Holder<Biome>, IDhApiBiomeWrapper> biomes = new ConcurrentHashMap<>();
    private final ThreadLocal<DhSink> sinks = ThreadLocal.withInitial(DhSink::new);
    private final AtomicInteger failures = new AtomicInteger();
    private final AtomicLong tiles = new AtomicLong();
    private final AtomicLong nanos = new AtomicLong();

    DhGenerator(FarGround ground, ServerLevel level, IDhApiLevelWrapper wrapper) {
        this.ground = ground;
        this.wrapper = wrapper;
        this.levelMinY = level.getMinY();
        this.levelHeight = level.getHeight();
        this.sea = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.OCEAN);
    }

    @Override
    public byte getSmallestDataDetailLevel() {
        return 0;
    }

    @Override
    public byte getLargestDataDetailLevel() {
        return 0;
    }

    @Override
    public EDhApiWorldGeneratorReturnType getReturnType() {
        return EDhApiWorldGeneratorReturnType.API_DATA_SOURCES;
    }

    @Override
    public boolean runApiValidation() {
        return Environment.DEV_ENV;
    }

    @Override
    public CompletableFuture<Void> generateLod(int chunkPosMinX, int chunkPosMinZ, int lodPosX, int lodPosZ, byte detailLevel,
                                               IDhApiFullDataSource pooledFullDataSource, EDhApiDistantGeneratorMode generatorMode,
                                               ExecutorService worldGeneratorThreadPool, Consumer<IDhApiFullDataSource> resultConsumer) {
        // The player has told Distant Horizons to show only the chunks the game has made.
        if (detailLevel != 0 || generatorMode == EDhApiDistantGeneratorMode.PRE_EXISTING_ONLY) {
            return CompletableFuture.completedFuture(null);
        }

        var step = switch (generatorMode) {
            case INTERNAL_SERVER -> EDhApiWorldGenerationStep.LIGHT;
            case FEATURES -> EDhApiWorldGenerationStep.FEATURES;
            default -> EDhApiWorldGenerationStep.SURFACE;
        };
        return CompletableFuture.runAsync(() -> {
            long start = System.nanoTime();
            try {
                sinks.get().build(this, chunkPosMinX << 4, chunkPosMinZ << 4, pooledFullDataSource, step);
            } catch (Throwable failed) {
                if (failures.incrementAndGet() == 1) {
                    TerraForged.LOG.warn("Could not make distant ground for Distant Horizons at chunk {}, {}", chunkPosMinX, chunkPosMinZ, failed);
                }
                throw failed instanceof RuntimeException unchecked ? unchecked : new RuntimeException(failed);
            } finally {
                report(System.nanoTime() - start);
            }
        }, worldGeneratorThreadPool);
    }

    IDhApiBlockStateWrapper block(BlockState state) {
        return blocks.computeIfAbsent(state, known -> known.isAir()
                ? DhApi.Delayed.wrapperFactory.getAirBlockStateWrapper()
                : DhApi.Delayed.wrapperFactory.getBlockStateWrapper(new Object[] {known}, wrapper));
    }

    IDhApiBiomeWrapper biome(Holder<Biome> biome) {
        return biomes.computeIfAbsent(biome, known -> DhApi.Delayed.wrapperFactory.getBiomeWrapper(new Object[] {known}, wrapper));
    }

    private void report(long spent) {
        long made = tiles.incrementAndGet();
        long total = nanos.addAndGet(spent);
        if ((made & 1023) == 0) {
            TerraForged.LOG.info("Distant ground: {} squares of 64 handed to Distant Horizons so far, {} ms of work each",
                    made, String.format("%.2f", total / 1e6 / made));
        }
    }

    @Override
    public void preGeneratorTaskStart() {}

    @Override
    public void close() {}
}
