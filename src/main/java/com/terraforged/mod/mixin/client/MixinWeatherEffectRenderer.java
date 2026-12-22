package com.terraforged.mod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.terraforged.mod.worldgen.biome.SimulatedClimate;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Whether rain or snow is seen falling. See {@link SimulatedClimate}. */
@Mixin(WeatherEffectRenderer.class)
public class MixinWeatherEffectRenderer {
    @ModifyExpressionValue(method = "getPrecipitationAt", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getSeaLevel()I"))
    private int terraforged$coolingLevel(int seaLevel, Level level) {
        return SimulatedClimate.coolingLevel(level, seaLevel);
    }
}
