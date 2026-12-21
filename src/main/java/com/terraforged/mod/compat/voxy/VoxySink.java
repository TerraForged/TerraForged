package com.terraforged.mod.compat.voxy;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

/** Hands sections to Voxy's store of a world. One is kept by each thread that builds. */
final class VoxySink implements FarSections.Sink {
    private final Reference2IntOpenHashMap<BlockState> blockIds = new Reference2IntOpenHashMap<>();
    private final Reference2IntOpenHashMap<Holder<Biome>> biomeIds = new Reference2IntOpenHashMap<>();
    private Object engine;
    private Object mapper;
    private Object section;
    private long[] data;

    VoxySink() {
        blockIds.defaultReturnValue(-1);
        biomeIds.defaultReturnValue(-1);
    }

    /** Sends what follows to this store. */
    VoxySink use(Object engine) throws Throwable {
        this.engine = engine;
        Object current = VoxyBridge.mapper(engine);
        if (current != mapper) {
            // Another world's store numbers blocks and biomes its own way.
            mapper = current;
            blockIds.clear();
            biomeIds.clear();
        }
        return this;
    }

    @Override
    public long[] data() throws Throwable {
        if (section == null) {
            section = VoxyBridge.section();
            data = VoxyBridge.data(section);
        }
        return data;
    }

    @Override
    public int block(BlockState state) throws Throwable {
        int id = blockIds.getInt(state);
        if (id == -1) {
            id = VoxyBridge.blockId(mapper, state);
            blockIds.put(state, id);
        }
        return id;
    }

    @Override
    public int biome(Holder<Biome> biome) throws Throwable {
        int id = biomeIds.getInt(biome);
        if (id == -1) {
            id = VoxyBridge.biomeId(mapper, biome);
            biomeIds.put(biome, id);
        }
        return id;
    }

    @Override
    public long compose(int light, int block, int biome) throws Throwable {
        return VoxyBridge.compose(light, block, biome);
    }

    @Override
    public void section(int x, int y, int z, int solid) throws Throwable {
        VoxyBridge.insert(engine, mapper, section, x, y, z, solid);
    }
}
