package com.terraforged.mod.mixin.common;

import com.terraforged.mod.hooks.RandomStateSeed;
import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RandomState.class)

public class MixinRandomState implements RandomStateSeed {
    @Unique
    private long terraforged$seed;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void captureSeed(NoiseGeneratorSettings settings, HolderGetter<NormalNoise.NoiseParameters> noises, long seed, CallbackInfo ci) {
        terraforged$seed = seed;
    }

    @Override
    public long terraforged$getSeed() {
        return terraforged$seed;
    }
}
