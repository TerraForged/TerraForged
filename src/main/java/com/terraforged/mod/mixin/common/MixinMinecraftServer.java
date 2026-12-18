package com.terraforged.mod.mixin.common;

import com.terraforged.mod.worldgen.GeneratorPreset;
import com.terraforged.mod.worldgen.Seeds;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.LevelLoadListener;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ServerLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An endless simulated world says where players start. The game would otherwise look only round the origin,
 * which may be open sea.
 */
@Mixin(MinecraftServer.class)
public class MixinMinecraftServer {
    @Inject(method = "setInitialSpawn", at = @At("HEAD"), cancellable = true)
    private static void terraforged$spawn(ServerLevel level, ServerLevelData data, boolean bonusChest, boolean debug, LevelLoadListener listener, CallbackInfo ci) {
        if (debug) return;

        var generator = GeneratorPreset.getGenerator(level);
        if (generator == null || !(generator.getNoiseGenerator() instanceof StrathfallNoise noise)) return;

        int[] spawn = noise.spawn(Seeds.get(level.getSeed()));
        if (spawn == null) return;

        int y = generator.getBaseHeight(spawn[0], spawn[1], Heightmap.Types.WORLD_SURFACE_WG, level,
                level.getChunkSource().randomState()) + 1;
        data.setSpawn(LevelData.RespawnData.of(level.dimension(), new BlockPos(spawn[0], y, spawn[1]), 0.0F, 0.0F));
        ci.cancel();
    }
}
