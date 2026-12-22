package com.terraforged.mod.mixin.common;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.terraforged.mod.worldgen.biome.SimulatedClimate;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Whether it rains or snows on a place. See {@link SimulatedClimate}. */
@Mixin(Level.class)
public class MixinLevel {
    @ModifyExpressionValue(method = "precipitationAt", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getSeaLevel()I"))
    private int terraforged$coolingLevel(int seaLevel) {
        return SimulatedClimate.coolingLevel((Level) (Object) this, seaLevel);
    }
}
