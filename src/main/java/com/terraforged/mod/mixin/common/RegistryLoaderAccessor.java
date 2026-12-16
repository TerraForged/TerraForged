package com.terraforged.mod.mixin.common;

import net.minecraft.core.WritableRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.resources.RegistryDataLoader$Loader")
public interface RegistryLoaderAccessor {
    @Accessor("registry")
    WritableRegistry<?> terraforged$getRegistry();
}
