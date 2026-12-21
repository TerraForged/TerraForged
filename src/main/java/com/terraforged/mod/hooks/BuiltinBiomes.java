package com.terraforged.mod.hooks;

import com.mojang.serialization.Lifecycle;
import com.terraforged.mod.CommonAPI;
import com.terraforged.mod.util.TagLoader;
import com.terraforged.mod.worldgen.datapack.DataPackExporter;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.validation.DirectoryValidator;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public final class BuiltinBiomes {
    public static final Registry<Biome> REGISTRY = create();

    private static Registry<Biome> create() {
        var lookup = VanillaRegistries.createLookup().lookupOrThrow(Registries.BIOME);
        var registry = new MappedRegistry<Biome>(Registries.BIOME, Lifecycle.stable(), false);
        lookup.listElements().forEach(holder -> registry.register(holder.key(), holder.value(), new RegistrationInfo(Optional.empty(), Lifecycle.stable())));
        registry.freeze();
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(new ServerPacksSource(new DirectoryValidator(path -> false)).getVanillaPack()))) {
            TagLoader.bindTags(new RegistryAccess.ImmutableRegistryAccess(List.of(registry)), resources);
        }
        return registry;
    }
    public static RegistryAccess builtinCopy() {
        var base = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var defaults = DataPackExporter.getDefaultsPath();
        var packs = new ArrayList<PackResources>();
        packs.add(new ServerPacksSource(new DirectoryValidator(path -> false)).getVanillaPack());
        CommonAPI.get().collectDataPacks(packs::add);
        packs.add(new PathPackResources(new PackLocationInfo("terraforged:default", Component.literal("TerraForged"), PackSource.BUILT_IN, Optional.empty()), defaults.getLeft().resolve(defaults.getRight())));
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, packs)) {
            // The worldgen registries refer to the tags of the static ones, which have to be loaded first.
            var tags = net.minecraft.tags.TagLoader.loadTagsForExistingRegistries(resources, base);
            var lookups = net.minecraft.tags.TagLoader.buildUpdatedLookups(base, tags);
            var dynamic = RegistryDataLoader.load(resources, lookups, RegistryDataLoader.WORLDGEN_REGISTRIES);
            tags.forEach(net.minecraft.core.Registry.PendingTags::apply);
            return new RegistryAccess.ImmutableRegistryAccess(Stream.concat(base.registries(), dynamic.registries()).map(RegistryAccess.RegistryEntry::value).toList()).freeze();
        }
    }
}
