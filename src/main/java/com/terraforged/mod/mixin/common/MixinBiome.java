package com.terraforged.mod.mixin.common;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.terraforged.mod.worldgen.biome.SimulatedClimate;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Where snow lies and water freezes, while a world is made and in play. See {@link SimulatedClimate}. */
@Mixin(Biome.class)
public class MixinBiome {
    @ModifyExpressionValue(method = {
            "shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)Z",
            "shouldSnow(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z"
    }, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelReader;getSeaLevel()I"))
    private int terraforged$coolingLevel(int seaLevel, LevelReader level) {
        return SimulatedClimate.coolingLevel(level, seaLevel);
    }
}
