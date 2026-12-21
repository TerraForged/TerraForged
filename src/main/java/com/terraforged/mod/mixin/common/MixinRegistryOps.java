/*
 * MIT License
 *
 * Copyright (c) 2021 TerraForged
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.terraforged.mod.mixin.common;

import com.mojang.serialization.Decoder;
import com.mojang.serialization.Lifecycle;
import com.terraforged.mod.TerraForged;
import com.terraforged.mod.CommonAPI;
import com.terraforged.mod.hooks.BuiltinHook;
import com.terraforged.mod.hooks.RegistryAccessUtil;
import com.terraforged.mod.hooks.RegistryLookupContext;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.WritableRegistry;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RegistryDataLoader.class)
public class MixinRegistryOps {
    private static final String LOAD_CONTENTS = "loadContentsFromManager(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/resources/RegistryOps$RegistryInfoLookup;Lnet/minecraft/core/WritableRegistry;Lcom/mojang/serialization/Decoder;Ljava/util/Map;)V";
    private static final String LOAD_ELEMENT = "Lnet/minecraft/resources/RegistryDataLoader;loadElementFromResource(Lnet/minecraft/core/WritableRegistry;Lcom/mojang/serialization/Decoder;Lnet/minecraft/resources/RegistryOps;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/server/packs/resources/Resource;Lnet/minecraft/core/RegistrationInfo;)V";

    @ModifyVariable(method = "load(Lnet/minecraft/server/packs/resources/ResourceManager;Ljava/util/List;Ljava/util/List;)Lnet/minecraft/core/RegistryAccess$Frozen;", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private static List<RegistryDataLoader.RegistryData<?>> extendRegistries(List<RegistryDataLoader.RegistryData<?>> registries) {
        return BuiltinHook.extend(registries);
    }
    @Inject(method = "createContext(Ljava/util/List;Ljava/util/List;)Lnet/minecraft/resources/RegistryOps$RegistryInfoLookup;", at = @At("RETURN"), cancellable = true)
    private static void captureContext(List<HolderLookup.RegistryLookup<?>> base, List<?> registries, CallbackInfoReturnable<RegistryOps.RegistryInfoLookup> cir) {
        var loading = registries.stream().map(loader -> (HolderLookup.RegistryLookup<?>) ((RegistryLoaderAccessor) loader).terraforged$getRegistry());
        var access = RegistryAccessUtil.fromLookups(Stream.concat(base.stream(), loading));
        cir.setReturnValue(new RegistryLookupContext(cir.getReturnValue(), access));
    }

    @Inject(method = LOAD_CONTENTS, at = @At("HEAD"))
    private static <E> void loadDefaults(ResourceManager resources, RegistryOps.RegistryInfoLookup lookup, WritableRegistry<E> destination, Decoder<E> decoder, Map<ResourceKey<?>, Exception> errors, CallbackInfo ci) {
        var key = destination.key();
        for (var registry : CommonAPI.get().getRegistryManager().getRegistries()) {
            if (!registry.key().get().equals(key)) continue;
            for (var entry : registry) {
                var id = entry.getKey().identifier();
                var path = Identifier.fromNamespaceAndPath(id.getNamespace(), key.identifier().getPath() + "/" + id.getPath() + ".json");
                if (resources.getResource(path).isEmpty()) {
                    registerDefault(destination, entry);
                }
            }
        }
    }

    /**
     * The game calls an entry stable only when it comes from one of its own packs, and one experimental entry makes
     * the whole world experimental. TerraForged's entries reach the game through a datapack copied into each world,
     * so its own namespace is taken as stable wherever it is read from.
     */
    @ModifyArg(method = LOAD_CONTENTS, at = @At(value = "INVOKE", target = LOAD_ELEMENT), index = 5)
    private static RegistrationInfo terraforged$stableOwnEntries(WritableRegistry<?> registry, Decoder<?> decoder, RegistryOps<?> ops,
                                                               ResourceKey<?> key, Resource resource, RegistrationInfo info) {
        if (info.lifecycle() == Lifecycle.stable() || !key.identifier().getNamespace().equals(TerraForged.MODID)) return info;
        return new RegistrationInfo(info.knownPackInfo(), Lifecycle.stable());
    }

    @SuppressWarnings("unchecked")
    private static <E> void registerDefault(WritableRegistry<E> destination, Map.Entry<?, ?> entry) {
        destination.register((ResourceKey<E>) entry.getKey(), (E) entry.getValue(), RegistrationInfo.BUILT_IN);
    }

}
