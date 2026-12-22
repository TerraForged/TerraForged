package com.terraforged.mod.mixin.common;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.terraforged.mod.worldgen.biome.SimulatedClimate;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** What falls into cauldrons and the like. See {@link SimulatedClimate}. */
@Mixin(ServerLevel.class)
public class MixinServerLevel {
    @ModifyExpressionValue(method = "tickPrecipitation", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getSeaLevel()I"))
    private int terraforged$coolingLevel(int seaLevel) {
        return SimulatedClimate.coolingLevel((ServerLevel) (Object) this, seaLevel);
    }
}
