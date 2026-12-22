package com.terraforged.mod.worldgen.biome;

import com.terraforged.mod.TerraForged;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.dimension.DimensionType;

/**
 * Keeps the game from cooling the air of a simulated world a second time. The simulation has already cooled its high
 * ground when it names a biome, so there a biome is as cold as it says it is at every height. The dimension type tells
 * a simulated world apart on the client too, which has no generator to ask.
 */
public final class SimulatedClimate {
    private static final ResourceKey<DimensionType> OVERWORLD = ResourceKey.create(Registries.DIMENSION_TYPE, TerraForged.location("overworld"));
    /** Above any world's top, and short of where the game's sums with it would overflow. */
    private static final int NEVER = 1 << 20;

    private SimulatedClimate() {}

    /** The level the game is to cool the air above, in place of the sea's. */
    public static int coolingLevel(LevelReader reader, int seaLevel) {
        // A region of chunks being made holds the level it is made for.
        Level level = reader instanceof Level self ? self : reader instanceof ServerLevelAccessor region ? region.getLevel() : null;
        return level != null && level.dimensionTypeRegistration().is(OVERWORLD) ? NEVER : seaLevel;
    }
}
