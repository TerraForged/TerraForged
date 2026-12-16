package com.terraforged.mod.hooks;

import com.mojang.serialization.Lifecycle;
import com.terraforged.mod.util.TagLoader;
import java.util.List;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.level.biome.Biome;

public final class BuiltinBiomes {
    public static final Registry<Biome> REGISTRY = create();

    private static Registry<Biome> create() {
        var lookup = VanillaRegistries.createLookup().lookupOrThrow(Registries.BIOME);
        var registry = new MappedRegistry<Biome>(Registries.BIOME, Lifecycle.stable(), false);
        lookup.listElements().forEach(holder -> registry.register(holder.key(), holder.value(), Lifecycle.stable()));
        registry.freeze();
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(new ServerPacksSource().getVanillaPack()))) {
            TagLoader.bindTags(new RegistryAccess.ImmutableRegistryAccess(List.of(registry)), resources);
        }
        return registry;
    }
    public static RegistryAccess builtinCopy() {
        var base = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var defaults = com.terraforged.mod.worldgen.datapack.DataPackExporter.getDefaultsPath();
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(new ServerPacksSource().getVanillaPack(), new net.minecraft.server.packs.PathPackResources("terraforged:default", defaults.getLeft().resolve(defaults.getRight()), true)))) {
            var dynamic = RegistryDataLoader.load(resources, base, RegistryDataLoader.WORLDGEN_REGISTRIES);
            return new RegistryAccess.ImmutableRegistryAccess(java.util.stream.Stream.concat(base.registries(), dynamic.registries()).map(RegistryAccess.RegistryEntry::value).toList()).freeze();
        }
    }
}
