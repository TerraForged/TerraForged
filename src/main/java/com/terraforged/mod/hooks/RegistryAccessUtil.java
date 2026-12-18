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

package com.terraforged.mod.hooks;

import com.mojang.serialization.DynamicOps;
import com.terraforged.mod.Environment;
import com.terraforged.mod.TerraForged;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.WritableRegistry;

public class RegistryAccessUtil {
    public static Optional<RegistryAccess> getRegistryAccess(DynamicOps<?> ops) {
        return ops instanceof RegistryContext context ? Optional.ofNullable(context.terraforged$getRegistries()) : Optional.empty();
    }

    /**
     * The registries behind a set of lookups. A static registry whose tags are being reloaded comes as a bare
     * lookup; the registry itself is then the built-in one.
     */
    public static RegistryAccess fromLookups(Stream<? extends HolderLookup.RegistryLookup<?>> lookups) {
        return new RegistryAccess.ImmutableRegistryAccess(lookups
                .<Registry<?>>map(lookup -> lookup instanceof Registry<?> registry ? registry : BuiltInRegistries.REGISTRY.getValue(lookup.key().identifier()))
                .filter(Objects::nonNull)
                .toList());
    }

    public static <T> MappedRegistry<T> copy(Registry<T> input) {
        var copy = new MappedRegistry<>(input.key(), input.registryLifecycle(), false);
        for (var value : input) {
            var key = input.getResourceKey(value).orElseThrow();
            var lifecycle = input.registrationInfo(key).orElseThrow();
            copy.register(key, value, lifecycle);
        }
        return copy;
    }

    public static <T> void copy(Registry<T> registry, RegistryAccess holder) {
        var dest = (WritableRegistry<T>) holder.lookupOrThrow(registry.key());
        for (var entry : registry.entrySet()) {
            dest.register(entry.getKey(), entry.getValue(), registry.registrationInfo(entry.getKey()).orElseThrow());
        }
    }

    public static void printRegistryContents(Registry<?> registry) {
        if (!Environment.DEBUGGING) return;

        TerraForged.LOG.info(" - Registry: {}, Size: {}", registry.key().identifier(), registry.size());
        for (var entry : registry.entrySet()) {
            TerraForged.LOG.info("  - {}", entry.getKey().identifier());
        }
    }
}
