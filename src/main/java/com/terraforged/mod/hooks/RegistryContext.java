package com.terraforged.mod.hooks;

import net.minecraft.core.RegistryAccess;

public interface RegistryContext {
    RegistryAccess terraforged$getRegistries();
    void terraforged$setRegistries(RegistryAccess access);
}
