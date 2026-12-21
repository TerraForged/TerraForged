package com.terraforged.mod.mixin.common;

import com.terraforged.mod.TerraForged;
import com.terraforged.mod.worldgen.Generator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The game calls an overworld stable only when it keeps the vanilla dimension type, and any other makes the world
 * experimental, which brings up the Experimental Settings warning each time it is opened. TerraForged's overworld
 * has its own taller dimension type, so its own generator on its own type counts as stable too.
 */
@Mixin(WorldDimensions.class)
public class MixinWorldDimensions {
    @Inject(method = "isStableOverworld(Lnet/minecraft/world/level/dimension/LevelStem;)Z", at = @At("HEAD"), cancellable = true)
    private static void terraforged$stableOverworld(LevelStem stem, CallbackInfoReturnable<Boolean> cir) {
        if (!(stem.generator() instanceof Generator)) return;

        boolean ourType = stem.type().unwrapKey().map(key -> key.identifier().getNamespace().equals(TerraForged.MODID)).orElse(false);
        if (ourType) cir.setReturnValue(true);
    }
}
